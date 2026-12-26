package tw.nekomimi.nekogram.helpers;

import com.google.gson.JsonObject;
import android.content.ContentResolver;
import android.net.Uri;
import tw.nekomimi.nekogram.utils.GsonUtil;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Actual Gson with UTF-8 filesystem fixtures. No Android accounts or preferences. */
public class LocalBackupParserParityFixture {
    static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static JsonObject legacy(File source) throws Exception {
        JsonObject parsed = GsonUtil.toJsonObject(new String(Files.readAllBytes(source.toPath()), StandardCharsets.UTF_8));
        if (parsed == null) throw new IOException("Invalid settings backup");
        return parsed;
    }
    static JsonObject read(File source) throws Exception {
        return LocalSettingsBackupReader.read(source);
    }
    static JsonObject readUri(File source) throws Exception {
        return LocalSettingsBackupReader.read(new ContentResolver(), source == null ? null : new Uri(source));
    }
    static File write(File directory, String name, String content) throws IOException {
        File source = new File(directory, name);
        Files.write(source.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return source;
    }
    static void parity(File directory) throws Exception {
        File strict = write(directory, "strict.json", "{\r\n\"nkmrcfg\":{\"title\":\"Привет 🌿\",\"number_long\":-9007199254740991,\"fraction_float\":1.25,\"enabled\":false},\"themeconfig\":{\"font\":1},\"exteralessFaveStickers\":{\"101\":\"YWJj\"}}\r\n");
        File lenient = write(directory, "legacy.json", "\ufeff{\n// Older hand-edited backup\nuserconfing:{ enabled: true },\n'nkmrcfg':{ title:'Настройки', number_long: -1234567890123, fraction_float: 1.5},\n/* portable appearance */ materialless_fonts:{family:1, weight_1:400},\nexteralessFaveStickers:{'101':'YWJj'}}\n");
        for (File source : new File[]{strict, lenient}) {
            JsonObject expected = legacy(source);
            JsonObject current = read(source);
            require(expected.equals(current), "same type/value tree as legacy parser for " + source.getName());
            require(expected.equals(readUri(source)), "direct SAF stream and legacy file yield identical parsed tree for " + source.getName());
            require(current.getAsJsonObject("nkmrcfg").get("number_long").isJsonPrimitive(), "long primitive kept");
            require(current.getAsJsonObject("nkmrcfg").get("fraction_float").isJsonPrimitive(), "float primitive kept");
            for (String key : new String[]{"number_long", "fraction_float"}) {
                require(current.getAsJsonObject("nkmrcfg").get(key).getAsString().equals(expected.getAsJsonObject("nkmrcfg").get(key).getAsString()), "legacy numeric spelling preserved: " + key);
            }
            require(current.getAsJsonObject("nkmrcfg").get("title").getAsString().equals(expected.getAsJsonObject("nkmrcfg").get("title").getAsString()), "multilingual UTF-8 content preserved");
            require(current.getAsJsonObject("exteralessFaveStickers").get("101").getAsString().equals("YWJj"), "unfiltered favorite section remains in returned JSON");
        }
        File favoritesOnly = write(directory, "favorites-only.json", "{\"exteralessFaveStickers\":{\"101\":\"YWJj\"}}");
        require(read(favoritesOnly).equals(legacy(favoritesOnly)), "favorites-only backup parsed without preference sections");
        require(readUri(favoritesOnly).equals(legacy(favoritesOnly)), "URI favorites-only backup preserves same unfiltered data");
        File empty = write(directory, "empty-object.json", "{}\n");
        require(read(empty).size() == 0 && readUri(empty).size() == 0, "valid but unsupported empty backup remains a parsed object on both paths");
    }
    @FunctionalInterface interface Read { JsonObject get(File source) throws Exception; }
    static boolean rejected(Read read, File source) {
        try { return read.get(source) == null; }
        catch (Exception expected) { return true; }
    }
    static void invalid(File directory) throws Exception {
        File[] files = new File[]{write(directory, "null.json", "null"), write(directory, "whitespace.json", " \r\n"),
                write(directory, "unterminated.json", "{\"nkmrcfg\": {"), write(directory, "array.json", "[1,2,3]"),
                write(directory, "scalar.json", "42"), write(directory, "extra-document.json", "{} {}"),
                new File(directory, "missing.json"), directory, null};
        for (File source : files) {
            String label = source == null ? "null File" : source.getName();
            require(rejected(LocalBackupParserParityFixture::legacy, source), "fixture must be invalid under legacy parsing: " + label);
            require(rejected(LocalBackupParserParityFixture::read, source), "candidate rejects same invalid backup: " + label);
            require(rejected(LocalBackupParserParityFixture::readUri, source), "direct URI candidate rejects same invalid backup: " + label);
        }
    }
    static void aboveCloudLimit(File directory) throws Exception {
        // Local backups can include additional local-only data; a cloud wire
        // ceiling must not silently reject a legitimate local document.
        final int chars = 32 * 1024 * 1024 + 17;
        File source = new File(directory, "large-local.json");
        try (FileOutputStream stream = new FileOutputStream(source)) {
            stream.write("{\"themeconfig\":{\"localText\":\"".getBytes(StandardCharsets.UTF_8));
            byte[] chunk = new byte[8192];
            java.util.Arrays.fill(chunk, (byte)'x');
            int remaining = chars;
            while (remaining > 0) {
                int count = Math.min(remaining, chunk.length);
                stream.write(chunk, 0, count);
                remaining -= count;
            }
            stream.write("y\"}}".getBytes(StandardCharsets.UTF_8));
        }
        require(source.length() > 32L * 1024 * 1024, "synthetic valid local file exceeds cloud JSON ceiling");
        checkLarge(read(source), chars, "file");
        checkLarge(readUri(source), chars, "direct URI");
    }
    static void checkLarge(JsonObject result, int chars, String detail) {
        String text = result.getAsJsonObject("themeconfig").get("localText").getAsString();
        require(text.length() == chars + 1 && text.charAt(0) == 'x' && text.charAt(chars) == 'y', "complete local-only value preserved above cloud payload ceilings: " + detail);
    }
    public static void main(String[] args) throws Exception {
        File directory = new File(args[1]);
        switch (args[0]) {
            case "legacy-parity": parity(directory); break;
            case "invalid-parity": invalid(directory); break;
            case "above-cloud-limit": aboveCloudLimit(directory); break;
            default: throw new AssertionError(args[0]);
        }
    }
}
