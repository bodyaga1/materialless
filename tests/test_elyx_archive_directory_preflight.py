"""Bound central-directory allocation before opening untrusted archive metadata."""

import importlib
import io
import struct
import sys
import zipfile

import pytest

import corpus


EOCD = b"PK\x05\x06"
CENTRAL = b"PK\x01\x02"
ZIP64_END = b"PK\x06\x06"
ZIP64_LOCATOR = b"PK\x06\x07"


@pytest.fixture
def archive_module():
    pytest.importorskip("yaml")
    if corpus.PYTHON_ROOT not in sys.path:
        sys.path.insert(0, corpus.PYTHON_ROOT)
    return importlib.import_module("elyx_runtime.archive")


def write_archive(path, count, comment=b""):
    with zipfile.ZipFile(path, "w") as archive:
        for index in range(count):
            archive.writestr(f"member-{index}.txt", b"")
        archive.comment = comment


def archive_bytes(path):
    data = bytearray(path.read_bytes())
    end = data.rfind(EOCD)
    assert end >= 0
    size, offset = struct.unpack_from("<II", data, end + 12)
    return data, end, size, offset


def write_zip64(path, count, monkeypatch):
    # Force real ZIP64 end records in a small ordinary fixture; do not allocate
    # a GiB-sized payload or depend on a particular Python version's count threshold.
    with monkeypatch.context() as patch:
        patch.setattr(zipfile, "ZIP64_LIMIT", 64)
        write_archive(path, count)
    data = path.read_bytes()
    assert ZIP64_END in data and ZIP64_LOCATOR in data


def assert_rejected_before_zipfile(archive_module, monkeypatch, path):
    attempts = []

    def forbidden_constructor(self, *args, **kwargs):
        attempts.append(args)
        pytest.fail("ZipFile constructor entered before directory preflight rejection")

    monkeypatch.setattr(zipfile.ZipFile, "__init__", forbidden_constructor)
    with pytest.raises(archive_module.ElyxArchiveError):
        with archive_module.open_archive(str(path)):
            pytest.fail("invalid archive admitted")
    assert not attempts


def test_preflight_actual_limit_plus_one(archive_module, monkeypatch, tmp_path):
    path = tmp_path / "too-many.elyx"
    # Real production threshold, far smaller than a memory-stress fixture.
    write_archive(path, archive_module.MAX_ARCHIVE_MEMBERS + 1)
    assert_rejected_before_zipfile(archive_module, monkeypatch, path)


@pytest.mark.parametrize("actual,limit", [(5, 3), (3, 5)])
def test_preflight_forged_low_declared_count(archive_module, monkeypatch, tmp_path, actual, limit):
    path = tmp_path / "false-count.elyx"
    write_archive(path, actual)
    data, end, _, _ = archive_bytes(path)
    # Both classic counts claim 1, though actual directory has more headers.
    struct.pack_into("<HH", data, end + 8, 1, 1)
    path.write_bytes(data)
    monkeypatch.setattr(archive_module, "MAX_ARCHIVE_MEMBERS", limit)
    assert_rejected_before_zipfile(archive_module, monkeypatch, path)


def test_preflight_byte_cap_independent_of_entry_count(archive_module, monkeypatch, tmp_path):
    path = tmp_path / "large-directory.elyx"
    with zipfile.ZipFile(path, "w") as archive:
        member = zipfile.ZipInfo("member.txt")
        member.comment = b"x" * 256
        archive.writestr(member, b"")
    _, _, directory_size, _ = archive_bytes(path)
    # A single legal member can carry substantial variable-length metadata.
    monkeypatch.setattr(archive_module, "MAX_ARCHIVE_CENTRAL_DIRECTORY_BYTES",
                        directory_size - 1, raising=False)
    assert_rejected_before_zipfile(archive_module, monkeypatch, path)


