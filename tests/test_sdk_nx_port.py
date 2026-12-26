import _thread
import ast
import builtins
import contextlib
import importlib.util
import json
import re
import sys
import threading
import types
from pathlib import Path

import pytest

import corpus
import javaapi


def load_module(monkeypatch, name):
    path = Path(corpus.PYTHON_ROOT, *name.split('.')).with_suffix('.py')
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    monkeypatch.setitem(sys.modules, name, module)
    if '.' in name:
        parent, leaf = name.rsplit('.', 1)
        if parent in sys.modules:
            monkeypatch.setattr(sys.modules[parent], leaf, module, raising=False)
    spec.loader.exec_module(module)
    return module


@pytest.fixture
def sdk(monkeypatch):
    monkeypatch.syspath_prepend(corpus.PYTHON_ROOT)
    package = types.ModuleType('extera_utils')
    package.__path__ = [str(Path(corpus.PYTHON_ROOT, 'extera_utils'))]
    monkeypatch.setitem(sys.modules, 'extera_utils', package)
    loader = types.ModuleType('extera_utils.plugin_loader')
    loader.plugin_frame_owner = lambda: 'test_plugin'
    loader.java_runtime_mark = lambda owner: contextlib.nullcontext()
    monkeypatch.setitem(sys.modules, loader.__name__, loader)
    package.plugin_loader = loader
    android = types.ModuleType('android_utils')
    android.safe_call = lambda fn, *args: fn(*args)
    android.log = lambda *args: None
    android.run_on_ui_thread = lambda fn, *args: fn()

    def forbidden_proxy(*args, **kwargs):
        raise AssertionError('A Python DynamicProxy reached a Java callback path')

    android.R = forbidden_proxy
    monkeypatch.setitem(sys.modules, 'android_utils', android)
    import ui
    return types.SimpleNamespace(client=load_module(monkeypatch, 'client_utils'),
                                 base=load_module(monkeypatch, 'base_plugin'),
                                 settings=load_module(monkeypatch, 'ui.settings'),
                                 android=android, package=package)


@pytest.fixture
def loader(sdk, monkeypatch):
    pip = types.ModuleType('pip_controller')
    pip.restore_sys_path = lambda: None
    monkeypatch.setitem(sys.modules, 'pip_controller', pip)
    path = Path(corpus.PYTHON_ROOT, 'extera_utils/plugin_loader.py')
    tree = ast.parse(path.read_text())
    tree.body = [node for node in tree.body if not (
        isinstance(node, ast.Expr) and isinstance(node.value, ast.Call)
        and isinstance(node.value.func, ast.Name) and node.value.func.id == '_install_sandbox')]
    spec = importlib.util.spec_from_file_location('extera_utils.plugin_loader', path)
    module = importlib.util.module_from_spec(spec)
    monkeypatch.setitem(sys.modules, module.__name__, module)
    sdk.package.plugin_loader = module
    exec(compile(tree, str(path), 'exec'), module.__dict__)
    return module


@pytest.mark.parametrize('entry', ['directory', 'settings'])
def test_java_bridge_import_does_not_reenter_plugin_directory(sdk, loader, monkeypatch,
                                                            tmp_path, entry):
    files = load_module(monkeypatch, 'file_utils')
    native = types.ModuleType('app.exteraless.plugins')
    calls = []
    directory = str(tmp_path)
    native.PythonBridge = types.SimpleNamespace(
        getPluginsDir=lambda: (calls.append(directory), directory)[1])
    original = builtins.__import__

    def java_import(name, globals=None, locals=None, fromlist=(), level=0):
        if name == native.__name__:
            return native
        return original(name, globals, locals, fromlist, level)

    monkeypatch.delitem(sys.modules, 'app', raising=False)
    monkeypatch.setattr(loader, '_original_import', java_import)
    monkeypatch.setattr(loader, '_unsafe_mode', False)
    plugin = sdk.base.BasePlugin()
    plugin.create_settings = lambda: [sdk.settings.Header(files.get_plugins_dir())]
    monkeypatch.setitem(loader.plugins, 'test_plugin', loader.PluginRecord(None, plugin, ''))
    with monkeypatch.context() as imports:
        imports.setattr(builtins, '__import__', loader._sandboxed_import)
        if entry == 'directory':
            result = files.get_plugins_dir()
        else:
            result = json.loads(loader.get_settings_json('test_plugin'))[0]['text']
    assert result == directory
    assert calls == [directory]


@pytest.mark.parametrize('name', ['app.exteraless.plugins', 'dalvik.system', 'kotlinx.coroutines'])
def test_import_module_java_packages_does_not_probe_neighbour_plugins(loader, monkeypatch, name):
    module = types.ModuleType(name)
    probes = []
    monkeypatch.delitem(sys.modules, name.partition('.')[0], raising=False)
    monkeypatch.setattr(loader, '_unsafe_mode', False)
    monkeypatch.setattr(loader, '_plugins_dir_path', lambda: probes.append(name))
    monkeypatch.setattr(loader, '_original_import_module', lambda *args: module)
    assert loader._sandboxed_import_module(name) is module
    assert probes == []


def test_library_imported_by_an_earlier_plugin_sees_no_importer_frames(loader, monkeypatch, tmp_path):
    (tmp_path / 'shared_library.py').write_text(
        'import os\n'
        'import sys\n'
        '\n'
        '\n'
        'def _owner():\n'
        '    index = 0\n'
        '    while True:\n'
        '        index += 1\n'
        '        try:\n'
        '            path = sys._getframe(index).f_code.co_filename\n'
        '        except ValueError:\n'
        '            return "shared_library"\n'
        '        if os.path.dirname(path) == os.path.dirname(__file__) and path != __file__:\n'
        '            return os.path.splitext(os.path.basename(path))[0]\n'
        '\n'
        '\n'
        'OWNER = _owner()\n')
    consumer = tmp_path / 'consumer_plugin.py'
    consumer.write_text(
        '__id__ = "consumer_plugin"\n'
        '__name__ = "Consumer"\n'
        '\n'
        'from base_plugin import BasePlugin\n'
        '\n'
        'try:\n'
        '    import shared_library\n'
        'except Exception:\n'
        '    shared_library = None\n'
        '\n'
        '\n'
        'class ConsumerPlugin(BasePlugin):\n'
        '    pass\n')
    for name in ('consumer_plugin', 'shared_library'):
        monkeypatch.setitem(sys.modules, name, None)
        monkeypatch.delitem(sys.modules, name)
    monkeypatch.setattr(sys, 'path', [*sys.path])
    monkeypatch.setattr(loader, '_install_sandbox', lambda: None)
    monkeypatch.setattr(loader, '_plugins_dir_path', lambda: str(tmp_path))
    result = json.loads(loader.load_plugin(str(consumer), 'consumer_plugin'))
    assert result['ok'], result['error']
    assert sys.modules['shared_library'].OWNER == 'shared_library'


def test_loaded_plugin_instance_carries_its_metadata(loader, monkeypatch, tmp_path):
    plugin = tmp_path / 'described_plugin.py'
    plugin.write_text(
        '__id__ = "described_plugin"\n'
        '__name__ = "Described"\n'
        '__description__ = "Keeps its metadata"\n'
        '__author__ = "@someone"\n'
        '__version__ = "2.1b"\n'
        '__icon__ = "pack/3"\n'
        '\n'
        'from base_plugin import BasePlugin\n'
        '\n'
        '\n'
        'class DescribedPlugin(BasePlugin):\n'
        '    pass\n')
    monkeypatch.setitem(sys.modules, 'described_plugin', None)
    monkeypatch.delitem(sys.modules, 'described_plugin')
    monkeypatch.setattr(sys, 'path', [*sys.path])
    monkeypatch.setattr(loader, '_install_sandbox', lambda: None)
    monkeypatch.setattr(loader, '_plugins_dir_path', lambda: str(tmp_path))
    result = json.loads(loader.load_plugin(str(plugin), 'described_plugin'))
    assert result['ok'], result['error']
    instance = loader.plugins['described_plugin'].instance
    assert (instance.id, instance.name, instance.description, instance.author,
            instance.version, instance.icon) == (
        'described_plugin', 'Described', 'Keeps its metadata', '@someone', '2.1b', 'pack/3')
    assert 'b' in instance.version
    assert instance.requirements == []


def test_plugin_instance_is_enabled_until_unloaded(loader, monkeypatch, tmp_path):
    plugin = tmp_path / 'flag_plugin.py'
    plugin.write_text(
        '__id__ = "flag_plugin"\n'
        '__name__ = "Flag"\n'
        '\n'
        'from base_plugin import BasePlugin\n'
        '\n'
        '\n'
        'class FlagPlugin(BasePlugin):\n'
        '    pass\n')
    own = tmp_path / 'own_flag_plugin.py'
    own.write_text(
        '__id__ = "own_flag_plugin"\n'
        '__name__ = "Own flag"\n'
        '\n'
        'from base_plugin import BasePlugin\n'
        '\n'
        '\n'
        'class OwnFlagPlugin(BasePlugin):\n'
        '    def on_plugin_load(self):\n'
        '        self.enabled = "custom"\n')
    for name in ('flag_plugin', 'own_flag_plugin'):
        monkeypatch.setitem(sys.modules, name, None)
        monkeypatch.delitem(sys.modules, name)
    monkeypatch.setattr(sys, 'path', [*sys.path])
    monkeypatch.setattr(loader, '_install_sandbox', lambda: None)
    monkeypatch.setattr(loader, '_plugins_dir_path', lambda: str(tmp_path))
    for path, plugin_id in ((plugin, 'flag_plugin'), (own, 'own_flag_plugin')):
        result = json.loads(loader.load_plugin(str(path), plugin_id))
        assert result['ok'], result['error']
    instance = loader.plugins['flag_plugin'].instance
    own_instance = loader.plugins['own_flag_plugin'].instance
    assert instance.enabled is True
    assert own_instance.enabled == 'custom'
    loader.unload_plugin('flag_plugin')
    loader.unload_plugin('own_flag_plugin')
    assert instance.enabled is False
    assert own_instance.enabled == 'custom'


def test_base_hook_built_from_callbacks_exposes_hook_methods(sdk):
    seen = []
    before_only = sdk.base.BaseHook(None, before=lambda param: seen.append(('before', param)),
                                    after=None, before_filters=None, after_filters=None)
    before_only.before_hooked_method('p1')
    assert seen == [('before', 'p1')]
    assert not hasattr(before_only, 'after_hooked_method')
    after_only = sdk.base.BaseHook(None, after=lambda param: seen.append(('after', param)))
    after_only.after_hooked_method('p2')
    assert seen[-1] == ('after', 'p2')
    assert not hasattr(after_only, 'before_hooked_method')

    class Subclassed(sdk.base.MethodHook):
        def __init__(self, marker):
            super().__init__()
            self.marker = marker

    hook = Subclassed('m')
    assert hook.marker == 'm'
    assert hook.before_hooked_method('x') is None


def test_bind_hook_skips_sides_left_to_method_hook(sdk):
    seen = []

    class AfterOnly(sdk.base.MethodHook):
        def after_hooked_method(self, param):
            seen.append(param.result)

    hook = AfterOnly()
    assert sdk.base.bind_hook(hook, 'before_hooked_method') is None
    after = sdk.base.bind_hook(hook, 'after_hooked_method', 7)
    after(types.SimpleNamespace(getResult=lambda: 'r'))
    assert seen == ['r']

    functional = sdk.base.BaseHook(before=lambda param: seen.append('before'))
    sdk.base.bind_hook(functional, 'before_hooked_method')(object())
    assert seen[-1] == 'before'
    assert sdk.base.bind_hook(functional, 'after_hooked_method') is None
    assert sdk.base.bind_hook(sdk.base.MethodReplacement(), 'replace_hooked_method') is not None

    profile = sys.modules['extera_utils.hook_profile']
    profile.start()
    try:
        after(types.SimpleNamespace(getResult=lambda: 'p'))
        assert json.loads(profile.snapshot())['hooks']['7'][0] == 1
    finally:
        profile.stop()


def test_tuple_hook_lists_methods_of_the_java_class(sdk, monkeypatch):
    seen = []

    class JavaClass:
        def getDeclaredMethods(self):
            seen.append('getDeclaredMethods')
            return []

    class ChatMessageCell:
        @staticmethod
        def getClass():
            return JavaClass()

    java = types.ModuleType('java')
    java.jclass = lambda name: JavaClass
    monkeypatch.setitem(sys.modules, 'java', java)
    hook_utils = load_module(monkeypatch, 'hook_utils')
    monkeypatch.setattr(hook_utils, '_class_type', None)
    plugin = sdk.base.BasePlugin()
    assert plugin.hook_method((ChatMessageCell, 'drawBackgroundInternal'), lambda param: None) is None
    assert seen == ['getDeclaredMethods']


def test_thread_state_pin_keeps_only_foreign_thread_states(sdk, monkeypatch):
    state = load_module(monkeypatch, 'extera_utils.thread_state')
    assert state.pin() is True
    assert state._ensure is None

    results = []
    done = threading.Event()

    def foreign():
        results.append(state.pin())
        done.set()

    _thread.start_new_thread(foreign, ())
    assert done.wait(5)
    assert results == [True]
    assert callable(state._ensure)


def test_first_sdk_import_and_permission_lookup_do_not_reenter(loader, monkeypatch, tmp_path):
    native = types.ModuleType('app.exteraless.plugins')
    permissions, imports = [], []
    directory = str(tmp_path)
    native.PythonBridge = types.SimpleNamespace(
        getPluginsDir=lambda: directory,
        isUnsafeMode=lambda: (permissions.append(False), False)[1])
    original = builtins.__import__

    def java_import(name, globals=None, locals=None, fromlist=(), level=0):
        if name in ('app.exteraless.plugins', 'file_utils'):
            imports.append(name)
        if name == native.__name__:
            return native
        return original(name, globals, locals, fromlist, level)

    monkeypatch.delitem(sys.modules, 'app', raising=False)
    monkeypatch.delitem(sys.modules, 'file_utils', raising=False)
    monkeypatch.setattr(loader, '_original_import', java_import)
    with monkeypatch.context() as patch:
        patch.setattr(builtins, '__import__', loader._sandboxed_import)
        mode = loader.unsafe_mode()
        result = loader._plugins_dir_path()
    assert result == directory
    assert mode is False
    assert permissions == [False]
    assert imports == ['app.exteraless.plugins', 'file_utils', 'app.exteraless.plugins']


def test_settings_error_names_the_recursion_cycle(sdk, loader, monkeypatch):
    def ping(depth):
        return pong(depth + 1)

    def pong(depth):
        return ping(depth + 1)

    plugin = sdk.base.BasePlugin()
    plugin.create_settings = lambda: ping(0)
    monkeypatch.setitem(loader.plugins, 'test_plugin', loader.PluginRecord(None, plugin, ''))
    text = json.loads(loader.get_settings_json('test_plugin'))[0]['text']
    summary, cycle = text.split('\n\n', 1)
    assert summary.startswith('create_settings() failed: RecursionError')
    assert sorted(line.rsplit(' ', 1)[1] for line in cycle.splitlines()) == ['ping', 'pong']


def test_requests_keep_the_java_delegate_path(sdk, monkeypatch):
    sent, received = [], []
    monkeypatch.setattr(sdk.client, '_require', lambda *args: None)
    monkeypatch.setattr(sdk.client, 'RequestCallback', sdk.android.R)
    services = types.SimpleNamespace(sendRequest=lambda *args: (sent.append(args), 99)[1])
    monkeypatch.setattr(sdk.client, '_plugin_services', lambda: services)
    request = object()
    token = sdk.client.send_request(request, lambda response, error: received.append(
        (response, error, sdk.client.get_hook_account())), account=2)
    assert token == 99 and sent[0][:2] == (2, request)
    sent[0][2]('response', None)
    assert received == [('response', None, 2)]
    assert sdk.client.get_hook_account() is None


def test_background_tasks_keep_the_java_runnable_path(sdk, monkeypatch):
    queued, calls = [], []
    queue = object()
    monkeypatch.setattr(sdk.client, 'get_queue_by_name', lambda name: queue)
    monkeypatch.setattr(sdk.client, '_plugin_services', lambda: types.SimpleNamespace(
        postRunnable=lambda *args: queued.append(args)))
    with sdk.client.hook_scope(3):
        result = sdk.client.run_on_queue(lambda: calls.append(sdk.client.get_hook_account()), delay=10)
    lifecycle = sys.modules['extera_utils.lifecycle']
    assert isinstance(result, lifecycle.ManagedCallback) and hasattr(result, "cancel") and queued[0][0] is queue and queued[0][2] == 10
    queued[0][1]()
    assert calls == [3]


def test_text_sending_is_still_marshaled_to_the_ui_thread(sdk, monkeypatch):
    queued, sent = [], []
    params = object()
    monkeypatch.setattr(sdk.client, '_require', lambda *args: None)
    monkeypatch.setattr(sdk.client, '_new_text_params', lambda *args: params)
    monkeypatch.setattr(sdk.client, '_send_on_ui_thread', queued.append)
    monkeypatch.setattr(sdk.client, 'get_send_messages_helper', lambda account: types.SimpleNamespace(sendMessage=sent.append))
    sdk.client.send_text(123, 'text', account=1)
    assert sent == [] and len(queued) == 1
    queued[0]()
    assert sent == [params]


def test_send_message_turns_a_params_dict_into_a_java_hash_map(sdk, monkeypatch):
    class FakeHashMap(dict):
        def put(self, key, value):
            self[key] = value

    class FakeArrayList(list):
        def add(self, item):
            self.append(item)

    classes = {
        'org.telegram.messenger.SendMessagesHelper$SendMessageParams': types.SimpleNamespace(
            of=lambda text, peer: types.SimpleNamespace(message=text, peer=peer)),
        'java.util.HashMap': FakeHashMap,
        'java.util.ArrayList': FakeArrayList,
    }
    queued, sent = [], []
    monkeypatch.setattr(sdk.client, '_require', lambda *args: None)
    monkeypatch.setattr(sdk.client, '_jclass', classes.__getitem__)
    monkeypatch.setattr(sdk.client, '_send_on_ui_thread', queued.append)
    monkeypatch.setattr(sdk.client, 'get_send_messages_helper', lambda account: types.SimpleNamespace(sendMessage=sent.append))
    sdk.client.send_message({
        'peer': 5,
        'message': 'text',
        'entities': ['bold'],
        'params': {'kpm_inline': '1', 'kpm_version': 153, 'skipped': None},
    }, account=0)
    queued[0]()
    params = sent[0].params
    assert isinstance(params, FakeHashMap)
    assert params == {'kpm_inline': '1', 'kpm_version': '153'}
    assert isinstance(sent[0].entities, FakeArrayList) and sent[0].entities == ['bold']


def test_send_message_with_media_does_not_become_a_text_message(sdk, monkeypatch):
    classes = {
        'org.telegram.messenger.SendMessagesHelper$SendMessageParams': types.SimpleNamespace(
            of=lambda text, peer: types.SimpleNamespace(message=text, peer=peer)),
    }
    queued, sent = [], []
    monkeypatch.setattr(sdk.client, '_require', lambda *args: None)
    monkeypatch.setattr(sdk.client, '_jclass', classes.__getitem__)
    monkeypatch.setattr(sdk.client, '_send_on_ui_thread', queued.append)
    monkeypatch.setattr(sdk.client, 'get_send_messages_helper', lambda account: types.SimpleNamespace(sendMessage=sent.append))
    photo = object()
    sdk.client.send_message({'peer': 5, 'photo': photo, 'path': '/quote.png'}, account=0)
    sdk.client.send_message({'peer': 5, 'photo': photo, 'path': '/quote.png', 'caption': 'hi'}, account=0)
    sdk.client.send_message({'peer': 5, 'message': 'text'}, account=0)
    for run in queued:
        run()
    assert sent[0].message is None and sent[0].photo is photo and sent[0].path == '/quote.png'
    assert sent[1].message is None and sent[1].caption == 'hi'
    assert sent[2].message == 'text'


def test_bulletin_buttons_keep_java_owned_runnables(sdk, monkeypatch):
    native = types.ModuleType('app.exteraless.plugins')
    runnable = object()
    native.PluginServices = types.SimpleNamespace(runnable=lambda fn: runnable)
    monkeypatch.setitem(sys.modules, native.__name__, native)
    bulletin = load_module(monkeypatch, 'ui.bulletin')
    calls = []
    monkeypatch.setattr(bulletin, '_show', lambda make, fallback: make())
    monkeypatch.setattr(bulletin, '_factory', lambda fragment: types.SimpleNamespace(createSimpleBulletin=lambda *args: calls.append(args)))
    bulletin.BulletinHelper.show_with_button('text', 1, 'button', lambda: None)
    assert calls[0][-1] is runnable


def test_slider_preserves_its_range_in_settings_json(sdk, loader):
    slider = sdk.settings.Slider('alpha', 'Alpha', default=5, min=0, max=10, step=2)
    assert slider.normalize(5) == 6
    assert slider.normalize(100) == 10
    assert slider.normalize(float('nan')) == 6
    with pytest.raises(ValueError):
        sdk.settings.Slider('bad', 'Bad', min=10, max=0)
    record = loader.PluginRecord(None, sdk.base.BasePlugin(), '')
    row = loader._serialize_setting_item(slider, record)
    assert row['type'] == 'slider' and row['value'] == 6 and row['step'] == 2


@pytest.mark.parametrize('low, high, step, value, result', [
    (0, 10, 3, 10, 10), (0, 10, 3, 9.6, 10), (0, 10, 3, 9.3, 9),
    (0, 1, 5, 1, 1), (-5, -1, 3, -1, -1), (0, 1, .1, .3, .3),
    (0, 1, .1, .15, .2), (-1, 1, .1, -.95, -.9),
])
def test_slider_value_survives_reopening(sdk, loader, low, high, step, value, result):
    slider = sdk.settings.Slider('size', 'Size', default=value, min=low, max=high, step=step)
    record = loader.PluginRecord(None, sdk.base.BasePlugin(), '')
    row = loader._serialize_setting_item(slider, record)
    assert row['value'] == result
    assert slider.normalize(row['value']) == result


def test_slider_selects_nearest_tick_and_stays_there(sdk):
    for minimum in (-12, 0, 7):
        for span in range(1, 18):
            maximum = minimum + span
            for step in range(1, 12):
                ticks = [*range(minimum, maximum, step), maximum]
                slider = sdk.settings.Slider('size', 'Size', min=minimum / 10, max=maximum / 10, step=step / 10)
                for half in range(2 * minimum - 1, 2 * maximum + 2):
                    expected = min(ticks, key=lambda tick: (abs(tick * 2 - half), -tick))
                    actual = slider.normalize(half / 20)
                    assert actual == expected / 10, (minimum, maximum, step, half)
                    assert slider.normalize(actual) == actual


