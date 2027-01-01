"""Mini-pip for plugin ``__requirements__`` — pure Python (requests + packaging).

Resolution goes through the PyPI JSON API; only pure-Python wheels are
supported (``py3-none-any.whl`` / ``py2.py3-none-any.whl``). Packages are
extracted into ``<files>/plugins/shared_libs/<normalized_name>/<version>/``
and shared between plugins with reference counting tracked in
``shared_libs/manifest.json`` — removing a plugin drops dependencies no other
plugin needs anymore (PLUGINS-API.md §9).

Called from extera_utils.plugin_loader, which runs on the engine's
background executor thread, so network I/O here never touches the UI thread.
PyPI responses are cached in-memory for the process lifetime.
"""

import io
import copy
from contextlib import contextmanager
import json
import os
import platform
import re
import hashlib
import shutil
import stat
import sys
import tempfile
import threading
import tempfile
import types
import time
import zipfile

import importlib as _importlib


class _LazyModule:
    def __init__(self, name):
        self._name = name
        self._module = None

    def _load(self):
        module = self._module
        if module is None:
            module = self._module = _importlib.import_module(self._name)
        return module

    def __getattr__(self, attr):
        return getattr(self._load(), attr)


class _LazyAttr:
    def __init__(self, module, attr):
        self._module = module
        self._attr = attr
        self._value = None

    def _load(self):
        value = self._value
        if value is None:
            value = self._value = getattr(_importlib.import_module(self._module), self._attr)
        return value

    def __call__(self, *args, **kwargs):
        return self._load()(*args, **kwargs)

    def __getattr__(self, attr):
        return getattr(self._load(), attr)


requests = _LazyModule("requests")
Requirement = _LazyAttr("packaging.requirements", "Requirement")
Version = _LazyAttr("packaging.version", "Version")
SpecifierSet = _LazyAttr("packaging.specifiers", "SpecifierSet")


def _invalid_version():
    return _importlib.import_module("packaging.version").InvalidVersion

_PYPI_JSON = "https://pypi.org/pypi/{}/json"
_PURE_WHEEL_SUFFIXES = ("py3-none-any.whl", "py2.py3-none-any.whl")
_HTTP_TIMEOUT = 30
#: Потолок размера колеса, MAX_WHEEL_BYTES = 262144000: без него опечатка в имени зависимости может
#: утянуть на телефон гигабайты, а места на нём и так немного.
_MAX_WHEEL_BYTES = 250 * 1024 * 1024
_MAX_UNPACKED_BYTES = 250 * 1024 * 1024
_COPY_CHUNK = 64 * 1024
_STALE_DOWNLOAD_SECONDS = 24 * 60 * 60

_lock = threading.RLock()
_pypi_cache = {}          # normalized name -> PyPI JSON dict
_sys_path_added = set()   # extracted package dirs already on sys.path
_manifest_cache = None    # manifest dict, loaded lazily
_manifest_load_error = None
_startup_restore_attempted = False
_preserve_lease = None  # opaque host token, protected by _lock
_mutation_depth = 0  # also protected by _lock; reject reentrant lease during mutation
_MAX_MANIFEST_BYTES = 16 * 1024 * 1024


# Paths / manifest

def _files_dir() -> str:
    """The app-private files dir (same source as the rest of the SDK).

    Falls back to $EXTERALESS_FILES_DIR so the controller stays testable on
    a host interpreter.
    """
    try:
        import file_utils
        path = file_utils.get_files_dir()
        if path:
            return path
    except Exception:
        pass
    path = os.environ.get("EXTERALESS_FILES_DIR")
    if path:
        return path
    raise RuntimeError("pip_controller: cannot resolve the app files directory")


def _shared_libs_dir() -> str:
    files = os.path.realpath(_files_dir())
    plugins = os.path.join(files, "plugins")
    path = os.path.join(plugins, "shared_libs")
    # Never follow a redirected engine directory, including an ancestor symlink.
    if (os.path.realpath(plugins) != plugins or os.path.realpath(path) != path
            or os.path.islink(plugins) or os.path.islink(path)):
        raise RuntimeError("invalid managed pip directory")
    os.makedirs(path, exist_ok=True)
    return path


