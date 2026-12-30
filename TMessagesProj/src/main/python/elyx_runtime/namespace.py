"""Isolated import machinery for Elyx plugins.

Every loaded Elyx plugin gets its own module namespace:

    ElyxPlugins.<plugin_id>.*

A single sys.meta_path finder maps that prefix onto the plugin's extracted
directory (plus its extracted bundled-wheel directories). Isolation properties:

  - two plugins may ship identically named modules without colliding in
    sys.modules — names always live under the plugin's prefix;
  - *absolute* imports inside plugin code (`import helpers`,
    `from src.feature import x`) are redirected into the caller's namespace by
    a per-module __import__ override injected before execution — top-level
    names that are reserved SDK/Java roots or stdlib modules are never
    redirected, and nothing is ever added to the global sys.path;
  - relative imports (`from .helpers import x`) work through the normal import
    machinery because package names resolve under the prefix;
  - besides .py/.pyc modules and (namespace) packages, JSON/YAML/YML/TXT files
    can be imported as data modules when their stem is a valid module path
    (see PLUGINS-ELYX.md §6);
  - on unload, every module under the plugin's prefix is evicted from
    sys.modules and the namespace is unregistered.
"""

from __future__ import annotations

import contextlib
import hashlib
import importlib.abc
import importlib.machinery
import importlib.util
import json
import os
import sys
import threading
import types
from typing import Dict, List, Optional

import yaml

from .utils import lazy_wrap

NAMESPACE_ROOT = "ElyxPlugins"

DATA_FILE_EXTENSIONS = (".json", ".yaml", ".yml", ".txt")

# Top-level import roots that always stay with the ordinary runtime
# (PLUGINS-ELYX.md §6 "Зарезервированные и внешние top-level модули").
RESERVED_ROOTS = frozenset({
    "android", "androidx", "base_plugin", "client_utils", "com", "de",
    "elyx", "elyxcore", "hook_utils", "importlib", "java", "org", "ui",
})

_ORIGINAL_IMPORT = __import__


# Registry

def _exact_module_type(cls):
    # Tuple membership compares class objects with ==, which can run a
    # foreign metaclass's __eq__ during cached-only eligibility.
    return cls is types.ModuleType or cls is _DataModule


def _exact_dict_snapshot(mapping):
    """Only copy builtin string keys; a lookup on the original dictionary
    could invoke equality on a deliberately colliding string subclass."""
    if type(mapping) is not dict:
        return None
    result = {}
    try:
        for key, value in dict.items(mapping):
            if type(key) is not str:
                return None
            result[key] = value
    except RuntimeError:
        return None  # a concurrent mutation cannot certify a cached binding
    return result


def _module_dict_snapshot(module):
    if not _exact_module_type(type(module)):
        return None
    return _exact_dict_snapshot(vars(types.ModuleType)["__dict__"].__get__(module, types.ModuleType))


def _spec_dict_snapshot(spec):
    return _exact_dict_snapshot(vars(spec)) if type(spec) is importlib.machinery.ModuleSpec else None


