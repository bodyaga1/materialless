"""Java-facing plugin loader: import, lifecycle, hook dispatch — exteraless plugin SDK.

The Java engine (app.exteraless.plugins.PythonPluginsEngine) calls the
module-level functions of this module via Chaquopy. All return values that
cross the bridge are JSON strings, plain strings or booleans.

User-code exceptions from hook callbacks propagate to Java intentionally —
the engine catches them and disables the offending plugin. PermissionError is
the one exception to that rule: a denied permission is not a broken plugin, so
it is logged and swallowed here.
"""

import ast
import contextlib
import hashlib
import importlib.machinery
import importlib.util
import inspect
import json
import os
import re
import stat
import logging
import sys
import threading
import time
import types
import weakref
from collections import namedtuple
from dataclasses import dataclass, field, replace
from typing import Any, Callable, Dict, List, Optional

# Make sibling top-level modules (base_plugin, ui, ...) importable regardless
# of how the interpreter was started.
_SRC_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if _SRC_DIR not in sys.path:
    sys.path.insert(0, _SRC_DIR)

import client_utils
from base_plugin import AppEvent, BasePlugin, HookStrategy
from ui import settings as ui_settings

try:
    import pip_controller
    _pip_import_error = None
except Exception as _e:  # requests/packaging unavailable — pip support disabled
    pip_controller = None
    _pip_import_error = _e

from .metadata_parser import read_metadata  # noqa: F401
from .metadata_parser import read_metadata_json as _read_metadata_json_py
from .metadata_parser import PluginMetadataError, source_policy, MAX_SOURCE_BYTES


def read_metadata_json(path: str) -> str:
    """Java-facing metadata entry point. Routes structured Elyx archives
    (.elyx/.eaf) to elyx_runtime, plain .py/.plugin to the AST parser."""
    if str(path).endswith((".elyx", ".eaf")):
        try:
            import elyx_runtime
            return elyx_runtime.read_metadata_json(path)
        except ImportError:
            return '{"ok":false,"error":"elyx_runtime unavailable"}'
        except Exception as e:  # malformed archive etc.
            return '{"ok":false,"error":%s}' % __import__("json").dumps(str(e))
    return _read_metadata_json_py(path)

def read_migration_metadata_json(path: str) -> str:
    """Do not retain metadata for disposable migration staging paths."""
    return read_metadata_json_uncached(path)


def is_migration_safe_archive(path: str) -> bool:
    """Check all data files read by Elyx metadata scanning without running any.

    The ordinary runtime accepts a bounded, non-executing literal Python
    metadata/localization format too. Preserve onboarding's stricter existing
    migration policy: only static JSON/YAML data mappings are accepted here.
    """
    try:
        import json
        import yaml
        from elyx_runtime.archive import open_archive, find_refmap_member, find_metainfo_member

        static = (".yaml", ".yml", ".json")
        supported = static + (".py",)
        with open_archive(path) as archive:
            names = archive.namelist()
            if len(names) != len(set(names)):
                return False
            def read_static(name, limit):
                info = archive.getinfo(name)
                if info.is_dir() or info.file_size > limit:
                    raise ValueError("migration metadata size")
                text = archive.read(name).decode("utf-8")
                if name.lower().endswith(".json"):
                    parsed = json.loads(text)
                    # JSON has no aliases, but still limit nested containers.
                    pending = [(parsed, 1)]
                    while pending:
                        value, depth = pending.pop()
                        if isinstance(value, (dict, list)):
                            if depth > 32:
                                raise ValueError("migration metadata nesting")
                            children = value.values() if isinstance(value, dict) else value
                            pending.extend((child, depth + 1) for child in children)
                    return parsed
                # safe_load prevents object construction but does not prevent
                # exponentially amplified alias graphs when metadata is later
                # stringified. Check tokens before loading any YAML mapping.
                depth = 0
                for token in yaml.scan(text, Loader=yaml.SafeLoader):
                    if isinstance(token, yaml.tokens.AliasToken):
                        raise ValueError("migration metadata aliases")
                    if isinstance(token, (yaml.tokens.BlockMappingStartToken,
                                          yaml.tokens.BlockSequenceStartToken,
                                          yaml.tokens.FlowMappingStartToken,
                                          yaml.tokens.FlowSequenceStartToken)):
                        depth += 1
                        if depth > 32:
                            raise ValueError("migration metadata nesting")
                    elif isinstance(token, (yaml.tokens.BlockEndToken,
                                            yaml.tokens.FlowMappingEndToken,
                                            yaml.tokens.FlowSequenceEndToken)):
                        depth -= 1
                return yaml.safe_load(text)

            refmap_name = find_refmap_member(archive)
            # Parse only a bounded static mapping. Reject non-string keys and
            # values instead of coercing arbitrary nested YAML/JSON objects.
            raw = read_static(refmap_name, 256 * 1024)
            if not isinstance(raw, dict) or not raw or any(
                    not isinstance(key, str)
                    or (value is not None and not isinstance(value, str))
                    for key, value in raw.items()):
                return False
            refmap = {key: value for key, value in raw.items() if value is not None}
            meta = find_metainfo_member(archive, refmap)
            if not meta.lower().endswith(static):
                return False
            read_static(meta, 512 * 1024)
            declared = refmap.get("strings") or refmap.get("locales")
            if not declared:
                return True
            prefix = declared.strip("/")
            if prefix in names:
                candidates = [prefix] if prefix.lower().endswith(supported) else []
            else:
                start = prefix + "/"
                candidates = [name for name in names if name.startswith(start)
                              and name[len(start):] and "/" not in name[len(start):]
                              and name.lower().endswith(supported)]
            # Mirror load_strings_from_zip precisely, rejecting any Python
            # locale file that would otherwise be executed during metadata read.
            if len(candidates) > 64:
                return False
            total = 0
            for name in candidates:
                if not name.lower().endswith(static):
                    return False
                info = archive.getinfo(name)
                if info.is_dir() or info.file_size > 256 * 1024:
                    return False
                total += info.file_size
                if total > 1024 * 1024:
                    return False
                read_static(name, 256 * 1024)
            return True
    except Exception:
        return False


def read_metadata_json_uncached(path: str) -> str:
    """Private staging/cache-miss parser; never writes or trusts metadata sidecars."""
    if str(path).endswith((".elyx", ".eaf")):
        return read_metadata_json(path)  # Elyx reader always parses the ZIP directly.
    try:
        with open(path, "rb") as handle:
            source = handle.read(MAX_SOURCE_BYTES + 1)
        if len(source) > MAX_SOURCE_BYTES:
            raise PluginMetadataError("plugin source exceeds size limit")
        meta, _ = source_policy(source, path, allow_headerless=False)
        return json.dumps({"ok": True, "meta": meta}, ensure_ascii=False)
    except PluginMetadataError as e:
        # A content-policy rejection of the staged bytes, not a read/bridge failure.
        return json.dumps({"ok": False, "invalid_source": True, "error": str(e)}, ensure_ascii=False)
    except Exception as e:
        return json.dumps({"ok": False, "error": str(e)}, ensure_ascii=False)

__all__ = [
    "read_metadata_json", "load_plugin", "unload_plugin", "uninstall_plugin",
    "call_app_event",
    "call_send_message_hook", "call_pre_request_hook", "call_post_request_hook",
    "call_update_hook", "call_updates_hook",
    "get_settings_json", "release_settings", "notify_setting_changed", "invalidate_settings_mirror",
    "dispatch_setting_click",
    "is_loaded", "plugins", "PluginRecord", "start_dev_server",
    "plugin_context", "current_plugin_id",
    # песочница
    "caller_plugin_id", "has_permission", "require_permission", "plugin_files",
    "unsafe_mode", "set_unsafe_mode",
    "PERM_UI", "PERM_MESSAGES_READ", "PERM_MESSAGES_SEND", "PERM_NETWORK",
    "PERM_FILES", "PERM_INTENTS", "PERM_SETTINGS", "PERM_HOOKS", "PERM_NATIVE",
]


@dataclass
class PluginRecord:
    """Runtime state of a loaded plugin."""
    module: Any
    instance: BasePlugin
    path: str
    module_name: Optional[str] = None
    # Settings callback registry, rebuilt on every get_settings_json() call:
    click_callbacks: Dict[str, Callable] = field(default_factory=dict)  # callback_id -> on_click
    change_callbacks: Dict[str, Callable] = field(default_factory=dict)  # setting key -> on_change
    custom_views: Dict[str, Any] = field(default_factory=dict)  # view_id -> ui.settings.Custom


plugins: Dict[str, PluginRecord] = {}

_HookDispatchResult = namedtuple("_HookDispatchResult", ("strategy", "value"))
_VALID_STRATEGIES = frozenset({
    HookStrategy.DEFAULT, HookStrategy.CANCEL, HookStrategy.MODIFY, HookStrategy.MODIFY_FINAL,
})


# Plugin context (which plugin's code is running on this thread)

_context_state = threading.local()


class ClassNotFoundError(Exception):
    """Плагину не дали класс. Текст совпадает с обычной ошибкой Chaquopy,
    чтобы плагин обработал это как «класса нет», а не как поломку."""

    def __init__(self, name):
        super().__init__(f"no class named {name}")


_RUNTIME_UNSET = object()
_java_runtime_class = _RUNTIME_UNSET


def _java_runtime():
    """app.exteraless.plugins.PluginRuntime или None (нет JVM / старая сборка)."""
    global _java_runtime_class
    if _java_runtime_class is _RUNTIME_UNSET:
        try:
            from app.exteraless.plugins import PluginRuntime as _Runtime
            _java_runtime_class = _Runtime
        except Exception:
            _java_runtime_class = None
    return _java_runtime_class


@contextlib.contextmanager
def java_runtime_mark(plugin_id: Optional[str]):
    """Пометить поток на Java-стороне: чей код сейчас исполняется.

    Нужно PluginSinkGate: в стеке JVM между плагином и стоком лежит Chaquopy,
    и по нему владельца не определить. Метку ставим там, где управление
    переходит к коду плагина.
    """
    runtime = _java_runtime()
    if runtime is None or plugin_id is None:
        yield
        return
    previous = None
    try:
        previous = runtime.enter(plugin_id)
    except Exception:
        yield
        return
    try:
        yield
    finally:
        try:
            runtime.exit(previous)
        except Exception:
            pass


def owner_of_function(fn) -> Optional[str]:
    """id плагина, которому принадлежит функция-колбэк (по файлу её кода)."""
    try:
        path = fn.__code__.co_filename
    except Exception:
        return None
    if not path or path.startswith("<"):
        return None
    if path in _path_owner_cache:
        return _path_owner_cache[path]
    try:
        owner = _resolve_owner(path)
    except Exception:
        owner = None
    _cache_path_owner(path, owner)
    return owner


@contextlib.contextmanager
def plugin_context(plugin_id: Optional[str]):
    """Mark *plugin_id* as the running plugin on this thread.

    FilesController / IntentsManager resolve their registering plugin from
    this; the loader sets it around load/unload and hook dispatch.
    """
    previous = getattr(_context_state, "plugin_id", None)
    _context_state.plugin_id = plugin_id
    try:
        with java_runtime_mark(plugin_id):
            yield plugin_id
    finally:
        _context_state.plugin_id = previous


def current_plugin_id() -> Optional[str]:
    return getattr(_context_state, "plugin_id", None)


def _ensure_plugins_dir_on_path() -> None:
    """Каталог плагинов — в конец sys.path.

    Оттуда импортируются и вспомогательные пакеты плагинов (zwylib пишет
    `zwylib_companion/__init__.py`), и сами плагины: установленный лежит как
    `<id>.py`, и соседи берут его по этому имени (`import zwylib`).
    Путь идёт в конец: модули SDK не должны перекрываться.
    """
    plugins_dir = _plugins_dir_path()
    if plugins_dir and plugins_dir not in sys.path:
        if _original_import is not None or sys.platform == "android" or hasattr(sys, "getandroidapilevel"):
            _ensure_verified_finder()
        sys.path.append(plugins_dir)
    try:
        from . import audit_gate
        audit_gate._runtime_paths()
    except Exception:
        pass


_plugins_dir_cached: Optional[str] = None


def _plugins_dir_path() -> Optional[str]:
    global _plugins_dir_cached
    if _plugins_dir_cached is not None:
        return _plugins_dir_cached
    try:
        file_utils = (_original_import or __import__)("file_utils")
        path = file_utils.get_plugins_dir() or None
    except Exception:
        return None
    _plugins_dir_cached = path
    return path


def _sdk_module_names() -> frozenset:
    """Верхнеуровневые имена модулей SDK — их плагин перекрывать не вправе."""
    global _sdk_names_cache
    if _sdk_names_cache is not None:
        return _sdk_names_cache
    names = set()
    try:
        for entry in os.listdir(_SRC_DIR):
            if entry.endswith(".py"):
                names.add(entry[:-3])
            elif os.path.isdir(os.path.join(_SRC_DIR, entry)):
                names.add(entry)
    except Exception:
        pass
    _sdk_names_cache = frozenset(names)
    return _sdk_names_cache


_sdk_names_cache: Optional[frozenset] = None

_JAVA_ROOT_PACKAGES = frozenset({
    "java", "javax", "android", "androidx", "org", "com", "dalvik", "app",
    "kotlin", "kotlinx",
})


def _module_name_for(plugin_id: str) -> str:
    """Имя плагина в sys.modules — его собственный id.

    Плагины каталога зависят друг от друга по id: material_settings_list
    начинается с `import zwylib`. Под искусственным именем такой импорт не
    находил бы уже загруженный модуль и поднимал бы из файла вторую копию —
    со своими глобалами, повторной регистрацией Java-фабрик, хуков и задач
    автообновления. Занятые имена (SDK, stdlib, пакеты Chaquopy, поставленные
    через requirements) не трогаем: id плагина не вправе подменить чужой модуль.
    """
    name = str(plugin_id)
    if not name.isidentifier():
        return "extera_plugin_" + re.sub(r"[^0-9A-Za-z_]", "_", name)
    if name in _JAVA_ROOT_PACKAGES or name in sys.stdlib_module_names \
            or name in _sdk_module_names():
        return "extera_plugin_" + name
    occupied = sys.modules.get(name)
    if occupied is not None and not _in_plugins_dir(getattr(occupied, "__file__", None)):
        return "extera_plugin_" + name
    return name


def _in_plugins_dir(path: Optional[str]) -> bool:
    root = _plugins_dir_path()
    if not path or not root:
        return False
    head = os.path.normcase(os.path.dirname(os.path.abspath(path)))
    return head == os.path.normcase(os.path.abspath(root))


def _same_file(a: Optional[str], b: Optional[str]) -> bool:
    if not a or not b:
        return False
    return os.path.normcase(os.path.abspath(a)) == os.path.normcase(os.path.abspath(b))


# Песочница: разрешения плагинов
#
# Граница честная и узкая: проверки ловят обращения ЧЕРЕЗ SDK и импорты из кода
# плагина. Плагин, который дёргает Java напрямую (`from java.lang import ...`,
# Chaquopy), проходит мимо — спецификация это признаёт («Честная граница
# применимости»). Задача — сделать намерения видимыми и ограничить случайный
# вред, а не построить границу против атакующего.

from .metadata_parser import KNOWN_PERMISSIONS, PERMISSION_UI  # noqa: F401

PERM_UI = PERMISSION_UI
PERM_MESSAGES_READ = "messages.read"
PERM_MESSAGES_SEND = "messages.send"
PERM_NETWORK = "network"
PERM_FILES = "files"
PERM_INTENTS = "intents"
PERM_SETTINGS = "settings"
PERM_HOOKS = "hooks"
PERM_NATIVE = "native"

_OUT_OF_SYNC = [p for p in (PERM_UI, PERM_MESSAGES_READ, PERM_MESSAGES_SEND,
                            PERM_NETWORK, PERM_FILES, PERM_INTENTS,
                            PERM_SETTINGS, PERM_HOOKS, PERM_NATIVE)
                if p not in KNOWN_PERMISSIONS]
if _OUT_OF_SYNC:  # набор разошёлся с metadata_parser/PluginPermissions — это баг
    print(f"[exteraless:plugin_loader] unknown permission keys {_OUT_OF_SYNC}",
          file=sys.stderr)

# Файл плагина -> его id. Заполняется ДО exec_module, иначе импорты верхнего
# уровня плагина (а их большинство) проверить было бы некому.
#
# Ключ — путь, а НЕ имя модуля: `__name__` у плагина занято метаданными
# (`__name__ = "Мой плагин"` есть у каждого второго в каталоге), так что
# f_globals["__name__"] к коду плагина отношения не имеет. co_filename кадра
# плагин переписать не может.
_owner_files: Dict[str, str] = {}
_path_owner_cache: Dict[str, Optional[str]] = {}
_PATH_OWNER_CACHE_LIMIT = 4096


def _cache_path_owner(path: str, owner: Optional[str]) -> None:
    if len(_path_owner_cache) >= _PATH_OWNER_CACHE_LIMIT:
        _path_owner_cache.clear()
    _path_owner_cache[path] = owner

# Каталоги Elyx: <plugins_dir>/.elyx_extracted/<id>/<sha>/ и
# <plugins_dir>/elyx_local_libs/<id>/<wheel>/ (elyx_runtime/archive.py:38,39).
# Владелец вычисляется из самого пути — регистрировать его негде: модули
# Elyx-плагина исполняются внутри elyx_runtime.load_plugin_record, то есть
# раньше, чем управление вернётся к нам.
_ELYX_DIR_MARKERS = (".elyx_extracted", "elyx_local_libs", "ElyxPlugins")

# Кадры, которые НЕ считаются «тем, кто импортирует»: машинерия импорта, мы сами
# и per-module __import__ Elyx (elyx_runtime/namespace.py:_make_plugin_import) —
# он стоит между кодом плагина и нами, и без этого пропуска любой импорт
# Elyx-плагина выглядел бы как импорт из elyx_runtime.
_IMPORT_MACHINERY = frozenset({
    __name__, "importlib", "importlib._bootstrap", "importlib._bootstrap_external",
    "importlib.util", "importlib.machinery", "importlib.abc",
    "elyx_runtime.namespace",
})
_SELF_FILE = os.path.normcase(os.path.abspath(__file__))
_ELYX_NAMESPACE_FILE = os.path.normcase(os.path.join(
    _SRC_DIR, "elyx_runtime", "namespace.py"))

_MAX_FRAMES = 60

# Таблица импорт-хука (PLUGINS-SECURITY.md, «Python, импорт-хук»).
# Ключ — точный dotted-префикс: "urllib" целиком гейтить нельзя, urllib.parse
# это чистый разбор строк и им пользуется половина каталога.
# Значение None — не выдаётся никогда, ни при каком разрешении.
_IMPORT_RULES = {
    "subprocess": None,
    "_posixsubprocess": None,
    "ctypes": PERM_NATIVE,
    "_ctypes": PERM_NATIVE,
    "multiprocessing": None,
    "socket": PERM_NETWORK,
    "socketserver": PERM_NETWORK,
    "requests": PERM_NETWORK,
    "urllib.request": PERM_NETWORK,
    "urllib.error": PERM_NETWORK,
    "http.client": PERM_NETWORK,
    "http.server": PERM_NETWORK,
    "urllib3": PERM_NETWORK,
    "httpx": PERM_NETWORK,
    "aiohttp": PERM_NETWORK,
    "websocket": PERM_NETWORK,
    "websockets": PERM_NETWORK,
    "ftplib": PERM_NETWORK,
    "smtplib": PERM_NETWORK,
    "poplib": PERM_NETWORK,
    "imaplib": PERM_NETWORK,
    "telnetlib": PERM_NETWORK,
    "xmlrpc.client": PERM_NETWORK,
    "shutil": PERM_FILES,
}

# Дешёвый префильтр: враппер __import__ стоит на пути ВСЕХ импортов процесса,
# поэтому в общем случае он должен стоить один lookup в множестве.
_GATED_ROOTS = frozenset(key.partition(".")[0] for key in _IMPORT_RULES)

#: Внутренние модули движка: плагину они не отдаются вовсе.
#:
#: Импорты вообще-то не запрещаются (см. _guard_import: запрет ломал плагины
#: целиком), но здесь импорт и есть действие: `from extera_utils import
#: audit_gate; audit_gate._WATCHED.clear()` выключал весь гейт одной строкой.
#: Плагины каталога берут из пакета только classes и text_formatting.
_INTERNAL_MODULES = frozenset({
    "extera_utils.audit_gate",
    "extera_utils.plugin_loader",
    "extera_utils.class_aliases",
    "extera_utils.capability_scan",
    "extera_utils.sandbox_main",
    "extera_utils.metadata_parser",
    "extera_utils.hook_profile",
    "extera_utils.thread_state",
    "dev_server",
    "pip_controller",
})


def _deny_internal_import(name, fromlist=()) -> None:
    """Бросить ImportError, если плагин лезет во внутренний модуль движка."""
    if type(name) is not str:
        return
    candidates = [name]
    if fromlist:
        candidates.extend(f"{name}.{item}" for item in fromlist
                          if isinstance(item, str) and item != "*")
    for candidate in candidates:
        if candidate not in _INTERNAL_MODULES and candidate != "elyx_runtime" \
                and not candidate.startswith("elyx_runtime."):
            continue
        if unsafe_mode():
            return
        try:
            pid = _direct_plugin_caller()
        except Exception:
            return  # сломанная атрибуция не должна ломать импорты процесса
        if pid is None:
            return
        _log_once(f"{pid}|internal|{candidate}",
                  f"plugin {pid!r}: module {candidate!r} is internal to the engine")
        raise ImportError(
            f"{candidate} is internal to the plugin engine and not available "
            f"to plugins")


#: Java-классы, за которыми стоит разрешение. Ключ — точное имя или префикс
#: с точкой на конце.
#:
#: Сюда попало только однозначное. MessagesController, например, здесь нет:
#: его 71 плагин из каталога зовёт ради имени пользователя по id, и отказ
#: сломал бы их, ничего не защитив, — за чтение переписки отвечает
#: MessagesStorage, он и закрыт.
_JAVA_CLASS_RULES = {
    "org.telegram.messenger.SendMessagesHelper": "messages.send",
    "org.telegram.messenger.MessagesStorage": "messages.read",
    "com.radolyn.ayugram.database.": "messages.read",
    "com.radolyn.ayugram.messages.": "messages.read",
    "org.telegram.tgnet.ConnectionsManager": ("messages.read", "messages.send"),
    "android.content.ContentResolver": "files",
    "android.provider.MediaStore": "files",
    "de.robv.android.xposed.": "hooks",
    "java.security.KeyStore": "hooks",
    "android.security.keystore.": "hooks",
    # Загрузка dex — произвольный Java-код в нашем процессе, та же власть,
    # что у хуков. 33 плагина каталога этим пользуются, поэтому запрет
    # «никогда» им не подходит: это разрешение hooks, а не отказ.
    "dalvik.system.DexClassLoader": "hooks",
    "dalvik.system.PathClassLoader": "hooks",
    "dalvik.system.InMemoryDexClassLoader": "hooks",
    "dalvik.system.BaseDexClassLoader": "hooks",
    "org.mvel2.": "hooks",
    "java.net.DatagramSocket": PERM_NETWORK,
    "java.net.MulticastSocket": PERM_NETWORK,
    "java.net.ServerSocket": PERM_NETWORK,
    "java.nio.channels.SocketChannel": PERM_NETWORK,
    "java.nio.channels.DatagramChannel": PERM_NETWORK,
    "java.nio.channels.ServerSocketChannel": PERM_NETWORK,
    "android.system.Os": "hooks",
}

#: Java-классы, которые плагину не отдаются ни при каком разрешении.
#:
#: Это управляющий слой самого движка: он хранит уровни доверия, разрешения и
#: журнал. Раньше их не было ни в одном списке, поэтому плагин двумя вызовами
#: (`PluginTrustLevel.setLevel(id, 2)`, `PluginPermissions.grant(id, "native")`)
#: выдавал себе TRUSTED. Ни один плагин каталога эти классы не зовёт.
_JAVA_CLASS_DENIED = frozenset({
    "app.exteraless.plugins.PluginPermissions",
    "app.exteraless.plugins.PluginTrustLevel",
    "app.exteraless.plugins.PluginGrantStore",
    "app.exteraless.plugins.SignedGrantPreferences",
    "app.exteraless.plugins.PluginReplacementState",
    "app.exteraless.plugins.PluginsBackup$RestoreSession",
    "app.exteraless.plugins.PluginsBackup$PreparedEntry",
    "app.exteraless.plugins.PluginsBackup$Entry",
    "app.exteraless.plugins.PluginPipState",
    "app.exteraless.plugins.PluginPipState$SyncDirectory",
    "app.exteraless.plugins.PluginReplacementJournal",
    "app.exteraless.plugins.PluginReplacementJournal$AuthenticatedState",
    "app.exteraless.plugins.PluginSinkGate",
    "app.exteraless.plugins.PluginsWatchdog",
    "app.exteraless.plugins.PluginRuntime",
    "app.exteraless.plugins.PluginServices",
    "app.exteraless.plugins.PluginAuditJournal",
    "app.exteraless.plugins.PluginDenialNotice",
    "app.exteraless.plugins.files.FilesControllerJava",
    "app.exteraless.plugins.intents.IntentsDispatcher",
    "app.exteraless.plugins.menus.MenusController",
    "java.lang.ProcessBuilder",
    "java.lang.Process",
    "java.lang.ProcessImpl",
    "java.lang.UNIXProcess",
})

