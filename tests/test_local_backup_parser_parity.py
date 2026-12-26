"""Exercise the local parser with actual project Gson and benign UTF-8 files."""
import os
import re
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block
from kotlin_harness import cached_jar

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/tw/nekomimi/nekogram"
FIXTURE = Path(__file__).parent / "settings/LocalBackupParserParityFixture.java"
READER = JAVA / "helpers/LocalSettingsBackupReader.java"
# In a host JDK test, only Kotlin's two one-line Gson adapters are represented
# in Java; both use the actual pinned project Gson library. The source contract
# below checks the legacy and new adapter semantics independently of the jars.
GSON_UTIL = """package tw.nekomimi.nekogram.utils;
import java.io.Reader;
import com.google.gson.*;
public final class GsonUtil {
    private static final Gson gson = new GsonBuilder().setStrictness(Strictness.LENIENT).create();
    public static JsonObject toJsonObject(String json) { return gson.fromJson(json, JsonObject.class); }
    public static JsonObject readJsonObject(Reader reader) { return gson.fromJson(reader, JsonObject.class); }
}
"""


def test_local_parser_retains_legacy_utilities():
    gson = (JAVA / "utils/GsonUtil.kt").read_text(encoding="utf-8")
    file = (JAVA / "utils/FileUtil.kt").read_text(encoding="utf-8")
    helper = (JAVA / "helpers/SettingsBackupHelper.java").read_text(encoding="utf-8")
    # The JVM seams below use precisely these production utility semantics.
    assert ".setStrictness(Strictness.LENIENT)" in gson
    assert "return gson.fromJson(json, JsonObject::class.java)" in gson
    assert "fun readUtf8String(file: File) = file.readText()" in file
    ui = java_block(helper, "private static void importSettingsConfirmed(LocalRestoreUi origin, File settingsFile)")
    assert "GsonUtil.toJsonObject" not in ui and "FileUtil.readUtf8String" not in ui, "confirmation handler must not perform local read/parse on UI"
    assert re.search(r"@JvmStatic\s+fun readJsonObject\(reader: Reader\): JsonObject\?", gson)
    new_adapter = java_block(gson, "fun readJsonObject(")
    assert "return gson.fromJson(reader, JsonObject::class.java)" in new_adapter
    reader = READER.read_text(encoding="utf-8")
    file_path = java_block(reader, "static JsonObject read(File file)")
    uri_path = java_block(reader, "static JsonObject read(ContentResolver resolver, Uri uri)")
    method = java_block(reader, "private static JsonObject readStream(")
    assert "readStream(" in file_path and "readStream(" in uri_path
    assert "resolver.openInputStream(uri)" in uri_path
    assert "GsonUtil.readJsonObject(" in method
    assert "StandardCharsets.UTF_8" in method
    assert "importLocalSettings" not in reader and "importPreferenceSections" not in reader
    start = java_block(helper, "private static <T> void startLocalRead(")
    assert "localSettingsReader.submit(read," in start, "both selected source types must enter the same pure background read worker"
    assert "LocalSettingsBackupReader.read(" in helper


@pytest.fixture(scope="module")
def parse_jvm(tmp_path_factory):
    java, javac = shutil.which("java"), shutil.which("javac")
    if not java or not javac:
        pytest.skip("JDK required")
    cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches/modules-2/files-2.1"
    gson = cached_jar(cache, "com.google.code.gson", "gson", "2.14.0")
    # An offline test environment may already have the exact Gradle artifact
    # outside the cache. No test downloads dependencies.
    if not gson and os.environ.get("SETTINGS_TEST_GSON_JAR"):
        candidate = Path(os.environ["SETTINGS_TEST_GSON_JAR"])
        if candidate.name == "gson-2.14.0.jar" and candidate.is_file():
            gson = candidate
    if not gson:
        pytest.skip("Project Gson 2.14.0 required in Gradle cache or SETTINGS_TEST_GSON_JAR")
    output = tmp_path_factory.mktemp("local-backup-parser")
    adapter = output / "GsonUtil.java"
    adapter.write_text(GSON_UTIL, encoding="utf-8")
    # Host-only provider bridge: use the same synthetic temporary file bytes
    # as a URI stream. No Android provider or external account is contacted.
    uri = output / "Uri.java"
    uri.write_text("""package android.net;
import java.io.File;
public final class Uri {
    public final File file;
    public Uri(File file) { this.file = file; }
    public String getScheme() { return "content"; }
    public String getPath() { return file.getPath(); }
}
""", encoding="utf-8")
    resolver = output / "ContentResolver.java"
    resolver.write_text("""package android.content;
import android.net.Uri;
import android.database.Cursor;
import java.io.*;
public final class ContentResolver {
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) { return null; }
    public InputStream openInputStream(Uri uri) throws FileNotFoundException {
        return new FileInputStream(uri.file);
    }
}
""", encoding="utf-8")
    cursor = output / "Cursor.java"
    cursor.write_text("""package android.database;
public interface Cursor extends AutoCloseable {
    boolean moveToFirst();
    int getColumnIndex(String name);
    String getString(int column);
    void close();
}
""", encoding="utf-8")
    columns = output / "OpenableColumns.java"
    columns.write_text("""package android.provider;
public final class OpenableColumns {
    public static final String DISPLAY_NAME = "_display_name";
}
""", encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-cp", str(gson), "-d", str(output),
                    str(READER), str(FIXTURE), str(adapter), str(uri), str(resolver), str(cursor), str(columns)], check=True)
    return java, os.pathsep.join(map(str, (output, gson)))


@pytest.mark.parametrize("scenario", ["legacy-parity", "invalid-parity", "above-cloud-limit"])
def test_local_backup_parser_parity(parse_jvm, tmp_path, scenario):
    java, classpath = parse_jvm
    subprocess.run([java, "-ea", "-Xmx512m", "-cp", classpath,
                    "tw.nekomimi.nekogram.helpers.LocalBackupParserParityFixture", scenario, str(tmp_path)], check=True, timeout=30)