class PluginNamespace:
    """Search state of one loaded plugin."""

    __slots__ = ("plugin_id", "root_dir", "search_paths", "prefix", "claims_id", "execution_guard", "source_hashes",
                 "cached_execution_guard", "_loaded", "_initialized", "_root_parent", "preflight_sources")

    def __init__(self, plugin_id: str, root_dir: str, search_paths: List[str],
                 plugins_dir: Optional[str] = None, execution_guard=None, source_hashes=None, preflight_sources=None):
        self.execution_guard = execution_guard
        self.cached_execution_guard = None
        self._loaded = {}  # exact successful loader identity, even for custom module classes
        self._initialized = {}  # subset safe to use for static cache-only imports
        self._root_parent = None
        self.source_hashes = source_hashes
        self.preflight_sources = dict(preflight_sources or {})
        self.plugin_id = plugin_id
        self.root_dir = root_dir
        self.search_paths = list(search_paths)
        self.prefix = f"{NAMESPACE_ROOT}.{plugin_id}"
        self.claims_id = _id_is_free(plugin_id, plugins_dir)

    def require_execution(self):
        if _namespaces.get(self.plugin_id) is not self:
            raise ImportError("Elyx plugin namespace is no longer registered")
        if self.execution_guard is not None:
            self.execution_guard(False)
        elif sys.platform == "android" or hasattr(sys, "getandroidapilevel"):
            raise ImportError("Elyx namespace has no execution policy")

    def record_initialized(self, name, module, spec, loader):
        """Called only by a real verified loader after its final full check.
        Remember exact loaded identity separately from cache eligibility: a
        package may legitimately customize its module class or spec."""
        # The final full guard can release the GIL. Retirement and successful
        # publication of the exact identity must serialize; a retired loader
        # must raise, so importlib cannot publish an untracked alias afterward.
        with _lock:
            if _namespaces.get(self.plugin_id) is not self:
                raise ImportError("Elyx plugin namespace is no longer registered")
            if type(name) is not str or module is None or sys.modules.get(name) is not module:
                raise ImportError("Elyx module changed during final execution policy check")
            self._loaded[name] = module
            self._initialized.pop(name, None)
            if name == self.prefix:
                self._root_parent = sys.modules.get(NAMESPACE_ROOT)
            values = _module_dict_snapshot(module)
            fields = _spec_dict_snapshot(spec)
            if values is None or fields is None:
                return
            spec_name = fields.get("name")
            if type(spec_name) is not str or spec_name != name or values.get("__spec__") is not spec or fields.get("loader") is not loader:
                return
            self._initialized[name] = (module, spec, loader)

    def loaded_module(self, name):
        module = self._loaded.get(name)
        if module is None:
            return None
        current = sys.modules.get(name)
        if current is None:
            return None  # a genuine new resolution must use the full finder/loader
        if current is not module:
            raise ImportError("cached Elyx module was replaced")
        return module

    def has_recorded_alias(self, name):
        return type(name) is str and self.claims_id and name.partition(".")[0] == self.plugin_id and (
            name in self._loaded or self.plugin_id in self._loaded)

    def _initialized_module(self, name):
        live = self.loaded_module(name)
        entry = self._initialized.get(name)
        if live is None or entry is None:
            return None
        module, spec, loader = entry
        if live is not module:
            raise ImportError("cached Elyx module was replaced")
        values = _module_dict_snapshot(module)
        fields = _spec_dict_snapshot(spec)
        if values is None or fields is None or values.get("__spec__") is not spec:
            return None
        # Unusual metadata is not eligibility for the fast path. Preserve the
        # full policy + normal Python semantics for the exact loaded object.
        spec_name = fields.get("name")
        initializing = fields.get("_initializing", False)
        if (type(spec_name) is not str or spec_name != name or fields.get("loader") is not loader
                or type(initializing) is not bool or initializing):
            return None
        return module

    def _cached_only(self, name, fromlist):
        if fromlist is None:
            fromlist = ()  # CPython IMPORT_NAME passes None for a plain import
        fromlist_type = type(fromlist)
        if type(name) is not str or (fromlist_type is not tuple and fromlist_type is not list):
            return False
        root = self.prefix if name == self.prefix or name.startswith(self.prefix + ".") else (
            self.plugin_id if self.claims_id and (name == self.plugin_id or name.startswith(self.plugin_id + ".")) else None)
        if root is None:
            return False
        module = self._initialized_module(root)
        if module is None:
            return False
        if root == self.prefix:
            parent = sys.modules.get(NAMESPACE_ROOT)
            if parent is not self._root_parent or type(parent) is not types.ModuleType:
                raise ImportError("cached Elyx parent was replaced")
            parent_values = _module_dict_snapshot(parent)
            if parent_values is None or parent_values.get(self.plugin_id) is not module:
                return False
        absolute = root
        # A dotted import is cached only if every parent and child are the
        # exact initialized modules and parent attributes are already bound.
        for part in name[len(root):].lstrip(".").split(".") if name != root else ():
            absolute += "." + part
            child = self._initialized_module(absolute)
            values = _module_dict_snapshot(module)
            if child is None or values is None or values.get(part) is not child:
                return False
            module = child
        values = _module_dict_snapshot(module)
        if values is None:
            return False
        for item in fromlist:
            # Missing/dynamic attributes, wildcard exports and submodule
            # resolution can run code. Leave those to the exact full gate.
            if type(item) is not str or item == "*" or item not in values:
                return False
            value = values[item]
            # Do not use isinstance(value, ModuleType): arbitrary values can
            # provide a dynamic __class__ property. Only actual module classes
            # need identity checks.
            value_type = type(value)
            if issubclass(value_type, types.ModuleType):
                if not _exact_module_type(value_type):
                    return False
                value_fields = _module_dict_snapshot(value)
                fields = _spec_dict_snapshot(value_fields.get("__spec__")) if value_fields is not None else None
                if fields is None:
                    return False
                target = fields.get("name")
                if type(target) is not str:
                    return False
                live = self.loaded_module(target)
                if live is not None and live is not value:
                    raise ImportError("cached Elyx fromlist module was replaced")
                if self._initialized_module(target) is not value:
                    return False
        return True

    def try_cached_import(self, name, fromlist=()):
        guard = self.cached_execution_guard
        if guard is None:
            return False
        if _namespaces.get(self.plugin_id) is not self:
            raise ImportError("Elyx plugin namespace is no longer registered")
        # Current host policy comes BEFORE inspecting any plugin-controlled
        # module/spec globals. If eligibility is uncertain, use the full
        # exact-source gate and ordinary import machinery instead.
        if not guard():
            return False
        return _namespaces.get(self.plugin_id) is self and self._cached_only(name, fromlist)

    def __repr__(self) -> str:  # pragma: no cover - debug helper
        return f"PluginNamespace({self.prefix!r}, paths={self.search_paths!r})"