_DENIED_CLASS_PACKAGES = frozenset(
    name.rpartition(".")[0] for name in _JAVA_CLASS_DENIED)

_JAVA_CLASS_DENIED_PREFIXES = ("libcore.io.", "sun.nio.fs.")


def _is_denied_java_class(name) -> bool:
    return name in _JAVA_CLASS_DENIED or (type(name) is str
                                          and name.startswith(_JAVA_CLASS_DENIED_PREFIXES))


def _is_denied_java_package(name) -> bool:
    return name in _DENIED_CLASS_PACKAGES or (name + ".").startswith(_JAVA_CLASS_DENIED_PREFIXES)


def _deny_denied_java_class(name, fromlist=()) -> None:
    if type(name) is not str:
        return
    if not _is_denied_java_class(name) and not _is_denied_java_package(name):
        return
    candidates = [name]
    if fromlist:
        candidates.extend(f"{name}.{item}" for item in fromlist
                          if isinstance(item, str) and item != "*")
    for candidate in candidates:
        if not _is_denied_java_class(candidate):
            continue
        if unsafe_mode() or _engine_lookup():
            return
        try:
            pid = _direct_plugin_caller()
        except Exception:
            return
        if pid is None:
            return
        _log_once(f"{pid}|denied-class|{candidate}",
                  f"plugin {pid!r}: class {candidate!r} is not available "
                  f"to plugins")
        raise ImportError(f"{candidate} is not available to plugins")


_class_permission_cache = {}
_NO_PERMISSION = object()


def java_class_permission(name):
    """Разрешение, нужное для класса, или None."""
    if not name:
        return None
    cached = _class_permission_cache.get(name)
    if cached is not None:
        return None if cached is _NO_PERMISSION else cached
    perm = _java_class_permission_uncached(name)
    if len(_class_permission_cache) < 4096:
        _class_permission_cache[name] = _NO_PERMISSION if perm is None else perm
    return perm


def _java_class_permission_uncached(name):
    exact = _JAVA_CLASS_RULES.get(name)
    if exact is not None:
        return exact
    for prefix, perm in _JAVA_CLASS_RULES.items():
        if prefix.endswith(".") and name.startswith(prefix):
            return perm
    return None


_plain_java_classes = set()


def plain_java_class(name) -> bool:
    if type(name) is not str:
        return False
    if name in _plain_java_classes:
        return True
    if _is_denied_java_class(name) or java_class_permission(name) is not None:
        return False
    from .class_aliases import is_plain
    if not is_plain(name):
        return False
    if len(_plain_java_classes) < 4096:
        _plain_java_classes.add(name)
    return True


def engine_java_class(name):
    """Java-класс движка для кода SDK — в обход привязки к плагину.

    `guard_java_class` считает просителем любой кадр плагина на стеке, и для
    find_class это верно: SDK там пересылает просьбу плагина. Но сам SDK тоже
    ходит за своими классами — `PluginServices`, `PythonBridge`, — и делает
    это из кода, который запускают хуки и колбэки плагина. Такой запрос
    записывался на плагин и отклонялся: `PluginServices` становился None, а
    дальше hook_method молча возвращал None, и хуки не ставились при живых
    разрешениях.

    Флаг ставится только здесь и снимается сразу; плагину функция недоступна —
    модуль лежит в _INTERNAL_MODULES.
    """
    previous = getattr(_context_state, "engine_lookup", False)
    _context_state.engine_lookup = True
    try:
        from java import jclass
        return jclass(name)
    except Exception as e:
        # Не через _log: он ходит в android_utils.log, а тот сам резолвит мост
        # этой же функцией — на хосте без Chaquopy получалась бы рекурсия.
        print(f"[exteraless:plugin_loader] engine class {name!r} unavailable: {e}",
              file=sys.stderr)
        return None
    finally:
        _context_state.engine_lookup = previous


def _engine_lookup() -> bool:
    return bool(getattr(_context_state, "engine_lookup", False))


def guard_java_class(name):
    """Можно ли плагину получить этот Java-класс.

    Возвращает True/False, ничего не бросая: вызывающий (find_class и обёртка
    jclass) отдаёт None, а None у find_class — штатный ответ «класса нет», его
    проверяют 188 мест в каталоге. Отказ через исключение ломал бы плагины,
    которые до сих пор работали.

    Полной эту проверку считать нельзя: 210 плагинов каталога тянут
    org.telegram.* обычным импортом на верхнем уровне модуля, и туда она не
    достаёт. Настоящая граница — хуки на самих действиях
    (app.exteraless.plugins.PluginSinkGate), эта проверка лишь снимает самый
    ходовой путь: 178 плагинов зовут find_class, 94 — jclass.
    """
    if unsafe_mode() or _engine_lookup():
        return True
    if _is_denied_java_class(name):
        pid = plugin_frame_owner()
        if pid is not None:
            _log_once(f"{pid}|jclass|{name}",
                      f"plugin {pid!r}: class {name!r} is never available to plugins")
            return False
        return True
    perm = java_class_permission(name)
    if perm is None:
        return True
    pid = plugin_frame_owner()
    if pid is None:
        return True
    wanted = perm if isinstance(perm, tuple) else (perm,)
    if any(has_permission(single, pid) for single in wanted):
        return True
    perm = " или ".join(wanted)
    _log_once(f"{pid}|jclass|{name}",
              f"plugin {pid!r}: class {name!r} refused, missing {perm!r}")
    try:
        java = _permissions()
        if java is not None:
            java.check(pid, wanted[0], f"class {name}")
    except Exception:
        pass
    try:
        from . import audit_gate
        audit_gate.note_denied_class(pid, name, perm)
    except Exception:
        pass
    return False


_UNSAFE_CLASSES = frozenset({"sun.misc.Unsafe", "jdk.internal.misc.Unsafe"})

_REFLECTION_VERDICT_CACHE = {}
_REFLECTION_ALLOW = object()


def _reflection_normalize(name):
    name = name.lstrip("[")
    if len(name) > 2 and name.startswith("L") and name.endswith(";"):
        name = name[1:-1]
    if not name:
        return None
    return name.replace("/", ".")


def _reflection_verdict(name):
    cached = _REFLECTION_VERDICT_CACHE.get(name)
    if cached is not None:
        return None if cached is _REFLECTION_ALLOW else cached
    verdict = _reflection_verdict_uncached(name)
    if len(_REFLECTION_VERDICT_CACHE) < 4096:
        _REFLECTION_VERDICT_CACHE[name] = _REFLECTION_ALLOW if verdict is None else verdict
    return verdict


def _reflection_verdict_uncached(name):
    name = _reflection_normalize(name)
    if not name:
        return None
    try:
        from .class_aliases import resolve
        name = resolve(name)
    except Exception:
        pass
    if _is_denied_java_class(name):
        return "deny"
    if name in _UNSAFE_CLASSES:
        return "native"
    perm = java_class_permission(name)
    if perm is not None:
        return ("perm", perm)
    return None


def _reflection_gate(op, target, member):
    if type(target) is tuple:
        for interface in target:
            if not _reflection_gate(op, interface, None):
                return False
        return True
    if type(target) is not str:
        return True
    verdict = _reflection_verdict(target)
    if verdict is None:
        return True
    if unsafe_mode() or _engine_lookup():
        return True
    pid = plugin_frame_owner()
    if pid is None:
        return True
    if verdict == "deny":
        _log_once(f"{pid}|reflect|{op}|{target}",
                  f"plugin {pid!r}: reflection {op} on {target!r} "
                  f"is not available to plugins")
        return False
    if verdict == "native":
        wanted = ("native",)
    else:
        perm = verdict[1]
        wanted = perm if isinstance(perm, tuple) else (perm,)
    if any(has_permission(single, pid) for single in wanted):
        return True
    perm = " или ".join(wanted)
    _log_once(f"{pid}|reflect|{op}|{target}",
              f"plugin {pid!r}: reflection {op} on {target!r} refused, missing {perm!r}")
    try:
        java = _permissions()
        if java is not None:
            java.check(pid, wanted[0], f"reflection {op} {target}")
    except Exception:
        pass
    try:
        from . import audit_gate
        audit_gate.note_denied_class(pid, target, perm)
    except Exception:
        pass
    return False


def _install_reflection_gate() -> None:
    try:
        from java.chaquopy import set_reflection_policy
    except Exception:
        return
    try:
        from java.chaquopy import get_reflection_policy
    except Exception:
        get_reflection_policy = None
    try:
        if get_reflection_policy is None or get_reflection_policy() is not _reflection_gate:
            set_reflection_policy(_reflection_gate)
    except Exception as e:
        print(f"[exteraless:plugin_loader] reflection gate install failed: {e}",
              file=sys.stderr)
        return
    try:
        from java.chaquopy import seal_reflection_policy
        seal_reflection_policy()
    except Exception:
        pass


def _log(message: str) -> None:
    try:
        from android_utils import log as _android_log
        _android_log(message)
    except Exception:
        print(f"[exteraless:plugin_loader] {message}", file=sys.stderr)


_logged_denials = set()


def _log_once(mark: str, message: str) -> None:
    """Лог отказа один раз на процесс: отказ в цикле иначе зальёт лог."""
    if mark in _logged_denials:
        return
    if len(_logged_denials) > 256:
        # В ключе бывает путь к файлу — множество иначе растёт без границы.
        _logged_denials.clear()
    _logged_denials.add(mark)
    _log(message)


def log_denial(plugin_id: str, event: str, what: str) -> None:
    """Отказ audit-гейта в общий лог, один раз на (плагин, событие)."""
    _log_once(f"{plugin_id}|audit|{event}",
              f"plugin {plugin_id!r}: {what} refused ({event})")


def _drop_owner_cache(full: str, drop_unowned: bool) -> None:
    for cached_path, cached_owner in list(_path_owner_cache.items()):
        if (drop_unowned and cached_owner is None) \
                or os.path.normcase(os.path.abspath(cached_path)) == full:
            _path_owner_cache.pop(cached_path, None)


def _register_owner(path: str, plugin_id: str) -> None:
    full = os.path.normcase(os.path.abspath(path))
    _owner_files[full] = plugin_id
    _drop_owner_cache(full, True)


def _evict_owned_modules(plugin_id: str) -> None:
    owned = {path for path, owner in list(_owner_files.items()) if owner == plugin_id}
    if not owned:
        return
    for key, module in list(sys.modules.items()):
        path = getattr(module, "__file__", None)
        if not isinstance(path, str) or not path:
            continue
        try:
            full = os.path.normcase(os.path.abspath(path))
        except Exception:
            continue
        if full in owned:
            sys.modules.pop(key, None)


def _forget_owner(path: str) -> None:
    full = os.path.normcase(os.path.abspath(path))
    _owner_files.pop(full, None)
    _drop_owner_cache(full, False)


def _installed_plugin_owner(full: str) -> Optional[str]:
    """`<plugins_dir>/<id>.py` — файл установленного плагина, владелец — <id>.

    Нужно, когда плагина подняли как зависимость раньше, чем движок дошёл до
    него сам: записи в _owner_files ещё нет, а его код уже исполняется. Без
    этого разрешения считались бы по импортёру — соседу, который про чужие
    хуки и файлы ничего не объявлял.
    """
    root = _plugins_dir_path()
    if not root:
        return None
    head, tail = os.path.split(full)
    if os.path.normcase(head) != os.path.normcase(os.path.abspath(root)):
        return None
    if not tail.endswith(".py"):
        return None
    name = tail[:-3]
    return name if name.isidentifier() else None


def _resolve_owner(path: str) -> Optional[str]:
    full = os.path.abspath(path)
    owner = _owner_files.get(os.path.normcase(full))
    if owner is not None:
        return owner
    owner = _installed_plugin_owner(full)
    if owner is not None:
        return owner
    parts = full.split(os.sep)
    normalized_parts = [os.path.normcase(part) for part in parts]
    for marker in _ELYX_DIR_MARKERS:
        try:
            index = normalized_parts.index(os.path.normcase(marker))
        except ValueError:
            continue
        if index + 1 < len(parts) and parts[index + 1]:
            return parts[index + 1]
    return None


def plugin_files(plugin_id: str):
    """Пути файлов самого плагина.

    Регистрация идёт до exec_module, поэтому список полон уже во время
    исполнения модуля плагина — а запись в ``plugins`` появляется только
    после него, и по ней «читаю сам себя» на загрузке выглядело бы как
    доступ наружу.
    """
    out = [path for path, owner in _owner_files.items() if owner == plugin_id]
    record = plugins.get(plugin_id)
    path = getattr(record, "path", None) if record is not None else None
    if path:
        out.append(os.path.normcase(os.path.abspath(path)))
    return out


_adopted_code = {}
_ADOPTED_CODE_MAX = 20000


def adopt_code(code, plugin_id: str) -> None:
    pending = [code]
    while pending:
        current = pending.pop()
        if type(current) is not types.CodeType:
            continue
        key = id(current)
        if key in _adopted_code or len(_adopted_code) >= _ADOPTED_CODE_MAX:
            continue
        try:
            ref = weakref.ref(current, lambda _, key=key: _adopted_code.pop(key, None))
        except TypeError:
            continue
        _adopted_code[key] = (ref, plugin_id)
        pending.extend(current.co_consts)


def _adopted_owner(code) -> Optional[str]:
    entry = _adopted_code.get(id(code))
    if entry is None or entry[0]() is not code:
        return None
    return entry[1]


def _owner_of_frame(frame) -> Optional[str]:
    """id плагина, чей файл исполняется в кадре, или None (SDK / чужой код)."""
    path = frame.f_code.co_filename
    if not path or path.startswith("<"):  # <string>, <frozen importlib._bootstrap>
        return _adopted_owner(frame.f_code) if _adopted_code else None
    if path in _path_owner_cache:
        owner = _path_owner_cache[path]
    else:
        try:
            owner = _resolve_owner(path)
        except Exception:
            owner = None
        _cache_path_owner(path, owner)
    if owner is None and _adopted_code:
        return _adopted_owner(frame.f_code)
    return owner


def thread_owner() -> Optional[str]:
    return getattr(_context_state, "thread_owner", None)


@contextlib.contextmanager
def _thread_mark(owner: str):
    previous = getattr(_context_state, "thread_owner", None)
    _context_state.thread_owner = owner
    try:
        with java_runtime_mark(owner):
            yield
    finally:
        _context_state.thread_owner = previous


def _static_dict_value(mapping, name, default=None):
    """Read an exact builtin string key without probing colliding user keys."""
    if type(mapping) is dict:
        try:
            for key, value in dict.items(mapping):
                if type(key) is str and key == name:
                    return value
        except RuntimeError:
            pass
    return default


def _frame_is_machinery(frame) -> bool:
    """Кадр импортной машинерии, нашего враппера или import-шима Elyx."""
    module_name = _static_dict_value(frame.f_globals, "__name__")
    if type(module_name) is str and module_name in _IMPORT_MACHINERY:
        return True
    path = frame.f_code.co_filename
    return bool(path) and (path.startswith("<frozen importlib")
                           or path == _SELF_FILE
                           or path == _ELYX_NAMESPACE_FILE)


def caller_plugin_id() -> Optional[str]:
    """Чей код привёл нас сюда: самый внутренний кадр плагина на стеке.

    Через стек, а не через plugin_context: контекст выставлен только вокруг
    load/unload и диспетчеризации хуков, а колбэки плагина прилетают ещё и из
    Java (OnClickListener, RequestDelegate, настройки) — там контекста нет,
    и проверка молча пропускала бы всё. Кадр плагина на стеке есть всегда,
    когда исполняется его код.
    """
    owner = plugin_frame_owner()
    return owner if owner is not None else current_plugin_id()


def plugin_frame_owner() -> Optional[str]:
    """Только по кадрам, без подстановки plugin_context.

    Для audit-гейта: контекст выставлен на всё время load/unload, а внутри
    загрузки SDK делает свою работу (распаковка Elyx-архива, pip, чтение
    метаданных). С подстановкой контекста эти операции выглядели бы как
    действия плагина и упирались бы в его разрешения ещё до того, как он
    вообще начал исполняться. Кадр плагина на стеке — признак того, что
    действие исходит именно от его кода.
    """
    try:
        frame = sys._getframe(1)
    except Exception:
        frame = None
    barrier = getattr(_context_state, "import_barrier", None)
    depth = 0
    first = None
    others = None
    while frame is not None and depth < _MAX_FRAMES:
        if frame is barrier:
            break
        owner = _owner_of_frame(frame)
        if owner is not None:
            if first is None:
                first = owner
            elif owner != first:
                if others is None:
                    others = []
                if owner not in others:
                    others.append(owner)
        frame = frame.f_back
        depth += 1
    if others is None:
        return first
    return _least_trusted([first] + others)


_RANKED_PERMISSIONS = ("hooks", "native", "files", "network", "messages.send",
                       "messages.read", "settings")


_TRUST_SCORE_TTL = 1.0
_trust_score_cache: Dict[str, tuple] = {}


def invalidate_permission_cache(plugin_id: Optional[str] = None) -> None:
    if plugin_id is None:
        _trust_score_cache.clear()
    else:
        _trust_score_cache.pop(plugin_id, None)


def _trust_score(java, owner: str) -> int:
    now = time.monotonic()
    cached = _trust_score_cache.get(owner)
    if cached is not None and now - cached[1] < _TRUST_SCORE_TTL:
        return cached[0]
    try:
        score = sum(1 for perm in _RANKED_PERMISSIONS if java.hasPermission(owner, perm))
    except Exception:
        return 0
    _trust_score_cache[owner] = (score, now)
    return score


def _least_trusted(owners):
    java = _permissions()
    if java is None:
        return owners[0]
    best = owners[0]
    best_score = None
    for owner in owners:
        score = _trust_score(java, owner)
        if best_score is None or score < best_score:
            best, best_score = owner, score
    return best


def _direct_plugin_caller() -> Optional[str]:
    """Кто вызвал напрямую: ПЕРВЫЙ кадр вне машинерии импорта и нас самих.

    Именно первый, а не любой кадр плагина на стеке. Для импорта: если socket
    тянет наш SDK или библиотека, поставленная плагином (requests тянет
    urllib3), импортирует не плагин, и запрещать нечего — гейтился сам
    `import requests` в коде плагина. Для open(): если файл открывает SDK по
    просьбе плагина, проверка уже стоит в file_utils. Так ни SDK, ни чужие
    плагины не задеваются.
    """
    try:
        frame = sys._getframe(1)
    except Exception:
        return None
    barrier = getattr(_context_state, "import_barrier", None)
    depth = 0
    while frame is not None and depth < _MAX_FRAMES:
        if frame is barrier:
            return None
        if not _frame_is_machinery(frame):
            return _owner_of_frame(frame)
        frame = frame.f_back
        depth += 1
    return None


_PERMISSIONS_UNSET = object()
_permissions_class = _PERMISSIONS_UNSET


def _permissions():
    global _permissions_class
    if _permissions_class is _PERMISSIONS_UNSET:
        try:
            from app.exteraless.plugins import PythonBridge
            _permissions_class = PythonBridge
        except Exception:
            return None
    return _permissions_class


def has_permission(perm: str, plugin_id: Optional[str] = None) -> bool:
    """Тихая проверка. Вне кода плагина и без JVM — True (гейтить нечего)."""
    if unsafe_mode():
        return True
    pid = plugin_id or caller_plugin_id()
    if pid is None:
        return True
    java = _permissions()
    if java is None:
        return True
    try:
        return bool(java.hasPermission(pid, perm))
    except Exception:
        return True


_unsafe_mode: Optional[bool] = None


def set_unsafe_mode(value) -> None:
    global _unsafe_mode
    if plugin_frame_owner() is not None:
        _log_once("plugin|set_unsafe_mode", "refused to switch unsafe mode from plugin code")
        return
    _unsafe_mode = bool(value)


def unsafe_mode() -> bool:
    global _unsafe_mode
    if _unsafe_mode is False:
        return False
    java = _permissions()
    if java is None:
        return False
    try:
        _unsafe_mode = bool(java.isUnsafeMode())
    except Exception:
        return False
    return _unsafe_mode


def require_permission(perm: str, what: str, detail: Optional[str] = None,
                       plugin_id: Optional[str] = None) -> None:
    """Проверка в точке вызова; при отказе — PermissionError с внятным текстом.

    Отказ не роняет плагин: исключение ловит android_utils.safe_call на
    колбэках и _dispatch_hook на хуках, и уходит в лог, как любая другая
    ошибка плагина.

    *what* — короткое имя точки («send_text»), оно уходит в Java-лог и
    дедуплицируется там; *detail* (путь, имя модуля) идёт только в текст
    исключения, иначе множество дедупликации на Java-стороне росло бы
    на каждый новый путь.
    """
    if unsafe_mode():
        return
    pid = plugin_id or caller_plugin_id()
    if pid is None:
        return
    java = _permissions()
    if java is None:
        return
    try:
        allowed = bool(java.checkPermission(pid, perm, what))
    except Exception:
        return  # мост сломан — не мешаем работать
    if allowed:
        return
    where = what if detail is None else f"{what} ({detail})"
    raise PermissionError(
        f"plugin {pid!r} is not allowed to {where}: missing the {perm!r} "
        f"permission. Declare it in __permissions__ and grant it on the "
        f"plugin's screen."
    )


def _log_permission_error(plugin_id: Optional[str], exc: BaseException) -> None:
    _log_once(f"{plugin_id}|{exc}", f"permission denied: {exc}")


# ---- импорт-хук ----

def _gate_for(name: str):
    """(правило, разрешение) для модуля, или (None, None) если не гейтится."""
    parts = name.split(".")
    for i in range(len(parts), 0, -1):
        key = ".".join(parts[:i])
        if key in _IMPORT_RULES:
            return key, _IMPORT_RULES[key]
    return None, None


def _guard_import(name: str, fromlist=()) -> None:
    """Записать в лог интересный импорт плагина. Ничего не запрещает.

    Раньше отсюда летел PermissionError, и это ломало плагины целиком:
    `import requests` стоит в шапке модуля почти у каждого сетевого плагина,
    поэтому плагин без разрешения на сеть не загружался вовсе — не «терял
    сеть», а переставал существовать. У пользователя это выглядело так:
    выключаешь сеть плагину, и его команды перестают отвечать совсем.

    Сам по себе импорт ничего не делает. Запрещать надо действие, и оно
    запрещается в extera_utils/audit_gate.py — событием на уровне C, которое
    не обойти через sys.modules. Здесь остаётся только запись в лог: видно,
    что плагин собирался делать, и это не мешает ему работать в остальном.
    """
    candidates = [name]
    if fromlist:
        candidates.extend(f"{name}.{item}" for item in fromlist
                          if isinstance(item, str) and item != "*")
    for candidate in candidates:
        key, perm = _gate_for(candidate)
        if key is None:
            continue
        pid = _direct_plugin_caller()
        if pid is None:
            return  # импортирует не плагин
        _log_once(f"{pid}|import|{key}",
                  f"plugin {pid!r} imports {key!r}"
                  + ("" if perm is None else f" (needs {perm!r} to use it)"))
        return


class _DebugpyFallbackLoader:
    _is_fallback_shim = True

    def create_module(self, spec):
        return None

    def exec_module(self, module):
        module._exteraless_shim = True
        name = module.__name__
        if name == "debugpy":
            def _unavailable(*args, **kwargs):
                raise RuntimeError("debugpy is not installed")
            module.listen = _unavailable
            module.connect = _unavailable
            module.wait_for_client = _unavailable
            module.breakpoint = lambda *args, **kwargs: None
            module.is_client_connected = lambda: False
        elif name == "debugpy.adapter.sessions":
            module.get = lambda *args, **kwargs: None


class _DebugpyFallbackFinder:
    _PACKAGES = frozenset(("debugpy", "debugpy.adapter"))
    _MODULES = frozenset(("debugpy.adapter.sessions",))
    _LOADER = _DebugpyFallbackLoader()

    def find_spec(self, fullname, path=None, target=None):
        if fullname in self._PACKAGES:
            return importlib.util.spec_from_loader(fullname, self._LOADER, is_package=True)
        if fullname in self._MODULES:
            return importlib.util.spec_from_loader(fullname, self._LOADER, is_package=False)
        return None


class _PermissionFinder:
    """sys.meta_path-финдер: замечает импорт ещё не загруженных модулей.

    Ничего не находит сам (всегда None) и ничего не запрещает — только даёт
    записи в лог для модулей, которые загружаются впервые (враппер
    builtins.__import__ этот случай тоже видит, но не всегда: importlib
    ходит в машинерию напрямую).
    """

    def find_spec(self, fullname, path=None, target=None):
        if fullname.partition(".")[0] in _GATED_ROOTS:
            try:
                _guard_import(fullname)
            except Exception:
                pass  # запись в лог не должна ломать импорт
        if path is None and fullname.isidentifier() and _plugins_dir_cached \
                and fullname not in _JAVA_ROOT_PACKAGES and fullname not in sys.stdlib_module_names:
            elyx_namespace = sys.modules.get("elyx_runtime.namespace")
            get_namespace = getattr(elyx_namespace, "get_namespace", None)
            active = get_namespace(fullname) if get_namespace is not None else None
            if active is not None and active.claims_id:
                return None  # registered Elyx id finder owns this alias
            candidate = os.path.join(_plugins_dir_cached, fullname + ".py")
            if os.path.isfile(candidate):
                spec = importlib.machinery.PathFinder.find_spec(fullname, path, target)
                if spec is not None and _same_file(spec.origin, candidate):
                    if target is not None:
                        # Reload cannot reuse an old module dict for a reviewed source.
                        raise ImportError("reload installed plugins through the manager")
                    spec.loader = _VerifiedNeighbourLoader(fullname, candidate)
                    return spec
        return None


