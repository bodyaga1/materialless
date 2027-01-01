"""Host tests for the actual Java state transitions and client privacy boundaries."""
import pathlib
import shutil
import subprocess
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
PACKAGE = ROOT / "TMessagesProj/src/main/java/app/exteraless/stats"


class ActiveInstallStatsClientTest(unittest.TestCase):
    @unittest.skipUnless(shutil.which("javac") and shutil.which("java"), "JDK required")
    def test_java_state_machine(self):
        harness = r"""
package app.exteraless.stats;

public class Harness {
    static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
    }
    public static void main(String[] args) {
        long t = 1000000000L;
        InstallStatsState s = InstallStatsState.fresh();
        check(s.consent == -1 && s.id == null && s.needsConsentPrompt(), "fresh denied");
        check(!s.eligible(t, true), "no unconsented traffic");
        check(s.needsConsentPrompt() && s.consent == -1 && s.id == null, "prompting grants nothing");
        InstallStatsState legacyGrant = new InstallStatsState(1, 0, "legacy", t, t);
        check(legacyGrant.needsConsentPrompt(), "existing participants see updated information once");
        InstallStatsState confirmed = legacyGrant.grant("unused");
        check(!confirmed.needsConsentPrompt() && confirmed.id.equals("legacy") && confirmed.success == t && confirmed.attempt == t,
              "existing grant is preserved; no new id or timing reset");
        InstallStatsState legacyDecline = new InstallStatsState(0, 0, null, 0, 0);
        check(legacyDecline.needsConsentPrompt() && !legacyDecline.eligible(t, true), "existing refusal stays off pending choice");
        check(!legacyDecline.decline().needsConsentPrompt() && legacyDecline.decline().id == null, "explicit refusal records prompt without generating id");
        check(legacyGrant.decline().pending() && !legacyGrant.decline().needsConsentPrompt(), "refusal revokes existing grant and records choice");
        check(legacyGrant.revoked().complete(true, "legacy", t).needsConsentPrompt(), "recovery of legacy pending deletion is not a new choice");
        s = s.grant("old");
        check(s.consent == 1 && s.eligible(t, true) && !s.needsConsentPrompt(), "grant");
        check(!s.eligible(t, false), "no background");
        check(s.nextDelay(t, false) == -1, "no background timer");
        s = s.attempted(t);
        check(!s.eligible(t + 100, true), "bounded retry");
        check(s.eligible(t + InstallStatsState.RETRY, true), "retry after error");
        check(s.nextDelay(t + 100, true) == InstallStatsState.RETRY - 100, "pending retry is scheduled");
        s = s.complete(false, "old", t);
        check(!s.eligible(t + InstallStatsState.DAY - 1, true), "24h successful limit");
        check(s.eligible(t + InstallStatsState.DAY, true), "next day");
        check(s.nextDelay(t + 1, true) == InstallStatsState.DAY - 1, "next heartbeat timer");
        InstallStatsState rollback = s.normalizeClock(t - 1000);
        check(rollback.id.equals(s.id) && rollback.consent == s.consent && rollback.nextDelay(t - 1000, true) == InstallStatsState.DAY,
              "clock rollback bounds next heartbeat without extra transmission");
        s = s.decline();
        check(s.consent == 0 && s.pending() && s.eligible(t, true), "immediate deletion");
        check(s.grant("new") == s, "no re-enable pending");
        check(s.complete(false, "old", t) == s, "late heartbeat cannot resurrect");
        check(s.complete(true, "wrong", t) == s, "mismatched token");
        s = s.attempted(t);
        check(!s.eligible(t + 1, true), "deletion error retry bounded");
        check(s.eligible(t + InstallStatsState.RETRY, true), "deletion retry");
        check(s.nextDelay(t + 1, true) == InstallStatsState.RETRY - 1, "deletion retry timer");
        check(s.normalizeClock(t - 1000).nextDelay(t - 1000, true) == InstallStatsState.RETRY, "clock rollback bounds deletion retry");
        s = s.complete(true, "old", t);
        check(s.id == null && !s.pending() && !s.eligible(t, true), "verified forget");
        s = s.grant("new");
        check(s.id.equals("new"), "new explicit grant");
        check(s.complete(false, "old", t) == s, "stale earlier token ignored");
        check(InstallStatsState.fresh().decline().id == null, "declining generates nothing");
        java.io.File marker = InstallStatsState.promptMarker(new java.io.File(args[0]));
        check(InstallStatsState.fresh().needsConsentPrompt(marker), "no marker on a new installation");
        check(!InstallStatsState.promptRecorded(marker), "showing the dialog cannot record a choice");
        InstallStatsState.rememberPromptChoice(marker);
        check(marker.length() == 0 && InstallStatsState.promptRecorded(marker), "only empty choice marker is stored");
        check(!InstallStatsState.fresh().needsConsentPrompt(marker), "new process/changed origin doesn't repeat prompt");
        check(!InstallStatsState.fresh().eligible(t, true), "choice marker cannot grant reporting");
        check(InstallStatsState.fresh().grant("manual").eligible(t, true), "marker does not block manual opt-in");
        InstallStatsState.rememberPromptChoice(marker);
        check(InstallStatsState.promptRecorded(marker), "idempotent marker creation");
    }
}
"""
        with tempfile.TemporaryDirectory() as temp:
            path = pathlib.Path(temp)
            source = path / "Harness.java"
            source.write_text(harness)
            subprocess.run(["javac", "-d", temp, str(PACKAGE / "InstallStatsState.java"), str(source)], check=True)
            subprocess.run(["java", "-cp", temp, "app.exteraless.stats.Harness", temp], check=True)

    def test_network_and_consent_boundaries(self):
        source = (PACKAGE / "ActiveInstallStats.java").read_text()
        for required in (
            "BuildConfig.ACTIVE_INSTALLS_URL",
            '!"https".equals(uri.getScheme())',
            'uri.getRawUserInfo() != null',
            'uri.getRawQuery() != null',
            'uri.getRawFragment() != null',
            ".cookieJar(CookieJar.NO_COOKIES)",
            ".followRedirects(false)",
            ".followSslRedirects(false)",
            ".retryOnConnectionFailure(false)",
            ".callTimeout(15, TimeUnit.SECONDS)",
            "context.getNoBackupFilesDir()",
            "new byte[32]",
            "new SecureRandom().nextBytes(bytes)",
            "Executors.newSingleThreadExecutor()",
            'createRequest("/v1/counts", null)',
            'deletion ? "/v1/forget" : "/v1/heartbeat"',
            'Boolean.TRUE.equals(response.opt("ok"))',
            'response.code() != 200',
            "output.size() + read > MAX_RESPONSE",
            "if (!isAvailable() || !load()) return false;",
            "countsCallbacks.add(callback)",
            "if (countsQueued) return;",
            "if (dirty || !foreground",
            "state.complete(deletion, id",
            "heartbeatCall.cancel()",
            "revocation.createNewFile()",
            "state.needsConsentPrompt(promptMarker)",
            "InstallStatsState.rememberPromptChoice(promptMarker)",
            "AndroidUtilities.cancelRunOnUIThread(UPDATE_TICK)",
            "long delay = state.nextDelay(now, foreground)",
            "AndroidUtilities.runOnUIThread(UPDATE_TICK, Math.min(delay, InstallStatsState.RETRY))",
        ):
            self.assertIn(required, source)
        for forbidden in ("UserConfig", "SharedPreferences", "Settings.Secure", "FileLog", "android_id", "TelegramId"):
            self.assertNotIn(forbidden, source)
        self.assertEqual(source.count('new JSONObject().put("id", id)'), 1)


if __name__ == "__main__":
    unittest.main()
