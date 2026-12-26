"""Run the updater's manual-check path with a controllable network/UI boundary."""
import re
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
UPDATER = ROOT / "TMessagesProj/src/main/java/app/exteraless/updater/GitHubUpdater.java"


@unittest.skipUnless(shutil.which("javac") and shutil.which("java"), "JDK required")
class UpdaterChannelTests(unittest.TestCase):
    def test_switching_off_beta_discards_an_in_flight_beta_result(self):
        source = UPDATER.read_text(encoding="utf-8")
        check_now = source.split("    public static void checkNow(", 1)[1]
        check_now = "    public static void checkNow(" + check_now.split("\n    }", 1)[0] + "\n    }"
        fetch = source.split("    public static void fetch(CheckCallback callback)", 1)[1]
        fetch = "    public static void fetch(CheckCallback callback)" + re.split(
            r"\n    public static long lastCheck\(", fetch, maxsplit=1
        )[0]
        harness = r"""
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public class UpdaterChannelHarness {
    private static final LinkedBlockingQueue<Runnable> ui = new LinkedBlockingQueue<>();
    private static final String KEY_LAST_CHECK = "last_check";
    private static boolean beta = true;
    private static long generation;
    private static boolean checking, lastFailed;
    private static int acceptedChecks, completions;
    private static volatile boolean returnProblems;
    private static String problem;
    private static Release available;

    static boolean betaUpdates() { return beta; }
    private record ChannelSelection(boolean beta, long generation) {}
    static ChannelSelection channelSelection() { return new ChannelSelection(beta, generation); }
    private record AutomaticCheck(ChannelSelection selection, long policyGeneration) {}
    static boolean automaticCheckCurrent(AutomaticCheck scope) { throw new AssertionError("manual check used automatic scope"); }
    static void selectBeta(boolean value) { if (beta != value) { beta = value; generation++; } }
    static boolean isDownloading() { return false; }
    static void notifyChanged() {}
    static void rememberAvailable(Release found, Boolean newer, boolean failed) {
        available = found;
    }
    static Lookup latest(boolean includePrerelease, AutomaticCheck automatic) {
        return returnProblems ? new Lookup(null, includePrerelease ? "beta issue" : "stable issue")
                : new Lookup(new Release(includePrerelease), null);
    }
    static Boolean isNewer(Release release, boolean includePrerelease, AutomaticCheck automatic) {
        if (includePrerelease != release.beta) throw new AssertionError("Wrong lookup channel");
        return true;
    }
    static void loadChangelog(Release release, AutomaticCheck automatic) {}
    static UpdaterChannelHarness prefs() { return new UpdaterChannelHarness(); }
    UpdaterChannelHarness edit() { return this; }
    UpdaterChannelHarness putLong(String key, long value) { return this; }
    void apply() { acceptedChecks++; }
    static final class Release {
        final boolean beta;
        long channelGeneration;
        Release(boolean beta) { this.beta = beta; }
    }
    interface CheckCallback { void onChecked(Release release, Boolean newer, boolean failed); }
    interface DetailedCheckCallback { void onChecked(Release release, Boolean newer, boolean failed, String reason, boolean stale); }
    private record Lookup(Release release, String problem) {}
    static final class AndroidUtilities {
        static void runOnUIThread(Runnable callback) { ui.add(callback); }
    }
    static final class FileLog {
        static void e(String message, Exception error) {
            throw new AssertionError(message, error);
        }
    }

    private static void drainOne() throws InterruptedException {
        Runnable result = ui.poll(3, TimeUnit.SECONDS);
        if (result == null) throw new AssertionError("Updater did not produce a result");
        result.run();
    }

    public static void main(String[] args) throws InterruptedException {
        checkNow(() -> completions++);
        selectBeta(false);
        drainOne();
        if (available != null || completions != 0 || !checking || acceptedChecks != 0) {
            throw new AssertionError("Obsolete beta response updated stable state");
        }
        drainOne();
        if (available == null || available.beta || completions != 1 || checking || acceptedChecks != 1) {
            throw new AssertionError("Updater did not finish with a fresh stable result");
        }
        returnProblems = true;
        checkNow(null);
        drainOne();
        if (!"stable issue".equals(problem)) throw new AssertionError("tracked reason was not published");
        selectBeta(true);
        fetchDetailed((release, newer, failed, reason, stale) -> {
            if (!stale || release != null || reason != null) throw new AssertionError("superseded sheet response leaked");
        });
        selectBeta(false);
        drainOne();
        if (!"stable issue".equals(problem)) throw new AssertionError("raw sheet result contaminated tracked state");
        returnProblems = false;
        checkNow(() -> completions++);
        selectBeta(true);
        selectBeta(false);
        drainOne();
        if (!checking || completions != 1) throw new AssertionError("A-B-A accepted the obsolete request");
        drainOne();
        if (checking || completions != 2 || available == null || available.beta) throw new AssertionError("A-B-A did not fetch afresh");
    }
"""
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "UpdaterChannelHarness.java"
            path.write_text(harness + check_now + "\n" + fetch + "\n}", encoding="utf-8")
            subprocess.run(["javac", "-encoding", "UTF-8", str(path)], check=True)
            subprocess.run(["java", "-cp", directory, "UpdaterChannelHarness"], check=True)

    def test_channel_switch_during_download_refreshes_the_current_sheet(self):
        from java_source import java_block

        sheet = UPDATER.with_name("UpdaterSheet.java").read_text(encoding="utf-8")
        updater = UPDATER.read_text(encoding="utf-8")
        methods = "\n".join(java_block(sheet, signature) for signature in (
            "private static int currentChannelIndex(",
            "private void selectChannel(",
            "private void updateChannel(",
            "private void check(",
            "private void setState(",
            "private CharSequence checkedText(",
            "private CharSequence releaseDetails(",
            "private void updateAction(",
            "private void onAction(",
            "private void startDownload(",
            "public void dismiss(",
        ))
        fields = sheet[sheet.index("    private int state = -1;"):sheet.index("    public UpdaterSheet(")]
        generation = "\n".join(java_block(updater, signature) for signature in (
            "static boolean isCurrentChannelRelease(",
            "private static boolean mayHandOff(",
        ))
        harness = (ROOT / "tests/updater/UpdaterSheetChannelTest.java").read_text(encoding="utf-8")
        harness = (harness.replace("// PRODUCTION_FIELDS", fields)
                   .replace("// PRODUCTION_METHODS", methods)
                   .replace("// PRODUCTION_RELEASE_GENERATION", generation))
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "UpdaterSheetChannelTest.java"
            path.write_text(harness, encoding="utf-8")
            subprocess.run(["javac", "-encoding", "UTF-8", str(path)], check=True)
            subprocess.run(["java", "-cp", directory, "UpdaterSheetChannelTest"], check=True)

    def test_disabling_automatic_updates_retires_only_automatic_requests(self):
        from java_source import java_block

        source = UPDATER.read_text(encoding="utf-8")
        fields = "\n".join((
            "private static long channelGeneration;",
            "private record ChannelSelection(boolean beta, long generation) {}",
            source[source.index("    private record AutomaticCheck("):source.index("    private static boolean automaticEnabled(")],
        ))
        methods = "\n".join(java_block(source, signature) for signature in (
            "public static int autoHours(",
            "public static synchronized void setAutoHours(",
            "public static boolean betaUpdates(",
            "private static synchronized ChannelSelection channelSelection(",
            "public static synchronized void setBetaUpdates(",
            "public static synchronized long setUpdateChannel(",
            "public static synchronized boolean isEnabledChannelSelection(",
            "private static boolean automaticEnabled(",
            "private static synchronized void invalidateAutomaticCheck(",
            "private static synchronized AutomaticCheck beginAutomaticCheck(",
            "private static synchronized boolean automaticPolicyCurrent(",
            "private static synchronized boolean automaticCheckCurrent(",
            "private static synchronized boolean finishAutomaticCheck(",
            "private static long autoInterval(",
            "public static boolean isChecking(",
            "public static boolean hasChecked(",
            "public static boolean lastCheckFailed(",
            "public static String problem(",
            "public static void checkNow(",
            "public static Release available(",
            "private static void rememberAvailable(",
            "public static void refreshAvailable(",
            "public static synchronized void checkSelectedChannel(",
            "private static void startAutomaticOfferCheck(",
            "public static void check(boolean force)",
            "public static void fetch(CheckCallback",
            "public static void fetchDetailed(",
            "private static void fetchCurrentChannel(",
            "private static void fetch(boolean followChannelChanges,",
            "public static long lastCheck(",
        ))
        # Legacy radio handlers must keep the selection-scoped GitHub route;
        # normal explicit update links retain their separate force/manual path.
        for activity in ("SettingsActivity", "ProfileActivity"):
            radio = (ROOT / f"TMessagesProj/src/main/java/org/telegram/ui/{activity}.java").read_text(encoding="utf-8")
            self.assertEqual(radio.count("GitHubUpdater.checkSelectedChannel(selection);"), 2)
        version_start = source.index("    private static int[] version(")
        version_end = source.index("    private static void show(Release", version_start)
        version = "\n".join(re.findall(r"    private static final Pattern (?:VERSION|APK_BUILD_CODE) = .*;", source))
        version += "\n" + java_block(source, "private static Long apkBuildCode(")
        harness = (ROOT / "tests/updater/UpdaterAutomaticChannelTest.java").read_text(encoding="utf-8")
        harness = harness.replace("// PRODUCTION_FIELDS", fields).replace("// PRODUCTION_METHODS", methods)
        harness = harness.replace("// PRODUCTION_VERSION", version + "\n" + source[version_start:version_end])
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "UpdaterAutomaticChannelTest.java"
            path.write_text(harness, encoding="utf-8")
            subprocess.run(["javac", "-encoding", "UTF-8", str(path)], check=True)
            subprocess.run(["java", "-cp", directory, "UpdaterAutomaticChannelTest"], check=True)