def _ensure_verified_finder():
    if not any(isinstance(finder, _PermissionFinder) for finder in sys.meta_path):
        sys.meta_path.insert(0, _PermissionFinder())


_original_import = None
_original_import_module = None


def _sandboxed_import_module(name, package=None):
    """Обёртка importlib.import_module.

    Отдельно от __import__: import_module идёт в машинерию напрямую, минуя
    builtins.__import__, а для уже загруженного модуля — ещё и минуя meta_path.
    """
    absolute = type(name) is str and not name.startswith(".")
    resolved = name if absolute else None
    checked = None
    if absolute:
        checked = _check_cached_source(name)
    elif package is not None and type(name) is str:
        if type(package) is not str:
            _full_current_elyx_policy()
        resolved = importlib.util.resolve_name(name, package)
        _check_cached_source(resolved)
    if absolute and name in sys.modules and _plain_import(name):
        module = sys.modules[name]
        if module is not None and not getattr(getattr(module, "__spec__", None), "_initializing", False):
            if checked is not None and checked[4] is None:
                _remember_headerless_import(name, module, checked)
            return module
    if absolute:
        _deny_internal_import(name)
        _deny_denied_java_class(name)
    if absolute and name.partition(".")[0] in _GATED_ROOTS:
        try:
            _guard_import(name)
        except Exception:
            pass
    neighbour = _unloaded_neighbour(name) if absolute else None
    if neighbour is not None:
        return _import_as_neighbour(neighbour, _original_import_module, name, package)
    result = _original_import_module(name, package)
    if resolved is not None:
        checked = _check_cached_source(resolved)
        if checked is not None and checked[4] is None:
            _remember_headerless_import(resolved, result, checked)
    return result


_sandboxed_import_module._exteraless_sandbox = True


def _log_neighbour_import_failure(name, exc) -> None:
    """Плагин не смог импортировать соседа: настоящая причина — в лог.

    Плагины каталога ловят такой сбой сами и показывают своё «библиотека не
    установлена», подменяя причину. Без этой записи в логах не остаётся
    ничего: ни имени модуля, ни исключения.
    """
    try:
        pid = _direct_plugin_caller()
        if pid is None:
            return
        root = name.partition(".")[0]
        if root == pid:
            return
        plugins_dir = _plugins_dir_path()
        if not plugins_dir or not os.path.isfile(os.path.join(plugins_dir, root + ".py")):
            return
        _log_once(f"{pid}|neighbour|{root}|{type(exc).__name__}",
                  f"plugin {pid!r}: import {root!r} failed: "
                  f"{type(exc).__name__}: {exc}")
    except Exception:
        pass


def _unloaded_neighbour(name) -> Optional[str]:
    if type(name) is not str:
        return None
    root = name.partition(".")[0]
    if root in sys.modules or root in _JAVA_ROOT_PACKAGES or not root.isidentifier():
        return None
    plugins_dir = _plugins_dir_path()
    if not plugins_dir or not os.path.isfile(os.path.join(plugins_dir, root + ".py")):
        return None
    try:
        caller = _direct_plugin_caller()
    except Exception:
        return None
    if caller in (None, root):
        return None
    return root


def _import_as_neighbour(plugin_id, importer, *args, fromlist=()):
    previous = getattr(_context_state, "import_barrier", None)
    _context_state.import_barrier = sys._getframe()
    try:
        # Do not fall back to unverified PathFinder even if unrelated sandbox
        # setup failed. The verified finder is cheap and independently installed.
        _ensure_verified_finder()
        # CPython manages module lock and initializing/circular imports.
        result = importer(*args)
        checked = _check_cached_source(plugin_id, fromlist)
    finally:
        _context_state.import_barrier = previous
    # The caller frame is visible only after restoring the neighbour barrier.
    if checked is not None and checked[4] is None:
        _remember_headerless_import(plugin_id, result, checked, fromlist)
    return result


_plain_imports = {}
_INTERNAL_PARENTS = frozenset(name.rpartition(".")[0] for name in _INTERNAL_MODULES)


def _plain_import(name) -> bool:
    plain = _plain_imports.get(name)
    if plain is None:
        root = name.partition(".")[0]
        plain = (root != "elyx_runtime" and name not in _INTERNAL_MODULES and name not in _INTERNAL_PARENTS
                 and not _is_denied_java_class(name) and not _is_denied_java_package(name)
                 and root not in _GATED_ROOTS and root not in _JAVA_ROOTS)
        if len(_plain_imports) < 4096:
            _plain_imports[name] = plain
    return plain


def _sandboxed_import(name, globals=None, locals=None, fromlist=(), level=0):
    """Обёртка builtins.__import__.

    Одного meta_path-финдера мало: socket, http и urllib.request к моменту
    старта движка уже лежат в sys.modules, а закэшированный импорт до
    meta_path вообще не доходит. Враппер ловит именно этот случай — для лога.
    """
    checked = None
    if level == 0:
        checked = _check_cached_source(name, fromlist)
    elif globals is not None:
        fields = _exact_dict_snapshot(globals)
        if fields is None:
            _full_current_elyx_policy()
            package = _static_dict_value(globals, "__package__")
        else:
            package = fields.get("__package__")
            if package is not None and type(package) is not str:
                _full_current_elyx_policy()
        if type(package) is str and package and type(name) is str:
            resolved = importlib.util.resolve_name("." * level + name, package)
            _check_cached_source(resolved, fromlist)
        else:
            _check_cached_source(package)
    if level == 0 and type(name) is str and name in sys.modules and _plain_import(name):
        module = sys.modules[name]
        if module is not None and not getattr(getattr(module, "__spec__", None), "_initializing", False):
            if fromlist:
                result = _original_import(name, globals, locals, fromlist, level)
                checked = _check_cached_source(name, fromlist)
                if checked is not None and checked[4] is None:
                    _remember_headerless_import(name, result, checked, fromlist)
                return result
            if "." not in name:
                if checked is not None and checked[4] is None:
                    _remember_headerless_import(name, module, checked)
                return module
    if level == 0:
        _deny_internal_import(name, fromlist)
        _deny_denied_java_class(name, fromlist)
    if level == 0 and type(name) is str and name.partition(".")[0] in _GATED_ROOTS:
        try:
            _guard_import(name, fromlist)
        except Exception:
            pass
    if level != 0 or type(name) is not str \
            or name.partition(".")[0] not in _JAVA_ROOTS:
        neighbour = _unloaded_neighbour(name) if level == 0 else None
        try:
            if neighbour is not None:
                return _import_as_neighbour(neighbour, _original_import,
                                            name, globals, locals, fromlist, level, fromlist=fromlist)
            result = _original_import(name, globals, locals, fromlist, level)
            if level == 0:
                checked = _check_cached_source(name, fromlist)
                if checked is not None and checked[4] is None:
                    _remember_headerless_import(name, result, checked, fromlist)
            return result
        except Exception as exc:
            _log_neighbour_import_failure(name, exc)
            raise
    key = (name, tuple(fromlist)) if fromlist and level == 0 else None
    if key is not None:
        cached = _java_from_imports.get(key)
        if cached is not None:
            return cached
    try:
        module = _original_import(name, globals, locals, fromlist, level)
    except ModuleNotFoundError as exc:
        # Chaquopy отдаёт «No module named 'org'» — корень пакета, а не то, что
        # действительно не нашлось. Настоящий запрос знает только этот кадр.
        if getattr(exc, "_exteraless_java_import", None) is None:
            exc._exteraless_java_import = (name, tuple(fromlist or ()))
        raise
    if key is not None and _cacheable_java_import(module, name, key[1]):
        if len(_java_from_imports) >= _JAVA_FROM_IMPORTS_MAX:
            _java_from_imports.clear()
        _java_from_imports[key] = module
    return module


_sandboxed_import._exteraless_sandbox = True

_java_from_imports = {}
_JAVA_FROM_IMPORTS_MAX = 4096


def _cacheable_java_import(module, name, fromlist) -> bool:
    if getattr(module, "__name__", None) != "<java import hook>":
        return False
    for item in fromlist:
        if not isinstance(item, str) or item == "*":
            return False
        full = f"{name}.{item}"
        if _is_denied_java_class(full) or java_class_permission(full) is not None:
            return False
    return True


# ---- прямой доступ к файлам из кода плагина ----

_original_open = None


def _sandboxed_open(file, mode="r", *args, **kwargs):
    """Обёртка builtins.open.

    Плагины пишут файлы через open(), а не через file_utils, — без этой
    обёртки разрешение "files" закрывало бы только парадный вход. Проверяется
    только прямой вызов из кода плагина: у SDK своя проверка в file_utils.
    """
    checked = None
    try:
        pid = _direct_plugin_caller()
        target = file if isinstance(file, (str, bytes, os.PathLike)) else None
        if pid is not None and target is not None:
            from file_utils import _is_own_path
            decoded = os.fsdecode(target)
            if has_permission(PERM_FILES, pid) or not _is_own_path(pid, decoded):
                require_permission(PERM_FILES, "open a file",
                                   detail=f"{decoded} ({mode})",
                                   plugin_id=pid)
            checked = decoded
    except PermissionError:
        raise
    except Exception:
        pass  # сломанная проверка не должна ломать открытие файлов
    if checked is None:
        return _original_open(file, mode, *args, **kwargs)
    previous = getattr(_context_state, "open_checked", None)
    _context_state.open_checked = checked
    try:
        return _original_open(file, mode, *args, **kwargs)
    finally:
        _context_state.open_checked = previous


_sandboxed_open._exteraless_sandbox = True


#: Функции os, работающие с уже открытым дескриптором или со ссылкой.
#:
#: Событий PEP 578 у них нет вовсе (проверено на CPython 3.12): плагин мог
#: читать чужой дескриптор через os.pread, не имея разрешения files. Своего
#: пути к чужому дескриптору у плагина быть не должно, поэтому правило простое:
#: прямой вызов из кода плагина требует files.
_FD_FUNCTIONS = ("pread", "preadv", "readlink", "dup", "dup2", "fdopen")

_original_fd_functions = {}


def _install_artifact_dirfd_guard() -> None:
    # CPython audit's open event drops dir_fd. Guard both aliases before
    # plugin code can retain the original native function.
    original = os.open
    if getattr(original, "_exteraless_artifact_guard", False):
        return
    import operator
    from . import audit_gate
    def guarded(path, flags, mode=0o777, *, dir_fd=None):
        if dir_fd is not None:
            pid = _direct_plugin_caller() or plugin_frame_owner() or thread_owner()
            if pid is not None:
                path = os.fspath(path)
                flags = operator.index(flags)
                dir_fd = operator.index(dir_fd)
                audit_gate.guard_host_artifact_dirfd_open(path, flags, dir_fd, pid)
        return original(path, flags, mode, dir_fd=dir_fd)
    guarded._exteraless_artifact_guard = True
    os.open = guarded
    native = sys.modules.get("posix")
    if native is not None and getattr(native, "open", None) is original:
        native.open = guarded


def _install_fd_guards() -> None:
    """Обернуть функции os без audit-событий. Идемпотентно, не бросает."""
    try:
        _install_artifact_dirfd_guard()
        for name in _FD_FUNCTIONS:
            original = getattr(os, name, None)
            if original is None or getattr(original, "_exteraless_sandbox", False):
                continue
            _original_fd_functions[name] = original

            def make(func_name, func):
                def guarded(*args, **kwargs):
                    try:
                        pid = _direct_plugin_caller()
                        if pid is not None:
                            require_permission(PERM_FILES, f"call os.{func_name}",
                                               detail=None, plugin_id=pid)
                    except PermissionError:
                        raise
                    except Exception:
                        pass
                    return func(*args, **kwargs)

                guarded._exteraless_sandbox = True
                guarded.__name__ = func_name
                return guarded

            setattr(os, name, make(name, original))
    except Exception as e:
        print(f"[exteraless:plugin_loader] fd guards failed: {e}", file=sys.stderr)


_NEVER_FOR_PLUGINS = (
    ("_posixsubprocess", "fork_exec", "start a subprocess"),
    ("_xxsubinterpreters", "create", "start another interpreter"),
)


def _never_for_plugins(module_name, name, original, what):
    def guarded(*args, **kwargs):
        pid = plugin_frame_owner() or thread_owner()
        if pid is not None and not unsafe_mode():
            log_denial(pid, f"{module_name}.{name}", what)
            raise PermissionError(
                f"plugin {pid!r} cannot {what}: this is never available to "
                f"plugins ({module_name}.{name})")
        return original(*args, **kwargs)

    guarded._exteraless_sandbox = True
    guarded.__name__ = name
    return guarded


def _install_process_guards() -> None:
    for module_name, name, what in _NEVER_FOR_PLUGINS:
        try:
            module = (_original_import_module or importlib.import_module)(module_name)
        except Exception:
            continue
        try:
            original = getattr(module, name, None)
            if original is None or getattr(original, "_exteraless_sandbox", False):
                continue
            guarded = _never_for_plugins(module_name, name, original, what)
            setattr(module, name, guarded)
            if module_name == "_posixsubprocess":
                subprocess = sys.modules.get("subprocess")
                if subprocess is not None and getattr(subprocess, "_fork_exec", None) is original:
                    subprocess._fork_exec = guarded
        except Exception as e:
            print(f"[exteraless:plugin_loader] {module_name}.{name} guard failed: {e}",
                  file=sys.stderr)


def owner_of_object(obj) -> Optional[str]:
    """Владелец функции, метода или класса — по файлу его кода."""
    for candidate in (obj, getattr(obj, "__func__", None), getattr(obj, "run", None)):
        if candidate is None:
            continue
        owner = owner_of_function(candidate)
        if owner is not None:
            return owner
    return None


def _install_thread_marking() -> None:
    """Перенести метку владельца в потоки, которые плагин создаёт сам.

    Проверено на устройстве: без этого плагин, которому запрещена сеть,
    получал java.net.URL из собственного threading.Thread — метка потока там
    не стоит, и Java-гейт пропускал. Патчим Thread.run (он исполняется уже на
    новом потоке), а не start.

    Потоки приложения не задеты: если владельца нет, обёртка сразу зовёт
    оригинал.
    """
    try:
        import threading
        original_run = threading.Thread.run
        if getattr(original_run, "_exteraless_marked", False):
            return

        def run(self):
            owner = None
            try:
                owner = getattr(self, "_exteraless_owner", None)
                if owner is None:
                    owner = owner_of_object(getattr(self, "_target", None))
                if owner is None:
                    owner = owner_of_object(getattr(self, "function", None))
                if owner is None:
                    owner = owner_of_object(type(self))
            except Exception:
                owner = None
            if owner is None:
                return original_run(self)
            with _thread_mark(owner):
                return original_run(self)

        run._exteraless_marked = True
        threading.Thread.run = run

        original_start = threading.Thread.start
        if not getattr(original_start, "_exteraless_marked", False):
            def start(self):
                # Владельца берём в момент запуска, на стеке создателя: у
                # threading.Timer колбэк лежит в .function, а воркеры
                # ThreadPoolExecutor создаются с target из стандартной
                # библиотеки — по объекту потока владелец в обоих случаях
                # не определяется, и поток уходил без метки.
                try:
                    if getattr(self, "_exteraless_owner", None) is None:
                        self._exteraless_owner = plugin_frame_owner()
                except Exception:
                    pass
                return original_start(self)

            start._exteraless_marked = True
            threading.Thread.start = start
    except Exception as e:
        print(f"[exteraless:plugin_loader] thread marking failed: {e}", file=sys.stderr)


def _install_raw_thread_marking() -> None:
    try:
        import _thread
        import threading
        original = _thread.start_new_thread
        if getattr(original, "_exteraless_marked", False):
            return

        def start_new_thread(function, args=(), kwargs=None, *rest):
            owner = None
            try:
                owner = plugin_frame_owner() or owner_of_object(function)
            except Exception:
                owner = None
            target = function
            if owner is not None:
                def target(*a, **k):
                    with _thread_mark(owner):
                        return function(*a, **k)
            if kwargs is None:
                return original(target, args, *rest)
            return original(target, args, kwargs, *rest)

        start_new_thread._exteraless_marked = True
        _thread.start_new_thread = start_new_thread
        if hasattr(_thread, "start_new"):
            _thread.start_new = start_new_thread
        if getattr(threading, "_start_new_thread", None) is original:
            threading._start_new_thread = start_new_thread
    except Exception as e:
        print(f"[exteraless:plugin_loader] raw thread marking failed: {e}", file=sys.stderr)


def java_path_permission(plugin_id, path, write=False):
    if not plugin_id or not path:
        return None
    text = str(path)
    if write:
        try:
            from .audit_gate import _is_runtime_file, _protected_reason
            reason = _protected_reason(plugin_id, text)
            if reason is not None and (reason != "app settings and databases" or _is_runtime_file(text)):
                return PERM_HOOKS
        except Exception:
            pass
    try:
        from file_utils import _is_own_path
        if _is_own_path(plugin_id, text):
            return None
    except Exception:
        pass
    try:
        from .audit_gate import _is_runtime_file
        if _is_runtime_file(text):
            return None
    except Exception:
        pass
    try:
        from .audit_gate import protected_permission
        protected = protected_permission(text)
        if protected is not None:
            return protected
    except Exception:
        pass
    return PERM_FILES


def _mirror_on_native_module(name, original, replacement) -> None:
    try:
        import java
        native = sys.modules.get("java.chaquopy") or getattr(java, "chaquopy", None)
        if native is not None and getattr(native, name, None) is original:
            setattr(native, name, replacement)
    except Exception as e:
        print(f"[exteraless:plugin_loader] native {name} guard failed: {e}",
              file=sys.stderr)


_COLOR_SHIM_CLASSES = (
    "android.graphics.Paint",
    "android.text.TextPaint",
    "android.view.View",
    "android.widget.TextView",
    "android.graphics.Canvas",
)

_COLOR_METHOD_NAMES = frozenset((
    "setColor", "setColorFilter", "setShadowLayer", "drawColor", "drawARGB",
    "setTextColor", "setHintTextColor", "setLinkTextColor", "setHighlightColor",
    "setBackgroundColor",
))

_INT_MIN = -(2 ** 31)
_INT_MAX = 2 ** 32


_jint = None


def _coerce_int_args(args):
    global _jint
    jint = _jint
    if jint is None:
        from java import jint
        _jint = jint
    out = []
    for arg in args:
        if type(arg) is int and _INT_MIN <= arg < _INT_MAX:
            out.append(jint(arg, truncate=True))
        else:
            out.append(arg)
    return out


def _set_class_attr(cls, name, value):
    try:
        type.__setattr__(cls, name, value)
        return
    except Exception:
        setattr(cls, name, value)


def _int_shim(original):
    def shim(self, *args):
        try:
            coerced = _coerce_int_args(args)
        except Exception:
            coerced = args
        try:
            bound = original.__get__(self, type(self))
        except Exception:
            return original(self, *coerced)
        return bound(*coerced)

    shim._exteraless_int_shim = True
    return shim


def _int_over_long_methods(class_name):
    from java import jclass
    signatures = {}
    methods = jclass("java.lang.Class").forName(class_name).getMethods()
    for i in range(len(methods)):
        method = methods[i]
        params = method.getParameterTypes()
        types = tuple(str(params[j].getName()) for j in range(len(params)))
        signatures.setdefault(str(method.getName()), set()).add(types)
    out = []
    for name, sigs in signatures.items():
        wanted = False
        for sig in sigs:
            if "long" in sig:
                twin = tuple("int" if t == "long" else t for t in sig)
                if twin in sigs:
                    wanted = True
                    break
            if "int" in sig and name in _COLOR_METHOD_NAMES:
                wanted = True
                break
        if wanted:
            out.append(name)
    return out


_color_shims_installed = False


def _install_color_int_shims() -> None:
    global _color_shims_installed
    if _color_shims_installed:
        return
    _color_shims_installed = True
    from java import jclass
    for class_name in _COLOR_SHIM_CLASSES:
        try:
            cls = jclass(class_name)
            names = _int_over_long_methods(class_name)
        except Exception as e:
            print(f"[exteraless:plugin_loader] int shim scan failed for {class_name}: {e}",
                  file=sys.stderr)
            continue
        for name in names:
            try:
                original = getattr(cls, name, None)
                if original is None or getattr(original, "_exteraless_int_shim", False):
                    continue
                _set_class_attr(cls, name, _int_shim(original))
                if not getattr(getattr(cls, name, None), "_exteraless_int_shim", False):
                    print(f"[exteraless:plugin_loader] int shim for {class_name}.{name} "
                          f"did not stick", file=sys.stderr)
            except Exception as e:
                print(f"[exteraless:plugin_loader] int shim for {class_name}.{name} "
                      f"failed: {e}", file=sys.stderr)


_DUAL_MEMBER_CLASSES = (
    "org.telegram.ui.Components.UItem",
)

_dual_members_installed = False


def _dual_member_fields(class_name):
    from java import jclass
    klass = jclass("java.lang.Class").forName(class_name)
    method_names = set()
    methods = klass.getMethods()
    for index in range(len(methods)):
        method_names.add(str(methods[index].getName()))
    fields = {}
    public_fields = klass.getFields()
    for index in range(len(public_fields)):
        field = public_fields[index]
        name = str(field.getName())
        if name in method_names and not (int(field.getModifiers()) & 0x8):
            fields[name] = field
    return fields


def _set_dual_field(field, target, value):
    kind = str(field.getType().getName())
    if kind == "boolean":
        field.setBoolean(target, bool(value))
    elif kind == "int":
        field.setInt(target, int(value))
    elif kind == "long":
        field.setLong(target, int(value))
    elif kind == "float":
        field.setFloat(target, float(value))
    elif kind == "double":
        field.setDouble(target, float(value))
    else:
        field.set(target, value)


def _install_dual_member_setters() -> None:
    global _dual_members_installed
    if _dual_members_installed:
        return
    _dual_members_installed = True
    from java import jclass
    for class_name in _DUAL_MEMBER_CLASSES:
        try:
            cls = jclass(class_name)
            fields = _dual_member_fields(class_name)
        except Exception as e:
            print(f"[exteraless:plugin_loader] field setter scan failed for {class_name}: {e}",
                  file=sys.stderr)
            continue
        if not fields:
            continue
        original = cls.__setattr__

        def __setattr__(self, name, value, _fields=fields, _original=original):
            field = _fields.get(name)
            if field is None:
                return _original(self, name, value)
            _set_dual_field(field, self, value)

        try:
            _set_class_attr(cls, "__setattr__", __setattr__)
        except Exception as e:
            print(f"[exteraless:plugin_loader] field setters for {class_name} failed: {e}",
                  file=sys.stderr)


_DUAL_READ_CLASSES = (
    "org.telegram.ui.Stars.StarGiftSheet$PageTransition",
)

_dual_reads_installed = False


class _CallableInt(int):
    def __call__(self, *args):
        return self._method(*args)


class _CallableFloat(float):
    def __call__(self, *args):
        return self._method(*args)


class _CallableStr(str):
    def __call__(self, *args):
        return self._method(*args)


def _get_dual_field(field, target):
    kind = str(field.getType().getName())
    if kind == "boolean":
        return field.getBoolean(target)
    if kind in ("int", "short", "byte"):
        return field.getInt(target)
    if kind == "long":
        return field.getLong(target)
    if kind in ("float", "double"):
        return field.getDouble(target)
    if kind == "char":
        return str(field.getChar(target))
    return field.get(target)


class _DualMember:
    def __init__(self, name, field, method):
        self.name = name
        self.field = field
        self.method = method

    def __get__(self, obj, owner=None):
        if obj is None:
            return self.method
        value = _get_dual_field(self.field, obj)
        bound = self.method.__get__(obj, owner)
        if isinstance(value, bool):
            value = int(value)
        if isinstance(value, int):
            wrapped = _CallableInt(value)
        elif isinstance(value, float):
            wrapped = _CallableFloat(value)
        elif isinstance(value, str):
            wrapped = _CallableStr(value)
        else:
            return value
        wrapped._method = bound
        return wrapped

    def __set__(self, obj, value):
        _set_dual_field(self.field, obj, value)


def _install_dual_member_reads() -> None:
    global _dual_reads_installed
    if _dual_reads_installed:
        return
    _dual_reads_installed = True
    from java import jclass
    for class_name in _DUAL_READ_CLASSES:
        try:
            cls = jclass(class_name)
            fields = _dual_member_fields(class_name)
            for name, field in fields.items():
                field.setAccessible(True)
                method = getattr(cls, name)
                _set_class_attr(cls, name, _DualMember(name, field, method))
        except Exception as e:
            print(f"[exteraless:plugin_loader] dual member reads failed for {class_name}: {e}",
                  file=sys.stderr)


