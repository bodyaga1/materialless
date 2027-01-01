"""Elyx archive handling: refmap discovery, safe extraction, bundled wheels.

Archive layout of the .elyx container:
  - ZIP-compatible file (.elyx / .eaf / .elyx.zip / .eaf.zip)
  - refmap.yaml | refmap.yml | refmap.json at the archive root (first match wins)
  - all refmap paths are relative to the archive root

Installed layout (host plugins dir):
  <plugins_dir>/.elyx_extracted/<plugin_id>/<generation>/             extracted archive
  <plugins_dir>/elyx_local_libs/<plugin_id>/<generation>/<wheel-stem>/ extracted wheels

The content-addressed extraction subdir makes reloads safe: a changed archive
extracts to a fresh directory while the old one is removed after a successful
load.
"""

from __future__ import annotations

import contextlib
import hashlib
import json
import os
import re
import shutil
import stat
import struct
import tempfile
import uuid
import zipfile
from typing import Dict, List, Optional, Tuple

import yaml

from .errors import (
    ElyxArchiveError,
    ElyxArchiveReadError,
    MetainfoNotFoundError,
    RefmapError,
    RefmapNotFoundError,
)

REFMAP_CANDIDATES = ("refmap.yaml", "refmap.yml", "refmap.json")
METAINFO_CANDIDATES = ("metainfo.yaml", "metainfo.yml", "metainfo.json")

EXTRACTED_DIRNAME = ".elyx_extracted"
REFERENCE_DIRNAME = "ElyxPlugins"
LOCAL_LIBS_DIRNAME = "elyx_local_libs"
_COMPLETE_MARKER = ".elyx_complete"
_WHEEL_MARKER = ".elyx_wheel_complete"

# Extraction limits are intentionally generous for plugins (including bundled
# native libraries), but finite. ZIP metadata is checked before any member is
# read or written so a tiny archive cannot expand until it fills app storage.
MAX_ARCHIVE_MEMBERS = 4096
# ZipFile eagerly materializes the central directory, even before infolist() is called.
MAX_ARCHIVE_CENTRAL_DIRECTORY_BYTES = 8 * 1024 * 1024
MAX_ARCHIVE_UNCOMPRESSED_BYTES = 128 * 1024 * 1024
MAX_ARCHIVE_MEMBER_BYTES = 64 * 1024 * 1024


# ZIP basics

def _validate_archive(zf: zipfile.ZipFile) -> None:
    infos = zf.infolist()
    if len(infos) > MAX_ARCHIVE_MEMBERS:
        raise ElyxArchiveError(
            f"archive has {len(infos)} entries, over the "
            f"{MAX_ARCHIVE_MEMBERS} entry limit"
        )

    total_size = 0
    for info in infos:
        _check_member_safety(info.filename)
        if info.is_dir():
            continue
        if info.file_size > MAX_ARCHIVE_MEMBER_BYTES:
            raise ElyxArchiveError(
                f"archive member {info.filename!r} expands to "
                f"{info.file_size} bytes, over the "
                f"{MAX_ARCHIVE_MEMBER_BYTES} byte per-file limit"
            )
        total_size += info.file_size
        if total_size > MAX_ARCHIVE_UNCOMPRESSED_BYTES:
            raise ElyxArchiveError(
                f"archive expands to more than "
                f"{MAX_ARCHIVE_UNCOMPRESSED_BYTES} bytes"
            )


