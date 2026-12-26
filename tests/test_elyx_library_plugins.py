import ast
import importlib
import importlib.util
import os
import sys
import typing
import zipfile
from pathlib import Path

import pytest

import corpus

LIBRARY_ID = "zwystackprobe"

LIBRARY_FILES = {
    "refmap.yml": "metainfo: metainfo.yml\nmain: src/main.py\n",
    "metainfo.yml": (
        f"id: {LIBRARY_ID}\n"
        "name: Stack probe\n"
        "description: probe\n"
        'author: "@probe"\n'
        'version: "3.0.0"\n'
    ),
    "__init__.py": f"if __name__ == {LIBRARY_ID!r}:\n    from .src.api import *\n",
    "src/__init__.py": "",
    "src/api.py": (
        "import os\n"
        "import sys\n"
        "PLUGINS_DIR = None\n"
        f"LIBRARY_ID = {LIBRARY_ID!r}\n"
        "def caller_id():\n"
        "    index = 0\n"
        "    while True:\n"
        "        index += 1\n"
        "        try:\n"
        "            path = sys._getframe(index).f_code.co_filename\n"
        "        except ValueError:\n"
        "            return None\n"
        "        if PLUGINS_DIR not in path:\n"
        "            continue\n"
        "        if 'ElyxPlugins' in path:\n"
        "            plugin_id = path.split('ElyxPlugins' + os.sep)[1].split(os.sep)[0]\n"
        "        else:\n"
        "            plugin_id = os.path.splitext(os.path.basename(path))[0]\n"
        "        if plugin_id == LIBRARY_ID:\n"
        "            continue\n"
        "        return plugin_id\n"
        "def register():\n"
        "    return caller_id()\n"
    ),
    "src/main.py": (
        "from base_plugin import BasePlugin\n"
        f"from {LIBRARY_ID}.src import api\n"
        "class Probe(BasePlugin):\n"
        "    pass\n"
    ),
}


@pytest.fixture
def elyx(monkeypatch):
    monkeypatch.syspath_prepend(corpus.PYTHON_ROOT)
    try:
        runtime = importlib.import_module("elyx_runtime")
        importlib.import_module("base_plugin")
    except Exception as exc:
        pytest.skip(f"elyx_runtime is not importable here: {exc}")
    return runtime


def _write_archive(path, files):
    with zipfile.ZipFile(path, "w") as archive:
        for name, text in files.items():
            archive.writestr(name, text)


def test_library_frames_are_skipped_by_stack_based_plugin_ids(elyx, tmp_path):
    plugins_dir = tmp_path / "plugins"
    plugins_dir.mkdir()
    archive_path = plugins_dir / f"{LIBRARY_ID}.elyx"
    _write_archive(archive_path, LIBRARY_FILES)
    record = {}
    elyx.load_plugin_record(record, str(archive_path))
    try:
        library = sys.modules[LIBRARY_ID]
        reference = os.path.join(str(plugins_dir), "ElyxPlugins", LIBRARY_ID)
        assert library.__file__.startswith(reference + os.sep)
        assert record["module"].__file__.startswith(reference + os.sep)
        library.src.api.PLUGINS_DIR = str(plugins_dir)
        dependent = plugins_dir / "dependent_probe.py"
        dependent.write_text(f"import {LIBRARY_ID}\nRESULT = {LIBRARY_ID}.register()\n")
        spec = importlib.util.spec_from_file_location("dependent_probe", dependent)
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        assert module.RESULT == "dependent_probe"
    finally:
        elyx.unload_plugin_record(record)
    assert LIBRARY_ID not in sys.modules


def _owner_resolver(plugins_dir):
    path = Path(corpus.PYTHON_ROOT, "extera_utils", "plugin_loader.py")
    tree = ast.parse(path.read_text(encoding="utf-8"))
    wanted = {"_resolve_owner", "_installed_plugin_owner", "_ELYX_DIR_MARKERS"}
    body = []
    for node in tree.body:
        if isinstance(node, ast.FunctionDef) and node.name in wanted:
            body.append(node)
        elif isinstance(node, ast.Assign) and any(
                isinstance(target, ast.Name) and target.id in wanted for target in node.targets):
            body.append(node)
    namespace = {
        "os": os,
        "Optional": typing.Optional,
        "_owner_files": {},
        "_plugins_dir_path": lambda: plugins_dir,
    }
    exec(compile(ast.Module(body=body, type_ignores=[]), str(path), "exec"), namespace)
    return namespace["_resolve_owner"]