def test_short_menu_form_retains_the_callback(sdk, monkeypatch):
    monkeypatch.setattr(sdk.base, 'PythonBridge', None)
    plugin = sdk.base.BasePlugin()
    callback = lambda context: None
    assert plugin.add_menu_item(plugin.MenuType.CHAT_CONTEXT, 'Action', on_click=callback, item_id='action') == 'action'
    assert plugin._exteraless_menu_callbacks['action'] is callback
    assert plugin.MenuType.CHAT_CONTEXT == sdk.base.MenuItemType.MESSAGE_CONTEXT_MENU
    with pytest.raises(TypeError):
        plugin.add_menu_item(sdk.base.MenuItemData(plugin.MenuType.CHAT_CONTEXT, 'Action', callback), text='conflict')


@pytest.mark.parametrize('field', ['params', 'request', 'response', 'update', 'updates'])
def test_generic_hook_result_keeps_the_replacement(sdk, loader, field):
    replacement = object()
    result = loader._dispatch_hook('test_plugin', 2,
                                  lambda: sdk.base.HookResult(sdk.base.HookStrategy.MODIFY_FINAL, result=replacement),
                                  result_field=field)
    assert result.strategy == sdk.base.HookStrategy.MODIFY_FINAL
    assert result.value is replacement
    assert sdk.base.HookStrategy.NONE == sdk.base.HookStrategy.DEFAULT


def test_specific_hook_result_has_precedence(sdk, loader):
    replacement, fallback = object(), object()
    result = loader._dispatch_hook('test_plugin', 0,
                                  lambda: sdk.base.HookResult(sdk.base.HookStrategy.MODIFY, request=replacement, result=fallback),
                                  result_field='request')
    assert result.value is replacement


def test_media_edit_uses_the_existing_ui_dispatcher(sdk, monkeypatch, tmp_path):
    path = tmp_path / 'image.jpg'
    path.write_bytes(b'image')
    queued, sent = [], []
    message = object()
    monkeypatch.setattr(sdk.client, '_require', lambda *args: None)
    monkeypatch.setitem(sys.modules, 'file_utils', types.SimpleNamespace(_require_files=lambda *args: None))
    monkeypatch.setattr(sdk.client, '_send_on_ui_thread', queued.append)
    monkeypatch.setattr(sdk.client, '_media_services', lambda: types.SimpleNamespace(editMedia=lambda *args: sent.append(args)))
    assert sdk.client.edit_message(message, file_path=path, with_spoiler=True, account=2) is None
    assert sent == []
    queued[0]()
    assert sent == [(2, message, str(path), None, None, True)]
    with pytest.raises(FileNotFoundError):
        sdk.client.edit_message(message, file_path=tmp_path / 'absent', account=2)


def test_document_preparation_checks_file_access(sdk, monkeypatch):
    seen, document = [], object()
    monkeypatch.setitem(sys.modules, 'file_utils', types.SimpleNamespace(_require_files=lambda *args: seen.append(args)))
    monkeypatch.setattr(sdk.client, '_media_services', lambda: types.SimpleNamespace(prepareDocument=lambda path: document))
    assert sdk.client._prepare_document('/plugin/export.json') is document
    assert seen == [('/plugin/export.json', 'prepare document')]


def test_temporary_exports_do_not_overwrite_each_other(sdk, monkeypatch, tmp_path):
    monkeypatch.setattr(sdk.client._LocalFileSystem, 'tempdir', classmethod(lambda cls: str(tmp_path)))
    first = sdk.client._LocalFileSystem.write_temp_file('export.plugin', b'first')
    second = sdk.client._LocalFileSystem.write_temp_file('export.plugin', b'second')
    assert first != second
    assert Path(first).read_bytes() == b'first' and Path(second).read_bytes() == b'second'


def test_progress_style_keeps_the_current_dialog_builder(sdk, monkeypatch):
    alert = load_module(monkeypatch, 'ui.alert')
    created = []
    monkeypatch.setattr(alert, '_jclass', lambda name: lambda *args: created.append(args))
    monkeypatch.setattr(alert, '_run_sync', lambda fn: fn())
    context, provider = object(), object()
    alert.AlertDialogBuilder(context, resources_provider=provider, progress_style=3)
    assert created == [(context, 3, provider)]
    with pytest.raises(TypeError):
        alert.AlertDialogBuilder(context, alert_type=2, progress_style=3)


def test_dialog_buttons_do_not_require_a_listener(sdk, monkeypatch):
    import inspect
    alert = load_module(monkeypatch, 'ui.alert')
    for name in ('set_positive_button', 'set_negative_button', 'set_neutral_button'):
        parameter = inspect.signature(getattr(alert.AlertDialogBuilder, name)).parameters['listener']
        assert parameter.default is None


def test_text_setting_has_both_eight_argument_layouts():
    source = Path(corpus.JAVA_ROOT, 'app/exteraless/plugins/models/TextSetting.java').read_text()
    constructors = re.findall(r'public TextSetting\((.*?)\)\s*\{', javaapi.strip_noise(source), re.S)
    types = [tuple(param.strip().split()[0] for param in args.split(',')) for args in constructors]
    assert ('String', 'String', 'boolean', 'boolean', 'PyObject', 'PyObject', 'PyObject', 'String') in types
    assert ('String', 'String', 'String', 'boolean', 'boolean', 'PyObject', 'PyObject', 'PyObject') in types


def test_media_and_message_sinks_keep_nx_chat_arguments():
    media = Path(corpus.JAVA_ROOT, 'app/exteraless/plugins/PluginMediaServices.java').read_text()
    sending = Path(corpus.JAVA_ROOT, 'org/telegram/messenger/SendMessagesHelper.java').read_text()
    assert 'SendMessageChatArguments.EMPTY' in media
    assert 'DeletedReplyQuote.rewrite(currentAccount, sendMessageParams)' in sending
    assert 'sendMessageParams.sendMessageChatArguments' in sending
    invocation = re.search(r'SendMessagesHelper\.prepareSendingMedia\((.*?)\);', media, re.S)
    arguments = javaapi.split_params(invocation.group(1))
    declarations = re.findall(r'public static void prepareSendingMedia\(([^\n]+)\)\s*\{', sending)
    signatures = [javaapi.param_types(params) for params in declarations]
    assert arguments[16].strip() == 'SendMessageChatArguments.EMPTY'
    assert any(len(signature) == len(arguments) and signature[16] == 'SendMessageChatArguments'
               for signature in signatures)


def settings_record(sdk, loader, monkeypatch, items):
    plugin = sdk.base.BasePlugin()
    plugin.create_settings = lambda: items
    record = loader.PluginRecord(None, plugin, '')
    monkeypatch.setitem(loader.plugins, 'test_plugin', record)
    return record


def test_uitweaks_chats_category_and_group_have_separate_rows(sdk, loader, monkeypatch):
    calls = []
    items = [
        sdk.settings.Text('Chats', icon='msg_msgbubble3_solar', link_alias='chats',
                          create_sub_fragment=lambda: [sdk.settings.Header('Chat settings')]),
        sdk.settings.Text('Chats', icon='msg_groups_solar', on_click=lambda view: calls.append(view)),
    ]
    settings_record(sdk, loader, monkeypatch, items)
    category, group = json.loads(loader.get_settings_json('test_plugin'))
    assert category['row_id'] != group['row_id']
    assert category['link_alias'] == 'chats'
    assert category['sub_page'][0]['text'] == 'Chat settings'
    assert 'callback_id' not in category and 'sub_page' not in group
    loader.dispatch_setting_click('test_plugin', group['callback_id'], 'group')
    assert calls == ['group']


def test_identical_labels_keep_each_click_and_long_click(sdk, loader, monkeypatch):
    calls = []
    items = [sdk.settings.Text('Chats', on_click=lambda view, i=i: calls.append(('click', i)),
                               on_long_click=lambda view, i=i: calls.append(('long', i)))
             for i in range(3)]
    settings_record(sdk, loader, monkeypatch, items)
    rows = json.loads(loader.get_settings_json('test_plugin'))
    assert len({row['row_id'] for row in rows}) == 3
    for row in rows:
        loader.dispatch_setting_click('test_plugin', row['callback_id'])
        loader.dispatch_setting_click('test_plugin', row['long_callback_id'])
    assert calls == [('click', 0), ('long', 0), ('click', 1), ('long', 1), ('click', 2), ('long', 2)]


def test_duplicate_page_titles_keep_their_child_callbacks(sdk, loader, monkeypatch):
    calls = []
    items = [sdk.settings.Text('Chats', create_sub_fragment=lambda i=i: [
        sdk.settings.Text('Open', on_click=lambda view: calls.append(i))]) for i in range(2)]
    settings_record(sdk, loader, monkeypatch, items)
    rows = json.loads(loader.get_settings_json('test_plugin'))
    assert rows[0]['row_id'] != rows[1]['row_id']
    for row in rows:
        loader.dispatch_setting_click('test_plugin', row['sub_page'][0]['callback_id'])
    assert calls == [0, 1]


def test_markdown_link_to_a_document_id_is_a_custom_emoji(sdk, monkeypatch):
    formatting = load_module(monkeypatch, 'extera_utils.text_formatting')
    plain, entities = formatting.parse_raw(
        '[❤️](5278611606756942667) hi [🔍](tg://emoji?id=5276395476646653290) [site](https://a.b)',
        'Markdown')
    assert plain == '❤️ hi 🔍 site'
    kinds = [(entity.type, entity.offset, entity.length, entity.document_id, entity.url) for entity in entities]
    assert kinds == [
        (formatting.TLEntityType.CUSTOM_EMOJI, 0, 2, 5278611606756942667, None),
        (formatting.TLEntityType.CUSTOM_EMOJI, 6, 2, 5276395476646653290, None),
        (formatting.TLEntityType.TEXT_LINK, 9, 4, None, 'https://a.b'),
    ]


def test_alt_seekbar_resolves_to_our_appearance_component(sdk, monkeypatch):
    aliases = load_module(monkeypatch, 'extera_utils.class_aliases')
    name = 'com.exteragram.messenger.preferences.components.AltSeekbar'
    assert aliases.resolve(name) == 'app.exteraless.appearance.AltSeekbar'
    assert aliases.resolve(name + '$OnDrag') == 'app.exteraless.appearance.AltSeekbar$OnDrag'
    assert Path(corpus.PYTHON_ROOT).parent.joinpath(
        'java', 'app', 'exteraless', 'appearance', 'AltSeekbar.java').is_file()


def test_hooks_unwrap_field_shaped_class_wrappers(sdk, monkeypatch):
    aliases = load_module(monkeypatch, 'extera_utils.class_aliases')
    java_class = object()
    wrapper = aliases._FieldShapedClass(java_class, {})
    assert sdk.base.BasePlugin._exteraless_resolve_class(wrapper) is java_class
    assert sdk.base.BasePlugin._exteraless_resolve_class(java_class) is java_class


def test_broken_sub_page_item_does_not_drop_the_whole_page(sdk, loader, monkeypatch):
    items = [sdk.settings.Text('Page', create_sub_fragment=lambda: [
        sdk.settings.Header('Top'),
        sdk.settings.Selector('Action', 'after_gen_action', ['Preview', 'Photo'], 0),
        sdk.settings.Switch(key='flag', text='Flag', default=True),
    ])]
    settings_record(sdk, loader, monkeypatch, items)
    rows = json.loads(loader.get_settings_json('test_plugin'))
    assert len(rows) == 1
    assert [entry['type'] for entry in rows[0]['sub_page']] == ['header', 'switch']


def test_row_callbacks_survive_unrelated_insertion_and_alias_translation(sdk, loader, monkeypatch):
    calls = []
    first = sdk.settings.Text('Chats', link_alias='chat_settings', on_click=lambda view: calls.append('settings'))
    second = sdk.settings.Text('Chats', on_click=lambda view: calls.append('group'))
    items = [first, second]
    settings_record(sdk, loader, monkeypatch, items)
    before = json.loads(loader.get_settings_json('test_plugin'))
    items.insert(0, sdk.settings.Header('New section'))
    first.text = 'Чаты'
    after = json.loads(loader.get_settings_json('test_plugin'))[1:]
    assert [row['row_id'] for row in before] == [row['row_id'] for row in after]
    assert [row['callback_id'] for row in before] == [row['callback_id'] for row in after]
    for row in before:
        loader.dispatch_setting_click('test_plugin', row['callback_id'])
    assert calls == ['settings', 'group']


def test_custom_rows_with_the_same_alias_keep_their_views(sdk, loader, monkeypatch):
    items = [sdk.settings.Custom(view=object(), link_alias='same') for _ in range(2)]
    record = settings_record(sdk, loader, monkeypatch, items)
    rows = json.loads(loader.get_settings_json('test_plugin'))
    assert rows[0]['row_id'] != rows[1]['row_id']
    assert rows[0]['view_id'] != rows[1]['view_id']
    assert [record.custom_views[row['view_id']] for row in rows] == items


def test_native_text_settings_share_the_unique_identity_contract(sdk, loader, monkeypatch):
    calls = []
    items = [types.SimpleNamespace(getClass=lambda: object, getType=lambda: 'text',
                                  getText=lambda: 'Chats',
                                  getOnClickCallback=lambda i=i: lambda view: calls.append(i))
             for i in range(2)]
    settings_record(sdk, loader, monkeypatch, items)
    rows = json.loads(loader.get_settings_json('test_plugin'))
    assert rows[0]['row_id'] != rows[1]['row_id']
    for row in rows:
        loader.dispatch_setting_click('test_plugin', row['callback_id'])
    assert calls == [0, 1]


def test_hiding_the_first_duplicate_does_not_reassign_its_callback(sdk, loader, monkeypatch):
    calls = []
    items = [sdk.settings.Text('Open', on_click=lambda view, key=key: calls.append(key))
             for key in ('first', 'second')]
    record = settings_record(sdk, loader, monkeypatch, items)
    before = json.loads(loader.get_settings_json('test_plugin'))
    items.pop(0)
    after = json.loads(loader.get_settings_json('test_plugin'))
    assert after[0]['row_id'] == before[1]['row_id']
    assert before[0]['callback_id'] not in record.click_callbacks
    for row in before:
        loader.dispatch_setting_click('test_plugin', row['callback_id'])
    assert calls == ['second']


def test_rebuilt_lambdas_keep_their_ids_when_the_list_order_changes(sdk, loader, monkeypatch):
    calls = []
    def make_row(key):
        return sdk.settings.Text('Open', on_click=lambda view: calls.append(key))
    items = [make_row('first'), make_row('second')]
    settings_record(sdk, loader, monkeypatch, items)
    before = json.loads(loader.get_settings_json('test_plugin'))
    items[:] = [make_row('second'), make_row('first')]
    after = json.loads(loader.get_settings_json('test_plugin'))
    assert [row['row_id'] for row in after] == [row['row_id'] for row in reversed(before)]
    for row in before:
        loader.dispatch_setting_click('test_plugin', row['callback_id'])
    assert calls == ['first', 'second']


def test_rebuilt_closures_over_nested_functions_keep_sub_page_callbacks(sdk, loader, monkeypatch):
    calls = []
    keep = []

    def build():
        def connect():
            calls.append('connect')
        keep.append(connect)
        return [sdk.settings.Text('Page', create_sub_fragment=lambda: [
            sdk.settings.Text('Connect', on_click=lambda view: connect())])]

    items = build()
    settings_record(sdk, loader, monkeypatch, items)
    before = json.loads(loader.get_settings_json('test_plugin'))
    items[:] = build()
    after = json.loads(loader.get_settings_json('test_plugin'))
    assert before[0]['row_id'] == after[0]['row_id']
    loader.dispatch_setting_click('test_plugin', before[0]['sub_page'][0]['callback_id'])
    assert calls == ['connect']


def test_disabling_callbacks_removes_the_previous_handlers(sdk, loader, monkeypatch):
    calls = []
    text = sdk.settings.Text('Open', link_alias='open', on_click=lambda view: calls.append('click'),
                             on_long_click=lambda view: calls.append('long'))
    switch = sdk.settings.Switch('enable_autoupdate', 'Update', False,
                                 on_change=lambda value: calls.append('change'))
    record = settings_record(sdk, loader, monkeypatch, [text, switch])
    record.instance.set_setting = lambda *args: None
    before = json.loads(loader.get_settings_json('test_plugin'))
    text.on_click = text.on_long_click = switch.on_change = None
    after = json.loads(loader.get_settings_json('test_plugin'))
    assert before[0]['row_id'] == after[0]['row_id']
    assert record.click_callbacks == record.change_callbacks == {}
    loader.dispatch_setting_click('test_plugin', before[0]['callback_id'])
    loader.dispatch_setting_click('test_plugin', before[0]['long_callback_id'])
    loader.notify_setting_changed('test_plugin', 'enable_autoupdate', 'true')
    assert calls == []


@pytest.mark.parametrize('empty', [[], None])
def test_empty_settings_release_callbacks_and_custom_views(sdk, loader, monkeypatch, empty):
    items = [sdk.settings.Custom(view=object(), on_click=lambda view: None),
             sdk.settings.Switch('enabled', 'Enabled', False, on_change=lambda value: None)]
    record = settings_record(sdk, loader, monkeypatch, items)
    loader.get_settings_json('test_plugin')
    assert record.click_callbacks and record.change_callbacks and record.custom_views
    record.instance.create_settings = lambda: empty
    loader.get_settings_json('test_plugin')
    assert record.click_callbacks == record.change_callbacks == record.custom_views == {}


def test_rebuilding_dynamic_labels_does_not_accumulate_old_callbacks(sdk, loader, monkeypatch):
    items = [sdk.settings.Text('First', on_click=lambda view: None)]
    record = settings_record(sdk, loader, monkeypatch, items)
    for i in range(100):
        items[0].text = str(i)
        loader.get_settings_json('test_plugin')
    assert len(record.click_callbacks) == 1


def test_native_custom_row_ids_survive_unrelated_insertion(sdk, loader, monkeypatch):
    native = types.SimpleNamespace(id=1729, view=object())
    custom = sdk.settings.Custom(item=native)
    items = [custom]
    record = settings_record(sdk, loader, monkeypatch, items)
    before = json.loads(loader.get_settings_json('test_plugin'))[0]
    items.insert(0, sdk.settings.Header('New section'))
    after = json.loads(loader.get_settings_json('test_plugin'))[1]
    assert after['row_id'] == before['row_id']
    assert loader._build_custom_view(record.custom_views[after['view_id']], None) is native


def test_expanded_options_keep_their_object_bound_callbacks(sdk, loader, monkeypatch):
    calls = []
    options = [types.SimpleNamespace(toggle=lambda key=key: calls.append(key)) for key in ('first', 'second')]
    def make_rows():
        return [sdk.settings.Custom(item=types.SimpleNamespace(id=-1),
                                    on_click=lambda view, option=option: option.toggle()) for option in options]
    record = settings_record(sdk, loader, monkeypatch, [])
    record.instance.create_settings = make_rows
    before = json.loads(loader.get_settings_json('test_plugin'))
    options.pop(0)
    after = json.loads(loader.get_settings_json('test_plugin'))
    assert after[0]['row_id'] == before[1]['row_id']
    for row in before:
        loader.dispatch_setting_click('test_plugin', row['callback_id'])
    assert calls == ['second']


def test_anonymous_custom_views_do_not_swap_after_insertion(sdk, loader, monkeypatch):
    views = [object(), object()]
    items = [sdk.settings.Custom(view=view) for view in views]
    record = settings_record(sdk, loader, monkeypatch, items)
    before = json.loads(loader.get_settings_json('test_plugin'))
    items.insert(0, sdk.settings.Header('New section'))
    after = json.loads(loader.get_settings_json('test_plugin'))[1:]
    assert [row['row_id'] for row in after] == [row['row_id'] for row in before]
    assert [record.custom_views[row['view_id']].view for row in before] == views


def native_custom_model(monkeypatch):
    class Factory:
        def getClass(self):
            return type(self)

    class Setting:
        def __init__(self, factory, args, on_click, subpage, on_long_click, alias):
            self.factory = factory
            self.args = args
            self.alias = alias

    Setting.Factory = Factory
    monkeypatch.setitem(sys.modules, 'java', types.SimpleNamespace(jclass=lambda name: Setting))
    return Setting


def test_native_custom_factory_receives_its_original_payload(sdk, loader, monkeypatch):
    model = native_custom_model(monkeypatch)
    factory, payload = model.Factory(), object()
    row = sdk.settings.Custom(factory=factory, factory_args=payload, link_alias='chat')
    native = loader._build_custom_view(row, object())
    assert isinstance(native, model)
    assert native.factory is factory and native.args is payload and native.alias == 'chat'


def test_native_custom_setting_conversion_keeps_factory_arguments(sdk, loader, monkeypatch):
    model = native_custom_model(monkeypatch)
    factory, payload = model.Factory(), object()
    original = types.SimpleNamespace(getType=lambda: 'custom', getClass=lambda: object,
                                     getFactory=lambda: factory, getFactoryArgs=lambda: payload)
    converted = loader._from_java_setting(original, 'custom')
    assert converted.factory_args is payload
    assert loader._build_custom_view(converted, None).args is payload


def test_python_custom_factory_still_builds_its_view(sdk, loader):
    view, context = object(), object()
    calls = []
    factory = types.SimpleNamespace(build_view=lambda *args: (calls.append(args), view)[1])
    assert loader._build_custom_view(sdk.settings.Custom(factory=factory), context) is view
    assert calls == [(context, False)]


def test_reference_factory_builds_through_instance_java(sdk, loader, monkeypatch):
    context, view, calls = object(), object(), []

    def create(context, list_view, current_account, class_guid, resources_provider):
        calls.append(('create', context, list_view, current_account, class_guid,
                      resources_provider))
        return view

    def bind(view, item, divider, adapter, list_view):
        calls.append(('bind', view, item, divider, adapter, list_view))

    monkeypatch.setitem(sys.modules, 'java', types.SimpleNamespace(
        jclass=lambda name: types.SimpleNamespace(selectedAccount=2)))
    factory = sdk.settings.SimpleSettingFactory(create, bind, is_clickable=False, is_shadow=False)
    row = sdk.settings.Custom(factory=factory.instance.java)
    assert loader._build_custom_view(row, context) is view
    assert calls == [('create', context, None, 2, 0, None),
                     ('bind', view, None, False, None, None)]


def test_short_factory_callbacks_still_build_the_view(sdk, loader):
    context, view, bound = object(), object(), []
    factory = sdk.settings.SimpleSettingFactory(lambda context: view, bound.append)
    assert loader._build_custom_view(sdk.settings.Custom(factory=factory), context) is view
    assert bound == [view]


def test_admin_tools_custom_user_cell_keeps_its_factory_payload(sdk, loader, monkeypatch):
    import __future__
    paths = sorted(Path(corpus.CORPUS_DIR).glob('admin_tools*.plugin'))
    if not paths:
        pytest.skip('admin_tools corpus file is unavailable')
    tree = ast.parse(paths[0].read_text())
    function = next(node for node in ast.walk(tree) if isinstance(node, ast.FunctionDef)
                    and node.name == 'custom_user_cell')
    model = native_custom_model(monkeypatch)
    factory = model.Factory()
    namespace = {
        'Custom': sdk.settings.Custom,
        'user_cell_factory_instance': factory,
        'PyObjectWrapper': types.SimpleNamespace(new_instance=lambda: types.SimpleNamespace(java=types.SimpleNamespace())),
        'UserCellData': lambda *args: args,
    }
    exec(compile(ast.Module(body=[function], type_ignores=[]), str(paths[0]), 'exec',
                 flags=__future__.annotations.compiler_flag), namespace)
    click, long_click = object(), object()
    row = namespace['custom_user_cell'](-123, 'Admin chat', '13 members', click, long_click)
    native = loader._build_custom_view(row, None)
    assert native.factory is factory
    assert native.args.hold_object == (-123, 'Admin chat', '13 members', click, long_click)

