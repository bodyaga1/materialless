"""No-network regressions for live and pre-interpreter pip ref reconciliation."""
import importlib.util
import io
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import types
import zipfile

import pytest

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"

@pytest.fixture
def pip_engine(tmp_path, monkeypatch):
    monkeypatch.setitem(sys.modules, "file_utils", types.SimpleNamespace(get_files_dir=lambda: str(tmp_path)))
    monkeypatch.delitem(sys.modules, "extera_utils.plugin_loader", raising=False)
    spec = importlib.util.spec_from_file_location("replacement_pip_test", MAIN / "python/pip_controller.py")
    pip = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(pip)
    monkeypatch.setattr(pip, "bundled_version", lambda name: None)
    monkeypatch.setattr(pip, "is_provided", lambda name: False)
    # Only mock index resolution and local artifact creation. Real ref logic,
    # manifest file writes, module/path eviction, and rollback run unchanged.
    def no_network(*args, **kwargs):
        raise AssertionError("network must not be used by this test")
    monkeypatch.setattr(pip, "requests", types.SimpleNamespace(get=no_network))
    monkeypatch.setattr(pip, "_fetch_pypi_json", lambda name: name)
    monkeypatch.setattr(pip, "_pick_pure_wheel", lambda index, req: (pip.Version(str(req.specifier).removeprefix("==")), {}))
    def fake_wheel(name, version, _info):
        path = Path(pip._managed_package_path(name, str(version)))
        path.mkdir(parents=True, exist_ok=True)
        (path / "module.py").write_text(f"version = {str(version)!r}")
        return str(path)
    pip._test_real_download_and_install = pip._download_and_install
    monkeypatch.setattr(pip, "_download_and_install", fake_wheel)
    original_path = list(sys.path)
    yield pip
    sys.path[:] = original_path
    for name in ["trial_orphan", "prior_module", "shared_module"]:
        sys.modules.pop(name, None)


def test_live_partial_requirements_rollback_keeps_prior_and_other_owners(pip_engine, monkeypatch):
    pip = pip_engine
    pip.ensure_requirements("demo", ["prior==1"])
    pip.ensure_requirements("other", ["shared==1"])
    prior = pip.snapshot_plugin_refs("demo")
    assert list(prior) == ["prior"]
    with pytest.raises(RuntimeError, match="Dependency conflict"):
        # The first two refs are durable before the later requirement fails.
        pip.ensure_requirements("demo", ["shared==1", "candidate==2", "prior==9"])
    packages = pip.installed_packages()
    orphan = packages["candidate"]["path"]
    prior_module = types.ModuleType("prior_module")
    prior_module.__file__ = str(Path(packages["prior"]["path"]) / "module.py")
    shared_module = types.ModuleType("shared_module")
    shared_module.__file__ = str(Path(packages["shared"]["path"]) / "module.py")
    trial_module = types.ModuleType("trial_orphan")
    trial_module.__file__ = str(Path(orphan) / "module.py")
    sys.modules.update(prior_module=prior_module, shared_module=shared_module, trial_orphan=trial_module)
    pip._bundled_versions["candidate"] = pip.Version("2")
    pip._provided.add("candidate")
    pip.reconcile_plugin_refs("demo", prior)
    actual = pip.installed_packages()
    assert set(actual) == {"prior", "shared"}
    assert actual["prior"]["version"] == "1" and actual["prior"]["plugins"] == ["demo"]
    assert actual["shared"]["version"] == "1" and actual["shared"]["plugins"] == ["other"]
    assert not Path(orphan).exists() and orphan not in sys.path and "trial_orphan" not in sys.modules
    assert sys.modules["prior_module"] is prior_module and sys.modules["shared_module"] is shared_module
    assert "candidate" not in pip._provided and "candidate" not in pip._bundled_versions
    assert Path(actual["prior"]["path"]).is_dir() and Path(actual["shared"]["path"]).is_dir()
    assert json.loads(Path(pip._manifest_path()).read_text())["packages"] == actual
    # The former candidate-only version no longer blocks another owner.
    pip.ensure_requirements("third", ["candidate==1"])
    assert pip.installed_packages()["candidate"]["version"] == "1"


def test_interruption_after_orphan_cleanup_before_manifest_commit_is_retryable(pip_engine, monkeypatch):
    pip = pip_engine
    pip.ensure_requirements("demo", ["prior==1"])
    prior = pip.snapshot_plugin_refs("demo")
    pip.ensure_requirements("demo", ["candidate==2"])
    old_manifest = json.loads(Path(pip._manifest_path()).read_text())
    orphan = Path(old_manifest["packages"]["candidate"]["path"])
    real_save = pip._save_manifest
    def fail_save():
        raise OSError("injected interrupted manifest write")
    monkeypatch.setattr(pip, "_save_manifest", fail_save)
    with pytest.raises(OSError):
        pip.reconcile_plugin_refs("demo", prior)
    # Active A rollback still has the old refs on disk. A process killed here
    # leaves enough information to retry, even if the orphan dir is gone.
    assert not orphan.exists()
    assert json.loads(Path(pip._manifest_path()).read_text()) == old_manifest
    assert Path(old_manifest["packages"]["prior"]["path"]).is_dir()
    monkeypatch.setattr(pip, "_save_manifest", real_save)
    pip._manifest_cache = None  # equivalent to new interpreter reading the file
    pip.reconcile_plugin_refs("demo", prior)
    assert set(pip.installed_packages()) == {"prior"}