_NO_GETTER = object()


def _getter_candidates(name):
    head = name[:1].upper() + name[1:]
    return "get" + head, "is" + head


def _is_python_method(value) -> bool:
    if isinstance(value, types.FunctionType):
        return True
    return isinstance(value, types.MethodType) and isinstance(value.__func__, types.FunctionType)


_TYPE_ATTRS = frozenset(dir(type))
_NOT_FOUND = object()


def _bind_class_value(value, obj, owner):
    getter = getattr(type(value), "__get__", None)
    return value if getter is None else getter(value, obj, owner)


class _AbsentJavaMember:
    __slots__ = ("name",)

    def __init__(self, name):
        self.name = name

    def __get__(self, obj, owner=None):
        if owner is None:
            owner = type(obj)
        for klass in owner.__mro__:
            value = klass.__dict__.get(self.name, _NOT_FOUND)
            if value is not _NOT_FOUND and not isinstance(value, _AbsentJavaMember):
                return _bind_class_value(value, obj, owner)
        if obj is not None:
            raise AttributeError(f"'{owner.__name__}' object has no attribute '{self.name}'",
                                 name=self.name, obj=obj)
        for klass in type(owner).__mro__:
            value = klass.__dict__.get(self.name, _NOT_FOUND)
            if value is not _NOT_FOUND:
                return _bind_class_value(value, owner, type(owner))
        raise AttributeError(f"type object '{owner.__name__}' has no attribute '{self.name}'",
                             name=self.name, obj=owner)


def _note_absent_java_member(cls, name):
    if name[:2] == "__" or name.startswith("_chaquopy") or name in _TYPE_ATTRS:
        return
    try:
        if isinstance(cls.__dict__.get(name), _AbsentJavaMember):
            return
        for klass in cls.__mro__:
            value = klass.__dict__.get(name, _NOT_FOUND)
            if value is not _NOT_FOUND and not isinstance(value, _AbsentJavaMember):
                return
        type.__setattr__(cls, name, _AbsentJavaMember(name))
    except Exception:
        pass


def _java_getter_value(obj, name):
    lookup = type(obj).__getattribute__
    for candidate in _getter_candidates(name):
        try:
            method = lookup(obj, candidate)
        except AttributeError:
            _note_absent_java_member(type(obj), candidate)
            continue
        if _is_python_method(method):
            continue
        try:
            return method()
        except TypeError:
            pass
        try:
            return getattr(type(obj), candidate)()
        except (AttributeError, TypeError):
            continue
    return _NO_GETTER


def _java_getattr(original):
    def __getattr__(self, name):
        if original is not None:
            try:
                return original(self, name)
            except AttributeError:
                pass
        _note_absent_java_member(type(self), name)
        if name[:1].isalpha() and _direct_plugin_caller() is not None:
            value = _java_getter_value(self, name)
            if value is not _NO_GETTER:
                return value
        return type(self).__getattribute__(self, name)

    return __getattr__


def _java_setattr(original):
    def __setattr__(self, name, value):
        original(self, name, value)
        try:
            if name in object.__getattribute__(self, "__dict__"):
                _note_absent_java_member(type(self), name)
        except Exception:
            pass

    return __setattr__


_java_getters_installed = False


def _install_java_getters() -> None:
    global _java_getters_installed
    if _java_getters_installed:
        return
    _java_getters_installed = True
    try:
        from java import jclass
        root = jclass("java.lang.Object")
        original = getattr(root, "__getattr__", None)
        _set_class_attr(root, "__getattr__", _java_getattr(original))
    except Exception as e:
        print(f"[exteraless:plugin_loader] java getters failed: {e}", file=sys.stderr)
        return
    try:
        proxy = jclass("com.chaquo.python.PyProxy")
        _set_class_attr(proxy, "__setattr__", _java_setattr(root.__setattr__))
    except Exception as e:
        print(f"[exteraless:plugin_loader] proxy attribute cache failed: {e}", file=sys.stderr)


def _install_jclass_guard() -> None:
    """Обернуть java.jclass проверкой разрешений. Идемпотентно, не бросает.

    Плагины берут Java-классы по имени двумя способами: наш find_class и
    java.jclass напрямую (94 плагина каталога). Второй мимо SDK, поэтому
    оборачиваем сам jclass.
    """
    try:
        import java
        original = getattr(java, "jclass", None)
        if original is None or getattr(original, "_exteraless_guard", False):
            return

        from .class_aliases import resolve, adapt

        def jclass(name, *args, **kwargs):
            if type(name) is str and plain_java_class(name):
                return original(name, *args, **kwargs)
            requested = name
            try:
                name = resolve(name)
            except Exception:
                pass
            try:
                if isinstance(name, str) and not guard_java_class(name):
                    needed = java_class_permission(name)
                    if isinstance(needed, tuple):
                        needed = " или ".join(needed)
                    raise ClassNotFoundError(
                        f"{name} — плагину не выдано разрешение {needed}"
                        if needed else name)
            except ClassNotFoundError:
                raise
            except Exception:
                pass  # сломанная проверка не должна ломать доступ к Java
            found = original(name, *args, **kwargs)
            try:
                return adapt(requested, found)
            except Exception:
                return found

        jclass._exteraless_guard = True
        java.jclass = jclass
        _mirror_on_native_module("jclass", original, jclass)
    except Exception as e:
        print(f"[exteraless:plugin_loader] jclass guard failed: {e}", file=sys.stderr)


_PROXY_DEFAULTS = {
    "void": None,
    "boolean": False,
    "byte": 0,
    "short": 0,
    "int": 0,
    "long": 0,
    "float": 0.0,
    "double": 0.0,
    "char": "\0",
}


_proxy_defaults_cache = {}


def _proxy_return_defaults(interfaces):
    try:
        key = tuple(interfaces)
        cached = _proxy_defaults_cache.get(key)
    except TypeError:
        key = None
        cached = None
    if cached is not None:
        return cached
    defaults = _proxy_return_defaults_uncached(interfaces)
    if key is not None:
        _proxy_defaults_cache[key] = defaults
    return defaults


def _proxy_return_defaults_uncached(interfaces):
    defaults = {}
    for interface in interfaces:
        try:
            methods = interface.getClass().getMethods()
        except Exception:
            continue
        for index in range(len(methods)):
            try:
                method = methods[index]
                name = str(method.getName())
                if name in defaults:
                    continue
                defaults[name] = _PROXY_DEFAULTS.get(
                    str(method.getReturnType().getName()))
            except Exception:
                continue
    return defaults


def _proxy_callback_generation_current(plugin_id, created_epoch):
    if plugin_id is None or _runtime_host_sdk():
        return True
    try:
        bridge = _runtime_bridge()
        return created_epoch is not None and bridge is not None and bool(
            bridge.isPluginCallbackGenerationCurrent(plugin_id, created_epoch))
    except Exception:
        return False


def _proxy_callback_allowed(plugin_id, created_epoch):
    if plugin_id is None or _runtime_host_sdk():
        return True
    # Synchronous own-plugin cleanup remains permitted while ordinary
    # listeners are fenced. A different owner's teardown is not authority.
    teardown = getattr(_context_state, "teardown_imports", None)
    if teardown is not None and teardown[0] == plugin_id:
        return True
    lifecycle = sys.modules.get("extera_utils.lifecycle")
    cleanup = getattr(lifecycle, "_cleanup_scope", None)
    if cleanup is not None and getattr(cleanup.get(), "plugin_id", None) == plugin_id:
        return True
    return _proxy_callback_generation_current(plugin_id, created_epoch)


def _proxy_code_from_factory(fn, factory, path):
    code = getattr(fn, "__code__", None)
    root = getattr(factory, "__code__", None)
    if code is None or root is None or getattr(fn, "__globals__", None) is not getattr(factory, "__globals__", None):
        return False
    if os.path.normcase(os.path.abspath(root.co_filename)) != os.path.normcase(path):
        return False
    pending = [root]
    while pending:
        candidate = pending.pop()
        if candidate is code:
            return True
        pending.extend(item for item in candidate.co_consts if type(item) is types.CodeType)
    return False


def _trusted_dex_builder_forwarder(fn):
    # The SDK's synchronous DexMaker adapter already handles its errors,
    # deliberately rethrowing to ClassProxyFactory's generation boundary.
    # A generic void-callback guard would swallow denial/failure and let Java
    # publish a dex class with its declared builder silently omitted.
    classes = sys.modules.get("extera_utils.classes")
    return (getattr(getattr(fn, "__code__", None), "co_name", None) == "apply"
            and classes is not None and _proxy_code_from_factory(
                fn, getattr(classes, "_class_build_hook", None),
                os.path.join(_SRC_DIR, "extera_utils", "classes.py")))


def _shared_proxy_forwarder(fn):
    """Recognize exact reusable SDK forwarding code, never a caller marker.

    The known SDK factories already supply the real callback per instance
    (or per gen2 method). Verify code object identity against those factories'
    actual nested code constants, not a plugin's claimed name/module/file.
    """
    if _proxy_code_from_factory(fn, globals().get("_callable_interface_proxy"), _SELF_FILE):
        return True
    # Alert's pre-dismiss listener is host bookkeeping only: it releases
    # Java/Python strong references, never invokes the plugin's user listener.
    # It must still run after the dialog's owning plugin is disabled.
    alert = sys.modules.get("ui.alert")
    if _proxy_code_from_factory(fn, getattr(getattr(alert, "AlertDialogBuilder", None),
                                           "_install_pre_dismiss_listener", None),
                                os.path.join(_SRC_DIR, "ui", "alert.py")):
        return True
    for module_name, relative, names in (
        ("android_utils", "android_utils.py", ("_listener_class", "_click_forwarder",
                                                "_long_click_forwarder", "OnSeekBarChangeListener")),
        ("elyx_runtime.facade", os.path.join("elyx_runtime", "facade.py"), ("gen", "gen2")),
    ):
        module = sys.modules.get(module_name)
        path = os.path.join(_SRC_DIR, relative)
        if module is not None and any(_proxy_code_from_factory(fn, getattr(module, name, None), path) for name in names):
            return True
    return False


def _bind_proxy_callback(fn, default=None, invoke=None, fail_loud=False):
    """Bind the actual callback owner/generation, not its shared Java class.

    An optional SDK invocation adapter receives the original callback, so
    existing safe-call error handling, owner attribution and callback fields
    keep working. Existing managed cleanup continuations retain their own
    explicit lifetime authority; ordinary callbacks cannot revive after OFF.
    """
    import functools

    def call(*args, **kwargs):
        if invoke is not None:
            return invoke(fn, *args, **kwargs)
        return fn(*args, **kwargs)

    if not callable(fn) or _runtime_host_sdk():
        return call if invoke is not None else fn

    lifecycle = sys.modules.get("extera_utils.lifecycle")
    managed_type = getattr(lifecycle, "ManagedCallback", None)
    managed = managed_type is not None and isinstance(fn, managed_type)
    scope = fn.scope if managed else None
    if scope is None and lifecycle is not None:
        try:
            scope = lifecycle.capture_scope(fn)
        except Exception:
            pass
    plugin_id = (getattr(scope, "plugin_id", None) or owner_of_object(fn)
                 or _adopted_owner(getattr(fn, "__code__", None)) or caller_plugin_id())
    if plugin_id is None:
        return call if invoke is not None else fn
    created_epoch = _runtime_dispatch_epoch()

    @functools.wraps(fn, updated=())
    def admitted(*args, **kwargs):
        # Do not copy ManagedCallback.__dict__: its mutable fn/cancellation
        # fields may release plugin resources when the original scope closes.
        if fail_loud:
            # Synchronous DexMaker generation must never turn a stale or
            # cancelled per-instance callable into void success.
            if (managed and (fn.cancelled or fn.fn is None)
                    or not _proxy_callback_generation_current(plugin_id, created_epoch)):
                raise PermissionError("plugin class builder was disabled or retired")
        else:
            if managed and fn.cancelled:
                return default
            if not (managed and fn.allow_stopped) and not _proxy_callback_allowed(plugin_id, created_epoch):
                return default
        with _thread_mark(plugin_id):
            result = call(*args, **kwargs)
        if fail_loud and ((managed and fn.cancelled)
                          or not _proxy_callback_generation_current(plugin_id, created_epoch)):
            raise PermissionError("plugin class builder was disabled or retired")
        return result

    return admitted


def _guard_proxy_method(fn, default, owner, fail_loud=False):
    # Capture direct plugin-authored class methods before unloading erases
    # ownership. Reusable SDK forwarding classes remain owner-neutral and
    # admit their actual per-instance callback instead.
    if _trusted_dex_builder_forwarder(fn):
        return fn  # exact SDK synchronous adapter, not an ordinary event listener
    import functools
    plugin_id = None if _shared_proxy_forwarder(fn) else (
        owner_of_function(fn) or _adopted_owner(getattr(fn, "__code__", None)) or caller_plugin_id())
    if plugin_id is not None:
        created_epoch = _runtime_dispatch_epoch()
        original = fn

        @functools.wraps(original)
        def admitted(*args, **kwargs):
            allowed = (_proxy_callback_generation_current(plugin_id, created_epoch) if fail_loud
                       else _proxy_callback_allowed(plugin_id, created_epoch))
            if not allowed:
                if fail_loud:
                    raise PermissionError("plugin class builder was disabled or retired")
                return default
            result = original(*args, **kwargs)
            if fail_loud and not _proxy_callback_generation_current(plugin_id, created_epoch):
                raise PermissionError("plugin class builder was disabled or retired")
            return result

        fn = admitted
    if fail_loud:
        # DexMakerHook.apply is a synchronous generation operation, not a
        # void UI event. Returning a default on denial/exception would allow
        # Java to publish an incomplete class. Its generator catches errors.
        if plugin_id is not None:
            fn._exteraless_guarded = True
        return fn
    try:
        from java.chaquopy import GuardedMethod
    except Exception:
        GuardedMethod = None
    if GuardedMethod is not None:
        name = getattr(fn, "__name__", "?")

        def on_error(e):
            if isinstance(e, PermissionError):
                print(f"[exteraless:plugin_loader] {owner}.{name} denied: {e}",
                      file=sys.stderr)
                return
            import traceback
            print(f"[exteraless:plugin_loader] {owner}.{name} "
                  f"raised into Java:\n{traceback.format_exc()}", file=sys.stderr)

        return GuardedMethod(fn, default, on_error)

    @functools.wraps(fn)
    def guarded(*args, **kwargs):
        try:
            return fn(*args, **kwargs)
        except PermissionError as e:
            print(f"[exteraless:plugin_loader] {owner}.{fn.__name__} denied: {e}",
                  file=sys.stderr)
            return default
        except Exception:
            import traceback
            print(f"[exteraless:plugin_loader] {owner}.{fn.__name__} "
                  f"raised into Java:\n{traceback.format_exc()}", file=sys.stderr)
            return default

    guarded._exteraless_guarded = True
    return guarded


def _has_dex_builder_interface(interfaces):
    # The Object-root guard can see a synthetic proxy base rather than the
    # actual reflected interface as an immediate base. Follow class ancestry
    # to the real Java interface, not a Python method named "apply".
    pending = list(interfaces)
    seen = set()
    while pending:
        interface = pending.pop()
        if id(interface) in seen:
            continue
        seen.add(id(interface))
        try:
            pending.extend(interface.__bases__)
            if "_chaquopy_j_klass" not in vars(interface):
                continue
            klass = interface.getClass()
            if klass.isInterface() and str(klass.getName()) == "app.exteraless.plugins.utils.ClassProxyFactory$DexMakerHook":
                return True
        except Exception:
            continue
    return False


def _guard_proxy_subclass(cls, defaults, dex_builder=False):
    for name, value in list(vars(cls).items()):
        if name.startswith("__") or not callable(value):
            continue
        if defaults and name not in defaults:
            continue
        if getattr(value, "_exteraless_guarded", False):
            continue
        if isinstance(value, (staticmethod, classmethod, type)):
            continue
        try:
            type.__setattr__(cls, name, _guard_proxy_method(
                value, defaults.get(name), cls.__name__, fail_loud=dex_builder and name == "apply"))
        except Exception:
            continue


def _proxy_interfaces(cls):
    interfaces = []
    for base in cls.__bases__:
        try:
            if "_chaquopy_j_klass" not in vars(base):
                continue
            klass = base.getClass()
            if not klass.isInterface() or str(klass.getName()).startswith("com.chaquo.python."):
                continue
        except Exception:
            continue
        interfaces.append(base)
    return interfaces


_proxy_class_type = None


def _guard_new_proxy_class(cls) -> None:
    global _proxy_class_type
    if _proxy_class_type is None:
        try:
            from java.chaquopy import ProxyClass
        except Exception:
            return
        _proxy_class_type = ProxyClass
    if not isinstance(cls, _proxy_class_type):
        return
    interfaces = _proxy_interfaces(cls)
    _guard_proxy_subclass(cls, _proxy_return_defaults(interfaces), _has_dex_builder_interface(cls.__bases__))


def _install_proxy_class_guard() -> None:
    try:
        from java import jclass
        root = jclass("java.lang.Object")
        if getattr(getattr(vars(root).get("__init_subclass__"), "__func__", None), "_exteraless_guard", False):
            return

        def __init_subclass__(cls, **kwargs):
            try:
                _guard_new_proxy_class(cls)
            except Exception as e:
                print(f"[exteraless:plugin_loader] proxy class guard skipped: {e}",
                      file=sys.stderr)

        __init_subclass__._exteraless_guard = True
        _set_class_attr(root, "__init_subclass__", classmethod(__init_subclass__))
    except Exception as e:
        print(f"[exteraless:plugin_loader] proxy class guard failed: {e}", file=sys.stderr)


def _install_dynamic_proxy_guard() -> None:
    try:
        import java
        original = getattr(java, "dynamic_proxy", None)
        if original is None or getattr(original, "_exteraless_guard", False):
            return

        def dynamic_proxy(*interfaces, **kwargs):
            base = original(*interfaces, **kwargs)
            try:
                defaults = _proxy_return_defaults(interfaces)

                dex_builder = _has_dex_builder_interface(interfaces)

                def __init_subclass__(cls, **subclass_kwargs):
                    _guard_proxy_subclass(cls, defaults, dex_builder)

                base.__init_subclass__ = classmethod(__init_subclass__)
            except Exception as e:
                print(f"[exteraless:plugin_loader] proxy guard skipped: {e}",
                      file=sys.stderr)
            return base

        dynamic_proxy._exteraless_guard = True
        java.dynamic_proxy = dynamic_proxy
        _mirror_on_native_module("dynamic_proxy", original, dynamic_proxy)
    except Exception as e:
        print(f"[exteraless:plugin_loader] dynamic_proxy guard failed: {e}",
              file=sys.stderr)


_CALLABLE_INTERFACE_PROXIES = {}

_OBJECT_METHOD_NAMES = {"equals", "hashCode", "toString"}


def _functional_method_name(interface):
    try:
        klass = interface.getClass()
        if not klass.isInterface():
            return None
        methods = klass.getMethods()
    except Exception:
        return None
    names = set()
    for index in range(len(methods)):
        try:
            method = methods[index]
            if int(method.getModifiers()) & 0x400:
                names.add(str(method.getName()))
        except Exception:
            continue
    names -= _OBJECT_METHOD_NAMES
    return next(iter(names)) if len(names) == 1 else None


_FUNCTIONAL_NAMES = {}
_NO_FUNCTIONAL_NAME = object()


def _callable_interface_proxy(interface, fn):
    try:
        name = _FUNCTIONAL_NAMES.get(interface)
    except TypeError:
        name = None
    if name is None:
        name = _functional_method_name(interface)
        try:
            _FUNCTIONAL_NAMES[interface] = _NO_FUNCTIONAL_NAME if name is None else name
        except TypeError:
            pass
    if name is None or name is _NO_FUNCTIONAL_NAME:
        return None
    key = (interface, name)
    proxy_class = _CALLABLE_INTERFACE_PROXIES.get(key)
    if proxy_class is None:
        import java
        import types

        def forward(self, *args):
            return self._exteraless_admitted_callable(*args)

        forward.__name__ = name
        proxy_class = types.new_class(
            "Callable" + str(getattr(interface, "__name__", "Interface")),
            (java.dynamic_proxy(interface),),
            exec_body=lambda namespace: namespace.update({name: forward}))
        _CALLABLE_INTERFACE_PROXIES[key] = proxy_class
    proxy = proxy_class()
    proxy._exteraless_callable = fn
    proxy._exteraless_admitted_callable = _bind_proxy_callback(
        fn, _proxy_return_defaults((interface,)).get(name),
        fail_loud=name == "apply" and _has_dex_builder_interface((interface,)))
    return proxy


def _owned_callable(fn):
    try:
        from . import lifecycle
        return lifecycle.owned(fn)
    except Exception:
        return fn


def _interface_call_fallback(cls, fn):
    if isinstance(fn, type) or not callable(fn) or hasattr(fn, "getClass"):
        return None
    try:
        return _callable_interface_proxy(cls, fn)
    except Exception:
        return None


def _install_interface_call_shim() -> None:
    try:
        from java.chaquopy import set_call_fallback
    except Exception:
        set_call_fallback = None
    if set_call_fallback is not None:
        set_call_fallback(_interface_call_fallback)
        return
    try:
        from java.chaquopy import JavaClass
        original = JavaClass.__call__
        if getattr(original, "_exteraless_guard", False):
            return

        def __call__(cls, *args, **kwargs):
            try:
                return original(cls, *args, **kwargs)
            except TypeError:
                fn = args[0] if len(args) == 1 and not kwargs else None
                if fn is None or isinstance(fn, type) or not callable(fn) \
                        or hasattr(fn, "getClass"):
                    raise
                try:
                    proxy = _callable_interface_proxy(cls, fn)
                except Exception:
                    proxy = None
                if proxy is None:
                    raise
                return proxy

        __call__._exteraless_guard = True
        JavaClass.__call__ = __call__
    except Exception as e:
        print(f"[exteraless:plugin_loader] interface call shim failed: {e}",
              file=sys.stderr)


def _unload_classes_fallback(*targets):
    return []


def _unload_class_loader_fallback(loader):
    loader_class = engine_java_class("java.lang.ClassLoader")
    if loader_class is None or not isinstance(loader, loader_class):
        raise TypeError(f"{loader!r} object is not a java.lang.ClassLoader")
    python_class = engine_java_class("com.chaquo.python.Python")
    if python_class is not None and loader.equals(python_class.getClass().getClassLoader()):
        raise ValueError("Cannot unload the main ClassLoader")
    return []


_JAVA_CLASS_LOADER_API = (
    ("unload_classes", _unload_classes_fallback),
    ("unload_class_loader", _unload_class_loader_fallback),
)


def _install_java_class_loader_api() -> None:
    try:
        import java
    except Exception:
        return
    native = sys.modules.get("java.chaquopy") or getattr(java, "chaquopy", None)
    for name, fallback in _JAVA_CLASS_LOADER_API:
        if getattr(java, name, None) is None:
            setattr(java, name, getattr(native, name, None) or fallback)


_LOG_LEVELS = {10: "D", 20: "I", 30: "W", 40: "E", 50: "F"}


def _forward_log(level: str, text: str) -> None:
    java = _permissions()
    if java is None or not text:
        return
    try:
        owner = caller_plugin_id()
    except Exception:
        owner = None
    try:
        java.logStream(owner, level, text)
    except Exception:
        pass


class _PluginLogStream:
    def __init__(self, target, level: str):
        self._target = target
        self._level = level
        self._local = threading.local()

    def write(self, text):
        result = self._target.write(text) if self._target is not None else len(text)
        try:
            self._capture(text)
        except Exception:
            pass
        return result

    def _capture(self, text) -> None:
        if not isinstance(text, str) or getattr(self._local, "busy", False):
            return
        buffer = getattr(self._local, "buffer", "") + text
        if "\n" in buffer:
            head, _, buffer = buffer.rpartition("\n")
        elif len(buffer) > 8192:
            head, buffer = buffer, ""
        else:
            self._local.buffer = buffer
            return
        self._local.buffer = buffer
        self._local.busy = True
        try:
            _forward_log(self._level, head)
        finally:
            self._local.busy = False

    def flush(self):
        if self._target is not None:
            self._target.flush()

    def __getattr__(self, name):
        return getattr(self._target, name)


class _PluginLogHandler(logging.Handler):
    def emit(self, record):
        try:
            text = self.format(record)
        except Exception:
            return
        _forward_log(_LOG_LEVELS.get(record.levelno, "I"), text)


def _install_log_capture() -> None:
    if not isinstance(sys.stdout, _PluginLogStream):
        sys.stdout = _PluginLogStream(sys.stdout, "I")
    if not isinstance(sys.stderr, _PluginLogStream):
        sys.stderr = _PluginLogStream(sys.stderr, "W")
    root = logging.getLogger()
    if not any(isinstance(handler, _PluginLogHandler) for handler in root.handlers):
        handler = _PluginLogHandler()
        handler.setFormatter(logging.Formatter("%(name)s: %(message)s"))
        root.addHandler(handler)


