"""Run exact production cloud codec methods with harmless synthetic JSON/text."""
import re
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
HELPER = ROOT / "TMessagesProj/src/main/java/tw/nekomimi/nekogram/helpers/CloudSettingsHelper.java"

HARNESS = r"""
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import java.util.zip.*;

class Base64 {
    static final int NO_WRAP = 2, DEFAULT = 0;
    static String encodeToString(byte[] data,int flags) {
        assert flags == NO_WRAP;
        return java.util.Base64.getEncoder().encodeToString(data);
    }
    static byte[] decode(String text,int flags) {
        assert flags == DEFAULT;
        return java.util.Base64.getMimeDecoder().decode(text);
    }
}

public class CloudPayloadCodecFixture {
    // PRODUCTION_FIELDS
    // PRODUCTION_METHODS

    static String oldEncode(String input) throws Exception {
        byte[] bytes = input.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(out)) {
            gzip.write(bytes);
        }
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }

    interface CheckedAction { void run() throws Exception; }
    static void tooLarge(CheckedAction action) throws Exception {
        try {
            action.run();
            throw new AssertionError("Oversized input must not be encoded/decoded");
        } catch (IOException expected) {
            assert "BACKUP_TOO_LARGE".equals(expected.getMessage()) : expected;
        }
    }

    static void checkWire(String input) throws Exception {
        String encoded = gzipBase64Encode(input);
        assert encoded.equals(oldEncode(input)) : "Legacy gzip/base64 output changed";
        assert gzipBase64Decode(encoded).equals(input) : "Roundtrip changed content";
        assert gzipBase64Decode(" \r\n" + encoded.substring(0,4)
                + "\n" + encoded.substring(4)).equals(input) : "Legacy wrapped input rejected";
        assert encoded.length() < MAX_CLOUD_PAYLOAD_CHARS && encoded.indexOf('\n') == -1;
    }

    static void wire() throws Exception {
        for (String input : new String[] {
            "", "{}", "{\"mainconfig\":{\"fontSize\":16},\"nkmrcfg\":{}}",
            "{\"city\":\"Санкт-Петербург\",\"name\":\"Àé\",\"label\":\"日本語 😀\"}",
            "{\"text\":\"line\\nnext\\t\\\\\"}", "a".repeat(150000),
            "例".repeat(80000), "😀".repeat(50000), normalRandomText(100000)
        }) checkWire(input);
    }

    static void utf8() throws Exception {
        for (String input : new String[] {
            "", "a", "ñ", "Ж", "日", "😀", "Русский язык 😀", "ASCII plus 例", "\0\n\t"
        }) {
            int exact = input.getBytes(StandardCharsets.UTF_8).length;
            assert fitsUtf8(input,exact) : "Incorrect byte count for " + input;
            assert fitsUtf8(input,exact+1);
            if (exact>0) assert !fitsUtf8(input,exact-1) : "Count underestimated";
        }
        assert MAX_CLOUD_JSON_BYTES == 32*1024*1024;
        // A normally encoded string can be much larger than its UTF-16 length;
        // reject before a second large byte buffer is allocated.
        String exact = "日".repeat(MAX_CLOUD_JSON_BYTES/3);
        assert fitsUtf8(exact,MAX_CLOUD_JSON_BYTES);
        String over = exact+"日";
        assert over.length()<MAX_CLOUD_JSON_BYTES;
        assert !fitsUtf8(over,MAX_CLOUD_JSON_BYTES);
        tooLarge(()->gzipBase64Encode(over));
    }

    static String normalRandomText(int size) {
        Random random = new Random(136);
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        StringBuilder text = new StringBuilder(size+30);
        text.append("{\"text\":\"");
        for (int i=0;i<size;i++) text.append(alphabet.charAt(random.nextInt(alphabet.length())));
        return text.append("\"}").toString();
    }

    static void compressedLimit() throws Exception {
        assert MAX_CLOUD_PAYLOAD_CHARS == 8*1024*1024;
        String valid = normalRandomText(7*1024*1024);
        String legacyValid = oldEncode(valid);
        assert legacyValid.length()<=MAX_CLOUD_PAYLOAD_CHARS;
        assert gzipBase64Encode(valid).equals(legacyValid);
        assert gzipBase64Decode(legacyValid).equals(valid);
        // This is normal synthetic JSON within the decompressed byte limit but
        // incompressible enough that it cannot fit the legacy encoded bound.
        String oversized = normalRandomText(9*1024*1024);
        assert fitsUtf8(oversized,MAX_CLOUD_JSON_BYTES);
        assert oldEncode(oversized).length()>MAX_CLOUD_PAYLOAD_CHARS;
        tooLarge(()->gzipBase64Encode(oversized));
    }

    static void exactJsonLimit() throws Exception {
        String exact = "a".repeat(MAX_CLOUD_JSON_BYTES);
        assert fitsUtf8(exact,MAX_CLOUD_JSON_BYTES);
        String encoded = gzipBase64Encode(exact);
        assert encoded.equals(oldEncode(exact));
        assert gzipBase64Decode(encoded).equals(exact);
    }

    static void decodeLimit() throws Exception {
        // A legacy gzip value one byte above the decompressed limit.
        String oversized = "a".repeat(MAX_CLOUD_JSON_BYTES+1);
        assert !fitsUtf8(oversized,MAX_CLOUD_JSON_BYTES);
        tooLarge(()->gzipBase64Encode(oversized));
        String old = oldEncode(oversized);
        assert old.length()<MAX_CLOUD_PAYLOAD_CHARS;
        tooLarge(()->gzipBase64Decode(old));
        tooLarge(()->gzipBase64Decode("A".repeat(MAX_CLOUD_PAYLOAD_CHARS+1)));
    }

    public static void main(String[] args) throws Exception {
        switch(args[0]){
            case "wire": wire(); break;
            case "utf8": utf8(); break;
            case "compressed": compressedLimit(); break;
            case "exact-json": exactJsonLimit(); break;
            case "decode-limit": decodeLimit(); break;
            default: throw new AssertionError(args[0]);
        }
    }
}
"""


@pytest.fixture(scope="module")
def codec_jvm(tmp_path_factory):
    java, javac = shutil.which("java"), shutil.which("javac")
    if not java or not javac:
        pytest.skip("JDK required")
    source = HELPER.read_text(encoding="utf-8")
    fields = "\n".join(re.findall(
        r"private static final int MAX_CLOUD_(?:PAYLOAD_CHARS|JSON_BYTES) = [^;]+;", source
    ))
    methods = "\n".join(java_block(source, signature) for signature in (
        "private static boolean fitsUtf8(",
        "private static String gzipBase64Encode(",
        "private static String gzipBase64Decode(",
    ))
    out = tmp_path_factory.mktemp("cloud-codec")
    harness = out / "CloudPayloadCodecFixture.java"
    harness.write_text(
        HARNESS.replace("// PRODUCTION_FIELDS", fields).replace("// PRODUCTION_METHODS", methods),
        encoding="utf-8",
    )
    subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), str(harness)], check=True)
    return java, out


@pytest.mark.parametrize("scenario", ["wire", "utf8", "compressed", "exact-json", "decode-limit"])
def test_payload_codec(codec_jvm, scenario):
    java, out = codec_jvm
    subprocess.run([java, "-ea", "-Xmx384m", "-cp", str(out), "CloudPayloadCodecFixture", scenario],
                   check=True, timeout=60)