def test_code_under_the_elyx_reference_dir_belongs_to_its_plugin(tmp_path):
    plugins_dir = str(tmp_path / "plugins")
    resolve = _owner_resolver(plugins_dir)
    assert resolve(os.path.join(plugins_dir, "ElyxPlugins", "zwylib", "src", "main.py")) == "zwylib"
    assert resolve(os.path.join(plugins_dir, ".elyx_extracted", "zwylib", "0f", "src", "main.py")) == "zwylib"
    assert resolve(os.path.join(plugins_dir, "ElyxPlugins", "MixedCasePlugin", "src", "api.py")) == "MixedCasePlugin"
    assert resolve(os.path.join(plugins_dir, "LocalEdictor.py")) == "LocalEdictor"
    assert resolve(os.path.join(str(tmp_path), "site", "json", "__init__.py")) is None


def test_exact_review_blocks_dev_sync_and_gate_precedes_unload(elyx, monkeypatch, tmp_path):
    import hashlib
    import types
    from elyx_runtime import dev_commands
    from elyx_runtime.loader import get_state
    path = tmp_path / f"{LIBRARY_ID}.elyx"
    files = dict(LIBRARY_FILES)
    files["metainfo.yml"] += 'app_version: ">=13.1.1"\n'
    _write_archive(path, files)
    calls = []
    allowed = [True]
    def check(source, pid, digest, meta, lifecycle):
        calls.append((pid, lifecycle, meta["app_version"]))
        assert digest == hashlib.sha256(Path(source).read_bytes()).hexdigest()
        if not allowed[0]:
            raise ImportError("safe mode")
        return True
    host = types.ModuleType("extera_utils.plugin_loader")
    host._assert_execution_policy = check
    host.plugins = {LIBRARY_ID: object()}
    host.unload_plugin = lambda *args: pytest.fail("must validate before unload")
    monkeypatch.setitem(sys.modules, host.__name__, host)
    record = {"_expected_plugin_id": LIBRARY_ID}
    elyx.load_plugin_record(record, str(path))
    try:
        state = get_state(LIBRARY_ID)
        assert state.requires_exact_review
        main = Path(state.extract_dir, "src/main.py")
        original = main.read_bytes()
        result = dev_commands._cmd_changes({"plugin_id": LIBRARY_ID, "changes": [
            {"#": "deleted", "path": "src/main.py", "is_directory": False}]})
        assert not result["ok"] and "invalidate" in result["error"]
        assert main.read_bytes() == original
        allowed[0] = False
        before = []
        with pytest.raises(ImportError, match="safe mode"):
            elyx.load_plugin_record({"_expected_plugin_id": LIBRARY_ID,
                                      "_before_elyx_load": lambda: before.append(True)}, str(path))
        assert not before and get_state(LIBRARY_ID) is state
        # Actual dev reload must not unload first. The host loader supplies the
        # same gate and returns a normal structured failure.
        def rejected_reload(*args, **kwargs):
            assert kwargs == {"developer_reload_record": host.plugins[LIBRARY_ID]}
            return '{"ok":false,"error":"safe mode"}'
        host.load_plugin = rejected_reload
        result = dev_commands._reload_loaded_plugin(LIBRARY_ID)
        assert not result["reloaded"] and "safe mode" in result["errors"][0]
        assert get_state(LIBRARY_ID) is state
        assert calls[0] == (LIBRARY_ID, True, ">=13.1.1")
        assert calls[-1] == (LIBRARY_ID, True, ">=13.1.1")
    finally:
        elyx.unload_plugin_record(record)


def test_dev_mutation_lease_releases_on_rejection(elyx, monkeypatch):
    import types
    from elyx_runtime import dev_commands
    calls = []
    bridge = types.SimpleNamespace(beginDeveloperMutation=lambda pid: calls.append(("begin", pid)) or "opaque",
                                   endDeveloperMutationWithRuntime=lambda token, pid, instance: calls.append(
                                       ("publish", token, pid, instance)) or True,
                                   endDeveloperMutation=lambda token: calls.append(("end", token)))
    host = types.ModuleType("extera_utils.plugin_loader")
    host._source_policy_bridge = lambda: bridge
    host.get_plugin_instance = lambda pid: None
    monkeypatch.setitem(sys.modules, host.__name__, host)
    result = dev_commands._cmd_changes({"plugin_id": "missing", "changes": []})
    assert not result["ok"] and calls == [("begin", "missing"), ("publish", "opaque", "missing", None), ("end", "opaque")]
    calls.clear()
    result = dev_commands._reload_loaded_plugin("missing")
    assert not result["reloaded"] and calls == [("begin", "missing"), ("publish", "opaque", "missing", None), ("end", "opaque")]
