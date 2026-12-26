"""Actual ETG stream reader and codec with the project's pinned Gson."""
import os
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block
from kotlin_harness import cached_jar

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main/java/app/exteraless/backup"
FIXTURE = Path(__file__).parent / "settings/EtgBackupReaderFixture.java"


@pytest.fixture(scope="module")
def reader_jvm(tmp_path_factory):
    java, javac = shutil.which("java"), shutil.which("javac")
    if not java or not javac:
        pytest.skip("JDK required")
    cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches/modules-2/files-2.1"
    gson = cached_jar(cache, "com.google.code.gson", "gson", "2.14.0")
    if not gson and os.environ.get("SETTINGS_TEST_GSON_JAR"):
        candidate = Path(os.environ["SETTINGS_TEST_GSON_JAR"])
        if candidate.name == "gson-2.14.0.jar" and candidate.is_file():
            gson = candidate
    if not gson:
        pytest.skip("Project Gson 2.14.0 required in Gradle cache or SETTINGS_TEST_GSON_JAR")
    output = tmp_path_factory.mktemp("etg-reader-jvm")
    source = (MAIN / "EtgBackup.java").read_text(encoding="utf-8")
    wrapper = output / "EtgBackup.java"
    wrapper.write_text(
        """package app.exteraless.backup;
import android.content.ContentResolver;
import android.net.Uri;
import com.google.gson.*;
import java.io.*;
public final class EtgBackup {
private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
"""
        + "\n".join(java_block(source, signature) for signature in (
            "public static JsonObject readBackup(File file)",
            "public static JsonObject readBackupForImport(File file)",
            "public static JsonObject readBackupForImport(ContentResolver resolver, Uri uri)"))
        + "\n}\n", encoding="utf-8")
    assert "private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();" in source
    stubs = {
        "Uri.java": "package android.net; public final class Uri {}",
        "ContentResolver.java": """package android.content;
import android.net.Uri;
import java.io.*;
public abstract class ContentResolver {
    public abstract InputStream openInputStream(Uri uri) throws FileNotFoundException;
}""",
        "TextUtils.java": """package android.text; public final class TextUtils {
    public static boolean isEmpty(CharSequence c) { return c == null || c.length() == 0; }
}""",
        # Read/decrypt errors must not expose any raw value or exception.
        "FileLog.java": """package org.telegram.messenger; public final class FileLog {
    public static void e(Throwable t) { throw new AssertionError("unexpected raw diagnostic", t); }
}""",
    }
    for name, body in stubs.items():
        (output / name).write_text(body, encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-cp", str(gson), "-d", str(output),
                    str(MAIN / "EtgBackupReader.java"), str(MAIN / "InvisibleEncryptor.java"),
                    str(FIXTURE), str(wrapper), *(str(output / name) for name in stubs)], check=True)
    return java, os.pathsep.join(map(str, (output, gson)))


@pytest.mark.parametrize("scenario", [
    "plain", "encrypted", "codec", "encrypted-large", "cap-exact", "cap-over",
    "lying-file", "invalid", "unavailable", "failures",
])
def test_etg_backup_reader(reader_jvm, tmp_path, scenario):
    java, classpath = reader_jvm
    subprocess.run([java, "-ea", "-Xmx192m", "-cp", classpath,
                    "app.exteraless.backup.EtgBackupReaderFixture", scenario, str(tmp_path)],
                   check=True, timeout=60)
    assert list(tmp_path.iterdir()) == []
