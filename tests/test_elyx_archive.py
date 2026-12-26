import importlib
import os
import shutil
import sys
import tempfile
import zipfile
from pathlib import Path

import pytest

import corpus

ARCHIVE_DIR = os.environ.get(
    "EXTERALESS_PLUGIN_ARCHIVES", "/home/coral/openExtera/plugin-corpus/archives")


@pytest.fixture(scope="module")
def archive_module():
    if corpus.PYTHON_ROOT not in sys.path:
        sys.path.insert(0, corpus.PYTHON_ROOT)
    try:
        return importlib.import_module("elyx_runtime.archive")
    except Exception as exc:
        pytest.skip(f"elyx_runtime.archive is not importable here: {exc}")


def archives_with_native():
    if not os.path.isdir(ARCHIVE_DIR):
        return []
    out = []
    for fn in sorted(os.listdir(ARCHIVE_DIR)):
        path = os.path.join(ARCHIVE_DIR, fn)
        if not (os.path.isfile(path) and zipfile.is_zipfile(path)):
            continue
        with zipfile.ZipFile(path) as z:
            libs = [n for n in z.namelist() if n.endswith(".so")]
        if libs:
            out.append((path, sorted(libs)))
    return out


def test_native_libraries_land_where_plugins_look(archive_module):
    found = archives_with_native()
    if not found:
        pytest.skip(f"no archive with native libraries in {ARCHIVE_DIR}")
    for path, libs in found:
        plugin_id = "test_" + os.path.basename(path).split(".")[0]
        root = tempfile.mkdtemp(prefix="elyx_archive_")
        try:
            plugins_dir = os.path.join(root, "plugins")
            os.makedirs(plugins_dir)
            digest, extract_dir = archive_module.extract_archive(
                path, plugins_dir, plugin_id)
            reference = archive_module.reference_dir(plugins_dir, plugin_id)
            assert os.path.isdir(reference), (
                f"{os.path.basename(path)}: nothing at {reference}; plugins build"
                f" native paths from <plugins>/ElyxPlugins/<id>, not from the"
                f" content-addressed dir {extract_dir}")
            for member in libs:
                target = os.path.join(reference, *member.split("/"))
                assert os.path.isfile(target), (
                    f"{os.path.basename(path)}: {member} missing at {target}")
            again_digest, again_dir = archive_module.extract_archive(
                path, plugins_dir, plugin_id)
            assert again_dir == extract_dir
            assert os.path.isfile(
                os.path.join(reference, *libs[0].split("/"))), (
                "the reference path must survive a reload of the same archive")
            archive_module.purge_plugin_dirs(plugins_dir, plugin_id)
            assert not os.path.exists(reference), (
                "uninstall must remove the reference path too")
        finally:
            shutil.rmtree(root, ignore_errors=True)


def _write_archive(path, members):
    with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        for name, content in members:
            archive.writestr(name, content)


def test_extract_rejects_oversized_member_before_writing(
        archive_module, monkeypatch, tmp_path):
    monkeypatch.setattr(archive_module, "MAX_ARCHIVE_MEMBER_BYTES", 32)
    archive_path = tmp_path / "oversized.elyx"
    _write_archive(archive_path, [("main.py", b"x" * 33)])
    plugins_dir = tmp_path / "plugins"
    plugins_dir.mkdir()

    with pytest.raises(archive_module.ElyxArchiveError, match="per-file limit"):
        archive_module.extract_archive(
            str(archive_path), str(plugins_dir), "oversized")

    extraction_root = plugins_dir / archive_module.EXTRACTED_DIRNAME / "oversized"
    if extraction_root.exists():
        assert not list(extraction_root.glob("**/*"))
    assert not os.path.lexists(
        archive_module.reference_dir(str(plugins_dir), "oversized"))


