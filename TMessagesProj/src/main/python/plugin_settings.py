"""Хранилище настроек плагинов из SDK exteraGram.

У нас настройки живут на стороне Java (SharedPreferences на плагин), а `BasePlugin`
ходит в них через `PythonBridge`. Плагины каталога при этом ждут отдельный модуль
`plugin_settings` с функциями уровня модуля и — как zwylib — лезут в его приватные
`_lock`, `_settings_cache` и `_save_settings_to_file`, чтобы удалить ключ.

Поэтому модуль держит зеркало настроек в памяти и синхронизирует его с Java:
чтение и запись идут в обе стороны, а `_save_settings_to_file` переписывает
хранилище целиком — иначе выкинутый из кэша ключ остался бы в SharedPreferences.
"""

import copy as _copy
import contextlib as _contextlib
import json as _json
import threading as _threading

try:
    from app.exteraless.plugins import PythonBridge as _bridge
except Exception:
    try:
        from extera_utils.plugin_loader import engine_java_class as _engine_class
        _bridge = _engine_class("app.exteraless.plugins.PythonBridge")
    except Exception:
        _bridge = None

_lock = _threading.RLock()
_settings_cache = {}
_synced = {}

# Only the synchronous host row edit uses checked storage. Ordinary settings
# writes (including startup, teardown and standalone SDK use) retain their
# existing behavior. Nested edits restore the previous thread's context.
_ui_write_state = _threading.local()


@_contextlib.contextmanager
def _checked_ui_write(plugin_id, key, epoch):
    previous = getattr(_ui_write_state, "current", None)
    state = {"plugin_id": plugin_id, "key": key, "epoch": epoch, "result": None}
    _ui_write_state.current = state
    try:
        yield state
    finally:
        _ui_write_state.current = previous


def _ui_write_for(plugin_id, key=None):
    state = getattr(_ui_write_state, "current", None)
    return state if (state is not None and state["plugin_id"] == plugin_id
                     and (key is None or state["key"] == key)) else None


def _fail_ui_write(plugin_id, key=None):
    state = _ui_write_for(plugin_id, key)
    if state is not None:
        state["result"] = False
        return True
    return False


def _write_setting_json(bridge, plugin_id, key, raw, reload_settings):
    state = _ui_write_for(plugin_id, key)
    if state is None:
        bridge.setSetting(plugin_id, key, raw, reload_settings)
        return
    # Record failure even if the public SDK method catches this exception.
    state["result"] = False
    if bridge is None or not bridge.setSettingChecked(plugin_id, key, raw, reload_settings, state["epoch"]):
        raise IOError("setting write could not be confirmed")
    state["result"] = True


def _write_settings_json(bridge, plugin_id, raw, replace, reload_settings, affected_keys=None):
    state = _ui_write_for(plugin_id)
    if state is None or (not replace and state["key"] not in (affected_keys or ())):
        if replace:
            bridge.replaceSettings(plugin_id, raw)
            if reload_settings:
                bridge.reloadSettingsScreen(plugin_id)
        else:
            bridge.importSettings(plugin_id, raw, reload_settings)
        return
    state["result"] = False
    if bridge is None or not bridge.writeSettingsChecked(plugin_id, raw, replace, reload_settings, state["epoch"]):
        raise IOError("settings write could not be confirmed")
    state["result"] = True


def _decode(raw, default=None):
    if raw is None:
        return default
    try:
        return _json.loads(raw)
    except (ValueError, TypeError):
        return default


_TRUE_WORDS = ("true", "1", "yes", "on")
_FALSE_WORDS = ("false", "0", "no", "off", "")


def coerce_value(value, default):
    if value is None or default is None:
        return value
    if isinstance(default, bool):
        if isinstance(value, bool):
            return value
        if isinstance(value, str):
            word = value.strip().lower()
            if word in _TRUE_WORDS:
                return True
            if word in _FALSE_WORDS:
                return False
            return default
        if isinstance(value, (int, float)):
            return bool(value)
        return default
    if isinstance(value, str) and isinstance(default, (int, float)):
        try:
            return type(default)(value.strip())
        except ValueError:
            return default
    return value


