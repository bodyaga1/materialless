package app.exteraless.onboarding;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * Bounded, allocation-light central-directory preflight for a staged plugin backup.
 * It is not a ZIP extractor. The ZIP reader and the existing import policy still
 * validate actual member names, metadata and decompression after this check.
 */
final class ZipCentralDirectoryGuard {
    private static final long EOCD_SIGNATURE = 0x06054b50L;
    private static final long ZIP64_LOCATOR_SIGNATURE = 0x07064b50L;
    private static final long ZIP64_EOCD_SIGNATURE = 0x06064b50L;
    private static final long CENTRAL_SIGNATURE = 0x02014b50L;
    private static final int EOCD_BYTES = 22;
    private static final int MAX_TAIL_BYTES = EOCD_BYTES + 65535;
    private static final int ZIP64_LOCATOR_BYTES = 20;
    private static final int ZIP64_EOCD_BYTES = 56;
    private static final int CENTRAL_HEADER_BYTES = 46;
    private static final long U16_MAX = 0xffffL;
    private static final long U32_MAX = 0xffffffffL;

    private ZipCentralDirectoryGuard() {}

    static void validate(File archive, int maxEntries, long maxDirectoryBytes) throws IOException {
        if (maxEntries < 0 || maxDirectoryBytes < 0) {
            throw new IllegalArgumentException("negative ZIP limits");
        }
        try (RandomAccessFile input = new RandomAccessFile(archive, "r")) {
            validate(input, maxEntries, maxDirectoryBytes);
        }
    }