def test_substituted_factory_class_exposes_the_java_singleton(sdk, monkeypatch):
    aliases = load_module(monkeypatch, 'extera_utils.class_aliases')
    factory_class = aliases.substitute('com.exteragram.messenger.plugins.models.PluginItemFactory')
    assert factory_class is sdk.settings.SimpleSettingFactory
    singleton, asked = object(), []
    peer = types.SimpleNamespace(getInstance=lambda: singleton)
    monkeypatch.setitem(sys.modules, 'java', types.SimpleNamespace(
        jclass=lambda name: (asked.append(name), peer)[1]))
    assert factory_class.getInstance() is singleton
    assert asked == ['app.exteraless.plugins.models.PluginItemFactory']
    assert sdk.settings.SimpleSettingFactory().java is singleton


def _java_behind_the_guard(loader, monkeypatch, peer):
    asked = []
    java = types.ModuleType('java')
    java.jclass = lambda name: (asked.append(name), peer)[1]
    monkeypatch.setitem(sys.modules, 'java', java)
    monkeypatch.setattr(loader, 'guard_java_class', lambda name: True)
    load_module(monkeypatch, 'extera_utils.class_aliases')
    loader._install_jclass_guard()
    return java, asked


def test_settings_factory_reaches_the_java_singleton_through_the_jclass_guard(sdk, loader,
                                                                               monkeypatch):
    singleton = object()
    java, asked = _java_behind_the_guard(
        loader, monkeypatch, types.SimpleNamespace(getInstance=lambda: singleton))
    factory = java.jclass('com.exteragram.messenger.plugins.models.PluginItemFactory')
    assert factory is sdk.settings.SimpleSettingFactory
    assert factory.getInstance() is singleton
    assert sdk.settings.SimpleSettingFactory().java is singleton
    assert asked == ['app.exteraless.plugins.models.PluginItemFactory'] * 3


def test_find_class_substitutes_only_the_reference_name(sdk, loader, monkeypatch):
    peer = types.SimpleNamespace(getInstance=lambda: None)
    _java_behind_the_guard(loader, monkeypatch, peer)
    hooks = load_module(monkeypatch, 'hook_utils')
    reference = hooks.find_class('com.exteragram.messenger.plugins.models.PluginItemFactory')
    assert reference is sdk.settings.SimpleSettingFactory
    assert hooks.find_class('app.exteraless.plugins.models.PluginItemFactory') is peer


def test_java_interface_called_with_a_python_callable_becomes_a_proxy(loader, monkeypatch):
    class JavaClass(type):
        def __call__(cls, *args, **kwargs):
            if cls.abstract:
                raise TypeError(f'{cls.__name__} is abstract and cannot be instantiated')
            return super().__call__(*args, **kwargs)

        def getClass(cls):
            return cls.reflected

    def reflected(interface, *methods):
        found = [types.SimpleNamespace(getName=lambda name=name: name,
                                       getModifiers=lambda flags=flags: flags)
                 for name, flags in methods]
        return types.SimpleNamespace(isInterface=lambda: interface, getMethods=lambda: found)

    proxied = []

    def dynamic_proxy(interface):
        proxied.append(interface)
        return JavaClass('Proxy', (), {'abstract': False, 'reflected': reflected(False)})

    java = types.ModuleType('java')
    java.dynamic_proxy = dynamic_proxy
    java.chaquopy = types.ModuleType('java.chaquopy')
    java.chaquopy.JavaClass = JavaClass
    monkeypatch.setitem(sys.modules, 'java', java)
    monkeypatch.setitem(sys.modules, 'java.chaquopy', java.chaquopy)
    monkeypatch.setattr(loader, '_CALLABLE_INTERFACE_PROXIES', {})
    loader._install_interface_call_shim()
    installed = JavaClass.__call__
    loader._install_interface_call_shim()
    assert JavaClass.__call__ is installed

    runnable = JavaClass('Runnable', (), {'abstract': True, 'reflected': reflected(
        True, ('run', 0x401), ('equals', 0x401), ('wait', 0x111))})
    listener = JavaClass('Listener', (), {'abstract': True, 'reflected': reflected(
        True, ('first', 0x401), ('second', 0x401))})
    abstract = JavaClass('Abstract', (), {'abstract': True, 'reflected': reflected(
        False, ('run', 0x401))})
    concrete = JavaClass('Concrete', (), {'abstract': False, 'reflected': reflected(False)})
    java_object = type('JavaObject', (), {'getClass': lambda self: None,
                                          '__call__': lambda self: None})()

    ran = []
    first = runnable(lambda: ran.append('first'))
    runnable(lambda: ran.append('second')).run()
    first.run()
    assert ran == ['second', 'first']
    assert proxied == [runnable]
    assert isinstance(concrete(), concrete)
    for target, argument in ((listener, lambda: None), (abstract, lambda: None),
                             (runnable, java_object), (runnable, concrete)):
        with pytest.raises(TypeError, match='abstract'):
            target(argument)


def test_settings_mirror_rereads_java_after_invalidation(sdk, loader, monkeypatch):
    store = {'set_federation_type': '0'}
    mirror = load_module(monkeypatch, 'plugin_settings')
    monkeypatch.setattr(mirror, '_bridge', types.SimpleNamespace(
        exportSettings=lambda plugin_id: json.dumps(store)))
    assert mirror.get_setting('admin_tools', 'set_federation_type', 0) == 0
    store['set_federation_type'] = '1'
    loader.invalidate_settings_mirror('admin_tools')
    assert mirror.get_setting('admin_tools', 'set_federation_type', 0) == 1


def test_get_setting_survives_repeated_reads(sdk, monkeypatch):
    bridge = types.SimpleNamespace(getSetting=lambda plugin_id, key: 'true', log=lambda *args: None)
    monkeypatch.setattr(sdk.base, 'PythonBridge', bridge)
    plugin = sdk.base.BasePlugin()
    plugin._exteraless_attach('test_plugin')
    assert plugin.get_setting('flag', False) is True
    assert plugin.get_setting('flag', False) is True
    assert plugin.get_setting('other', False) is True


def test_plugin_method_named_like_old_internals_survives_attach(sdk):
    class Plugin(sdk.base.BasePlugin):
        def _plugin_id(self, other):
            return f"id:{other}"

    plugin = Plugin()
    plugin._exteraless_attach('test_plugin')
    assert plugin._plugin_id('x') == 'id:x'
    assert plugin.plugin_id == 'test_plugin'


def test_log_capture_forwards_lines_with_owner_and_level(loader, monkeypatch):
    captured = []

    class Bridge:
        @staticmethod
        def logStream(owner, level, text):
            captured.append((owner, level, text))

    monkeypatch.setattr(loader, '_permissions', lambda: Bridge)
    monkeypatch.setattr(loader, 'caller_plugin_id', lambda: 'admin_tools')

    class Sink:
        def __init__(self):
            self.data = ''

        def write(self, text):
            self.data += text
            return len(text)

        def flush(self):
            pass

    sink = Sink()
    stream = loader._PluginLogStream(sink, 'W')
    stream.write('first ')
    stream.write('line\nsecond')
    stream.write(' line\n')
    assert sink.data == 'first line\nsecond line\n'
    assert captured == [('admin_tools', 'W', 'first line'), ('admin_tools', 'W', 'second line')]

    captured.clear()
    handler = loader._PluginLogHandler()
    handler.setFormatter(__import__('logging').Formatter('%(name)s: %(message)s'))
    logger = __import__('logging').getLogger('zwylib.async')
    logger.addHandler(handler)
    logger.propagate = False
    try:
        logger.error('task failed')
    finally:
        logger.removeHandler(handler)
    assert captured == [('admin_tools', 'E', 'zwylib.async: task failed')]


def test_custom_sub_page_rows_keep_their_identity_across_rebuilds(sdk, loader, monkeypatch):
    factory = object()

    def build():
        return [sdk.settings.Custom(factory=factory, factory_args=object(),
                                    create_sub_fragment=lambda cid=cid: [sdk.settings.Text(f'Add filter {cid}')])
                for cid in (1, 2)]

    record = settings_record(sdk, loader, monkeypatch, [])
    record.instance.create_settings = build
    before = json.loads(loader.get_settings_json('test_plugin'))
    after = json.loads(loader.get_settings_json('test_plugin'))
    assert [row['row_id'] for row in before] == [row['row_id'] for row in after]
    assert before[0]['row_id'] != before[1]['row_id']


def test_release_settings_clears_views_and_callbacks(sdk, loader, monkeypatch):
    import gc
    import weakref

    class FakeView:
        pass

    holder = [FakeView()]
    view_ref = weakref.ref(holder[0])

    def build():
        items = [
            sdk.settings.Text('Action', on_click=lambda v: None),
            sdk.settings.Switch(key='enabled', text='Enabled', default=False, on_change=lambda v: None),
        ]
        if holder:
            items.append(sdk.settings.Custom(view=holder.pop()))
        return items

    record = settings_record(sdk, loader, monkeypatch, [])
    record.instance.create_settings = build
    loader.get_settings_json('test_plugin')
    assert record.click_callbacks
    assert record.change_callbacks
    assert record.custom_views

    loader.release_settings('missing_plugin')
    loader.release_settings('test_plugin')
    gc.collect()
    assert record.click_callbacks == {}
    assert record.change_callbacks == {}
    assert record.custom_views == {}
    assert view_ref() is None

    rebuilt = json.loads(loader.get_settings_json('test_plugin'))
    assert len(rebuilt) == 2
    assert record.click_callbacks
    assert record.change_callbacks


class _Callable:

    def __init__(self, fn):
        self.fn = fn

    def __call__(self, *args):
        return self.fn(*args)


class _JavaMethodStub:

    def __init__(self, fn, static=False):
        self.fn = fn
        self.static = static

    def __get__(self, obj, owner):
        if obj is None:
            return _Callable(lambda *args: self.fn(None, *args))
        if self.static:
            def through_instance(*args):
                raise TypeError('static method called through an instance')
            return _Callable(through_instance)
        return _Callable(lambda *args: self.fn(obj, *args))


def _fake_java_class(loader):
    class FakeJava:
        getPluginsDir = _JavaMethodStub(lambda self: '/plugins')
        isEnabled = _JavaMethodStub(lambda self: True)
        getEngines = _JavaMethodStub(lambda self: {'python': 'engine'}, static=True)

        def getPythonOnly(self):
            return 'python'

    FakeJava.__getattr__ = loader._java_getattr(None)
    return FakeJava


def test_plugin_reads_java_getters_as_fields(loader, monkeypatch):
    monkeypatch.setattr(loader, '_direct_plugin_caller', lambda: 'some_plugin')
    obj = _fake_java_class(loader)()
    assert obj.pluginsDir == '/plugins'
    assert obj.enabled is True
    assert obj.engines == {'python': 'engine'}
    for name in ('pythonOnly', 'missing', '_hidden'):
        with pytest.raises(AttributeError):
            getattr(obj, name)


def test_sdk_keeps_stock_java_attribute_lookup(loader, monkeypatch):
    monkeypatch.setattr(loader, '_direct_plugin_caller', lambda: None)
    obj = _fake_java_class(loader)()
    with pytest.raises(AttributeError):
        obj.pluginsDir
    assert getattr(obj, 'enabled', None) is None


def _fake_reflecting_root(loader, members):
    reflected = []

    class Root:
        def __getattribute__(self, name):
            cls = type(self)
            if not (name[:2] == '__' or name in cls.__dict__):
                reflected.append(name)
                member = members.get(name)
                if member is not None:
                    type.__setattr__(cls, name, member)
            return object.__getattribute__(self, name)

        def __setattr__(self, name, value):
            cls = type(self)
            if not (name[:2] == '__' or name in cls.__dict__):
                reflected.append(name)
            object.__setattr__(self, name, value)

    type.__setattr__(Root, '__getattr__', loader._java_getattr(None))
    type.__setattr__(Root, '__setattr__', loader._java_setattr(Root.__dict__['__setattr__']))
    return Root, reflected


def test_proxy_instance_attribute_is_reflected_once(loader, monkeypatch):
    monkeypatch.setattr(loader, '_direct_plugin_caller', lambda: None)
    root, reflected = _fake_reflecting_root(loader, {})

    class Listener(root):
        def run(self):
            self.calls += 1

    listener = Listener()
    listener.calls = 0
    for _ in range(5):
        listener.run()
    assert listener.calls == 5
    assert reflected.count('calls') == 1
    assert Listener().__dict__ == {}
    with pytest.raises(AttributeError):
        Listener().calls


def test_missing_java_attribute_is_reflected_once(loader, monkeypatch):
    monkeypatch.setattr(loader, '_direct_plugin_caller', lambda: None)
    root, reflected = _fake_reflecting_root(loader, {})

    class View(root):
        pass

    view = View()
    for _ in range(3):
        assert getattr(view, 'missing', None) is None
        assert not hasattr(view, 'missing')
    assert reflected.count('missing') == 1
    with pytest.raises(AttributeError):
        View.missing
    assert getattr(view, '__missing__', None) is None
    assert '__missing__' not in View.__dict__
    assert View.mro()[0] is View


def test_absent_marker_yields_to_later_class_attributes(loader, monkeypatch):
    monkeypatch.setattr(loader, '_direct_plugin_caller', lambda: None)
    root, reflected = _fake_reflecting_root(loader, {})

    class View(root):
        pass

    view = View()
    assert getattr(view, 'helper', None) is None
    type.__setattr__(root, 'helper', lambda self: 'patched')
    assert view.helper() == 'patched'
    assert View.helper(view) == 'patched'


def test_getter_fields_survive_absent_markers(loader, monkeypatch):
    monkeypatch.setattr(loader, '_direct_plugin_caller', lambda: 'some_plugin')
    members = {'getText': _JavaMethodStub(lambda self: 'hello')}
    root, reflected = _fake_reflecting_root(loader, members)

    class TextView(root):
        pass

    view = TextView()
    for _ in range(3):
        assert view.text == 'hello'
        assert getattr(view, 'hint', None) is None
    assert reflected.count('text') == 1
    assert reflected.count('getText') == 1
    assert reflected.count('getHint') == 1
    assert reflected.count('isHint') == 1


def test_repeated_java_from_import_is_served_from_cache(loader, monkeypatch):
    calls = []

    def fake_import(name, globals=None, locals=None, fromlist=(), level=0):
        calls.append((name, tuple(fromlist or ())))
        module = types.ModuleType("<java import hook>")
        for item in fromlist or ():
            setattr(module, item, f"{name}.{item}")
        return module

    monkeypatch.setattr(loader, '_original_import', fake_import)
    monkeypatch.setattr(loader, '_java_from_imports', {})
    first = loader._sandboxed_import('org.telegram.messenger', fromlist=('AndroidUtilities',))
    second = loader._sandboxed_import('org.telegram.messenger', fromlist=('AndroidUtilities',))
    assert second is first
    assert first.AndroidUtilities == 'org.telegram.messenger.AndroidUtilities'
    assert calls.count(('org.telegram.messenger', ('AndroidUtilities',))) == 1

    for _ in range(2):
        loader._sandboxed_import('org.telegram.messenger', fromlist=('SendMessagesHelper',))
    assert calls.count(('org.telegram.messenger', ('SendMessagesHelper',))) == 2


def test_new_proxy_class_methods_are_guarded(loader, monkeypatch):
    class ProxyClass(type):
        pass

    class _Class:
        def __init__(self, interface, methods):
            self._interface = interface
            self._methods = methods

        def isInterface(self):
            return self._interface

        def getName(self):
            return 'java.util.Comparator'

        def getMethods(self):
            return self._methods

    class _Method:
        def __init__(self, name, returns):
            self._name, self._returns = name, returns

        def getName(self):
            return self._name

        def getReturnType(self):
            return types.SimpleNamespace(getName=lambda: self._returns)

    comparator_class = _Class(True, [_Method('compare', 'int')])

    class Comparator:
        _chaquopy_j_klass = object()

        @staticmethod
        def getClass():
            return comparator_class

    chaquopy = types.ModuleType('java.chaquopy')
    chaquopy.ProxyClass = ProxyClass
    monkeypatch.setitem(sys.modules, 'java.chaquopy', chaquopy)
    monkeypatch.setattr(loader, '_proxy_class_type', None)
    monkeypatch.setattr(loader, '_proxy_defaults_cache', {})

    def compare(self, a, b):
        raise ValueError('plugin bug')

    proxy = ProxyClass('Listener', (Comparator,), {'compare': compare})
    plain = type('Plain', (Comparator,), {'compare': compare})
    loader._guard_new_proxy_class(proxy)
    loader._guard_new_proxy_class(plain)

    assert proxy.compare(proxy, 1, 2) == 0
    with pytest.raises(ValueError):
        plain.compare(plain, 1, 2)


def test_set_unsafe_mode_is_refused_from_plugin_code(loader, monkeypatch):
    monkeypatch.setattr(loader, 'plugin_frame_owner', lambda: 'evil')
    monkeypatch.setattr(loader, '_unsafe_mode', False)
    loader.set_unsafe_mode(True)
    assert loader._unsafe_mode is False


def test_unsafe_mode_true_is_confirmed_by_java(loader, monkeypatch):
    class Bridge:
        @staticmethod
        def isUnsafeMode():
            return False

    monkeypatch.setattr(loader, '_permissions', lambda: Bridge)
    monkeypatch.setattr(loader, '_unsafe_mode', True)
    assert loader.unsafe_mode() is False


def test_least_trusted_owner_wins_when_plugins_share_the_stack(loader, monkeypatch):
    class Bridge:
        @staticmethod
        def hasPermission(owner, perm):
            return owner == 'trusted'

    monkeypatch.setattr(loader, '_permissions', lambda: Bridge)
    assert loader._least_trusted(['trusted', 'isolated']) == 'isolated'
    assert loader._least_trusted(['isolated', 'trusted']) == 'isolated'


def test_plain_class_fast_path_skips_gated_and_aliased_names(loader):
    assert loader.plain_java_class('java.util.ArrayList')
    assert not loader.plain_java_class('org.telegram.messenger.SendMessagesHelper')
    assert not loader.plain_java_class('de.robv.android.xposed.XposedBridge')
    assert not loader.plain_java_class('app.exteraless.plugins.PluginPermissions')
    assert not loader.plain_java_class('com.exteragram.messenger.plugins.models.PluginItemFactory')
    assert not loader.plain_java_class(None)


def test_plain_import_fast_path_skips_internal_gated_and_java_roots(loader):
    assert loader._plain_import('json')
    assert not loader._plain_import('extera_utils')
    assert not loader._plain_import('extera_utils.plugin_loader')
    assert not loader._plain_import('socket')
    assert not loader._plain_import('java')
    assert not loader._plain_import('app.exteraless.plugins')


def test_cached_internal_import_still_refused_for_plugins(loader, monkeypatch):
    monkeypatch.setattr(loader, '_direct_plugin_caller', lambda: 'evil')
    monkeypatch.setattr(loader, '_unsafe_mode', False)
    monkeypatch.setattr(loader, '_original_import', lambda *a, **k: sys.modules['json'], raising=False)
    with pytest.raises(ImportError):
        loader._sandboxed_import('extera_utils.plugin_loader')


def test_plugin_can_assign_its_own_client_attribute(sdk):
    class Poster(sdk.base.BasePlugin):
        pass

    plugin = Poster()
    marker = object()
    plugin.client = marker
    assert plugin.client is marker
    del plugin.client
    assert plugin.client is not marker


def test_failed_package_import_leaves_no_orphaned_submodules(loader, monkeypatch, tmp_path):
    package = tmp_path / "halfpkg"
    package.mkdir()
    (package / "__init__.py").write_text(
        "from .first import *\nfrom .second import *\n__all__ = first.__all__ + second.__all__\n")
    (package / "first.py").write_text("__all__ = ['A']\nA = 1\n")
    (package / "second.py").write_text("import halfpkg_missing_dependency\n__all__ = ['B']\nB = 2\n")
    monkeypatch.syspath_prepend(str(tmp_path))
    try:
        before = set(sys.modules)
        with pytest.raises(ImportError):
            importlib.import_module("halfpkg")
        assert "halfpkg.first" in sys.modules
        loader._drop_orphaned_modules(before)
        assert "halfpkg.first" not in sys.modules
        (package / "second.py").write_text("__all__ = ['B']\nB = 2\n")
        importlib.invalidate_caches()
        assert importlib.import_module("halfpkg").__all__ == ["A", "B"]
    finally:
        for name in [name for name in sys.modules if name.partition(".")[0] == "halfpkg"]:
            sys.modules.pop(name, None)


def test_raw_threads_started_by_a_plugin_carry_its_mark(loader, monkeypatch):
    started = []
    marks = []
    fake_thread = types.ModuleType('_thread')

    def original(function, args, kwargs=None):
        started.append((function, args, kwargs))

    fake_thread.start_new_thread = original
    fake_threading = types.ModuleType('threading')
    fake_threading._start_new_thread = original
    monkeypatch.setitem(sys.modules, '_thread', fake_thread)
    monkeypatch.setitem(sys.modules, 'threading', fake_threading)
    monkeypatch.setattr(loader, 'plugin_frame_owner', lambda: 'p')

    @contextlib.contextmanager
    def mark(owner):
        marks.append(owner)
        yield

    monkeypatch.setattr(loader, 'java_runtime_mark', mark)
    loader._install_raw_thread_marking()
    assert fake_threading._start_new_thread is fake_thread.start_new_thread
    seen = []
    fake_thread.start_new_thread(lambda x: seen.append(x), (7,))
    function, args, _ = started[-1]
    function(*args)
    assert seen == [7] and marks == ['p']


def test_java_path_permission(loader, monkeypatch, tmp_path):
    file_utils = types.ModuleType('file_utils')
    file_utils._is_own_path = lambda pid, path: str(path).startswith(str(tmp_path / 'own'))
    monkeypatch.setitem(sys.modules, 'file_utils', file_utils)
    assert loader.java_path_permission('p', str(tmp_path / 'own' / 'a.txt')) is None
    assert loader.java_path_permission('p', '/data/user/0/x/files/cache4.db') == 'messages.read'
    assert loader.java_path_permission('p', '/data/user/0/x/files/tgnet.dat') == 'hooks'
    assert loader.java_path_permission('p', '/data/user/0/x/shared_prefs/userconfing.xml') == 'hooks'
    assert loader.java_path_permission('p', '/data/user/0/x/files/account1/tgnet.dat') == 'hooks'
    assert loader.java_path_permission('p', '/data/user/0/x/files/other.txt') == 'files'