_lock = threading.RLock()
_namespaces: Dict[str, PluginNamespace] = {}
_aliases: Dict[str, Dict[str, object]] = {}
_finder_installed = False


def get_namespace(plugin_id: str) -> Optional[PluginNamespace]:
    return _namespaces.get(plugin_id)


def register_namespace(plugin_id: str, root_dir: str, search_paths: List[str],
                       plugins_dir: Optional[str] = None, *, execution_guard=None,
                       source_hashes=None, preflight_sources=None) -> PluginNamespace:
    global _finder_installed
    with _lock:
        if not _finder_installed:
            sys.meta_path.insert(0, _ElyxFinder())
            index = next((i for i, finder in enumerate(sys.meta_path)
                          if finder is importlib.machinery.PathFinder), len(sys.meta_path))
            sys.meta_path.insert(index, _ElyxIdFinder())
            _finder_installed = True
        namespace = PluginNamespace(plugin_id, root_dir, search_paths, plugins_dir,
                                    execution_guard, source_hashes, preflight_sources)
        _namespaces[plugin_id] = namespace
        importlib.invalidate_caches()
        return namespace


def _remove_exact_parent_binding(namespace):
    """Retire only the verified namespace's own cached root binding.
    Other namespaces may still need the synthetic parent, and a replaced
    attribute is not authority to delete someone else's object."""
    parent = namespace._root_parent
    root = namespace._loaded.get(namespace.prefix)
    if type(parent) is types.ModuleType and sys.modules.get(NAMESPACE_ROOT) is parent and root is not None:
        values = _module_dict_snapshot(parent)
        if values is not None and values.get(namespace.plugin_id) is root:
            # Unknown or non-static keys are not authority to delete anything.
            vars(parent).pop(namespace.plugin_id, None)


def _retire_loaded_aliases(namespace):
    """The verified loader ledger, not the current mutable module class or
    spec, is authority over aliases this generation actually initialized.
    Never let the legacy incomplete-import fallback delete a replacement
    object merely because it copied an old loader's spec.
    """
    if not namespace.claims_id:
        return
    plugin_id = namespace.plugin_id
    aliases = _aliases.get(plugin_id, {})
    for name, module in tuple(namespace._loaded.items()):
        if name != plugin_id and not name.startswith(plugin_id + "."):
            continue
        if sys.modules.get(name) is module:
            sys.modules.pop(name, None)
        aliases.pop(name, None)  # consumed exact identity, even if replaced


