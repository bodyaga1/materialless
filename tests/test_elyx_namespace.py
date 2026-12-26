import importlib
import json
import sys

import pytest

import corpus


@pytest.fixture
def namespace(monkeypatch):
    monkeypatch.syspath_prepend(corpus.PYTHON_ROOT)
    try:
        return importlib.import_module("elyx_runtime.namespace")
    except Exception as exc:
        pytest.skip(f"elyx_runtime.namespace is not importable here: {exc}")


def _write(root, files):
    for name, text in files.items():
        path = root.joinpath(*name.split("/"))
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)


def test_plugin_id_imports_the_plugin_root(namespace, tmp_path):
    plugin_id = "zwylibprobe"
    root = tmp_path / "extract"
    _write(root, {
        "__init__.py": f"if __name__ == {plugin_id!r}:\n    from .src.api import *\n",
        "src/api.py": "from .core import state\n__all__ = ['VALUE', 'state']\nVALUE = 42\n",
        "src/core/state.py": "loads = []\n",
        "src/main.py": (
            "import os, sys\n"
            f"from {plugin_id}.src.core import state as _state\n"
            f"import {plugin_id} as library\n"
            "package_dir = os.path.dirname(os.path.dirname(__file__))\n"
            "own = library.__file__.startswith(package_dir)\n"
            "_state.loads.append(1)\n"
        ),
    })
    namespace.register_namespace(plugin_id, str(root), [str(root)])
    try:
        main = importlib.import_module(f"{namespace.NAMESPACE_ROOT}.{plugin_id}.src.main")
        library = sys.modules[plugin_id]
        assert library.VALUE == 42
        assert main.own
        assert library.state is main._state
        assert main._state.loads == [1]
    finally:
        namespace.unregister_namespace(plugin_id)
        namespace.evict_modules(plugin_id)
    assert not [name for name in sys.modules
                if name.partition(".")[0] == plugin_id
                or name.startswith(f"{namespace.NAMESPACE_ROOT}.{plugin_id}")]
    with pytest.raises(ModuleNotFoundError):
        importlib.import_module(plugin_id)


def test_plugin_id_never_shadows_real_modules(namespace, tmp_path):
    root = tmp_path / "extract"
    _write(root, {"__init__.py": "HIJACKED = True\n"})
    namespace.register_namespace("json", str(root), [str(root)])
    try:
        sys.modules.pop("json", None)
        assert not hasattr(importlib.import_module("json"), "HIJACKED")
    finally:
        namespace.unregister_namespace("json")
        namespace.evict_modules("json")
        sys.modules["json"] = json


def test_plugin_id_wins_over_a_stale_single_file_copy(namespace, tmp_path, monkeypatch):
    plugin_id = "zwylibstale"
    plugins_dir = tmp_path / "plugins"
    root = plugins_dir / ".elyx_extracted" / plugin_id / "stamp"
    _write(plugins_dir, {f"{plugin_id}.py": "LEGACY = True\n"})
    _write(root, {
        "__init__.py": "",
        "src/core/state.py": "loads = []\n",
        "src/main.py": (
            "import os, sys\n"
            "_package_dir = os.path.dirname(os.path.dirname(sys._getframe().f_code.co_filename))\n"
            f"_stale = sys.modules.get({plugin_id!r})\n"
            "if _stale is not None and not str(getattr(_stale, '__file__', '') or '').startswith(_package_dir):\n"
            f"    for _name in [n for n in sys.modules if n == {plugin_id!r} or n.startswith({plugin_id + '.'!r})]:\n"
            "        del sys.modules[_name]\n"
            f"from {plugin_id}.src.core import state as _state\n"
        ),
    })
    monkeypatch.setattr(sys, "path", [*sys.path, str(plugins_dir)])
    assert importlib.import_module(plugin_id).LEGACY
    namespace.register_namespace(plugin_id, str(root), [str(root)], str(plugins_dir))
    try:
        main = importlib.import_module(f"{namespace.NAMESPACE_ROOT}.{plugin_id}.src.main")
        assert main._state.loads == []
        assert sys.modules[plugin_id].__file__.startswith(str(root))
    finally:
        namespace.unregister_namespace(plugin_id)
        namespace.evict_modules(plugin_id)
        sys.modules.pop(plugin_id, None)


