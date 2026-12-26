"""Cross-review of a reused functional-interface forwarding class."""
import sys
import types
import pytest
from test_sdk_nx_port import sdk, loader


@pytest.mark.parametrize("disabled_owner",["alpha","beta"])
def test_reused_forwarder_uses_each_callback_owner(loader, monkeypatch, disabled_owner):
    state = {"epoch": 1, "disabled": set(), "floor": {}}
    monkeypatch.setattr(sys, "getandroidapilevel", lambda: 34, raising=False)
    monkeypatch.setattr(loader, '_runtime_dispatch_bridge', types.SimpleNamespace(
        runtimeDispatchEpoch=lambda: state['epoch'],
        isPluginCallbackGenerationCurrent=lambda plugin_id, epoch:
            plugin_id not in state['disabled'] and epoch >= state['floor'].get(plugin_id,0)))
    java = types.ModuleType("java")
    java.dynamic_proxy = lambda *interfaces, **kw: type('Proxy', (), {})
    monkeypatch.setitem(sys.modules, 'java', java)
    monkeypatch.setitem(sys.modules, 'java.chaquopy', types.ModuleType('java.chaquopy'))
    monkeypatch.setattr(loader, '_mirror_on_native_module', lambda *_:None)
    monkeypatch.setattr(loader, '_CALLABLE_INTERFACE_PROXIES', {})
    monkeypatch.setattr(loader, '_FUNCTIONAL_NAMES', {})
    monkeypatch.setattr(loader, '_proxy_defaults_cache', {})
    method = types.SimpleNamespace(getName=lambda:"run", getModifiers=lambda:0x401,
             getReturnType=lambda:types.SimpleNamespace(getName=lambda:"void"))
    class Runnable:
        @staticmethod
        def getClass():
            return types.SimpleNamespace(isInterface=lambda:True, getMethods=lambda:[method])
    loader._install_dynamic_proxy_guard()
    calls = []
    with loader.plugin_context("alpha"):
        alpha = loader._callable_interface_proxy(Runnable, lambda: calls.append("alpha"))
    with loader.plugin_context("beta"):
        beta = loader._callable_interface_proxy(Runnable, lambda: calls.append("beta"))
    assert type(alpha) is type(beta)
    alpha.run(); beta.run()
    assert calls==["alpha","beta"]
    # Even a function forged with the exact SDK globals, filename and
    # qualified name is not the actual trusted factory's nested code object.
    forged_code = (lambda *_: "forged").__code__.replace(
        co_filename=loader._SELF_FILE,
        co_qualname="_callable_interface_proxy.<locals>.forward")
    forged = types.FunctionType(forged_code, vars(loader))
    assert not loader._shared_proxy_forwarder(forged)
    with loader.plugin_context(disabled_owner):
        forged_guard = loader._guard_proxy_method(forged, "denied", "Forged")
    state["disabled"].add(disabled_owner); state["floor"][disabled_owner]=2; state["epoch"]=2
    assert forged_guard() == "denied"
    alpha.run(); beta.run()
    remaining="beta" if disabled_owner=="alpha" else "alpha"
    assert calls==["alpha","beta",remaining], "wrong owner on cached forward class"


