"""Bound the outer plugin ZIP's central directory before opening ZipFile.

All archives are inert test data. No plugin code is imported or executed.
"""
from pathlib import Path
import io
import shutil
import struct
import subprocess
import zipfile

import pytest

ROOT = Path(__file__).resolve().parents[1]
ONBOARDING = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding"
GUARD = ONBOARDING / "ZipCentralDirectoryGuard.java"
EOCD = b"PK\x05\x06"
ZIP64_END = b"PK\x06\x06"
ZIP64_LOCATOR = b"PK\x06\x07"
CENTRAL = b"PK\x01\x02"
OUTER_DIRECTORY_CAP = 2 * 1024 * 1024

JAVA = r"""
package app.exteraless.onboarding;

import java.io.File;
import java.io.IOException;
import java.util.zip.ZipFile;

public class ZipCentralDirectoryGuardFixture {
    public static void main(String[] args) throws Exception {
        for (int i = 0; i < args.length; i += 5) {
            String name = args[i];
            File archive = new File(args[i + 1]);
            int maxEntries = Integer.parseInt(args[i + 2]);
            long maxBytes = Long.parseLong(args[i + 3]);
            int expected = Integer.parseInt(args[i + 4]);

            // A malformed/oversized archive must fail in the preflight itself,
            // not merely be rejected later by the allocating ZIP reader.
            try {
                ZipCentralDirectoryGuard.validate(archive, maxEntries, maxBytes);
            } catch (IOException rejected) {
                if (expected >= 0) {
                    throw new AssertionError(name + " unexpectedly rejected", rejected);
                }
                continue;
            }
            if (expected < 0) {
                throw new AssertionError(name + " reached ZipFile without preflight rejection");
            }
            try (ZipFile zip = new ZipFile(archive)) {
                if (zip.size() != expected) {
                    throw new AssertionError(name + " reader disagrees with guard: " + zip.size());
                }
            }
        }
    }
}
"""


@pytest.fixture(scope="module")
def guard_jvm(tmp_path_factory):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    target = tmp_path_factory.mktemp("outer-zip-guard")
    fixture = target / "ZipCentralDirectoryGuardFixture.java"
    fixture.write_text(JAVA, encoding="utf-8")
    subprocess.run([javac, "-d", str(target), str(GUARD), str(fixture)], check=True)
    return java, target


def zip_bytes(count, *, comment=b"", member_comment=b"", forced_local_zip64=False):
    target = io.BytesIO()
    with zipfile.ZipFile(target, "w", allowZip64=True) as archive:
        for i in range(count):
            info = zipfile.ZipInfo(f"member-{i}")
            info.comment = member_comment
            if forced_local_zip64:
                with archive.open(info, "w", force_zip64=True) as member:
                    member.write(b"")
            else:
                archive.writestr(info, b"")
        archive.comment = comment
    return target.getvalue()


def replace_field(data, offset, fmt, value):
    changed = bytearray(data)
    struct.pack_into(fmt, changed, offset, value)
    return bytes(changed)


def with_zip64(data, *, sentinel=True, classic=None, overrides=None):
    """Add a canonical fixed ZIP64 end record before the classic EOCD."""
    when = data.rfind(EOCD)
    _, _, _, disk_count, count, size, offset, comment_size = struct.unpack_from(
        "<4s4H2LH", data, when
    )
    fields = [ZIP64_END, 44, 45, 45, 0, 0, disk_count, count, size, offset]
    for index, value in (overrides or {}).items():
        fields[index] = value
    record = struct.pack("<4sQ2H2L4Q", *fields)
    locator = struct.pack("<4sLQL", ZIP64_LOCATOR, 0, when, 1)
    if classic is None:
        classic = (65535, 65535, 0xFFFFFFFF, 0xFFFFFFFF) if sentinel else (
            disk_count, count, size, offset
        )
    tail = struct.pack("<4s4H2LH", EOCD, 0, 0, *classic, comment_size)
    return data[:when] + record + locator + tail + data[when + 22:]


def oversized_directory(count):
    """Large synthetic metadata, not an extractable package; all contents inert."""
    local = struct.pack(
        "<4s5H3L2H", b"PK\x03\x04", 20, 0, 0, 0, 0, 0, 0, 0, 1, 0
    ) + b"a"
    header = struct.pack(
        "<4s6H3L5H2L", CENTRAL, 20, 20, 0, 0, 0, 0, 0, 0, 0,
        1, 0, 0, 0, 0, 0, 0
    ) + b"a"
    directory = header * count
    end = len(local) + len(directory)
    record = struct.pack(
        "<4sQ2H2L4Q", ZIP64_END, 44, 45, 45, 0, 0,
        count, count, len(directory), len(local)
    )
    locator = struct.pack("<4sLQL", ZIP64_LOCATOR, 0, end, 1)
    tail = struct.pack("<4s4H2LH", EOCD, 0, 0, 65535, 65535, 0xFFFFFFFF, 0xFFFFFFFF, 0)
    return local + directory + record + locator + tail


def run_cases(guard_jvm, tmp_path, cases):
    java, target = guard_jvm
    args = []
    for index, (name, data, expected, max_entries, max_directory) in enumerate(cases):
        file = tmp_path / f"case-{index}.zip"
        file.write_bytes(data)
        args.extend([name, str(file), str(max_entries), str(max_directory), str(expected)])
    subprocess.run(
        [java, "-ea", "-cp", str(target), "app.exteraless.onboarding.ZipCentralDirectoryGuardFixture", *args],
        check=True,
    )


def case(name, data, expected, *, max_entries=66, max_directory=OUTER_DIRECTORY_CAP):
    return name, data, expected, max_entries, max_directory