def _preflight_directory(handle) -> None:
    """Bound the physical central directory before ZipFile constructs any ZipInfo.

    Match CPython's EOCD choice and address calculation for the conventional
    single-disk ZIP/ZIP64 subset. In particular, do not trust declared counts,
    search around an invalid last EOCD, or allocate the declared directory.
    """
    handle.seek(0, os.SEEK_END)
    file_size = handle.tell()
    if file_size < 22:
        raise ElyxArchiveError("truncated ZIP end record")
    tail_size = min(file_size, 65535 + 22)
    handle.seek(file_size - tail_size)
    tail = handle.read(tail_size)
    if len(tail) != tail_size:
        raise ElyxArchiveError("truncated ZIP end record")
    signature = b"PK\x05\x06"
    # Preserve CPython's fast path for the final 22-byte record with no comment.
    if tail[-22:-18] == signature and tail[-2:] == b"\0\0":
        end_index = len(tail) - 22
    else:
        end_index = tail.rfind(signature)
    if end_index < 0 or len(tail) - end_index < 22:
        raise ElyxArchiveError("missing or truncated ZIP end record")
    _, disk, directory_disk, disk_count, count, size, offset, comment_size = struct.unpack_from(
        "<4s4H2IH", tail, end_index)
    if end_index + 22 + comment_size != len(tail):
        raise ElyxArchiveError("invalid ZIP comment length")
    if disk != 0 or directory_disk != 0:
        raise ElyxArchiveError("multi-disk ZIP directory")
    directory_end = file_size - tail_size + end_index

    # CPython detects a ZIP64 locator even when the classic fields are not
    # saturated. Check the same locator, and require the fixed, contiguous
    # ZIP64 record supported by the runtime. Reject inconsistent interpretations.
    locator = b""
    if directory_end >= 20:
        handle.seek(directory_end - 20)
        locator = handle.read(20)
    if locator.startswith(b"PK\x06\x07"):
        if len(locator) != 20 or directory_end < 20 + 56:
            raise ElyxArchiveError("truncated ZIP64 locator")
        _, locator_disk, relative_end64, disks = struct.unpack("<4sIQI", locator)
        if locator_disk != 0 or disks != 1:
            raise ElyxArchiveError("multi-disk ZIP64 archive")
        directory_end -= 20 + 56
        handle.seek(directory_end)
        record = handle.read(56)
        if len(record) != 56 or not record.startswith(b"PK\x06\x06"):
            raise ElyxArchiveError("missing ZIP64 end record")
        (_, record_size, _, _, disk64, directory_disk64,
         disk_count64, count64, size64, offset64) = struct.unpack("<4sQ2H2I4Q", record)
        if (record_size != 44 or disk64 != 0 or directory_disk64 != 0
                or disk_count64 != count64 or relative_end64 != offset64 + size64
                or relative_end64 > directory_end):
            raise ElyxArchiveError("unsupported or inconsistent ZIP64 directory")
        # Recent CPython versions first inspect the locator's absolute address.
        # With prepended bytes this must not select a different ZIP64 end record.
        if relative_end64 < directory_end:
            handle.seek(relative_end64)
            if handle.read(4) == b"PK\x06\x06":
                raise ElyxArchiveError("ambiguous ZIP64 end record")
        if ((disk_count != 0xffff and disk_count != count64)
                or (count != 0xffff and count != count64)
                or (size != 0xffffffff and size != size64)
                or (offset != 0xffffffff and offset != offset64)):
            raise ElyxArchiveError("classic and ZIP64 directory metadata disagree")
        count, size, offset = count64, size64, offset64
    elif disk_count == 0xffff or count == 0xffff or size == 0xffffffff or offset == 0xffffffff:
        raise ElyxArchiveError("missing ZIP64 directory locator")
    elif disk_count != count:
        raise ElyxArchiveError("inconsistent ZIP directory count")

    if count > MAX_ARCHIVE_MEMBERS:
        raise ElyxArchiveError(
            f"archive has {count} entries, over the {MAX_ARCHIVE_MEMBERS} entry limit")
    if size > MAX_ARCHIVE_CENTRAL_DIRECTORY_BYTES:
        raise ElyxArchiveError("archive central directory exceeds byte limit")
    if size > directory_end or offset > directory_end - size or count * 46 > size:
        raise ElyxArchiveError("invalid ZIP central directory extent")

    # CPython derives the physical directory from its end and size, allowing
    # prepended archive bytes. Check that very span, not just the raw offset.
    directory_start = directory_end - size
    prefix = directory_start - offset
    position = directory_start
    actual_count = 0
    while position < directory_end:
        if directory_end - position < 46:
            raise ElyxArchiveError("truncated ZIP central directory header")
        handle.seek(position)
        header = handle.read(46)
        if len(header) != 46 or not header.startswith(b"PK\x01\x02"):
            raise ElyxArchiveError("invalid ZIP central directory signature")
        name_size, extra_size, member_comment_size, member_disk = struct.unpack_from("<4H", header, 28)
        record_size = 46 + name_size + extra_size + member_comment_size
        if not name_size or member_disk != 0 or record_size > directory_end - position:
            raise ElyxArchiveError("invalid ZIP central directory record")
        # Ordinary local-header offsets must resolve before the directory.
        # ZIP64 local offsets are checked by the existing ZipFile parser.
        local_offset = struct.unpack_from("<I", header, 42)[0]
        if local_offset != 0xffffffff and prefix + local_offset + 30 > directory_start:
            raise ElyxArchiveError("invalid ZIP local header offset")
        actual_count += 1
        if actual_count > MAX_ARCHIVE_MEMBERS:
            raise ElyxArchiveError(f"archive exceeds the {MAX_ARCHIVE_MEMBERS} entry limit")
        if actual_count > count:
            raise ElyxArchiveError("ZIP central directory count mismatch")
        position += record_size
    if position != directory_end or actual_count != count:
        raise ElyxArchiveError("ZIP central directory count or extent mismatch")