def _manifest_path() -> str:
    path = os.path.join(_shared_libs_dir(), "manifest.json")
    if os.path.realpath(path) != path or os.path.islink(path):
        raise RuntimeError("invalid pip manifest path")
    return path


def _load_manifest(strict=False) -> dict:
    global _manifest_cache, _manifest_load_error
    with _lock:
        if _manifest_cache is not None:
            if strict and _manifest_load_error is not None:
                raise RuntimeError("pip manifest could not be read; replacement refused") from _manifest_load_error
            return _manifest_cache
        try:
            with open(_manifest_path(), "rb") as handle:
                raw = handle.read(_MAX_MANIFEST_BYTES + 1)
            if len(raw) > _MAX_MANIFEST_BYTES:
                raise ValueError("pip manifest is too large")
            data = json.loads(raw)
            if not isinstance(data, dict) or not isinstance(data.get("packages"), dict):
                raise ValueError("bad manifest shape")
            _manifest_cache = data
            _manifest_load_error = None
        except FileNotFoundError:
            _manifest_cache = {"packages": {}}
            _manifest_load_error = None
        except Exception as exc:
            _manifest_load_error = exc
            if strict:
                raise RuntimeError("pip manifest could not be read; replacement refused") from exc
            _manifest_cache = {"packages": {}}
        return _manifest_cache


def _sync_dir(path: str) -> None:
    fd = os.open(path, os.O_RDONLY)
    try:
        os.fsync(fd)
    finally:
        os.close(fd)


def _save_manifest() -> None:
    with _mutation_scope():
        if _manifest_cache is None:
            return
        path = _manifest_path()
        parent = os.path.dirname(path)
        raw = json.dumps(_manifest_cache, indent=2, sort_keys=True).encode("utf-8")
        if len(raw) > _MAX_MANIFEST_BYTES:
            raise RuntimeError("pip manifest is too large")
        fd, tmp = tempfile.mkstemp(prefix=".manifest-", suffix=".tmp", dir=parent)
        try:
            with os.fdopen(fd, "wb") as handle:
                handle.write(raw)
                handle.flush()
                os.fsync(handle.fileno())
            os.replace(tmp, path)
            _sync_dir(parent)
        finally:
            if os.path.lexists(tmp):
                os.unlink(tmp)


def _managed_package_path(name, version, path=None):
    if (type(name) is not str or not re.fullmatch(r"[a-z0-9]+(?:-[a-z0-9]+)*", name)
            or type(version) is not str or not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9.!+_-]{0,255}", version)):
        raise RuntimeError("invalid managed pip package identity")
    expected = os.path.join(_shared_libs_dir(), name, version)
    if (os.path.realpath(expected) != expected or os.path.islink(expected) or os.path.islink(os.path.dirname(expected))
            or (path is not None and (type(path) is not str or path != expected))):
        raise RuntimeError("invalid managed pip package path")
    return expected


def _validate_entry_refs(entry):
    if not isinstance(entry, dict) or type(entry.get("path")) is not str:
        raise RuntimeError("invalid pip package entry")
    refs = entry.get("plugins")
    if not isinstance(refs, list) or not refs or any(type(ref) is not str or not ref for ref in refs):
        raise RuntimeError("invalid pip dependency references")


def _validate_manifest(manifest):
    if not isinstance(manifest, dict) or not isinstance(manifest.get("packages"), dict):
        raise RuntimeError("invalid pip manifest")
    identities = {}
    for name, entry in manifest["packages"].items():
        _validate_entry_refs(entry)
        version = entry.get("version")
        path = _managed_package_path(name, version, entry["path"])
        identities[name] = {"version": version, "path": path}
    return identities


def _require_host():
    loader = sys.modules.get("extera_utils.plugin_loader")
    if loader is not None and (loader.caller_plugin_id() is not None or loader.thread_owner() is not None):
        raise PermissionError("pip replacement state is private to the engine")


def _require_pip_mutation_locked():
    # Admission and the entire ref/file/save mutation use the same RLock.
    # The host publishes the Java no-pip trial bit only AFTER acquiring the
    # lease, so an already-admitted mutation can finish its durable save.
    loader = sys.modules.get("extera_utils.plugin_loader")
    blocked = getattr(loader, "pip_mutation_blocked", None)
    if _preserve_lease is not None or (blocked is not None and blocked()):
        raise RuntimeError("plugin dependency data is unavailable; this trial cannot mutate pip references")