def test_bad_prior_and_path_alias_do_not_delete_anything(pip_engine, tmp_path, monkeypatch):
    pip = pip_engine
    pip.ensure_requirements("demo", ["prior==1"])
    prior = pip.snapshot_plugin_refs("demo")
    pip.ensure_requirements("demo", ["candidate==2"])
    before = pip.installed_packages()
    candidate = Path(before["candidate"]["path"])
    bad = {"prior": {"version": "9", "path": str(candidate)}}
    with pytest.raises(RuntimeError):
        pip.reconcile_plugin_refs("demo", bad)
    assert candidate.is_dir() and pip.installed_packages() == before
    outside = tmp_path / "outside"
    outside.mkdir()
    sentinel = outside / "do-not-delete"
    sentinel.write_text("user file")
    ghost = Path(pip._shared_libs_dir()) / "ghost" / "1"
    ghost.parent.mkdir()
    ghost.symlink_to(outside, target_is_directory=True)
    pip._manifest_cache["packages"]["ghost"] = {"version": "1", "path": str(ghost), "plugins": ["demo"]}
    with pytest.raises(RuntimeError, match="invalid managed pip package path"):
        pip.reconcile_plugin_refs("demo", prior)
    assert sentinel.read_text() == "user file" and candidate.exists()
    monkeypatch.setitem(sys.modules, "extera_utils.plugin_loader", types.SimpleNamespace(caller_plugin_id=lambda: "plugin", thread_owner=lambda: None))
    with pytest.raises(PermissionError):
        pip.reconcile_plugin_refs("demo", prior)


def test_failed_stale_cleanup_never_overlays_wheel_or_publishes_ref(pip_engine, monkeypatch):
    pip = pip_engine
    pip.ensure_requirements("other", ["prior==1"])
    previous_manifest = Path(pip._manifest_path()).read_bytes()
    stale = Path(pip._managed_package_path("candidate", "2"))
    stale.mkdir(parents=True)
    (stale / "old_module.py").write_text("stale candidate code")
    # Exercise the actual wheel installer with an in-memory archive and a mock
    # HTTP response rather than contacting PyPI or installing any real package.
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as archive:
        archive.writestr("new_module.py", "fresh candidate code")
    class Response:
        def __enter__(self):
            return self
        def __exit__(self, *exc):
            return False
        def raise_for_status(self):
            pass
        def iter_content(self, chunk_size):
            yield buffer.getvalue()
    monkeypatch.setattr(pip, "requests", types.SimpleNamespace(get=lambda *a, **k: Response(), RequestException=OSError))
    monkeypatch.setattr(pip, "_download_and_install", pip._test_real_download_and_install)
    monkeypatch.setattr(pip, "_pick_pure_wheel", lambda index, req: (pip.Version("2"), {"url": "mock://local-wheel"}))
    original_rmtree = pip.shutil.rmtree
    # Even an abnormal cleanup implementation that silently returns without
    # removing the directory must be detected before extraction.
    monkeypatch.setattr(pip.shutil, "rmtree", lambda *a, **k: None)
    with pytest.raises(RuntimeError, match="cannot clean previous pip target"):
        pip.ensure_requirements("demo", ["candidate==2"])
    assert (stale / "old_module.py").is_file() and not (stale / "new_module.py").exists()
    assert Path(pip._manifest_path()).read_bytes() == previous_manifest and str(stale) not in sys.path
    def fail_cleanup(*args, **kwargs):
        raise PermissionError("injected file cleanup denial")
    monkeypatch.setattr(pip.shutil, "rmtree", fail_cleanup)
    with pytest.raises(RuntimeError, match="cannot clean previous pip target"):
        pip.ensure_requirements("demo", ["candidate==2"])
    assert Path(pip._manifest_path()).read_bytes() == previous_manifest
    monkeypatch.setattr(pip.shutil, "rmtree", original_rmtree)
    pip.ensure_requirements("demo", ["candidate==2"])
    assert not (stale / "old_module.py").exists() and (stale / "new_module.py").is_file()
    assert pip.installed_packages()["candidate"]["plugins"] == ["demo"]
    assert pip.installed_packages()["prior"]["plugins"] == ["other"]


