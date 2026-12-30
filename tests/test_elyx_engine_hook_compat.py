"""Elyx libraries use the upstream engine only when the unified map misses."""
import importlib
import json
import sys
import types
import zipfile

import pytest

from test_sdk_nx_port import loader, sdk


@pytest.mark.parametrize("permitted,fail_load", [(True, False), (False, False), (True, True)])
def test_elyx_library_hook_fallback_before_java_publication(loader, sdk, monkeypatch, tmp_path,
                                                          permitted, fail_load):
    pid = "elyx_hook_probe"
    path = tmp_path / (pid + ".elyx")
    signal = types.ModuleType("elyx_hook_compat_signal")
    signal.calls = []
    signal.unhooks = []
    signal.saved = None
    signal.fail_load = fail_load

    def hook_method(owner, member, handler, priority, filters):
        assert owner == pid
        assert handler.before_hooked_method is not None
        signal.calls.append((owner, member, priority))
        return "owned-hook" if permitted else None

    monkeypatch.setattr(sdk.base, "PluginServices", types.SimpleNamespace(
        hookMethod=hook_method, unhook=signal.unhooks.append))
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(sys, "path", [*sys.path])
    # The SDK module is globally cached across fixture runs, but it resolves
    # the current host lazily instead of keeping a stale loader reference.
    shim = importlib.import_module("elyxcore._plugin_engine")
    assert shim.ElyxEngine.instance.plugins_instances.get(pid) is None
    assert not hasattr(shim.ElyxEngine.instance, "loadPlugin")
    assert not hasattr(shim.ElyxEngine.instance.plugins_instances, "__setitem__")

    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("refmap.yml", "metainfo: metainfo.yml\nmain: main.py\n")
        archive.writestr("metainfo.yml", f"id: {pid}\nname: Hook probe\n")
        archive.writestr("hooks.py", """
from elyxcore._plugin_engine import ElyxEngine
# The unified Java map is empty until this plugin's load callback returns.
def get_owner(plugin_id):
    python_map = {}
    owner = python_map.get(plugin_id)
    if owner is None:
        owner = ElyxEngine.instance.plugins_instances.get(plugin_id)
    return owner
""")
        archive.writestr("main.py", """
from base_plugin import BasePlugin
from .hooks import get_owner
import elyx_hook_compat_signal as signal

class Probe(BasePlugin):
    def on_plugin_load(self):
        assert get_owner("unrelated") is None
        assert get_owner(None) is None
        owner = get_owner(self.id)
        assert owner is not None and owner is not self
        signal.saved = owner
        signal.result = owner.hook_method("dummy-member", before=lambda p: None)
        owner.unhook_method("foreign-hook")
        if signal.fail_load:
            raise RuntimeError("rollback probe")
        if signal.result is not None:
            owner.unhook_method(signal.result)

    def on_plugin_unload(self):
        assert get_owner(self.id) is None
""")

    result = json.loads(loader.load_plugin(str(path), pid))
    assert result["ok"] is not fail_load, result
    assert signal.calls == [(pid, "dummy-member", 50)]
    assert bool(signal.result) is permitted
    assert signal.saved is not None
    assert signal.saved.hook_method("stale-member", before=lambda _: None) is None
    signal.saved.unhook_method("foreign-hook")
    assert "foreign-hook" not in signal.unhooks
    assert shim.ElyxEngine.instance.plugins_instances.get(pid) is None
    assert getattr(loader._context_state, "elyx_loading_hooks", None) is None
    if fail_load:
        assert pid not in loader.plugins
        assert "rollback probe" in result["error"]
    else:
        loader.unload_plugin(pid)
    assert signal.unhooks == (["owned-hook"] if permitted else [])
    assert shim.ElyxEngine.instance.plugins_instances.get(pid) is None


def test_elyx_hook_fallback_requires_real_caller_and_exact_loading_record(loader, monkeypatch):
    pid = "elyx_hook_probe"
    record = loader.PluginRecord(None, object(), "/unused")
    loader.plugins[pid] = record
    with loader.plugin_context(pid), loader._elyx_loading_hook_scope(pid, record):
        # A context flag alone doesn't authorize a caller lacking plugin frames.
        monkeypatch.setattr(loader, "_owner_of_frame", lambda _: None)
        assert loader._compat_elyx_hook_owner(pid) is None
        monkeypatch.setattr(loader, "_owner_of_frame", lambda _: pid)
        owner = loader._compat_elyx_hook_owner(pid)
        assert owner is not None
        loader.plugins[pid] = loader.PluginRecord(None, object(), "/other")
        assert loader._compat_elyx_hook_owner(pid) is None
        assert owner.hook_method("dummy", before=lambda _: None) is None
    assert loader._compat_elyx_hook_owner(pid, "missing") == "missing"


def test_sdk_elyxcore_namespace_is_reserved():
    from elyx_runtime import namespace
    assert "elyxcore" in namespace.RESERVED_ROOTS


def test_unified_legacy_owner_can_use_library_hook_during_start(loader, sdk, monkeypatch, tmp_path):
    pid = "legacy_hook_probe"
    path = tmp_path / (pid + ".py")
    path.write_text('''
__id__ = "legacy_hook_probe"
__name__ = "Legacy hook probe"
__description__ = "probe"
__author__ = "tester"
__version__ = "1.0"
from base_plugin import BasePlugin
from elyxcore._plugin_engine import ElyxEngine
class Probe(BasePlugin):
    def on_plugin_load(self):
        handle = ElyxEngine.instance.plugins_instances.get(self.id)
        assert handle is not None
        self.result = handle.hook_method("dummy", before=lambda p: None)
''')
    calls = []
    monkeypatch.setattr(sdk.base, "PluginServices", types.SimpleNamespace(
        hookMethod=lambda owner, member, *rest: calls.append((owner, member)) or "owned-hook",
        unhook=lambda _: None))
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(sys, "path", [*sys.path])
    result = json.loads(loader.load_plugin(str(path), pid))
    assert result["ok"], result
    assert calls == [(pid, "dummy")]
    assert loader.get_plugin_instance(pid).result == "owned-hook"
    loader.unload_plugin(pid)
