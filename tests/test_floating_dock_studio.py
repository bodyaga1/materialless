"""Exercise the shipped Studio's configuration code with a fake Android settings bridge."""
import importlib.util
import json
import sys
import types
from pathlib import Path

import pytest


SOURCE = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/python/floating_dock_studio.py'


@pytest.fixture
def studio(monkeypatch):
    runtime = types.ModuleType('java')
    runtime.jclass = lambda name: type(name.split('$')[-1], (), {})
    runtime.dynamic_proxy = lambda cls: cls
    runtime.jarray = list
    runtime.jbyte = runtime.jint = int
    android = types.ModuleType('android_utils')
    android.run_on_ui_thread = lambda fn, delay=0: fn()
    ui = types.ModuleType('ui.settings')
    for name in ('Header', 'Input', 'Selector', 'Switch', 'Text'):
        setattr(ui, name, types.SimpleNamespace)
    for name, module in (('java', runtime), ('android_utils', android), ('ui.settings', ui)):
        monkeypatch.setitem(sys.modules, name, module)
    spec = importlib.util.spec_from_file_location('floating_dock_studio_test', SOURCE)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    monkeypatch.setattr(module, '_is_ru', lambda: False)
    return module


@pytest.fixture
def settings(studio, monkeypatch):
    class Bridge:
        def __init__(self):
            self.values = studio._clean_settings(dict(studio.DEFAULTS))
            self.state = {}

        def settingsJson(self):
            return json.dumps(self.values)

        def applySettingsJson(self, value):
            self.values.update(studio._clean_settings(json.loads(value)))

        def readStudioState(self, key):
            return self.state.get(key)

        def writeStudioState(self, key, value):
            self.state[key] = value

    bridge = Bridge()
    monkeypatch.setattr(studio, 'jclass', lambda name: bridge)
    monkeypatch.setattr(studio.StudioSettings, 'log', lambda self, text: None)
    resources = types.SimpleNamespace(getDisplayMetrics=lambda: types.SimpleNamespace(density=1.5))
    activity = types.SimpleNamespace(getResources=lambda: resources)
    return studio.StudioSettings(activity)


def test_all_studio_pages_shipped(studio, settings):
    editor = studio.DockStudio(settings)
    expected = {
        'home', 'buttons', 'reorder', 'look', 'styles', 'custom_style', 'spacing', 'button_colors',
        'color', 'finish', 'details', 'icons', 'icon', 'menus', 'search', 'search_finish', 'shapes',
        'motion', 'profiles', 'profile', 'parts', 'import', 'changes', 'live', 'find', 'setting',
        'input', 'advanced', 'choice', 'help', 'recovery',
    }
    assert expected == {name[5:] for name in vars(type(editor)) if name.startswith('page_') and name != 'page_state'}
    assert editor.available == {'compose', 'story'}
    assert set(settings.discover_fabs()) == editor.available
    assert {row['key'] for row in settings.settings_catalog()} == set(studio.DEFAULTS)
    assert any(row['key'] == 'icon_active_feed' for row in settings.find_settings('selected icon feed'))


def test_settings_bridge_preserves_client_buttons_and_undo(studio, settings):
    original = settings.current_config()
    assert settings.apply_config({'order': 'chats,feed,profile', 'search_placement': 2}, remember=True)
    assert settings.enabled_keys() == ['chats', 'feed', 'profile']
    editor = studio.DockStudio(settings)
    editor.density = 1.5
    draft = dict(original, **studio._clean_settings({'order': 'chats,profile'}))
    preview = studio.LiveDockPreview(editor, draft)
    assert preview._keys == ['chats', 'profile']
    assert settings.undo_config()
    assert settings.current_config() == original
    assert settings.redo_config()
    assert settings.enabled_keys() == ['chats', 'feed', 'profile']


def test_import_profiles_and_styles_use_the_same_live_settings(studio, settings):
    raw = json.dumps({'plugin': 'floating_dock', 'schema': 1, 'settings': {'bar_color': '#123456'}})
    incoming = settings.parse_config(raw)
    saved = settings.save_profile('Saved dock', incoming)
    assert settings.apply_profile(saved['id'])
    style = settings.save_style('New style')
    assert settings.apply_config({'bar_color': '#abc'})
    assert settings.apply_style(style['id'])
    assert settings.current_config()['bar_color'] == '#123456'
    assert settings.parse_config(settings.config_json()) == settings.current_config()


def test_native_palette_uses_draft_without_mutating_live_config(studio, settings, monkeypatch):
    builtin = settings.current_config()
    calls = []

    class PaletteBridge:
        def paletteJson(self, value):
            calls.append(json.loads(value))
            return json.dumps({"bar": 0xff293a4b, "bar_end": 0xff293a4b, "indicator": 0xff556677,
                               "sel": 0xffeeeeee, "unsel": 0xffaabbcc, "border": 0xff334455,
                               "badge": 0xff887766, "badge_text": 0xffffffff, "search_accent": 0xff445566})

    monkeypatch.setattr(studio, "jclass", lambda name: PaletteBridge())
    editor = studio.DockStudio(settings)
    editor.density = 1.5
    draft = dict(builtin, bar_color="#123456", indicator_opacity=65, search_color_mode=1)
    preview = studio.LiveDockPreview(editor, draft)
    palette = preview.compute_colors()
    assert calls[-1]["bar_color"] == "#123456" and calls[-1]["indicator_opacity"] == 65
    assert palette["bar"] == (41, 58, 75) and palette["unsel"] == (170, 187, 204)
    assert preview.search_palette(palette)[0] == (68, 85, 102)
    assert settings.current_config() == builtin


def test_original_studio_fragment_mount_and_lifetime(studio, settings, monkeypatch):
    events = []
    class Root:
        def setFitsSystemWindows(self, value): events.append(('fits', value))
    class Host:
        def closeStudio(self): events.append('close')
    root, host = Root(), Host()
    monkeypatch.setattr(studio.DockStudio, 'load_colors', lambda self: None)
    monkeypatch.setattr(studio.DockStudio, 'build_ui', lambda self: root)
    monkeypatch.setattr(studio.DockStudio, 'render', lambda self, **kwargs: events.append(self.page) or [])
    monkeypatch.setattr(studio.DockStudio, 'hide_keyboard', lambda self: None)
    monkeypatch.setattr(studio.DockStudio, 'on_dismiss', lambda self: events.append('dispose'))
    editor = studio.DockStudio(settings)
    assert editor.mount_fragment(host) is root
    assert editor.dlg is host and not editor.has_inner_back()
    editor.page = 'buttons'
    assert editor.has_inner_back()
    editor.back()
    assert editor.page == 'home' and not editor.has_inner_back()
    editor.dismiss()
    assert events[-1] == 'close'
    editor.unmount_fragment()
    assert editor.dlg is None and editor.host is None and events[-1] == 'dispose'
    assert ('fits', False) in events