@contextlib.contextmanager
def open_archive(path) -> Iterator[zipfile.ZipFile]:
    """Open bounded ZIP metadata on one seekable handle; never reopen the path."""
    with contextlib.ExitStack() as stack:
        try:
            # ZipFile does not own a caller-provided handle. Preserve that
            # behavior; the stack closes only handles opened here.
            handle = stack.enter_context(open(path, "rb")) if isinstance(path, (str, bytes, os.PathLike)) else path
            _preflight_directory(handle)
            archive = stack.enter_context(zipfile.ZipFile(handle))
        except zipfile.BadZipFile as e:
            raise ElyxArchiveError(f"{path!r} is not a valid ZIP/Elyx archive: {e}")
        except OSError as e:
            raise ElyxArchiveReadError(f"cannot read archive {path!r}: {e}") from e
        _validate_archive(archive)
        yield archive


def archive_digest(path: str) -> str:
    """SHA-256 of the archive file; used as the content-addressed stamp."""
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def read_member(zf: zipfile.ZipFile, name: str) -> bytes:
    # Metadata must be readable from the reviewed archive without a password.
    # Inspect the exact member's ZIP entry before read(): zipfile reports these
    # declared unsupported formats as RuntimeError/NotImplementedError, which
    # are otherwise indistinguishable from unavailable decompression or I/O.
    try:
        info = zf.getinfo(name)
    except KeyError:
        info = None
    if info is None:
        # This specific missing-entry lookup is a proven format failure, not
        # an unexpected KeyError from inside decompression.
        raise ElyxArchiveError(f"archive member {name!r} not found")
    if info.flag_bits & ((1 << 0) | (1 << 6)):
        raise ElyxArchiveError(f"archive metadata member {name!r} is encrypted; password-protected metadata is unsupported")
    if info.flag_bits & (1 << 5):
        raise ElyxArchiveError(f"archive metadata member {name!r} uses unsupported ZIP patched data")
    if info.compress_type not in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED,
                                  zipfile.ZIP_BZIP2, zipfile.ZIP_LZMA):
        raise ElyxArchiveError(f"archive metadata member {name!r} uses unsupported ZIP compression {info.compress_type}")
    # Missing support modules, read errors and resource failures still flow to
    # the metadata reader as indeterminate. Do not blanket-convert exceptions.
    return zf.read(info)


def _root_names(zf: zipfile.ZipFile) -> set:
    """Names living directly at the archive root."""
    names = set()
    for info in zf.infolist():
        entry = info.filename
        if "/" not in entry.strip("/"):
            names.add(entry.strip("/"))
    return names