def unregister_namespace(plugin_id: str) -> None:
    with _lock:
        namespace = _namespaces.pop(plugin_id, None)
        if namespace is not None:
            _remove_exact_parent_binding(namespace)
            _retire_loaded_aliases(namespace)
            namespace.cached_execution_guard = None
            namespace._initialized.clear()
            namespace._loaded.clear()
            namespace._root_parent = None
        importlib.invalidate_caches()


def evict_modules(plugin_id: str) -> None:
    """Remove every sys.modules entry under ElyxPlugins.<plugin_id>(.*)."""
    prefix = f"{NAMESPACE_ROOT}.{plugin_id}"
    with _lock:
        namespace = _namespaces.get(plugin_id)
        if namespace is not None:
            _remove_exact_parent_binding(namespace)
            _retire_loaded_aliases(namespace)
        doomed = [name for name in sys.modules
                  if type(name) is str and (name == prefix or name.startswith(prefix + "."))]
        for name in doomed:
            sys.modules.pop(name, None)
        for name, loader in _aliases.pop(plugin_id, {}).items():
            module = sys.modules.get(name)
            if _exact_module_type(type(module)):
                values = _module_dict_snapshot(module)
                fields = _spec_dict_snapshot(values.get("__spec__")) if values is not None else None
                if fields is not None and fields.get("loader") is loader:
                    sys.modules.pop(name, None)
        if not _namespaces:
            sys.modules.pop(NAMESPACE_ROOT, None)
        importlib.invalidate_caches()


# Module resolution helpers

def owns_cached_alias(namespace: PluginNamespace, name: str) -> bool:
    """Only a finder-owned, actually cached alias belongs to this plugin.

    Merely registering an Elyx ID does not claim a reserved module or an
    ordinary module already cached under that name. First alias resolution
    is guarded by the finder itself.
    """
    if type(name) is not str:
        return False
    root = name.partition(".")[0]
    if not namespace.claims_id or root != namespace.plugin_id:
        return False
    aliases = _aliases.get(namespace.plugin_id, {})
    for candidate in (name, root):
        expected = aliases.get(candidate)
        module = sys.modules.get(candidate)
        if expected is not None and _exact_module_type(type(module)):
            values = _module_dict_snapshot(module)
            fields = _spec_dict_snapshot(values.get("__spec__")) if values is not None else None
            if fields is not None and fields.get("loader") is expected:
                return True
    return False


def cached_owned_modules(namespace: PluginNamespace):
    if _namespaces.get(namespace.plugin_id) is not namespace:
        return {}
    owned = {}
    aliases = _aliases.get(namespace.plugin_id, {})
    prefix = namespace.prefix
    for name, module in tuple(sys.modules.items()):
        if module is None or type(name) is not str:
            continue
        explicit = name == prefix or name.startswith(prefix + ".")
        alias = aliases.get(name) if namespace.claims_id else None
        if not explicit and alias is None:
            continue  # never inspect arbitrary unrelated module metadata
        if not _exact_module_type(type(module)):
            continue
        values = _module_dict_snapshot(module)
        fields = _spec_dict_snapshot(values.get("__spec__")) if values is not None else None
        if fields is None:
            continue
        spec_name = fields.get("name")
        initializing = fields.get("_initializing", False)
        if type(spec_name) is not str or spec_name != name or type(initializing) is not bool or initializing:
            continue
        loader = fields.get("loader")
        if explicit:
            loader_type = type(loader)
            if (loader_type is _WrappingLoader or loader_type is _DataModuleLoader or loader_type is _EmptyPackageLoader) \
                    and loader._namespace is namespace:
                owned[name] = module
        elif alias is loader:
            owned[name] = module
    return owned


def _id_is_free(plugin_id: str, plugins_dir: Optional[str]) -> bool:
    if plugin_id in RESERVED_ROOTS or plugin_id in sys.stdlib_module_names:
        return False
    skip = os.path.normcase(os.path.abspath(plugins_dir)) if plugins_dir else None
    entries = [entry for entry in sys.path
               if not (skip and isinstance(entry, str)
                       and os.path.normcase(os.path.abspath(entry)) == skip)]
    try:
        return importlib.machinery.PathFinder.find_spec(plugin_id, entries) is None
    except Exception:
        return False