@pytest.mark.parametrize("field_offset", [28, 30, 32], ids=["name", "extra", "comment"])
def test_preflight_rejects_variable_length_crossing_directory_end(
        archive_module, monkeypatch, tmp_path, field_offset):
    path = tmp_path / "bad-length.elyx"
    write_archive(path, 1)
    data, _, _, offset = archive_bytes(path)
    assert data[offset:offset + 4] == CENTRAL
    struct.pack_into("<H", data, offset + field_offset, 0xffff)
    path.write_bytes(data)
    assert_rejected_before_zipfile(archive_module, monkeypatch, path)


def test_preflight_rejects_truncated_fixed_header(archive_module, monkeypatch, tmp_path):
    path = tmp_path / "truncated.elyx"
    directory = CENTRAL + bytes(41)  # 45 < fixed 46-byte header
    eocd = struct.pack("<4s4H2IH", EOCD, 0, 0, 1, 1, len(directory), 0, 0)
    path.write_bytes(directory + eocd)
    assert_rejected_before_zipfile(archive_module, monkeypatch, path)


@pytest.mark.parametrize("case", ["signature", "directory-size", "directory-offset",
                                  "comment-length", "split-disk"])
def test_preflight_rejects_malformed_directory_or_eocd(
        archive_module, monkeypatch, tmp_path, case):
    path = tmp_path / "bad-directory.elyx"
    write_archive(path, 2)
    data, end, _, offset = archive_bytes(path)
    if case == "signature":
        data[offset:offset + 4] = b"BAD!"
    elif case == "directory-size":
        struct.pack_into("<I", data, end + 12, 0x7ffffff0)
    elif case == "directory-offset":
        struct.pack_into("<I", data, end + 16, 0x7ffffff0)
    elif case == "comment-length":
        struct.pack_into("<H", data, end + 20, 1)
    else:
        struct.pack_into("<H", data, end + 4, 1)
    path.write_bytes(data)
    assert_rejected_before_zipfile(archive_module, monkeypatch, path)


def test_preflight_zip64_forged_declared_count(archive_module, monkeypatch, tmp_path):
    path = tmp_path / "zip64-false-count.elyx"
    write_zip64(path, 5, monkeypatch)
    data, end, _, _ = archive_bytes(path)
    end64 = data.rfind(ZIP64_END)
    assert data[end - 20:end - 16] == ZIP64_LOCATOR
    struct.pack_into("<QQ", data, end64 + 24, 1, 1)
    struct.pack_into("<HH", data, end + 8, 1, 1)
    path.write_bytes(data)
    monkeypatch.setattr(archive_module, "MAX_ARCHIVE_MEMBERS", 3)
    assert_rejected_before_zipfile(archive_module, monkeypatch, path)


def test_preflight_zip64_locator_multidisk(archive_module, monkeypatch, tmp_path):
    path = tmp_path / "zip64-split.elyx"
    write_zip64(path, 2, monkeypatch)
    data, end, _, _ = archive_bytes(path)
    locator = end - 20
    assert data[locator:locator + 4] == ZIP64_LOCATOR
    struct.pack_into("<I", data, locator + 16, 2)
    path.write_bytes(data)
    assert_rejected_before_zipfile(archive_module, monkeypatch, path)


@pytest.mark.parametrize("count,comment", [(0, b""), (2, b""), (2, b"x" * 65535)])
def test_preflight_valid_ordinary_archive_and_exact_limits(
        archive_module, monkeypatch, tmp_path, count, comment):
    path = tmp_path / "valid.elyx"
    write_archive(path, count, comment)
    _, _, directory_size, _ = archive_bytes(path)
    monkeypatch.setattr(archive_module, "MAX_ARCHIVE_MEMBERS", max(count, 1))
    monkeypatch.setattr(archive_module, "MAX_ARCHIVE_CENTRAL_DIRECTORY_BYTES",
                        max(directory_size, 1), raising=False)
    calls = []
    original = zipfile.ZipFile.__init__

    def observe_constructor(self, *args, **kwargs):
        calls.append(True)
        return original(self, *args, **kwargs)

    monkeypatch.setattr(zipfile.ZipFile, "__init__", observe_constructor)
    with archive_module.open_archive(str(path)) as opened:
        assert len(opened.infolist()) == count
        if count:
            assert opened.read("member-0.txt") == b""
    assert calls == [True]