    private static void validate(RandomAccessFile input, int maxEntries, long maxDirectoryBytes)
            throws IOException {
        long fileLength = input.length();
        if (fileLength < EOCD_BYTES) throw invalid("missing end record");

        byte[] tail = new byte[(int) Math.min(fileLength, MAX_TAIL_BYTES)];
        long tailOffset = fileLength - tail.length;
        readAt(input, tailOffset, tail);

        // A later raw signature in a comment must not cause another ZIP reader to
        // select a different, unchecked directory. Reject an incomplete/unaligned
        // last signature rather than falling back to an earlier one.
        int eocd = -1;
        for (int i = tail.length - 4; i >= 0; i--) {
            if (u32(tail, i) == EOCD_SIGNATURE) {
                eocd = i;
                break;
            }
        }
        if (eocd < 0 || eocd > tail.length - EOCD_BYTES) {
            throw invalid("missing or truncated end record");
        }
        if (eocd + EOCD_BYTES + u16(tail, eocd + 20) != tail.length) {
            throw invalid("end record comment does not reach EOF");
        }
        // Multiple aligned end records are ambiguous across ZIP implementations.
        // Ordinary embedded ZIP/member data is allowed: its end normally does not
        // claim a comment extending to this outer file's EOF.
        for (int i = eocd - 1; i >= 0; i--) {
            if (i <= tail.length - EOCD_BYTES && u32(tail, i) == EOCD_SIGNATURE
                    && i + EOCD_BYTES + u16(tail, i + 20) == tail.length) {
                throw invalid("ambiguous aligned end records");
            }
        }
        if (u16(tail, eocd + 4) != 0 || u16(tail, eocd + 6) != 0) {
            throw invalid("multi-disk ZIP is not supported");
        }

        long diskCount = u16(tail, eocd + 8);
        long totalCount = u16(tail, eocd + 10);
        long directoryBytes = u32(tail, eocd + 12);
        long directoryOffset = u32(tail, eocd + 16);
        long directoryEnd = tailOffset + eocd;

        long locatorOffset = directoryEnd - ZIP64_LOCATOR_BYTES;
        boolean zip64 = false;
        if (locatorOffset >= 0) {
            byte[] locator = new byte[ZIP64_LOCATOR_BYTES];
            readAt(input, locatorOffset, locator);
            zip64 = u32(locator, 0) == ZIP64_LOCATOR_SIGNATURE;
            // Readers may honor the locator even if all classic fields fit.
            if (zip64) {
                long zip64Offset = u64(locator, 8);
                if (u32(locator, 4) != 0 || u32(locator, 16) != 1
                        || zip64Offset > locatorOffset
                        || locatorOffset - zip64Offset != ZIP64_EOCD_BYTES) {
                    throw invalid("invalid ZIP64 locator or unsupported extensible end record");
                }
                byte[] record = new byte[ZIP64_EOCD_BYTES];
                readAt(input, zip64Offset, record);
                if (u32(record, 0) != ZIP64_EOCD_SIGNATURE || u64(record, 4) != 44
                        || u32(record, 16) != 0 || u32(record, 20) != 0) {
                    throw invalid("invalid ZIP64 end record");
                }

                long resolvedDiskCount = u64(record, 24);
                long resolvedTotalCount = u64(record, 32);
                long resolvedBytes = u64(record, 40);
                long resolvedOffset = u64(record, 48);
                if (resolvedDiskCount != resolvedTotalCount
                        || !agrees(diskCount, resolvedDiskCount, U16_MAX)
                        || !agrees(totalCount, resolvedTotalCount, U16_MAX)
                        || !agrees(directoryBytes, resolvedBytes, U32_MAX)
                        || !agrees(directoryOffset, resolvedOffset, U32_MAX)) {
                    throw invalid("ZIP64 and classic end records disagree");
                }
                diskCount = resolvedDiskCount;
                totalCount = resolvedTotalCount;
                directoryBytes = resolvedBytes;
                directoryOffset = resolvedOffset;
                directoryEnd = zip64Offset;
            }
        }
        if (!zip64 && (diskCount == U16_MAX || totalCount == U16_MAX
                || directoryBytes == U32_MAX || directoryOffset == U32_MAX)) {
            throw invalid("ZIP64 end record is missing");
        }

        // Only standard contiguous, single-volume ZIPs are accepted here. No
        // inferred SFX/concatenation offset or hidden gap may shift the reader
        // to an unscanned directory. Use subtraction to avoid offset overflow.
        if (diskCount != totalCount || totalCount > maxEntries
                || directoryBytes > maxDirectoryBytes
                || directoryOffset > directoryEnd
                || directoryBytes != directoryEnd - directoryOffset
                || totalCount * CENTRAL_HEADER_BYTES > directoryBytes) {
            throw invalid("central directory exceeds limits or has invalid extent");
        }

        byte[] header = new byte[CENTRAL_HEADER_BYTES];
        int actual = 0;
        long cursor = directoryOffset;
        while (cursor < directoryEnd) {
            long remaining = directoryEnd - cursor;
            if (actual >= maxEntries || actual >= totalCount || remaining < CENTRAL_HEADER_BYTES) {
                throw invalid("central directory entry count or header length");
            }
            readAt(input, cursor, header);
            if (u32(header, 0) != CENTRAL_SIGNATURE) {
                throw invalid("invalid central directory header");
            }
            int name = u16(header, 28);
            int extra = u16(header, 30);
            int comment = u16(header, 32);
            long recordBytes = CENTRAL_HEADER_BYTES + (long) name + extra + comment;
            if (name == 0 || recordBytes > remaining) {
                throw invalid("invalid central directory entry lengths");
            }
            if (u16(header, 34) != 0) {
                throw invalid("central entry starts on another disk");
            }
            long localOffset = u32(header, 42);
            // The local file header needs 30 fixed bytes and a nonempty name.
            // A ZIP64 offset sentinel is resolved by the ZIP reader from extra data.
            if (localOffset != U32_MAX
                    && (directoryOffset <= 30 || localOffset >= directoryOffset - 30)) {
                throw invalid("central entry has invalid local header offset");
            }
            // Skip variable metadata without reading or constructing a string.
            cursor += recordBytes;
            actual++;
        }
        if (actual != totalCount || cursor != directoryEnd || input.length() != fileLength) {
            throw invalid("central directory count or file length changed");
        }
    }

    private static boolean agrees(long classic, long resolved, long sentinel) {
        return classic == sentinel || classic == resolved;
    }

    private static void readAt(RandomAccessFile input, long offset, byte[] buffer) throws IOException {
        input.seek(offset);
        input.readFully(buffer);
    }

    private static int u16(byte[] value, int offset) {
        return (value[offset] & 0xff) | ((value[offset + 1] & 0xff) << 8);
    }

    private static long u32(byte[] value, int offset) {
        return u16(value, offset) | ((long) u16(value, offset + 2) << 16);
    }

    private static long u64(byte[] value, int offset) throws IOException {
        long high = u32(value, offset + 4);
        if ((high & 0x80000000L) != 0) {
            throw invalid("ZIP64 field is outside signed file range");
        }
        return (high << 32) | u32(value, offset);
    }

    private static IOException invalid(String detail) {
        return new IOException("invalid or oversized ZIP: " + detail);
    }
}