def _local_wheel(pip, name, version, *, metadata_name=None, metadata_version=None):
    path = Path(pip._managed_package_path(name, version))
    path.mkdir(parents=True, exist_ok=True)
    (path / "module.py").write_text("# existing wheel bytes")
    info = path / (name.replace("-", "_") + "-" + version + ".dist-info")
    info.mkdir()
    (info / "METADATA").write_text(f"Metadata-Version: 2.1\nName: {metadata_name or name}\nVersion: {metadata_version or version}\n")
    return path


def test_relocated_manifest_rebases_only_verified_local_artifacts(pip_engine, tmp_path, monkeypatch):
    pip = pip_engine
    prior = _local_wheel(pip, "prior-lib", "1.0", metadata_name="Prior_Lib")
    shared = _local_wheel(pip, "shared", "2.0")
    old_root = tmp_path / "old-data" / "plugins" / "shared_libs"
    old_path = str(old_root / "prior-lib" / "1.0")
    manifest_path = Path(pip._manifest_path())
    original = {"packages": {"prior-lib": {"version": "1.0", "path": old_path, "plugins": ["demo", "other"]},
                             "shared": {"version": "2.0", "path": str(shared), "plugins": ["other"]}}, "untouched": "keep"}
    manifest_path.write_text(json.dumps(original))
    # The historical location is merely identity text. Do not follow it,
    # even if it is now an alias of someone else's files.
    old_root.mkdir(parents=True)
    outside = tmp_path / "outside"
    outside.mkdir();(outside / "sentinel").write_text("don't touch")
    (old_root / "prior-lib").symlink_to(outside, target_is_directory=True)
    orig_realpath = pip.os.path.realpath
    def no_old_resolution(path, *args, **kwargs):
        if str(path).startswith(str(old_root)):
            raise AssertionError("old absolute pip path was resolved")
        return orig_realpath(path, *args, **kwargs)
    monkeypatch.setattr(pip.os.path, "realpath", no_old_resolution)
    pip.restore_sys_path()
    restored = json.loads(manifest_path.read_text())
    assert restored["packages"]["prior-lib"] == {"version": "1.0", "path": str(prior), "plugins": ["demo", "other"]}
    assert restored["packages"]["shared"] == original["packages"]["shared"] and restored["untouched"] == "keep"
    assert str(prior) in sys.path and str(shared) in sys.path and old_path not in sys.path
    assert (outside / "sentinel").read_text() == "don't touch"
    assert pip.snapshot_plugin_refs("demo") == {"prior-lib": {"version": "1.0", "path": str(prior)}}
    # A later runtime call cannot perform another migration in the presence
    # of a live journal. Startup is the only permitted migration boundary.
    pip._manifest_cache["packages"]["prior-lib"]["path"] = old_path
    persisted = manifest_path.read_bytes()
    with pytest.raises(RuntimeError, match="invalid managed pip package path"):
        pip.restore_sys_path()
    assert manifest_path.read_bytes() == persisted


@pytest.mark.parametrize("problem", ["missing", "wrong_name", "wrong_version", "symlink", "hardlink", "arbitrary_path", "current_missing"])
def test_relocation_refuses_incomplete_or_unsafe_ledger_without_mutation(pip_engine, tmp_path, problem):
    pip = pip_engine
    valid = _local_wheel(pip, "valid", "1.0")
    path = Path(pip._managed_package_path("trial", "2.0"))
    if problem != "missing":
        path = _local_wheel(pip, "trial", "2.0", metadata_name="wrong" if problem == "wrong_name" else None,
                            metadata_version="9.0" if problem == "wrong_version" else None)
    outside = tmp_path / "outside"
    outside.mkdir();sentinel=outside / "sentinel";sentinel.write_text("unrelated")
    if problem == "symlink":
        (path / "alias.py").symlink_to(sentinel)
    if problem == "hardlink":
        os.link(sentinel, path / "alias.py")
    old_root = tmp_path / "old-data" / "plugins" / "shared_libs"
    trial_path = str(old_root / "trial" / "2.0")
    if problem == "arbitrary_path":
        trial_path = str(outside)
    manifest = {"packages": {"valid": {"version": "1.0", "path": str(old_root / "valid" / "1.0"), "plugins": ["other"]},
                             "trial": {"version": "2.0", "path": trial_path, "plugins": ["demo"]}}}
    if problem == "current_missing":
        manifest["packages"]["missing"] = {"version": "1", "path": pip._managed_package_path("missing", "1"), "plugins": ["other"]}
    manifest_path = Path(pip._manifest_path());manifest_path.write_text(json.dumps(manifest));before=manifest_path.read_bytes()
    with pytest.raises((RuntimeError, OSError, ValueError)):
        pip.restore_sys_path()
    assert manifest_path.read_bytes() == before and not (str(valid) in sys.path or str(path) in sys.path)
    assert sentinel.read_text() == "unrelated" and valid.is_dir()
    with pytest.raises(RuntimeError):
        pip.snapshot_plugin_refs("other")
    assert manifest_path.read_bytes() == before


