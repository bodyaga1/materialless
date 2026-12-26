"""JDK-only tests of the exact production plugin migration staging and ZIP policy."""
import re
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
IMPORTER = JAVA / "app/exteraless/onboarding/OnboardingPluginImport.java"
CONTROLLER = JAVA / "app/exteraless/plugins/PluginsController.java"

HARNESS = r"""
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import java.util.function.BooleanSupplier;
import java.util.zip.*;

public class OnboardingMigrationTest {
    // PRODUCTION_FIELDS

    // PRODUCTION_METHODS

    // Android provides org.json. Use controlled fixture values in this JVM harness
    // so the real production ZIP and path validation runs without downloading dependencies.
    private static class JSONObject {
        static JSONObject fixture;
        private final HashMap<String, Object> values;
        JSONObject() { values = new HashMap<>(); }
        JSONObject(String ignored) { values = fixture.values; }
        JSONObject put(String key, Object value) { values.put(key, value); return this; }
        String optString(String key) { Object v = values.get(key); return v instanceof String ? (String)v : ""; }
        int optInt(String key, int fallback) { Object v = values.get(key); return v instanceof Integer ? (int)v : fallback; }
        JSONArray optJSONArray(String key) { Object v = values.get(key); return v instanceof JSONArray ? (JSONArray)v : null; }
    }

    private static class JSONArray {
        final List<JSONObject> values = new ArrayList<>();
        JSONArray add(JSONObject value) { values.add(value); return this; }
        int length() { return values.size(); }
        JSONObject getJSONObject(int index) { return values.get(index); }
    }

    private interface CheckedAction { void run() throws Exception; }
    private static void rejected(CheckedAction action, String message) throws Exception {
        try {
            action.run();
            throw new AssertionError(message);
        } catch (IOException expected) {
            // Expected refusal.
        }
    }

    private static void check(boolean value, String message) {
        if (!value) {
            throw new AssertionError(message);
        }
    }

    private static void extensions() {
        check(".plugin".equals(extensionOf("MyPlugin.PLUGIN")), "Plugin format must be case insensitive");
        check(".py".equals(extensionOf("test.py")), "Python plugin source");
        check(".elyx".equals(extensionOf("bundle.elyx")), "Elyx package");
        check(".elyx".equals(extensionOf("bundle.ELYX.ZIP")), "Elyx ZIP filename");
        check(".eaf".equals(extensionOf("bundle.eaf.zip")), "EAF ZIP filename");
        check(BACKUP.equals(extensionOf("exports.plugins.zip")), "Explicit backup archive");
        check(extensionOf("plugin.zip") == null, "Arbitrary archive is unsupported");
        check(extensionOf("source.py.bak") == null, "Filename suffix must be exact");
        check(extensionOf(null) == null, "No filename must be rejected");
        check(pluginLimit(".py") == MAX_SOURCE && pluginLimit(".plugin") == MAX_SOURCE
                && pluginLimit(".elyx") == MAX_PACKAGE && pluginLimit(".eaf") == MAX_PACKAGE,
                "Plain source and archive limits must differ");
    }

    private static void limits() throws Exception {
        Budget budget = new Budget();
        byte[] content = "12345678".getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        copyBounded(new ByteArrayInputStream(content), out, content.length, budget);
        check(Arrays.equals(content, out.toByteArray()), "Exact limit should succeed without corrupting data");
        check(budget.consumed == content.length, "Track actual bytes read");
        byte[] multipleChunks = new byte[8192 * 2 + 37];
        for (int i = 0; i < multipleChunks.length; i++) multipleChunks[i] = (byte)(i % 251);
        ByteArrayOutputStream multiOut = new ByteArrayOutputStream();
        int[] checks = {0};
        copyBounded(new ByteArrayInputStream(multipleChunks), multiOut, multipleChunks.length, budget, () -> {checks[0]++; return true;});
        check(checks[0] > 1, "Normal multi-chunk copy observes live predicate throughout");
        check(Arrays.equals(multipleChunks, multiOut.toByteArray()), "Normal multi-chunk copy preserves every byte");
        check(budget.consumed == content.length + multipleChunks.length, "Normal sequential entries share same byte budget");

        Budget partial = new Budget();
        rejected(() -> copyBounded(new ByteArrayInputStream(content), new ByteArrayOutputStream(), 2, partial),
                 "Entry over limit must fail");
        check(partial.consumed == content.length, "Rejected copy still counts actual bytes read");
        Budget exhausted = new Budget();
        exhausted.consumed = MAX_BATCH - 2;
        rejected(() -> copyBounded(new ByteArrayInputStream(content), new ByteArrayOutputStream(), 8, exhausted),
                 "Aggregate batch limit must be enforced");
        check(exhausted.consumed <= MAX_BATCH, "Budget may not overflow");
        exhausted.consume(2);
        rejected(() -> exhausted.consume(1), "Subsequent entries must not reset batch budget");
        rejected(() -> new Budget().consume(-1), "Negative read sizes must fail");

        InputStream brokenProvider = new InputStream() {
            @Override public int read() { return 0; }
            @Override public int read(byte[] b) { return 0; }
        };
        rejected(() -> copyBounded(brokenProvider, new ByteArrayOutputStream(), 8, new Budget()),
                 "Zero-byte provider reads must not spin forever");
    }

    private static JSONObject entry(String id, String path) {
        // Legacy archive enabled flag must not be used by staging.
        return new JSONObject().put("id", id).put("file", path).put("enabled", true);
    }
    private static JSONObject manifest(JSONObject... entries) {
        JSONArray array = new JSONArray();
        for (JSONObject entry : entries) array.add(entry);
        return new JSONObject().put("format", "exteraless-plugins").put("version", 1).put("plugins", array);
    }
    private static File zip(File dir, Map<String, byte[]> entries) throws IOException {
        File result = new File(dir, "source.plugins.zip");
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(result))) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                out.putNextEntry(new ZipEntry(entry.getKey()));
                out.write(entry.getValue());
                out.closeEntry();
            }
        }
        return result;
    }

    private static void archive(File temp, String scenario) throws Exception {
        File session = new File(temp, "session");
        check(session.mkdir(), "Create isolated session");
        byte[] plugin = "fixture payload".getBytes(StandardCharsets.UTF_8);
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("manifest.json", "{}".getBytes(StandardCharsets.UTF_8));
        files.put("plugins/hello.plugin", plugin);
        JSONObject.fixture = manifest(entry("hello", "plugins/hello.plugin"));
        int remaining = 1;
        switch (scenario) {
            case "valid":
                break;
            case "traversal":
                files.put("plugins/../outside.py", plugin);
                break;
            case "unreferenced":
                files.put("plugins/extra.py", plugin);
                break;
            case "duplicate-id":
                files.put("plugins/hello.py", plugin);
                JSONObject.fixture = manifest(entry("hello", "plugins/hello.plugin"), entry("hello", "plugins/hello.py"));
                remaining = 2;
                break;
            case "mismatched-id":
                JSONObject.fixture = manifest(entry("other", "plugins/hello.plugin"));
                break;
            case "invalid-id":
                JSONObject.fixture = manifest(entry("../bad", "plugins/hello.plugin"));
                break;
            case "missing-manifest":
                files.remove("manifest.json");
                break;
            case "wrong-version":
                JSONObject.fixture.put("version", 2);
                break;
            case "oversized-entry":
                files.put("plugins/hello.plugin", new byte[(int)MAX_SOURCE + 1]);
                break;
            case "empty-entry":
                files.put("plugins/hello.plugin", new byte[0]);
                break;
            case "too-many":
                remaining = 0;
                break;
            default:
                throw new AssertionError(scenario);
        }
        File source = zip(temp, files);
        final int capacity = remaining;
        if ("valid".equals(scenario)) {
            List<Candidate> result = extractBackup(source, session, capacity, new Budget());
            check(result.size() == 1, "Exactly one selected plugin");
            Candidate candidate = result.get(0);
            check("hello".equals(candidate.expectedId), "Manifest ID remains a validation input");
            check(candidate.file.getParentFile().getCanonicalFile().equals(session.getCanonicalFile()),
                    "Extract into staging directory, not arbitrary archive filename");
            check(Arrays.equals(plugin, java.nio.file.Files.readAllBytes(candidate.file.toPath())),
                    "Extracted bytes preserved");
        } else {
            rejected(() -> extractBackup(source, session, capacity, new Budget()),
                     "Bad archive must be rejected: " + scenario);
            check(session.listFiles().length == 0, "Failed extraction must clean up staged entries: " + scenario);
        }
        check(source.isFile(), "Never delete the user's original archive");
        check(!new File(temp, "outside.py").exists(), "ZIP cannot escape staging");
    }

    private static void ordinaryMultiBackup(File temp) throws Exception {
        File session = new File(temp, "session");
        check(session.mkdir(), "Create isolated backup session");
        // Real ordinary ZIP members; opaque fixture bytes, never plugin code or execution.
        String[] ids = {"python", "package", "legacy", "source"};
        String[] exts = {".py", ".elyx", ".eaf", ".plugin"};
        Map<String, byte[]> files = new LinkedHashMap<>();
        byte[] manifestBytes = "{}".getBytes(StandardCharsets.UTF_8);
        files.put("manifest.json", manifestBytes);
        JSONObject[] entries = new JSONObject[ids.length];
        byte[][] payloads = new byte[ids.length][];
        long expectedBytes = manifestBytes.length;
        for (int i = 0; i < ids.length; i++) {
            String name = "plugins/" + ids[i] + exts[i];
            entries[i] = entry(ids[i], name);
            payloads[i] = new byte[8192 * (i + 1) + i + 17];
            for (int j = 0; j < payloads[i].length; j++) payloads[i][j] = (byte)((j + i) % 251);
            expectedBytes += payloads[i].length;
        }
        // ZIP ordering and manifest ordering can both be ordinary and independent.
        for (int i = ids.length - 1; i >= 0; i--) files.put("plugins/" + ids[i] + exts[i], payloads[i]);
        JSONObject.fixture = manifest(entries);
        File source = zip(temp, files);
        byte[] unchangedSource = java.nio.file.Files.readAllBytes(source.toPath());
        Budget budget = new Budget();
        int[] checks = {0};
        List<Candidate> result = extractBackup(source, session, ids.length, budget, () -> {checks[0]++; return true;});
        check(checks[0] > ids.length, "Normal archive validates/copies while observing live predicate");
        check(result.size() == ids.length, "All compatible members staged exactly once");
        check(session.listFiles().length == ids.length, "No leaked intermediate staging file");
        for (int i = 0; i < ids.length; i++) {
            Candidate candidate = result.get(i);
            check(ids[i].equals(candidate.expectedId), "Preserve manifest order and explicit expected ID");
            check(candidate.file.getParentFile().getCanonicalFile().equals(session.getCanonicalFile()), "Keep generated staging destination isolated");
            check(candidate.file.getName().startsWith("plugin-") && candidate.file.getName().endsWith(exts[i]), "Keep normal extension and generated destination");
            check(Arrays.equals(payloads[i], java.nio.file.Files.readAllBytes(candidate.file.toPath())), "Actual multi-chunk ZIP member bytes match");
        }
        check(budget.consumed == expectedBytes, "Actual archive expanded-byte budget counts manifest and all members");
        check(Arrays.equals(unchangedSource, java.nio.file.Files.readAllBytes(source.toPath())), "Never modify or remove the original archive");
    }

    public static void main(String[] args) throws Exception {
        if ("extensions".equals(args[0])) extensions();
        else if ("limits".equals(args[0])) limits();
        else if ("valid-multi".equals(args[0])) ordinaryMultiBackup(new File(args[1]));
        else archive(new File(args[1]), args[0]);
    }
}
"""