@pytest.mark.parametrize("disabled_owner", ["alpha", "beta"])
@pytest.mark.parametrize("host_first", [False, True])
def test_shared_sdk_listener_and_elyx_facade_bind_per_instance(loader, monkeypatch, disabled_owner, host_first):
    from test_sdk_nx_port import load_module

    state = {"epoch": 1, "disabled": set(), "floor": {}}
    monkeypatch.setattr(sys, "getandroidapilevel", lambda: 34, raising=False)

    def allowed(plugin_id, epoch):
        return plugin_id not in state["disabled"] and epoch >= state["floor"].get(plugin_id, 0)

    monkeypatch.setattr(loader, "_runtime_dispatch_bridge", types.SimpleNamespace(
        runtimeDispatchEpoch=lambda: state["epoch"],
        isPluginCallbackGenerationCurrent=allowed,
        isPluginRuntimeDispatchAllowed=allowed,
    ))
    java = types.ModuleType("java")
    java.dynamic_proxy = lambda *interfaces, **kw: type("Proxy", (), {})
    monkeypatch.setitem(sys.modules, "java", java)
    native = types.ModuleType("java.chaquopy")

    class GuardedMethod:
        """Descriptor model for the otherwise unavailable native Chaquopy branch."""
        def __init__(self, fn, default, on_error):
            self.fn, self.default, self.on_error = fn, default, on_error
        def __get__(self, instance, cls):
            def call(*args, **kwargs):
                try:
                    return self.fn(instance, *args, **kwargs)
                except Exception as error:
                    self.on_error(error)
                    return self.default
            return call

    native.GuardedMethod = GuardedMethod
    monkeypatch.setitem(sys.modules, "java.chaquopy", native)
    monkeypatch.setattr(loader, "_mirror_on_native_module", lambda *_: None)
    monkeypatch.setattr(loader, "_CALLABLE_INTERFACE_PROXIES", {})
    monkeypatch.setattr(loader, "_FUNCTIONAL_NAMES", {})
    monkeypatch.setattr(loader, "_proxy_defaults_cache", {})

    def method(name, typ):
        return types.SimpleNamespace(getName=lambda: name, getModifiers=lambda: 0x401,
                                     getReturnType=lambda: types.SimpleNamespace(getName=lambda: typ))

    def iface(name, *methods):
        return type(name.rsplit("$", 1)[-1], (), {"getClass": staticmethod(
            lambda: types.SimpleNamespace(isInterface=lambda: True, getMethods=lambda: list(methods)))})

    interfaces = {
        "java.lang.Runnable": iface("Runnable", method("run", "void")),
        "android.view.View$OnClickListener": iface("Click", method("onClick", "void")),
        "android.view.View$OnLongClickListener": iface("Long", method("onLongClick", "boolean")),
        "android.view.View$OnTouchListener": iface("Touch", method("onTouch", "boolean")),
        "android.widget.SeekBar$OnSeekBarChangeListener": iface("Seek",
            method("onProgressChanged", "void"), method("onStartTrackingTouch", "void"),
            method("onStopTrackingTouch", "void")),
        "Fixture$IntCallback": iface("IntCallback", method("invoke", "int")),
        "Fixture$ImplicitInt": iface("ImplicitInt", method("invoke", "int")),
        "Fixture$Multi": iface("Multi", method("first", "void"), method("second", "boolean")),
    }
    java.jclass = interfaces.__getitem__
    loader._install_dynamic_proxy_guard()
    lifecycle = load_module(monkeypatch, "extera_utils.lifecycle")
    alpha_scope, beta_scope = lifecycle.ensure("alpha"), lifecycle.ensure("beta")
    # Static OnClick/Long classes are often imported from a plugin frame;
    # ensure that also cannot imprint a first-owner gate on the class.
    with loader.plugin_context(None if host_first else "alpha"):
        android = load_module(monkeypatch, "android_utils")
        import elyx_runtime
        facade = load_module(monkeypatch, "elyx_runtime.facade")

    calls = []

    def make(owner):
        label = owner or "host"
        def callback(name, ret=None):
            def fn(*args):
                calls.append((label, name))
                return ret
            return fn
        with loader.plugin_context(owner), lifecycle.plugin_context(owner):
            # Avoid the lifecycle alias resolving None to an unrelated active scope.
            sam = loader._callable_interface_proxy(interfaces["java.lang.Runnable"], callback("sam"))
            raw = android.R(callback("raw"))
            click = android.OnClickListener(callback("click"))
            long_click = android.OnLongClickListener(callback("long"))
            touch = android.OnTouchListener(callback("touch", True))
            seek = android.OnSeekBarChangeListener(callback("progress"), callback("start"), callback("stop"))
            gen_class = facade.gen(interfaces["Fixture$IntCallback"], "invoke", True, -7)
            generated = gen_class(callback("gen", 23))
            implicit = facade.gen(interfaces["Fixture$ImplicitInt"], "invoke", True)(callback("implicit", 19))
            multi_class = facade.gen2(interfaces["Fixture$Multi"], True,
                                      first=callback("first"), second=callback("second", True))
            multi = multi_class()
        return dict(sam=sam, raw=raw, click=click, long=long_click,
                    touch=touch, seek=seek, gen=generated, implicit=implicit, multi=multi)

    def invoke(proxies, active=True):
        proxies["sam"].run()
        proxies["raw"].run()
        proxies["click"].onClick(None)
        assert proxies["long"].onLongClick(None) is active
        assert proxies["touch"].onTouch(None, None) is active
        proxies["seek"].onProgressChanged(None, 1, True)
        proxies["seek"].onStartTrackingTouch(None)
        proxies["seek"].onStopTrackingTouch(None)
        assert proxies["gen"].invoke() == (23 if active else -7)
        assert proxies["implicit"].invoke() == (19 if active else 0)
        proxies["multi"].first()
        assert proxies["multi"].second() is active

    if host_first:
        host = make(None)
    alpha, beta = make("alpha"), make("beta")
    if not host_first:
        host = make(None)
    for name in ("sam", "raw", "click", "long", "touch", "seek", "gen", "implicit"):
        assert type(alpha[name]) is type(beta[name]) is type(host[name]), name
    for proxies in (alpha, beta, host):
        invoke(proxies)
    expected_names = ["sam", "raw", "click", "long", "touch", "progress", "start", "stop", "gen", "implicit", "first", "second"]
    assert calls == [(owner, name) for owner in ("alpha", "beta", "host") for name in expected_names]

    by_owner = {"alpha": alpha, "beta": beta}
    other = "beta" if disabled_owner == "alpha" else "alpha"
    state["disabled"].add(disabled_owner)
    state["floor"][disabled_owner] = state["epoch"] = 2
    calls.clear()
    invoke(by_owner[disabled_owner], False)
    invoke(by_owner[other])
    invoke(host)
    assert calls == [(owner, name) for owner in (other, "host") for name in expected_names]

    # Cleanup tasks have their explicit own-scope authority even after OFF,
    # and are still one-shot. Ordinary old callbacks stay retired after ON.
    scope = alpha_scope if disabled_owner == "alpha" else beta_scope
    cleanup_calls = []
    with loader.plugin_context(disabled_owner), lifecycle.cleanup_context(scope):
        cleanup_task = lifecycle.bind_task(lambda: cleanup_calls.append("cleanup"), once=True)
        cleanup_proxy = android.R(cleanup_task)
    scope.close()
    cleanup_proxy.run()
    cleanup_proxy.run()
    assert cleanup_calls == ["cleanup"]

    state["disabled"].clear()
    calls.clear()
    invoke(by_owner[disabled_owner], False)
    assert not calls
    new_scope = lifecycle.begin(disabled_owner)
    try:
        invoke(make(disabled_owner))
        assert calls == [(disabled_owner, name) for name in expected_names]
    finally:
        lifecycle.stop(disabled_owner)
    lifecycle.stop(other)