def decode_values(raw):
    data = _decode(raw, {})
    if not isinstance(data, dict):
        return {}
    return {key: _decode(value, value) if isinstance(value, str) else value
            for key, value in data.items()}


def encode_values(values):
    return {str(key): _json.dumps(value, ensure_ascii=False)
            for key, value in dict(values).items()}


def _load_plugin(plugin_id):
    if _bridge is None:
        return {}
    try:
        raw = _bridge.exportSettings(plugin_id)
    except Exception:
        return {}
    return decode_values(raw)


def _snapshot(values):
    try:
        return _json.dumps(values, ensure_ascii=False, sort_keys=True, default=repr)
    except Exception:
        return None


def _cached(plugin_id):
    cached = _settings_cache.get(plugin_id)
    if cached is None:
        cached = _load_plugin(plugin_id)
        _settings_cache[plugin_id] = cached
        _synced[plugin_id] = _snapshot(cached)
    return cached


def get_setting(plugin_id, key, default=None):
    with _lock:
        return coerce_value(_cached(plugin_id).get(key, default), default)


def set_setting(plugin_id, key, value, reload_settings=False):
    with _lock:
        cached = _cached(plugin_id)
        cached[key] = value
        if _bridge is None and _ui_write_for(plugin_id, key) is None:
            return
        try:
            _write_setting_json(_bridge, plugin_id, key,
                                _json.dumps(value, ensure_ascii=False),
                                bool(reload_settings))
        except Exception:
            if _fail_ui_write(plugin_id, key):
                # A checked bridge failure must not look like a local write.
                _settings_cache.pop(plugin_id, None)
                _synced.pop(plugin_id, None)
            return
        _settings_cache[plugin_id] = cached
        _synced[plugin_id] = _snapshot(cached)


def get_settings(plugin_id):
    with _lock:
        return dict(_cached(plugin_id))


def get_all_settings(plugin_id):
    """Deep copy of every stored setting of *plugin_id* as a dict."""
    with _lock:
        return _copy.deepcopy(_cached(plugin_id))


def set_all_settings(plugin_id, settings):
    """Replace every stored setting of *plugin_id* with *settings*."""
    values = _copy.deepcopy(dict(settings or {}))
    payload = _json.dumps(encode_values(values), ensure_ascii=False)
    with _lock:
        if _bridge is not None or _ui_write_for(plugin_id) is not None:
            try:
                _write_settings_json(_bridge, plugin_id, payload, True, False)
            except Exception:
                if _fail_ui_write(plugin_id):
                    _settings_cache.pop(plugin_id, None)
                    _synced.pop(plugin_id, None)
                return
        _settings_cache[plugin_id] = values
        _synced[plugin_id] = _snapshot(values)


def clear_settings(plugin_id):
    """Remove every stored setting of *plugin_id*."""
    set_all_settings(plugin_id, {})


def remove_setting(plugin_id, key):
    with _lock:
        if plugin_id in _settings_cache:
            _settings_cache[plugin_id].pop(key, None)
            _save_settings_to_file()


def invalidate(plugin_id=None):
    with _lock:
        if plugin_id is None:
            _settings_cache.clear()
            _synced.clear()
        else:
            _settings_cache.pop(plugin_id, None)
            _synced.pop(plugin_id, None)


def _save_settings_to_file():
    if _bridge is None:
        state = getattr(_ui_write_state, "current", None)
        if state is not None:
            with _lock:
                _fail_ui_write(state["plugin_id"])
                _settings_cache.pop(state["plugin_id"], None)
                _synced.pop(state["plugin_id"], None)
        return
    with _lock:
        for plugin_id, values in list(_settings_cache.items()):
            snapshot = _snapshot(values)
            if snapshot is not None and snapshot == _synced.get(plugin_id):
                continue
            payload = {key: _json.dumps(value, ensure_ascii=False)
                       for key, value in values.items()}
            try:
                _write_settings_json(_bridge, plugin_id, _json.dumps(payload, ensure_ascii=False), True, False)
            except Exception:
                if _fail_ui_write(plugin_id):
                    _settings_cache.pop(plugin_id, None)
                    _synced.pop(plugin_id, None)
                continue
            _settings_cache[plugin_id] = values
            _synced[plugin_id] = snapshot