def test_plugin_id_never_shadows_modules_outside_the_plugins_dir(namespace, tmp_path, monkeypatch):
    plugin_id = "elyxprobereal"
    plugins_dir = tmp_path / "plugins"
    site = tmp_path / "site"
    root = plugins_dir / ".elyx_extracted" / plugin_id / "stamp"
    _write(site, {f"{plugin_id}/__init__.py": "REAL = True\n"})
    _write(root, {"__init__.py": "HIJACKED = True\n"})
    monkeypatch.setattr(sys, "path", [*sys.path, str(site), str(plugins_dir)])
    namespace.register_namespace(plugin_id, str(root), [str(root)], str(plugins_dir))
    try:
        module = importlib.import_module(plugin_id)
        assert module.REAL and not hasattr(module, "HIJACKED")
    finally:
        namespace.unregister_namespace(plugin_id)
        namespace.evict_modules(plugin_id)
        sys.modules.pop(plugin_id, None)


def test_elyx_actual_loader_rejects_reload_disabled_and_changed_review(namespace, tmp_path):
    import hashlib
    plugin_id = "reviewnamespace"
    root = tmp_path / "extract"
    _write(root, {"__init__.py": "", "core.py": "VALUE = 1\n", "later.py": "VALUE = 2\n"})
    hashes = {str(path.resolve()): hashlib.sha256(path.read_bytes()).hexdigest()
              for path in root.glob("*.py")}
    allowed = [True]
    def guard(lifecycle):
        if not allowed[0]:
            raise ImportError("safe mode")
    namespace.register_namespace(plugin_id, str(root), [str(root)],
                                 execution_guard=guard, source_hashes=hashes)
    try:
        alias = importlib.import_module(f"{plugin_id}.core")
        main = importlib.import_module(f"{namespace.NAMESPACE_ROOT}.{plugin_id}.core")
        assert alias.VALUE == main.VALUE == 1
        for module in (alias, main):
            with pytest.raises(ImportError, match="manager"):
                importlib.reload(module)
        allowed[0] = False
        with pytest.raises(ImportError, match="safe mode"):
            importlib.import_module(f"{plugin_id}.later")
        allowed[0] = True
        (root / "later.py").write_text("VALUE = 3\n")
        with pytest.raises(ImportError, match="executable changed"):
            importlib.import_module(f"{namespace.NAMESPACE_ROOT}.{plugin_id}.later")
    finally:
        namespace.unregister_namespace(plugin_id)
        namespace.evict_modules(plugin_id)


def test_elyx_verified_sourceless_bytecode(namespace, tmp_path):
    import hashlib
    import py_compile
    plugin_id = "reviewbytecode"
    root = tmp_path / "extract"
    _write(root, {"__init__.py": "", "program.py": "VALUE = 7\n"})
    py_compile.compile(str(root / "program.py"), cfile=str(root / "program.pyc"), doraise=True)
    (root / "program.py").unlink()
    hashes = {str(path.resolve()): hashlib.sha256(path.read_bytes()).hexdigest()
              for path in root.glob("*") if path.is_file()}
    namespace.register_namespace(plugin_id, str(root), [str(root)],
                                 execution_guard=lambda lifecycle: None, source_hashes=hashes)
    try:
        module = importlib.import_module(f"{plugin_id}.program")
        assert module.VALUE == 7
        (root / "program.pyc").write_bytes(b"not reviewed bytecode")
        with pytest.raises(ImportError, match="executable changed"):
            importlib.import_module(f"{namespace.NAMESPACE_ROOT}.{plugin_id}.program")
    finally:
        namespace.unregister_namespace(plugin_id)
        namespace.evict_modules(plugin_id)