def find_refmap_member(zf: zipfile.ZipFile) -> str:
    roots = _root_names(zf)
    for candidate in REFMAP_CANDIDATES:
        if candidate in roots:
            return candidate
    raise RefmapNotFoundError(
        "refmap not found: the archive root must contain one of "
        + ", ".join(REFMAP_CANDIDATES)
        + " (zip the project *contents*, not a wrapper directory)"
    )


def find_metainfo_member(zf: zipfile.ZipFile, refmap: Dict[str, str]) -> str:
    """Metainfo location: explicit refmap pointer, else root auto-discovery."""
    declared = refmap.get("metainfo")
    if declared:
        name = str(declared).strip("/")
        if name in zf.namelist():
            return name
        raise ElyxArchiveError(
            f"metainfo file {declared!r} declared in refmap does not exist in the archive"
        )
    roots = _root_names(zf)
    for candidate in METAINFO_CANDIDATES:
        if candidate in roots:
            return candidate
    raise MetainfoNotFoundError(
        "metainfo not found: declare `metainfo: <path>` in the refmap or place "
        + "/".join(METAINFO_CANDIDATES)
        + " at the archive root"
    )


# refmap parsing

def parse_refmap(name: str, data: bytes) -> Dict[str, str]:
    """Parse a refmap file (YAML or JSON by extension) into a str->str mapping."""
    text = data.decode("utf-8")
    try:
        if name.endswith(".json"):
            parsed = json.loads(text)
        else:
            parsed = yaml.safe_load(text)
    except Exception as e:
        raise RefmapError(f"cannot parse {name}: {type(e).__name__}: {e}")
    if not isinstance(parsed, dict) or not parsed:
        raise RefmapError(f"{name} must contain a non-empty mapping of paths")
    refmap: Dict[str, str] = {}
    for key, value in parsed.items():
        if value is None:
            continue
        if not isinstance(value, str):
            # Builder-only keys may carry non-string values in the future;
            # keep them stringified so the runtime mapping stays simple.
            value = str(value)
        refmap[str(key)] = value
    return refmap


def load_refmap(zf: zipfile.ZipFile) -> Dict[str, str]:
    member = find_refmap_member(zf)
    return parse_refmap(member, read_member(zf, member))


# Safe extraction

def _check_member_safety(name: str) -> None:
    """Reject absolute paths and path traversal (zip-slip) in member names."""
    normalized = name.replace("\\", "/")
    if normalized.startswith("/") or (len(normalized) > 1 and normalized[1] == ":"):
        raise ElyxArchiveError(f"unsafe absolute path in archive: {name!r}")
    if any(part == ".." for part in normalized.split("/")):
        raise ElyxArchiveError(f"path traversal in archive member: {name!r}")


_EXTRACT_CHUNK = 64 * 1024


def _safe_extract(zf: zipfile.ZipFile, dest: str) -> None:
    _validate_archive(zf)
    root = os.path.realpath(dest)
    total = 0
    for info in zf.infolist():
        parts = [part for part in info.filename.replace("\\", "/").split("/")
                 if part and part != "."]
        if not parts:
            continue
        target = os.path.realpath(os.path.join(root, *parts))
        if target != root and not target.startswith(root + os.sep):
            raise ElyxArchiveError(f"path traversal in archive member: {info.filename!r}")
        if info.is_dir():
            os.makedirs(target, exist_ok=True)
            continue
        os.makedirs(os.path.dirname(target), exist_ok=True)
        written = 0
        with zf.open(info) as source, open(target, "wb") as sink:
            while True:
                chunk = source.read(_EXTRACT_CHUNK)
                if not chunk:
                    break
                written += len(chunk)
                total += len(chunk)
                if written > MAX_ARCHIVE_MEMBER_BYTES:
                    raise ElyxArchiveError(
                        f"archive member {info.filename!r} expands past the "
                        f"{MAX_ARCHIVE_MEMBER_BYTES} byte per-file limit"
                    )
                if total > MAX_ARCHIVE_UNCOMPRESSED_BYTES:
                    raise ElyxArchiveError(
                        f"archive expands to more than "
                        f"{MAX_ARCHIVE_UNCOMPRESSED_BYTES} bytes"
                    )
                sink.write(chunk)