def _resolve_at(node_no_ext: str) -> Optional[str]:
    """What kind of importable thing lives at *node_no_ext*, if any."""
    for init_name in ("__init__.py", "__init__.pyc"):
        if os.path.isfile(os.path.join(node_no_ext, init_name)):
            return "package"
    if os.path.isfile(node_no_ext + ".py"):
        return "source"
    if os.path.isfile(node_no_ext + ".pyc"):
        return "bytecode"
    for ext in DATA_FILE_EXTENSIONS:
        if os.path.isfile(node_no_ext + ext):
            return "data"
    if os.path.isdir(node_no_ext):
        return "namespace"
    return None


def local_module_exists(namespace: PluginNamespace, dotted_name: str) -> bool:
    """True when *dotted_name* resolves to a module inside the plugin."""
    parts = dotted_name.split(".")
    if not all(parts):
        return False
    for base in namespace.search_paths:
        node = os.path.join(base, *parts)
        if os.path.isdir(os.path.dirname(node)) and _resolve_at(node) is not None:
            return True
    return False


def _redirectable(namespace: PluginNamespace, name: str) -> bool:
    top = name.partition(".")[0]
    if top in RESERVED_ROOTS or top in sys.stdlib_module_names:
        return False
    return local_module_exists(namespace, name)


def _make_plugin_import(namespace: PluginNamespace, prefix: Optional[str] = None):
    """An __import__ override that resolves local top-level imports inside the
    caller plugin's namespace and delegates everything else unchanged."""

    prefix = prefix or namespace.prefix
    redirectable = {}

    def cached_teardown(full, fromlist):
        host = sys.modules.get("extera_utils.plugin_loader")
        check = getattr(host, "_teardown_cached_import", None)
        return check(full, fromlist) if check is not None else False

    def guard(full, target, fromlist):
        if cached_teardown(full, fromlist):
            return False  # preserve the teardown import machinery and scope
        if target.try_cached_import(full, fromlist):
            return True
        target.require_execution()
        return False

    def plugin_import(name, globals=None, locals=None, fromlist=(), level=0):
        if level == 0 and type(name) is str and name:
            # Cached own helper remains available even if its source was
            # removed/replaced before the unload callback runs.
            local = cached_teardown(f"{prefix}.{name}", fromlist) or redirectable.get(name)
            if local is None:
                local = _redirectable(namespace, name)
                if len(redirectable) < 1024:
                    redirectable[name] = local
        else:
            local = False
        if local:
            full = f"{prefix}.{name}"
            if guard(full, namespace, fromlist):
                # For these exact static local imports __import__ only returns
                # an initialized module; avoid reentering the global wrapper
                # and repeating the same policy/Keystore checks.
                result = namespace._initialized_module(full if fromlist else f"{prefix}.{name.partition('.')[0]}")
                if result is not None:
                    return result
                namespace.require_execution()
            _ORIGINAL_IMPORT(full, globals, locals, fromlist, 0)
            if not fromlist:
                return sys.modules[f"{prefix}.{name.partition('.')[0]}"]
            return sys.modules[full]
        if level != 0:
            fields = _exact_dict_snapshot(globals) if globals is not None else {}
            if fields is None:
                # A non-static globals dictionary may execute custom equality
                # on package lookup. Authorize the caller's full policy first.
                namespace.require_execution()
                package = globals.get("__package__") if globals is not None else None
            else:
                package = fields.get("__package__")
                if package is not None and type(package) is not str:
                    namespace.require_execution()
            full = importlib.util.resolve_name("." * level + name, package) if package else None
            if full is None:
                namespace.require_execution()
            elif guard(full, namespace, fromlist) and fromlist:
                result = namespace._initialized_module(full)
                if result is not None:
                    return result
                namespace.require_execution()
        elif type(name) is str:
            top = name.partition(".")[0]
            target = _namespaces.get(name.split(".", 2)[1] if top == NAMESPACE_ROOT and "." in name else top)
            if target is not None and (top == NAMESPACE_ROOT or target.has_recorded_alias(name)
                                       or owns_cached_alias(target, name)):
                guard(name, target, fromlist)
        return _ORIGINAL_IMPORT(name, globals, locals, fromlist, level)

    return plugin_import


