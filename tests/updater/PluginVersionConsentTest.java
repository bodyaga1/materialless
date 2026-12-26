import java.io.File;
import java.util.List;
import java.util.Map;
class PluginVersionConsentTest {
    static final class Activity { boolean finishing; boolean isFinishing() { return finishing; } }
    static final class Params {}
    static final class Plugin {
        String id = "sample", appVersion, appVersionReviewDigest, reviewedFileDigest;
        Plugin(String digest) { appVersion = digest == null ? ">=13.1.1" : ">=@FUTURE_APP_VERSION@"; appVersionReviewDigest = digest; reviewedFileDigest = digest != null ? digest : "normal-hash"; }
        String getDisplayName() { return "Sample"; }
    }
    static final class PluginsConstants { static final String APP_COMPAT_VERSION = "@APP_COMPAT_VERSION@"; }
    static final class R {
        static class string {
            static String PluginsAppVersionWarning="warning", PluginsAppVersionWarningText="details",
                    PluginsAppVersionTryAnyway="try", Cancel="cancel";
        }
    }
    static final class LocaleController {
        static String getString(String value) { return value; }
        static String formatString(String key, Object... args) { return key + java.util.Arrays.toString(args); }
    }
    static final class AlertDialog {
        interface Click { void invoke(Object dialog, int which); }
        static Builder shown;
        static class Builder {
            Click positive, negative;
            String message;
            Builder(Activity activity) {}
            Builder setTitle(String value) { return this; }
            Builder setMessage(String value) { message = value; return this; }
            Builder setPositiveButton(String label, Click click) { assert label.equals("try"); positive = click; return this; }
            Builder setNegativeButton(String label, Click click) { assert label.equals("cancel"); negative = click; return this; }
            void show() { shown = this; }
        }
    }
    static final class PluginInstallBottomSheet {
        interface Delegate { void onInstall(List<String> granted, boolean enable); }
        static Delegate current;
        PluginInstallBottomSheet(Activity a, File f, Params p, Plugin plugin, Map<String,List<String>> offered, Delegate d) { current = d; }
        void show() {}
    }
    static final class PluginCapabilityScan {
        static boolean stored;
        static void store(String pluginId, Map<String,List<String>> caps) { stored = true; }
    }
    static final class TextUtils { static boolean isEmpty(String s) { return s == null || s.isEmpty(); } }
    static final class PluginPermissions {
        static final String HOOKS="hooks", NATIVE="native";
        static List<String> granted;
        static void setGranted(String id, List<String> perms) { granted = List.copyOf(perms); }
    }
    static final class PluginTrustLevel {
        static final int ISOLATED=0, GATED=1, TRUSTED=2;
        static int level = -1;
        static void setLevel(String id, int value) { level = value; }
    }
    static int installs;
    static String seenDigest, seenId, seenFileDigest;
    static boolean seenEnable;
    static Runnable checkedGrant;
    static void install(Activity a, File file, String id, boolean enable, String fileDigest, String digest, Runnable apply) {
        installs++; seenId=id; seenEnable=enable; seenDigest=digest; seenFileDigest=fileDigest; checkedGrant=apply;
    }
    // METHODS
    static Activity show(String digest) {
        Activity a = new Activity();
        showConsentSheet(a, new File("test.plugin"), new Params(), new Plugin(digest), Map.of(), Map.of());
        return a;
    }
    public static void main(String[] args) {
        // An unsupported minimum must show a second confirmation and not yet install or grant.
        show("verified-hash");
        PluginInstallBottomSheet.current.onInstall(List.of("network"), true);
        assert AlertDialog.shown != null && AlertDialog.shown.message.contains("@FUTURE_APP_VERSION@") && AlertDialog.shown.message.contains("@APP_COMPAT_VERSION@");
        assert installs == 0 && PluginPermissions.granted == null && !PluginCapabilityScan.stored;
        assert AlertDialog.shown.negative == null; // cancel dismisses and does nothing
        AlertDialog.shown = null;
        assert installs == 0 && PluginPermissions.granted == null;
        // An affirmative user action passes the exact approved digest and exact permission choice.
        show("verified-hash");
        PluginInstallBottomSheet.current.onInstall(List.of("network"), true);
        AlertDialog.shown.positive.invoke(null, 0);
        assert installs == 1 && seenEnable && seenId.equals("sample") && seenDigest.equals("verified-hash") && seenFileDigest.equals("verified-hash");
        assert PluginPermissions.granted == null;
        checkedGrant.run(); // simulated controller preflight complete
        assert PluginPermissions.granted.equals(List.of("network")) && PluginTrustLevel.level == PluginTrustLevel.GATED;
        assert PluginCapabilityScan.stored;
        AlertDialog.shown = null;
        // No eligibility token never requests an exception (normal or SDK-blocked path).
        show(null);
        PluginInstallBottomSheet.current.onInstall(List.of(), false);
        assert AlertDialog.shown == null && installs == 2 && seenDigest == null && seenFileDigest.equals("normal-hash") && !seenEnable;
        // An abandoned activity does not install after the confirmation.
        Activity abandoned = show("other-hash");
        PluginInstallBottomSheet.current.onInstall(List.of("native"), true);
        abandoned.finishing = true;
        AlertDialog.shown.positive.invoke(null,0);
        assert installs == 2 && PluginPermissions.granted.equals(List.of("network"));
    }
}