def test_extract_rejects_excessive_total_size(
        archive_module, monkeypatch, tmp_path):
    monkeypatch.setattr(archive_module, "MAX_ARCHIVE_MEMBER_BYTES", 64)
    monkeypatch.setattr(archive_module, "MAX_ARCHIVE_UNCOMPRESSED_BYTES", 64)
    archive_path = tmp_path / "bomb.elyx"
    _write_archive(archive_path, [
        ("first.py", b"a" * 40),
        ("second.py", b"b" * 40),
    ])
    plugins_dir = tmp_path / "plugins"
    plugins_dir.mkdir()

    with pytest.raises(archive_module.ElyxArchiveError, match="expands to more than"):
        archive_module.extract_archive(
            str(archive_path), str(plugins_dir), "bomb")


def test_extract_rejects_too_many_members(
        archive_module, monkeypatch, tmp_path):
    monkeypatch.setattr(archive_module, "MAX_ARCHIVE_MEMBERS", 2)
    archive_path = tmp_path / "too_many.elyx"
    _write_archive(archive_path, [
        ("one.py", b""),
        ("two.py", b""),
        ("three.py", b""),
    ])
    plugins_dir = tmp_path / "plugins"
    plugins_dir.mkdir()

    with pytest.raises(archive_module.ElyxArchiveError, match="entry limit"):
        archive_module.extract_archive(
            str(archive_path), str(plugins_dir), "too_many")


@pytest.fixture(scope="module")
def metadata_module():
    if corpus.PYTHON_ROOT not in sys.path:
        sys.path.insert(0, corpus.PYTHON_ROOT)
    try:
        return importlib.import_module("elyx_runtime.metadata")
    except Exception as exc:
        pytest.skip(f"elyx_runtime.metadata is not importable here: {exc}")


def test_manifest_permissions_reach_the_installer(metadata_module):
    meta = metadata_module.build_metadata({
        "id": "kangel_plugins_manager", "name": "Kangel Plugins Manager",
        "permissions": ["messages.read", "messages.send", "network", "files",
                        "intents", "settings", "hooks"]})
    assert meta["permissions_declared"] is True
    assert meta["permissions"] == ["messages.read", "messages.send", "network", "files",
                                   "intents", "settings", "hooks"]
    bare = metadata_module.build_metadata({"id": "plain_plugin", "name": "Plain"})
    assert bare["permissions_declared"] is False
    assert bare["permissions"] == []
    with pytest.raises(metadata_module.MetainfoError):
        metadata_module.build_metadata({"id": "typo_plugin", "name": "Typo",
                                        "permissions": ["netwrok"]})


def test_metadata_localization_cannot_amplify_without_bound(metadata_module):
    assert metadata_module.resolve_placeholders("{hi}", lambda k: "Привет") == "Привет"
    with pytest.raises(metadata_module.MetainfoError, match="size"):
        metadata_module.resolve_placeholders("{large}" * 100, lambda k: "x" * 32768)


def test_reviewed_snapshot_and_fresh_extraction(archive_module, tmp_path):
    import hashlib
    archive_path = tmp_path / "reviewed.elyx"
    plugins_dir = tmp_path / "plugins"
    plugins_dir.mkdir()
    _write_archive(archive_path, [("main.py", b"verified code")])
    original_digest = hashlib.sha256(archive_path.read_bytes()).hexdigest()
    with archive_module.verified_archive_snapshot(str(archive_path), str(plugins_dir)) as snapshot:
        assert snapshot[1] == original_digest
        _write_archive(archive_path, [("main.py", b"changed code!")])
        digest, extracted = archive_module.extract_archive(str(archive_path), str(plugins_dir), "reviewed",
                                                            snapshot=snapshot, fresh=True)
        assert digest == original_digest
        assert Path(extracted, "main.py").read_bytes() == b"verified code"
        Path(extracted, "main.py").write_bytes(b"dev edited code")
        pointer = digest + ":" + Path(extracted).name
        _, reused = archive_module.extract_archive(str(archive_path), str(plugins_dir), "reviewed", snapshot=snapshot, committed=pointer)
        assert reused == extracted and Path(reused, "main.py").read_bytes() == b"dev edited code"
        _, refreshed = archive_module.extract_archive(str(archive_path), str(plugins_dir), "reviewed", snapshot=snapshot, fresh=True)
        assert refreshed != extracted
        assert Path(refreshed, "main.py").read_bytes() == b"verified code"
        assert Path(extracted, "main.py").read_bytes() == b"dev edited code"


