"""Actual SDK settings acknowledgment, storage, and developer reload paths."""
import json
import sys
import types

import pytest

from test_sdk_nx_port import sdk, loader, load_module, settings_record


def test_settings_edit_acknowledges_actual_storage_and_keeps_void_sdk(sdk, loader, monkeypatch):
    mirror = load_module(monkeypatch, 'plugin_settings')
    data, calls = {}, []
    state = {'allowed': True, 'commit': True, 'epoch': 1}
    monkeypatch.setattr(loader, '_runtime_dispatch_epoch', lambda: state['epoch'])
    monkeypatch.setattr(loader, '_runtime_dispatch_allowed',
                        lambda epoch=None, plugin_id=None: state['allowed'] and epoch == state['epoch'])

    class Bridge:
        def getSetting(self, owner, key):
            return data.get((owner, key))
        def exportSettings(self, owner):
            return json.dumps({key: value for (pid, key), value in data.items() if pid == owner})
        def setSetting(self, owner, key, raw, reload):
            calls.append(('void', owner, key, raw))
            data[owner, key] = raw
        def setSettingChecked(self, owner, key, raw, reload, epoch):
            calls.append(('checked', owner, key, raw, epoch))
            if not state['commit']:
                return False
            data[owner, key] = raw
            loader.invalidate_settings_mirror(owner)
            return True
        def writeSettingsChecked(self, owner, raw, replace, reload, epoch):
            calls.append(('bulk', owner, replace, epoch))
            if not state['commit']:
                return False
            if replace:
                for pair in list(data):
                    if pair[0] == owner:
                        del data[pair]
            data.update({(owner, key): value for key, value in json.loads(raw).items()})
            loader.invalidate_settings_mirror(owner)
            return True

    bridge = Bridge()
    monkeypatch.setattr(sdk.base, 'PythonBridge', bridge)
    monkeypatch.setattr(mirror, '_bridge', bridge)
    record = settings_record(sdk, loader, monkeypatch, [])
    instance = record.instance
    instance._exteraless_plugin_id = 'test_plugin'
    record.change_callbacks['flag'] = lambda value: calls.append(('change', value))
    edit = lambda raw, expected=instance, epoch=1: loader.try_notify_setting_changed(
        'test_plugin', 'flag', raw, expected, epoch)

    assert edit('true')
    assert data['test_plugin', 'flag'] == 'true'
    assert calls == [('checked', 'test_plugin', 'flag', 'true', 1), ('change', True)]
    state['commit'] = False
    assert not edit('false')  # actual BasePlugin swallows bridge failure
    assert data['test_plugin', 'flag'] == 'true'
    assert instance.get_setting('flag', False) is True
    assert calls[-1] == ('checked', 'test_plugin', 'flag', 'false', 1)

    n = len(calls)
    state['allowed'] = False
    assert not edit('false')
    assert len(calls) == n
    # Standalone SDK semantics remain available independently of a row edit.
    assert instance.set_setting('standalone', 5) is None
    assert data['test_plugin', 'standalone'] == '5'
    assert calls[-1] == ('void', 'test_plugin', 'standalone', '5')

    state.update(allowed=True, commit=True, epoch=2)
    assert not edit('false', epoch=1)
    assert not edit('false', expected=sdk.base.BasePlugin(), epoch=2)
    assert edit('false', epoch=2)
    assert instance.get_setting('flag', True) is False

    # A custom setter delegating to BasePlugin still has a checked write.
    instance.set_setting = lambda key, value: sdk.base.BasePlugin.set_setting(instance, key, str(value))
    assert loader.try_notify_setting_changed('test_plugin', 'flag', '7', instance, 2)
    assert json.loads(data['test_plugin', 'flag']) == '7'
    # The module-level SDK mirror goes through the same checked storage and
    # does not retain a fabricated cached value on failure.
    instance.set_setting = lambda key, value: mirror.set_setting('test_plugin', key, value)
    instance.get_setting = lambda key, default=None: mirror.get_setting('test_plugin', key, default)
    state['commit'] = False
    assert not loader.try_notify_setting_changed('test_plugin', 'flag', '42', instance, 2)
    assert instance.get_setting('flag') == '7'
    state['commit'] = True
    instance.set_setting = lambda key, value: mirror.set_all_settings('test_plugin', {key: value})
    assert edit('9', epoch=2) and json.loads(data['test_plugin', 'flag']) == 9
    assert calls[-2:] == [('bulk', 'test_plugin', True, 2), ('change', 9)]
    # An import is merge, not clear/replace, and its write is also confirmed.
    instance.set_setting = lambda key, value: instance.import_settings({key: value}, False)
    data['test_plugin', 'keep'] = '8'
    assert edit('10', epoch=2)
    assert data['test_plugin', 'keep'] == '8' and json.loads(data['test_plugin', 'flag']) == 10
    assert calls[-2:] == [('bulk', 'test_plugin', False, 2), ('change', 10)]
    # on_change normalization uses the same checked scope for its final write.
    record.change_callbacks['flag'] = lambda value: instance.import_settings({'flag': min(value, 3)}, False)
    assert edit('11', epoch=2) and json.loads(data['test_plugin', 'flag']) == 3


