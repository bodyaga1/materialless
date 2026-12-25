"""JDK-only checks of first-launch onboarding eligibility and migration."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

from java_source import java_block


ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"


@unittest.skipUnless(shutil.which("javac"), "JDK required")
class OnboardingStateTests(unittest.TestCase):
    def test_first_launch_and_persisted_gate(self):
        source = (JAVA / "app/exteraless/onboarding/OnboardingState.java").read_text(
            encoding="utf-8"
        )
        methods = "\n".join(java_block(source, method) for method in (
            "public static boolean shouldShow(",
            "static boolean isFreshInstall(",
            "static boolean isOrdinaryLaunch(",
            "static boolean shouldResumeLogin(",
        ))
        harness = """
public class OnboardingStateTest {
    static final class Intent {
        static final String ACTION_MAIN = "android.intent.action.MAIN";
    }
    // METHODS

    static void expect(boolean expected, boolean actual, String scenario) {
        if (expected != actual) throw new AssertionError(scenario);
    }

    public static void main(String[] args) {
        expect(true, shouldShow(false, false, true, true, 0, false),
                "fresh launcher install");
        expect(true, shouldShow(false, true, false, true, 0, false),
                "resume pending wizard after process death or upgrade");
        expect(false, shouldShow(true, false, true, true, 0, false),
                "completed/skip must persist");
        expect(false, shouldShow(true, true, true, true, 0, false),
                "completed wins against pending");
        expect(false, shouldShow(false, false, false, true, 0, false),
                "existing logged-out upgraded install");
        expect(false, shouldShow(false, true, true, true, 1, false),
                "another account is activated");
        expect(false, shouldShow(false, true, true, true, 0, true),
                "resume existing login instead");
        expect(false, shouldShow(false, true, true, false, 0, false),
                "special intent must bypass onboarding");

        expect(true, isFreshInstall(1540, 1540), "initial install times");
        expect(false, isFreshInstall(1540, 1600), "updated install");
        expect(false, isFreshInstall(0, 0), "unknown install metadata");

        expect(true, isOrdinaryLaunch(false, Intent.ACTION_MAIN, false),
                "normal launcher");
        expect(false, isOrdinaryLaunch(false, Intent.ACTION_MAIN, true),
                "launcher action with explicit URI");
        expect(false, isOrdinaryLaunch(true, "android.intent.action.VIEW", true),
                "proxy/deep link");
        expect(false, isOrdinaryLaunch(true, "android.intent.action.SEND", false),
                "external share");
        expect(false, isOrdinaryLaunch(true, "android.intent.action.SEND_MULTIPLE", false),
                "external multishare");
        expect(false, isOrdinaryLaunch(false, null, false),
                "unknown initial action");
        expect(true, isOrdinaryLaunch(true, null, false),
                "resume after LaunchActivity clears its action");
        expect(false, isOrdinaryLaunch(true, null, true),
                "resumed explicit URI still bypasses onboarding");

        expect(true, shouldResumeLogin(true, true, true, 0), "explicit fast start resumes phone login");
        expect(false, shouldResumeLogin(false, true, true, 0), "unfinished welcome cannot resume login");
        expect(false, shouldResumeLogin(true, false, true, 0), "classic intro choice unchanged");
        expect(false, shouldResumeLogin(true, true, false, 0), "special links retain existing route");
        expect(false, shouldResumeLogin(true, true, true, 1), "active account supersedes handoff");
    }
}
""".replace("// METHODS", methods)
        with tempfile.TemporaryDirectory() as directory:
            test = Path(directory) / "OnboardingStateTest.java"
            test.write_text(harness, encoding="utf-8")
            subprocess.run(["javac", "-encoding", "UTF-8", "-d", directory, str(test)],
                           check=True)
            subprocess.run(["java", "-cp", directory, "OnboardingStateTest"],
                           check=True)