def test_reviewed_executable_manifest_includes_wheel_bytes(archive_module, tmp_path):
    import hashlib
    import io
    inner = io.BytesIO()
    with zipfile.ZipFile(inner, "w") as wheel:
        wheel.writestr("helper.py", "VALUE = 42\n")
    plugin = tmp_path / "wheel.elyx"
    _write_archive(plugin, [("main.py", "VALUE = 1\n"), ("wheels/example.whl", inner.getvalue())])
    plugins_dir = tmp_path / "plugins"
    plugins_dir.mkdir()
    with archive_module.verified_archive_snapshot(str(plugin), str(plugins_dir)) as snapshot:
        _, root = archive_module.extract_archive(str(plugin), str(plugins_dir), "example", snapshot=snapshot, fresh=True)
        # Replace extracted wheel bytes before unpack; approved snapshot still
        # yields original code/native contents, not the modified wheel.
        with zipfile.ZipFile(Path(root, "wheels/example.whl"), "w") as changed:
            changed.writestr("helper.py", "VALUE = 99\n")
        wheels = archive_module.process_wheels(root, {"wheels": "wheels"}, str(plugins_dir), "example",
                                               fresh=True, approved_snapshot=snapshot[0])
        helper = Path(wheels[0], "helper.py")
        assert helper.read_bytes() == b"VALUE = 42\n"
        helper.write_text("VALUE = 99\n")
        hashes = archive_module.reviewed_executable_hashes(snapshot[0], root, {"wheels": "wheels"}, wheels)
        assert hashes[str(helper.resolve())] == hashlib.sha256(b"VALUE = 42\n").hexdigest()
        assert hashes[str(helper.resolve())] != hashlib.sha256(helper.read_bytes()).hexdigest()


@pytest.mark.parametrize("kind", ["symlink", "hardlink"])
def test_elyx_generation_does_not_reuse_linked_legacy_tree(archive_module, tmp_path, kind):
    archive_path = tmp_path / "linked.elyx"
    plugins_dir = tmp_path / "plugins"
    plugins_dir.mkdir()
    _write_archive(archive_path, [("main.py", "VALUE = 1\n")])
    digest, old = archive_module.extract_archive(str(archive_path), str(plugins_dir), "linked")
    path = Path(old, "main.py")
    external = tmp_path / "external.py"
    external.write_text("VALUE = 2\n")
    path.unlink()
    if kind == "symlink":
        path.symlink_to(external)
    else:
        os.link(external, path)
    pointer = digest + ":" + Path(old).name
    _, rebuilt = archive_module.extract_archive(str(archive_path), str(plugins_dir), "linked", committed=pointer)
    assert rebuilt != old and Path(rebuilt, "main.py").read_text() == "VALUE = 1\n"
    assert external.read_text() == "VALUE = 2\n"


def test_elyx_no_wheels_does_not_prune_via_generation_symlink(archive_module, tmp_path):
    archive_path = tmp_path / "empty.elyx"
    plugins_dir = tmp_path / "plugins"
    plugins_dir.mkdir()
    _write_archive(archive_path, [("main.py", "VALUE = 1\n")])
    _, root = archive_module.extract_archive(str(archive_path), str(plugins_dir), "empty")
    outside = tmp_path / "outside"
    outside.mkdir()
    keep = outside / "keep.txt"
    keep.write_text("do not delete")
    libs_base = plugins_dir / archive_module.LOCAL_LIBS_DIRNAME / "empty"
    libs_base.mkdir(parents=True)
    (libs_base / Path(root).name).symlink_to(outside, target_is_directory=True)
    with pytest.raises(archive_module.ElyxArchiveError, match="symlink"):
        archive_module.process_wheels(root, {}, str(plugins_dir), "empty")
    assert keep.read_text() == "do not delete"