def _install_sandbox() -> None:
    """Поставить финдер и врапперы импорта/open. Идемпотентно, не бросает."""
    global _original_import, _original_import_module, _original_open
    try:
        _ensure_verified_finder()
        import builtins
        if _original_import is None:
            # Ровно один раз: если кто-то встанет поверх нас позже, повторный
            # захват сделал бы _original_import ссылкой на обёртку над нами —
            # то есть бесконечную рекурсию на первом же импорте.
            _original_import = builtins.__import__
            builtins.__import__ = _sandboxed_import
        if _original_import_module is None:
            import importlib as _importlib
            _original_import_module = _importlib.import_module
            _importlib.import_module = _sandboxed_import_module
        if _original_open is None:
            _original_open = builtins.open
            builtins.open = _sandboxed_open
        _install_fd_guards()
        _install_process_guards()
        # Audit hook (PEP 578) — принуждение уровня действия. Врапперы выше
        # остаются: они дают внятный текст ошибки в точке импорта, а гейт
        # ловит то, что мимо них проходит (sys.modules, importlib изнутри C).
        from . import audit_gate
        audit_gate.install(sys.modules[__name__])
        _install_thread_marking()
        _install_raw_thread_marking()
        _install_jclass_guard()
        _install_reflection_gate()
        _install_color_int_shims()
        _install_dual_member_setters()
        _install_dual_member_reads()
        _install_java_getters()
        _install_log_capture()
        _install_dynamic_proxy_guard()
        _install_proxy_class_guard()
        _install_interface_call_shim()
        _install_java_class_loader_api()
        from . import class_aliases
        class_aliases.install_import_hook()
        _ensure_verified_finder()
        if not any(isinstance(finder, _DebugpyFallbackFinder) for finder in sys.meta_path):
            sys.meta_path.append(_DebugpyFallbackFinder())
    except Exception as e:
        print(f"[exteraless:plugin_loader] sandbox install failed: {e}",
              file=sys.stderr)


# Loading / unloading

#: Верхние пакеты, которые импортом достаёт Chaquopy, а не питон.
_JAVA_ROOTS = ("java", "javax", "org", "com", "android", "androidx", "dalvik", "kotlin")


def _failing_line(exc: BaseException) -> Optional[str]:
    """Последний кадр из файла плагина: «путь:строка: исходный код»."""
    import traceback
    frames = traceback.extract_tb(exc.__traceback__)
    if not frames:
        return None
    frame = frames[-1]
    for candidate in reversed(frames):
        if candidate.filename and not candidate.filename.startswith("<") \
                and not candidate.filename.endswith(".pxi") \
                and "extera_utils" not in candidate.filename \
                and "chaquopy" not in candidate.filename \
                and "importlib" not in candidate.filename:
            frame = candidate
            break
    name = os.path.basename(frame.filename or "?")
    line = (frame.line or "").strip()
    return f"{name}:{frame.lineno}" + (f": {line}" if line else "")


def _missing_java_classes(exc: BaseException) -> List[str]:
    """Какие именно классы не достались из запрошенного пакета.

    Имя запроса приходит из `_sandboxed_import`: сам ModuleNotFoundError знает
    только корень («org»), а плагину нужно увидеть полное имя класса —
    в форке половина классов эталона называется иначе или отсутствует.
    """
    requested = getattr(exc, "_exteraless_java_import", None)
    if not requested:
        return []
    module, fromlist = requested
    try:
        import java
    except Exception:
        return []
    candidates = [f"{module}.{item}" for item in fromlist if item and item != "*"]
    if not candidates:
        candidates = [module]
    missing = []
    for candidate in candidates:
        try:
            if java.jclass(candidate) is None:
                missing.append(candidate)
        except Exception:
            missing.append(candidate)
    return missing


def _gated_java_import(exc: BaseException) -> Optional[str]:
    requested = getattr(exc, "_exteraless_java_import", None)
    if not requested:
        return None
    module, fromlist = requested
    candidates = [f"{module}.{item}" for item in fromlist if item and item != "*"] or [module]
    for candidate in candidates:
        try:
            from .class_aliases import resolve
            name = resolve(candidate)
        except Exception:
            name = candidate
        perm = java_class_permission(name)
        if perm is None:
            continue
        wanted = perm if isinstance(perm, tuple) else (perm,)
        return (f"class {name} refused: missing the "
                + " or ".join(f"'{single}'" for single in wanted) + " permission")
    return None


def _java_import_hint(exc: BaseException) -> Optional[str]:
    """Настоящая причина отказа импорта java-пакета.

    Сообщение питона тут врёт: на `from org.telegram... import X` Chaquopy
    сначала пробует обычный импорт, ловит ModuleNotFoundError и только потом
    идёт за Java-классом. Не достался класс — наружу уходит исходная
    питоновская ошибка «No module named 'org'», в которой не видно ни имени
    класса, ни причины. Здесь причина добывается пробой.
    """
    if not isinstance(exc, ModuleNotFoundError):
        return None
    root = (getattr(exc, "name", "") or "").partition(".")[0]
    if root not in _JAVA_ROOTS:
        return None
    gated = _gated_java_import(exc)
    if gated:
        return gated
    try:
        import java
    except Exception as e:
        return f"java bridge unavailable: {type(e).__name__}: {e}"
    probe = "org.telegram.messenger.ApplicationLoader"
    try:
        resolved = java.jclass(probe)
    except Exception as e:
        return f"Java classes are unreachable ({probe} -> {type(e).__name__}: {e})"
    if resolved is None:
        return f"Java classes are gated for this plugin ({probe} -> None)"
    missing = _missing_java_classes(exc)
    if missing:
        return "no such Java class: " + ", ".join(missing)
    import builtins
    hook = getattr(builtins.__import__, "__qualname__", "?")
    return (f"Java resolves ({probe} ok), so {root!r} lacks a specific class; "
            f"__import__ = {hook}")


def _error_report(exc: BaseException, summary: str) -> str:
    """Полный отчёт для кнопки «копировать»: он уедет в чужой чат, не в наш лог."""
    import platform
    import traceback
    lines = [summary, "", "traceback:"]
    lines.extend(traceback.format_exception(type(exc), exc, exc.__traceback__))
    lines.append("")
    lines.append(f"python: {platform.python_version()}")
    try:
        import java
        lines.append(f"android sdk: {java.jclass('android.os.Build$VERSION').SDK_INT}")
        build = java.jclass("org.telegram.messenger.BuildVars")
        lines.append(f"app: {build.BUILD_VERSION_STRING}")
    except Exception as e:
        lines.append(f"java bridge: {type(e).__name__}: {e}")
    return "\n".join(line.rstrip() for line in lines)


def _error_json(exc: BaseException) -> str:
    import traceback
    traceback.print_exception(type(exc), exc, exc.__traceback__, file=sys.stderr)
    parts = [f"{type(exc).__name__}: {exc}"]
    where = _failing_line(exc)
    if where:
        parts.append(where)
    hint = _java_import_hint(exc)
    if hint:
        parts.append(hint)
    summary = "\n".join(parts)
    # Иначе провал загрузки виден только в диалоге у пользователя, а по чужому
    # скриншоту не понять, какой класс не нашёлся.
    _log("plugin load failed: " + summary.replace("\n", " | "))
    try:
        debug = _error_report(exc, summary)
    except Exception:
        debug = summary
    return json.dumps({"ok": False, "error": summary, "debug": debug,
                       "has_settings": False}, ensure_ascii=False)


def _overrides(cls, name: str) -> bool:
    """True if *cls* provides its own implementation of a BasePlugin method."""
    return getattr(cls, name, None) is not getattr(BasePlugin, name, None)


_HANDLED_HOOKS = (
    ("app_event", "on_app_event"),
    ("pre_request", "pre_request_hook"),
    ("post_request", "post_request_hook"),
    ("update", "on_update_hook"),
    ("updates", "on_updates_hook"),
    ("send_message", "on_send_message_hook"),
)


def _handled_hooks(cls) -> dict:
    out = {}
    for key, method in _HANDLED_HOOKS:
        try:
            out[key] = bool(_overrides(cls, method))
        except Exception:
            out[key] = True
    return out


# Metadata is verified without importing a plugin and without invoking Python
# back from the Java bridge. It never trusts a path/mtime metadata cache.
_source_records = {}  # module name -> (module, path, plugin id, digest, metadata)
# Per exact importing module generation, never a global plugin-ID allowlist.
# Weak refs avoid keeping old modules alive after a reload or failed import.
_headerless_imports = {}  # id(importer) -> (weakref, owner, is_helper, {name: (weakref, path, digest)})
_TEARDOWN_MODULE_UNAVAILABLE = object()


def _import_caller_frame():
    frame = sys._getframe(1)
    barrier = getattr(_context_state, "import_barrier", None)
    for _ in range(_MAX_FRAMES):
        if frame is None or frame is barrier:
            return None
        if not _frame_is_machinery(frame):
            return frame
        frame = frame.f_back
    return None


def _verified_importer(frame, owner):
    """Resolve an actual caller's globals to its current verified module."""
    if frame is None or owner is None:
        return None
    name = _module_name_for(owner)
    source = _source_records.get(name)
    if source is not None:
        module = source[0]
        if source[2] == owner and sys.modules.get(name) is module and _exact_module_dict(module) is frame.f_globals:
            return module, source[4] is None
    # Elyx code may also explicitly import a global headerless neighbour.
    # Its actual finder-owned module, not merely a claimed ID, is the importer.
    spec = _static_dict_value(frame.f_globals, "__spec__")
    fields = _exact_dict_snapshot(vars(spec)) if type(spec) is importlib.machinery.ModuleSpec else None
    name = fields.get("name") if fields is not None else None
    module = sys.modules.get(name) if type(name) is str else None
    if module is None or _exact_module_dict(module) is not frame.f_globals:
        return None
    host = sys.modules.get("elyx_runtime.namespace")
    getter = _static_dict_value(vars(host), "get_namespace") if type(host) is types.ModuleType else None
    namespace = getter(owner) if getter is not None else None
    if namespace is None:
        return None
    if namespace.loaded_module(name) is not module:
        # A verified Elyx loader can import a headerless helper during its
        # own top-level body, before it records successful initialization.
        initializing = fields.get("_initializing", False)
        actual_loader = fields.get("loader")
        wrapping_type = _static_dict_value(vars(host), "_WrappingLoader")
        if (type(initializing) is not bool or not initializing or type(actual_loader) is not wrapping_type
                or _static_dict_value(vars(actual_loader), "_namespace") is not namespace):
            return None
    prefix = namespace.prefix
    owns_alias = _static_dict_value(vars(host), "owns_cached_alias")
    if name == prefix or name.startswith(prefix + ".") or (owns_alias is not None and owns_alias(namespace, name)):
        return module, False
    return None


def _remember_headerless_import(name, module, checked, fromlist=()):
    """Record only an actual, successful verified import of this exact helper."""
    if getattr(_context_state, "teardown_imports", None) is not None:
        return
    try:
        if (_source_records.get(name) is not checked or checked[0] is not module
                or checked[4] is not None or sys.modules.get(name) is not module):
            return
        # A circular import can successfully bind the exact authorized module
        # before its body finishes. Record that actual edge now; the teardown
        # snapshot still requires the same module to be fully initialized.
        # __import__ may return a module before IMPORT_FROM raises for a
        # missing attribute. Do not grant a teardown edge for that case.
        values = _exact_dict_snapshot(_exact_module_dict(module))
        if values is None:
            return
        if fromlist is None:
            fromlist = ()
        if type(fromlist) is not tuple and type(fromlist) is not list:
            return
        for item in fromlist:
            if type(item) is not str:
                return
            keys = values.get("__all__", ()) if item == "*" else (item,)
            if (type(keys) is not list and type(keys) is not tuple) or any(type(key) is not str or key not in values for key in keys):
                return
        frame = _import_caller_frame()
        owner = _owner_of_frame(frame) if frame is not None else None
        verified = _verified_importer(frame, owner)
        if verified is None:
            return
        importer, is_helper = verified
        # The edge belongs only to the exact direct importing generation, not
        # to whichever plugin's lifecycle/thread context invoked its callable.
        # Ordinary cross-plugin calls can legitimately initialize a dependency;
        # teardown cannot record anything and checks its actual active owner.
        if importer is module:
            return
        key = id(importer)
        entry = _headerless_imports.get(key)
        if entry is None or entry[0]() is not importer:
            def forget(ref, key=key):
                current = _headerless_imports.get(key)
                if current is not None and current[0] is ref:
                    _headerless_imports.pop(key, None)
            entry = (weakref.ref(importer, forget), owner, is_helper, {})
            _headerless_imports[key] = entry
        entry[3][name] = (weakref.ref(module), checked[1], checked[3])
    except Exception:
        # This ledger only grants a later cache exception. Malformed metadata
        # must neither grant it nor change the normal import outcome.
        return


def _add_recorded_headerless_imports(allowed, importers):
    # Follow only actual verified edges, including intrinsic helper-to-helper
    # imports. Never execute, inspect source or add a merely preloaded module.
    pending = list(importers)
    visited = set()
    while pending:
        importer = pending.pop()
        key = id(importer)
        if key in visited:
            continue
        visited.add(key)
        entry = _headerless_imports.get(key)
        if entry is None or entry[0]() is not importer:
            continue
        for name, (reference, path, digest) in tuple(entry[3].items()):
            source = _source_records.get(name)
            module = reference()
            if (source is not None and source[0] is module and source[1] == path and source[3] == digest
                    and source[4] is None and sys.modules.get(name) is module and _fully_initialized(module)):
                allowed[name] = module
                pending.append(module)
            else:
                # Even if the source registry was already cleared, this exact
                # formerly managed name must not fall through to a substituted
                # ordinary cached object during teardown.
                allowed.setdefault(name, _TEARDOWN_MODULE_UNAVAILABLE)


def _forget_headerless_importer(module):
    entry = _headerless_imports.get(id(module))
    if entry is not None and entry[0]() is module:
        _headerless_imports.pop(id(module), None)


def _forget_teardown_importers(plugin_id, record, allowed):
    # Shared helper ledgers live with their weak module refs; the unloaded
    # managed generation must not lend its previously imported helpers again.
    for module in (record.module, *allowed.values()):
        entry = _headerless_imports.get(id(module))
        if entry is not None and entry[0]() is module and entry[1] == plugin_id and not entry[2]:
            _forget_headerless_importer(module)


def _source_policy_bridge():
    bridge = engine_java_class("app.exteraless.plugins.PythonBridge")
    if bridge is None and (sys.platform == "android" or hasattr(sys, "getandroidapilevel")):
        raise ImportError("plugin execution policy bridge unavailable")
    return bridge


def _assert_execution_policy(path, plugin_id, digest, meta, lifecycle):
    # Teardown is not permission to execute more managed code. A narrowly
    # scoped cached-module exception is checked before this policy, never at
    # the finder/loader or fresh source execution boundary.
    if getattr(_context_state, "teardown_imports", None) is not None:
        raise ImportError("cannot import new or foreign plugin code during teardown")
    if meta is not None and meta.get("id") != plugin_id:
        raise ImportError("plugin identity does not match the installed file")
    bridge = _source_policy_bridge()
    if bridge is None:
        return False  # standalone host SDK tests do not have an Android application
    trial = getattr(_context_state, "replacement_trial", None)
    token = trial[1] if trial is not None and trial[0] == plugin_id else None
    error = bridge.checkExecutionPolicy(plugin_id, path, digest, meta is not None,
                                        bool(lifecycle), None if meta is None else meta.get("app_version"),
                                        None if meta is None else meta.get("sdk_version"),
                                        False if meta is None else bool(meta.get("beta")),
                                        json.dumps(meta.get("requires", {})) if meta else "{}", token)
    if error is not None:
        raise ImportError(str(error))
    return bool(meta is not None and bridge.requiresExactAppReview(meta.get("app_version"), meta.get("sdk_version")))


def _assert_namespace_policy(path, plugin_id, digest, meta, lifecycle=False):
    previous = getattr(_context_state, "import_barrier", None)
    _context_state.import_barrier = sys._getframe()
    try:
        return _assert_execution_policy(path, plugin_id, digest, meta, lifecycle)
    finally:
        _context_state.import_barrier = previous


def _full_current_elyx_policy():
    """Unusual relative import arguments must not execute a lookup before
    an actual Elyx caller's full policy. Normal builtin arguments stay fast."""
    owner = _direct_plugin_caller()
    if owner is None:
        owner = current_plugin_id()
    if type(owner) is not str:
        return
    runtime = sys.modules.get("elyx_runtime.loader")
    states = _static_dict_value(vars(runtime), "_states", {}) if type(runtime) is types.ModuleType else {}
    state = _static_dict_value(states, owner)
    if state is not None:
        _assert_namespace_policy(state.archive_path, owner, state.digest, state.metainfo)


def _source_snapshot(path, plugin_id, lifecycle=False):
    with open(path, "rb") as handle:
        source = handle.read(MAX_SOURCE_BYTES + 1)
    if len(source) > MAX_SOURCE_BYTES:
        raise ImportError("plugin source exceeds size limit")
    meta, roots = source_policy(source, path, allow_headerless=not lifecycle)
    digest = hashlib.sha256(source).hexdigest()
    _assert_execution_policy(path, plugin_id, digest, meta, lifecycle)
    return source, digest, meta, roots


def _exact_dict_snapshot(mapping):
    """Copy only exact builtin string keys, with no arbitrary lookup."""
    if type(mapping) is not dict:
        return None
    result = {}
    try:
        for key, value in dict.items(mapping):
            if type(key) is not str:
                return None
            result[key] = value
    except RuntimeError:
        return None
    return result


def _exact_module_dict(module):
    module_type = type(module)
    if module_type is not types.ModuleType:
        namespace = sys.modules.get("elyx_runtime.namespace")
        if type(namespace) is not types.ModuleType or module_type is not _static_dict_value(vars(namespace), "_DataModule"):
            return None
    # Calling ModuleType.__getattribute__ can still dispatch a subclass
    # property. Its actual builtin member descriptor does not.
    return vars(types.ModuleType)["__dict__"].__get__(module, types.ModuleType)


def _fully_initialized(module):
    values = _exact_dict_snapshot(_exact_module_dict(module))
    if values is None:
        return False
    spec = values.get("__spec__")
    if spec is None:
        return True
    if type(spec) is not importlib.machinery.ModuleSpec:
        return False
    fields = _exact_dict_snapshot(vars(spec))
    if fields is None:
        return False
    initializing = fields.get("_initializing", False)
    return type(initializing) is bool and not initializing


def _cached_teardown_modules(plugin_id, record):
    """Only exact module objects already authorized when this record ran."""
    allowed = {}
    if getattr(record, "_elyx", False):
        namespace_module = sys.modules.get("elyx_runtime.namespace")
        getter = getattr(namespace_module, "get_namespace", None)
        owned = getattr(namespace_module, "cached_owned_modules", None)
        namespace = getter(plugin_id) if getter is not None else None
        if namespace is not None and owned is not None:
            allowed.update(owned(namespace))
    else:
        name = record.module_name or _module_name_for(plugin_id)
        source = _source_records.get(name)
        if (source is not None and source[0] is record.module and source[2] == plugin_id
                and sys.modules.get(name) is record.module and _fully_initialized(record.module)):
            allowed[name] = record.module
        elif record.module is not None:
            allowed[name] = _TEARDOWN_MODULE_UNAVAILABLE
    _add_recorded_headerless_imports(allowed, (module for module in allowed.values() if module is not _TEARDOWN_MODULE_UNAVAILABLE))
    return allowed


@contextlib.contextmanager
def _teardown_import_scope(plugin_id, allowed):
    previous = getattr(_context_state, "teardown_imports", None)
    _context_state.teardown_imports = (plugin_id, allowed)
    try:
        yield
    finally:
        _context_state.teardown_imports = previous


def _teardown_cached_import(name, fromlist=()):
    scope = getattr(_context_state, "teardown_imports", None)
    if scope is None or type(name) is not str:
        return False
    plugin_id, allowed = scope
    if fromlist is None:
        fromlist = ()
    fromlist_type = type(fromlist)
    if (fromlist_type is not tuple and fromlist_type is not list) or any(type(item) is not str for item in fromlist):
        raise ImportError("invalid teardown import")
    current = current_plugin_id()
    if type(current) is not str or current != plugin_id:
        # Explicitly deny cached children of the synthetic global parent too;
        # its ordinary import path does not identify a single owning plugin.
        if name in allowed or (name == "ElyxPlugins" and fromlist):
            raise ImportError("cannot borrow another plugin's teardown cache")
        return False
    module = allowed.get(name)
    if module is _TEARDOWN_MODULE_UNAVAILABLE:
        raise ImportError("previously imported teardown module is no longer available")
    if module is not None or (name == "ElyxPlugins" and fromlist):
        # A foreign managed callable invoked under the owner's TLS context is
        # still foreign. An exact previously authorized headerless helper may
        # import another recorded helper while performing its owner's cleanup.
        frame = _import_caller_frame()
        caller = _owner_of_frame(frame) if frame is not None else None
        if caller is not None and (type(caller) is not str or caller != plugin_id):
            try:
                verified = _verified_importer(frame, caller)
            except Exception:
                verified = None
            if verified is None or not verified[1] or not any(item is verified[0] for item in allowed.values()):
                raise ImportError("cannot borrow another plugin's teardown cache")
    if module is None and name == "ElyxPlugins" and fromlist:
        # Synthetic global parent isn't owned by one plugin. Permit only its
        # already-cached own child, not another namespace or wildcard.
        if any(item != plugin_id for item in fromlist):
            raise ImportError("cannot import foreign plugin code during teardown")
        child = allowed.get(name + "." + plugin_id)
        if child is None or sys.modules.get(name + "." + plugin_id) is not child:
            raise ImportError("cannot import new plugin code during teardown")
        return True
    if module is None:
        return False
    if sys.modules.get(name) is not module or not _fully_initialized(module):
        raise ImportError("cached teardown module is no longer available")
    values = _exact_dict_snapshot(_exact_module_dict(module))
    if values is None:
        raise ImportError("cannot import dynamic metadata during teardown")
    requested = []
    for item in fromlist:
        if item == "*":
            exports = values.get("__all__", ())
            exports_type = type(exports)
            if (exports_type is not list and exports_type is not tuple) or not all(type(key) is str for key in exports):
                raise ImportError("cannot import dynamic exports during teardown")
            requested.extend(exports)
        else:
            requested.append(item)
    for item in requested:
        if type(item) is not str:
            raise ImportError("invalid teardown import")
        if item in values:
            continue  # already-loaded attribute; no new module resolution
        child_name = name + "." + item
        child = allowed.get(child_name)
        if child is None or sys.modules.get(child_name) is not child or not _fully_initialized(child):
            raise ImportError("cannot import new plugin code during teardown")
    return True


def _synthetic_metadata_field(item, value, namespace_module):
    # Elyx ids may begin with "_" (or resemble dunder names). Only the exact
    # standard synthetic metadata with its expected builtin shape is exempt.
    if item in ("__name__", "__package__", "__file__", "__cached__", "__doc__"):
        return value is None or type(value) is str
    if item == "__spec__":
        return type(value) is importlib.machinery.ModuleSpec
    if item == "__loader__":
        empty_loader = _static_dict_value(vars(namespace_module), "_EmptyPackageLoader") if type(namespace_module) is types.ModuleType else None
        return type(value) is empty_loader
    if item in ("__path__", "__all__"):
        return (type(value) is tuple or type(value) is list) and all(type(key) is str for key in value)
    return False


def _synthetic_requested(values, fromlist):
    if "*" not in fromlist:
        return tuple(fromlist)
    # Wildcard can export cached attributes even without sys.modules entries.
    # Respect Python's actual explicit __all__ / public-key semantics, not an
    # unrelated blanket allowlist of every installed namespace.
    if "__all__" in values:
        exports = values["__all__"]
        exports_type = type(exports)
        if (exports_type is not tuple and exports_type is not list) or any(type(item) is not str or item == "*" for item in exports):
            raise ImportError("cannot import dynamic Elyx namespace exports")
    else:
        exports = tuple(key for key in values if not key.startswith("_"))
    return tuple(dict.fromkeys(tuple(exports) + tuple(item for item in fromlist if item != "*")))


