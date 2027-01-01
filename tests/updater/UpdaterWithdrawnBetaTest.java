import app.exteraless.updater.ReleaseChangelog;

import java.text.SimpleDateFormat;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class UpdaterWithdrawnBetaTest {
    private static final String REPO = "bodyaga1/materialless";
    private static final String API = "https://api.github.com/repos/" + REPO;
    private static final String BAD1 = "fabdeffbcef340421e481f64b399f031ec0ba0a1";
    private static final String BAD2 = "0c25f9b8ba146e4ca4db8b41bc8e8f08ea572b23";
    private static final String FLOOR = "61760ff1dc73b14c50cbcb5227f6e1522b8f85dd";
    private static final String NEXT = "02ef2a725e799018498976b46ade2cd19dd2df58";
    private static final String STABLE = "a3cbc4b847a75d594168765d5c00b5159e07c33c";
    private static String problem;
    private static JSONObject releases, latestStable;
    private static int unexpectedTargets, latestRequests;
    private static boolean failLatest;
    private static Integer compareAhead;
    private static AutomaticCheck retireAfterList;

    static class Build { static String[] SUPPORTED_ABIS = {"arm64-v8a"}; }
    static class BuildConfig {
        static String BUILD_COMMIT_ID;
        static int VERSION_CODE = 1347;
        static long BUILD_TIMESTAMP;
    }
    static class BuildVars { static String BUILD_VERSION_STRING; }
    static class TextUtils { static boolean isEmpty(String s) { return s == null || s.isEmpty(); } }
    static class LocaleController {
        static LocaleController getInstance() { return new LocaleController(); }
        Locale getCurrentLocale() { return Locale.ENGLISH; }
    }
    static class Uri { static String encode(String s) { return s; } }
    static class FileLog {
        static void w(String message) { unexpectedTargets++; }
        static void e(String message, Exception failure) {}
    }
    record Lookup(Release release, String problem) {}
    static class AutomaticCheck { boolean current = true; }
    static boolean automaticCheckCurrent(AutomaticCheck automatic) { return automatic.current; }
    static class JSONObject {
        final HashMap<String, Object> values = new HashMap<>();
        JSONObject put(String k, Object v) { values.put(k, v); return this; }
        String optString(String k) { return optString(k, ""); }
        String optString(String k, String fallback) { return values.get(k) instanceof String s ? s : fallback; }
        boolean optBoolean(String k) { return Boolean.TRUE.equals(values.get(k)); }
        int optInt(String k, int fallback) { return values.get(k) instanceof Number n ? n.intValue() : fallback; }
        long optLong(String k) { return values.get(k) instanceof Number n ? n.longValue() : 0L; }
        JSONArray optJSONArray(String k) { return values.get(k) instanceof JSONArray a ? a : null; }
        JSONObject optJSONObject(String k) { return values.get(k) instanceof JSONObject o ? o : null; }
    }
    static class JSONArray {
        final List<JSONObject> values;
        JSONArray(JSONObject... objects) { values = new ArrayList<>(List.of(objects)); }
        int length() { return values.size(); }
        JSONObject optJSONObject(int i) { return i >= 0 && i < values.size() ? values.get(i) : null; }
    }
    static String tr(String ru, String en) { return en; }
    static JSONObject getJson(String url) {
        if (url.equals(API + "/releases?per_page=10")) {
            if (retireAfterList != null) retireAfterList.current = false;
            return releases;
        }
        if (url.equals(API + "/releases/latest")) {
            latestRequests++;
            if (failLatest) throw new IllegalStateException("latest Stable offline");
            return latestStable;
        }
        if (url.contains("/compare/") && compareAhead != null) {
            return new JSONObject().put("ahead_by", compareAhead);
        }
        throw new AssertionError("Unexpected network request: " + url);
    }

    // PRODUCTION_RELEASE
    // PRODUCTION_SELECTION
    // PRODUCTION_ADAPTERS
    // PRODUCTION_NOTES_LANGUAGE

    private static JSONObject release(String tag, String commit, boolean beta, int code, String date) {
        String asset = "materialless-v" + tag.replaceFirst("^v", "").replaceFirst("-v[1-9][0-9]*$", "") + "-" + commit.substring(0, 7) + "-" + code + ".apk";
        return new JSONObject().put("tag_name", tag).put("target_commitish", commit)
                .put("prerelease", beta).put("published_at", date)
                .put("assets", new JSONArray(new JSONObject().put("name", asset).put("size", 128)));
    }

    private static JSONObject bad1() { return release("1.9.3-beta.1", BAD1, true, 1347, "2026-12-26T13:35:07Z"); }
    private static JSONObject bad2() { return release("1.9.3-beta.2", BAD2, true, 1347, "2026-12-26T14:50:02Z"); }
    private static JSONObject stable() { return release("1.9.2-v2", STABLE, false, 1347, "2026-12-26T11:53:56Z"); }
    private static JSONObject floor() { return release("1.9.2-beta.3", FLOOR, true, 1347, "2026-12-26T15:10:26Z"); }

    private static void fixture(String installedLabel, String installedCommit, JSONObject... available) {
        BuildVars.BUILD_VERSION_STRING = installedLabel;
        BuildConfig.BUILD_COMMIT_ID = installedCommit.substring(0, 7);
        BuildConfig.VERSION_CODE = 1347;
        releases = new JSONObject().put("items", new JSONArray(available));
        unexpectedTargets = latestRequests = 0;
        latestStable = null;
        failLatest = false;
        compareAhead = null;
        retireAfterList = null;
    }

    private static Release expect(boolean beta, String tag) throws Exception {
        Release release = lookup(beta, null).release();
        if (tag == null ? release != null : release == null || !tag.equals(release.tag)) {
            throw new AssertionError("Expected " + tag + ", got " + (release == null ? "null" : release.tag));
        }
        return release;
    }

    private static void verifyRetainedBetaHistory() throws Exception {
        JSONObject[] betaPage = new JSONObject[10];
        for (int i = 0; i < betaPage.length; i++) {
            betaPage[i] = release("1.9.3-beta." + (12 - i), NEXT, true, 1357 - i, "2026-12-27T15:10:26Z");
        }
        fixture("1.9.1", STABLE, betaPage);
        expect(false, null); // 404 really means no published Stable.
        if (latestRequests != 1) throw new AssertionError("Full page must check latest Stable independently");
        latestStable = stable();
        expect(false, "1.9.2-v2");
        expect(true, "1.9.3-beta.12");
        latestStable = release("v1.9.4", NEXT, false, 1370, "2026-12-28T15:10:26Z");
        expect(true, "v1.9.4");

        // A valid older Stable on the first page must not hide a newer
        // published revision whose commit date is older than that page.
        JSONObject[] mixedPage = betaPage.clone();
        mixedPage[9] = release("v1.9.1", STABLE, false, 1347, "2026-12-20T11:53:56Z");
        fixture("1.9.1", STABLE, mixedPage);
        latestStable = stable();
        expect(false, "1.9.2-v2");
        failLatest = true;
        expect(false, "v1.9.1");
        expect(true, "1.9.3-beta.12");

        fixture("1.9.1", STABLE, betaPage);
        failLatest = true;
        expect(true, "1.9.3-beta.12");
        try {
            lookup(false, null);
            throw new AssertionError("Failed latest Stable lookup with no usable list candidate must report failure");
        } catch (IllegalStateException expected) {
            if (!"latest Stable offline".equals(expected.getMessage())) throw expected;
        }

        // Supplemental candidates cannot escape the ordinary channel,
        // build-code, asset, draft or withdrawn-release checks.
        fixture("1.9.1", STABLE, betaPage);
        for (JSONObject rejected : new JSONObject[]{
                release("1.9.9-beta.9", NEXT, false, 1900, "2026-12-28T15:10:26Z"),
                release("v1.9.9", NEXT, true, 1900, "2026-12-28T15:10:26Z"),
                release("v1.9.9", NEXT, false, 1900, "2026-12-28T15:10:26Z").put("draft", true),
                release("v1.9.9", NEXT, false, 1900, "2026-12-28T15:10:26Z").put("name", "1.9.9-beta.9"),
                release("v1.9.9", NEXT, false, 1900, "2026-12-28T15:10:26Z").put("assets",
                        new JSONArray(new JSONObject().put("name", "materialless-v1.9.9-beta.9-abcdef0-1900.apk"))),
                release("v1.9.9", NEXT, false, 1346, "2026-12-28T15:10:26Z"),
                release("v1.9.9", NEXT, false, 1900, "2026-12-28T15:10:26Z").put("assets", new JSONArray()),
                release("", NEXT, false, 1900, "2026-12-28T15:10:26Z"),
                bad2()
        }) {
            latestStable = rejected;
            expect(false, null);
            expect(true, "1.9.3-beta.12");
        }

        // Short pages remain a single network request.
        fixture("1.9.1", STABLE, stable());
        latestStable = release("v1.9.4", NEXT, false, 1370, "2026-12-28T15:10:26Z");
        expect(false, "1.9.2-v2");
        if (latestRequests != 0) throw new AssertionError("Short release list triggered extra request");

        // Turning automatic updates off while the list was in flight
        // must not issue a supplementary request for a retired operation.
        fixture("1.9.1", STABLE, betaPage);
        latestStable = stable();
        retireAfterList = new AutomaticCheck();
        if (lookup(false, retireAfterList).release() != null || latestRequests != 0)
            throw new AssertionError("Retired automatic lookup issued another request");
    }

    private static void verifyClosedBetaUpgrade() throws Exception {
        // Public Stable 1.9.4 (1391), public Beta 1.9.5-beta.1 (1392), and
        // closed CI-only build 1.9.5-beta.1-closed.1 (1392) built on its descendant.
        String closed = "1.9.5-beta.1-closed.1-998f838";
        JSONObject publicStable = release("v1.9.4", STABLE, false, 1391, "2026-12-30T19:13:36Z");
        JSONObject publicBeta = release("1.9.5-beta.1", "af1c800fffe0a71b6b239e32f2540d64435f6fb0", true,
                1392, "2026-12-31T13:12:58Z");
        fixture(closed, "998f838c8a8c068c67dcce4256df938492f6da2d", publicBeta, publicStable);
        BuildConfig.VERSION_CODE = 1392;
        compareAhead = 0;
        expect(false, null); // Stable is not an installable downgrade.
        if (!Boolean.FALSE.equals(newer(expect(true, "1.9.5-beta.1"), true))) {
            throw new AssertionError("Closed Beta was offered its public ancestor again");
        }
        JSONObject nextBeta = release("1.9.5-beta.2", NEXT, true, 1393, "2027-01-01T10:00:00Z");
        fixture(closed, "998f838c8a8c068c67dcce4256df938492f6da2d", nextBeta, publicBeta, publicStable);
        BuildConfig.VERSION_CODE = 1392;
        expect(false, null);
        if (!Boolean.TRUE.equals(newer(expect(true, "1.9.5-beta.2"), true))) {
            throw new AssertionError("Closed Beta cannot migrate to the next public Beta");
        }
        JSONObject nextStable = release("v1.9.5", STABLE, false, 1394, "2027-01-01T11:00:00Z");
        fixture(closed, "998f838c8a8c068c67dcce4256df938492f6da2d", nextStable, nextBeta, publicBeta, publicStable);
        BuildConfig.VERSION_CODE = 1392;
        if (!Boolean.TRUE.equals(newer(expect(false, "v1.9.5"), false))
                || !Boolean.TRUE.equals(newer(expect(true, "v1.9.5"), true))) {
            throw new AssertionError("Closed Beta cannot migrate to the newer public Stable");
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            // Actual release sets before the corrected 1.9.3 candidate is published.
            fixture("1.9.1", STABLE, bad2(), floor(), bad1(), stable());
            expect(true, "1.9.2-v2");
            expect(false, "1.9.2-v2");
            if (unexpectedTargets != 0) throw new AssertionError("Exact known targets should not warn");
            fixture("1.9.2-beta.3", FLOOR, bad2().put("target_commitish", STABLE),
                    bad1().put("target_commitish", ""), floor());
            expect(true, "1.9.2-beta.3");
            if (unexpectedTargets != 2) throw new AssertionError("Reused or missing targets must be reported");
            fixture("1.9.2-beta.3", FLOOR, bad2(), bad1());
            expect(true, null);
        }

        // Higher SemVer ships on the normal upgrade path, including to unpatched 1.9.3-beta.2.
        JSONObject corrected = release("1.9.3-beta.3", NEXT, true, 1348, "2026-12-27T15:10:26Z");
        for (String installed : new String[]{"1.9.3-beta.1", "1.9.3-beta.2", "1.9.2-beta.3", "1.9.2"}) {
            String sha = installed.endsWith("beta.1") ? BAD1 : installed.endsWith("beta.2") ? BAD2 : FLOOR;
            fixture(installed, sha, bad2(), floor(), bad1(), stable(), corrected);
            if (!Boolean.TRUE.equals(newer(expect(true, "1.9.3-beta.3"), true))) {
                throw new AssertionError("Corrected Beta must upgrade " + installed);
            }
            expect(false, "1.9.2-v2");
        }
        JSONObject futureStable = release("v1.9.3", NEXT, false, 1348, "2026-12-27T16:10:26Z");
        fixture("1.9.2", STABLE, bad2(), stable(), floor(), corrected, futureStable);
        expect(false, "v1.9.3");
        expect(true, "v1.9.3");
        verifyRetainedBetaHistory();
        verifyClosedBetaUpgrade();
        System.out.println("Updater withdrawn Beta and retained history checks passed");
    }
}