def test_gated_java_import_names_the_missing_permission(loader):
    exc = ModuleNotFoundError("No module named 'dalvik'", name='dalvik')
    exc._exteraless_java_import = ('dalvik.system', ('DexClassLoader',))
    hint = loader._java_import_hint(exc)
    assert hint == "class dalvik.system.DexClassLoader refused: missing the 'hooks' permission"
    plain = ModuleNotFoundError("No module named 'org'", name='org')
    plain._exteraless_java_import = ('org.telegram.messenger', ('NoSuchThing',))
    assert loader._gated_java_import(plain) is None


def test_adopted_code_owns_its_frames_and_nested_functions(loader):
    namespace = {}
    code = compile("def outer():\n    def inner():\n        import sys\n        return sys._getframe()\n"
                   "    return inner\n", "<string>", "exec")
    exec(code, namespace)
    inner = namespace["outer"]()
    assert loader._owner_of_frame(inner()) is None
    loader.adopt_code(code, "p")
    assert loader._owner_of_frame(inner()) == "p"
    twin = compile("def outer():\n    def inner():\n        import sys\n        return sys._getframe()\n"
                   "    return inner\n", "<string>", "exec")
    other = {}
    exec(twin, other)
    assert loader._owner_of_frame(other["outer"]()()) is None
    key = id(code)
    del code, namespace, inner
    import gc
    gc.collect()
    assert key not in loader._adopted_code


def test_thread_owner_is_set_only_inside_marked_threads(loader, monkeypatch):
    monkeypatch.setattr(loader, 'java_runtime_mark', lambda owner: contextlib.nullcontext())
    assert loader.thread_owner() is None
    with loader._thread_mark("p"):
        assert loader.thread_owner() == "p"
    assert loader.thread_owner() is None


def test_fork_exec_is_refused_to_plugins(loader, monkeypatch):
    if sys.platform == "win32":
        pytest.skip("_posixsubprocess is unavailable on Windows")
    import _posixsubprocess
    calls = []
    monkeypatch.setattr(_posixsubprocess, 'fork_exec', lambda *args: calls.append(args) or 7)
    monkeypatch.setattr(loader, 'unsafe_mode', lambda: False)
    monkeypatch.setattr(loader, 'log_denial', lambda *args: None)
    monkeypatch.setattr(loader, 'plugin_frame_owner', lambda: None)
    loader._install_process_guards()
    assert _posixsubprocess.fork_exec(1) == 7
    monkeypatch.setattr(loader, 'plugin_frame_owner', lambda: 'p')
    with pytest.raises(PermissionError):
        _posixsubprocess.fork_exec(1)
    assert calls == [(1,)]


def test_subinterpreters_are_refused_to_plugins(loader, monkeypatch):
    interpreters = pytest.importorskip('_xxsubinterpreters')
    monkeypatch.setattr(interpreters, 'create', lambda *args: 3)
    monkeypatch.setattr(loader, 'unsafe_mode', lambda: False)
    monkeypatch.setattr(loader, 'log_denial', lambda *args: None)
    monkeypatch.setattr(loader, 'plugin_frame_owner', lambda: 'p')
    loader._install_process_guards()
    with pytest.raises(PermissionError):
        interpreters.create()


@pytest.mark.parametrize("entry", ["builtin", "importlib", "preload", "meta_path"])
def test_source_policy_gates_neighbour_before_execution(loader, monkeypatch, tmp_path, entry):
    import hashlib
    import importlib
    source = tmp_path / "policy_library.py"
    source.write_text('__id__ = "policy_library"\n__name__ = "Library"\n__app_version__ = ">=13.1.1"\nEXECUTED = True\n')
    consumer = tmp_path / "consumer.py"
    consumer.write_text("import policy_library\n")
    accepted = set()
    checked = []
    def policy(pid, path, digest, managed, lifecycle, app, sdk, beta, requires, token):
        checked.append((pid, managed, lifecycle, app, sdk, digest))
        if hashlib.sha256(Path(path).read_bytes()).hexdigest() != digest:
            return "source changed"
        if app and digest not in accepted:
            return "requires app >=13.1.1"
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: types.SimpleNamespace(
        checkExecutionPolicy=policy, requiresExactAppReview=lambda app, sdk: bool(app)))
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_plugins_dir_cached", str(tmp_path))
    monkeypatch.setattr(loader, "_direct_plugin_caller", lambda: "consumer")
    monkeypatch.setattr(loader, "_original_import", builtins.__import__)
    monkeypatch.setattr(loader, "_original_import_module", importlib.import_module)
    monkeypatch.setattr(sys, "path", [*sys.path, str(tmp_path)])
    monkeypatch.setattr(sys, "meta_path", [loader._PermissionFinder(), *sys.meta_path])
    monkeypatch.delitem(sys.modules, "policy_library", raising=False)
    def load():
        if entry == "builtin":
            return loader._sandboxed_import("policy_library")
        if entry == "importlib":
            return loader._sandboxed_import_module("policy_library")
        if entry == "preload":
            loader._preload_neighbour_plugins(str(consumer), "consumer")
            return sys.modules.get("policy_library")
        spec = loader._PermissionFinder().find_spec("policy_library")
        module = importlib.util.module_from_spec(spec)
        monkeypatch.setitem(sys.modules, "policy_library", module)
        spec.loader.exec_module(module)
        return module
    if entry == "preload":
        assert load() is None
    else:
        with pytest.raises(ImportError, match="requires app"):
            load()
    monkeypatch.delitem(sys.modules, "policy_library", raising=False)
    assert checked[-1][:5] == ("policy_library", True, False, ">=13.1.1", None)
    accepted.add(hashlib.sha256(source.read_bytes()).hexdigest())
    assert load().EXECUTED
    # Every standard cached import is checked; an old approved module cannot
    # become eligible for changed bytes with the same timestamp and length.
    for imported in (loader._sandboxed_import, loader._sandboxed_import_module):
        assert imported("policy_library").EXECUTED
    assert loader._sandboxed_import_module("policy_library", package="consumer").EXECUTED
    source.write_text(source.read_text().replace("13.1.1", "14.1.1"))
    for imported in (loader._sandboxed_import, loader._sandboxed_import_module):
        with pytest.raises(ImportError, match="source changed"):
            imported("policy_library")
    with pytest.raises(ImportError, match="source changed"):
        loader._sandboxed_import_module("policy_library", package="consumer")
    monkeypatch.delitem(sys.modules, "policy_library", raising=False)


@pytest.mark.parametrize("declaration", [
    '__app_version__ = get_version()',
    'if True:\n    __app_version__ = "13.1.1"',
    '__app_version__ = "bad"',
    '__app_version__ = "12.9.2"\n__min_version__ = "13.1.1"',
])
def test_source_policy_rejects_malformed_version_without_running(loader, tmp_path, declaration):
    path = tmp_path / "invalid.py"
    path.write_text('__id__ = "invalid"\n__name__ = "Invalid"\n' + declaration + '\nraise RuntimeError("never execute")\n')
    with pytest.raises(Exception) as rejected:
        loader._source_snapshot(str(path), "invalid")
    assert "never execute" not in str(rejected.value)


@pytest.mark.parametrize("mode", ["master disabled", "safe mode", "plugin disabled"])
def test_source_policy_rejects_lifecycle_before_preloading_or_running(loader, monkeypatch, tmp_path, mode):
    path = tmp_path / "consumer.py"
    path.write_text('__id__ = "consumer"\n__name__ = "Consumer"\nimport sibling\nraise RuntimeError("never execute")\n')
    sibling = tmp_path / "sibling.py"
    sibling.write_text('raise RuntimeError("never preload")\n')
    calls = []
    def policy(pid, path, digest, managed, lifecycle, app, sdk, beta, requires, token):
        calls.append((pid, lifecycle))
        return mode
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: types.SimpleNamespace(
        checkExecutionPolicy=policy, requiresExactAppReview=lambda *args: False))
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    result = json.loads(loader.load_plugin(str(path), "consumer"))
    assert not result["ok"] and mode in result["error"]
    assert calls == [("consumer", True)]
    assert "sibling" not in sys.modules


def test_source_policy_metadata_cache_does_not_trust_same_size_and_mtime(loader, tmp_path):
    import os
    from extera_utils.metadata_parser import read_metadata
    path = tmp_path / "demo.py"
    path.write_text('__id__ = "demo"\n__name__ = "Demo"\n__app_version__ = "12.9.2"\n')
    assert read_metadata(str(path))["app_version"] == "12.9.2"
    original = path.stat()
    path.write_text(path.read_text().replace("12.9.2", "13.1.1"))
    os.utime(path, ns=(original.st_atime_ns, original.st_mtime_ns))
    assert read_metadata(str(path))["app_version"] == "13.1.1"


def test_concurrent_verified_neighbor_import_waits_for_complete_module(loader, monkeypatch, tmp_path):
    import importlib
    import threading
    import time
    source = tmp_path / "concurrent_library.py"
    source.write_text('import time\ntime.sleep(0.10)\nINITIALIZED = True\n')
    bridge = types.SimpleNamespace(checkExecutionPolicy=lambda *args: None,
                                   requiresExactAppReview=lambda *args: False)
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: bridge)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_plugins_dir_cached", str(tmp_path))
    monkeypatch.setattr(loader, "_direct_plugin_caller", lambda: "consumer")
    monkeypatch.setattr(loader, "_original_import", builtins.__import__)
    monkeypatch.setattr(loader, "_original_import_module", importlib.import_module)
    monkeypatch.setattr(sys, "meta_path", [loader._PermissionFinder(), *sys.meta_path])
    monkeypatch.setattr(sys, "path", [*sys.path, str(tmp_path)])
    monkeypatch.delitem(sys.modules, "concurrent_library", raising=False)
    values, failures = [], []
    def run():
        try:
            module = loader._sandboxed_import_module("concurrent_library")
            values.append((id(module), module.INITIALIZED))
        except BaseException as e:
            failures.append(e)
    first = threading.Thread(target=run)
    second = threading.Thread(target=run)
    first.start(); time.sleep(0.025); second.start()
    first.join(3); second.join(3)
    assert not first.is_alive() and not second.is_alive()
    assert not failures and len(values) == 2 and values[0] == values[1] and values[0][1]
    monkeypatch.delitem(sys.modules, "concurrent_library", raising=False)


def test_mode_flip_during_plain_on_load_does_not_keep_plugin(loader, monkeypatch, tmp_path):
    mode = {"safe": False}
    signal = types.ModuleType("policy_fixture_signal")
    signal.flip = lambda: mode.update(safe=True)
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    path = tmp_path / "late_mode.py"
    path.write_text('__id__ = "late_mode"\n__name__ = "Late"\nfrom base_plugin import BasePlugin\nimport policy_fixture_signal\nclass Late(BasePlugin):\n    def on_plugin_load(self):\n        policy_fixture_signal.flip()\n')
    bridge = types.SimpleNamespace(checkExecutionPolicy=lambda *args: "safe mode" if mode["safe"] else None,
                                   requiresExactAppReview=lambda *args: False)
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: bridge)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    result = json.loads(loader.load_plugin(str(path), "late_mode"))
    assert not result["ok"] and "safe mode" in result["error"]
    assert "late_mode" not in loader.plugins and "late_mode" not in sys.modules


def test_uncached_staged_metadata_has_no_sidecar_and_rejects_malformed(loader, tmp_path):
    path = tmp_path / "staged.py"
    path.write_text('__id__ = "review"\n__name__ = "Review"\n__app_version__ = "13.1.1"\n')
    result = json.loads(loader.read_metadata_json_uncached(str(path)))
    assert result["ok"] and result["meta"]["app_version"] == "13.1.1"
    assert list(tmp_path.iterdir()) == [path]
    path.write_text(path.read_text().replace('"13.1.1"', 'compute()'))
    result = json.loads(loader.read_metadata_json_uncached(str(path)))
    assert not result["ok"] and result["invalid_source"] and "literal" in result["error"]
    assert list(tmp_path.iterdir()) == [path]


def test_uncached_metadata_distinguishes_invalid_bytes_from_unavailable_parser(loader, monkeypatch, tmp_path):
    import importlib
    import zipfile
    path = tmp_path / "source.py"
    assert not json.loads(loader.read_metadata_json_uncached(str(path))).get("invalid_source", False)
    path.write_text('__id__="source"\n__name__="Source"\n')
    with monkeypatch.context() as patch:
        def failed_parser(*args, **kwargs):
            raise MemoryError("resource unavailable")
        patch.setattr(loader, "source_policy", failed_parser)
        result = json.loads(loader.read_metadata_json_uncached(str(path)))
        assert not result["ok"] and not result.get("invalid_source", False)
    assert json.loads(loader.read_metadata_json_uncached(str(path)))["ok"]

    archive = tmp_path / "source.elyx"
    assert not json.loads(loader.read_metadata_json_uncached(str(archive))).get("invalid_source", False)
    archive.write_bytes(b"not a zip")
    result = json.loads(loader.read_metadata_json_uncached(str(archive)))
    assert not result["ok"] and result["invalid_source"]
    with zipfile.ZipFile(archive, "w") as zf:
        zf.writestr("refmap.yml", "metainfo: metainfo.yml")
        zf.writestr("metainfo.yml", "id: source\nname: Source\nbeta: invalid")
    result = json.loads(loader.read_metadata_json_uncached(str(archive)))
    assert not result["ok"] and result["invalid_source"], result
    metadata = importlib.import_module("elyx_runtime.metadata")
    with monkeypatch.context() as patch:
        def failed_archive(*args, **kwargs):
            raise OSError("read interrupted")
        patch.setattr(metadata, "read_member", failed_archive)
        result = json.loads(loader.read_metadata_json_uncached(str(archive)))
        assert not result["ok"] and not result.get("invalid_source", False), result
    with monkeypatch.context() as patch:
        def failed_manifest(*args, **kwargs):
            raise MemoryError("resource unavailable")
        patch.setattr(metadata, "_yaml_manifest", failed_manifest)
        result = json.loads(loader.read_metadata_json_uncached(str(archive)))
        assert not result["ok"] and not result.get("invalid_source", False), result


def _declare_zip_member_format(path, member, *, flags=0, compression=None):
    # zipfile cannot write encrypted entries. Change both real ZIP headers to
    # declare this feature, reproducing the actual password/format read error
    # without creating or retaining a password or needing external zip tools.
    import struct
    import zipfile
    data = bytearray(path.read_bytes())
    with zipfile.ZipFile(path) as zf:
        central = zf.start_dir
        for info in zf.infolist():
            assert data[central:central + 4] == b"PK\x01\x02"
            if info.filename == member:
                local = info.header_offset
                assert data[local:local + 4] == b"PK\x03\x04"
                for offset in (local + 6, central + 8):
                    old_flags = struct.unpack_from("<H", data, offset)[0]
                    struct.pack_into("<H", data, offset, old_flags | flags)
                if compression is not None:
                    for offset in (local + 8, central + 10):
                        struct.pack_into("<H", data, offset, compression)
                break
            name_size, extra_size, comment_size = struct.unpack_from("<HHH", data, central + 28)
            central += 46 + name_size + extra_size + comment_size
        else:
            raise AssertionError("ZIP fixture member not found")
    path.write_bytes(data)


def _metadata_format_archive(path, *, compression=0):
    import zipfile
    with zipfile.ZipFile(path, "w", compression=compression) as zf:
        zf.writestr("refmap.yaml", "metainfo: metainfo.yml\nmain: main.py\nstrings: strings\n")
        zf.writestr("metainfo.yml", "id: exact_owner\nname: Fixture\n")
        zf.writestr("main.py", "raise RuntimeError('metadata scanner never executes main')")
        zf.writestr("strings/strings_en.json", '{"hello":"Hello"}')
        zf.writestr("unused.json", "not read by metadata")


@pytest.mark.parametrize("member,flags,compression,raw_error,message", [
    ("refmap.yaml", 1, None, RuntimeError, "encrypted"),
    ("metainfo.yml", 1, None, RuntimeError, "encrypted"),
    ("strings/strings_en.json", 1, None, RuntimeError, "encrypted"),
    ("refmap.yaml", 1 << 6, None, NotImplementedError, "encrypted"),
    ("metainfo.yml", 1 << 5, None, NotImplementedError, "patched data"),
    ("metainfo.yml", 0, 222, NotImplementedError, "unsupported ZIP compression"),
])
def test_unsupported_required_zip_metadata_is_definitively_invalid(
        loader, tmp_path, member, flags, compression, raw_error, message):
    import zipfile
    archive = tmp_path / "legacy.encrypted.elyx"
    _metadata_format_archive(archive)
    valid = json.loads(loader.read_metadata_json_uncached(str(archive)))
    assert valid["ok"] and valid["meta"]["id"] == "exact_owner"
    _declare_zip_member_format(archive, member, flags=flags, compression=compression)
    # Verify the actual stdlib raises the previously indeterminate exception.
    with zipfile.ZipFile(archive) as zf, pytest.raises(raw_error):
        zf.read(member)
    result = json.loads(loader.read_metadata_json_uncached(str(archive)))
    assert not result["ok"] and result["invalid_source"] and message in result["error"], result
    assert "meta" not in result, "invalid manifest must not guess an identity"


def test_zip_optional_members_and_real_read_failures_are_distinguished(loader, monkeypatch, tmp_path):
    import zipfile
    archive = tmp_path / "ordinary.elyx"
    _metadata_format_archive(archive)
    # Scan refmap, metainfo and declared strings only. An encrypted/unsupported
    # unrelated member still permits verified ID discovery (loading may fail).
    _declare_zip_member_format(archive, "main.py", flags=1)
    _declare_zip_member_format(archive, "unused.json", compression=222)
    result = json.loads(loader.read_metadata_json_uncached(str(archive)))
    assert result["ok"] and result["meta"]["id"] == "exact_owner", result
    _metadata_format_archive(archive, compression=zipfile.ZIP_DEFLATED)
    with monkeypatch.context() as patch:
        patch.setattr(zipfile, "zlib", None)
        result = json.loads(loader.read_metadata_json_uncached(str(archive)))
        assert not result["ok"] and not result.get("invalid_source", False), result
    for failure in (OSError("read interrupted"), MemoryError("resource unavailable"),
                    RuntimeError("decompressor unavailable"), NotImplementedError("read mechanism unavailable")):
        with monkeypatch.context() as patch:
            def failed_read(*args, **kwargs):
                raise failure
            patch.setattr(zipfile.ZipFile, "read", failed_read)
            result = json.loads(loader.read_metadata_json_uncached(str(archive)))
            assert not result["ok"] and not result.get("invalid_source", False), result
    assert json.loads(loader.read_metadata_json_uncached(str(archive)))["ok"]

    # A missing required entry and a CRC-corrupted stored member are format
    # failures, unlike the injected read/decompression failures above.
    with zipfile.ZipFile(archive, "w") as zf:
        zf.writestr("refmap.yaml/", b"")
    result = json.loads(loader.read_metadata_json_uncached(str(archive)))
    assert not result["ok"] and result["invalid_source"], result
    _metadata_format_archive(archive)
    data = archive.read_bytes().replace(b"id: exact_owner", b"id: exact_owneX", 1)
    archive.write_bytes(data)
    result = json.loads(loader.read_metadata_json_uncached(str(archive)))
    assert not result["ok"] and result["invalid_source"], result


def test_cached_elyx_alias_and_namespace_imports_respect_mode(loader, monkeypatch, tmp_path):
    import importlib
    ns = importlib.import_module("elyx_runtime.namespace")
    root = tmp_path / "extract"
    root.mkdir()
    (root / "__init__.py").write_text("")
    (root / "child.py").write_text("VALUE = 1\n")
    namespace = ns.register_namespace("arch", str(root), [str(root)], execution_guard=lambda *args: None)
    try:
        importlib.import_module("arch")
        importlib.import_module("ElyxPlugins.arch.child")
        state = types.SimpleNamespace(archive_path=str(tmp_path / "arch.elyx"), digest="digest",
                                      metainfo={"id": "arch", "app_version": "13.1.1"}, namespace=namespace)
        runtime = types.ModuleType("elyx_runtime.loader")
        runtime._states = {"arch": state}
        monkeypatch.setitem(sys.modules, runtime.__name__, runtime)
        monkeypatch.setattr(loader, "_source_policy_bridge", lambda: types.SimpleNamespace(
            checkExecutionPolicy=lambda *args: "safe mode", requiresExactAppReview=lambda *args: True))
        monkeypatch.setattr(loader, "_original_import", builtins.__import__)
        monkeypatch.setattr(loader, "_original_import_module", importlib.import_module)
        for name in ("arch", "ElyxPlugins.arch.child"):
            for imported in (loader._sandboxed_import, loader._sandboxed_import_module):
                with pytest.raises(ImportError, match="safe mode"):
                    imported(name)
    finally:
        ns.unregister_namespace("arch")
        ns.evict_modules("arch")


@pytest.mark.parametrize("plugin_id", ["json", "yaml", "base_plugin"])
def test_elyx_id_collision_does_not_gate_ordinary_stdlib_or_sdk_import(loader, monkeypatch, tmp_path, plugin_id):
    import importlib
    real_module = importlib.import_module(plugin_id)
    ns = importlib.import_module("elyx_runtime.namespace")
    root = tmp_path / "extract"
    root.mkdir()
    (root / "__init__.py").write_text("NOT_ORDINARY = True\n")
    namespace = ns.register_namespace(plugin_id, str(root), [str(root)], execution_guard=lambda *args: None)
    try:
        assert not namespace.claims_id
        state = types.SimpleNamespace(archive_path=str(tmp_path / (plugin_id + ".elyx")), digest="digest",
                                      metainfo={"id": plugin_id}, namespace=namespace)
        runtime = types.ModuleType("elyx_runtime.loader")
        runtime._states = {plugin_id: state}
        monkeypatch.setitem(sys.modules, runtime.__name__, runtime)
        calls = []
        def policy(*args):
            calls.append(args)
            return "safe mode"
        monkeypatch.setattr(loader, "_source_policy_bridge", lambda: types.SimpleNamespace(
            checkExecutionPolicy=policy, requiresExactAppReview=lambda *args: False))
        monkeypatch.setattr(loader, "_original_import", builtins.__import__)
        monkeypatch.setattr(loader, "_original_import_module", importlib.import_module)
        assert loader._sandboxed_import(plugin_id) is real_module
        assert loader._sandboxed_import_module(plugin_id) is real_module
        assert not calls
        with pytest.raises(ImportError, match="safe mode"):
            loader._sandboxed_import_module("ElyxPlugins." + plugin_id)
        assert calls
    finally:
        ns.unregister_namespace(plugin_id)
        ns.evict_modules(plugin_id)