def _check_cached_source(name, fromlist=()):
    if type(name) is not str:
        return
    if _teardown_cached_import(name, fromlist):
        return
    fromlist_type = type(fromlist)
    if name == "ElyxPlugins" and fromlist is not None and fromlist_type is not tuple and fromlist_type is not list:
        raise ImportError("invalid Elyx namespace import")
    if name == "ElyxPlugins" and (fromlist_type is tuple or fromlist_type is list) and fromlist:
        # The synthetic global parent is not one plugin's cached module.
        # Its existing child attributes must not bypass the owning namespace
        # on from ElyxPlugins import id (or wildcard). Keep the full gate.
        if any(type(item) is not str for item in fromlist):
            raise ImportError("invalid Elyx namespace import")
        elyx_loader = sys.modules.get("elyx_runtime.loader")
        namespace_module = sys.modules.get("elyx_runtime.namespace")
        states_map = _static_dict_value(vars(elyx_loader), "_states", {}) if type(elyx_loader) is types.ModuleType else {}
        namespaces_map = _static_dict_value(vars(namespace_module), "_namespaces", {}) if type(namespace_module) is types.ModuleType else {}
        states = _exact_dict_snapshot(states_map)
        namespaces = _exact_dict_snapshot(namespaces_map)
        if states is None or namespaces is None:
            raise ImportError("invalid Elyx namespace registry")
        parent = sys.modules.get(name)
        if parent is not None and type(parent) is not types.ModuleType:
            raise ImportError("invalid Elyx namespace parent")
        values = _exact_dict_snapshot(_exact_module_dict(parent)) if parent is not None else {}
        if values is None:
            raise ImportError("invalid Elyx namespace parent metadata")
        requested = _synthetic_requested(values, fromlist)
        for item in requested:
            state = states.get(item)
            if state is None:
                if item in values and not _synthetic_metadata_field(item, values[item], namespace_module):
                    raise ImportError("cached Elyx namespace is no longer registered")
                continue
            if namespaces.get(item) is not state.namespace:
                raise ImportError("cached Elyx namespace is no longer registered")
            _assert_namespace_policy(state.archive_path, item, state.digest, state.metainfo)
            # Full source verification may release the GIL: re-read exact
            # static bindings and ensure the runtime still owns this module.
            # A legitimate module subclass is loaded but not cache-eligible.
            current_states = _exact_dict_snapshot(states_map)
            current_namespaces = _exact_dict_snapshot(namespaces_map)
            current_values = _exact_dict_snapshot(_exact_module_dict(parent)) if parent is not None else {}
            if (current_states is None or current_namespaces is None or current_values is None
                    or sys.modules.get("elyx_runtime.loader") is not elyx_loader
                    or sys.modules.get("elyx_runtime.namespace") is not namespace_module
                    or _static_dict_value(vars(elyx_loader), "_states") is not states_map
                    or _static_dict_value(vars(namespace_module), "_namespaces") is not namespaces_map
                    or current_states.get(item) is not state or current_namespaces.get(item) is not state.namespace
                    or sys.modules.get(name) is not parent):
                raise ImportError("Elyx namespace changed during import")
            if item in current_values:
                module = state.namespace.loaded_module(state.namespace.prefix)
                if module is None or current_values[item] is not module:
                    raise ImportError("cached Elyx parent binding was replaced")
        # No wildcard export or earlier named binding may change while a
        # later namespace's full policy check is running.
        final_values = _exact_dict_snapshot(_exact_module_dict(parent)) if parent is not None else {}
        final_states = _exact_dict_snapshot(states_map)
        final_namespaces = _exact_dict_snapshot(namespaces_map)
        if (final_values is None or final_states is None or final_namespaces is None
                or sys.modules.get(name) is not parent
                or sys.modules.get("elyx_runtime.loader") is not elyx_loader
                or sys.modules.get("elyx_runtime.namespace") is not namespace_module
                or _synthetic_requested(final_values, fromlist) != requested):
            raise ImportError("Elyx namespace exports changed during import")
        for item in requested:
            state = states.get(item)
            if final_states.get(item) is not state:
                raise ImportError("Elyx namespace changed during import")
            if state is None:
                if item in final_values and not _synthetic_metadata_field(item, final_values[item], namespace_module):
                    raise ImportError("cached Elyx namespace is no longer registered")
            elif final_namespaces.get(item) is not state.namespace:
                raise ImportError("cached Elyx namespace is no longer registered")
            elif item in final_values:
                module = state.namespace.loaded_module(state.namespace.prefix)
                if module is None or final_values[item] is not module:
                    raise ImportError("cached Elyx parent binding was replaced")
        return
    root = name.partition(".")[0]
    record = _source_records.get(root)
    if record is None:
        explicit_namespace = root == "ElyxPlugins" and "." in name
        namespace_id = name.split(".", 2)[1] if explicit_namespace else root
        elyx_loader = sys.modules.get("elyx_runtime.loader")
        elyx_state = getattr(elyx_loader, "_states", {}).get(namespace_id)
        namespace_module = sys.modules.get("elyx_runtime.namespace")
        owns_alias = getattr(namespace_module, "owns_cached_alias", None)
        claimed_alias = elyx_state is not None and owns_alias is not None \
            and (elyx_state.namespace.has_recorded_alias(name) or owns_alias(elyx_state.namespace, name))
        if elyx_state is not None and (explicit_namespace or claimed_alias):
            if elyx_state.namespace.try_cached_import(name, fromlist):
                return
            previous = getattr(_context_state, "import_barrier", None)
            _context_state.import_barrier = sys._getframe()
            try:
                _assert_execution_policy(elyx_state.archive_path, namespace_id,
                                         elyx_state.digest, elyx_state.metainfo, False)
            finally:
                _context_state.import_barrier = previous
            return
        # A registered namespace may be in its initial/teardown boundary
        # before/after the outer runtime state exists. Resolve from the host
        # registry, not a possibly hostile cached module's __spec__ getter.
        registry = _static_dict_value(vars(namespace_module), "_namespaces", {}) if type(namespace_module) is types.ModuleType else {}
        registered = _static_dict_value(registry, namespace_id)
        if registered is not None and (explicit_namespace or registered.has_recorded_alias(name)
                                       or (owns_alias is not None and owns_alias(registered, name))):
            registered.require_execution()
            return
        if explicit_namespace and (sys.modules.get(name) is not None
                or sys.modules.get("ElyxPlugins." + namespace_id) is not None):
            raise ImportError("Elyx plugin namespace is no longer registered")
        if root not in _JAVA_ROOT_PACKAGES and root in sys.modules and _plugins_dir_cached:
            existing_path = getattr(sys.modules[root], "__file__", None)
            if existing_path and _same_file(existing_path, os.path.join(_plugins_dir_cached, root + ".py")):
                # During _load_unlocked, another thread can see the module before
                # exec_module installs its record. Do not return it here; the
                # normal importer sees _initializing and acquires the module lock.
                if not getattr(getattr(sys.modules[root], "__spec__", None), "_initializing", False):
                    raise ImportError("unverified installed module; reload through the plugin manager")
        return
    module, path, plugin_id, digest, meta = record
    if sys.modules.get(root) is not module:
        if getattr(_context_state, "teardown_imports", None) is not None:
            raise ImportError("managed module changed before teardown")
        _forget_headerless_importer(module)
        _source_records.pop(root, None)
        return
    # The importer's private file restrictions must not apply to the engine's
    # policy check. The barrier applies only while checking, not to caller code.
    previous = getattr(_context_state, "import_barrier", None)
    _context_state.import_barrier = sys._getframe()
    try:
        _assert_execution_policy(path, plugin_id, digest, meta, False)
    finally:
        _context_state.import_barrier = previous
    return record  # exact authorization, consumed only by successful import paths


def _preload_neighbour_plugins(path: str, plugin_id: str, visiting: Optional[set] = None,
                               snapshot=None) -> None:
    plugins_dir = _plugins_dir_path()
    if not plugins_dir:
        return
    if snapshot is None:
        snapshot = _source_snapshot(path, plugin_id)
    roots = snapshot[3]
    visiting = set() if visiting is None else visiting
    visiting.add(plugin_id)
    for root in roots:
        if root in visiting or root in sys.modules or _module_name_for(root) != root:
            continue
        neighbour = os.path.join(plugins_dir, root + ".py")
        if not os.path.isfile(neighbour):
            continue
        try:
            candidate = _source_snapshot(neighbour, root)
            _preload_neighbour_plugins(neighbour, root, visiting, candidate)
            _import_module(neighbour, root, snapshot=candidate)
        except Exception as e:
            _log(f"cannot preload {root} for {plugin_id}: {type(e).__name__}: {e}")


_TL_CONTAINERS = (
    "update", "stories", "account", "chatlists", "stars", "bots", "phone", "payments",
    "stats", "forum", "fragment", "iv", "aicompose", "communities", "ephemeral", "keyboard",
)
_TL_REFERENCE = re.compile(r"TLRPC\.(TL_\w+)")
_TL_MISSING = set()


def _attach_moved_tl_classes(path: str, verified_source=None) -> None:
    try:
        if verified_source is None:
            with open(path, "rb") as source:
                verified_source = source.read()
        names = set(_TL_REFERENCE.findall(verified_source.decode("utf-8", errors="ignore")))
    except Exception:
        return
    if not names:
        return
    try:
        from java import jclass
        tlrpc = jclass("org.telegram.tgnet.TLRPC")
    except Exception:
        return
    for name in names:
        if name in _TL_MISSING:
            continue
        try:
            getattr(tlrpc, name)
            continue
        except Exception:
            pass
        for container in _TL_CONTAINERS:
            try:
                moved = jclass(f"org.telegram.tgnet.tl.TL_{container}${name}")
            except Exception:
                continue
            try:
                _set_class_attr(tlrpc, name, moved)
            except Exception:
                pass
            break
        else:
            _TL_MISSING.add(name)


def _execute_verified_source(module, module_name, path, plugin_id, snapshot, lifecycle=False):
    source, digest, meta, _ = snapshot
    try:
        _assert_execution_policy(path, plugin_id, digest, meta, lifecycle)
    except BaseException:
        sys.modules.pop(module_name, None)
        raise
    _register_owner(path, plugin_id)
    _source_records[module_name] = (module, path, plugin_id, digest, meta)
    before = set(sys.modules)
    try:
        # Compile those exact bytes, not a stale timestamp .pyc. Compilation
        # and the plugin's own module body can take time; recheck on both
        # sides of execution so a changed mode/approval cannot leave it cached.
        code = compile(source, path, "exec", dont_inherit=True)
        _assert_execution_policy(path, plugin_id, digest, meta, lifecycle)
        with plugin_context(plugin_id):
            exec(code, module.__dict__)
        _assert_execution_policy(path, plugin_id, digest, meta, lifecycle)
    except BaseException:
        _forget_headerless_importer(module)
        sys.modules.pop(module_name, None)
        _source_records.pop(module_name, None)
        _drop_orphaned_modules(before)
        _forget_owner(path)
        raise


class _VerifiedNeighbourLoader(importlib.machinery.SourceFileLoader):
    def __init__(self, name, path, plugin_id=None, snapshot=None, lifecycle=False):
        super().__init__(name, path)
        self.plugin_id = plugin_id or name
        self.snapshot = snapshot
        self.lifecycle = lifecycle

    def exec_module(self, module):
        previous = getattr(_context_state, "import_barrier", None)
        previous_thread_owner = getattr(_context_state, "thread_owner", None)
        _context_state.import_barrier = sys._getframe()
        _context_state.thread_owner = None
        try:
            snapshot = self.snapshot or _source_snapshot(self.path, self.plugin_id, self.lifecycle)
            _attach_moved_tl_classes(self.path, snapshot[0])
            _execute_verified_source(module, self.name, self.path, self.plugin_id, snapshot,
                                     lifecycle=self.lifecycle)
        finally:
            _context_state.import_barrier = previous
            _context_state.thread_owner = previous_thread_owner


def _import_module(path: str, plugin_id: str, snapshot=None, lifecycle=False):
    _ensure_plugins_dir_on_path()
    if snapshot is None:
        snapshot = _source_snapshot(path, plugin_id, lifecycle)
    module_name = _module_name_for(plugin_id)
    # Manager/preload paths need an explicit file/suffix, but must share the
    # same module lock and _initializing semantics as ordinary CPython imports.
    bootstrap = importlib._bootstrap
    with bootstrap._ModuleLockManager(module_name):
        _assert_execution_policy(path, plugin_id, snapshot[1], snapshot[2], lifecycle)
        existing = sys.modules.get(module_name)
        if existing is not None and _same_file(getattr(existing, "__file__", None), path):
            record = _source_records.get(module_name)
            if record is None or record[0] is not existing or record[3] != snapshot[1]:
                raise ImportError("installed library changed; restart or reload it before importing")
            _register_owner(path, plugin_id)
            return existing, module_name
        loader = _VerifiedNeighbourLoader(module_name, path, plugin_id, snapshot, lifecycle)
        spec = importlib.util.spec_from_file_location(module_name, path, loader=loader)
        if spec is None or spec.loader is None:
            raise ImportError(f"cannot create a module spec for {path!r}")
        return bootstrap._load_unlocked(spec), module_name


def _drop_orphaned_modules(before) -> None:
    for name in list(sys.modules):
        if name in before or "." not in name:
            continue
        parent = name.rpartition(".")[0]
        while parent:
            if parent not in sys.modules:
                sys.modules.pop(name, None)
                break
            parent = parent.rpartition(".")[0]


def _class_owner(obj) -> Optional[str]:
    source = sys.modules.get(getattr(obj, "__module__", "") or "")
    path = getattr(source, "__file__", None)
    if not path:
        return None
    try:
        return _resolve_owner(path)
    except Exception:
        return None


def _find_plugin_class(module, path: str, plugin_id: Optional[str] = None):
    fallback = None
    for obj in vars(module).values():
        if not isinstance(obj, type) or not issubclass(obj, BasePlugin) or obj is BasePlugin:
            continue
        if obj.__module__ == module.__name__:
            return obj
        if fallback is None:
            owner = _class_owner(obj)
            if owner is None or owner == plugin_id:
                fallback = obj
    if fallback is not None:
        return fallback
    raise RuntimeError(f"no BasePlugin subclass defined in {path!r}")


def begin_pip_preserve_lease(token: str) -> bool:
    if caller_plugin_id() is not None or thread_owner() is not None or pip_controller is None:
        return False
    return pip_controller.begin_preserve_lease(token)


def end_pip_preserve_lease(token: str) -> bool:
    if caller_plugin_id() is not None or thread_owner() is not None or pip_controller is None:
        return False
    return pip_controller.end_preserve_lease(token)


def snapshot_pip_references(plugin_id: str) -> str:
    if caller_plugin_id() is not None or thread_owner() is not None or pip_controller is None:
        raise RuntimeError("pip replacement snapshot unavailable")
    return json.dumps(pip_controller.snapshot_plugin_refs(plugin_id))


def restore_pip_references(plugin_id: str, snapshot_json: str) -> None:
    if caller_plugin_id() is not None or thread_owner() is not None or pip_controller is None:
        raise RuntimeError("pip replacement recovery unavailable")
    previous = getattr(_context_state, "engine_write", False)
    _context_state.engine_write = True
    try:
        pip_controller.reconcile_plugin_refs(plugin_id, json.loads(snapshot_json))
    finally:
        _context_state.engine_write = previous


def pip_mutation_blocked() -> bool:
    if getattr(_context_state, "preserve_pip", False):
        return True
    if _runtime_host_sdk():
        return False
    try:
        bridge = _runtime_bridge()
        return bridge is None or bool(bridge.isPipMutationBlocked())
    except Exception:
        return True


def _ensure_requirements(plugin_id: str, requirements) -> None:
    """Поставить зависимости плагина и убедиться, что они импортируются."""
    if pip_mutation_blocked():
        raise RuntimeError("plugin dependency data is unavailable; this trial cannot mutate pip references")
    if pip_controller is None:
        raise RuntimeError(
            "механизм зависимостей недоступен, поставить "
            + ", ".join(str(r) for r in requirements)
            + " нечем" + (f": {_pip_import_error}" if _pip_import_error else ""))
    previous = getattr(_context_state, "engine_write", False)
    _context_state.engine_write = True
    try:
        pip_controller.ensure_requirements(plugin_id, requirements)
    except Exception as e:
        raise RuntimeError(f"не удалось поставить зависимости плагина: {e}")
    finally:
        _context_state.engine_write = previous

    import importlib.util
    for raw in requirements:
        name = re.split(r"[\s\[<>=!~;]", str(raw).strip(), 1)[0]
        if not name:
            continue
        if _dependency_available(name):
            continue
        raise RuntimeError(
            f"зависимость {name!r} поставлена, но не импортируется — "
            "проверьте, что пакет чисто питоновский")


def _dependency_available(name: str) -> bool:
    """Есть ли зависимость.

    Имя пакета и имя модуля совпадают далеко не всегда — pillow импортируется
    как PIL, beautifulsoup4 как bs4, — и проверка по имени модуля их не
    находила, хотя пакет стоит.
    """
    if pip_controller is not None:
        try:
            return pip_controller.is_provided(name)
        except Exception:
            pass
    import importlib.util
    try:
        return importlib.util.find_spec(name.replace("-", "_")) is not None
    except Exception:
        return False


class _PhaseClock:
    def __init__(self):
        self.entered = time.monotonic_ns()
        self.last = self.entered
        self.phases = {}

    def lap(self, name):
        now = time.monotonic_ns()
        self.phases[name] = round((now - self.last) / 1e6, 1)
        self.last = now

    def attach(self, result):
        try:
            data = json.loads(result)
        except Exception:
            return result
        data["timings"] = dict(self.phases, entered_ns=self.entered)
        return json.dumps(data, ensure_ascii=False)


def load_plugin(path: str, plugin_id: str, trial_token=None, restore_trial=False, preserve_pip=False,
                *, developer_reload_record=None) -> str:
    """Validate metadata, install requirements, import and start the plugin."""
    previous = getattr(_context_state, "replacement_trial", None)
    previous_pip = bool(getattr(_context_state, "preserve_pip", False))
    developer_bridge = developer_token = None
    if developer_reload_record is not None:
        # Only the host developer-mutation path may request normal retirement
        # of its exact live record. Never change managed install/rollback or
        # allow plugin callbacks to borrow this explicit reload mode.
        if (trial_token is not None or previous is not None or previous_pip
                or current_plugin_id() is not None or _direct_plugin_caller() is not None
                or getattr(_context_state, "thread_owner", None) is not None
                or plugins.get(plugin_id) is not developer_reload_record
                or not getattr(developer_reload_record, "_elyx", False)
                or not str(path).endswith((".elyx", ".eaf"))):
            return _error_json(PermissionError("developer reload requires the current host Elyx record"))
        # The outer developer command owns file edits. A real nested host
        # lease independently authorizes this explicit loader mode, including
        # direct/mistaken calls that did not come through that command.
        try:
            developer_bridge = _source_policy_bridge()
            if developer_bridge is not None:
                developer_token = developer_bridge.beginDeveloperMutation(plugin_id)
                if developer_token is None:
                    return _error_json(PermissionError("developer reload lifecycle mutation unavailable"))
        except Exception as e:
            return _error_json(e)
    _context_state.replacement_trial = (plugin_id, trial_token, bool(restore_trial)) if trial_token is not None else None
    # A nested call cannot clear a host-authorized no-pip trial fence.
    _context_state.preserve_pip = previous_pip or (trial_token is not None and bool(preserve_pip))
    try:
        return _load_plugin_impl(path, plugin_id, developer_reload_record)
    finally:
        _context_state.replacement_trial = previous
        _context_state.preserve_pip = previous_pip
        if developer_token is not None:
            developer_bridge.endDeveloperMutation(developer_token)


def _load_plugin_impl(path: str, plugin_id: str, developer_reload_record=None) -> str:
    clock = _PhaseClock()
    _install_sandbox()  # идемпотентно; на случай, если импорт модуля не прошёл
    clock.lap("sandbox")
    if str(path).endswith((".elyx", ".eaf")):
        return clock.attach(_load_elyx_plugin(path, plugin_id, clock, developer_reload_record))

    try:
        snapshot = _source_snapshot(path, plugin_id, lifecycle=True)
        meta = snapshot[2]
    except Exception as e:
        return clock.attach(_error_json(e))
    clock.lap("metadata")

    try:
        if plugin_id in plugins:
            _unload_record(plugin_id, quiet=True)
            clock.lap("unload previous")

        if meta.get("requirements"):
            _ensure_requirements(plugin_id, meta["requirements"])
            clock.lap("requirements")

        _preload_neighbour_plugins(path, plugin_id, snapshot=snapshot)
        clock.lap("neighbours")
        module_name = _module_name_for(plugin_id)
        previous_module = sys.modules.get(module_name)
        module, module_name = _import_module(path, plugin_id, snapshot=snapshot, lifecycle=True)
        clock.lap("import")
        instance = None
        try:
            _assert_execution_policy(path, plugin_id, snapshot[1], meta, True)
            plugin_class = _find_plugin_class(module, path, plugin_id)
            instance = plugin_class()
            _assert_execution_policy(path, plugin_id, snapshot[1], meta, True)
            instance._exteraless_attach(plugin_id)
        except Exception:
            if instance is not None:
                try:
                    with plugin_context(plugin_id):
                        instance._exteraless_cleanup_resources()
                except Exception:
                    pass
            if previous_module is not module and sys.modules.get(module_name) is module:
                _forget_headerless_importer(module)
                sys.modules.pop(module_name, None)
                _source_records.pop(module_name, None)
                _forget_owner(path)
            raise
        for key in ("name", "description", "author", "version", "icon",
                    "app_version", "sdk_version", "requirements"):
            try:
                setattr(instance, key, meta.get(key))
            except Exception:
                continue
        try:
            instance.min_version = _min_version_of(meta)
        except Exception:
            pass
        record = PluginRecord(module=module, instance=instance, path=path,
                              module_name=module_name)
        plugins[plugin_id] = record
        clock.lap("instantiate")

        try:
            _assert_execution_policy(path, plugin_id, snapshot[1], meta, True)
            if _overrides(plugin_class, "on_plugin_load"):
                with plugin_context(plugin_id), _elyx_loading_hook_scope(plugin_id, record):
                    instance.on_plugin_load()
            _assert_execution_policy(path, plugin_id, snapshot[1], meta, True)
        except Exception:
            _unload_record(plugin_id, quiet=True)
            raise
        clock.lap("on_plugin_load")

        has_settings = _overrides(plugin_class, "create_settings")
        return clock.attach(json.dumps({"ok": True, "error": None, "has_settings": has_settings,
                                        "handles": _handled_hooks(plugin_class)},
                                       ensure_ascii=False))
    except Exception as e:
        return clock.attach(_error_json(e))


_host_elyx_generations = {}  # standalone tests without Android bridge


def _read_elyx_generation(plugin_id):
    bridge = _source_policy_bridge()
    method = getattr(bridge, "getElyxGeneration", None) if bridge is not None else None
    if method is None:
        if sys.platform == "android" or hasattr(sys, "getandroidapilevel"):
            raise RuntimeError("Elyx generation store unavailable")
        return _host_elyx_generations.get(plugin_id)
    value = method(plugin_id)
    return str(value) if value is not None else None


def _save_elyx_generation(state, trial):
    bridge = _source_policy_bridge()
    method = getattr(bridge, "commitElyxGeneration", None) if bridge is not None else None
    if method is None:
        if sys.platform == "android" or hasattr(sys, "getandroidapilevel"):
            raise RuntimeError("Elyx generation store unavailable")
        _host_elyx_generations[state.plugin_id] = state.digest + ":" + state.artifact_generation
        return
    token = trial[1] if trial is not None else None
    if not method(state.plugin_id, state.digest, state.artifact_generation, token):
        raise RuntimeError("failed to durably save Elyx artifact generation")


def _elyx_archive_stat(path):
    """Lightweight change detector, never proof of executable source bytes."""
    try:
        value = os.stat(path, follow_symlinks=False)
        if not stat.S_ISREG(value.st_mode):
            return None
        return (value.st_dev, value.st_ino, value.st_size, value.st_mtime_ns, value.st_ctime_ns)
    except (OSError, ValueError):
        return None


