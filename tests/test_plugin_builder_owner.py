import sys
import types
import pytest
from test_sdk_nx_port import sdk, loader, load_module


@pytest.mark.parametrize("disabled_owner", ["alpha", "beta"])
@pytest.mark.parametrize("host_first", [False, True])
def test_cache_builder_owner_is_not_first_plugin(loader, monkeypatch, disabled_owner, host_first):
    state = {"epoch": 1, "disabled": set(), "floor": {}}
    monkeypatch.setattr(sys, "getandroidapilevel", lambda: 34, raising=False)
    monkeypatch.setattr(loader, '_runtime_dispatch_bridge', types.SimpleNamespace(
        runtimeDispatchEpoch=lambda: state['epoch'],
        isPluginCallbackGenerationCurrent=lambda plugin_id, epoch:
            plugin_id not in state['disabled'] and epoch >= state['floor'].get(plugin_id,0)))
    # Model Java's reflection and dynamic proxy class construction only.
    # SDK classes.py imports dynamic_proxy before plugin_loader installs either
    # dynamic-proxy or Java Object.__init_subclass__ guard. The latter is the
    # real guard path used by cached aliases in SDK code.
    class ProxyClass(type): pass
    class JavaObject: pass
    method = types.SimpleNamespace(getName=lambda:"apply", getModifiers=lambda:0x401,
             getReturnType=lambda:types.SimpleNamespace(getName=lambda:"void"))
    class DexMakerHook:
        _chaquopy_j_klass = object()
        @staticmethod
        def getClass():
            return types.SimpleNamespace(isInterface=lambda:True, getName=lambda:"ClassProxyFactory.DexMakerHook", getMethods=lambda:[method])
    def dynamic_proxy(interface, **kwargs):
        return ProxyClass('Base', (JavaObject, interface), {})
    java = types.ModuleType("java")
    java.dynamic_proxy = dynamic_proxy
    java.jclass = lambda name: JavaObject
    monkeypatch.setitem(sys.modules, 'java', java)
    native = types.ModuleType('java.chaquopy')
    native.ProxyClass = ProxyClass
    monkeypatch.setitem(sys.modules, 'java.chaquopy', native)
    monkeypatch.setattr(loader, '_mirror_on_native_module', lambda *_:None)
    monkeypatch.setattr(loader, '_proxy_class_type', None)
    # Exact shared module, not a reconstruction of its forwarding method.
    classes = load_module(monkeypatch, 'extera_utils.classes')
    monkeypatch.setattr(classes, '_dynamic_proxy', dynamic_proxy)
    monkeypatch.setattr(classes, '_FACTORY', types.SimpleNamespace(DexMakerHook=DexMakerHook))
    loader._install_dynamic_proxy_guard()
    loader._install_proxy_class_guard()
    calls = []
    def new_builder(owner):
        class Builder:
            @staticmethod
            @classes.jclassbuilder
            def build(*args):
                calls.append(owner)
        Builder.__extera_proxy_info__ = types.SimpleNamespace(builders=['build'])
        return Builder
    a, b, host_class = new_builder('alpha'), new_builder('beta'), new_builder('host')
    if host_first:
        with loader.plugin_context(None):
            host = classes._class_build_hook(host_class)
    with loader.plugin_context('alpha'):
        alpha = classes._class_build_hook(a)
    with loader.plugin_context('beta'):
        beta = classes._class_build_hook(b)
    if not host_first:
        with loader.plugin_context(None):
            host = classes._class_build_hook(host_class)
    assert type(alpha) is type(beta) is type(host)
    with loader.plugin_context('alpha'):
        alpha.apply(None, None, None, None)
    with loader.plugin_context('beta'):
        beta.apply(None, None, None, None)
    host.apply(None, None, None, None)
    assert calls == ['alpha', 'beta', 'host']
    state['disabled'].add(disabled_owner)
    state['epoch'] = state['floor'][disabled_owner] = 2
    remaining = 'beta' if disabled_owner == 'alpha' else 'alpha'
    # Synchronous actual-class generation by a remaining enabled plugin.
    # A cached owner-specific guard must not suppress the builder.
    with loader.plugin_context(remaining):
        new = classes._class_build_hook(b if remaining == 'beta' else a)
        new.apply(None, None, None, None)
    # Unrelated owner and ownerless SDK adapter remain active, while an
    # already-created disabled owner's builder fails loudly instead of
    # allowing Java to generate a silently incomplete dex class.
    host.apply(None, None, None, None)
    retired = alpha if disabled_owner == 'alpha' else beta
    with pytest.raises(PermissionError, match="disabled or retired"):
        retired.apply(None, None, None, None)
    assert calls == ['alpha','beta','host',remaining,'host']
    state['disabled'].clear()
    with pytest.raises(PermissionError, match="disabled or retired"):
        retired.apply(None, None, None, None)
    with loader.plugin_context(disabled_owner):
        current = classes._class_build_hook(a if disabled_owner == 'alpha' else b, disabled_owner)
    current.apply(None, None, None, None)
    assert calls[-1] == disabled_owner

    # A denial during the first declared builder must prevent later
    # builders and propagate to Java, not return void success.
    class RaceBuilder:
        @staticmethod
        @classes.jclassbuilder
        def first(*args):
            calls.append('first')
            state['disabled'].add(disabled_owner)
            state['floor'][disabled_owner] = state['epoch'] = 3
        @staticmethod
        @classes.jclassbuilder
        def second(*args):
            calls.append('BAD second')
    RaceBuilder.__extera_proxy_info__ = types.SimpleNamespace(builders=['first', 'second'])
    with loader.plugin_context(disabled_owner):
        race = classes._class_build_hook(RaceBuilder, disabled_owner)
    with pytest.raises(PermissionError, match="disabled or retired"):
        race.apply(None, None, None, None)
    assert calls[-1] == 'first' and 'BAD second' not in calls
    state['disabled'].clear()

    class BrokenBuilder:
        @staticmethod
        @classes.jclassbuilder
        def build(*args):
            raise RuntimeError("builder failure")
    BrokenBuilder.__extera_proxy_info__ = types.SimpleNamespace(builders=['build'])
    with loader.plugin_context(remaining):
        broken = classes._class_build_hook(BrokenBuilder, remaining)
    with pytest.raises(RuntimeError, match="builder failure"):
        broken.apply(None, None, None, None)

    # Metadata alone cannot bypass the ordinary event guard.
    forged = types.FunctionType((lambda *_: None).__code__.replace(
        co_filename=classes.__file__, co_name="apply",
        co_qualname="_class_build_hook.<locals>._ClassBuildHook.apply"), vars(classes))
    assert not loader._trusted_dex_builder_forwarder(forged)