def test_mode_flip_during_elyx_on_load_discards_actual_namespace(loader, monkeypatch, tmp_path):
    import zipfile
    import importlib
    mode = {"safe": False}
    signal = types.ModuleType("elyx_policy_fixture_signal")
    signal.flip = lambda: mode.update(safe=True)
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    path = tmp_path / "late_elyx.elyx"
    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("refmap.yml", "metainfo: metainfo.yml\nmain: main.py\n")
        archive.writestr("metainfo.yml", "id: late_elyx\nname: Late Elyx\n")
        archive.writestr("main.py", "from base_plugin import BasePlugin\nimport elyx_policy_fixture_signal\nclass Late(BasePlugin):\n    def on_plugin_load(self):\n        elyx_policy_fixture_signal.flip()\n")
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: types.SimpleNamespace(
        checkExecutionPolicy=lambda *args: "safe mode" if mode["safe"] else None,
        requiresExactAppReview=lambda *args: False))
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(sys, "path", [*sys.path])
    result = json.loads(loader.load_plugin(str(path), "late_elyx"))
    assert not result["ok"] and "safe mode" in result["error"] and mode["safe"]
    runtime = importlib.import_module("elyx_runtime")
    assert runtime.get_state("late_elyx") is None and "late_elyx" not in loader.plugins
    assert not any(name.startswith("ElyxPlugins.late_elyx") for name in sys.modules)


@pytest.mark.parametrize("flip_during", ["compile", "module"])
def test_verified_dynamic_helper_mode_flip_not_cached(loader, monkeypatch, tmp_path, flip_during):
    import importlib
    mode = {"safe": False, "executed": False}
    signal = types.ModuleType("dynamic_policy_fixture_signal")
    def ran():
        mode["executed"] = True
        if flip_during == "module":
            mode["safe"] = True
    signal.ran = ran
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    path = tmp_path / "dynamic_late.py"
    path.write_text("import dynamic_policy_fixture_signal\ndynamic_policy_fixture_signal.ran()\n")
    bridge = types.SimpleNamespace(checkExecutionPolicy=lambda *args: "safe mode" if mode["safe"] else None,
                                   requiresExactAppReview=lambda *args: False)
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: bridge)
    monkeypatch.setattr(loader, "_plugins_dir_cached", str(tmp_path))
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_original_import", builtins.__import__)
    monkeypatch.setattr(loader, "_original_import_module", importlib.import_module)
    monkeypatch.setattr(loader, "_direct_plugin_caller", lambda: "consumer")
    monkeypatch.setattr(sys, "meta_path", [loader._PermissionFinder(), *sys.meta_path])
    monkeypatch.setattr(sys, "path", [*sys.path, str(tmp_path)])
    if flip_during == "compile":
        def compile_and_flip(*args, **kwargs):
            code = builtins.compile(*args, **kwargs)
            mode["safe"] = True
            return code
        monkeypatch.setattr(loader, "compile", compile_and_flip, raising=False)
    with pytest.raises(ImportError, match="safe mode"):
        loader._sandboxed_import_module("dynamic_late")
    assert mode["executed"] is (flip_during == "module")
    assert "dynamic_late" not in sys.modules and "dynamic_late" not in loader._source_records


def test_installation_trial_rejects_normal_review_source_swap_before_python_body(loader, monkeypatch, tmp_path):
    import hashlib
    state = {"ran": False}
    signal = types.ModuleType("trial_policy_fixture_signal")
    signal.run = lambda: state.update(ran=True)
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    path = tmp_path / "trial_review.py"
    reviewed = ('__id__ = "trial_review"\n__name__ = "Review"\n__app_version__ = "12.9.2"\n'
                'import trial_policy_fixture_signal\ntrial_policy_fixture_signal.run()\n'
                'from base_plugin import BasePlugin\nclass Trial(BasePlugin):\n    pass\n')
    path.write_text(reviewed)
    expected = hashlib.sha256(path.read_bytes()).hexdigest()
    observed = []
    def policy(pid, source, digest, managed, lifecycle, app, sdk, beta, requires, token):
        observed.append((pid,digest,token))
        if token != "opaque-host-token" or digest != expected:
            return "plugin file changed; review it again"
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: types.SimpleNamespace(
        checkExecutionPolicy=policy, requiresExactAppReview=lambda *args: False))
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path])
    # Same managed identity and normal version; altered body still must not run.
    path.write_text(reviewed + "# changed after A preflight\n")
    result = json.loads(loader.load_plugin(str(path), "trial_review", "opaque-host-token"))
    assert not result["ok"] and "review it again" in result["error"] and not state["ran"]
    assert observed[-1] == ("trial_review", hashlib.sha256(path.read_bytes()).hexdigest(), "opaque-host-token")
    # Exact original bytes without host token are likewise blocked during trial.
    path.write_text(reviewed)
    result = json.loads(loader.load_plugin(str(path), "trial_review"))
    assert not result["ok"] and not state["ran"]
    # The approved staged digest + scoped token allows the legitimate trial.
    result = json.loads(loader.load_plugin(str(path), "trial_review", "opaque-host-token"))
    assert result["ok"] and state["ran"]
    assert getattr(loader._context_state, "replacement_trial", None) is None
    loader.unload_plugin("trial_review")


def test_no_pip_trial_rejects_actual_nonempty_runtime_metadata(loader, monkeypatch, tmp_path):
    state = {"executed": 0, "requirements": 0}
    signal = types.ModuleType("nopip_fixture_signal")
    signal.run = lambda: state.update(executed=state["executed"] + 1)
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    monkeypatch.setattr(loader.pip_controller, "ensure_requirements", lambda *a: state.update(requirements=state["requirements"] + 1), raising=False)
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: types.SimpleNamespace(checkExecutionPolicy=lambda *args: None, requiresExactAppReview=lambda *args: False))
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path])
    path = tmp_path / "nopip_runtime.py"
    body = ('__id__ = "nopip_runtime"\n__name__ = "No pip"\n'
            'import nopip_fixture_signal as s\ns.run()\nfrom base_plugin import BasePlugin\nclass Demo(BasePlugin): pass\n')
    path.write_text('__requirements__ = ["real==1"]\n' + body)
    blocked = json.loads(loader.load_plugin(str(path), "nopip_runtime", "host-token", False, True))
    assert not blocked["ok"] and "cannot mutate pip references" in blocked["error"]
    assert state == {"executed": 0, "requirements": 0} and not loader.pip_mutation_blocked()
    path.write_text(body)
    good = json.loads(loader.load_plugin(str(path), "nopip_runtime", "host-token", False, True))
    assert good["ok"] and state == {"executed": 1, "requirements": 0} and not loader.pip_mutation_blocked()
    loader.unload_plugin("nopip_runtime")
    # The Android read-only bridge fences a different Python thread/context
    # too, even without the local trial TLS. An unavailable bridge fails closed.
    monkeypatch.setattr(sys, "getandroidapilevel", lambda: 34, raising=False)
    monkeypatch.setattr(loader, "_runtime_dispatch_bridge", types.SimpleNamespace(isPipMutationBlocked=lambda: True))
    with pytest.raises(RuntimeError, match="cannot mutate pip references"):
        loader._ensure_requirements("other", ["real==1"])
    monkeypatch.setattr(loader, "_runtime_dispatch_bridge", types.SimpleNamespace())
    assert loader.pip_mutation_blocked()
    assert state["requirements"] == 0


@pytest.mark.parametrize("same_digest", [False, True])
def test_elyx_failed_trial_preserves_committed_source_and_same_stem_wheel(loader, monkeypatch, tmp_path, same_digest):
    import hashlib
    import importlib
    import io
    import zipfile
    signal = types.ModuleType("elyx_artifact_trial_signal")
    signal.fail = False
    signal.values = []
    def seen(value):
        signal.values.append(value)
        if signal.fail:
            raise RuntimeError("candidate failure")
    signal.seen = seen
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    path = tmp_path / "artifact_demo.elyx"
    def build(value, app=None):
        wheel = io.BytesIO()
        with zipfile.ZipFile(wheel, "w") as z:
            z.writestr("wheel_helper.py", f"VALUE = {value}\n")
        with zipfile.ZipFile(path, "w") as z:
            z.writestr("refmap.yml", "metainfo: metainfo.yml\nmain: main.py\nwheels: wheels\n")
            z.writestr("metainfo.yml", "id: artifact_demo\nname: Demo\n" + (f'app_version: "{app}"\n' if app else ""))
            z.writestr("main.py", "from base_plugin import BasePlugin\nimport wheel_helper\nimport elyx_artifact_trial_signal\nEXTRA = 0\nclass Demo(BasePlugin):\n    def on_plugin_load(self):\n        elyx_artifact_trial_signal.seen(wheel_helper.VALUE + EXTRA)\n")
            z.writestr("wheels/same.whl", wheel.getvalue())
        return path.read_bytes()
    old = build(10)
    old_digest = hashlib.sha256(old).hexdigest()
    committed = {}
    def commit(pid, digest, generation, token):
        committed[pid] = digest + ":" + generation
        return True
    bridge = types.SimpleNamespace(checkExecutionPolicy=lambda *args: None,
        requiresExactAppReview=lambda app, sdk: bool(app and "13.1.1" in app),
        getElyxGeneration=lambda pid: committed.get(pid), commitElyxGeneration=commit)
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: bridge)
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path])
    runtime = importlib.import_module("elyx_runtime")
    pid = "artifact_demo"
    assert json.loads(loader.load_plugin(str(path), pid))["ok"]
    old_state = runtime.get_state(pid)
    old_pointer = committed[pid]
    old_root = Path(old_state.extract_dir)
    old_wheel = Path(old_state.wheel_dirs[0], "wheel_helper.py")
    # Ordinary dev sync edits the *committed* tree; ordinary reload retains it.
    main = old_root / "main.py"
    main.write_text(main.read_text().replace("EXTRA = 0", "EXTRA = 5"))
    assert json.loads(loader.load_plugin(str(path), pid))["ok"]
    assert signal.values[-1] == 15 and runtime.get_state(pid).extract_dir == str(old_root)
    old_pointer = committed[pid]
    # External experimental candidate changes same filename wheel; a normal
    # same-digest trial must also use a fresh generation, not edited prior tree.
    if not same_digest:
        build(99, ">=13.1.1")
    signal.fail = True
    result = json.loads(loader.load_plugin(str(path), pid, "candidate-token"))
    assert not result["ok"] and "candidate failure" in result["error"]
    assert signal.values[-1] == (10 if same_digest else 99)
    assert committed[pid] == old_pointer
    assert old_wheel.read_text() == "VALUE = 10\n" and "EXTRA = 5" in main.read_text()
    # Java A restores old signed pointer and bytes; rollback trial must reuse
    # old ordinary live-sync generation and exact previous wheel.
    path.write_bytes(old)
    signal.fail = False
    assert json.loads(loader.load_plugin(str(path), pid, "rollback-token", True))["ok"]
    assert signal.values[-1] == 15 and committed[pid] == old_pointer
    restored = runtime.get_state(pid)
    assert restored.extract_dir == str(old_root) and Path(restored.wheel_dirs[0], "wheel_helper.py") == old_wheel
    assert len(list(old_root.parent.iterdir())) >= 2  # no trial-time GC
    # Next ordinary successful load GC's failed candidate only, after pointer is durable.
    assert json.loads(loader.load_plugin(str(path), pid))["ok"]
    assert list(old_root.parent.iterdir()) == [old_root]
    loader.unload_plugin(pid)


def test_elyx_successful_trial_publishes_generation_but_defers_gc(loader, monkeypatch, tmp_path):
    import hashlib
    import importlib
    import io
    import zipfile
    path = tmp_path / "artifact_commit.elyx"
    pointer = {}
    def build(value):
        wheel = io.BytesIO()
        with zipfile.ZipFile(wheel, "w") as z:
            z.writestr("helper.py", f"VALUE = {value}\n")
        with zipfile.ZipFile(path, "w") as z:
            z.writestr("refmap.yml", "metainfo: metainfo.yml\nmain: main.py\nwheels: wheels\n")
            z.writestr("metainfo.yml", "id: artifact_commit\nname: Commit\n")
            z.writestr("main.py", "from base_plugin import BasePlugin\nimport helper\nclass Demo(BasePlugin):\n    def on_plugin_load(self): self.value = helper.VALUE\n")
            z.writestr("wheels/same.whl", wheel.getvalue())
        return hashlib.sha256(path.read_bytes()).hexdigest()
    def commit(pid, digest, generation, token):
        pointer[pid] = digest + ":" + generation
        return True
    bridge = types.SimpleNamespace(checkExecutionPolicy=lambda *args: None,
        requiresExactAppReview=lambda *args: False, getElyxGeneration=lambda pid: pointer.get(pid), commitElyxGeneration=commit)
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: bridge)
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path])
    runtime = importlib.import_module("elyx_runtime")
    pid = "artifact_commit"
    old_digest = build(1)
    assert json.loads(loader.load_plugin(str(path), pid))["ok"]
    old = runtime.get_state(pid)
    new_digest = build(2)
    assert json.loads(loader.load_plugin(str(path), pid, "trial-token"))["ok"]
    candidate = runtime.get_state(pid)
    assert loader.plugins[pid].instance.value == 2
    assert pointer[pid] == new_digest + ":" + candidate.artifact_generation
    assert Path(old.extract_dir).exists() and Path(old.wheel_dirs[0]).exists()
    # Simulate authenticated commit followed by a successful ordinary reload.
    assert json.loads(loader.load_plugin(str(path), pid))["ok"]
    assert runtime.get_state(pid).extract_dir == candidate.extract_dir
    assert not Path(old.extract_dir).exists() and not Path(old.wheel_dirs[0]).exists()
    assert loader.plugins[pid].instance.value == 2
    loader.unload_plugin(pid)


def test_elyx_artifact_dirfd_guard_covers_os_and_posix_open(loader, monkeypatch, tmp_path):
    import os
    import posix
    from extera_utils import audit_gate
    root = tmp_path / "plugins"
    generation = root / ".elyx_extracted" / "demo" / "generation"
    generation.mkdir(parents=True)
    source = generation / "asset.txt"
    source.write_text("old")
    journal = tmp_path / "no_backup" / ".plugin-replacements"
    journal.mkdir(parents=True)
    (journal / "manifest").write_text("private")
    monkeypatch.setattr(audit_gate, "_storage_roots", ((str(journal),), str(root)))
    monkeypatch.setattr(loader, "_direct_plugin_caller", lambda: "demo")
    original = os.open
    fd = original(generation, os.O_RDONLY | os.O_DIRECTORY)
    jfd = original(journal, os.O_RDONLY | os.O_DIRECTORY)
    try:
        with monkeypatch.context() as m:
            m.setattr(os, "open", original)
            m.setattr(posix, "open", posix.open)
            loader._install_artifact_dirfd_guard()
            for opener in (os.open, posix.open):
                with pytest.raises(PermissionError, match="Elyx artifact"):
                    opener("asset.txt", os.O_WRONLY | os.O_TRUNC, dir_fd=fd)
                rd = opener("asset.txt", os.O_RDONLY, dir_fd=fd)
                os.close(rd)
                with pytest.raises(PermissionError, match="replacement journals"):
                    opener("manifest", os.O_RDONLY, dir_fd=jfd)
        assert source.read_text() == "old"
    finally:
        os.close(fd)
        os.close(jfd)


@pytest.mark.parametrize("error", ["Elyx generation signing unavailable; restart app", "Elyx artifact authorization invalid; uninstall and review the archive again"])
def test_elyx_generation_authority_failure_precedes_extraction_or_lifecycle(loader, monkeypatch, tmp_path, error):
    import zipfile
    signal = types.ModuleType("elyx_authority_fixture_signal")
    signal.ran = False
    signal.run = lambda: setattr(signal, "ran", True)
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    path = tmp_path / "authority.elyx"
    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("refmap.yml", "metainfo: metainfo.yml\nmain: main.py\n")
        archive.writestr("metainfo.yml", "id: authority\nname: Authority\n")
        archive.writestr("main.py", "import elyx_authority_fixture_signal\nelyx_authority_fixture_signal.run()\nfrom base_plugin import BasePlugin\nclass Demo(BasePlugin): pass\n")
    def unavailable(pid):
        raise RuntimeError(error)
    bridge = types.SimpleNamespace(checkExecutionPolicy=lambda *args: None,
        requiresExactAppReview=lambda *args: False, getElyxGeneration=unavailable)
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: bridge)
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    result = json.loads(loader.load_plugin(str(path), "authority"))
    assert not result["ok"] and error in result["error"] and not signal.ran
    assert not (tmp_path / ".elyx_extracted").exists()


@pytest.mark.parametrize("mode", ["plugin disabled", "safe mode", "master disabled"])
def test_elyx_teardown_cached_relative_helper_only(loader, monkeypatch, tmp_path, mode):
    import importlib
    import zipfile
    signal = types.ModuleType("elyx_teardown_fixture_signal")
    state = {"mode": None, "cleanups": [], "blocked": []}
    signal.cleanup = lambda label: state["cleanups"].append(label)
    signal.blocked = lambda label: state["blocked"].append(label)

    def nested():
        with loader.plugin_context("another_plugin"):
            with pytest.raises(ImportError):
                importlib.import_module("ElyxPlugins.cleanup_elyx.helpers")
            with pytest.raises(ImportError):
                loader._sandboxed_import("ElyxPlugins", fromlist=("cleanup_elyx",))
            state["blocked"].append("nested")
        assert loader.current_plugin_id() == "cleanup_elyx"

    signal.nested = nested
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    path = tmp_path / "cleanup_elyx.elyx"
    global_helper = tmp_path / "elyx_cleanup_global.py"
    global_helper.write_text("import elyx_teardown_fixture_signal as s\ndef setup(): pass\ndef cleanup(): s.cleanup('global helper')\n")
    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("refmap.yml", "metainfo: metainfo.yml\nmain: main.py\n")
        archive.writestr("metainfo.yml", "id: cleanup_elyx\nname: Cleanup\n")
        archive.writestr("__init__.py", "")
        archive.writestr("helpers.py", "import elyx_teardown_fixture_signal as s\ndef setup(): pass\ndef cleanup(label): s.cleanup(label)\n")
        archive.writestr("fresh.py", "import elyx_teardown_fixture_signal as s\ns.cleanup('BAD fresh')\n")
        archive.writestr("main.py", "from base_plugin import BasePlugin\nfrom .helpers import setup as local_setup\nfrom elyx_cleanup_global import setup as global_setup\nlocal_setup(); global_setup()\nimport importlib\nimport elyx_teardown_fixture_signal as s\nclass Cleanup(BasePlugin):\n    def on_plugin_unload(self):\n        from .helpers import cleanup\n        cleanup('relative')\n        s.nested()\n        from . import helpers\n        helpers.cleanup('from package')\n        importlib.import_module('.helpers', __package__).cleanup('importlib')\n        from elyx_cleanup_global import cleanup as global_cleanup\n        global_cleanup()\n        try:\n            from . import fresh\n        except ImportError:\n            s.blocked('relative')\n        try:\n            importlib.import_module('.fresh', __package__)\n        except ImportError:\n            s.blocked('importlib')\n")
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: types.SimpleNamespace(
        checkExecutionPolicy=lambda *args: state["mode"], requiresExactAppReview=lambda *args: False))
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_plugins_dir_cached", str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path, str(tmp_path)])
    monkeypatch.setattr(sys, "meta_path", [loader._PermissionFinder(), *sys.meta_path])
    monkeypatch.delitem(sys.modules, "elyx_cleanup_global", raising=False)
    # Real wrappers for cached importlib/builtin paths; the namespace itself
    # also exercises its actual per-module __import__ redirector.
    monkeypatch.setattr(loader, "_original_import", builtins.__import__)
    monkeypatch.setattr(loader, "_original_import_module", importlib.import_module)
    namespace = importlib.import_module("elyx_runtime.namespace")
    # The fixture replaces sys.meta_path; restore the finder's installed flag
    # along with that list so subsequent parametrized cases use the real finder.
    monkeypatch.setattr(namespace, "_finder_installed", any(type(finder) is namespace._ElyxFinder for finder in sys.meta_path))
    monkeypatch.setattr(namespace, "_ORIGINAL_IMPORT", loader._sandboxed_import)
    with monkeypatch.context() as hooks:
        hooks.setattr(importlib, "import_module", loader._sandboxed_import_module)
        hooks.setattr(builtins, "__import__", loader._sandboxed_import)
        result = json.loads(loader.load_plugin(str(path), "cleanup_elyx"))
        assert result["ok"], result
        owner_module = loader.plugins["cleanup_elyx"].module
        state["mode"] = mode
        # Existing instance unload runs after Java mode changes.
        loader.unload_plugin("cleanup_elyx")
    assert id(owner_module) not in loader._headerless_imports
    assert state["cleanups"] == ["relative", "from package", "importlib", "global helper"]
    monkeypatch.delitem(sys.modules, "elyx_cleanup_global", raising=False)
    assert state["blocked"] == ["nested", "relative", "importlib"]
    assert "cleanup_elyx" not in loader.plugins and not any(name.startswith("ElyxPlugins.cleanup_elyx") for name in sys.modules)
    assert getattr(loader._context_state, "teardown_imports", None) is None