@pytest.mark.parametrize("flip_during", ["compile", "module"])
def test_elyx_submodule_mode_flip_not_cached(namespace, monkeypatch, tmp_path, flip_during):
    import builtins
    import types
    mode = {"safe": False, "executed": False}
    signal = types.ModuleType("elyx_submodule_policy_signal")
    def ran():
        mode["executed"] = True
        if flip_during == "module":
            mode["safe"] = True
    signal.ran = ran
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    root = tmp_path / "extract"
    _write(root, {"late.py": "import elyx_submodule_policy_signal\nelyx_submodule_policy_signal.ran()\n"})
    def guard(lifecycle):
        if mode["safe"]:
            raise ImportError("safe mode")
    namespace.register_namespace("latepolicy", str(root), [str(root)], execution_guard=guard)
    if flip_during == "compile":
        def compile_and_flip(*args, **kwargs):
            code = builtins.compile(*args, **kwargs)
            mode["safe"] = True
            return code
        monkeypatch.setattr(namespace, "compile", compile_and_flip, raising=False)
    name = f"{namespace.NAMESPACE_ROOT}.latepolicy.late"
    try:
        with pytest.raises(ImportError, match="safe mode"):
            importlib.import_module(name)
        assert mode["executed"] is (flip_during == "module")
        assert name not in sys.modules
    finally:
        namespace.unregister_namespace("latepolicy")
        namespace.evict_modules("latepolicy")


def test_elyx_custom_alias_retirement_during_final_policy_check(namespace, tmp_path):
    import types
    pid = "retiring_custom_alias"
    _write(tmp_path, {"__init__.py": """import sys, types
class CustomPackage(types.ModuleType): pass
sys.modules[__name__].__class__ = CustomPackage
"""})
    retired = []
    def guard(lifecycle):
        module = sys.modules.get(pid)
        if module is not None and type(module) is not types.ModuleType and not retired:
            # The full policy bridge can release the GIL while an already
            # entered alias finishes. Retire this namespace before its final
            # exact successful loader identity is registered.
            retired.append(module)
            namespace.unregister_namespace(pid)
            namespace.evict_modules(pid)
    namespace.register_namespace(pid, str(tmp_path), [str(tmp_path)], execution_guard=guard)
    try:
        with pytest.raises(ImportError, match="no longer registered"):
            importlib.import_module(pid)
        assert retired and pid not in sys.modules and pid not in namespace._aliases
    finally:
        namespace.unregister_namespace(pid)
        namespace.evict_modules(pid)
        sys.modules.pop(pid, None)


@pytest.mark.parametrize("late_substitute", [False, True])
def test_elyx_self_replacing_package_tracks_verified_final_identity(namespace, tmp_path, late_substitute):
    import types
    pid, sibling = "custom_replaced_alias", "cache_fixture_sibling"
    root, sibling_root = tmp_path / "custom", tmp_path / "sibling"
    _write(root, {"__init__.py": """import sys, types
class CustomPackage(types.ModuleType): pass
replacement = CustomPackage(__name__)
replacement.__dict__.update(globals())
replacement.VALUE = 42
sys.modules[__name__] = replacement
"""})
    _write(sibling_root, {"__init__.py": "VALUE = 7"})
    swaps = []
    def guard(lifecycle):
        current = sys.modules.get(pid)
        if late_substitute and current is not None and type(current) is not types.ModuleType and not swaps:
            foreign = types.ModuleType(pid)
            foreign.__spec__ = current.__spec__
            foreign.VALUE = 99
            swaps.append(foreign)
            sys.modules[pid] = foreign
    registered = namespace.register_namespace(pid, str(root), [str(root)], execution_guard=guard)
    namespace.register_namespace(sibling, str(sibling_root), [str(sibling_root)])
    try:
        regular = importlib.import_module("ElyxPlugins." + sibling)
        if late_substitute:
            # A different object installed while the final Java policy is in
            # progress must not become the loaded authority even with the
            # genuine spec or loader. Importlib cleans the failed import.
            with pytest.raises(ImportError, match="changed during final execution policy"):
                importlib.import_module(pid)
            assert swaps and pid not in sys.modules and pid not in registered._loaded
        else:
            alias = importlib.import_module(pid)
            explicit = importlib.import_module("ElyxPlugins." + pid)
            assert type(alias).__name__ == type(explicit).__name__ == "CustomPackage"
            assert alias.VALUE == explicit.VALUE == 42 and alias is not explicit
            assert registered.loaded_module(pid) is alias
            assert registered.loaded_module("ElyxPlugins." + pid) is explicit
            assert registered._initialized_module(pid) is None
            assert vars(sys.modules["ElyxPlugins"])[pid] is explicit
        namespace.unregister_namespace(pid)
        namespace.evict_modules(pid)
        assert pid not in sys.modules and "ElyxPlugins." + pid not in sys.modules
        assert pid not in vars(sys.modules["ElyxPlugins"])
        with pytest.raises(ImportError):
            importlib.import_module(pid)
        assert sys.modules["ElyxPlugins." + sibling] is regular
    finally:
        namespace.unregister_namespace(pid)
        namespace.evict_modules(pid)
        namespace.unregister_namespace(sibling)
        namespace.evict_modules(sibling)
        sys.modules.pop(pid, None)