@contextmanager
def _mutation_scope():
    global _mutation_depth
    with _lock:
        _require_pip_mutation_locked()
        _mutation_depth += 1
        try:
            yield
        finally:
            _mutation_depth -= 1


def begin_preserve_lease(token: str) -> bool:
    """Drain admitted mutations and close new admission atomically, host only."""
    _require_host()
    global _preserve_lease
    if type(token) is not str or not re.fullmatch(r"[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}", token):
        return False
    with _lock:
        if _preserve_lease is not None or _mutation_depth != 0:
            return False
        _preserve_lease = token
        return True


def end_preserve_lease(token: str) -> bool:
    """Retryable, exact-owner release. A foreign token cannot open admission."""
    _require_host()
    global _preserve_lease
    if type(token) is not str or not re.fullmatch(r"[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}", token):
        return False
    with _lock:
        if _preserve_lease is None:
            return True
        if token != _preserve_lease:
            return False
        _preserve_lease = None
        return True


def _verify_relocated_package(name, version, expected):
    """Prove a local, regular extracted-wheel identity without importing it.

    The historical recorded path is deliberately never opened or resolved.
    No new packages, references or guessed versions are inferred here.
    """
    if not os.path.isdir(expected) or os.path.islink(expected):
        raise RuntimeError("relocated pip package artifacts are missing")
    def fail_walk(error):
        raise error
    for directory, dirs, files in os.walk(expected, followlinks=False, onerror=fail_walk):
        for item in dirs + files:
            path = os.path.join(directory, item)
            attrs = os.lstat(path)
            if item in dirs:
                if not stat.S_ISDIR(attrs.st_mode):
                    raise RuntimeError("unsafe relocated pip package artifact")
            elif not stat.S_ISREG(attrs.st_mode) or attrs.st_nlink != 1:
                raise RuntimeError("unsafe relocated pip package artifact")
    metadata_dirs = [item for item in os.listdir(expected) if item.endswith(".dist-info") and os.path.isdir(os.path.join(expected, item))]
    if len(metadata_dirs) != 1:
        raise RuntimeError("relocated pip package identity is unavailable")
    metadata_path = os.path.join(expected, metadata_dirs[0], "METADATA")
    from email.parser import BytesHeaderParser
    with open(metadata_path, "rb") as handle:
        raw = handle.read(4 * 1024 * 1024 + 1)
    if len(raw) > 4 * 1024 * 1024:
        raise RuntimeError("relocated pip package metadata is too large")
    metadata = BytesHeaderParser().parsebytes(raw)
    names = metadata.get_all("Name", [])
    versions = metadata.get_all("Version", [])
    if len(names) != 1 or len(versions) != 1 or _normalize(names[0]) != name or Version(versions[0]) != Version(version):
        raise RuntimeError("relocated pip package identity does not match local artifacts")


def _migrate_relocated_manifest(manifest):
    """Rebase a complete, validated legacy ledger onto the current app root.

    Startup only, after the Java journal recovery gate. Never infer ownership
    from orphan directories, follow old paths, or repair truncated JSON.
    """
    _require_host()
    _require_pip_mutation_locked()  # restore_sys_path owns _lock
    global _manifest_cache
    if not isinstance(manifest, dict) or not isinstance(manifest.get("packages"), dict):
        raise RuntimeError("invalid pip manifest")
    updated = copy.deepcopy(manifest)
    changed = False
    for name, entry in updated["packages"].items():
        _validate_entry_refs(entry)
        version = entry.get("version")
        expected = _managed_package_path(name, version)
        recorded = entry["path"]
        if recorded == expected:
            continue
        # Accept a legacy absolute, normalized managed path as identity text
        # only. Its old root may be gone, redirected, or on another device.
        old_root = os.path.dirname(os.path.dirname(recorded))
        if (not os.path.isabs(recorded) or recorded.startswith("//")
                or os.path.normpath(recorded) != recorded
                or os.path.basename(old_root) != "shared_libs"
                or os.path.basename(os.path.dirname(old_root)) != "plugins"
                or recorded != os.path.join(old_root, name, version)):
            raise RuntimeError("invalid managed pip package path")
        entry["path"] = expected
        changed = True
    _validate_manifest(updated)
    if not changed:
        return manifest
    # Do not publish a partly repaired ledger. Every retained package must
    # have a matching, safe local artifact before any path is rewritten.
    for name, entry in updated["packages"].items():
        _verify_relocated_package(name, entry["version"], entry["path"])
    _manifest_cache = updated
    try:
        _save_manifest()
    except BaseException:
        _manifest_cache = manifest
        raise
    return updated