@contextlib.contextmanager
def verified_archive_snapshot(path: str, plugins_dir: str):
    """Spool one bounded immutable ZIP snapshot for hash, metadata, extraction."""
    digest = hashlib.sha256()
    total = 0
    # The compressed archive may include ZIP headers and compression overhead.
    max_bytes = MAX_ARCHIVE_UNCOMPRESSED_BYTES + 32 * 1024 * 1024
    with tempfile.SpooledTemporaryFile(max_size=1024 * 1024, dir=plugins_dir) as snapshot:
        with open(path, "rb") as source:
            for chunk in iter(lambda: source.read(65536), b""):
                total += len(chunk)
                if total > max_bytes:
                    raise ElyxArchiveError("archive exceeds compressed size limit")
                digest.update(chunk)
                snapshot.write(chunk)
        snapshot.seek(0)
        with open_archive(snapshot) as zf:
            yield zf, digest.hexdigest()


def _checked_artifact_base(plugins_dir: str, parent: str, plugin_id: str) -> str:
    if not plugin_id or plugin_id in (".", "..") or os.path.basename(plugin_id) != plugin_id:
        raise ElyxArchiveError("invalid plugin artifact identity")
    root = os.path.realpath(plugins_dir)
    parent_path = os.path.join(root, parent)
    base = os.path.join(parent_path, plugin_id)
    if os.path.realpath(parent_path) != parent_path or os.path.realpath(base) != base:
        raise ElyxArchiveError("plugin artifact root must not be a symlink")
    os.makedirs(base, exist_ok=True)
    if os.path.realpath(parent_path) != parent_path or os.path.realpath(base) != base:
        raise ElyxArchiveError("plugin artifact root must not be a symlink")
    return base


def _valid_generation(digest: str, generation: str) -> bool:
    return bool(re.fullmatch(r"[0-9a-f]{64}", digest) and (
        generation == digest[:16] or re.fullmatch(re.escape(digest) + r"-[0-9a-f]{32}", generation)))


def committed_generation(value: Optional[str], digest: str) -> Optional[str]:
    """Signed host pointer is digest:generation, never a caller-supplied path."""
    if not value or ":" not in value:
        return None
    stored, generation = value.split(":", 1)
    return generation if stored == digest and _valid_generation(digest, generation) else None


def _safe_generation_tree(root: str) -> bool:
    """Never reuse a generation with a link to mutable external code/data."""
    try:
        if os.path.islink(root) or os.path.realpath(root) != root or not os.path.isdir(root):
            return False
        def failed(error):
            raise error
        for parent, directories, files in os.walk(root, followlinks=False, onerror=failed):
            for name in directories:
                if os.path.islink(os.path.join(parent, name)):
                    return False
            for name in files:
                item = os.lstat(os.path.join(parent, name))
                if not stat.S_ISREG(item.st_mode) or item.st_nlink != 1:
                    return False
        return True
    except OSError:
        return False


def _complete_generation(dest: str, digest: str) -> bool:
    if not _safe_generation_tree(dest):
        return False
    marker = os.path.join(dest, _COMPLETE_MARKER)
    try:
        if os.path.islink(marker) or os.stat(marker).st_nlink != 1:
            return False
        with open(marker, "r", encoding="ascii") as handle:
            return handle.read(65) == digest
    except (OSError, UnicodeError):
        return False


