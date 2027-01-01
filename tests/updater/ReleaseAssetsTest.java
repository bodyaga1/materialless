import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

public class ReleaseAssetsTest {
    static class Build { static String[] SUPPORTED_ABIS = {"x86_64", "x86"}; }
    static class JSONObject {
        final String name;
        JSONObject(String name) { this.name = name; }
        String optString(String key) { return name; }
    }
    static class JSONArray {
        final List<JSONObject> assets = new ArrayList<>();
        JSONArray(String... names) { for (String name : names) assets.add(new JSONObject(name)); }
        int length() { return assets.size(); }
        JSONObject optJSONObject(int index) { return assets.get(index); }
    }

    // PRODUCTION_SELECTION

    static void expect(String abi, String expected, String... names) {
        Build.SUPPORTED_ABIS = new String[]{abi};
        JSONObject asset = pickAsset(new JSONArray(names));
        String actual = asset == null ? null : asset.name;
        if (!Objects.equals(expected, actual)) throw new AssertionError(abi + ": expected " + expected + ", got " + actual);
    }

    static void checkArchive(boolean compatible) throws Exception {
        File dir = Files.createTempDirectory("release-assets-").toFile();
        File zip = new File(dir, "release.zip");
        File apk = null;
        try {
            try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
                for (String name : compatible ? new String[]{"arm64-v8a.apk", "nested/x86_64.apk"} : new String[]{"arm64-v8a.apk"}) {
                    out.putNextEntry(new ZipEntry(name));
                    out.write(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    out.closeEntry();
                }
            }
            Build.SUPPORTED_ABIS = new String[]{"x86_64"};
            try {
                apk = extractApk(zip, dir);
                if (!compatible) throw new AssertionError("An incompatible APK must not be extracted for installation");
                if (!"x86_64.apk".equals(apk.getName())) throw new AssertionError("Wrong archive member: " + apk);
            } catch (IllegalStateException error) {
                if (compatible) throw error;
            }
        } finally {
            if (apk != null) apk.delete();
            zip.delete();
            dir.delete();
        }
    }

    static void rejectOversizedArchiveMember() throws Exception {
        File dir=Files.createTempDirectory("updater-zip-limit-").toFile();
        File zip=new File(dir,"release.zip");
        File apk=new File(dir,"client.apk");
        try {
            try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(zip))){
                out.putNextEntry(new ZipEntry("client.apk"));
                out.write(1);out.closeEntry();
            }
            // Lie in the central directory without allocating or inflating a large file.
            byte[] data=Files.readAllBytes(zip.toPath());
            for(int i=0;i+28<data.length;i++){
                if(data[i]==0x50&&data[i+1]==0x4b&&data[i+2]==0x01&&data[i+3]==0x02){
                    data[i+24]=(byte)0xff; data[i+25]=(byte)0xff;
                    data[i+26]=(byte)0xff; data[i+27]=(byte)0x7f; break;
                }
            }
            Files.write(zip.toPath(),data);
            try { extractApk(zip,dir); throw new AssertionError("Oversized member extracted"); }
            catch(IllegalStateException expected) {}
            if(apk.exists())throw new AssertionError("Oversized member left a file");
        } finally { apk.delete();zip.delete();dir.delete(); }
    }

    public static void main(String[] args) throws Exception {
        expect("x86_64", null, "client-arm64-v8a.apk");
        expect("arm64-v8a", null, "client-x86_64.apk");
        expect("x86", null, "client-x86_64.apk");
        expect("x86_64", "client-universal.apk", "client-arm64-v8a.apk", "client-universal.apk");
        expect("arm64-v8a", "client-arm64-v8a.zip", "client-universal.apk", "client-arm64-v8a.zip");
        expect("x86_64", "client-x86_64.apk", "client-x86_64.zip", "client-x86_64.apk");
        expect("arm64-v8a", "client.apk", "client.apk");
        expect("arm64-v8a", null, "mapping.zip", "source.zip", "symbols.zip");
        Build.SUPPORTED_ABIS = new String[]{"arm64-v8a"};
        JSONObject lower = pickAsset(new JSONArray("materialless-v1.9.3-beta.1-abcdef0-1347.apk"), 1348);
        if (lower != null) throw new AssertionError("semantic-version increase cannot offer a lower Android code");
        JSONObject equal = pickAsset(new JSONArray("materialless-v1.9.2-abcdef0-1348.apk"), 1348);
        if (equal == null) throw new AssertionError("equal-code beta to Stable is valid");
        JSONObject fallback = pickAsset(new JSONArray("materialless-v1.9.3-beta.1-abcdef0-1347-arm64-v8a.apk", "materialless-v1.9.2-abcdef0-1348.apk"), 1348);
        if (fallback == null || !fallback.name.endsWith("1348.apk")) throw new AssertionError("skip lower code before ABI selection");
        if (pickAsset(new JSONArray("materialless-v1.9.3-beta.1-abcdef0-1349.apk"), 1348) == null) throw new AssertionError("higher code is valid");
        if (pickAsset(new JSONArray("old-release.apk"), 1348) == null) throw new AssertionError("unknown legacy name is not assumed to be a downgrade");
        checkArchive(false);
        checkArchive(true);
        rejectOversizedArchiveMember();
        System.out.println("Release APK selection: all checks passed");
    }
}