# Loaders

def _read_elyx_source(path):
    with open(path, "rb") as handle:
        raw = handle.read(64 * 1024 * 1024 + 1)
    if len(raw) > 64 * 1024 * 1024:
        raise ImportError("Elyx source exceeds size limit")
    return raw


def _compile_elyx_code(real_loader, raw):
    path = real_loader.path
    if isinstance(real_loader, importlib.machinery.SourceFileLoader):
        # Never let timestamp-based .pyc reuse bypass source checks/live sync.
        return compile(raw, path, "exec", dont_inherit=True)
    # Sourceless modules must decode the exact supplied bytes, not reopen.
    class SnapshotBytecode(importlib.machinery.SourcelessFileLoader):
        def get_data(self, filename):
            if filename != path:
                raise ImportError("unexpected bytecode source path")
            return raw
    return SnapshotBytecode(real_loader.name, path).get_code(real_loader.name)


def preflight_entry(plugin_id, code_root, search_paths, entry_name):
    """Resolve and compile only the statically known package chain/entry.
    No namespace registration, module execution or arbitrary import traversal.
    Bind the real initial loader to exactly these checked source bytes.
    """
    temporary = types.SimpleNamespace(prefix=f"{NAMESPACE_ROOT}.{plugin_id}", root_dir=code_root,
                                      search_paths=search_paths)
    finder = _ElyxFinder()
    parts = entry_name.split(".")
    checked = {}
    total = 0
    for count in range(len(parts) + 1):
        fullname = temporary.prefix + ("." + ".".join(parts[:count]) if count else "")
        spec = (finder._plugin_package_spec(temporary) if count == 0 else
                finder._submodule_spec(temporary, fullname, parts[:count]))
        if spec is not None and type(spec.loader) is _WrappingLoader:
            real = spec.loader._real
            raw = _read_elyx_source(real.path)
            total += len(raw)
            if total > 128 * 1024 * 1024:
                raise ImportError("Elyx entry preflight exceeds size limit")
            _compile_elyx_code(real, raw)
            checked[fullname] = (os.path.realpath(real.path), hashlib.sha256(raw).hexdigest())
        elif spec is not None and type(spec.loader) is _EmptyPackageLoader and count < len(parts):
            checked[fullname] = None
        else:
            raise ImportError("Elyx main/package source missing during developer preflight")
    return checked


class _WrappingLoader(importlib.abc.Loader):
    """Delegates to a real file loader, injecting the plugin-local __import__."""

    def __init__(self, namespace: PluginNamespace,
                 real_loader: importlib.abc.Loader, prefix: Optional[str] = None):
        self._namespace = namespace
        self._real = real_loader
        self._prefix = prefix

    def create_module(self, spec):
        create = getattr(self._real, "create_module", None)
        return create(spec) if create is not None else None

    def exec_module(self, module):
        host = sys.modules.get("extera_utils.plugin_loader")
        state = getattr(host, "_context_state", None)
        if state is None:
            return self._exec_verified(module, None)
        previous = getattr(state, "import_barrier", None)
        previous_thread_owner = getattr(state, "thread_owner", None)
        state.import_barrier = sys._getframe()
        state.thread_owner = None
        try:
            return self._exec_verified(module, host)
        finally:
            state.import_barrier = previous
            state.thread_owner = previous_thread_owner

    def _exec_verified(self, module, host):
        self._namespace.require_execution()
        values = _module_dict_snapshot(module)
        spec = values.get("__spec__") if values is not None else None
        name = self._real.name
        # CPython's IMPORT_NAME resolves __import__ from the frame's builtins,
        # not from its globals — so the plugin-local import override is
        # injected through a __builtins__ dict carrying the patched function.
        import builtins as _builtins

        patched_import = _make_plugin_import(self._namespace, self._prefix)
        module.__dict__["__builtins__"] = {
            **vars(_builtins), "__import__": patched_import,
        }
        path = self._real.path
        raw = _read_elyx_source(path)
        checked = self._namespace.preflight_sources
        if name in checked and checked[name] != (os.path.realpath(path), hashlib.sha256(raw).hexdigest()):
            raise ImportError("Elyx entry changed after developer preflight")
        hashes = self._namespace.source_hashes
        if hashes is not None and hashes.get(os.path.realpath(path)) != hashlib.sha256(raw).hexdigest():
            raise ImportError("reviewed Elyx executable changed; reinstall and review archive")
        self._namespace.require_execution()
        code = _compile_elyx_code(self._real, raw)
        # Compilation/get_code can be slow; check directly before executing
        # and before returning a successfully initialized module to importlib.
        self._namespace.require_execution()
        context = getattr(host, "plugin_context", None)
        with context(self._namespace.plugin_id) if context is not None else contextlib.nullcontext():
            exec(code, module.__dict__)
            # CPython permits an initializing package to replace itself in
            # sys.modules (lazy/proxy module patterns). Capture the exact
            # result of this verified body, before the final policy bridge
            # can release the GIL, and never adopt a later substitution.
            published = sys.modules.get(name)
        self._namespace.require_execution()
        self._namespace.record_initialized(name, published, spec, self)