def test_preflight_valid_small_zip64_archive(archive_module, monkeypatch, tmp_path):
    path = tmp_path / "small-zip64.elyx"
    write_zip64(path, 3, monkeypatch)
    with archive_module.open_archive(str(path)) as opened:
        assert len(opened.infolist()) == 3
        assert opened.read("member-2.txt") == b""


@pytest.mark.parametrize("operation", ["extract-local", "extract-approved", "reviewed-hashes"])
def test_bundled_wheel_uses_directory_preflight(archive_module, monkeypatch, tmp_path, operation):
    wheel = tmp_path / "synthetic.whl"
    write_archive(wheel, 3)
    plugin = tmp_path / "synthetic.elyx"
    with zipfile.ZipFile(plugin, "w") as outer:
        outer.write(wheel, "wheels/synthetic.whl")
    plugins_dir = tmp_path / "plugins"
    plugins_dir.mkdir()
    refmap = {"wheels": "wheels"}
    attempts = []

    def forbidden_constructor(self, *args, **kwargs):
        attempts.append(args)
        pytest.fail("bundled wheel skipped directory preflight")

    with archive_module.verified_archive_snapshot(str(plugin), str(plugins_dir)) as snapshot:
        _, extract_dir = archive_module.extract_archive(
            str(plugin), str(plugins_dir), "synthetic", snapshot=snapshot, fresh=True)
        monkeypatch.setattr(archive_module, "MAX_ARCHIVE_MEMBERS", 2)
        monkeypatch.setattr(zipfile.ZipFile, "__init__", forbidden_constructor)
        if operation == "reviewed-hashes":
            with pytest.raises(archive_module.ElyxArchiveError, match="entry limit"):
                archive_module.reviewed_executable_hashes(
                    snapshot[0], extract_dir, refmap, [str(tmp_path / "synthetic")])
        else:
            approved = snapshot[0] if operation == "extract-approved" else None
            with pytest.raises(archive_module.ElyxArchiveError, match="cannot extract bundled wheel"):
                archive_module.process_wheels(extract_dir, refmap, str(plugins_dir), "synthetic",
                                              fresh=True, approved_snapshot=approved)
    assert not attempts


def test_preflight_cannot_scan_back_past_false_eocd_in_comment(
        archive_module, monkeypatch, tmp_path):
    path = tmp_path / "ambiguous-eocd.elyx"
    # CPython sees the final EOCD-looking bytes, not the earlier real EOCD.
    # An earlier-record fallback would let preflight inspect a different region.
    false_eocd = struct.pack("<4s4H2IH", EOCD, 0, 0, 1, 1, 0x7ffffff0, 0, 0)
    write_archive(path, 1, b"synthetic comment " + false_eocd)
    assert_rejected_before_zipfile(archive_module, monkeypatch, path)


def test_preflight_zip64_sentinel_requires_locator(archive_module, monkeypatch, tmp_path):
    path = tmp_path / "missing-zip64-locator.elyx"
    write_archive(path, 2)
    data, end, _, _ = archive_bytes(path)
    struct.pack_into("<HH", data, end + 8, 0xffff, 0xffff)
    assert data[end - 20:end - 16] != ZIP64_LOCATOR
    path.write_bytes(data)
    assert_rejected_before_zipfile(archive_module, monkeypatch, path)


def test_preflight_zip64_wrong_record_size(archive_module, monkeypatch, tmp_path):
    path = tmp_path / "malformed-zip64-size.elyx"
    write_zip64(path, 2, monkeypatch)
    data, _, _, _ = archive_bytes(path)
    end64 = data.rfind(ZIP64_END)
    assert struct.unpack_from("<Q", data, end64 + 4)[0] == 44
    struct.pack_into("<Q", data, end64 + 4, 45)
    path.write_bytes(data)
    assert_rejected_before_zipfile(archive_module, monkeypatch, path)