def test_corrupt_manifest_preserved_and_no_pip_runtime_fence(pip_engine, monkeypatch):
    pip = pip_engine
    orphan = _local_wheel(pip, "unknown", "1.0")
    manifest_path = Path(pip._manifest_path());manifest_path.write_bytes(b'{"packages":{"unknown":')
    before = manifest_path.read_bytes()
    for action in (pip.restore_sys_path, lambda: pip.snapshot_plugin_refs("demo"),
                   lambda: pip.ensure_requirements("demo", ["candidate==2"]), lambda: pip.remove_requirements("demo")):
        with pytest.raises(RuntimeError):
            action()
        assert manifest_path.read_bytes() == before and orphan.is_dir()
    # Even if the ledger became valid during a no-pip trial, every host
    # mutation entry including save/reconcile must refuse before changing refs.
    valid = {"packages": {"unknown": {"version": "1.0", "path": str(orphan), "plugins": ["other"]}}}
    manifest_path.write_text(json.dumps(valid));pip._manifest_cache=None;pip._manifest_load_error=None
    before=manifest_path.read_bytes()
    monkeypatch.setitem(sys.modules, "extera_utils.plugin_loader", types.SimpleNamespace(
        caller_plugin_id=lambda: None, thread_owner=lambda: None, pip_mutation_blocked=lambda: True))
    for action in (lambda: pip.ensure_requirements("demo", ["candidate==2"]), lambda: pip.remove_requirements("other"),
                   lambda: pip.reconcile_plugin_refs("other", {}), lambda: pip.snapshot_plugin_refs("other"), pip._save_manifest):
        with pytest.raises(RuntimeError, match="cannot mutate pip references"):
            action()
        assert manifest_path.read_bytes() == before and orphan.is_dir()


def test_pip_preserve_lease_drains_admitted_mutation_and_blocks_queued_mutators(pip_engine, monkeypatch):
    import threading
    pip = pip_engine
    token = "01234567-89ab-cdef-0123-456789abcdef"
    wrong = "01234567-89ab-cdef-0123-456789abcdee"
    pip.ensure_requirements("remove", ["orphan==1"])
    pip.ensure_requirements("keep", ["keep==1"])
    orphan = Path(pip.installed_packages()["orphan"]["path"])
    keep = Path(pip.installed_packages()["keep"]["path"])
    entered, finish, lease_attempt, lease_ready = (threading.Event() for _ in range(4))
    flag = {"blocked": False}
    monkeypatch.setitem(sys.modules, "extera_utils.plugin_loader", types.SimpleNamespace(
        caller_plugin_id=lambda: None, thread_owner=lambda: None, pip_mutation_blocked=lambda: flag["blocked"]))
    original_rmtree = pip.shutil.rmtree
    errors = []
    def drain_hook(path, *args, **kwargs):
        if Path(path) == orphan:
            # This operation has already changed in-memory refs and owns the
            # mutation lock; lease admission must wait for its durable save.
            assert not pip.begin_preserve_lease(wrong), "reentrant lease admitted mid-mutation"
            entered.set()
            assert finish.wait(5), "timed out draining admitted removal"
        return original_rmtree(path, *args, **kwargs)
    monkeypatch.setattr(pip.shutil, "rmtree", drain_hook)
    def run(action):
        try:
            action()
        except BaseException as exc:
            errors.append(exc)
    removing = threading.Thread(target=lambda: run(lambda: pip.remove_requirements("remove")))
    def acquire():
        lease_attempt.set()
        assert pip.begin_preserve_lease(token)
        flag["blocked"] = True  # Java publishes only after acquisition returns
        lease_ready.set()
    acquiring = threading.Thread(target=lambda: run(acquire))
    removing.start();assert entered.wait(5)
    acquiring.start();assert lease_attempt.wait(5)
    try:
        assert not lease_ready.is_set() and not flag["blocked"]
    finally:
        finish.set();removing.join(5);acquiring.join(5)
    assert not removing.is_alive() and not acquiring.is_alive() and not errors and lease_ready.is_set()
    assert not orphan.exists() and keep.is_dir() and set(json.loads(Path(pip._manifest_path()).read_text())["packages"]) == {"keep"}
    assert not pip.end_preserve_lease(wrong)
    flag["blocked"] = False
    assert pip.end_preserve_lease(token) and pip.end_preserve_lease(token)

    # Both mutations start while another thread holds the lock, so they cannot
    # rely on any admission observation made before the lease owns that lock.
    queued_errors = []
    waiting_remove, waiting_ensure = threading.Event(), threading.Event()
    before = Path(pip._manifest_path()).read_bytes()
    def queued(event, action):
        event.set()
        try:
            action()
        except RuntimeError as exc:
            queued_errors.append(str(exc))
    with pip._lock:
        r = threading.Thread(target=lambda: queued(waiting_remove, lambda: pip.remove_requirements("keep")))
        e = threading.Thread(target=lambda: queued(waiting_ensure, lambda: pip.ensure_requirements("new", ["new==2"])))
        r.start();e.start();assert waiting_remove.wait(5) and waiting_ensure.wait(5)
        assert pip.begin_preserve_lease(token)  # no mutation admitted yet
        # Lease itself must fence every Python thread even before Java's bit.
    r.join(5);e.join(5)
    assert not r.is_alive() and not e.is_alive() and len(queued_errors) == 2 and all("cannot mutate pip references" in x for x in queued_errors)
    assert Path(pip._manifest_path()).read_bytes() == before and keep.is_dir() and not Path(pip._managed_package_path("new", "2")).exists()
    assert pip.end_preserve_lease(token)
    pip.ensure_requirements("new", ["new==2"])
    assert set(pip.installed_packages()) == {"keep", "new"}