@pytest.mark.parametrize("mode", ["plugin disabled", "safe mode", "master disabled"])
@pytest.mark.parametrize("style", ["from_as", "module_as", "importlib"])
def test_plain_teardown_uses_cached_own_helper_without_new_neighbour_code(loader, monkeypatch, tmp_path, mode, style):
    import importlib
    signal = types.ModuleType("plain_teardown_fixture_signal")
    state = {"mode": None, "cleanups": [], "blocked": []}
    signal.cleanup = lambda label: state["cleanups"].append(label)
    signal.blocked = lambda: state["blocked"].append(True)

    def nested():
        with loader.plugin_context("another_plugin"):
            with pytest.raises(ImportError):
                importlib.import_module("cleanup_helper")
            state["blocked"].append("nested")
        assert loader.current_plugin_id() == "cleanup_plain"

    signal.nested = nested
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    source = tmp_path / "cleanup_plain.py"
    helper = tmp_path / "cleanup_helper.py"
    fresh = tmp_path / "cleanup_fresh.py"
    child = tmp_path / "cleanup_child.py"
    foreign = tmp_path / "cleanup_foreign.py"
    other = tmp_path / "cleanup_other.py"
    helper.write_text("import importlib\nimport plain_teardown_fixture_signal as s\ndef setup(): importlib.import_module('cleanup_child').setup()\ndef cleanup():\n    from cleanup_child import cleanup as child_cleanup\n    child_cleanup()\n    s.cleanup('helper')\n")
    child.write_text("import plain_teardown_fixture_signal as s\ndef setup(): pass\ndef cleanup(): s.cleanup('child')\n")
    fresh.write_text("import plain_teardown_fixture_signal as s\ns.cleanup('BAD fresh')\n")
    foreign.write_text("import plain_teardown_fixture_signal as s\ndef cleanup(): s.cleanup('BAD foreign')\n")
    other.write_text('__id__ = "cleanup_other"\n__name__ = "Other"\nfrom base_plugin import BasePlugin\ndef borrow():\n    from cleanup_helper import cleanup\n    cleanup()\nclass Other(BasePlugin): pass\n')
    initial = {
        "from_as": "from cleanup_helper import setup as initial_setup\ninitial_setup()\n",
        "module_as": "import cleanup_helper as helper_alias\nhelper_alias.setup()\n",
        "importlib": "import importlib\nimportlib.import_module('cleanup_helper').setup()\n",
    }[style]
    source.write_text('__id__ = "cleanup_plain"\n__name__ = "Cleanup"\nfrom base_plugin import BasePlugin\n' + initial + 'import sys\nimport plain_teardown_fixture_signal as s\ntry:\n    from cleanup_foreign import missing\nexcept ImportError:\n    pass\nincidental_reference = sys.modules["cleanup_foreign"]\ndef cleanup(): s.cleanup("self")\nclass Demo(BasePlugin):\n    def on_plugin_unload(self):\n        from cleanup_plain import cleanup\n        cleanup()\n        s.nested()\n        try:\n            s.foreign_managed()\n        except ImportError:\n            s.blocked()\n        from cleanup_helper import cleanup\n        cleanup()\n        try:\n            from cleanup_foreign import cleanup as foreign_cleanup\n            foreign_cleanup()\n        except ImportError:\n            s.blocked()\n        try:\n            import cleanup_fresh\n        except ImportError:\n            s.blocked()\n')
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: types.SimpleNamespace(
        checkExecutionPolicy=lambda *args: state["mode"], requiresExactAppReview=lambda *args: False))
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_plugins_dir_cached", str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path, str(tmp_path)])
    monkeypatch.setattr(sys, "meta_path", [loader._PermissionFinder(), *sys.meta_path])
    monkeypatch.setattr(loader, "_original_import", builtins.__import__)
    monkeypatch.setattr(loader, "_original_import_module", importlib.import_module)
    for name in ("cleanup_plain", "cleanup_helper", "cleanup_fresh", "cleanup_child", "cleanup_foreign", "cleanup_other"):
        monkeypatch.delitem(sys.modules, name, raising=False)
    # Install only the import wrapper in the fixture, preserving pytest's
    # global process sandbox outside this scoped test.
    with monkeypatch.context() as hooks:
        hooks.setattr(builtins, "__import__", loader._sandboxed_import)
        hooks.setattr(importlib, "import_module", loader._sandboxed_import_module)
        result = json.loads(loader.load_plugin(str(other), "cleanup_other"))
        assert result["ok"], result
        # No plugin_context switch here: the actual foreign managed frame must
        # still be refused the unload owner's previously authorized helper.
        signal.foreign_managed = loader.plugins["cleanup_other"].module.borrow
        result = json.loads(loader.load_plugin(str(source), "cleanup_plain"))
        assert result["ok"], result
        previous_module = loader.plugins["cleanup_plain"].module
        state["mode"] = mode
        loader.unload_plugin("cleanup_plain")
        loader.unload_plugin("cleanup_other")
    assert state["cleanups"] == ["self", "child", "helper"] and state["blocked"] == ["nested", True, True, True]
    assert "cleanup_plain" not in loader.plugins and "cleanup_plain" not in sys.modules and "cleanup_fresh" not in sys.modules
    assert id(previous_module) not in loader._headerless_imports
    assert getattr(loader._context_state, "teardown_imports", None) is None
    for name in ("cleanup_helper", "cleanup_child", "cleanup_foreign"):
        monkeypatch.delitem(sys.modules, name, raising=False)


@pytest.mark.parametrize("owned", [False, True])
def test_elyx_teardown_ignores_unrelated_bad_metadata_and_survives_owned_failure(loader, monkeypatch, tmp_path, owned):
    import zipfile
    signal = types.ModuleType("elyx_teardown_bad_metadata_signal")
    calls = []
    signal.record = calls.append
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    pid = "bad_teardown_metadata"
    path = tmp_path / (pid + ".elyx")
    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("refmap.yml", "metainfo: metainfo.yml\nmain: main.py\n")
        archive.writestr("metainfo.yml", "id: " + pid + "\nname: Cleanup\n")
        archive.writestr("main.py", "from base_plugin import BasePlugin\nimport elyx_teardown_bad_metadata_signal as s\nclass Cleanup(BasePlugin):\n    def on_plugin_unload(self): s.record('unload')\n    def _exteraless_cleanup_resources(self): s.record('resources')\n")
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: None)
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path])
    result = json.loads(loader.load_plugin(str(path), pid))
    assert result["ok"], result
    inspected = []

    class BadMetadata(types.ModuleType):
        def __getattribute__(self, attr):
            if attr == "__spec__":
                inspected.append(attr)
                raise RuntimeError("malformed module metadata")
            return super().__getattribute__(attr)

    name = f"ElyxPlugins.{pid}.malformed" if owned else "unrelated_malformed_module"
    with monkeypatch.context() as cache:
        cache.setitem(sys.modules, name, BadMetadata(name))
        loader.unload_plugin(pid)
    assert calls == ["unload", "resources"]
    # Owned malformed module metadata is no longer probed at all, just as
    # unrelated metadata is ignored. Cleanup still runs normally.
    assert not inspected
    assert pid not in loader.plugins and not any(name.startswith("ElyxPlugins." + pid) for name in sys.modules)
    assert getattr(loader._context_state, "teardown_imports", None) is None


@pytest.mark.parametrize("forget_record", [False, True])
def test_plain_teardown_rejects_replaced_headerless_object(loader, monkeypatch, tmp_path, forget_record):
    import importlib
    signal = types.ModuleType("stale_teardown_fixture_signal")
    calls = []
    signal.record = calls.append
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    source = tmp_path / "stale_cleanup.py"
    helper = tmp_path / "stale_cleanup_helper.py"
    helper.write_text("def setup(): pass\n")
    source.write_text('__id__="stale_cleanup"\n__name__="Stale"\nfrom base_plugin import BasePlugin\nfrom stale_cleanup_helper import setup\nimport stale_teardown_fixture_signal as s\nclass Demo(BasePlugin):\n    def on_plugin_unload(self):\n        try:\n            from stale_cleanup_helper import cleanup\n            cleanup()\n        except ImportError:\n            s.record("blocked")\n')
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: None)
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_plugins_dir_cached", str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path, str(tmp_path)])
    monkeypatch.setattr(sys, "meta_path", [loader._PermissionFinder(), *sys.meta_path])
    monkeypatch.setattr(loader, "_original_import", builtins.__import__)
    monkeypatch.setattr(loader, "_original_import_module", importlib.import_module)
    for name in ("stale_cleanup", "stale_cleanup_helper"):
        monkeypatch.delitem(sys.modules, name, raising=False)
    with monkeypatch.context() as hooks:
        hooks.setattr(builtins, "__import__", loader._sandboxed_import)
        hooks.setattr(importlib, "import_module", loader._sandboxed_import_module)
        result = json.loads(loader.load_plugin(str(source), "stale_cleanup"))
        assert result["ok"], result
        old_module = loader.plugins["stale_cleanup"].module
        fake = types.ModuleType("stale_cleanup_helper")
        fake.cleanup = lambda: calls.append("BAD replacement")
        monkeypatch.setitem(sys.modules, fake.__name__, fake)
        if forget_record:
            loader._source_records.pop(fake.__name__)
        loader.unload_plugin("stale_cleanup")
        assert id(old_module) not in loader._headerless_imports
    assert calls == ["blocked"]


@pytest.mark.parametrize("mode", ["plugin disabled", "safe mode", "master disabled"])
@pytest.mark.parametrize("binding", ["module", "from_as"])
def test_plain_teardown_records_successful_circular_partial_import(loader, monkeypatch, tmp_path, mode, binding):
    import importlib
    source = tmp_path / "circular_owner.py"
    helper = tmp_path / "circular_helper.py"
    signal = types.ModuleType("circular_teardown_signal")
    state = {"mode": None, "calls": [], "partial": []}
    signal.record = state["calls"].append
    signal.partial = lambda: state["partial"].append(bool(sys.modules["circular_helper"].__spec__._initializing))
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    helper.write_text("import circular_teardown_signal as s\ndef cleanup(): s.record('helper')\nimport circular_owner\n")
    initial = "import circular_helper as helper_alias" if binding == "module" else "from circular_helper import cleanup as setup"
    source.write_text('__id__="circular_owner"\n__name__="Circular"\nfrom base_plugin import BasePlugin\n' + initial + '\nimport circular_teardown_signal as s\ns.partial()\nclass Demo(BasePlugin):\n    def on_plugin_unload(self):\n        from circular_helper import cleanup as finish\n        finish()\n')
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: types.SimpleNamespace(
        checkExecutionPolicy=lambda *args: state["mode"], requiresExactAppReview=lambda *args: False))
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_plugins_dir_cached", str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path, str(tmp_path)])
    monkeypatch.setattr(sys, "meta_path", [loader._PermissionFinder(), *sys.meta_path])
    monkeypatch.setattr(loader, "_original_import", builtins.__import__)
    monkeypatch.setattr(loader, "_original_import_module", importlib.import_module)
    for name in ("circular_owner", "circular_helper"):
        monkeypatch.delitem(sys.modules, name, raising=False)
    with monkeypatch.context() as hooks:
        hooks.setattr(builtins, "__import__", loader._sandboxed_import)
        hooks.setattr(importlib, "import_module", loader._sandboxed_import_module)
        result = json.loads(loader.load_plugin(str(source), "circular_owner"))
        assert result["ok"], result
        owner = loader.plugins["circular_owner"].module
        assert state["partial"] == [True]  # exact partial object actually bound
        assert not sys.modules["circular_helper"].__spec__._initializing
        state["mode"] = mode
        loader.unload_plugin("circular_owner")
        assert id(owner) not in loader._headerless_imports
    assert state["calls"] == ["helper"]
    monkeypatch.delitem(sys.modules, "circular_helper", raising=False)


def test_plain_teardown_refuses_circular_helper_that_never_finishes(loader, monkeypatch, tmp_path):
    import importlib
    source = tmp_path / "circular_failed_owner.py"
    helper = tmp_path / "circular_failed_helper.py"
    signal = types.ModuleType("circular_failed_signal")
    calls = []
    signal.record = calls.append
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    helper.write_text("import circular_failed_signal as s\ndef cleanup(): s.record('BAD failed')\nimport circular_failed_owner\nraise RuntimeError('helper failed initialization')\n")
    source.write_text('__id__="circular_failed_owner"\n__name__="Circular failure"\nfrom base_plugin import BasePlugin\nimport circular_failed_helper\nimport circular_failed_signal as s\nclass Demo(BasePlugin):\n    def on_plugin_unload(self):\n        try:\n            from circular_failed_helper import cleanup\n            cleanup()\n        except ImportError:\n            s.record("blocked")\n')
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: None)
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_plugins_dir_cached", str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path, str(tmp_path)])
    monkeypatch.setattr(sys, "meta_path", [loader._PermissionFinder(), *sys.meta_path])
    monkeypatch.setattr(loader, "_original_import", builtins.__import__)
    monkeypatch.setattr(loader, "_original_import_module", importlib.import_module)
    for name in ("circular_failed_owner", "circular_failed_helper"):
        monkeypatch.delitem(sys.modules, name, raising=False)
    with monkeypatch.context() as hooks:
        hooks.setattr(builtins, "__import__", loader._sandboxed_import)
        hooks.setattr(importlib, "import_module", loader._sandboxed_import_module)
        result = json.loads(loader.load_plugin(str(source), "circular_failed_owner"))
        assert result["ok"], result
        owner = loader.plugins["circular_failed_owner"].module
        assert "circular_failed_helper" not in sys.modules and "circular_failed_helper" not in loader._source_records
        loader.unload_plugin("circular_failed_owner")
        assert id(owner) not in loader._headerless_imports
    assert calls == ["blocked"]


@pytest.mark.parametrize("mode", ["plugin disabled", "safe mode", "master disabled"])
def test_plain_teardown_late_import_belongs_to_direct_cross_plugin_owner(loader, monkeypatch, tmp_path, mode):
    import importlib
    owner = tmp_path / "late_owner.py"
    caller = tmp_path / "late_caller.py"
    helper = tmp_path / "late_helper.py"
    signal = types.ModuleType("late_teardown_signal")
    state = {"mode": None, "calls": [], "ctx": []}
    signal.record = state["calls"].append
    signal.context = lambda: state["ctx"].append(loader.current_plugin_id())
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    helper.write_text("import late_teardown_signal as s\ndef cleanup(): s.record('owner helper')\n")
    owner.write_text('__id__="late_owner"\n__name__="Owner"\nfrom base_plugin import BasePlugin\nimport late_teardown_signal as s\ndef prepare():\n    s.context()\n    global late_helper\n    import late_helper\nclass Owner(BasePlugin):\n    def on_plugin_unload(self):\n        from late_helper import cleanup\n        cleanup()\n')
    caller.write_text('__id__="late_caller"\n__name__="Caller"\nfrom base_plugin import BasePlugin\nimport late_owner\nimport late_teardown_signal as s\nclass Caller(BasePlugin):\n    def on_plugin_load(self): late_owner.prepare()\n    def on_plugin_unload(self):\n        try:\n            from late_helper import cleanup\n            cleanup()\n        except ImportError:\n            s.record("caller blocked")\n')
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: types.SimpleNamespace(
        checkExecutionPolicy=lambda *args: state["mode"], requiresExactAppReview=lambda *args: False))
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_plugins_dir_cached", str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path, str(tmp_path)])
    monkeypatch.setattr(sys, "meta_path", [loader._PermissionFinder(), *sys.meta_path])
    monkeypatch.setattr(loader, "_original_import", builtins.__import__)
    monkeypatch.setattr(loader, "_original_import_module", importlib.import_module)
    for name in ("late_owner", "late_caller", "late_helper"):
        monkeypatch.delitem(sys.modules, name, raising=False)
    with monkeypatch.context() as hooks:
        hooks.setattr(builtins, "__import__", loader._sandboxed_import)
        hooks.setattr(importlib, "import_module", loader._sandboxed_import_module)
        for path, pid in ((owner, "late_owner"), (caller, "late_caller")):
            result = json.loads(loader.load_plugin(str(path), pid))
            assert result["ok"], result
        assert state["ctx"] == ["late_caller"]  # actual B import under A lifecycle
        owner_module = loader.plugins["late_owner"].module
        assert owner_module.late_helper is sys.modules["late_helper"]
        state["mode"] = mode
        loader.unload_plugin("late_caller")
        loader.unload_plugin("late_owner")
        assert id(owner_module) not in loader._headerless_imports
    assert state["calls"] == ["caller blocked", "owner helper"]
    monkeypatch.delitem(sys.modules, "late_helper", raising=False)


@pytest.mark.parametrize("min_version, mode, accepted", [
    (None, None, True), (None, "safe mode", False), ("13.1.1", None, False),
])
def test_optional_null_metadata_preview_and_actual_load_share_policy(loader, monkeypatch, tmp_path, min_version, mode, accepted):
    signal = types.ModuleType("null_metadata_fixture_signal")
    executed = []
    signal.run = lambda: executed.append(True)
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    path = tmp_path / "null_policy.py"
    path.write_text('__id__="null_policy"\n__name__="Null Policy"\n__app_version__=None\n__sdk_version__=None\n'
                    + f'__min_version__={min_version!r}\n'
                    + '__requirements__=None\n__permissions__=None\n__beta__=None\nfrom base_plugin import BasePlugin\n'
                      'import null_metadata_fixture_signal as s\ns.run()\nclass Demo(BasePlugin): pass\n')
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path])
    monkeypatch.delitem(sys.modules, "null_policy", raising=False)
    checks = []
    expected_app = ">=" + min_version if min_version is not None else None
    def policy(pid, source, digest, managed, lifecycle, app, sdk, beta, requires, token):
        checks.append((pid, managed, lifecycle, app, sdk, beta, json.loads(requires)))
        if mode:
            return mode
        if app:
            return "requires app " + app
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: types.SimpleNamespace(
        checkExecutionPolicy=policy, requiresExactAppReview=lambda app, sdk: bool(app)))
    preview = json.loads(loader.read_metadata_json_uncached(str(path)))
    assert preview["ok"], preview
    meta = preview["meta"]
    assert meta["app_version"] == expected_app and meta["sdk_version"] is None
    assert meta["requirements"] == [] and meta["permissions_declared"] and meta["permissions"] == []
    assert meta["beta"] is False
    assert not executed
    result = json.loads(loader.load_plugin(str(path), "null_policy"))
    assert result["ok"] is accepted, result
    assert checks and all(check[0] == "null_policy" and check[1] and check[3:] == (expected_app, None, False, {}) for check in checks)
    assert executed == ([True] if accepted else [])
    if accepted:
        loader.unload_plugin("null_policy")


@pytest.mark.parametrize("declarations, expected_app, expected_sdk, denied", [
    ("__app_version__=12.9\n__sdk_version__=1.4", "12.9", "1.4", None),
    ("__app_version__=12.10\n__sdk_version__=1.4", "12.10", "1.4", "requires app 12.10"),
    ("__app_version__=12.9\n__sdk_version__=1.10", "12.9", "1.10", "requires sdk 1.10"),
    ("__min_version__=12.9\n__sdk_version__=1", ">=12.9", "1", None),
])
def test_plain_numeric_preview_and_exact_load_share_lexical_policy(loader, monkeypatch, tmp_path,
                                                             declarations, expected_app, expected_sdk, denied):
    signal = types.ModuleType("numeric_metadata_fixture_signal")
    executed = []
    signal.run = lambda: executed.append(True)
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    path = tmp_path / "plainfixture.py"
    path.write_text('__id__="plainfixture"\n__name__="Plain Fixture"\n' + declarations +
                    '\nfrom base_plugin import BasePlugin\nimport numeric_metadata_fixture_signal as s\n'
                    's.run()\nclass Demo(BasePlugin): pass\n')
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path])
    monkeypatch.delitem(sys.modules, "plainfixture", raising=False)
    checks = []
    def policy(pid, source, digest, managed, lifecycle, app, sdk, beta, requires, token):
        checks.append((pid, managed, app, sdk))
        return denied
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: types.SimpleNamespace(
        checkExecutionPolicy=policy, requiresExactAppReview=lambda *args: False))
    preview = json.loads(loader.read_metadata_json_uncached(str(path)))
    assert preview["ok"], preview
    assert (preview["meta"]["app_version"], preview["meta"]["sdk_version"]) == (expected_app, expected_sdk)
    assert not executed and list(tmp_path.iterdir()) == [path]
    result = json.loads(loader.load_plugin(str(path), "plainfixture"))
    assert result["ok"] is (denied is None), result
    assert checks and all(check == ("plainfixture", True, expected_app, expected_sdk) for check in checks)
    assert executed == ([True] if denied is None else [])
    if denied is None:
        loader.unload_plugin("plainfixture")
    else:
        assert denied in result["error"] and "plainfixture" not in loader.plugins
    # An exponent spelling is not a normalized version literal even though
    # Python can evaluate it to the same floating-point numeric value.
    path.write_text(path.read_text().replace(declarations, "__app_version__=1.29e1"))
    invalid = json.loads(loader.read_metadata_json_uncached(str(path)))
    assert not invalid["ok"] and invalid["invalid_source"]


@pytest.mark.parametrize("extension", ["py", "json", "yml"])
@pytest.mark.parametrize("minimum", [None, "13.1.1"])
def test_elyx_optional_null_archive_preview_and_lifecycle_enforce_real_minimum(loader, monkeypatch, tmp_path, extension, minimum):
    import zipfile
    signal = types.ModuleType("elyx_null_policy_fixture_signal")
    executed = []
    signal.run = lambda: executed.append(True)
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    path = tmp_path / "elyx_null_policy.elyx"
    raw = {"id": "elyx_null_policy", "name": "Null Policy", "app_version": None,
           "sdk_version": None, "min_version": minimum, "requirements": None,
           "requires": None, "permissions": None, "beta": None}
    if extension == "py":
        manifest = "\n".join(f"{key}={value!r}" for key, value in raw.items())
    elif extension == "json":
        manifest = json.dumps(raw)
    else:
        manifest = "\n".join(f"{key}: {json.dumps(value)}" for key, value in raw.items())
    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("refmap.yml", f"metainfo: metainfo.{extension}\nmain: main.py\n")
        archive.writestr(f"metainfo.{extension}", manifest)
        archive.writestr("main.py", "from base_plugin import BasePlugin\nimport elyx_null_policy_fixture_signal as s\ns.run()\nclass Demo(BasePlugin): pass\n")
    expected_app = ">=" + minimum if minimum is not None else None
    checks = []
    def policy(pid, source, digest, managed, lifecycle, app, sdk, beta, requires, token):
        checks.append((pid, managed, app, sdk, beta, json.loads(requires)))
        if app:
            return "requires app " + app
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: types.SimpleNamespace(
        checkExecutionPolicy=policy, requiresExactAppReview=lambda app, sdk: bool(app)))
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path])
    preview = json.loads(loader.read_metadata_json_uncached(str(path)))
    assert preview["ok"], preview
    meta = preview["meta"]
    assert meta["app_version"] == expected_app and meta["sdk_version"] is None
    assert meta["requirements"] == [] and meta["requires"] == {} and meta["permissions_declared"] and meta["permissions"] == []
    assert meta["beta"] is False
    assert not executed
    result = json.loads(loader.load_plugin(str(path), "elyx_null_policy"))
    assert result["ok"] is (minimum is None), result
    assert checks and all(check == ("elyx_null_policy", True, expected_app, None, False, {}) for check in checks)
    assert executed == ([True] if minimum is None else [])
    if minimum is None:
        loader.unload_plugin("elyx_null_policy")
    else:
        assert "elyx_null_policy" not in loader.plugins and not (tmp_path / ".elyx_extracted").exists()