def snapshot_plugin_refs(plugin_id: str) -> dict:
    """Return only this plugin's prior refs; the host authenticates the snapshot."""
    _require_host()
    with _mutation_scope():
        manifest = _load_manifest(strict=True)
        identities = _validate_manifest(manifest)
        # The authenticated rollback record is only useful after a durable
        # observation of the previous dependency state, not a dirty cache.
        _save_manifest()
        return {name: identity for name, identity in identities.items()
                if plugin_id in manifest["packages"][name]["plugins"]}


def _within_orphan(value, roots):
    if type(value) is not str or not os.path.isabs(value):
        return False
    try:
        canonical = os.path.realpath(value)
        return any(canonical == root or canonical.startswith(root + os.sep) for root in roots)
    except (OSError, ValueError):
        return False


def _evict_orphan_imports(paths):
    roots = set(paths)
    if not roots:
        return
    removed = {}
    # Capture namespace paths before changing sys.path, since they are lazy.
    for name, module in list(sys.modules.items()):
        if not isinstance(module, types.ModuleType):
            continue
        attrs = types.ModuleType.__getattribute__(module, "__dict__")
        owned = _within_orphan(attrs.get("__file__"), roots)
        if not owned and attrs.get("__file__") is None:
            namespace = attrs.get("__path__")
            if (isinstance(namespace, (tuple, list)) or
                    type(namespace).__module__ == "_frozen_importlib_external" and type(namespace).__name__ == "_NamespacePath"):
                locations = list(namespace)
                owned = bool(locations) and all(_within_orphan(loc, roots) for loc in locations)
        if owned and sys.modules.get(name) is module:
            removed[name] = sys.modules.pop(name)
    for name, module in removed.items():
        parent, sep, child = name.rpartition(".")
        owner = sys.modules.get(parent) if sep else None
        if isinstance(owner, types.ModuleType):
            attrs = types.ModuleType.__getattribute__(owner, "__dict__")
            if attrs.get(child) is module:
                attrs.pop(child, None)
    for path in list(sys.path):
        if _within_orphan(path, roots):
            sys.path.remove(path)
            _sys_path_added.discard(path)
    for path in list(_sys_path_added):
        if _within_orphan(path, roots):
            _sys_path_added.discard(path)
    _importlib.invalidate_caches()


def reconcile_plugin_refs(plugin_id: str, prior: dict) -> None:
    """Undo only this trial's additions, never release another plugin's refs."""
    _require_host()
    global _manifest_cache
    with _mutation_scope():
        current = _load_manifest(strict=True)
        identities = _validate_manifest(current)
        if not isinstance(prior, dict):
            raise RuntimeError("invalid previous pip dependency references")
        for name, identity in prior.items():
            if (not isinstance(identity, dict) or type(identity.get("path")) is not str
                    or _managed_package_path(name, identity.get("version"), identity["path"]) != identity["path"]
                    or identities.get(name) != identity):
                # ensure_requirements never replaces existing versions. A missing
                # or different prior version is not something rollback can guess.
                raise RuntimeError("previous pip dependency identity changed")
        updated = copy.deepcopy(current)
        orphans = []
        for name, entry in list(updated["packages"].items()):
            refs = entry["plugins"]
            if name in prior:
                if plugin_id not in refs:
                    refs.append(plugin_id)
                continue
            if plugin_id not in refs:
                continue
            entry["plugins"] = [ref for ref in refs if ref != plugin_id]
            if not entry["plugins"]:
                orphans.append(identities[name]["path"])
                del updated["packages"][name]
        # The authenticated A journal is still active. Clean only proven candidate
        # orphans before publishing their removal from the manifest, so death in
        # between leaves enough identity/ref information for startup to retry.
        _evict_orphan_imports(orphans)
        _bundled_versions.clear()
        _provided.clear()
        for path in orphans:
            try:
                if os.path.realpath(path) == path and os.path.isdir(path):
                    shutil.rmtree(path)
            except OSError as exc:
                # Unregistered cache contents do not block another version and
                # must never cause us to remove paths outside the managed root.
                print(f"[exteraless:pip] orphan cleanup failed: {exc}", file=sys.stderr)
        if updated != current:
            _manifest_cache = updated
            try:
                _save_manifest()
            except BaseException:
                _manifest_cache = current
                raise
        else:
            # A prior attempt may have published the manifest before a directory
            # sync failure. Do not let A finish without durable directory state.
            _sync_dir(_shared_libs_dir())