def test_settings_edit_custom_normalization_noop_and_record_retirement(sdk, loader, monkeypatch):
    load_module(monkeypatch, 'plugin_settings')
    state = {'allowed': True, 'value': 2, 'epoch': 1}
    callbacks = []
    monkeypatch.setattr(loader, '_runtime_dispatch_epoch', lambda: state['epoch'])
    monkeypatch.setattr(loader, '_runtime_dispatch_allowed',
                        lambda epoch=None, plugin_id=None: state['allowed'] and epoch == state['epoch'])
    record = settings_record(sdk, loader, monkeypatch, [])
    instance = record.instance
    instance.get_setting = lambda key, default=None: state['value']
    instance.set_setting = lambda key, value: state.update(value=min(5, value))
    record.change_callbacks['limit'] = lambda value: callbacks.append(value)
    edit = lambda value: loader.try_notify_setting_changed('test_plugin', 'limit', value, instance, 1)
    assert edit('8') and state['value'] == 5 and callbacks == [8]
    instance.set_setting = lambda *args: None  # custom storage rejected it
    assert not edit('3') and callbacks == [8, 3]

    # A setter entered before OFF can finish, but no stale on_change/result
    # may enter the current generation or be shown as an acknowledged edit.
    def disable(key, value):
        state.update(allowed=False, value=value)
    instance.set_setting = disable
    assert not edit('3') and state['value'] == 3 and callbacks == [8, 3]

    state['allowed'] = True
    # on_change itself may finalize an overridden store.
    instance.set_setting = lambda *args: None
    record.change_callbacks['limit'] = lambda value: state.update(value=value)
    assert edit('6') and state['value'] == 6
    record.change_callbacks['limit'] = lambda value: callbacks.append(value)
    def replace_record(key, value):
        loader.plugins['test_plugin'] = loader.PluginRecord(None, sdk.base.BasePlugin(), '')
        state['value'] = value
    instance.set_setting = replace_record
    assert not edit('4') and callbacks == [8, 3]

@pytest.mark.parametrize("kind", ["module_missing_bridge", "elyx_missing_bridge", "module_bulk_void_failure"])
def test_settings_edit_does_not_acknowledge_unpersisted_sdk_fallback(sdk, loader, monkeypatch, kind):
    monkeypatch.setattr(sys,"getandroidapilevel",lambda:34,raising=False)
    monkeypatch.setattr(loader,"_runtime_dispatch_epoch",lambda:1)
    monkeypatch.setattr(loader,"_runtime_dispatch_allowed",lambda epoch=None,plugin_id=None:epoch==1)
    mirror=load_module(monkeypatch,"plugin_settings")
    record=settings_record(sdk,loader,monkeypatch,[])
    instance=record.instance
    instance._exteraless_plugin_id="test_plugin"
    callbacks=[]
    record.change_callbacks["flag"]=lambda v:callbacks.append(v)
    durable={"flag":"false"}
    if kind=="module_missing_bridge":
        monkeypatch.setattr(mirror,"_bridge",None)
        instance.get_setting=lambda key,default=None:mirror.get_setting("test_plugin",key,default)
        instance.set_setting=lambda key,value:mirror.set_setting("test_plugin",key,value)
    elif kind=="elyx_missing_bridge":
        import elyx_runtime
        settings=load_module(monkeypatch,"elyx_runtime.settings")
        monkeypatch.setattr(settings,"PythonBridge",None)
        controller=settings.SettingsController("test_plugin")
        instance.get_setting=controller.get_setting
        instance.set_setting=controller.set_setting
    else:
        class Bridge:
            def exportSettings(self,owner):return json.dumps(durable)
            def replaceSettings(self,owner,raw):
                # Existing Java/SDK void bulk method can fail silently.
                # This fake bridge models a failed write with no persistence.
                pass
        monkeypatch.setattr(mirror,"_bridge",Bridge())
        instance.get_setting=lambda key,default=None:mirror.get_setting("test_plugin",key,default)
        instance.set_setting=lambda key,value:mirror.set_all_settings("test_plugin",{key:value})
    accepted=loader.try_notify_setting_changed("test_plugin","flag","true",instance,1)
    print(kind,"acknowledged",accepted,"getter",instance.get_setting("flag"),"durable",durable["flag"],"callbacks",callbacks)
    assert not accepted and callbacks == []
    assert durable["flag"]=="false"