@pytest.mark.parametrize("root_only", [False, True])
@pytest.mark.parametrize("adapter", ["direct", "sam", "gen", "gen2"])
def test_direct_dex_builder_denial_is_not_void_success(loader, monkeypatch, root_only, adapter):
    state = {"epoch": 1, "disabled": False, "floor": 1}
    monkeypatch.setattr(sys, "getandroidapilevel", lambda: 34, raising=False)
    monkeypatch.setattr(loader, "_runtime_dispatch_bridge", types.SimpleNamespace(
        runtimeDispatchEpoch=lambda: state["epoch"],
        isPluginCallbackGenerationCurrent=lambda owner, epoch:
            not state["disabled"] and epoch >= state["floor"]))
    class ProxyClass(type): pass
    class JavaObject: pass

    def interface(name):
        method = types.SimpleNamespace(getName=lambda: "apply", getModifiers=lambda: 0x401,
                                       getReturnType=lambda: types.SimpleNamespace(getName=lambda: "void"))
        return type(name.rsplit("$", 1)[-1], (), {
            "_chaquopy_j_klass": object(),
            "getClass": staticmethod(lambda: types.SimpleNamespace(
                isInterface=lambda: True, getName=lambda: name, getMethods=lambda: [method])),
        })

    dex = interface("app.exteraless.plugins.utils.ClassProxyFactory$DexMakerHook")
    ordinary = interface("example.Ordinary$VoidApply")
    def dynamic_proxy(iface, **kwargs):
        return ProxyClass("Base", (JavaObject, iface), {})
    java = types.ModuleType("java")
    java.dynamic_proxy = dynamic_proxy
    java.jclass = lambda name: JavaObject
    monkeypatch.setitem(sys.modules, "java", java)
    native = types.ModuleType("java.chaquopy")
    native.ProxyClass = ProxyClass

    class GuardedMethod:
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
    monkeypatch.setattr(loader, "_proxy_class_type", None)
    loader._install_proxy_class_guard()
    if not root_only:
        loader._install_dynamic_proxy_guard()
    calls = []
    facade = None
    if adapter in ("gen", "gen2"):
        import elyx_runtime
        facade = load_module(monkeypatch, "elyx_runtime.facade")

    def builder(iface, error=False, action=None):
        def callback(*args):
            calls.append("apply")
            if action is not None:
                action()
            if error:
                raise RuntimeError("actual builder exception")
        if adapter == "sam":
            return loader._callable_interface_proxy(iface, callback)
        if adapter == "gen":
            return facade.gen(iface, "apply")(callback)
        if adapter == "gen2":
            return facade.gen2(iface, apply=callback)()
        class Builder(java.dynamic_proxy(iface)):
            def apply(self, *args):
                return callback(*args)
        return Builder()

    with loader.plugin_context("alpha"):
        raw = builder(dex)
        event = builder(ordinary)
    raw.apply(); event.apply()
    assert calls == ["apply", "apply"]
    state["disabled"] = True
    state["floor"] = state["epoch"] = 2
    with pytest.raises(PermissionError, match="disabled or retired"):
        raw.apply()
    assert event.apply() is None
    state["disabled"] = False
    # Explicit ON does not resurrect a retained direct builder.
    with pytest.raises(PermissionError, match="disabled or retired"):
        raw.apply()
    assert calls == ["apply", "apply"]
    with loader.plugin_context("alpha"):
        current = builder(dex)
        broken = builder(dex, True)
        broken_event = builder(ordinary, True)
    current.apply()
    with pytest.raises(RuntimeError, match="actual builder exception"):
        broken.apply()
    assert broken_event.apply() is None  # ordinary event guard unchanged
    assert calls == ["apply"] * 5

    def disable_during_builder():
        state["disabled"] = True
        state["epoch"] = state["floor"] = 3

    with loader.plugin_context("alpha"):
        in_flight = builder(dex, action=disable_during_builder)
    with pytest.raises(PermissionError, match="disabled or retired"):
        in_flight.apply()
    assert calls == ["apply"] * 6