def _normalize(name: str) -> str:
    """PEP 503 normalization."""
    return re.sub(r"[-_.]+", "-", name).lower()


def _ensure_on_sys_path(path: str) -> None:
    with _lock:
        if path not in _sys_path_added:
            if path not in sys.path:
                sys.path.insert(0, path)
            _sys_path_added.add(path)


def restore_sys_path() -> None:
    """Re-add every already-installed package to sys.path (engine start)."""
    _require_host()
    global _startup_restore_attempted
    with _lock:
        migrate = not _startup_restore_attempted
        _startup_restore_attempted = True
        manifest = _load_manifest(strict=True)
        if migrate:
            with _mutation_scope():
                manifest = _migrate_relocated_manifest(manifest)
        else:
            _validate_manifest(manifest)
        for pkg_name, entry in list(manifest["packages"].items()):
            path = entry.get("path")
            if path and os.path.isdir(path):
                _ensure_on_sys_path(path)
                _evict_fallback_shims(pkg_name)


def _evict_fallback_shims(normalized_name: str) -> None:
    root = _IMPORT_ALIASES.get(normalized_name) or normalized_name.replace("-", "_")
    prefix = root + "."
    evicted = False
    for mod_name in list(sys.modules):
        if mod_name == root or mod_name.startswith(prefix):
            mod = sys.modules.get(mod_name)
            if getattr(mod, "_exteraless_shim", False):
                sys.modules.pop(mod_name, None)
                evicted = True
    if evicted:
        _importlib.invalidate_caches()


# PyPI resolution

def _fetch_pypi_json(normalized_name: str) -> dict:
    with _lock:
        cached = _pypi_cache.get(normalized_name)
    if cached is not None:
        return cached
    try:
        response = requests.get(_PYPI_JSON.format(normalized_name),
                                timeout=_HTTP_TIMEOUT)
    except requests.RequestException as e:
        raise RuntimeError(f"failed to reach PyPI for {normalized_name!r}: {e}")
    if response.status_code == 404:
        raise RuntimeError(f"Package not found: {normalized_name!r}")
    try:
        response.raise_for_status()
        data = response.json()
    except Exception as e:
        raise RuntimeError(f"bad PyPI response for {normalized_name!r}: {e}")
    with _lock:
        _pypi_cache[normalized_name] = data
    return data


#: Имя пакета не совпадает с именем модуля чаще, чем кажется.
_IMPORT_ALIASES = {
    "pillow": "PIL",
    "beautifulsoup4": "bs4",
    "pyyaml": "yaml",
    "python-dateutil": "dateutil",
    "msgpack-python": "msgpack",
    "opencv-python": "cv2",
    "scikit-learn": "sklearn",
    "protobuf": "google.protobuf",
    "pycryptodome": "Crypto",
    "pycryptodomex": "Cryptodome",
}


_bundled_versions = {}
_provided = set()


def bundled_version(name: str):
    """Версия пакета, вшитого в сборку приложения, или None.

    Chaquopy ставит часть колёс во время сборки — там же собираются нативные,
    которых на PyPI под Android нет вовсе. Ставить такое в рантайме не нужно
    и невозможно.
    """
    cached = _bundled_versions.get(name)
    if cached is not None:
        return cached
    from importlib.metadata import version as _version
    for candidate in (name, _normalize(name), name.replace("-", "_")):
        try:
            found = Version(_version(candidate))
        except Exception:
            continue
        _bundled_versions[name] = found
        return found
    return None