def _json_jar():
    configured = os.environ.get("MATERIALLESS_ORG_JSON_JAR")
    if configured and Path(configured).is_file():
        return Path(configured)
    cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    return next(cache.glob("caches/modules-2/files-2.1/org.json/json/*/*/*.jar"), None)


def test_offline_java_recovery_reconciles_real_manifest(tmp_path):
    jar = _json_jar()
    if not shutil.which("java") or jar is None:
        pytest.skip("JDK and cached org.json jar required for isolated host Java test")
    package = tmp_path / "app/exteraless/plugins"
    log_package = tmp_path / "org/telegram/messenger"
    package.mkdir(parents=True)
    log_package.mkdir(parents=True)
    shutil.copy(MAIN / "java/app/exteraless/plugins/PluginPipState.java", package)
    (package / "PluginSinkGate.java").write_text("package app.exteraless.plugins; class PluginSinkGate {static boolean plugin; static boolean refuseFromPlugin(String a,boolean trusted){return plugin;}}")
    (log_package / "FileLog.java").write_text("package org.telegram.messenger; public class FileLog {public static void e(String s,Throwable t){} public static void w(String s){}}")
    (package / "PipRecoveryTest.java").write_text(r'''
package app.exteraless.plugins;
import java.io.*;
import java.nio.file.*;
import org.json.*;
class PipRecoveryTest {
    static void expect(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    static JSONObject entry(Path root,String name,String version,String... refs)throws Exception {
        Path dir=root.resolve(name).resolve(version);Files.createDirectories(dir);Files.writeString(dir.resolve("module.py"),name);
        JSONArray array=new JSONArray();for(String r:refs)array.put(r);
        return new JSONObject().put("version",version).put("path",dir.toString()).put("plugins",array);
    }
    static void write(Path manifest,JSONObject packages)throws Exception {Files.writeString(manifest,new JSONObject().put("packages",packages).toString());}
    static JSONObject read(Path manifest)throws Exception {return new JSONObject(Files.readString(manifest)).getJSONObject("packages");}
    static void sync(File directory)throws IOException {try(var f=java.nio.channels.FileChannel.open(directory.toPath(),StandardOpenOption.READ)){f.force(true);}}
    public static void main(String[] args)throws Exception {
        Path plugins=Files.createDirectory(Path.of(args[0],"plugins")),root=Files.createDirectory(plugins.resolve("shared_libs")), manifest=root.resolve("manifest.json");
        JSONObject old=entry(root,"prior","1","demo"),shared=entry(root,"shared","1","other","demo"),candidate=entry(root,"candidate","2","demo");
        JSONObject packages=new JSONObject().put("prior",old).put("shared",shared).put("candidate",candidate);
        JSONObject prior=new JSONObject().put("prior",new JSONObject().put("version","1").put("path",old.getString("path")));
        write(manifest,packages);
        PluginPipState.reconcileDisk(plugins.toFile(),"demo",prior,PipRecoveryTest::sync);
        JSONObject after=read(manifest);
        expect(after.length()==2&&!after.has("candidate")&&after.getJSONObject("shared").getJSONArray("plugins").toString().equals("[\"other\"]"),"candidate ref or another owner retained/lost wrongly");
        expect(!Files.exists(Path.of(candidate.getString("path")))&&Files.isDirectory(Path.of(old.getString("path")))&&Files.isDirectory(Path.of(shared.getString("path"))),"orphan GC removed prior/other path");
        // Simulate process death after deleting the candidate dir but before its
        // manifest record was replaced. Active authenticated state is unchanged.
        write(manifest,packages);
        PluginPipState.reconcileDisk(plugins.toFile(),"demo",prior,PipRecoveryTest::sync);
        expect(read(manifest).length()==2,"restart after partial cleanup left candidate ref");
        // A directory fsync error after atomic replacement leaves a retryable result.
        packages.put("candidate",entry(root,"candidate","2","demo"));write(manifest,packages);
        try {PluginPipState.reconcileDisk(plugins.toFile(),"demo",prior,d->{throw new IOException("crash boundary");});throw new AssertionError("expected failure");}catch(IOException ok){}
        boolean[] verifiedSync={false};
        PluginPipState.reconcileDisk(plugins.toFile(),"demo",prior,d->{sync(d);verifiedSync[0]=true;});
        expect(verifiedSync[0]&&read(manifest).length()==2,"retry after manifest publication was not idempotent/durable");
        // A live authenticated rollback with relocated refs is not a startup
        // migration target. Fail closed and leave the manifest/artifacts intact.
        JSONObject relocated=read(manifest);JSONObject relocatedPrior=relocated.getJSONObject("prior");String currentPath=relocatedPrior.getString("path");
        relocatedPrior.put("path","/obsolete/files/plugins/shared_libs/prior/1");write(manifest,relocated);String untouched=Files.readString(manifest);
        try{PluginPipState.reconcileDisk(plugins.toFile(),"demo",prior,PipRecoveryTest::sync);throw new AssertionError("active relocated ledger was rewritten");}catch(IOException ok){}
        expect(Files.readString(manifest).equals(untouched)&&Files.isDirectory(Path.of(currentPath)),"active relocated rollback changed data");
        relocatedPrior.put("path",currentPath);write(manifest,relocated);
        // No arbitrary outside deletion from a forged package alias.
        Path outside=Files.createDirectory(Path.of(args[0],"outside"));Files.writeString(outside.resolve("sentinel"),"user");
        Path ghost=root.resolve("ghost");Files.createDirectories(ghost);Files.createSymbolicLink(ghost.resolve("1"),outside);
        packages=read(manifest);packages.put("ghost",new JSONObject().put("version","1").put("path",ghost.resolve("1").toString()).put("plugins",new JSONArray().put("demo")));write(manifest,packages);
        try {PluginPipState.reconcileDisk(plugins.toFile(),"demo",prior,PipRecoveryTest::sync);throw new AssertionError("accepted symlink");}catch(IOException ok){}
        expect(Files.readString(outside.resolve("sentinel")).equals("user")&&read(manifest).has("ghost"),"outside file or manifest touched");
        PluginSinkGate.plugin=true;
        try {PluginPipState.reconcileDisk(plugins.toFile(),"demo",prior,PipRecoveryTest::sync);throw new AssertionError("plugin could invoke offline restore");}catch(IOException ok){}
    }
}
''')
    classes = tmp_path / "classes"
    classes.mkdir()
    sources = [str(x) for x in package.glob("*.java")] + [str(x) for x in log_package.glob("*.java")]
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-cp", str(jar), "-d", str(classes), *sources], check=True)
    subprocess.run(["java", "-ea", "-cp", os.pathsep.join((str(classes),str(jar))), "app.exteraless.plugins.PipRecoveryTest", str(tmp_path)], check=True)