def test_standard_outer_backup_and_entry_boundary(guard_jvm, tmp_path):
    inner = zip_bytes(2)
    backup = io.BytesIO()
    with zipfile.ZipFile(backup, "w", compression=zipfile.ZIP_STORED) as archive:
        archive.writestr("plugins/", b"")
        archive.writestr("plugins/Foo.elyx", inner)
        archive.writestr(
            "manifest.json",
            b'{"format":"exteraless-plugins","version":1,"plugins":[{"id":"Foo","file":"plugins/Foo.elyx"}]}',
        )
    run_cases(guard_jvm, tmp_path, [
        case("empty ZIP", zip_bytes(0), 0),
        case("single entry", zip_bytes(1), 1),
        case("maximum outer entries", zip_bytes(66), 66),
        case("one entry beyond outer cap", zip_bytes(67), -1),
        case("maximum archive comment", zip_bytes(1, comment=b"x" * 65535), 1),
        case("ordinary nested plugin backup", backup.getvalue(), 3),
        case("maximum generic entries", zip_bytes(4096), 4096, max_entries=4096, max_directory=8 * 1024 * 1024),
        case("one beyond generic cap", zip_bytes(4097), -1, max_entries=4096, max_directory=8 * 1024 * 1024),
    ])


def test_declared_count_and_directory_bytes_are_not_blindly_trusted(guard_jvm, tmp_path):
    many = zip_bytes(1000)
    end = many.rfind(EOCD)
    undercounted = replace_field(replace_field(many, end + 8, "<H", 1), end + 10, "<H", 1)
    small = zip_bytes(2)
    end = small.rfind(EOCD)
    overcounted = replace_field(replace_field(small, end + 8, "<H", 3), end + 10, "<H", 3)
    actual_size = struct.unpack_from("<L", small, end + 12)[0]
    run_cases(guard_jvm, tmp_path, [
        case("false small declared count", undercounted, -1),
        case("false large declared count", overcounted, -1),
        case("directory bytes exactly at cap", small, 2, max_directory=actual_size),
        case("directory bytes one over cap", small, -1, max_directory=actual_size - 1),
        case("large comments with legal count", zip_bytes(40, member_comment=b"x" * 65535), -1),
        case("100000 central headers", oversized_directory(100_000), -1),
        case("250000 central headers", oversized_directory(250_000), -1),
    ])


def test_malformed_directory_and_ambiguous_eocd_rejected(guard_jvm, tmp_path):
    small = zip_bytes(2)
    end = small.rfind(EOCD)
    offset = struct.unpack_from("<L", small, end + 16)[0]
    ambiguous = zip_bytes(1000, comment=b"x" * 22)
    ambiguous = ambiguous[:-22] + struct.pack(
        "<4s4H2LH", EOCD, 0, 0, 0, 0, 0, len(ambiguous) - 22, 0
    )
    run_cases(guard_jvm, tmp_path, [
        case("empty non-ZIP", b"", -1),
        case("truncated EOCD", EOCD + b"\x00" * 10, -1),
        case("later truncated magic in comment", zip_bytes(1, comment=b"x" + EOCD + b"x" * 5), -1),
        case("two aligned EOCD records", ambiguous, -1),
        case("archive disk not zero", replace_field(small, end + 4, "<H", 1), -1),
        case("disk entry count differs", replace_field(small, end + 8, "<H", 1), -1),
        case("trailing bytes", small + b"x", -1),
        case("unadjusted prepended bytes", b"prefix" + small, -1),
        case("wrong central offset", replace_field(small, end + 16, "<L", 0), -1),
        case("wrong central size", replace_field(small, end + 12, "<L", 20), -1),
        case("wrong central signature", replace_field(small, offset, "<L", 123), -1),
        case("name extent", replace_field(small, offset + 28, "<H", 65535), -1),
        case("extra extent", replace_field(small, offset + 30, "<H", 65535), -1),
        case("comment extent", replace_field(small, offset + 32, "<H", 65535), -1),
        case("empty member name", replace_field(small, offset + 28, "<H", 0), -1),
        case("member starts on another disk", replace_field(small, offset + 34, "<H", 1), -1),
        case("member offset in directory", replace_field(small, offset + 42, "<L", offset), -1),
        case("member offset no room for filename", replace_field(small, offset + 42, "<L", offset - 30), -1),
    ])


def test_fixed_zip64_compatibility_and_forged_records(guard_jvm, tmp_path):
    small = zip_bytes(2)
    end = small.rfind(EOCD)
    valid = with_zip64(small)
    run_cases(guard_jvm, tmp_path, [
        case("small forced local ZIP64", zip_bytes(1, forced_local_zip64=True), 1),
        case("fixed ZIP64 end with sentinels", valid, 2),
        case("fixed ZIP64 end without sentinels", with_zip64(small, sentinel=False), 2),
        case("sentinel without locator", replace_field(small, end + 10, "<H", 65535), -1),
        case("real overcap ZIP64", with_zip64(zip_bytes(67)), -1),
        case("false overcap ZIP64 count", with_zip64(small, overrides={6: 67, 7: 67}), -1),
        case("unsigned ZIP64 count overflow", with_zip64(small, overrides={6: 1 << 63, 7: 1 << 63}), -1),
        case("unsigned ZIP64 size overflow", with_zip64(small, overrides={8: 1 << 63}), -1),
        case("unsigned ZIP64 offset overflow", with_zip64(small, overrides={9: 1 << 63}), -1),
        case("invalid ZIP64 record size", with_zip64(small, overrides={1: 45}), -1),
        case("invalid ZIP64 locator offset", replace_field(valid, len(valid) - 22 - 20 + 8, "<Q", 0), -1),
        case("normal-looking classic fields hide ZIP64", with_zip64(zip_bytes(1000), sentinel=False, classic=(1, 1, 46, 0)), -1),
    ])