def is_provided(name: str) -> bool:
    """Есть ли пакет в сборке, даже если метаданные до него не достают.

    Chaquopy держит зависимости в своих архивах, и importlib.metadata видит
    их не всегда, — поэтому вторая попытка идёт по имени модуля.
    """
    if name in _provided:
        return True
    if bundled_version(name) is not None:
        _provided.add(name)
        return True
    import importlib.util
    key = _normalize(name)
    candidates = [_IMPORT_ALIASES.get(key), name.replace("-", "_"),
                  name.replace("-", "_").lower()]
    for candidate in candidates:
        if not candidate:
            continue
        try:
            spec = importlib.util.find_spec(candidate)
            if spec is not None and not getattr(spec.loader, "_is_fallback_shim", False):
                _provided.add(name)
                return True
        except Exception:
            continue
    return False


def _bundled_names() -> str:
    """Имена вшитых пакетов — для сообщения об ошибке."""
    try:
        from importlib.metadata import distributions
        names = sorted({d.metadata["Name"] for d in distributions()
                        if d.metadata and d.metadata["Name"]})
        return ", ".join(names)
    except Exception:
        return ""


def _pick_pure_wheel(pypi_data: dict, requirement: Requirement):
    """-> (Version, file dict) of the newest satisfying pure-Python wheel."""
    python_version = platform.python_version()
    best = None
    releases = pypi_data.get("releases") or {}
    for version_text, files in releases.items():
        try:
            version = Version(version_text)
        except _invalid_version():
            continue
        if not requirement.specifier.contains(version, prereleases=None):
            continue
        for file_info in files or []:
            filename = file_info.get("filename") or ""
            if file_info.get("packagetype") != "bdist_wheel" \
                    or not filename.endswith(_PURE_WHEEL_SUFFIXES):
                continue
            requires_python = file_info.get("requires_python")
            if requires_python:
                try:
                    if not SpecifierSet(requires_python).contains(python_version):
                        continue
                except Exception:
                    continue
            if best is None or version > best[0]:
                best = (version, file_info)
            break  # one pure wheel per release is enough
    if best is None:
        spec = str(requirement.specifier) or "(any version)"
        bundled = _bundled_names()
        raise RuntimeError(
            f"{requirement.name} {spec}: на Android ставятся только чисто "
            "питоновские пакеты, а у этого есть нативная часть — её собирают "
            "вместе с приложением, а не по требованию плагина."
            + (f" Уже вшиты: {bundled}." if bundled else ""))
    return best


_DEBUGPY_SKIP_SUFFIXES = (".pdb", ".exe", ".dll", ".pyd", ".dylib", ".c")


def _safe_extract(archive, target_dir: str, skip_suffixes=(),
                  max_bytes: int = None) -> None:
    if max_bytes is None:
        max_bytes = _MAX_UNPACKED_BYTES
    os.makedirs(target_dir, exist_ok=True)
    root = os.path.realpath(target_dir)
    if isinstance(archive, (bytes, bytearray)):
        archive = io.BytesIO(archive)
    with zipfile.ZipFile(archive) as zf:
        selected = []
        declared = 0
        for info in zf.infolist():
            member = info.filename
            normalized = os.path.normpath(member)
            if normalized.startswith("..") or os.path.isabs(normalized):
                raise RuntimeError(f"unsafe path in wheel archive: {member!r}")
            if skip_suffixes and not info.is_dir() and member.lower().endswith(skip_suffixes):
                continue
            destination = os.path.realpath(os.path.join(root, normalized))
            if destination != root and not destination.startswith(root + os.sep):
                raise RuntimeError(f"unsafe path in wheel archive: {member!r}")
            if not info.is_dir():
                declared += info.file_size
                if declared > max_bytes:
                    raise RuntimeError(
                        f"wheel archive unpacks to more than "
                        f"{max_bytes // (1024 * 1024)} MB")
            selected.append((info, destination))
        written = 0
        for info, destination in selected:
            if info.is_dir():
                os.makedirs(destination, exist_ok=True)
                continue
            os.makedirs(os.path.dirname(destination), exist_ok=True)
            with zf.open(info) as source, open(destination, "wb") as sink:
                while True:
                    chunk = source.read(_COPY_CHUNK)
                    if not chunk:
                        break
                    written += len(chunk)
                    if written > max_bytes:
                        raise RuntimeError(
                            f"wheel archive unpacks to more than "
                            f"{max_bytes // (1024 * 1024)} MB")
                    sink.write(chunk)