class _EmptyPackageLoader(importlib.abc.Loader):
    """Synthetic package body (the ElyxPlugins root and namespace dirs)."""

    def __init__(self, namespace=None, name=None):
        self._namespace = namespace
        self._name = name

    def create_module(self, spec):
        return None

    def exec_module(self, module):
        if self._namespace is not None:
            self._namespace.require_execution()
            checked = self._namespace.preflight_sources
            if self._name in checked and checked[self._name] is not None:
                raise ImportError("Elyx entry changed after developer preflight")
            values = _module_dict_snapshot(module)
            spec = values.get("__spec__") if values is not None else None
            self._namespace.record_initialized(self._name, module, spec, self)


class _DataModule(types.ModuleType):
    """Module object for imported JSON/YAML/TXT data files."""

    def __getitem__(self, key):
        return getattr(self, key)

    def get(self, key, default=None):
        return getattr(self, key, default)


class _DataModuleLoader(importlib.abc.Loader):
    """Loads .json/.yaml/.yml/.txt files as modules (PLUGINS-ELYX.md §6)."""

    def __init__(self, path: str, ext: str, namespace: PluginNamespace, name: str):
        self._namespace = namespace
        self._path = path
        self._ext = ext
        self._name = name

    def create_module(self, spec):
        return _DataModule(spec.name)

    def exec_module(self, module):
        self._namespace.require_execution()
        if self._name in self._namespace.preflight_sources:
            raise ImportError("Elyx entry changed after developer preflight")
        values = _module_dict_snapshot(module)
        spec = values.get("__spec__") if values is not None else None
        with open(self._path, "rb") as handle:
            raw = handle.read(64 * 1024 * 1024 + 1)
        if len(raw) > 64 * 1024 * 1024:
            raise ImportError("Elyx data exceeds size limit")
        hashes = self._namespace.source_hashes
        if hashes is not None and hashes.get(os.path.realpath(self._path)) != hashlib.sha256(raw).hexdigest():
            raise ImportError("reviewed Elyx data changed; reinstall and review archive")
        self._namespace.require_execution()
        if self._ext == ".txt":
            module.content = raw.decode("utf-8")
        else:
            text = raw.decode("utf-8")
            data = json.loads(text) if self._ext == ".json" else yaml.safe_load(text)
            module.content = lazy_wrap(data)
            if isinstance(data, dict):
                for key, value in data.items():
                    setattr(module, str(key), lazy_wrap(value))
        self._namespace.require_execution()
        self._namespace.record_initialized(self._name, module, spec, self)


# The meta_path finder