@pytest.fixture(scope="module")
def migration_classes(tmp_path_factory):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    source = IMPORTER.read_text(encoding="utf-8")
    fields = "\n".join(re.findall(
        r"private static final (?:String BACKUP|Pattern ID|int MAX_\w+|long MAX_\w+) = [^;]+;",
        source,
    ))
    methods = "\n".join(java_block(source, signature) for signature in (
        "private static final class Candidate",
        "private static final class Budget",
        "static String extensionOf(",
        "private static long pluginLimit(",
        "private static List<Candidate> extractBackup(File archive, File session, int remaining,\n                                                 Budget budget) throws Exception",
        "private static List<Candidate> extractBackup(File archive, File session, int remaining,\n                                                 Budget budget, BooleanSupplier mayCopy)",
        "private static void requireCopying(",
        "private static void copyBounded(InputStream in, OutputStream out, long limit, Budget budget)\n",
        "private static void copyBounded(InputStream in, OutputStream out, long limit, Budget budget,\n",
    ))
    out = tmp_path_factory.mktemp("onboarding-migration")
    harness = out / "OnboardingMigrationTest.java"
    harness.write_text(HARNESS.replace("// PRODUCTION_FIELDS", fields).replace("// PRODUCTION_METHODS", methods),
                       encoding="utf-8")
    # Compile the exact pure-Java guard with the extracted importer in the fixture's package.
    guard_source = IMPORTER.with_name("ZipCentralDirectoryGuard.java").read_text(encoding="utf-8")
    guard = out / "ZipCentralDirectoryGuard.java"
    guard.write_text(re.sub(r"(?m)^package app\.exteraless\.onboarding;\n", "", guard_source, count=1), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), str(harness), str(guard)], check=True)
    return out


@pytest.mark.parametrize("scenario", [
    "extensions", "limits", "valid", "valid-multi", "traversal", "unreferenced", "duplicate-id",
    "mismatched-id", "invalid-id", "missing-manifest", "wrong-version",
    "oversized-entry", "empty-entry", "too-many",
])
def test_migration_staging_and_archive_safety(migration_classes, tmp_path, scenario):
    subprocess.run(["java", "-ea", "-cp", str(migration_classes), "OnboardingMigrationTest",
                    scenario, str(tmp_path)], check=True)


def test_onboarding_uses_dedicated_non_activating_migration_path():
    source = IMPORTER.read_text(encoding="utf-8")
    assert "Intent.ACTION_OPEN_DOCUMENT" in source
    assert "Intent.EXTRA_ALLOW_MULTIPLE" in source
    assert "Intent.FLAG_GRANT_READ_URI_PERMISSION" in source
    staging = java_block(source, "private static void stage(")
    assert "controller.installPluginForMigration(" in staging
    assert "replacePluginSettings(" not in source
    assert "PluginPermissions.setGranted(" not in source
    assert "setEngineEnabled(" not in source
    assert "setPluginEnabled(" not in source
    assert "PluginsBackup.importAll(" not in source