def _activate_elyx_cached_imports(plugin_id, record, state, source_stat):
    """A signed generation has just been committed after successful load.
    Retain its exact Python runtime and policy for already initialized modules
    only. All newly resolved imports retain their existing full-byte checks."""
    if source_stat is None or _elyx_archive_stat(state.archive_path) != source_stat:
        return
    bridge = _source_policy_bridge()
    if bridge is None or getattr(bridge, "checkCachedElyxExecutionPolicy", None) is None:
        return  # old/standalone bridges retain the full gate
    epoch = int(bridge.runtimeDispatchEpoch())
    path, digest, generation = state.archive_path, state.digest, state.artifact_generation
    meta = state.metainfo
    app, sdk, beta = meta.get("app_version"), meta.get("sdk_version"), bool(meta.get("beta"))
    requires = json.dumps(meta.get("requires", {}))
    namespace = state.namespace
    runtime = sys.modules.get("elyx_runtime.loader")
    namespace_module = sys.modules.get("elyx_runtime.namespace")
    if type(runtime) is not types.ModuleType or type(namespace_module) is not types.ModuleType:
        return
    states = vars(runtime).get("_states")
    namespaces = vars(namespace_module).get("_namespaces")
    if type(states) is not dict or type(namespaces) is not dict:
        return

    def still_active():
        return (sys.modules.get("elyx_runtime.loader") is runtime
                and sys.modules.get("elyx_runtime.namespace") is namespace_module
                and vars(runtime).get("_states") is states and vars(namespace_module).get("_namespaces") is namespaces
                and plugins.get(plugin_id) is record and states.get(plugin_id) is state
                and state.namespace is namespace and namespaces.get(plugin_id) is namespace
                and type(state.archive_path) is str and state.archive_path == path
                and type(state.digest) is str and state.digest == digest
                and type(state.artifact_generation) is str and state.artifact_generation == generation)

    def authorize_cached():
        nonlocal epoch, source_stat
        if getattr(_context_state, "teardown_imports", None) is not None:
            return False
        # A foreign managed caller retains normal full execution policy.
        caller, current = _direct_plugin_caller(), current_plugin_id()
        if any(owner is not None and (type(owner) is not str or owner != plugin_id) for owner in (caller, current)):
            return False
        if not still_active():
            raise ImportError("cached Elyx runtime generation changed")
        previous = getattr(_context_state, "import_barrier", None)
        _context_state.import_barrier = sys._getframe()
        try:
            current_stat = _elyx_archive_stat(path)
            current_bridge = _source_policy_bridge()
            method = getattr(current_bridge, "checkCachedElyxExecutionPolicy", None)
            if method is None:
                return False
            checked_epoch = epoch
            error = method(plugin_id, path, digest, generation, checked_epoch, app, sdk, beta, requires)
            if error is not None:
                reason = str(error)
                if reason == "cached Elyx runtime not loaded":
                    # Python has finished its lifecycle but Java may not yet
                    # have published loaded=true. Preserve the full gate here.
                    return False
                if reason != "plugin runtime generation changed":
                    raise ImportError(reason)
                # Safe Mode can toggle without destroying this loaded Python
                # namespace. Refresh only through the host's full-byte/current
                # generation check; an actual owner retirement never renews.
                refresh = getattr(current_bridge, "refreshCachedElyxExecutionEpoch", None)
                if refresh is None or current_stat is None:
                    raise ImportError(reason)
                renewed = int(refresh(plugin_id, path, digest, generation, checked_epoch, app, sdk, beta, requires))
                if renewed < 0 or not still_active() or _elyx_archive_stat(path) != current_stat:
                    raise ImportError(reason)
                # A concurrent epoch refresh or mode/owner change cannot
                # admit stale cached bindings under the returned authority.
                candidate_epoch = max(renewed, epoch)
                error = method(plugin_id, path, digest, generation, candidate_epoch, app, sdk, beta, requires)
                if error is not None:
                    raise ImportError(str(error))
                if not still_active() or _elyx_archive_stat(path) != current_stat:
                    raise ImportError(reason)
                if renewed >= epoch:
                    epoch, source_stat = renewed, current_stat
            if not still_active():
                raise ImportError("cached Elyx runtime generation changed")
            # A change in the archive identity cannot borrow a cached
            # generation, even though its exact-byte fallback may validate.
            return current_stat == source_stat and _elyx_archive_stat(path) == source_stat
        finally:
            _context_state.import_barrier = previous

    namespace.cached_execution_guard = authorize_cached


@contextlib.contextmanager
def _elyx_loading_hook_scope(plugin_id, record):
    """The Java SDK map is published only after load_plugin returns."""
    previous = getattr(_context_state, "elyx_loading_hooks", None)
    _context_state.elyx_loading_hooks = (plugin_id, record, object())
    try:
        yield
    finally:
        _context_state.elyx_loading_hooks = previous


def _elyx_loading_hook_record(plugin_id, token):
    scope = getattr(_context_state, "elyx_loading_hooks", None)
    if (type(plugin_id) is not str or scope is None or scope[0] != plugin_id
            or scope[2] is not token or current_plugin_id() != plugin_id
            or plugins.get(plugin_id) is not scope[1]
            or getattr(_context_state, "teardown_imports", None) is not None):
        return None
    # A library may act for its calling plugin, but not for a plugin absent
    # from the real call stack. Do not infer identity from mutable module names.
    frame = sys._getframe(1)
    barrier = getattr(_context_state, "import_barrier", None)
    for _ in range(_MAX_FRAMES):
        if frame is None or frame is barrier:
            break
        if _owner_of_frame(frame) == plugin_id:
            return scope[1] if plugins.get(plugin_id) is scope[1] else None
        frame = frame.f_back
    return None


class _ElyxLoadingHookOwner:
    """Only the hook operations used by Elyx library adapters, not an engine."""
    __slots__ = ("_plugin_id", "_token")

    def __init__(self, plugin_id, token):
        self._plugin_id = plugin_id
        self._token = token

    def hook_method(self, *args, **kwargs):
        record = _elyx_loading_hook_record(self._plugin_id, self._token)
        if record is None:
            return None
        # The existing BasePlugin path keeps Java permission, target and
        # lifecycle checks. Never elevate or publish the trial instance.
        return BasePlugin.hook_method(record.instance, *args, **kwargs)

    def unhook_method(self, unhook=None, unhook_obj=None):
        record = _elyx_loading_hook_record(self._plugin_id, self._token)
        if record is None:
            return None
        value = unhook if unhook is not None else unhook_obj
        if value is None:
            return None
        # A pre-publication compatibility handle can retire only hooks that
        # were tracked by this exact plugin instance.
        tracked = record.instance._exteraless_state("_exteraless_method_hook_ids", list)
        ids = [str(value)] if isinstance(value, str) else [str(item) for item in value]
        if _elyx_loading_hook_record(self._plugin_id, self._token) is not record:
            return None
        return BasePlugin.unhook_method(record.instance, [item for item in ids if item in tracked])


def _compat_elyx_hook_owner(plugin_id, default=None):
    scope = getattr(_context_state, "elyx_loading_hooks", None)
    if scope is None or _elyx_loading_hook_record(plugin_id, scope[2]) is None:
        return default
    return _ElyxLoadingHookOwner(plugin_id, scope[2])


def _load_elyx_plugin(path: str, plugin_id: str, clock=None, developer_reload_record=None) -> str:
    """Structured .elyx/.eaf plugins delegate to elyx_runtime (owned elsewhere).

    SINGLE DISPATCH POINT: elyx_runtime.load_plugin_record(record, path)
    populates record.module / record.instance (and _attach()es). Lifecycle
    stays on this loader, per the elyx_runtime contract: we run
    on_plugin_load here, and _unload_record() routes namespace teardown
    back through elyx_runtime.unload_plugin_record().
    """
    try:
        import elyx_runtime
    except ImportError:
        return _error_json(RuntimeError("Elyx runtime unavailable"))
    try:
        _ensure_plugins_dir_on_path()
        record = PluginRecord(module=None, instance=None, path=path)
        trial = getattr(_context_state, "replacement_trial", None)
        record.__dict__["_elyx_install_trial"] = trial is not None
        record.__dict__["_elyx_restore_trial"] = trial is not None and trial[2]
        record.__dict__["_committed_elyx_generation"] = _read_elyx_generation(plugin_id)
        record.__dict__["_expected_plugin_id"] = plugin_id
        developer_state = None
        if developer_reload_record is not None:
            developer_state = elyx_runtime.get_state(plugin_id)
            if developer_state is None or os.path.abspath(path) != developer_state.archive_path:
                raise RuntimeError("developer reload source is no longer active")
            record.__dict__["_developer_elyx_reload_state"] = developer_state
        def before_elyx_load():
            if developer_reload_record is not None:
                if (plugins.get(plugin_id) is not developer_reload_record
                        or elyx_runtime.get_state(plugin_id) is not developer_state):
                    raise RuntimeError("developer reload record changed during preflight")
                callback_error = _unload_record(plugin_id, quiet=False, capture_callback_error=True)
                namespace_module = sys.modules.get("elyx_runtime.namespace")
                if (plugins.get(plugin_id) is not None or elyx_runtime.get_state(plugin_id) is not None
                        or namespace_module is None or namespace_module.get_namespace(plugin_id) is not None):
                    if callback_error is not None:
                        raise callback_error
                    raise RuntimeError("developer reload did not retire the previous runtime")
                if callback_error is not None:
                    _log(f"Elyx developer unload callback failed after retirement: {type(callback_error).__name__}: {callback_error}")
            elif plugin_id in plugins:
                _unload_record(plugin_id, quiet=True)
        record.__dict__["_before_elyx_load"] = before_elyx_load
        record.__dict__["_elyx"] = True
        record.__dict__["_clock"] = clock
        before = set(sys.modules)
        try:
            with plugin_context(plugin_id):
                elyx_runtime.load_plugin_record(record, path)
        except Exception:
            _drop_orphaned_modules(before)
            raise
        record.__dict__.pop("_clock", None)
        record.__dict__.pop("_expected_plugin_id", None)
        record.__dict__.pop("_before_elyx_load", None)
        record.__dict__.pop("_developer_elyx_reload_state", None)
        if record.instance is None:
            raise RuntimeError("elyx_runtime did not populate the plugin record")
        plugins[plugin_id] = record
        try:
            state = elyx_runtime.get_state(plugin_id)
            if state is None:
                raise RuntimeError("Elyx runtime did not register the plugin")
            _assert_execution_policy(path, plugin_id, state.digest, state.metainfo, True)
            if _overrides(type(record.instance), "on_plugin_load"):
                with plugin_context(plugin_id), _elyx_loading_hook_scope(plugin_id, record):
                    record.instance.on_plugin_load()
            _assert_execution_policy(path, plugin_id, state.digest, state.metainfo, True)
            # Publication is journaled with the source/permissions before Java's
            # commit. A failed trial/rollback never destroys prior artifacts.
            source_stat = _elyx_archive_stat(state.archive_path)
            _save_elyx_generation(state, trial)
            # Java commit verified the full source between these stat reads.
            # A cache optimization failure is never a lifecycle load failure.
            try:
                _activate_elyx_cached_imports(plugin_id, record, state, source_stat)
            except Exception:
                pass
        except Exception:
            _unload_record(plugin_id, quiet=True)
            raise
        if trial is None:
            try:
                from elyx_runtime.loader import cleanup_committed_generation
                cleanup_committed_generation(plugin_id, state.digest, state.artifact_generation)
            except Exception as e:
                _log(f"Elyx artifact cleanup deferred: {type(e).__name__}: {e}")
        if clock is not None:
            clock.lap("on_plugin_load")
        has_settings = _overrides(type(record.instance), "create_settings")
        return json.dumps({"ok": True, "error": None, "has_settings": has_settings,
                           "handles": _handled_hooks(type(record.instance))},
                          ensure_ascii=False)
    except Exception as e:
        return _error_json(e)


def _mark_disabled(instance) -> None:
    if instance is None:
        return
    try:
        if "enabled" in vars(instance):
            return
        for cls in type(instance).__mro__:
            if "enabled" in vars(cls):
                if cls is not BasePlugin:
                    return
                break
        instance.enabled = False
    except Exception:
        pass


def _unload_record(plugin_id: str, quiet: bool, clock=None, capture_callback_error=False):
    record = plugins.pop(plugin_id, None)
    if record is None:
        return
    instance = record.instance
    allowed = {}
    callback_error = None
    try:
        try:
            allowed = _cached_teardown_modules(plugin_id, record)
        except Exception:
            # Module metadata may be malformed or change during collection.
            # Deny cache exceptions, but still run lifecycle/resource teardown.
            allowed = {}
        _forget_teardown_importers(plugin_id, record, allowed)
        if instance is not None and not quiet \
                and _overrides(type(instance), "on_plugin_unload"):
            with _teardown_import_scope(plugin_id, allowed), plugin_context(plugin_id):
                try:
                    instance.on_plugin_unload()
                except Exception as e:
                    if not capture_callback_error:
                        raise
                    callback_error = e
    finally:
        if clock is not None:
            clock.lap("on_plugin_unload")
        _mark_disabled(instance)
        try:
            if instance is not None and hasattr(instance, "_exteraless_cleanup_resources"):
                with _teardown_import_scope(plugin_id, allowed), plugin_context(plugin_id):
                    instance._exteraless_cleanup_resources()
        except Exception:
            pass
        if clock is not None:
            clock.lap("cleanup")
        if getattr(record, "_elyx", False):
            # Elyx namespace teardown (module eviction etc.) is elyx_runtime's job.
            try:
                import elyx_runtime
                elyx_runtime.unload_plugin_record(record)
            except Exception:
                pass
            if clock is not None:
                clock.lap("elyx teardown")
        else:
            # Не по module.__name__: плагины переписывают его себе в шапке
            # (zwylib ставит "ZwyLib"), и запись в sys.modules пережила бы
            # выгрузку — следующая загрузка досталась бы старому модулю.
            name = getattr(record, "module_name", None)
            if name:
                sys.modules.pop(name, None)
                _source_records.pop(name, None)
                prefix = name + "."
                for module_name in [key for key in list(sys.modules) if key.startswith(prefix)]:
                    sys.modules.pop(module_name, None)
        _evict_owned_modules(plugin_id)
        invalidate_permission_cache(plugin_id)
        if getattr(record, "path", None):
            _forget_owner(record.path)
        if clock is not None:
            clock.lap("forget owner")
        try:
            from . import classes as _classes
            _classes.forget_plugin_classes(plugin_id)
        except Exception:
            pass
        if clock is not None:
            clock.lap("forget classes")
        record.click_callbacks.clear()
        record.change_callbacks.clear()
        record.custom_views.clear()
    return callback_error


def unload_plugin(plugin_id: str) -> str:
    clock = _PhaseClock()
    _unload_record(plugin_id, quiet=False, clock=clock)
    clock.lap("finish")
    return clock.attach("{}")


def debug_python_stacks() -> str:
    import traceback
    names = {t.ident: t.name for t in threading.enumerate()}
    out = []
    for ident, frame in sys._current_frames().items():
        out.append(f"      [{names.get(ident, ident)}]")
        for entry in traceback.format_stack(frame, limit=12):
            for line in entry.rstrip().splitlines():
                out.append("        " + line)
    return "\n".join(out) + "\n"


def uninstall_plugin(plugin_id: str, cleanup_token=None) -> None:
    """Full removal cleanup, authorized by the actual Java uninstall lifecycle.

    Standalone host SDK usage has no Android controller; Android cleanup
    requires the live, exact controller-owned removal token.
    """
    if not _runtime_host_sdk():
        try:
            bridge = _runtime_bridge()
            authorized = cleanup_token is not None and bridge is not None and bool(bridge.isUninstallCleanupAuthorized(plugin_id, cleanup_token))
        except Exception:
            authorized = False
        if not authorized:
            raise PermissionError("plugin removal cleanup requires controller lifecycle ownership")
    _unload_record(plugin_id, quiet=False)
    if pip_controller is not None:
        previous = getattr(_context_state, "engine_write", False)
        _context_state.engine_write = True
        try:
            pip_controller.remove_requirements(plugin_id)
        except Exception as e:
            print(f"[exteraless:plugin_loader] remove_requirements({plugin_id!r}) "
                  f"failed: {e}", file=sys.stderr)
        finally:
            _context_state.engine_write = previous
    # Elyx: вычистить экстракции и локальные wheels (<plugins_dir>/.elyx_extracted/<id>).
    try:
        import elyx_runtime
        if hasattr(elyx_runtime, "purge_plugin"):
            from app.exteraless.plugins import PythonBridge
            elyx_runtime.purge_plugin(str(PythonBridge.getPluginsDir()), plugin_id)
    except Exception:
        pass
    return None


def is_loaded(plugin_id: str) -> bool:
    return plugin_id in plugins


def get_plugin_instance(plugin_id: str):
    record = plugins.get(plugin_id)
    return None if record is None else record.instance


# Event dispatch

_runtime_dispatch_bridge = None


def _runtime_host_sdk() -> bool:
    return sys.platform != "android" and not hasattr(sys, "getandroidapilevel")


def _runtime_bridge():
    global _runtime_dispatch_bridge
    if _runtime_dispatch_bridge is None:
        _runtime_dispatch_bridge = engine_java_class("app.exteraless.plugins.PythonBridge")
    return _runtime_dispatch_bridge


def _runtime_dispatch_epoch():
    if _runtime_host_sdk():
        return 0  # standalone host SDK, without an Android controller
    try:
        bridge = _runtime_bridge()
        return None if bridge is None else int(bridge.runtimeDispatchEpoch())
    except Exception:
        return None


def _runtime_dispatch_allowed(epoch=None, plugin_id=None) -> bool:
    if _runtime_host_sdk():
        return True
    try:
        bridge = _runtime_bridge()
        if bridge is None:
            return False
        if plugin_id is not None:
            if epoch is None:
                epoch = int(bridge.runtimeDispatchEpoch())
            return bool(bridge.isPluginRuntimeDispatchAllowed(plugin_id, epoch))
        return bool(bridge.isRuntimeDispatchAllowed() if epoch is None
                    else bridge.isRuntimeDispatchAllowed(epoch))
    except Exception:
        return False


def _runtime_record(plugin_id, epoch):
    return plugins.get(plugin_id) if epoch is not None and _runtime_dispatch_allowed(epoch, plugin_id) else None


def call_app_event(plugin_id: str, event: str, _runtime_epoch=None) -> None:
    epoch = _runtime_dispatch_epoch() if _runtime_epoch is None else _runtime_epoch
    record = _runtime_record(plugin_id, epoch)
    if record is None:
        return None
    instance = record.instance
    if not _overrides(type(instance), "on_app_event"):
        return None
    app_event = AppEvent.from_java(event)
    if app_event is None:
        instance.log(f"unknown app event {event!r}")
        return None
    try:
        if not _runtime_dispatch_allowed(epoch, plugin_id): return None
        instance.on_app_event(app_event)
    except PermissionError as e:  # отказ разрешения — не поломка плагина
        _log_permission_error(plugin_id, e)
    return None


def _strategy_of(result) -> str:
    """Extract a valid strategy string from a hook result (None -> DEFAULT)."""
    if result is None:
        return HookStrategy.DEFAULT
    strategy = getattr(result, "strategy", result)
    try:
        strategy = str(strategy)
    except Exception:
        return HookStrategy.DEFAULT
    return strategy if strategy in _VALID_STRATEGIES else HookStrategy.DEFAULT


def _min_version_of(meta) -> str:
    min_version = meta.get("min_version")
    if min_version:
        return str(min_version)
    app_version = meta.get("app_version")
    if isinstance(app_version, str):
        app_version = app_version.strip()
        if app_version.startswith(">=") and "," not in app_version and "<" not in app_version[2:]:
            return app_version[2:].strip()
    return ""


_PostRequestDispatchResult = namedtuple("_PostRequestDispatchResult", ("strategy", "value", "error"))


def _runtime_hook_permission_allowed(plugin_id, permission):
    if permission is None or _runtime_host_sdk():
        return True
    try:
        bridge = _runtime_bridge()
        return bridge is not None and bool(bridge.hasPermission(plugin_id, permission))
    except Exception:
        return False


def _dispatch_hook(plugin_id: str, account: int, fn, *args, result_field=None, error_field=None, runtime_epoch=None, permission=None):
    """Вызвать хук в scope аккаунта и вернуть стратегию.

    PermissionError гасится здесь: движок трактует исключение из хука как
    поломку и отключает плагин целиком, а отказ в разрешении — не поломка
    (PLUGINS-SECURITY.md: «Отказ не роняет плагин»). Остальные исключения
    уходят в Java как раньше.
    """
    epoch = _runtime_dispatch_epoch() if runtime_epoch is None else runtime_epoch
    if epoch is None: return None
    previous_plugin = getattr(_context_state, "plugin_id", None)
    _context_state.plugin_id = plugin_id
    previous_account = client_utils._enter_hook_account(account)
    try:
        if not _runtime_dispatch_allowed(epoch, plugin_id) or not _runtime_hook_permission_allowed(plugin_id, permission): return None
        result = fn(*args)
        if result is None or not _runtime_dispatch_allowed(epoch, plugin_id) or not _runtime_hook_permission_allowed(plugin_id, permission):
            return None
        strategy = _strategy_of(result)
        if strategy == HookStrategy.DEFAULT:
            return None
        value = None
        if result_field is not None and strategy in (HookStrategy.MODIFY, HookStrategy.MODIFY_FINAL):
            value = getattr(result, result_field, None)
            if value is None:
                value = getattr(result, "result", None)
        if error_field is not None:
            error = None
            if strategy in (HookStrategy.MODIFY, HookStrategy.MODIFY_FINAL):
                error = getattr(result, error_field, None)
            if not _runtime_dispatch_allowed(epoch, plugin_id) or not _runtime_hook_permission_allowed(plugin_id, permission): return None
            return _PostRequestDispatchResult(strategy, value, error)
        if not _runtime_dispatch_allowed(epoch, plugin_id) or not _runtime_hook_permission_allowed(plugin_id, permission): return None
        return _HookDispatchResult(strategy, value)
    except PermissionError as e:
        _log_permission_error(plugin_id, e)
        return None
    finally:
        client_utils._exit_hook_account(previous_account)
        _context_state.plugin_id = previous_plugin


def call_send_message_hook(plugin_id: str, account: int, params, _runtime_epoch=None) -> Any:
    epoch = _runtime_dispatch_epoch() if _runtime_epoch is None else _runtime_epoch
    record = _runtime_record(plugin_id, epoch)
    if record is None or not _runtime_hook_permission_allowed(plugin_id, PERM_MESSAGES_SEND):
        return None
    instance = record.instance
    if not _overrides(type(instance), "on_send_message_hook"):
        return None
    return _dispatch_hook(plugin_id, account,
                          instance.on_send_message_hook, account, params, result_field="params", runtime_epoch=epoch, permission=PERM_MESSAGES_SEND)


def call_pre_request_hook(plugin_id: str, account: int, request_name: str, request, _runtime_epoch=None) -> Any:
    epoch = _runtime_dispatch_epoch() if _runtime_epoch is None else _runtime_epoch
    record = _runtime_record(plugin_id, epoch)
    if record is None or not _runtime_hook_permission_allowed(plugin_id, PERM_MESSAGES_READ):
        return None
    instance = record.instance
    if not _overrides(type(instance), "pre_request_hook"):
        return None
    return _dispatch_hook(plugin_id, account,
                          instance.pre_request_hook, request_name, account, request, result_field="request", runtime_epoch=epoch, permission=PERM_MESSAGES_READ)


def call_post_request_hook(plugin_id: str, account: int, request_name: str,
                           response, error, _runtime_epoch=None) -> Any:
    epoch = _runtime_dispatch_epoch() if _runtime_epoch is None else _runtime_epoch
    record = _runtime_record(plugin_id, epoch)
    if record is None or not _runtime_hook_permission_allowed(plugin_id, PERM_MESSAGES_READ):
        return None
    instance = record.instance
    if not _overrides(type(instance), "post_request_hook"):
        return None
    return _dispatch_hook(plugin_id, account,
                          instance.post_request_hook, request_name, account, response, error,
                          result_field="response", error_field="error", runtime_epoch=epoch, permission=PERM_MESSAGES_READ)


def call_update_hook(plugin_id: str, account: int, update_name: str, update, _runtime_epoch=None) -> Any:
    """Dispatch a single TL_update* to on_update_hook (Java routes by name)."""
    epoch = _runtime_dispatch_epoch() if _runtime_epoch is None else _runtime_epoch
    record = _runtime_record(plugin_id, epoch)
    if record is None or not _runtime_hook_permission_allowed(plugin_id, PERM_MESSAGES_READ):
        return None
    instance = record.instance
    if not _overrides(type(instance), "on_update_hook"):
        return None
    return _dispatch_hook(plugin_id, account,
                          instance.on_update_hook, update_name, account, update, result_field="update", runtime_epoch=epoch, permission=PERM_MESSAGES_READ)


def call_updates_hook(plugin_id: str, account: int, container_name: str, updates, _runtime_epoch=None) -> Any:
    """Dispatch a TL_updates* container to on_updates_hook (Java routes by name)."""
    epoch = _runtime_dispatch_epoch() if _runtime_epoch is None else _runtime_epoch
    record = _runtime_record(plugin_id, epoch)
    if record is None or not _runtime_hook_permission_allowed(plugin_id, PERM_MESSAGES_READ):
        return None
    instance = record.instance
    if not _overrides(type(instance), "on_updates_hook"):
        return None
    return _dispatch_hook(plugin_id, account,
                          instance.on_updates_hook, container_name, account, updates, result_field="updates", runtime_epoch=epoch, permission=PERM_MESSAGES_READ)


# Settings serialization

def _put(data: dict, key: str, value):
    """Set an optional schema field; None-valued optionals are omitted."""
    if value is not None:
        data[key] = value


def _setting_identity_value(value, seen=None):
    if value is None or isinstance(value, (str, bool, int, float)):
        return value
    if isinstance(value, tuple):
        return [_setting_identity_value(entry, seen) for entry in value]
    if inspect.isfunction(value) or inspect.ismethod(value):
        return _setting_callback_ident(value, seen)
    return [type(value).__module__, type(value).__qualname__, id(value)]


def _setting_shape_value(value):
    if value is None or isinstance(value, (str, bool, int, float)):
        return value
    if isinstance(value, tuple):
        return [_setting_shape_value(entry) for entry in value]
    return [type(value).__module__, type(value).__qualname__]


def _setting_callback_ident(callback, seen=None):
    if callback is None:
        return None
    seen = set() if seen is None else seen
    owner = None
    if inspect.ismethod(callback):
        owner = _setting_identity_value(callback.__self__, seen)
        callback = callback.__func__
    if not inspect.isfunction(callback):
        return _setting_identity_value(callback, seen)
    code = callback.__code__
    if id(callback) in seen:
        return [code.co_filename, code.co_firstlineno, callback.__qualname__]
    seen.add(id(callback))
    closure = []
    for cell in callback.__closure__ or ():
        try:
            closure.append(_setting_identity_value(cell.cell_contents, seen))
        except ValueError:
            closure.append(None)
    return [code.co_filename, code.co_firstlineno,
            callback.__qualname__,
            [_setting_identity_value(value, seen) for value in callback.__defaults__ or ()],
            closure, owner]