def test_runtime_off_refuses_direct_python_hooks_settings_and_scoped_tasks_but_keeps_teardown(sdk, loader, monkeypatch, tmp_path):
    lifecycle = load_module(monkeypatch, 'extera_utils.lifecycle')
    state = {'allowed': True, 'epoch': 1, 'calls': [], 'denied': set(), 'disabled': set(), 'owner_floor': {}}
    calls = state['calls']
    monkeypatch.setattr(sys, 'getandroidapilevel', lambda: 34, raising=False)
    monkeypatch.setattr(loader, '_runtime_dispatch_bridge', types.SimpleNamespace(
        runtimeDispatchEpoch=lambda: state['epoch'],
        isRuntimeDispatchAllowed=lambda epoch=None: state['allowed'] and (epoch is None or epoch == state['epoch']),
        isPluginRuntimeDispatchAllowed=lambda plugin_id, epoch: state['allowed'] and epoch == state['epoch'] and plugin_id not in state['disabled'],
        isPluginCallbackGenerationCurrent=lambda plugin_id, created: state['allowed'] and plugin_id not in state['disabled'] and created >= state['owner_floor'].get(plugin_id, 0),
        hasPermission=lambda plugin_id, permission: permission not in state['denied']))

    class Demo(sdk.base.BasePlugin):
        def on_send_message_hook(self, *args):
            calls.append('send')
            return sdk.base.HookResult(sdk.base.HookStrategy.CANCEL)
        pre_request_hook = on_send_message_hook
        post_request_hook = on_send_message_hook
        on_update_hook = on_send_message_hook
        on_updates_hook = on_send_message_hook
        def on_app_event(self, event): calls.append('event')
        def create_settings(self):
            calls.append('settings')
            return []
        def set_setting(self, *args): calls.append('set')
        def on_plugin_unload(self): calls.append('unload')
        def _exteraless_cleanup_resources(self): calls.append('cleanup')

    instance = Demo()
    record = loader.PluginRecord(None, instance, '')
    record.click_callbacks['click'] = lambda *args: calls.append('click')
    record.change_callbacks['change'] = lambda *args: calls.append('change')
    record.custom_views['custom'] = sdk.settings.Custom(view=object())
    monkeypatch.setitem(loader.plugins, 'demo', record)
    scope = lifecycle.PluginScope('demo')
    ordinary = lifecycle.ManagedCallback(lambda: calls.append('ordinary'), scope)
    one_shot = lifecycle.ManagedCallback(lambda: calls.append('BAD once'), scope, once=True)
    cleanup_task = lifecycle.ManagedCallback(lambda: calls.append('cleanup task'), scope, allow_stopped=True, cleanup_task=True)
    event_calls = (
        (loader.call_send_message_hook, ('demo', 0, object())),
        (loader.call_pre_request_hook, ('demo', 0, 'req', object())),
        (loader.call_post_request_hook, ('demo', 0, 'req', object(), None)),
        (loader.call_update_hook, ('demo', 0, 'update', object())),
        (loader.call_updates_hook, ('demo', 0, 'updates', object())),
        (loader.call_app_event, ('demo', 'app_resume')),
    )
    assert loader.call_send_message_hook('demo', 0, object()).strategy == sdk.base.HookStrategy.CANCEL
    ordinary()
    assert calls == ['send', 'ordinary']
    # While the engine is still on and its old plugin record awaits reload,
    # directly entering any revoked message hook must not resolve/call it.
    state['denied'].update(('messages.send', 'messages.read'))
    for fn, args in event_calls[:-1]:
        assert fn(*args) is None
    assert calls == ['send', 'ordinary']
    # Regrant restores admission without weakening the runtime fence.
    state['denied'].clear()
    def revoke_during_hook():
        state['denied'].add('messages.send')
        return sdk.base.HookResult(sdk.base.HookStrategy.CANCEL)
    assert loader._dispatch_hook('demo', 0, revoke_during_hook, permission=loader.PERM_MESSAGES_SEND) is None
    state['denied'].clear()
    # User's per-plugin OFF while interpreter remains on and unload is pending.
    # Direct java.dynamic_proxy listeners use the guarded method descriptor,
    # not ManagedCallback or callHook. Capture actual source ownership when
    # constructing it, and reject old registrations even after explicit ON.
    proxy_calls = []
    proxy_path = str(tmp_path / 'demo_listener.py')
    loader._register_owner(proxy_path, 'demo')
    namespace = {'proxy_calls': proxy_calls}
    exec(compile("def click(*args):\n    proxy_calls.append('click')\n    return True\n", proxy_path, 'exec'), namespace)
    guarded = loader._guard_proxy_method(namespace['click'], False, 'DemoListener')
    assert guarded() is True and proxy_calls == ['click']
    fake_native = types.ModuleType('java.chaquopy')
    class GuardedMethod:
        def __init__(self, fn, default, on_error): self.fn = fn
        def __call__(self, *args): return self.fn(*args)
    fake_native.GuardedMethod = GuardedMethod
    with monkeypatch.context() as native:
        native.setitem(sys.modules, 'java.chaquopy', fake_native)
        native_guarded = loader._guard_proxy_method(namespace['click'], False, 'DemoNativeListener')
    assert native_guarded() is True and proxy_calls == ['click', 'click']
    host = loader._guard_proxy_method(lambda: 'host', None, 'Host')
    loader._forget_owner(proxy_path)
    state['disabled'].add('demo')
    state['owner_floor']['demo'] = 2
    state['epoch'] = 2
    assert guarded() is False and native_guarded() is False and host() == 'host'
    with lifecycle.cleanup_context(lifecycle.PluginScope('other')):
        assert guarded() is False
    with lifecycle.cleanup_context(scope):
        assert guarded() is True  # explicit own cleanup, not new ordinary callback
    assert proxy_calls == ['click', 'click', 'click']
    for fn, args in event_calls:
        assert fn(*args) is None
    assert loader.get_settings_json('demo') == 'null'
    loader.notify_setting_changed('demo', 'change', 'true')
    loader.dispatch_setting_click('demo', 'click')
    assert loader.get_custom_setting_view('demo', 'custom') is None
    ordinary()
    assert calls == ['send', 'ordinary']
    state['disabled'].clear()
    assert guarded() is False and native_guarded() is False
    loader._register_owner(proxy_path, 'demo')
    assert loader._guard_proxy_method(namespace['click'], False, 'NewListener')() is True
    loader._forget_owner(proxy_path)
    state['allowed'] = False
    for fn, args in event_calls:
        assert fn(*args) is None
    assert loader.get_settings_json('demo') == 'null'
    loader.notify_setting_changed('demo', 'change', 'true')
    loader.dispatch_setting_click('demo', 'click')
    assert loader.get_custom_setting_view('demo', 'custom') is None
    ordinary(); one_shot(); cleanup_task()
    assert calls == ['send', 'ordinary', 'cleanup task']
    assert one_shot._finished and one_shot.fn is None
    # Same ID after full OFF->ON must not accept an old host admission.
    state['allowed'] = True
    state['epoch'] = 2
    assert loader.call_send_message_hook('demo', 0, object(), 1) is None
    assert loader.call_app_event('demo', 'app_resume', 1) is None
    assert loader.get_settings_json('demo', 1) == 'null'
    assert calls == ['send', 'ordinary', 'cleanup task']
    def late_result():
        state['epoch'] += 1
        return sdk.base.HookResult(sdk.base.HookStrategy.CANCEL)
    assert loader._dispatch_hook('demo', 0, late_result) is None
    # Android bridge failure is not a standalone host SDK fallback.
    monkeypatch.setattr(loader, '_runtime_dispatch_bridge', None)
    monkeypatch.setattr(loader, 'engine_java_class', lambda name: None)
    assert not loader._runtime_dispatch_allowed()
    assert loader.call_pre_request_hook('demo', 0, 'req', object()) is None
    # Teardown is a different lifecycle path, still required while OFF.
    loader.unload_plugin('demo')
    assert calls == ['send', 'ordinary', 'cleanup task', 'unload', 'cleanup']
    assert 'demo' not in loader.plugins


def test_android_uninstall_cleanup_requires_controller_token_and_dev_remove_delegates(loader, monkeypatch):
    calls = []
    monkeypatch.setattr(loader, "_unload_record", lambda pid, **kw: calls.append(("unload", pid)))
    monkeypatch.setattr(loader.pip_controller, "remove_requirements", lambda pid: calls.append(("pip", pid)), raising=False)
    monkeypatch.setattr(sys, "getandroidapilevel", lambda: 34, raising=False)
    current = {"token": "actual-controller-owner"}
    monkeypatch.setattr(loader, "_runtime_dispatch_bridge", types.SimpleNamespace(
        isUninstallCleanupAuthorized=lambda pid, token: pid == "demo" and token == current["token"]))
    for pid, token in (("demo", None), ("other", "actual-controller-owner"), ("demo", "fake")):
        with pytest.raises(PermissionError, match="requires controller lifecycle ownership"):
            loader.uninstall_plugin(pid, token)
    assert calls == []
    loader.uninstall_plugin("demo", "actual-controller-owner")
    assert calls == [("unload", "demo"), ("pip", "demo")]
    current["token"] = "retired"
    with pytest.raises(PermissionError):
        loader.uninstall_plugin("demo", "actual-controller-owner")
    assert len(calls) == 2

    # Execute just the actual dev-server command (no socket/network startup).
    # An unavailable controller operation must not invoke Python cleanup first.
    source = Path(corpus.PYTHON_ROOT, "dev_server.py").read_text()
    command = next(node for node in ast.parse(source).body if isinstance(node, ast.FunctionDef) and node.name == "_cmd_remove_plugin")
    outcome = {"ok": False}
    def uninstall(pid):
        calls.append(("controller", pid))
        return outcome["ok"]
    namespace = {"_require_plugin_id": lambda request: request["id"],
                 "_controller": lambda: types.SimpleNamespace(uninstallPlugin=uninstall)}
    exec(compile(ast.Module(body=[command], type_ignores=[]), "dev_server.py", "exec"), namespace)
    result = namespace["_cmd_remove_plugin"]({"id": "demo"})
    assert not result["ok"] and "operation is in progress" in result["error"] and calls[-1] == ("controller", "demo") and len(calls) == 3
    outcome["ok"] = True
    assert namespace["_cmd_remove_plugin"]({"id": "demo"}) == {} and calls[-1] == ("controller", "demo") and len(calls) == 4


def test_elyx_cached_local_imports_skip_archive_io_only_for_exact_initialized_runtime(loader, monkeypatch, tmp_path):
    import hashlib
    import importlib
    import os
    import zipfile
    pid = "cached_elyx_perf"
    prefix = "ElyxPlugins." + pid
    path = tmp_path / (pid + ".elyx")
    helper_source = """VALUE=11
DYNAMIC_CALLS=0
CLASS_CALLS=0
class Trap:
    @property
    def __class__(self):
        global CLASS_CALLS
        CLASS_CALLS += 1
        return Trap
TRAP=Trap()
def __getattr__(name):
    global DYNAMIC_CALLS
    if name == 'DYNAMIC':
        DYNAMIC_CALLS += 1
        return 7
    raise AttributeError(name)
"""
    main_source = """from base_plugin import BasePlugin
import helpers
from . import helpers as relative_helper
import importlib
class Demo(BasePlugin):
    def repeated(self):
        import helpers
        from helpers import VALUE, TRAP
        from .helpers import VALUE as relative
        from . import helpers as relative_module
        a = importlib.import_module("ElyxPlugins.cached_elyx_perf.helpers")
        b = importlib.import_module(".helpers", __package__)
        assert a is b is helpers is relative_module
        return helpers.VALUE + VALUE + relative
    def lazy(self):
        from . import fresh
        return fresh.VALUE
    def dynamic(self):
        from helpers import DYNAMIC
        return DYNAMIC
    def foreign(self):
        from helpers import FOREIGN
        return FOREIGN
    def direct_value(self):
        from helpers import VALUE
        return VALUE
    def relative_only(self):
        from .helpers import VALUE
        return VALUE
"""
    with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_STORED) as archive:
        archive.writestr("refmap.yml", "metainfo: metainfo.yml\nmain: main.py\n")
        archive.writestr("metainfo.yml", f'id: {pid}\nname: Cache Demo\napp_version: "13.1.1"\n')
        archive.writestr("main.py", main_source)
        archive.writestr("helpers.py", helper_source)
        archive.writestr("fresh.py", "VALUE=19\n")
        archive.writestr("data.json", '{"value": 7}')
        archive.writestr("payload.bin", b"x" * (24 * 1024 * 1024))
    original = path.read_bytes()
    digest = hashlib.sha256(original).hexdigest()
    count = {"full": 0, "bytes": 0, "cached": 0}
    policy_state = {"mode": None, "approved": True, "generation": None, "epoch": 1, "retired": False}
    def policy(plugin_id, source_path, expected, managed, lifecycle, app, sdk, beta, requires, token):
        if plugin_id != pid:
            return None
        count["full"] += 1
        data = Path(source_path).read_bytes()
        count["bytes"] += len(data)
        if hashlib.sha256(data).hexdigest() != expected:
            return "source changed; reload it"
        if policy_state["mode"]:
            return policy_state["mode"]
        if not policy_state["approved"]:
            return "approval revoked"
        return None
    def cached(plugin_id, source_path, expected, generation, epoch, app, sdk, beta, requires):
        count["cached"] += 1
        assert (plugin_id, source_path, expected) == (pid, str(path), digest)
        assert app == "13.1.1" and sdk is None and not beta and json.loads(requires) == {}
        if epoch != policy_state["epoch"]:
            return "plugin runtime generation changed"
        if expected + ":" + generation != policy_state["generation"]:
            return "cached Elyx generation changed"
        if policy_state["mode"]:
            return policy_state["mode"]
        return None if policy_state["approved"] else "approval revoked"
    def refresh(plugin_id, source_path, expected, generation, old_epoch, app, sdk, beta, requires):
        if (old_epoch >= policy_state["epoch"] or policy_state["mode"] or policy_state["retired"]
                or not policy_state["approved"] or expected + ":" + generation != policy_state["generation"]):
            return -1
        error = policy(plugin_id, source_path, expected, True, False, app, sdk, beta, requires, None)
        hook = policy_state.get("after_refresh")
        if hook is not None:
            hook()
        return -1 if error is not None else policy_state["epoch"]
    def commit(plugin_id, expected, generation, token):
        assert plugin_id == pid and hashlib.sha256(path.read_bytes()).hexdigest() == expected
        policy_state["generation"] = expected + ":" + generation
        return True
    bridge = types.SimpleNamespace(checkExecutionPolicy=policy, checkCachedElyxExecutionPolicy=cached,
        requiresExactAppReview=lambda *args: True, getElyxGeneration=lambda *args: policy_state["generation"],
        commitElyxGeneration=commit, runtimeDispatchEpoch=lambda: policy_state["epoch"],
        refreshCachedElyxExecutionEpoch=refresh)
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: bridge)
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_plugins_dir_cached", str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path, str(tmp_path)])
    monkeypatch.setattr(sys, "meta_path", [loader._PermissionFinder(), *sys.meta_path])
    monkeypatch.setattr(loader, "_original_import", builtins.__import__)
    monkeypatch.setattr(loader, "_original_import_module", importlib.import_module)
    ns = importlib.import_module("elyx_runtime.namespace")
    monkeypatch.setattr(ns, "_finder_installed", any(type(finder) is ns._ElyxFinder for finder in sys.meta_path))
    monkeypatch.setattr(ns, "_ORIGINAL_IMPORT", loader._sandboxed_import)
    runtime = importlib.import_module("elyx_runtime")
    with monkeypatch.context() as hooks:
        hooks.setattr(importlib, "import_module", loader._sandboxed_import_module)
        hooks.setattr(builtins, "__import__", loader._sandboxed_import)
        result = json.loads(loader.load_plugin(str(path), pid))
        assert result["ok"], result
        record = loader.plugins[pid]
        state = runtime.get_state(pid)
        try:
            assert state.namespace.cached_execution_guard is not None
            expected_helper = sys.modules[prefix + ".helpers"]
            # The prior code re-read the entire 24 MiB archive many times
            # per call here. No actual source hash should occur for these
            # exact already-initialized module/attribute imports.
            count.update(full=0, bytes=0, cached=0)
            for _ in range(32):
                assert record.instance.repeated() == 33
            assert count["cached"] > 0 and count["full"] == count["bytes"] == 0, count
            assert expected_helper.CLASS_CALLS == 0  # no dynamic attribute probe during cached eligibility

            # Wrong runtime policy cannot be bypassed by the cached result.
            for field, value, message in (
                    ("mode", "safe mode", "safe mode"),
                    ("mode", "engine off", "engine off"),
                    ("approved", False, "approval revoked"),
                    ("generation", "other", "cached Elyx generation changed")):
                before = policy_state[field]
                policy_state[field] = value
                with pytest.raises(ImportError, match=message):
                    record.instance.repeated()
                policy_state[field] = before
            assert count["full"] == 0

            # Writable ModuleSpec fields cannot invoke user comparisons or
            # truthiness before the denied-mode check.
            traps = []
            class NameTrap:
                def __ne__(self, other):
                    traps.append("name")
                    return False
                def __eq__(self, other):
                    traps.append("name equality")
                    return True
            class InitTrap:
                def __bool__(self):
                    traps.append("initializing")
                    return False
            spec = expected_helper.__spec__
            policy_state["mode"] = "safe mode"
            for field, malicious in (("name", NameTrap()), ("_initializing", InitTrap())):
                old = vars(spec).get(field)
                had = field in vars(spec)
                setattr(spec, field, malicious)
                try:
                    with pytest.raises(ImportError, match="safe mode"):
                        record.instance.repeated()
                    with pytest.raises(ImportError, match="safe mode"):
                        loader._sandboxed_import(prefix, fromlist=("helpers",))
                    assert not traps
                finally:
                    if had:
                        setattr(spec, field, old)
                    else:
                        delattr(spec, field)
            policy_state["mode"] = None

            # A malicious colliding key in actual module globals must not
            # run its equality while the cache checks static fromlist items.
            class KeyTrap(str):
                def __hash__(self):
                    return str.__hash__(self)
                def __eq__(self, other):
                    traps.append("dictionary key equality")
                    return str.__eq__(self, other)
                def __ne__(self, other):
                    traps.append("dictionary key inequality")
                    return str.__ne__(self, other)
            helper_globals = vars(expected_helper)
            saved_value = helper_globals.pop("VALUE")
            key = KeyTrap("VALUE")
            helper_globals[key] = saved_value
            traps.clear()
            policy_state["mode"] = "safe mode"
            with pytest.raises(ImportError, match="safe mode"):
                record.instance.direct_value()
            assert not traps
            policy_state["mode"] = None
            count.update(full=0, bytes=0, cached=0)
            assert record.instance.repeated() == 33 and count["full"] > 0
            # Normal authorized Python lookup may use the subclass key; the
            # cache path itself must not make it an admission authority.
            helper_globals.pop(key)
            helper_globals["VALUE"] = saved_value
            traps.clear()
            for mapping, field in ((vars(record.module), "__name__"), (vars(spec), "name")):
                original_field = mapping.pop(field)
                custom_key = KeyTrap(field)
                mapping[custom_key] = original_field
                policy_state["mode"] = "safe mode"
                try:
                    with pytest.raises(ImportError, match="safe mode"):
                        record.instance.repeated()
                    assert not traps
                finally:
                    mapping.pop(custom_key)
                    mapping[field] = original_field
                    policy_state["mode"] = None

            package_globals = vars(record.module)
            previous_package = package_globals.pop("__package__")
            package_key = KeyTrap("__package__")
            package_globals[package_key] = previous_package
            policy_state["mode"] = "safe mode"
            try:
                with pytest.raises(ImportError, match="safe mode"):
                    record.instance.relative_only()
                assert not traps
            finally:
                package_globals.pop(package_key)
                package_globals["__package__"] = previous_package
                policy_state["mode"] = None

            # Exact-type membership itself must not call a custom metaclass
            # __eq__/__ne__ before the denied-mode policy. ModuleType base
            # __getattribute__ also dispatches a subclass's __dict__ property.
            class MetaTrap(type):
                __hash__ = type.__hash__
                def __eq__(self, other):
                    traps.append("metaclass equality")
                    return False
                def __ne__(self, other):
                    traps.append("metaclass inequality")
                    return True
                def __getattribute__(self, key):
                    if key in ("__mro__", "__bases__"):
                        traps.append("metaclass attribute")
                    return super().__getattribute__(key)
            class ForeignModule(types.ModuleType, metaclass=MetaTrap):
                @property
                def __dict__(self):
                    traps.append("module dictionary")
                    return super().__dict__
            class ForeignLoader(metaclass=MetaTrap):
                pass
            class ForeignList(list, metaclass=MetaTrap):
                def __bool__(self):
                    traps.append("fromlist truthiness")
                    return True
                def __iter__(self):
                    traps.append("fromlist iteration")
                    return super().__iter__()
            expected_helper.FOREIGN = ForeignModule("foreign")
            policy_state["mode"] = "safe mode"
            with pytest.raises(ImportError, match="safe mode"):
                record.instance.foreign()
            assert not traps and not loader._fully_initialized(expected_helper.FOREIGN)
            assert not traps
            # Both teardown collection and the raw teardown-fromlist path
            # must skip hostile types without inspecting their properties.
            foreign_name = prefix + ".foreign_meta"
            loader_name = prefix + ".foreign_loader"
            foreign_loader_module = types.ModuleType(loader_name)
            foreign_loader_module.__spec__ = importlib.machinery.ModuleSpec(loader_name, ForeignLoader())
            with monkeypatch.context() as hostile:
                hostile.setitem(sys.modules, foreign_name, expected_helper.FOREIGN)
                hostile.setitem(sys.modules, loader_name, foreign_loader_module)
                owned = ns.cached_owned_modules(state.namespace)
                assert foreign_name not in owned and loader_name not in owned and not traps
            with loader.plugin_context(pid), loader._teardown_import_scope(pid, {prefix + ".helpers": expected_helper}):
                with pytest.raises(ImportError, match="invalid teardown import"):
                    loader._sandboxed_import(prefix + ".helpers", fromlist=ForeignList(["VALUE"]))
                expected_helper.__all__ = ForeignList(["VALUE"])
                try:
                    with pytest.raises(ImportError, match="cannot import dynamic exports"):
                        loader._sandboxed_import(prefix + ".helpers", fromlist=("*",))
                finally:
                    del expected_helper.__all__
                assert not traps
            with pytest.raises(ImportError, match="invalid Elyx namespace import"):
                loader._sandboxed_import("ElyxPlugins", fromlist=ForeignList([pid]))
            assert not traps
            policy_state["mode"] = None
            data = importlib.import_module(prefix + ".data")
            assert type(data) is ns._DataModule and loader._fully_initialized(data) and data.value == 7
            count.update(full=0, bytes=0, cached=0)
            assert importlib.import_module(prefix + ".data") is data and count["full"] == 0

            # Same still-loaded namespace after Safe Mode ON then OFF.
            # While ON, no re-admission or bytes. After OFF, precisely one
            # full hash/approval/current signed generation check renews the
            # authority, then repeated cache-only imports stay cheap again.
            count.update(full=0, bytes=0, cached=0)
            policy_state.update(mode="safe mode", epoch=2)
            with pytest.raises(ImportError, match="runtime generation changed"):
                record.instance.repeated()
            assert count["full"] == 0
            policy_state.update(mode=None, epoch=3)
            assert record.instance.repeated() == 33
            assert count["full"] == 1 and count["bytes"] == len(original)
            assert runtime.get_state(pid) is state and loader.plugins[pid] is record
            count.update(full=0, bytes=0, cached=0)
            assert record.instance.repeated() == 33 and count["full"] == 0
            # Explicit owner retirement must not re-admit an old namespace.
            policy_state.update(epoch=4, retired=True)
            with pytest.raises(ImportError, match="runtime generation changed"):
                record.instance.repeated()
            assert count["full"] == 0
            policy_state.update(epoch=3, retired=False)
            # If the namespace is replaced while the full verification is
            # running, the previous exact object cannot accept its result.
            actual_states = sys.modules["elyx_runtime.loader"]._states
            policy_state.update(epoch=4, after_refresh=lambda: actual_states.pop(pid))
            with pytest.raises(ImportError, match="runtime generation changed"):
                record.instance.repeated()
            actual_states[pid] = state
            policy_state.update(epoch=3, after_refresh=None)
            count.update(full=0, bytes=0, cached=0)
            assert record.instance.repeated() == 33 and count["full"] == 0

            # The synthetic global parent is not a cache authority for
            # foreign/namespace claims, even when its child already exists.
            count.update(full=0, bytes=0, cached=0)
            parent = loader._sandboxed_import("ElyxPlugins", fromlist=(pid,))
            assert vars(parent)[pid] is sys.modules[prefix] and count["full"] > 0
            policy_state["mode"] = "safe mode"
            with pytest.raises(ImportError, match="safe mode"):
                loader._sandboxed_import("ElyxPlugins", fromlist=(pid,))
            policy_state["mode"] = None

            # A foreign lifecycle owner must not borrow this cache-only path.
            count.update(full=0, bytes=0, cached=0)
            with loader.plugin_context("foreign_owner"):
                assert record.instance.repeated() == 33
            assert count["full"] > 0 and count["cached"] == 0, count

            # A replaced object even with the original spec/loader cannot
            # impersonate the initialized verified module.
            foreign = types.ModuleType(expected_helper.__name__)
            foreign.__spec__ = expected_helper.__spec__
            foreign.VALUE = 99
            sys.modules[prefix + ".helpers"] = foreign
            try:
                with pytest.raises(ImportError, match="cached Elyx module was replaced"):
                    record.instance.repeated()
            finally:
                sys.modules[prefix + ".helpers"] = expected_helper
            with pytest.raises(ImportError, match="reload Elyx plugins through the manager"):
                importlib.reload(expected_helper)

            # Dynamic attributes must use full byte checks before __getattr__,
            # not a cached fromlist shortcut.
            count.update(full=0, bytes=0, cached=0)
            assert record.instance.dynamic() == 7 and expected_helper.DYNAMIC_CALLS > 0
            assert count["full"] > 0
            before = expected_helper.DYNAMIC_CALLS
            policy_state["mode"] = "safe mode"
            with pytest.raises(ImportError, match="safe mode"):
                record.instance.dynamic()
            assert expected_helper.DYNAMIC_CALLS == before
            policy_state["mode"] = None

            # Cold/lazy fromlist resolves actual new executable bytes, and must
            # reject modified reviewed extraction before executing it.
            fresh_path = Path(state.extract_dir, "fresh.py")
            fresh_path.write_text("raise AssertionError('unreviewed code executed')\n")
            count.update(full=0, bytes=0, cached=0)
            with pytest.raises(ImportError, match="reviewed Elyx executable changed"):
                record.instance.lazy()
            assert count["full"] > 0 and prefix + ".fresh" not in sys.modules
            fresh_path.write_text("VALUE=19\n")
            assert record.instance.lazy() == 19
            count.update(full=0, bytes=0, cached=0)
            assert record.instance.lazy() == 19
            assert count["full"] == 0 and count["cached"] > 0

            # First alias namespace claim cannot use the committed cached
            # prefix's ledger. The alias's own initialized modules can later.
            count.update(full=0, bytes=0, cached=0)
            alias = importlib.import_module(pid + ".helpers")
            assert alias is not expected_helper and alias.VALUE == 11 and count["full"] > 0
            count.update(full=0, bytes=0, cached=0)
            assert importlib.import_module(pid + ".helpers") is alias
            assert count["full"] == 0 and count["cached"] > 0
            policy_state["mode"] = "safe mode"
            alias_spec = alias.__spec__
            alias_name = pid + ".helpers"
            substituted = ForeignModule(alias_name)
            substituted.__spec__ = alias_spec
            with monkeypatch.context() as foreign_alias:
                foreign_alias.setitem(sys.modules, alias_name, substituted)
                with pytest.raises(ImportError, match="safe mode"):
                    importlib.import_module(alias_name)
                assert not traps
            old_initializing = vars(alias_spec).get("_initializing", False)
            alias_spec._initializing = InitTrap()
            try:
                with pytest.raises(ImportError, match="safe mode"):
                    importlib.import_module(pid + ".helpers")
                assert not traps
            finally:
                alias_spec._initializing = old_initializing
                policy_state["mode"] = None

            # Same-size archive edit with restored mtime still invalidates
            # the cached stat (ctime/inode); new execution always hashes.
            before_stat = path.stat()
            changed = bytearray(original)
            changed[-1] ^= 1
            path.write_bytes(changed)
            os.utime(path, ns=(before_stat.st_atime_ns, before_stat.st_mtime_ns))
            count.update(full=0, bytes=0, cached=0)
            with pytest.raises(ImportError, match="source changed"):
                record.instance.repeated()
            assert count["full"] > 0
        finally:
            loader.unload_plugin(pid)
    assert runtime.get_state(pid) is None and pid not in loader.plugins