def extract_archive(path: str, plugins_dir: str, plugin_id: str, *, snapshot=None,
                    fresh=False, committed=None) -> Tuple[str, str]:
    """Select committed generation for ordinary reload, or fresh isolated one.

    Fresh candidate/experimental loads never replace a previous extraction,
    even when identical archive bytes have a different live-synced tree.
    Legacy digest directories remain readable/migratable for ordinary reload.
    """
    digest = archive_digest(path) if snapshot is None else snapshot[1]
    base = _checked_artifact_base(plugins_dir, EXTRACTED_DIRNAME, plugin_id)
    generation = committed_generation(committed, digest)
    if not fresh:
        # Never choose abandoned trial generations by scanning the directory.
        selected = generation or digest[:16]
        dest = os.path.join(base, selected)
        if _complete_generation(dest, digest):
            _link_reference_dir(plugins_dir, plugin_id, dest)
            return digest, dest
        # First ordinary extraction keeps the legacy deterministic directory;
        # invalid/missing committed generation is rebuilt under a new name.
        generation = digest[:16] if generation is None and not os.path.lexists(dest) else None
    else:
        generation = None
    if generation is None:
        generation = digest + "-" + uuid.uuid4().hex
    dest = os.path.join(base, generation)
    if os.path.lexists(dest):
        raise ElyxArchiveError("plugin artifact generation already exists")
    tmp = tempfile.mkdtemp(prefix=".trial-", dir=base)
    try:
        if snapshot is None:
            with open_archive(path) as zf:
                _safe_extract(zf, tmp)
        else:
            _safe_extract(snapshot[0], tmp)
        marker = os.path.join(tmp, _COMPLETE_MARKER)
        if os.path.lexists(marker):
            raise ElyxArchiveError("archive contains a reserved completion marker")
        with open(marker, "x", encoding="ascii") as handle:
            handle.write(digest)
            handle.flush()
            os.fsync(handle.fileno())
        os.rename(tmp, dest)
    except BaseException:
        shutil.rmtree(tmp, ignore_errors=True)
        raise
    _link_reference_dir(plugins_dir, plugin_id, dest)
    return digest, dest


def reviewed_executable_hashes(zf, extract_dir: str, refmap, wheel_dirs):
    """Expected source/bytecode hashes derived from the approved archive bytes."""
    hashes = {}
    total = 0
    def members(container, root):
        nonlocal total
        _validate_archive(container)
        for info in container.infolist():
            if info.is_dir() or not info.filename.endswith((".py", ".pyc", ".json", ".yml", ".yaml", ".txt")):
                continue
            total += info.file_size
            if total > MAX_ARCHIVE_UNCOMPRESSED_BYTES:
                raise ElyxArchiveError("reviewed executable files exceed aggregate size limit")
            target = os.path.realpath(os.path.join(root, info.filename))
            if target in hashes or os.path.commonpath((os.path.realpath(root), target)) != os.path.realpath(root):
                raise ElyxArchiveError("ambiguous reviewed executable path")
            digest = hashlib.sha256()
            with container.open(info) as handle:
                for chunk in iter(lambda: handle.read(65536), b""):
                    digest.update(chunk)
            hashes[target] = digest.hexdigest()
    members(zf, extract_dir)
    declared = refmap.get("wheels")
    if declared:
        prefix = declared.strip("/") + "/"
        destinations = {os.path.basename(path): path for path in wheel_dirs}
        for info in zf.infolist():
            tail = info.filename[len(prefix):] if info.filename.startswith(prefix) else ""
            if not tail.endswith(".whl") or "/" in tail:
                continue
            dest = destinations.get(os.path.splitext(tail)[0])
            if dest is None:
                raise ElyxArchiveError("reviewed wheel extraction is missing")
            with tempfile.SpooledTemporaryFile(max_size=1024 * 1024, dir=os.path.dirname(extract_dir)) as wheel:
                with zf.open(info) as source:
                    shutil.copyfileobj(source, wheel, 65536)
                wheel.seek(0)
                with open_archive(wheel) as nested:
                    members(nested, dest)
    return hashes


def reference_dir(plugins_dir: str, plugin_id: str) -> str:
    return os.path.join(plugins_dir, REFERENCE_DIRNAME, plugin_id)


def module_root(plugins_dir: str, plugin_id: str, extract_dir: str) -> str:
    link = reference_dir(plugins_dir, plugin_id)
    try:
        if os.path.realpath(link) == os.path.realpath(extract_dir):
            return link
    except OSError:
        pass
    return extract_dir