def test_authenticated_no_pip_snapshot_skips_only_explicit_verified_mode(tmp_path):
    """Use actual snapshot/restore methods and real journal/disk reconciliation."""
    from java_source import java_block
    jar = _json_jar()
    if not shutil.which("java") or jar is None:
        pytest.skip("JDK and cached org.json jar required for isolated host Java test")
    package = tmp_path / "app/exteraless/plugins"
    log_package = tmp_path / "org/telegram/messenger"
    package.mkdir(parents=True)
    log_package.mkdir(parents=True)
    for name in ("PluginPipState.java", "PluginReplacementJournal.java"):
        shutil.copy(MAIN / "java/app/exteraless/plugins" / name, package)
    (log_package / "FileLog.java").write_text("package org.telegram.messenger; public class FileLog {public static void e(String s,Throwable t){} public static void w(String s){}}")
    source = (MAIN / "java/app/exteraless/plugins/PluginReplacementState.java").read_text()
    methods = "\n".join(java_block(source, name) for name in (
        "static String snapshot(Context", "static void restore(Context",
        "private static void restoreEnginePreferences(", "private static void preserveForcedDisable(",
        "static boolean isForcedDisabled(",
    ))
    (package / "NoPipSnapshotTest.java").write_text(r'''
package app.exteraless.plugins;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;
class PluginSinkGate {static boolean refuseFromPlugin(String a,boolean trusted){return false;}}
class PluginGrantStore {
    static final Map<String,String> nonces=new HashMap<>();
    static boolean replacementAuthorized(String id,String nonce){return nonce.equals(nonces.get(id));}
    static String getElyxGeneration(String id){return null;}
}
class PluginPermissions {static void invalidateCache(){}}
class PluginsConstants {static final String KEY_PLUGIN_ENABLED_PREFIX="enabled_";}
class Context {final File files;Context(File f){files=f;}File getFilesDir(){return files;}}
class SharedPreferences {boolean getBoolean(String key,boolean fallback){return fallback;}SharedPreferences edit(){return this;}SharedPreferences putBoolean(String key,boolean v){return this;}boolean commit(){return true;}}
class PythonPluginsEngine {
    static final PythonPluginsEngine INSTANCE=new PythonPluginsEngine();static PythonPluginsEngine getInstance(){return INSTANCE;}
    boolean started;int restores;boolean isStarted(){return started;}
    boolean restorePipReferences(String id,String prior){restores++;return false;}
}
class PluginReplacementState {
    static void requireHost(){}static final String FORCE_DISABLED_PREFIX="force_";static final Object ENABLED_RESTORE_MONITOR=new Object();static int prefsRestored;
    static SharedPreferences engine(Context c){return new SharedPreferences();}static SharedPreferences grants(){return new SharedPreferences();}
    static SharedPreferences settings(Context c,String id){return new SharedPreferences();}static SharedPreferences metadata(Context c){return new SharedPreferences();}
    static Set<String> engineKeys(String id){return Set.of(id);}static Set<String> grantKeys(String id){return Set.of(id);}
    static JSONObject snapshot(SharedPreferences p,Set<String> keys){return new JSONObject();}
    static void restore(SharedPreferences p,JSONObject value,Set<String> keys){prefsRestored++;}
    static void restoreElyxReference(File plugins,String id,Set<String> paths,String generation){}
    static final PluginReplacementJournal.Disk DISK=new PluginReplacementJournal.Disk(){
        public void syncDirectory(File d)throws IOException{try(var channel=java.nio.channels.FileChannel.open(d.toPath(),StandardOpenOption.READ)){channel.force(true);}}
        public boolean linkInitial(File a,File b)throws IOException{try{Files.createLink(b.toPath(),a.toPath());return true;}catch(FileAlreadyExistsException e){return false;}}
        public boolean sameInitialFile(File a,File b)throws IOException{return Files.isSameFile(a.toPath(),b.toPath());}
        public String sign(byte[] data){return Base64.getEncoder().encodeToString(data);}
        public void arm(String id,String nonce){PluginGrantStore.nonces.put(id,nonce);}
        public boolean authorized(String id,String nonce){return PluginGrantStore.replacementAuthorized(id,nonce);}
        public void disarm(String id,String nonce){PluginGrantStore.nonces.remove(id);}
        public void clearOrphan(String id){PluginGrantStore.nonces.remove(id);}
    };
    // ACTUAL METHODS
}
public class NoPipSnapshotTest {
    static void expect(boolean b,String m){if(!b)throw new AssertionError(m);}
    static PluginReplacementJournal trial(File root,File plugins,String id,String state)throws Exception {
        File stage=new File(plugins.getParentFile(),"stage-"+id+".py"),target=new File(plugins,id+".py");
        Files.writeString(stage.toPath(),"candidate");byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(stage.toPath()));
        var j=PluginReplacementJournal.beginInitial(root,plugins,id,target.getName(),state,PluginReplacementState.DISK,digest);
        j.startMutation();expect(j.publishInitial(stage,target),"publish fixture");return j;
    }
    public static void main(String[] args)throws Exception {
        File files=new File(args[0]),plugins=new File(files,"plugins"),root=new File(files,"journals");
        File libs=new File(plugins,"shared_libs");expect(libs.mkdirs(),"ledger root");File manifest=new File(libs,"manifest.json");
        String corrupt="{truncated unknown refs";Files.writeString(manifest.toPath(),corrupt);Context context=new Context(files);
        for(boolean live:new boolean[]{false,true}){
            String id=live?"livepkg":"coldpkg";
            String state=PluginReplacementState.snapshot(context,id,plugins,List.of(id+".py"),null,true);JSONObject obj=new JSONObject(state);
            expect(Boolean.TRUE.equals(obj.get("pipUnchanged"))&&!obj.has("pipRefs"),"no-pip snapshot guessed an empty prior ledger");
            var j=trial(root,plugins,id,state);PythonPluginsEngine.INSTANCE.started=live;int prefsBefore=PluginReplacementState.prefsRestored;
            if(live)j.rollback(auth->PluginReplacementState.restore(context,auth));
            else PluginReplacementJournal.recoverAll(root,plugins,PluginReplacementState.DISK,auth->PluginReplacementState.restore(context,auth));
            expect(!new File(plugins,id+".py").exists()&&!new File(root,"active-"+id).exists()&&PluginReplacementState.prefsRestored>prefsBefore
                    &&PythonPluginsEngine.INSTANCE.restores==0&&Files.readString(manifest.toPath()).equals(corrupt),"explicit no-pip restore touched unreadable ledger");
        }
        // A regular authenticated prior-ref journal STILL requires exact
        // ledger recovery and remains blocked if the ledger is corrupt.
        PythonPluginsEngine.INSTANCE.started=false;String id="strictpkg";
        String state=PluginReplacementState.snapshot(context,id,plugins,List.of(id+".py"),"{}",false);
        expect(new JSONObject(state).has("pipRefs")&&!new JSONObject(state).has("pipUnchanged"),"normal journal lost pip ref snapshot");
        trial(root,plugins,id,state);int prefsBefore=PluginReplacementState.prefsRestored;
        try{PluginReplacementJournal.recoverAll(root,plugins,PluginReplacementState.DISK,auth->PluginReplacementState.restore(context,auth));throw new AssertionError("corrupt prior-ref journal was silently skipped");}catch(JSONException|IOException expected){}
        expect(new File(root,"active-"+id).isDirectory()&&PluginReplacementState.prefsRestored==prefsBefore&&Files.readString(manifest.toPath()).equals(corrupt),"strict prior-ref recovery mutated guessed state");
    }
}
'''.replace("// ACTUAL METHODS", methods))
    classes = tmp_path / "classes"
    classes.mkdir()
    sources = [str(x) for x in package.glob("*.java")] + [str(x) for x in log_package.glob("*.java")]
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-cp", str(jar), "-d", str(classes), *sources], check=True)
    subprocess.run(["java", "-ea", "-cp", os.pathsep.join((str(classes),str(jar))), "app.exteraless.plugins.NoPipSnapshotTest", str(tmp_path)], check=True)


