"""Run the production import-session state machine on the host JDK."""
import shutil
import subprocess
from pathlib import Path
import pytest

ROOT = Path(__file__).resolve().parents[1]
SESSION = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding/OnboardingImportSession.java"

HARNESS = r"""
package app.exteraless.onboarding;
public class ImportSessionHarness {
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        OnboardingImportSession copying = new OnboardingImportSession("copying");
        check(copying.snapshot().busy(), "Copy phase is active");
        check(copying.stop(), "Can request stop during provider stall");
        check(!copying.mayCopy() && copying.snapshot().busy(), "Stop does not pretend the provider already returned");
        copying.staged(0, 3);
        check(copying.claimNext() == -1, "No install after a stopped copy");
        check(copying.finish(), "Can finish when the copy returns");
        check(copying.snapshot().state == OnboardingImportSession.State.CANCELED, "Canceled terminal result");

        OnboardingImportSession serial = new OnboardingImportSession("serial");
        serial.staged(1, 3);
        int first = serial.claimNext();
        check(first == 0 && serial.claimNext() == -1, "At most one engine submission");
        check(!serial.finish(), "Cannot delete while engine owns source");
        check(serial.record(first, true, false), "Accept actual callback");
        check(!serial.record(first, true, false), "Duplicate callback ignored");
        int second = serial.claimNext();
        check(second == 1, "Next file starts only after prior callback");
        check(!serial.record(first, false, false), "Stale callback cannot mutate current ticket");
        check(serial.stop(), "Stop remaining while engine is stalled");
        check(serial.claimNext() == -1 && !serial.finish(), "Keep the active source until callback");
        check(serial.record(second, false, true), "Current in-flight file may still finish");
        check(serial.claimNext() == -1 && serial.finish(), "No remaining file submitted");
        OnboardingImportSession.Snapshot partial = serial.snapshot();
        check(partial.imported == 1 && partial.skipped == 1 && partial.failed == 1, "Known counts preserved exactly");
        check(!partial.busy() && partial.state == OnboardingImportSession.State.CANCELED, "Honest canceled summary");
        check(!serial.record(second, true, false) && !serial.stop() && !serial.finish(), "Terminal state immutable");

        OnboardingImportSession normal = new OnboardingImportSession("normal");
        normal.staged(2, 1);
        check(normal.record(normal.claimNext(), false, false), "Record failure");
        check(normal.finish() && normal.snapshot().failed == 3, "Document and install failures counted");
        check(normal.snapshot().state == OnboardingImportSession.State.DONE, "Normal terminal state");
        OnboardingImportSession.Snapshot restored = new OnboardingImportSession.Snapshot("dead",
                OnboardingImportSession.State.STOPPING, 1, 0, 2).afterProcessDeath();
        check(restored.state == OnboardingImportSession.State.INTERRUPTED && !restored.busy()
                && restored.imported == 1 && restored.failed == 2, "Interrupted record, not false completion");
        check(normal.snapshot().afterProcessDeath().state == OnboardingImportSession.State.DONE, "Terminal result survives");
    }
}
"""


def test_import_session_state_machine(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    harness = tmp_path / "ImportSessionHarness.java"
    harness.write_text(HARNESS, encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), str(SESSION), str(harness)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "app.exteraless.onboarding.ImportSessionHarness"], check=True)