def test_preflight_rejects_split_member_even_if_eocd_claims_single_disk(
        archive_module, monkeypatch, tmp_path):
    path = tmp_path / "split-member.elyx"
    write_archive(path, 1)
    data, _, _, offset = archive_bytes(path)
    struct.pack_into("<H", data, offset + 34, 1)
    path.write_bytes(data)
    assert_rejected_before_zipfile(archive_module, monkeypatch, path)


@pytest.mark.parametrize("zip64", [False, True])
def test_preflight_accepts_prepended_archive_bytes(archive_module, monkeypatch, tmp_path, zip64):
    path = tmp_path / "prefix.elyx"
    if zip64:
        write_zip64(path, 2, monkeypatch)
    else:
        write_archive(path, 2)
    path.write_bytes(b"synthetic inert prefix\n" + path.read_bytes())
    with archive_module.open_archive(str(path)) as opened:
        assert len(opened.infolist()) == 2
        assert opened.read("member-1.txt") == b""


def test_preflight_does_not_close_the_callers_buffer(archive_module, monkeypatch, tmp_path):
    path = tmp_path / "memory.elyx"
    write_archive(path, 2)
    buf = io.BytesIO(path.read_bytes())
    with archive_module.open_archive(buf) as opened:
        assert len(opened.infolist()) == 2
        assert not buf.closed
    assert not buf.closed
    monkeypatch.setattr(archive_module, "MAX_ARCHIVE_MEMBERS", 1)
    with pytest.raises(archive_module.ElyxArchiveError):
        with archive_module.open_archive(buf):
            pytest.fail("over-limit buffer admitted")
    assert not buf.closed


def test_preflight_pins_the_path_handle_and_closes_it(archive_module, monkeypatch, tmp_path):
    path = tmp_path / "pinned.elyx"
    replacement = tmp_path / "replacement.elyx"
    write_archive(path, 1)
    write_archive(replacement, 3)
    monkeypatch.setattr(archive_module, "MAX_ARCHIVE_MEMBERS", 2)
    captured = []
    original = zipfile.ZipFile.__init__

    def replace_before_open(self, source, *args, **kwargs):
        # Swap the filesystem name after preflight, immediately before the library
        # constructor. Only the original already-open file may be parsed.
        try:
            replacement.replace(path)
        except PermissionError:
            pytest.skip("platform does not allow swapping an opened file")
        captured.append(source)
        return original(self, source, *args, **kwargs)

    monkeypatch.setattr(zipfile.ZipFile, "__init__", replace_before_open)
    with archive_module.open_archive(str(path)) as opened:
        assert len(opened.infolist()) == 1
        assert opened.read("member-0.txt") == b""
    assert len(captured) == 1
    assert captured[0].closed, "the guard owns paths, so the pinned file descriptor is closed"


def test_preflight_preserves_archive_read_error(archive_module, tmp_path):
    with pytest.raises(archive_module.ElyxArchiveReadError) as error:
        with archive_module.open_archive(tmp_path / "unavailable.elyx"):
            pytest.fail("unavailable archive admitted")
    assert isinstance(error.value.__cause__, FileNotFoundError)


def test_preflight_valid_zip64_individual_classic_count_sentinel(archive_module, monkeypatch, tmp_path):
    path = tmp_path / "zip64-mixed-classic-count.elyx"
    write_zip64(path, 3, monkeypatch)
    data, end, _, _ = archive_bytes(path)
    # ZIP64 can replace a single saturated classic field; compare each field
    # to the authoritative single-disk ZIP64 record, not to the other sentinel.
    struct.pack_into("<H", data, end + 8, 0xffff)
    path.write_bytes(data)
    with archive_module.open_archive(str(path)) as opened:
        assert len(opened.infolist()) == 3