def _link_reference_dir(plugins_dir: str, plugin_id: str, dest: str) -> None:
    link = reference_dir(os.path.realpath(plugins_dir), plugin_id)
    parent = os.path.dirname(link)
    if os.path.realpath(parent) != parent:
        raise ElyxArchiveError("plugin reference root must not be a symlink")
    os.makedirs(parent, exist_ok=True)
    if os.path.realpath(parent) != parent:
        raise ElyxArchiveError("plugin reference root must not be a symlink")
    try:
        if os.path.realpath(link) == os.path.realpath(dest):
            return
        tmp_link = link + f".tmp{os.getpid()}"
        _drop_path(tmp_link)
        os.symlink(dest, tmp_link)
        os.replace(tmp_link, link)
    except OSError:
        _drop_path(link)
        try:
            shutil.copytree(dest, link)
        except OSError:
            pass


def _drop_path(path: str) -> None:
    if os.path.islink(path) or os.path.isfile(path):
        try:
            os.unlink(path)
        except OSError:
            pass
    else:
        shutil.rmtree(path, ignore_errors=True)


def cleanup_stale_generations(plugins_dir: str, plugin_id: str, digest: str, generation: str) -> None:
    """Only after successful non-trial load and durable pointer publication."""
    if not _valid_generation(digest, generation):
        raise ElyxArchiveError("invalid committed artifact generation")
    for parent in (EXTRACTED_DIRNAME, LOCAL_LIBS_DIRNAME):
        base = _checked_artifact_base(plugins_dir, parent, plugin_id)
        for entry in os.listdir(base):
            if entry != generation:
                _drop_path(os.path.join(base, entry))


def purge_plugin_dirs(plugins_dir: str, plugin_id: str) -> None:
    """Remove every on-disk artifact of a plugin (used by uninstall)."""
    if not plugin_id or plugin_id in (".", "..") or os.path.basename(plugin_id) != plugin_id:
        raise ElyxArchiveError("invalid plugin artifact identity")
    root = os.path.realpath(plugins_dir)
    for parent in (EXTRACTED_DIRNAME, LOCAL_LIBS_DIRNAME, REFERENCE_DIRNAME):
        artifact_parent = os.path.join(root, parent)
        if os.path.realpath(artifact_parent) != artifact_parent:
            continue  # never delete via a compromised intermediate symlink
        _drop_path(os.path.join(artifact_parent, plugin_id))


# Bundled wheels