def _verify_digest(normalized_name: str, version: Version, file_info: dict,
                   actual: str) -> None:
    """Сверить sha256 с тем, что отдал индекс PyPI.

    Цифры нет — не повод отказывать (её нет у части старых релизов), но если
    она есть и не сходится, файл не наш и разворачивать его нельзя.
    """
    expected = (file_info.get("digests") or {}).get("sha256")
    if not expected:
        return
    if isinstance(actual, (bytes, bytearray)):
        actual = hashlib.sha256(actual).hexdigest()
    if actual != expected.lower():
        raise RuntimeError(
            f"sha256 mismatch for {normalized_name!r} {version}: "
            f"PyPI says {expected}, downloaded file is {actual}")


def _download_to(url: str, sink, normalized_name: str, version: Version) -> str:
    digest = hashlib.sha256()
    received = 0
    with requests.get(url, timeout=_HTTP_TIMEOUT * 2, stream=True) as response:
        response.raise_for_status()
        for chunk in response.iter_content(chunk_size=_COPY_CHUNK):
            if not chunk:
                continue
            received += len(chunk)
            # Проверяем по мере скачивания: заявленный размер PyPI может и
            # соврать, а память телефона кончится по-настоящему.
            if received > _MAX_WHEEL_BYTES:
                raise RuntimeError(
                    f"{normalized_name!r} {version} exceeds the "
                    f"{_MAX_WHEEL_BYTES // (1024 * 1024)} MB limit")
            digest.update(chunk)
            sink.write(chunk)
    return digest.hexdigest()


def _prune_stale_downloads(libs_dir: str) -> None:
    try:
        entries = os.listdir(libs_dir)
    except OSError:
        return
    deadline = time.time() - _STALE_DOWNLOAD_SECONDS
    for entry in entries:
        if not (entry.startswith(".download-") and entry.endswith(".whl")):
            continue
        path = os.path.join(libs_dir, entry)
        try:
            if os.path.getmtime(path) < deadline:
                os.unlink(path)
        except OSError:
            pass


def _download_and_install(normalized_name: str, version: Version, file_info: dict) -> str:
    url = file_info.get("url")
    if not url:
        raise RuntimeError(f"No pure-Python wheel found for {normalized_name!r} "
                           f"{version} (file entry has no download URL)")
    declared = file_info.get("size")
    if isinstance(declared, int) and declared > _MAX_WHEEL_BYTES:
        raise RuntimeError(
            f"{normalized_name!r} {version} is {declared // (1024 * 1024)} MB, "
            f"over the {_MAX_WHEEL_BYTES // (1024 * 1024)} MB limit")
    libs_dir = _shared_libs_dir()
    _prune_stale_downloads(libs_dir)
    tmp = tempfile.NamedTemporaryFile(dir=libs_dir, prefix=".download-",
                                      suffix=".whl", delete=False)
    tmp_path = tmp.name
    try:
        try:
            with tmp:
                actual = _download_to(url, tmp, normalized_name, version)
        except requests.RequestException as e:
            raise RuntimeError(f"failed to download {normalized_name!r} {version}: {e}")
        _verify_digest(normalized_name, version, file_info, actual)
        target = _managed_package_path(normalized_name, str(version))
        if os.path.lexists(target):
            # An abandoned unregistered wheel directory may remain after an earlier
            # crash or failed cleanup. Never overlay a new wheel on stale code.
            if not os.path.isdir(target) or os.path.islink(target):
                raise RuntimeError(f"invalid existing pip target for {normalized_name!r} {version}")
            try:
                shutil.rmtree(target)
            except OSError as e:
                raise RuntimeError(f"cannot clean previous pip target for {normalized_name!r} {version}") from e
            if os.path.lexists(target):
                raise RuntimeError(f"cannot clean previous pip target for {normalized_name!r} {version}")
        os.makedirs(os.path.dirname(target), exist_ok=True)
        # Reserve the clean directory exclusively under the pip mutation lock. If
        # something appeared after cleanup, mkdir fails instead of reusing its files.
        _managed_package_path(normalized_name, str(version), target)
        try:
            os.mkdir(target)
        except OSError as e:
            raise RuntimeError(f"cannot create clean pip target for {normalized_name!r} {version}") from e
        try:
            _safe_extract(tmp_path, target, skip_suffixes=_DEBUGPY_SKIP_SUFFIXES if normalized_name == "debugpy" else ())
        except Exception:
            # No ref or import path has been published. A failed cleanup only leaves
            # an unregistered cache; the next attempt must remove it completely.
            if os.path.realpath(target) == target and not os.path.islink(target):
                shutil.rmtree(target, ignore_errors=True)
            raise
        return target
    finally:
        try:
            os.unlink(tmp_path)
        except OSError:
            pass