@pytest.mark.parametrize("collision", ["json", "yaml", "base_plugin"])
def test_elyx_local_import_does_not_enforce_unclaimed_colliding_alias(namespace, tmp_path, collision):
    import importlib
    ordinary = importlib.import_module(collision)
    collided = tmp_path / "collided"
    consumer = tmp_path / "consumer"
    _write(collided, {"__init__.py": "HIJACK = True\n"})
    _write(consumer, {"main.py": f"import {collision} as actual\n"})
    def reject(*args):
        raise ImportError("colliding plugin disabled")
    first = namespace.register_namespace(collision, str(collided), [str(collided)], execution_guard=reject)
    namespace.register_namespace("consumer", str(consumer), [str(consumer)])
    try:
        assert not first.claims_id
        loaded = importlib.import_module(f"{namespace.NAMESPACE_ROOT}.consumer.main")
        assert loaded.actual is ordinary
        with pytest.raises(ImportError, match="colliding plugin disabled"):
            importlib.import_module(f"{namespace.NAMESPACE_ROOT}.{collision}")
    finally:
        for plugin_id in ("consumer",collision):
            namespace.unregister_namespace(plugin_id)
            namespace.evict_modules(plugin_id)


def test_developer_preflight_exact_sourceless_entry_and_package(namespace, tmp_path):
    import py_compile
    pid = "preflight_bytecode"
    _write(tmp_path, {"__init__.py": "ROOT = 1\n", "pkg/__init__.py": "PACKAGE = 2\n", "pkg/main.py": "VALUE = 7\n"})
    py_compile.compile(str(tmp_path / "pkg/main.py"), cfile=str(tmp_path / "pkg/main.pyc"), doraise=True)
    (tmp_path / "pkg/main.py").unlink()
    root = str(tmp_path)
    checked = namespace.preflight_entry(pid, root, [root], "pkg.main")
    prefix = "ElyxPlugins." + pid
    assert set(checked) == {prefix, prefix + ".pkg", prefix + ".pkg.main"}
    assert pid not in namespace._namespaces and prefix not in sys.modules
    registered = namespace.register_namespace(pid, root, [root], preflight_sources=checked)
    try:
        module = importlib.import_module(prefix + ".pkg.main")
        assert module.VALUE == 7
        # A different valid entry after preflight cannot quietly replace the
        # bytes whose compile success authorized retirement.
        sys.modules.pop(prefix + ".pkg.main")
        (tmp_path / "pkg/main.py").write_text("VALUE = 99\n")
        with pytest.raises(ImportError, match="changed after developer preflight"):
            importlib.import_module(prefix + ".pkg.main")
        assert prefix + ".pkg.main" not in sys.modules
    finally:
        namespace.unregister_namespace(pid)
        namespace.evict_modules(pid)
    assert not registered._loaded
    (tmp_path / "pkg/__init__.py").write_text("x = (\n")
    with pytest.raises(SyntaxError):
        namespace.preflight_entry(pid, root, [root], "pkg.main")
    assert pid not in namespace._namespaces and prefix not in sys.modules