def _item_ident(item, scope: str, index: int) -> str:
    key = getattr(item, "key", None)
    alias = getattr(item, "link_alias", None)
    if key:
        name = ["key", key]
    elif alias:
        name = ["alias", alias]
    else:
        name = ["text", getattr(item, "text", None), getattr(item, "icon", None),
                bool(getattr(item, "create_sub_fragment", None))]
        callbacks = [_setting_callback_ident(getattr(item, field, None))
                     for field in ("on_click", "on_long_click", "create_sub_fragment")]
        native_id = _setting_identity_value(getattr(getattr(item, "item", None), "id", None))
        custom = [getattr(item, field, None) for field in ("view", "factory", "factory_args")]
        name.extend([callbacks, native_id, [_setting_shape_value(value) for value in custom]])
        if not any(name[1:4]) and not any(callbacks) and native_id is None and not any(value is not None for value in custom):
            name.append(index)
    return json.dumps([scope, type(item).__name__, name], ensure_ascii=False)


def _ident_hash(prefix: str, ident: str) -> str:
    return prefix + hashlib.sha1(ident.encode("utf-8")).hexdigest()[:12]


def _register_callbacks(item, record: PluginRecord, ident: str) -> Optional[str]:
    """Allocate a callback_id when the item declares on_change and/or on_click."""
    on_change = getattr(item, "on_change", None)
    on_click = getattr(item, "on_click", None)
    if on_change is None and on_click is None:
        return None
    callback_id = _ident_hash("cb_", ident)
    if on_click is not None:
        record.click_callbacks[callback_id] = on_click
    key = getattr(item, "key", None)
    if on_change is not None and key is not None:
        record.change_callbacks[key] = on_change
    return callback_id


def _register_long_click(item, record: PluginRecord, ident: str) -> Optional[str]:
    on_long_click = getattr(item, "on_long_click", None)
    if on_long_click is None:
        return None
    callback_id = _ident_hash("lc_", ident)
    record.click_callbacks[callback_id] = on_long_click
    return callback_id


def _attach_callbacks(data: dict, item, record: PluginRecord, ident: str) -> None:
    _put(data, "callback_id", _register_callbacks(item, record, ident))
    _put(data, "long_callback_id", _register_long_click(item, record, ident))


def _factory_callback(factory, name: str, plugin, setting):
    def callback(view=None):
        handler = getattr(factory, name, None)
        if handler is None:
            return None
        args = getattr(setting, "factory_args", None)
        return ui_settings._call_with_prefix(
            handler, (plugin, factory.make_item(plugin, setting, args), view))
    return callback


def _attach_factory_callbacks(data: dict, item, record: PluginRecord, ident: str) -> None:
    factory = getattr(item, "factory", None)
    if not isinstance(factory, ui_settings.SimpleSettingFactory):
        return
    plugin = record.instance
    if getattr(item, "on_click", None) is None and factory.on_click is not None:
        callback_id = _ident_hash("cb_", ident)
        record.click_callbacks[callback_id] = _factory_callback(factory, "on_click", plugin, item)
        data["callback_id"] = callback_id
    if getattr(item, "on_long_click", None) is None and factory.on_long_click is not None:
        callback_id = _ident_hash("lc_", ident)
        record.click_callbacks[callback_id] = _factory_callback(factory, "on_long_click", plugin, item)
        data["long_callback_id"] = callback_id


def _java_setting_kind(item) -> Optional[str]:
    if isinstance(item, (ui_settings.Header, ui_settings.Divider, ui_settings.Switch,
                         ui_settings.Selector, ui_settings.Input, ui_settings.Text,
                         ui_settings.EditText, ui_settings.Custom)):
        return None
    getter = getattr(item, "getType", None)
    if getter is None or getattr(item, "getClass", None) is None:
        return None
    try:
        kind = getter()
    except Exception:
        return None
    return kind if isinstance(kind, str) else None


def _java_get(item, name, fallback=None):
    getter = getattr(item, name, None)
    if getter is None:
        return fallback
    try:
        value = getter()
    except Exception:
        return fallback
    return fallback if value is None else value


def _from_java_setting(item, kind: str):
    s = ui_settings
    icon = _java_get(item, "getIcon")
    long_click = _java_get(item, "getOnLongClickCallback")
    alias = _java_get(item, "getLinkAlias")
    if kind == "header":
        return s.Header(text=_java_get(item, "getText", ""))
    if kind == "divider":
        return s.Divider(text=_java_get(item, "getText"))
    if kind == "switch":
        return s.Switch(key=_java_get(item, "getKey", ""),
                        text=_java_get(item, "getText", ""),
                        default=bool(_java_get(item, "getDefaultValue", False)),
                        subtext=_java_get(item, "getSubtext"), icon=icon,
                        on_change=_java_get(item, "getOnChangeCallback"),
                        on_long_click=long_click, link_alias=alias)
    if kind == "selector":
        items = _java_get(item, "getItems", [])
        return s.Selector(key=_java_get(item, "getKey", ""),
                          text=_java_get(item, "getText", ""),
                          default=int(_java_get(item, "getDefaultValue", 0)),
                          items=[str(entry) for entry in items],
                          subtext=_java_get(item, "getSubtext"), icon=icon,
                          on_change=_java_get(item, "getOnChangeCallback"),
                          on_long_click=long_click, link_alias=alias)
    if kind == "input":
        return s.Input(key=_java_get(item, "getKey", ""),
                       text=_java_get(item, "getText", ""),
                       default=_java_get(item, "getDefaultValue"),
                       subtext=_java_get(item, "getSubtext"), icon=icon,
                       on_change=_java_get(item, "getOnChangeCallback"),
                       on_long_click=long_click, link_alias=alias)
    if kind == "edit_text":
        max_length = _java_get(item, "getMaxLength", 0)
        return s.EditText(key=_java_get(item, "getKey", ""),
                          hint=_java_get(item, "getHint", ""),
                          default=_java_get(item, "getDefaultValue", ""),
                          multiline=bool(_java_get(item, "getMultiline", False)),
                          max_length=int(max_length) or None,
                          mask=_java_get(item, "getMask"),
                          on_change=_java_get(item, "getOnChangeCallback"))
    if kind == "text":
        return s.Text(text=_java_get(item, "getText", ""),
                      subtext=_java_get(item, "getSubtext"), icon=icon,
                      accent=bool(_java_get(item, "getAccent", False)),
                      red=bool(_java_get(item, "getRed", False)),
                      on_click=_java_get(item, "getOnClickCallback"),
                      on_long_click=long_click,
                      create_sub_fragment=_java_get(item, "getCreateSubFragmentCallback"),
                      link_alias=alias)
    if kind == "custom":
        return s.Custom(item=_java_get(item, "getItem"),
                        view=_java_get(item, "getView"),
                        factory=_java_get(item, "getFactory"),
                        factory_args=_java_get(item, "getFactoryArgs"),
                        on_click=_java_get(item, "getOnClickCallback"),
                        on_long_click=long_click,
                        create_sub_fragment=_java_get(item, "getCreateSubFragmentCallback"),
                        link_alias=alias)
    return None


def _serialize_setting_item(item, record: PluginRecord, scope: str = "",
                            index: int = 0, identities: Optional[dict] = None) -> Optional[dict]:
    kind = _java_setting_kind(item)
    if kind is not None:
        converted = _from_java_setting(item, kind)
        if converted is None:
            return None
        item = converted
    ident = _item_ident(item, scope, index)
    if identities is not None:
        occurrence = identities.get(ident, 0)
        identities[ident] = occurrence + 1
        ident = json.dumps([ident, occurrence], ensure_ascii=False)
    ident = hashlib.sha256(ident.encode("utf-8")).hexdigest()
    data = _serialize_setting_data(item, record, ident)
    if data is not None:
        data["row_id"] = ident
        _put(data, "link_alias", getattr(item, "link_alias", None))
    return data


def _serialize_setting_data(item, record: PluginRecord, ident: str) -> Optional[dict]:
    s = ui_settings
    instance = record.instance

    if isinstance(item, s.Header):
        return {"type": "header", "text": item.text}

    if isinstance(item, s.Divider):
        data = {"type": "divider"}
        _put(data, "text", item.text)
        return data

    if isinstance(item, s.Switch):
        data = {
            "type": "switch",
            "key": item.key,
            "text": item.text,
            "value": instance.get_setting(item.key, item.default),
        }
        _put(data, "subtext", item.subtext)
        _put(data, "icon", item.icon)
        _attach_callbacks(data, item, record, ident)
        return data

    if isinstance(item, s.Selector):
        data = {
            "type": "selector",
            "key": item.key,
            "text": item.text,
            "items": [str(entry) for entry in item.items],
            "value": instance.get_setting(item.key, item.default),
            "default": item.default,
        }
        _put(data, "subtext", item.subtext)
        _put(data, "icon", item.icon)
        _attach_callbacks(data, item, record, ident)
        return data

    if isinstance(item, s.Slider):
        data = {"type": "slider", "key": item.key, "text": item.text,
                "min": item.min, "max": item.max, "step": item.step,
                "integral": isinstance(item.normalize(item.default), int),
                "value": item.normalize(instance.get_setting(item.key, item.default))}
        _put(data, "subtext", item.subtext)
        _put(data, "icon", item.icon)
        _attach_callbacks(data, item, record, ident)
        return data

    if isinstance(item, s.Input):
        default = item.default if item.default is not None else ""
        data = {
            "type": "input",
            "key": item.key,
            "text": item.text,
            "value": instance.get_setting(item.key, default),
        }
        _put(data, "subtext", item.subtext)
        _put(data, "icon", item.icon)
        _attach_callbacks(data, item, record, ident)
        return data

    if isinstance(item, s.EditText):
        data = {
            "type": "edittext",
            "key": item.key,
            "hint": item.hint,
            "value": instance.get_setting(item.key, item.default),
            "multiline": bool(item.multiline),
        }
        _put(data, "max_length", item.max_length)
        _attach_callbacks(data, item, record, ident)
        return data

    if isinstance(item, s.Text):
        data = {
            "type": "text",
            "text": item.text,
            "accent": bool(item.accent),
            "red": bool(item.red),
        }
        _put(data, "subtext", item.subtext)
        _put(data, "icon", item.icon)
        _attach_callbacks(data, item, record, ident)
        if item.create_sub_fragment is not None:
            try:
                sub_items = item.create_sub_fragment()
            except Exception as e:
                instance.log(f"create_sub_fragment() failed: {type(e).__name__}: {e}")
                sub_items = None
            if sub_items:
                sub_page = []
                identities = {}
                for sub_index, sub_item in enumerate(sub_items):
                    try:
                        entry = _serialize_setting_item(sub_item, record, ident, sub_index, identities)
                    except Exception as e:
                        instance.log(f"settings item skipped: {type(e).__name__}: {e}")
                        continue
                    if entry is not None:
                        sub_page.append(entry)
                if sub_page:
                    data["sub_page"] = sub_page
        return data

    if isinstance(item, s.Custom):
        view_id = _ident_hash("cv_", ident)
        record.custom_views[view_id] = item
        data = {"type": "custom", "view_id": view_id}
        _attach_callbacks(data, item, record, ident)
        _attach_factory_callbacks(data, item, record, ident)
        if item.create_sub_fragment is not None:
            try:
                sub_items = item.create_sub_fragment()
            except Exception as e:
                instance.log(f"create_sub_fragment() failed: {type(e).__name__}: {e}")
                sub_items = None
            if sub_items:
                sub_page = []
                identities = {}
                for sub_index, sub_item in enumerate(sub_items):
                    try:
                        entry = _serialize_setting_item(sub_item, record, ident, sub_index, identities)
                    except Exception as e:
                        instance.log(f"settings item skipped: {type(e).__name__}: {e}")
                        continue
                    if entry is not None:
                        sub_page.append(entry)
                if sub_page:
                    data["sub_page"] = sub_page
        return data

    return None  # unknown item type: skip defensively


def _traceback_digest(exc, limit=10) -> str:
    try:
        import traceback
        frames = [f"{os.path.basename(frame.filename)}:{frame.lineno} {frame.name}"
                  for frame in traceback.extract_tb(exc.__traceback__)]
    except Exception:
        return ""
    if not frames:
        return ""
    if isinstance(exc, RecursionError):
        middle = frames[len(frames) // 2:len(frames) // 2 + 3 * limit]
        for period in range(1, limit + 1):
            if len(middle) >= 2 * period and all(
                    middle[i] == middle[i + period] for i in range(len(middle) - period)):
                return "\n\n" + "\n".join(middle[:period])
    return "\n\n" + "\n".join(frames[-limit:])


def get_settings_json(plugin_id: str, _runtime_epoch=None, expected_instance=None) -> str:
    """Serialize the current plugin's settings, never a retired record."""
    epoch = _runtime_dispatch_epoch() if _runtime_epoch is None else _runtime_epoch
    record = _runtime_record(plugin_id, epoch)
    if record is None or (expected_instance is not None and record.instance is not expected_instance):
        return "null"

    def current():
        return plugins.get(plugin_id) is record and _runtime_dispatch_allowed(epoch, plugin_id)

    instance = record.instance
    try:
        if not current(): return "null"
        items = instance.create_settings()
    except Exception as e:
        if not current(): return "null"
        summary = f"create_settings() failed: {type(e).__name__}: {e}"
        instance.log(summary)
        # Пустой экран не говорит пользователю ничего и выглядит как наша поломка.
        # Показываем причину прямо строкой на месте настроек.
        import traceback
        print(f"[{plugin_id}] {summary}\n{traceback.format_exc()}", file=sys.stderr)
        instance.log(traceback.format_exc())
        return json.dumps([{"type": "divider", "text": summary + _traceback_digest(e)}],
                          ensure_ascii=False)
    if not current(): return "null"
    if items is None:
        record.click_callbacks.clear()
        record.change_callbacks.clear()
        record.custom_views.clear()
        return "[]"

    pending = replace(record, click_callbacks={}, change_callbacks={}, custom_views={})
    out = []
    identities = {}
    for index, item in enumerate(items):
        if not current(): return "null"
        try:
            entry = _serialize_setting_item(item, pending, "", index, identities)
        except Exception as e:
            if not current(): return "null"
            instance.log(f"settings item skipped: {type(e).__name__}: {e}")
            continue
        if entry is not None:
            out.append(entry)
    result = json.dumps(out, ensure_ascii=False)
    if not current(): return "null"
    record.click_callbacks = pending.click_callbacks
    record.change_callbacks = pending.change_callbacks
    record.custom_views = pending.custom_views
    return result


def release_settings(plugin_id: str) -> None:
    record = plugins.get(plugin_id)
    if record is None:
        return None
    record.click_callbacks.clear()
    record.change_callbacks.clear()
    record.custom_views.clear()
    return None


# Settings callbacks

def _takes_positional_arg(fn) -> bool:
    try:
        signature = inspect.signature(fn)
    except (TypeError, ValueError):
        return True
    for param in signature.parameters.values():
        if param.kind in (param.POSITIONAL_ONLY, param.POSITIONAL_OR_KEYWORD,
                          param.VAR_POSITIONAL):
            return True
    return False


def _call_with_optional_arg(fn, arg):
    """Call fn(arg), or fn() when the callable declares no parameters."""
    if _takes_positional_arg(fn):
        fn(arg)
    else:
        fn()


def _deferred_owner_mark(fn, plugin_id):
    try:
        from . import lifecycle
        return lifecycle.owner_mark(fn, plugin_id)
    except Exception:
        return contextlib.nullcontext()


def notify_setting_changed(plugin_id: str, key: str, json_value: str, _runtime_epoch=None) -> None:
    """Persist a changed setting (no UI reload) and invoke its on_change callback."""
    epoch = _runtime_dispatch_epoch() if _runtime_epoch is None else _runtime_epoch
    record = _runtime_record(plugin_id, epoch)
    if record is None:
        return None
    try:
        value = json.loads(json_value)
    except (ValueError, TypeError):
        value = None
    if not _runtime_dispatch_allowed(epoch, plugin_id): return None
    record.instance.set_setting(key, value)
    callback = record.change_callbacks.get(key)
    if callback is not None and _runtime_dispatch_allowed(epoch, plugin_id):
        try:
            with _deferred_owner_mark(callback, plugin_id):
                _call_with_optional_arg(callback, value)
        except PermissionError as e:  # отказ разрешения — не поломка плагина
            _log_permission_error(plugin_id, e)
    return None


def try_notify_setting_changed(plugin_id: str, key: str, json_value: str,
                               expected_instance, _runtime_epoch=None) -> bool:
    """Host UI only: acknowledge actual storage or observable custom state.

    Keep the legacy void setter and custom get/set semantics, including
    normalizing a requested value. An overridden store is authoritative
    through its getter; we cannot promise durability of plugin-owned files.
    The built-in SDK storage requires a checked Java preference commit.
    """
    epoch = _runtime_dispatch_epoch() if _runtime_epoch is None else _runtime_epoch
    record = _runtime_record(plugin_id, epoch)
    if record is None or record.instance is not expected_instance:
        return False

    def current():
        return plugins.get(plugin_id) is record and _runtime_dispatch_allowed(epoch, plugin_id)

    try:
        value = json.loads(json_value)
    except (ValueError, TypeError):
        return False
    if not current():
        return False
    instance = record.instance
    before = instance.get_setting(key, None)
    if not current():
        return False
    from plugin_settings import _checked_ui_write
    with _checked_ui_write(plugin_id, key, epoch) as write:
        instance.set_setting(key, value)
        if not current() or write["result"] is False:
            return False
        # Some custom stores finalize/normalize the setting in on_change.
        # Preserve that callback contract, but check any SDK write to this
        # same key as well. A known failed storage write does not enter it.
        callback = record.change_callbacks.get(key)
        if callback is not None and current():
            try:
                _call_with_optional_arg(callback, value)
            except PermissionError as e:
                _log_permission_error(plugin_id, e)
        if not current() or write["result"] is False:
            return False

    # Legacy/custom setters may return None after swallowing an error. Verify
    # an effective value, not just that the method was invoked. UI settings
    # are scalar JSON values; don't invoke custom equality methods as proof.
    after = instance.get_setting(key, None)
    if not current():
        return False
    scalars = (str, bool, int, float, type(None))
    observed = (type(after) in scalars and
                ((type(value) in scalars and after == value) or
                 (type(before) in scalars and after != before)))
    return write["result"] is True or observed


def invalidate_settings_mirror(plugin_id: str) -> None:
    record = plugins.get(plugin_id)
    drop = getattr(getattr(record, "instance", None), "_exteraless_drop_settings_cache", None)
    if callable(drop):
        drop()
    mirror = sys.modules.get("plugin_settings")
    invalidate = getattr(mirror, "invalidate", None)
    if callable(invalidate):
        invalidate(plugin_id)


def dispatch_setting_click(plugin_id: str, callback_id: str, view=None, _runtime_epoch=None) -> None:
    """Invoke the on_click callback registered under *callback_id*.

    Вьюха нажатой строки передаётся первым аргументом: у exteraGram колбэк
    зовётся как ``callback.call(view)``, и плагины привязывают к ней меню.
    """
    epoch = _runtime_dispatch_epoch() if _runtime_epoch is None else _runtime_epoch
    record = _runtime_record(plugin_id, epoch)
    if record is None:
        return None
    callback = record.click_callbacks.get(callback_id)
    if callback is not None and _runtime_dispatch_allowed(epoch, plugin_id):
        try:
            with _deferred_owner_mark(callback, plugin_id):
                _call_with_optional_arg(callback, view)
        except PermissionError as e:  # отказ разрешения — не поломка плагина
            _log_permission_error(plugin_id, e)
    return None


def _build_custom_view(item, context, plugin=None):
    """Готовая Android-вьюха элемента Custom или None.

    Три источника, в порядке того, как это пишут плагины: явная вьюха
    (`Custom(view=...)`), она же под именем `item`, и фабрика
    SimpleSettingFactory с `create_view`/`bind_view`.
    """
    view = getattr(item, "view", None)
    if view is None:
        view = getattr(item, "item", None)
    if view is not None:
        return view
    factory = getattr(item, "factory", None)
    if factory is None:
        return None
    if getattr(factory, "getClass", None) is not None:
        from java import jclass
        custom_setting = jclass("app.exteraless.plugins.models.CustomSetting")
        if isinstance(factory, custom_setting.Factory):
            return custom_setting(factory, getattr(item, "factory_args", None),
                                  getattr(item, "on_click", None),
                                  getattr(item, "create_sub_fragment", None),
                                  getattr(item, "on_long_click", None),
                                  getattr(item, "link_alias", None))
    if isinstance(factory, ui_settings.SimpleSettingFactory):
        return factory.build_view(context, False, plugin=plugin, setting=item,
                                  args=getattr(item, "factory_args", None))
    build = getattr(factory, "build_view", None)
    if callable(build):
        return build(context, False)
    create = getattr(factory, "create_view", None)
    if not callable(create):
        return None
    try:
        view = create(context)
    except TypeError:
        view = create()
    if view is None:
        return None
    bind = getattr(factory, "bind_view", None)
    if callable(bind):
        try:
            bind(view, item, False)
        except TypeError:
            try:
                bind(view)
            except TypeError:
                pass
    return view


def get_custom_setting_view(plugin_id: str, view_id: str, context=None, _runtime_epoch=None):
    """Вьюха для строки `{"type": "custom"}` — зовётся с UI-потока Java."""
    epoch = _runtime_dispatch_epoch() if _runtime_epoch is None else _runtime_epoch
    record = _runtime_record(plugin_id, epoch)
    if record is None:
        return None
    item = record.custom_views.get(view_id)
    if item is None:
        return None
    try:
        with plugin_context(plugin_id):
            if not _runtime_dispatch_allowed(epoch, plugin_id): return None
            return _build_custom_view(item, context, record.instance)
    except PermissionError as e:
        _log_permission_error(plugin_id, e)
    except Exception as e:
        record.instance.log(f"custom settings view failed: {type(e).__name__}: {e}")
    return None


# Dev server (port 42690; started by the engine in developer mode)

def scan_capabilities_json(path: str) -> str:
    """Что плагин может делать — по исходнику, без запуска (для диалога установки)."""
    try:
        from . import capability_scan
        return capability_scan.scan_json(path)
    except Exception as e:
        return json.dumps({"error": str(e)}, ensure_ascii=False)


def get_audit_journal_json(plugin_id: Optional[str] = None, limit: int = 100) -> str:
    """Последние наблюдения audit-гейта (для экрана «Что делал плагин»)."""
    try:
        from . import audit_gate
        return json.dumps(audit_gate.get_journal(plugin_id, limit), ensure_ascii=False)
    except Exception as e:
        return json.dumps({"error": str(e)}, ensure_ascii=False)


def get_audit_profile_json(plugin_id: Optional[str] = None) -> str:
    """Счётчики по категориям: что плагин делал по факту, а не по манифесту."""
    try:
        from . import audit_gate
        return json.dumps(audit_gate.get_profile(plugin_id), ensure_ascii=False)
    except Exception as e:
        return json.dumps({"error": str(e)}, ensure_ascii=False)


def forget_audit(plugin_id: str) -> None:
    try:
        from . import audit_gate
        audit_gate.clear_plugin(plugin_id)
    except Exception:
        pass


_dev_server_started = False


def start_dev_server() -> None:
    """Start the TCP/JSON dev server once (guarded, never raises)."""
    global _dev_server_started
    if _dev_server_started:
        return None
    _dev_server_started = True
    try:
        import dev_server
        dev_server.start()
    except Exception as e:
        print(f"[exteraless:plugin_loader] dev server start failed: {e}",
              file=sys.stderr)
    return None


def _extract_native_assets() -> None:
    try:
        from java.android import importer
        from pkgutil import get_importer
        prefix = importer.ASSET_PREFIX
    except Exception:
        return
    for entry in list(sys.path):
        if not isinstance(entry, str) or not entry.startswith(prefix + os.sep):
            continue
        try:
            finder = get_importer(entry)
        except Exception:
            continue
        if not isinstance(finder, importer.AssetFinder) or finder.prefix:
            continue
        for zip_file in finder.zip_files:
            for info in zip_file.infolist():
                name = info.filename
                if info.is_dir() or not name.endswith(".so") or name.startswith("debugpy/"):
                    continue
                try:
                    zip_file.extract_if_changed(info, finder.extract_root)
                except Exception as e:
                    print(f"[exteraless:plugin_loader] extract {name} failed: {e}",
                          file=sys.stderr)


_extract_native_assets()

# Песочницу ставим на импорте модуля: враппер builtins.__import__ должен
# оказаться в цепочке ДО того, как elyx_runtime.namespace захватит себе
# _ORIGINAL_IMPORT (elyx_runtime/namespace.py:53) — иначе импорты Elyx-плагинов
# пойдут мимо нас. plugin_loader импортируется движком раньше elyx_runtime.
_install_sandbox()

# Re-expose previously installed shared libs (pip_controller) at engine start.
if pip_controller is not None:
    try:
        pip_controller.restore_sys_path()
    except Exception as e:
        print(f"[exteraless:plugin_loader] restore_sys_path failed: {e}",
              file=sys.stderr)