class _ElyxFinder(importlib.abc.MetaPathFinder):
    """Maps the ElyxPlugins.<plugin_id>.* prefix onto plugin directories."""

    def find_spec(self, fullname, path=None, target=None):
        if fullname == NAMESPACE_ROOT:
            return self._package_spec(NAMESPACE_ROOT, _EmptyPackageLoader())

        parts = fullname.split(".")
        if len(parts) < 2 or parts[0] != NAMESPACE_ROOT:
            return None
        namespace = _namespaces.get(parts[1])
        if namespace is None:
            return None
        if target is not None:
            raise ImportError("reload Elyx plugins through the manager")
        namespace.require_execution()
        if len(parts) == 2:
            return self._plugin_package_spec(namespace)
        return self._submodule_spec(namespace, fullname, parts[2:])

    @staticmethod
    def _package_spec(fullname: str, loader,
                      origin: Optional[str] = None) -> importlib.machinery.ModuleSpec:
        spec = importlib.machinery.ModuleSpec(fullname, loader,
                                              origin=origin, is_package=True)
        spec.has_location = origin is not None and os.path.isfile(origin)
        # Empty search locations on purpose: children are resolved exclusively
        # by this finder from the namespace's own search paths, so the standard
        # PathFinder can never load plugin files outside our loader wrapper.
        spec.submodule_search_locations = []
        return spec

    @staticmethod
    def _file_spec(fullname: str, loader, path: str) -> importlib.machinery.ModuleSpec:
        spec = importlib.machinery.ModuleSpec(fullname, loader, origin=path)
        spec.has_location = True
        return spec

    def _plugin_package_spec(self, namespace: PluginNamespace,
                             prefix: Optional[str] = None):
        prefix = prefix or namespace.prefix
        for init_name, factory in (("__init__.py", importlib.machinery.SourceFileLoader),
                                   ("__init__.pyc", importlib.machinery.SourcelessFileLoader)):
            init_path = os.path.join(namespace.root_dir, init_name)
            if os.path.isfile(init_path):
                loader = _WrappingLoader(namespace, factory(prefix, init_path), prefix)
                return self._package_spec(prefix, loader, origin=init_path)
        return self._package_spec(prefix, _EmptyPackageLoader(namespace, prefix))

    def _submodule_spec(self, namespace: PluginNamespace, fullname: str,
                        tail: List[str], prefix: Optional[str] = None):
        rel = os.path.join(*tail)
        for base in namespace.search_paths:
            node = os.path.join(base, rel)
            kind = _resolve_at(node)
            if kind is None:
                continue
            if kind == "package":
                for init_name, factory in (
                        ("__init__.py", importlib.machinery.SourceFileLoader),
                        ("__init__.pyc", importlib.machinery.SourcelessFileLoader)):
                    init_path = os.path.join(node, init_name)
                    if os.path.isfile(init_path):
                        loader = _WrappingLoader(namespace, factory(fullname, init_path), prefix)
                        return self._package_spec(fullname, loader, origin=init_path)
            elif kind == "source":
                path = node + ".py"
                loader = _WrappingLoader(
                    namespace, importlib.machinery.SourceFileLoader(fullname, path), prefix)
                return self._file_spec(fullname, loader, path)
            elif kind == "bytecode":
                path = node + ".pyc"
                loader = _WrappingLoader(
                    namespace, importlib.machinery.SourcelessFileLoader(fullname, path), prefix)
                return self._file_spec(fullname, loader, path)
            elif kind == "data":
                for ext in DATA_FILE_EXTENSIONS:
                    path = node + ext
                    if os.path.isfile(path):
                        return self._file_spec(fullname, _DataModuleLoader(path, ext, namespace, fullname), path)
            elif kind == "namespace":
                return self._package_spec(fullname, _EmptyPackageLoader(namespace, fullname), origin=node)
        return None


class _ElyxIdFinder(_ElyxFinder):

    def find_spec(self, fullname, path=None, target=None):
        parts = fullname.split(".")
        top = parts[0]
        if top == NAMESPACE_ROOT or top in RESERVED_ROOTS or top in sys.stdlib_module_names:
            return None
        namespace = _namespaces.get(top)
        if namespace is None or not namespace.claims_id:
            return None
        if target is not None:
            raise ImportError("reload Elyx plugins through the manager")
        namespace.require_execution()
        if len(parts) == 1:
            spec = self._plugin_package_spec(namespace, top)
        else:
            spec = self._submodule_spec(namespace, fullname, parts[1:], top)
        if spec is not None:
            with _lock:
                _aliases.setdefault(top, {})[fullname] = spec.loader
        return spec