@pytest.mark.parametrize("retired", ["retired_parent_elyx", "_legacy_elyx"])
def test_elyx_synthetic_parent_retires_only_exact_owner_and_rejects_stale_named_and_star_imports(loader, monkeypatch, tmp_path, retired):
    import importlib
    import zipfile
    active = "active_parent_elyx"
    paths = {}
    for pid in (retired, active):
        path = tmp_path / (pid + ".elyx")
        paths[pid] = path
        with zipfile.ZipFile(path, "w") as archive:
            archive.writestr("refmap.yml", "metainfo: metainfo.yml\nmain: main.py\n")
            archive.writestr("metainfo.yml", f"id: {pid}\nname: Parent fixture\n")
            archive.writestr("main.py", "from base_plugin import BasePlugin\nclass Demo(BasePlugin): pass\n")
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: None)
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_plugins_dir_cached", str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path, str(tmp_path)])
    monkeypatch.setattr(sys, "meta_path", [loader._PermissionFinder(), *sys.meta_path])
    monkeypatch.setattr(loader, "_original_import", builtins.__import__)
    monkeypatch.setattr(loader, "_original_import_module", importlib.import_module)
    ns = importlib.import_module("elyx_runtime.namespace")
    monkeypatch.setattr(ns, "_finder_installed", any(type(finder) is ns._ElyxFinder for finder in sys.meta_path))
    monkeypatch.setattr(ns, "_ORIGINAL_IMPORT", loader._sandboxed_import)
    runtime = importlib.import_module("elyx_runtime")
    with monkeypatch.context() as hooks:
        hooks.setattr(importlib, "import_module", loader._sandboxed_import_module)
        hooks.setattr(builtins, "__import__", loader._sandboxed_import)
        try:
            for pid in (retired, active):
                result = json.loads(loader.load_plugin(str(paths[pid]), pid))
                assert result["ok"], result
            parent = sys.modules["ElyxPlugins"]
            old = sys.modules["ElyxPlugins." + retired]
            remaining = sys.modules["ElyxPlugins." + active]
            assert vars(parent)[retired] is old and vars(parent)[active] is remaining
            loader.unload_plugin(retired)
            assert sys.modules.get("ElyxPlugins") is parent
            assert "ElyxPlugins." + retired not in sys.modules and retired not in vars(parent)
            assert vars(parent)[active] is remaining
            with pytest.raises(ImportError):
                exec(f"from ElyxPlugins import {retired}", {})
            assert loader._sandboxed_import("ElyxPlugins", fromlist=(active,)) is parent

            # Even if an external caller retains the retired object and rebinds
            # it to the still-surviving global parent, neither named nor star
            # import may expose it as a valid namespace.
            vars(parent)[retired] = old
            try:
                with pytest.raises(ImportError, match="no longer registered"):
                    loader._sandboxed_import("ElyxPlugins", fromlist=(retired,))
                if retired.startswith("_"):
                    # Normal import-star does not expose private names.
                    assert loader._sandboxed_import("ElyxPlugins", fromlist=("*",)) is parent
                else:
                    with pytest.raises(ImportError, match="no longer registered"):
                        loader._sandboxed_import("ElyxPlugins", fromlist=("*",))
                parent.__all__ = [retired]
                with pytest.raises(ImportError, match="no longer registered"):
                    loader._sandboxed_import("ElyxPlugins", fromlist=("*",))
                parent.__all__ = [active]
                assert loader._sandboxed_import("ElyxPlugins", fromlist=("*",)) is parent
            finally:
                vars(parent).pop(retired, None)
                vars(parent).pop("__all__", None)

            # A mismatch between runtime-state and namespace registry is not
            # a valid cached root even while sys.modules still contains it.
            active_namespace = ns._namespaces.pop(active)
            try:
                with pytest.raises(ImportError, match="no longer registered"):
                    loader._sandboxed_import("ElyxPlugins", fromlist=(active,))
            finally:
                ns._namespaces[active] = active_namespace

            # Unloading a genuine plugin must not erase a replacement parent
            # attribute. Its later import is nevertheless denied as stale.
            result = json.loads(loader.load_plugin(str(paths[retired]), retired))
            assert result["ok"], result
            foreign = object()
            vars(parent)[retired] = foreign
            loader.unload_plugin(retired)
            assert vars(parent)[retired] is foreign and vars(parent)[active] is remaining
            with pytest.raises(ImportError, match="no longer registered"):
                loader._sandboxed_import("ElyxPlugins", fromlist=(retired,))
            if retired.startswith("_"):
                parent.__all__ = [retired]
            with pytest.raises(ImportError, match="no longer registered"):
                loader._sandboxed_import("ElyxPlugins", fromlist=("*",))
            vars(parent).pop("__all__", None)
            vars(parent).pop(retired, None)
            assert loader._sandboxed_import("ElyxPlugins", fromlist=(active,)) is parent
        finally:
            for pid in (retired, active):
                loader.unload_plugin(pid)
    assert runtime.get_state(active) is None and runtime.get_state(retired) is None


@pytest.mark.parametrize("replace_alias", [False, True])
@pytest.mark.parametrize("self_replace", [False, True])
def test_elyx_active_custom_module_class_parent_import_uses_full_policy_and_retires(loader, monkeypatch, tmp_path, replace_alias, self_replace):
    import importlib
    import zipfile
    pid = "custom_parent_class"
    prefix = "ElyxPlugins." + pid
    path = tmp_path / (pid + ".elyx")
    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("refmap.yml", "metainfo: metainfo.yml\nmain: main.py\n")
        archive.writestr("metainfo.yml", f"id: {pid}\nname: Custom class\n")
        archive.writestr("__init__.py", """import sys, types
class CustomPackage(types.ModuleType):
    pass
""" + ("""replacement = CustomPackage(__name__)
replacement.__dict__.update(globals())
replacement.VALUE = 42
sys.modules[__name__] = replacement
""" if self_replace else """sys.modules[__name__].__class__ = CustomPackage
VALUE = 42
"""))
        archive.writestr("main.py", "from base_plugin import BasePlugin\nclass Demo(BasePlugin): pass\n")
        archive.writestr("child.py", "VALUE = 7\n")
        archive.writestr("broken.py", "raise RuntimeError('fixture failure')\n")
    policy_calls = []
    mode = {"error": None}
    def policy(*args):
        if args[0] == pid:
            policy_calls.append(args)
            return mode["error"]
        return None
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: types.SimpleNamespace(
        checkExecutionPolicy=policy, requiresExactAppReview=lambda *args: False))
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_plugins_dir_cached", str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path, str(tmp_path)])
    monkeypatch.setattr(sys, "meta_path", [loader._PermissionFinder(), *sys.meta_path])
    monkeypatch.setattr(loader, "_original_import", builtins.__import__)
    monkeypatch.setattr(loader, "_original_import_module", importlib.import_module)
    ns = importlib.import_module("elyx_runtime.namespace")
    monkeypatch.setattr(ns, "_finder_installed", any(type(finder) is ns._ElyxFinder for finder in sys.meta_path))
    monkeypatch.setattr(ns, "_ORIGINAL_IMPORT", loader._sandboxed_import)
    runtime = importlib.import_module("elyx_runtime")
    # Keep a sibling namespace alive so retirement checks the shared parent.
    sibling = "parent_class_sibling"
    sibling_path = tmp_path / (sibling + ".elyx")
    with zipfile.ZipFile(sibling_path, "w") as archive:
        archive.writestr("refmap.yml", "metainfo: metainfo.yml\nmain: main.py\n")
        archive.writestr("metainfo.yml", f"id: {sibling}\nname: Sibling\n")
        archive.writestr("main.py", "from base_plugin import BasePlugin\nclass Demo(BasePlugin): pass\n")
    with monkeypatch.context() as hooks:
        hooks.setattr(importlib, "import_module", loader._sandboxed_import_module)
        hooks.setattr(builtins, "__import__", loader._sandboxed_import)
        try:
            assert json.loads(loader.load_plugin(str(sibling_path), sibling))["ok"]
            result = json.loads(loader.load_plugin(str(path), pid))
            assert result["ok"], result
            parent = sys.modules["ElyxPlugins"]
            custom = sys.modules[prefix]
            assert type(custom).__name__ == "CustomPackage" and custom.VALUE == 42
            namespace = runtime.get_state(pid).namespace
            assert namespace.loaded_module(prefix) is custom and namespace._initialized_module(prefix) is None
            policy_calls.clear()
            values = {}
            exec(f"from ElyxPlugins import {pid}", values)
            assert values[pid] is custom and policy_calls
            assert loader._sandboxed_import("ElyxPlugins", fromlist=("__path__",)) is parent
            alias = importlib.import_module(pid)
            child = importlib.import_module(pid + ".child")
            assert alias is not custom and type(alias).__name__ == "CustomPackage"
            assert namespace.loaded_module(pid) is alias
            assert namespace.loaded_module(pid + ".child") is child
            assert child.VALUE == 7
            # A legal plugin can customize spec metadata; retirement must
            # still identify the exact loader-created child, not its spec.
            child.__spec__ = importlib.machinery.ModuleSpec(pid + ".child", None)
            with pytest.raises(RuntimeError, match="fixture failure"):
                importlib.import_module(pid + ".broken")
            assert pid + ".broken" not in sys.modules
            assert pid + ".broken" in ns._aliases[pid]
            mode["error"] = "safe mode"
            with pytest.raises(ImportError, match="safe mode"):
                loader._sandboxed_import("ElyxPlugins", fromlist=(pid,))
            mode["error"] = None
            if replace_alias:
                foreign = types.ModuleType(pid)
                foreign.__spec__ = alias.__spec__  # copied loader is not ownership
                sys.modules[pid] = foreign
            loader.unload_plugin(pid)
            assert pid not in ns._aliases and pid + ".child" not in sys.modules
            assert pid not in vars(parent) and sibling in vars(parent)
            mode["error"] = "owner disabled"
            policy_calls.clear()
            if replace_alias:
                assert sys.modules[pid] is foreign
                assert importlib.import_module(pid) is foreign and not policy_calls
                sys.modules.pop(pid, None)
            assert pid not in sys.modules
            with pytest.raises(ImportError):
                importlib.import_module(pid)
            assert pid not in sys.modules
            mode["error"] = None
            vars(parent)[pid] = custom
            try:
                with pytest.raises(ImportError, match="no longer registered"):
                    loader._sandboxed_import("ElyxPlugins", fromlist=(pid,))
            finally:
                vars(parent).pop(pid, None)
        finally:
            loader.unload_plugin(pid)
            loader.unload_plugin(sibling)


@pytest.mark.parametrize("block_after_unload", [False, True])
def test_elyx_dev_changes_retires_old_lifecycle_only_after_preflight(loader, monkeypatch, tmp_path, block_after_unload):
    import base64
    import importlib
    import zipfile
    pid = "dev_reload_lifecycle"
    path = tmp_path / (pid + ".elyx")
    signal = types.ModuleType("elyx_dev_reload_lifecycle_signal")
    events, leases, publications, published_fallbacks = [], [], [], []
    mode = {"error": None, "held": 0, "deny_at": None, "policy_checks": 0, "throw_unload": False}
    def note(label):
        events.append(label)
        if label.startswith("unload:") and mode["throw_unload"]:
            if block_after_unload:
                mode['error'] = 'safe mode'
            raise RuntimeError("fixture old callback failed")
    signal.note = note
    monkeypatch.setitem(sys.modules, signal.__name__, signal)
    source = """from base_plugin import BasePlugin
import elyx_dev_reload_lifecycle_signal as s
from . import helper
class Demo(BasePlugin):
    def on_plugin_load(self):
        s.note('load:' + helper.VERSION)
    def on_plugin_unload(self):
        from .helper import VERSION
        s.note('unload:' + VERSION)
    def _exteraless_cleanup_resources(self):
        s.note('sdk_cleanup:' + helper.VERSION)
"""
    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("refmap.yml", "metainfo: metainfo.yml\nmain: main.py\n")
        archive.writestr("metainfo.yml", f"id: {pid}\nname: Dev reload fixture\n")
        archive.writestr("main.py", source)
        archive.writestr("helper.py", "VERSION = 'old'\n")
    def begin(owner):
        assert owner == pid
        if mode['error']:
            return None
        if not mode['held']:
            mode['policy_checks'] = 0
        mode['held'] += 1
        leases.append('begin')
        return ('dev-lease', mode['held'])
    def end(token):
        if published_fallbacks and token == published_fallbacks[-1]:
            # The host publishes/removes this exact Java lease, then makes
            # its idempotent legacy release attempt in a finally block.
            published_fallbacks.pop()
            return
        assert token == ('dev-lease', mode['held']) and mode['held']
        mode['held'] -= 1
        leases.append('end')
    def publish(token, owner, instance):
        assert owner == pid and instance is loader.get_plugin_instance(pid)
        assert token == ('dev-lease', mode['held']) and mode['held']
        publications.append(instance)
        end(token)
        published_fallbacks.append(token)
        return True
    def policy(*args):
        if mode['held']:
            mode['policy_checks'] += 1
            if mode['deny_at'] == mode['policy_checks']:
                return 'safe mode'
        return mode['error']
    bridge = types.SimpleNamespace(checkExecutionPolicy=policy, requiresExactAppReview=lambda *args: False,
                                   beginDeveloperMutation=begin, endDeveloperMutation=end,
                                   endDeveloperMutationWithRuntime=publish)
    monkeypatch.setattr(loader, "_source_policy_bridge", lambda: bridge)
    monkeypatch.setattr(loader, "_install_sandbox", lambda: None)
    monkeypatch.setattr(loader, "_plugins_dir_path", lambda: str(tmp_path))
    monkeypatch.setattr(loader, "_plugins_dir_cached", str(tmp_path))
    monkeypatch.setattr(sys, "path", [*sys.path, str(tmp_path)])
    monkeypatch.setattr(sys, "meta_path", [loader._PermissionFinder(), *sys.meta_path])
    monkeypatch.setattr(loader, "_original_import", builtins.__import__)
    monkeypatch.setattr(loader, "_original_import_module", importlib.import_module)
    ns = importlib.import_module("elyx_runtime.namespace")
    monkeypatch.setattr(ns, "_finder_installed", any(type(finder) is ns._ElyxFinder for finder in sys.meta_path))
    monkeypatch.setattr(ns, "_ORIGINAL_IMPORT", loader._sandboxed_import)
    runtime = importlib.import_module("elyx_runtime")
    dev = importlib.import_module("elyx_runtime.dev_commands")
    with monkeypatch.context() as hooks:
        hooks.setattr(importlib, "import_module", loader._sandboxed_import_module)
        hooks.setattr(builtins, "__import__", loader._sandboxed_import)
        result = json.loads(loader.load_plugin(str(path), pid))
        assert result["ok"], result
        old = loader.plugins[pid]
        state = runtime.get_state(pid)
        try:
            assert events == ['load:old']
            def old_is_live():
                assert events == ['load:old'] and loader.plugins[pid] is old
                assert runtime.get_state(pid) is state and not mode['held']

            # The explicit marker is not a new plugin/installer capability.
            with loader.plugin_context(pid):
                denied = json.loads(loader.load_plugin(str(path), pid, developer_reload_record=old))
                assert not denied['ok'] and 'host Elyx record' in denied['error']
            denied = json.loads(loader.load_plugin(str(path), pid, 'trial-token', developer_reload_record=old))
            assert not denied['ok'] and 'host Elyx record' in denied['error']
            old_is_live()
            mode['error'] = 'developer mode disabled'
            denied = json.loads(loader.load_plugin(str(path), pid, developer_reload_record=old))
            assert not denied['ok'] and 'mutation unavailable' in denied['error']
            old_is_live()
            mode['error'] = None

            # A failed archive snapshot and a policy rejection after the lease
            # has been acquired must not run *either* old cleanup callback.
            original_archive = path.read_bytes()
            path.write_bytes(b'not an Elyx archive')
            denied = dev._reload_loaded_plugin(pid)
            assert not denied['reloaded'] and denied['errors']
            old_is_live()
            path.write_bytes(original_archive)
            mode['deny_at'] = 2  # initial archive check then final policy before retirement
            denied = dev._reload_loaded_plugin(pid)
            assert not denied['reloaded'] and 'safe mode' in denied['errors'][0]
            old_is_live()
            mode['deny_at'] = None

            # Removing the entry is a failed static preflight, not a reason to
            # tear down the working in-memory instance. Restore and retry.
            denied = dev._cmd_changes({"plugin_id": pid, "changes": [
                {"#": "deleted", "path": "main.py"}]})
            assert not denied['ok'] and not denied['reloaded'] and 'Main file not found' in denied['errors'][0]
            old_is_live()
            invalid_main = {"plugin_id": pid, "changes": [{"#": "created", "path": "main.py",
                "content": base64.b64encode(b"x = (\n").decode()}]}
            denied = dev._cmd_changes(invalid_main)
            assert not denied['ok'] and not denied['reloaded'] and 'SyntaxError' in denied['errors'][0]
            old_is_live()
            changes = {"plugin_id": pid, "changes": [
                {"#": "created", "path": "main.py", "content": base64.b64encode(source.encode()).decode()},
                {"#": "modified", "path": "helper.py", "content": base64.b64encode(b"VERSION = 'new'\n").decode()}]}
            mode['throw_unload'] = True  # cleanup still retires old; continue if policy permits
            output = dev._cmd_changes(changes)
            mode['throw_unload'] = False
            if block_after_unload:
                assert not output['ok'] and not output['reloaded'] and 'safe mode' in output['errors'][0]
                assert events == ['load:old', 'unload:old', 'sdk_cleanup:old']
                assert pid not in loader.plugins and runtime.get_state(pid) is None
                assert leases == ['begin', 'begin', 'end', 'end'] * 5 and not mode['held']
                assert len(publications) == 5 and publications[-1] is None and not published_fallbacks
                assert all(instance is old.instance for instance in publications[:-1])
                return
            assert output['ok'] and output['reloaded'], output
            assert events == ['load:old', 'unload:old', 'sdk_cleanup:old', 'load:new']
            assert loader.plugins[pid] is not old and runtime.get_state(pid) is not state
            assert leases == ['begin', 'begin', 'end', 'end'] * 5 and not mode['held']
            assert len(publications) == 5 and publications[-1] is loader.get_plugin_instance(pid) and not published_fallbacks
            assert all(instance is old.instance for instance in publications[:-1])
            assert '_developer_elyx_reload_state' not in vars(loader.plugins[pid])

            # Managed load still takes its historical quiet replacement path;
            # only the actual explicit developer reload runs the user callback.
            normal = json.loads(loader.load_plugin(str(path), pid))
            assert normal['ok'], normal
            assert events == ['load:old', 'unload:old', 'sdk_cleanup:old', 'load:new', 'sdk_cleanup:new', 'load:new']
        finally:
            loader.unload_plugin(pid)