def test_settings_schema_rejects_replaced_record_during_create_and_serialize(sdk, loader, monkeypatch):
    record = settings_record(sdk, loader, monkeypatch, [])
    old = record.instance
    new = sdk.base.BasePlugin()
    new.create_settings = lambda: [sdk.settings.Switch('fresh', 'Fresh', False)]
    replacement = loader.PluginRecord(None, new, '')
    old.create_settings = lambda: (loader.plugins.__setitem__('test_plugin', replacement)
                                   or [sdk.settings.Switch('retired', 'Retired', False)])
    assert loader.get_settings_json('test_plugin', 0, old) == 'null'
    assert loader.get_settings_json('test_plugin', 0, old) == 'null'
    assert json.loads(loader.get_settings_json('test_plugin', 0, new))[0]['key'] == 'fresh'
    loader.plugins['test_plugin'] = record
    old.create_settings = lambda: [sdk.settings.Switch('retired', 'Retired', False, on_change=lambda _: None)]
    old.get_setting = lambda *args: (loader.plugins.__setitem__('test_plugin', replacement) or True)
    assert loader.get_settings_json('test_plugin', 0, old) == 'null'
    assert not record.change_callbacks and not replacement.change_callbacks


def test_direct_elyx_developer_reload_publishes_actual_settings_instance(loader, monkeypatch, tmp_path):
    import zipfile
    import elyx_runtime
    from elyx_runtime import dev_commands
    monkeypatch.setattr(loader, '_install_sandbox', lambda: None)
    monkeypatch.setattr(loader, '_plugins_dir_path', lambda: str(tmp_path))
    mirror = {}
    def publish(token, plugin_id, actual):
        assert token == 'lease' and actual is loader.get_plugin_instance(plugin_id)
        mirror[plugin_id] = actual
        return True
    monkeypatch.setattr(loader, '_source_policy_bridge', lambda: types.SimpleNamespace(
        checkExecutionPolicy=lambda *args: None, requiresExactAppReview=lambda *args: False,
        beginDeveloperMutation=lambda owner: 'lease',
        endDeveloperMutationWithRuntime=publish, endDeveloperMutation=lambda _: None))
    load_module(monkeypatch, 'plugin_settings')
    pid='settings_developer_cross'
    path=tmp_path/(pid+'.elyx')
    with zipfile.ZipFile(path, 'w') as archive:
        archive.writestr('refmap.yml','metainfo: metainfo.yml\nmain: main.py\n')
        archive.writestr('metainfo.yml',f'id: {pid}\nname: Simple reload owner\n')
        archive.writestr('main.py','''from base_plugin import BasePlugin
from ui.settings import Switch
class Demo(BasePlugin):
    _value = False
    def get_setting(self, key, default=None): return self._value
    def set_setting(self, key, value, reload_settings=False): self._value=value
    def create_settings(self): return [Switch(key='flag', text='Flag', default=False)]
'''.replace('\\n','\n'))
    initial = json.loads(loader.load_plugin(str(path),pid))
    assert initial['ok'], initial
    old = mirror[pid] = loader.get_plugin_instance(pid)
    try:
        assert loader.try_notify_setting_changed(pid,'flag','true',old,0)
        result = dev_commands._cmd_changes({'plugin_id':pid,'changes':[]})
        assert result['ok'] and result['reloaded'],result
        current = loader.get_plugin_instance(pid)
        assert current is not old and mirror[pid] is current
        assert loader.get_settings_json(pid,0,old) == 'null'
        assert not loader.try_notify_setting_changed(pid,'flag','true',old,0)
        assert loader.try_notify_setting_changed(pid,'flag','true',mirror[pid],0)
        assert json.loads(loader.get_settings_json(pid,0,mirror[pid]))[0]['value'] is True
    finally:
        loader.unload_plugin(pid)
