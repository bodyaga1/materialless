import sys
import types
from test_sdk_nx_port import sdk, loader, load_module

def test_alert_host_cleanup_while_owner_disabled(loader, monkeypatch):
    state={"allowed":True}
    monkeypatch.setattr(sys,"getandroidapilevel",lambda:34,raising=False)
    monkeypatch.setattr(loader,"_runtime_dispatch_bridge",types.SimpleNamespace(
        runtimeDispatchEpoch=lambda:1,
        isPluginCallbackGenerationCurrent=lambda *_:state["allowed"]))
    method=types.SimpleNamespace(getName=lambda:"onDismiss",getModifiers=lambda:0x401,
        getReturnType=lambda:types.SimpleNamespace(getName=lambda:"void"))
    interface=type("OnDismissListener",(),{"getClass":staticmethod(lambda:types.SimpleNamespace(isInterface=lambda:True,getMethods=lambda:[method]))})
    java=types.ModuleType("java");java.dynamic_proxy=lambda *args: type("Proxy",(),{});java.jclass=lambda _:interface
    monkeypatch.setitem(sys.modules,"java",java);monkeypatch.setitem(sys.modules,"java.chaquopy",types.ModuleType("java.chaquopy"))
    monkeypatch.setattr(loader,"_mirror_on_native_module",lambda *_:None);loader._install_dynamic_proxy_guard()
    alert=load_module(monkeypatch,"ui.alert")
    holder={}
    calls=[]
    class Builder:
        @property
        def __class__(self):
            if not state["allowed"]: calls.append("BAD dynamic class")
            return Builder
        def setOnPreDismissListener(self,listener):holder["listener"]=listener
        def setOnDismissListener(self,listener):holder["user_listener"]=listener
    class Weak:
        def __init__(self,value):self.value=value
        def get(self):return self.value
    monkeypatch.setattr(alert, "_Weak", Weak)
    monkeypatch.setattr(alert, "_post", lambda fn: fn())
    # User subclasses may override private helpers. Host-only cleanup must
    # never dispatch into that user code via the neutral callback exception.
    class PluginDialog(alert.AlertDialogBuilder):
        @property
        def __dict__(self):
            if not state["allowed"]: calls.append("BAD dict descriptor")
            return vars(alert.AlertDialogBuilder)["__dict__"].__get__(self, alert.AlertDialogBuilder)
        def _release_java_objects(self):calls.append("BAD virtual plugin cleanup")
    class PluginDict(dict):
        def get(self,*args):
            if not state["allowed"]: calls.append("BAD dict get")
            return super().get(*args)
        def __setitem__(self,*args):
            if not state["allowed"]: calls.append("BAD dict set")
            return super().__setitem__(*args)
    dialog=object.__new__(PluginDialog)
    genuine=PluginDict(_builder_ref=Builder(),_dialog_ref=object(),_proxies=[object()])
    vars(alert.AlertDialogBuilder)["__dict__"].__set__(dialog,genuine)
    with loader.plugin_context("alpha"):
        dialog._install_pre_dismiss_listener()
        dialog.set_on_dismiss_listener(lambda *_:calls.append("BAD ordinary user listener"))
    assert "listener" in holder and "user_listener" in holder and dialog._proxies
    state["allowed"]=False
    holder["listener"].onDismiss(None)
    holder["user_listener"].onDismiss(None)
    assert type(dict.get(genuine,"_builder_ref")) is Weak and type(dict.get(genuine,"_dialog_ref")) is Weak
    assert dict.get(genuine,"_proxies")==[] and calls==[]