def test_engine_uninstall_cleanup_requires_actual_controller_owner(tmp_path):
    """Actual controller and engine token methods; direct API calls cannot cleanup."""
    from java_source import java_block
    if not shutil.which("java"):
        pytest.skip("JDK required")
    controller = (MAIN / "java/app/exteraless/plugins/PluginsController.java").read_text()
    engine = (MAIN / "java/app/exteraless/plugins/PythonPluginsEngine.java").read_text()
    methods = "\n".join(java_block(controller, signature) for signature in (
        "private static final class ActiveUninstallCleanup", "String currentUninstallCleanupToken(",
        "boolean isUninstallCleanupAuthorized(", "private void cleanupUninstalledPlugin(",
    ))
    cleanup = java_block(engine, "public void uninstallPlugin(")
    harness = r'''
import java.util.concurrent.locks.ReentrantLock;
public class UninstallCleanupFixture {
    static class FileLog {static void e(String s,Throwable t){throw new AssertionError(t);}}
    static class PluginSinkGate {static boolean refuseFromPlugin(String a,boolean trusted){return false;}}
    static class PluginsController {
        final ReentrantLock lifecycleMutation=new ReentrantLock();static final PluginsController INSTANCE=new PluginsController();
        static PluginsController getInstance(){return INSTANCE;}
        volatile ActiveUninstallCleanup activeUninstallCleanup;volatile String replacingPluginId;boolean recovery,pipBlocked;
        boolean isReplacementRecoveryUnavailable(){return recovery;}boolean isPipMutationBlocked(){return pipBlocked;}
        // CONTROLLER
    }
    static class Loader {
        int calls;String priorToken;
        void callAttr(String method,String id,String token){
            PluginsController c=PluginsController.INSTANCE;
            check(method.equals("uninstall_plugin")&&c.isUninstallCleanupAuthorized(id,token)&&!c.isUninstallCleanupAuthorized("other",token)&&!c.isUninstallCleanupAuthorized(id,"wrong"),"unowned Python cleanup");
            calls++;priorToken=token;
            boolean[] crossThread={false};Thread t=new Thread(()->crossThread[0]=c.isUninstallCleanupAuthorized(id,token));t.start();try{t.join();}catch(InterruptedException e){throw new AssertionError(e);}
            check(crossThread[0],"actual synchronous callback cannot validate live token from bridge thread");
        }
    }
    static class PythonPluginsEngine {
        static final PythonPluginsEngine INSTANCE=new PythonPluginsEngine();static PythonPluginsEngine getInstance(){return INSTANCE;}
        boolean started=true;final Loader loader=new Loader();
        // ENGINE
    }
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        PluginsController c=PluginsController.INSTANCE;PythonPluginsEngine e=PythonPluginsEngine.INSTANCE;
        e.uninstallPlugin("demo");check(e.loader.calls==0,"direct engine cleanup ran");
        c.lifecycleMutation.lock();
        try{
            e.uninstallPlugin("demo");check(e.loader.calls==0,"lifecycle lock alone authorized arbitrary cleanup");
            c.cleanupUninstalledPlugin("demo");check(e.loader.calls==1&&c.activeUninstallCleanup==null,"controller cleanup lost authorization or left stale token");
            check(!c.isUninstallCleanupAuthorized("demo",e.loader.priorToken),"retired token accepted");
            c.pipBlocked=true;c.cleanupUninstalledPlugin("demo");check(e.loader.calls==1,"preservation lease allowed cleanup");c.pipBlocked=false;
            c.replacingPluginId="demo";c.cleanupUninstalledPlugin("demo");check(e.loader.calls==1,"replacement trial allowed cleanup");c.replacingPluginId=null;
        }finally{c.lifecycleMutation.unlock();}
        c.cleanupUninstalledPlugin("demo");check(e.loader.calls==1,"cleanup without actual lifecycle owner ran");
    }
}
'''.replace("// CONTROLLER", methods).replace("// ENGINE", cleanup)
    path = tmp_path / "UninstallCleanupFixture.java"
    path.write_text(harness)
    subprocess.run(["java", "-ea", str(path)], check=True, timeout=30)