def process_wheels(extract_dir: str, refmap: Dict[str, str],
                   plugins_dir: str, plugin_id: str, *, fresh=False, approved_snapshot=None) -> List[str]:
    """Extract bundled .whl files into plugin-local lib storage.

    Each extraction generation owns its wheel directories. A same-stem wheel
    from another archive or a failed trial can never be reused or overwritten.
    Live-sync reload of one generation also checks each wheel's content digest.

    Returns the list of extracted wheel directories (to be appended to the
    plugin's namespace search path — never to global sys.path).
    """
    declared = refmap.get("wheels")
    wheel_members = {}
    if not declared:
        wheels: List[str] = []
    else:
        wheels_dir = os.path.join(extract_dir, declared.strip("/"))
        if not os.path.isdir(wheels_dir):
            raise ElyxArchiveError(
                f"wheels directory {declared!r} declared in refmap does not exist"
            )
        if approved_snapshot is not None:
            prefix = declared.strip("/") + "/"
            for info in approved_snapshot.infolist():
                tail = info.filename[len(prefix):] if info.filename.startswith(prefix) else ""
                if not tail.endswith(".whl") or "/" in tail or info.is_dir():
                    continue
                if tail in wheel_members:
                    raise ElyxArchiveError("ambiguous reviewed wheel entry")
                wheel_members[tail] = info
            wheels = sorted(os.path.join(wheels_dir, name) for name in wheel_members)
        else:
            wheels = sorted(
                os.path.join(wheels_dir, name)
                for name in os.listdir(wheels_dir)
                if name.endswith(".whl")
                and os.path.isfile(os.path.join(wheels_dir, name))
            )

    extraction_base = _checked_artifact_base(plugins_dir, EXTRACTED_DIRNAME, plugin_id)
    extract_dir = os.path.abspath(extract_dir)
    generation = os.path.basename(extract_dir)
    if os.path.dirname(extract_dir) != extraction_base or os.path.realpath(extract_dir) != extract_dir:
        raise ElyxArchiveError("invalid wheel extraction generation")
    try:
        with open(os.path.join(extract_dir, _COMPLETE_MARKER), "r", encoding="ascii") as marker:
            archive_hash = marker.read(65)
        if not _valid_generation(archive_hash, generation):
            raise ElyxArchiveError("invalid wheel extraction generation marker")
    except (OSError, UnicodeError) as e:
        raise ElyxArchiveError("wheel extraction generation marker unavailable") from e
    libs_base = _checked_artifact_base(plugins_dir, LOCAL_LIBS_DIRNAME, plugin_id)
    libs_root = os.path.join(libs_base, generation)
    if os.path.realpath(libs_root) != libs_root:
        raise ElyxArchiveError("wheel generation must not be a symlink")
    if wheels:
        os.makedirs(libs_root, exist_ok=True)
        if os.path.realpath(libs_root) != libs_root:
            raise ElyxArchiveError("wheel generation must not be a symlink")
    expected_stems = {os.path.splitext(os.path.basename(w))[0] for w in wheels}
    extracted: List[str] = []
    for wheel_path in wheels:
        stem = os.path.splitext(os.path.basename(wheel_path))[0]
        if not stem or stem in (".", ".."):
            raise ElyxArchiveError("invalid wheel name")
        dest = os.path.join(libs_root, stem)
        marker = os.path.join(dest, _WHEEL_MARKER)
        # Snapshot exact wheel bytes once for both digest and extraction.
        with tempfile.SpooledTemporaryFile(max_size=1024 * 1024, dir=libs_root) as wheel:
            digest = hashlib.sha256()
            source = (approved_snapshot.open(wheel_members[os.path.basename(wheel_path)])
                      if approved_snapshot is not None else open(wheel_path, "rb"))
            with source:
                size = 0
                for chunk in iter(lambda: source.read(65536), b""):
                    size += len(chunk)
                    if size > MAX_ARCHIVE_MEMBER_BYTES:
                        raise ElyxArchiveError("bundled wheel exceeds size limit")
                    digest.update(chunk)
                    wheel.write(chunk)
            wheel_digest = digest.hexdigest()
            complete = False
            try:
                if not fresh and _safe_generation_tree(dest) and not os.path.islink(marker) and os.stat(marker).st_nlink == 1:
                    with open(marker, "r", encoding="ascii") as handle:
                        complete = handle.read(65) == wheel_digest
            except (OSError, UnicodeError):
                pass
            if not complete:
                tmp = tempfile.mkdtemp(prefix=".wheel-", dir=libs_root)
                try:
                    wheel.seek(0)
                    with open_archive(wheel) as zf:
                        _safe_extract(zf, tmp)
                    complete_marker = os.path.join(tmp, _WHEEL_MARKER)
                    if os.path.lexists(complete_marker):
                        raise ElyxArchiveError("wheel contains a reserved completion marker")
                    with open(complete_marker, "x", encoding="ascii") as handle:
                        handle.write(wheel_digest)
                        handle.flush()
                        os.fsync(handle.fileno())
                    # Only this generation is touched, after its replacement
                    # wheel is complete. Other generations remain available.
                    _drop_path(dest)
                    os.rename(tmp, dest)
                except Exception:
                    shutil.rmtree(tmp, ignore_errors=True)
                    raise ElyxArchiveError(f"cannot extract bundled wheel {os.path.basename(wheel_path)!r}")
        extracted.append(dest)

    # Stale wheels in the same generation are live-sync artifacts; other
    # generations are never pruned here, including the rollback source.
    if os.path.isdir(libs_root):
        for entry in os.listdir(libs_root):
            if entry not in expected_stems:
                _drop_path(os.path.join(libs_root, entry))

    return extracted