# Public API

def ensure_requirements(plugin_id: str, requirements) -> None:
    """Install (or reuse) every PEP 508 requirement of *plugin_id*.

    Raises RuntimeError with a clear message on unresolvable requirements,
    missing pure-Python wheels or version conflicts with packages already
    installed for other plugins.
    """
    with _mutation_scope():
        _validate_manifest(_load_manifest(strict=True))
        _ensure_requirements_locked(plugin_id, requirements)


def _ensure_requirements_locked(plugin_id: str, requirements) -> None:
    if not requirements:
        return
    parsed = []
    for raw in requirements:
        try:
            requirement = Requirement(str(raw))
        except Exception as e:
            raise RuntimeError(f"invalid requirement {raw!r}: {e}")
        if requirement.marker is not None and not requirement.marker.evaluate():
            continue  # base marker support: python_version/sys_platform & co.
        parsed.append(requirement)

    for requirement in parsed:
        name = _normalize(requirement.name)
        with _lock:
            manifest = _load_manifest()
            existing = manifest["packages"].get(name)

        if existing is not None:
            installed = Version(existing["version"])
            if requirement.specifier.contains(installed, prereleases=True):
                with _lock:
                    plugins = existing.setdefault("plugins", [])
                    if plugin_id not in plugins:
                        plugins.append(plugin_id)
                        _save_manifest()
                if os.path.isdir(existing.get("path") or ""):
                    _ensure_on_sys_path(existing["path"])
                    _evict_fallback_shims(name)
                continue
            others = ", ".join(existing.get("plugins") or ()) or "other plugins"
            raise RuntimeError(
                f"Dependency conflict: {name} {existing['version']} is already "
                f"installed for {others}, but {plugin_id!r} requires "
                f"'{requirement}'")

        bundled = bundled_version(requirement.name)
        if bundled is not None:
            if not requirement.specifier.contains(bundled, prereleases=True):
                print(f"[exteraless:pip] {plugin_id!r} wants '{requirement}', "
                      f"the build ships {bundled} — using it anyway",
                      file=sys.stderr)
            continue
        if is_provided(requirement.name):
            print(f"[exteraless:pip] '{requirement}' is already in the build",
                  file=sys.stderr)
            continue

        pypi_data = _fetch_pypi_json(name)
        version, file_info = _pick_pure_wheel(pypi_data, requirement)
        path = _download_and_install(name, version, file_info)
        with _lock:
            manifest = _load_manifest()
            manifest["packages"][name] = {
                "version": str(version),
                "path": path,
                "plugins": [plugin_id],
            }
            _save_manifest()
        _ensure_on_sys_path(path)
        _evict_fallback_shims(name)


def remove_requirements(plugin_id: str) -> None:
    """Drop *plugin_id* from every package's refcount; remove orphans."""
    with _mutation_scope():
        manifest = _load_manifest(strict=True)
        identities = _validate_manifest(manifest)
        _bundled_versions.clear()
        _provided.clear()
        removed_paths = []
        for name in list(manifest["packages"]):
            entry = manifest["packages"][name]
            plugins = entry.setdefault("plugins", [])
            if plugin_id in plugins:
                plugins.remove(plugin_id)
            if not plugins:
                path = identities[name]["path"]
                if os.path.realpath(path) == path:
                    shutil.rmtree(path, ignore_errors=True)
                    removed_paths.append(path)
                del manifest["packages"][name]
        _save_manifest()
        _evict_orphan_imports(removed_paths)


def installed_packages() -> dict:
    """Snapshot of the manifest (name -> entry); for diagnostics/dev-server."""
    return json.loads(json.dumps(_load_manifest()["packages"]))
