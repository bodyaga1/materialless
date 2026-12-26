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

        // Timeout is a busy, unknown outcome, not a counted failure or cancellation.
        OnboardingImportSession waiting = new OnboardingImportSession("waiting");
        waiting.staged(2, 4);
        int known = waiting.claimNext();
        check(waiting.record(known, true, false), "Prior actual import result");
        int delayed = waiting.claimNext();
        check(!waiting.waitForInstaller(known) && !waiting.waitForInstaller(-1), "Stale timer cannot stop newer ticket");
        check(waiting.snapshot().state == OnboardingImportSession.State.INSTALLING, "Stale timer preserves active phase");
        check(waiting.waitForInstaller(delayed), "Matching active installer can become delayed");
        OnboardingImportSession.Snapshot pending = waiting.snapshot();
        check(pending.state == OnboardingImportSession.State.WAITING_INSTALLER && pending.busy(), "Unknown install remains busy");
        check(pending.imported == 1 && pending.skipped == 0 && pending.failed == 2, "Delay changes no outcome counts");
        check(!waiting.waitForInstaller(delayed) && !waiting.stop(), "Repeated timeout or stop cannot downgrade waiting phase");
        check(waiting.claimNext() == -1 && !waiting.finish(), "Source remains owned, no next admission or terminal state");
        OnboardingImportSession.Snapshot pendingAfterDeath = pending.afterProcessDeath();
        check(pendingAfterDeath.state == OnboardingImportSession.State.INTERRUPTED && !pendingAfterDeath.busy()
                && pendingAfterDeath.imported == 1 && pendingAfterDeath.failed == 2, "Process death preserves only known results");
        check(waiting.record(delayed, false, true), "Late actual duplicate resolves current ticket");
        check(!waiting.record(delayed, true, false), "Duplicate late result ignored");
        check(waiting.claimNext() == -1 && waiting.finish(), "No further installer admission after delayed callback");
        check(waiting.snapshot().state == OnboardingImportSession.State.CANCELED && waiting.snapshot().imported == 1
                && waiting.snapshot().skipped == 1 && waiting.snapshot().failed == 2, "Late canceled receipt has exact counts");

        OnboardingImportSession stoppedWaiting = new OnboardingImportSession("stopped-waiting");
        stoppedWaiting.staged(0, 2);
        int stoppedTicket = stoppedWaiting.claimNext();
        check(stoppedWaiting.stop() && stoppedWaiting.waitForInstaller(stoppedTicket), "User stop can become delayed");
        check(stoppedWaiting.record(stoppedTicket, false, false) && stoppedWaiting.finish(), "Actual late failure settles stopped import");
        check(stoppedWaiting.snapshot().state == OnboardingImportSession.State.CANCELED && stoppedWaiting.snapshot().failed == 1,
                "Only actual failure is counted");

        OnboardingImportSession resultFirst = new OnboardingImportSession("result-first");
        resultFirst.staged(0, 2);
        int won = resultFirst.claimNext();
        check(resultFirst.record(won, true, false) && !resultFirst.waitForInstaller(won), "Callback that wins timeout race is not delayed");
        check(resultFirst.claimNext() == 1, "Resolved callback permits ordinary next claim");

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

        // A confirmed global startup failure is neither a bad plugin nor a
        // duplicate. Count unattempted staged files, including the owned one.
        OnboardingImportSession unavailable = new OnboardingImportSession("engine");
        unavailable.staged(1, 64);
        int engineTicket = unavailable.claimNext();
        check(engineTicket == 0 && !unavailable.finish(), "Engine owns first file");
        check(unavailable.record(engineTicket, false, false, true), "Typed actual engine startup receipt");
        OnboardingImportSession.Snapshot blocked = unavailable.snapshot();
        check(blocked.state == OnboardingImportSession.State.FINALIZING && blocked.busy(),
                "Actual receipt settles installer ownership but terminal cleanup is not yet claimed");
        check(blocked.imported == 0 && blocked.skipped == 0 && blocked.failed == 1
                && blocked.notAttempted == 64, "Startup failure does not inflate file-failure counts");
        check(unavailable.claimNext() == -1 && !unavailable.stop()
                && !unavailable.record(engineTicket, true, false), "No further admission or duplicate result");
        OnboardingImportSession.Snapshot blockedAfterDeath = blocked.afterProcessDeath();
        check(blockedAfterDeath.state == OnboardingImportSession.State.INTERRUPTED && !blockedAfterDeath.busy()
                && blockedAfterDeath.notAttempted == 64 && blockedAfterDeath.failed == 1,
                "Death before cleanup retains known counts, not a false terminal receipt");
        check(unavailable.finish(), "Claim cleanup after all source ownership released");
        OnboardingImportSession.Snapshot terminalEngine = unavailable.snapshot();
        check(!terminalEngine.busy() && terminalEngine.state == OnboardingImportSession.State.ENGINE_UNAVAILABLE
                && terminalEngine.failed == 1 && terminalEngine.notAttempted == 64,
                "Engine unavailability is a distinct honest terminal outcome");
        check(terminalEngine.afterProcessDeath() == terminalEngine && !unavailable.finish()
                && !unavailable.stop() && !unavailable.record(engineTicket, false, false, true),
                "Terminal reason persists; no duplicate cleanup or count");

        OnboardingImportSession prior = new OnboardingImportSession("prior");
        prior.staged(2, 6);
        check(prior.record(prior.claimNext(), true, false), "Earlier successful file");
        check(prior.record(prior.claimNext(), false, true), "Earlier duplicate");
        int ordinaryBad = prior.claimNext();
        check(prior.record(ordinaryBad, false, false), "Earlier definite invalid file");
        int engineBad = prior.claimNext();
        check(engineBad == 3 && !prior.record(ordinaryBad, false, false, true),
                "Stale global failure cannot poison the active ticket");
        check(prior.record(engineBad, false, false, true) && prior.claimNext() == -1 && prior.finish(),
                "Known engine failure stops the remaining three candidates");
        OnboardingImportSession.Snapshot priorResult = prior.snapshot();
        check(priorResult.state == OnboardingImportSession.State.ENGINE_UNAVAILABLE
                && priorResult.imported == 1 && priorResult.skipped == 1 && priorResult.failed == 3
                && priorResult.notAttempted == 3, "All prior outcomes and exact remainder preserved");

        // Contradictory inputs cannot mislabel a success or a duplicate as a
        // global startup failure. Generic file failures still continue.
        OnboardingImportSession ordinary = new OnboardingImportSession("ordinary");
        ordinary.staged(0, 4);
        check(ordinary.record(ordinary.claimNext(), true, false, true), "Known success wins");
        check(ordinary.record(ordinary.claimNext(), false, true, true), "Known duplicate wins");
        check(ordinary.record(ordinary.claimNext(), false, false), "Generic failure counted normally");
        check(ordinary.record(ordinary.claimNext(), true, false) && ordinary.finish(), "Ordinary flow continues");
        check(ordinary.snapshot().state == OnboardingImportSession.State.DONE
                && ordinary.snapshot().imported == 2 && ordinary.snapshot().skipped == 1
                && ordinary.snapshot().failed == 1 && ordinary.snapshot().notAttempted == 0,
                "Ordinary batch totals and completion unchanged");

        OnboardingImportSession delayedEngine = new OnboardingImportSession("late-engine");
        delayedEngine.staged(0, 4);
        check(delayedEngine.record(delayedEngine.claimNext(), true, false), "Prior file known");
        int lateEngineTicket = delayedEngine.claimNext();
        check(delayedEngine.waitForInstaller(lateEngineTicket) && !delayedEngine.finish(),
                "Unknown installer retains source, no global conclusion yet");
        check(delayedEngine.snapshot().notAttempted == 0, "No inferred engine failure from timeout");
        check(delayedEngine.record(lateEngineTicket, false, false, true), "Late actual global receipt");
        check(delayedEngine.snapshot().state == OnboardingImportSession.State.FINALIZING
                && delayedEngine.snapshot().busy(), "Actual handoff receipt begins finalizing, not unknown waiting");
        check(!delayedEngine.stop() && !delayedEngine.record(lateEngineTicket, true, false)
                && delayedEngine.claimNext() == -1 && delayedEngine.finish(),
                "Late known result settles exactly once; finalizing cannot be stopped");
        check(delayedEngine.snapshot().state == OnboardingImportSession.State.ENGINE_UNAVAILABLE
                && delayedEngine.snapshot().imported == 1 && delayedEngine.snapshot().failed == 0
                && delayedEngine.snapshot().notAttempted == 3, "Late engine failure is distinguished from canceled");

        OnboardingImportSession stopEngine = new OnboardingImportSession("stopped-engine");
        stopEngine.staged(0, 1);
        int stopEngineTicket = stopEngine.claimNext();
        check(stopEngine.stop() && !stopEngine.finish(), "Explicit stop still retains current file");
        check(stopEngine.record(stopEngineTicket, false, false, true) && stopEngine.finish(),
                "Actual global error wins terminal reason after explicit stop");
        check(stopEngine.snapshot().state == OnboardingImportSession.State.ENGINE_UNAVAILABLE
                && stopEngine.snapshot().failed == 0 && stopEngine.snapshot().notAttempted == 1,
                "Last admitted unvalidated file is also unattempted");

        OnboardingImportSession retry = new OnboardingImportSession("retry");
        retry.staged(0, 1);
        check(retry.record(retry.claimNext(), true, false) && retry.finish(),
                "Global error does not permanently block explicit new session");
        check(retry.snapshot().state == OnboardingImportSession.State.DONE
                && retry.snapshot().imported == 1 && retry.snapshot().notAttempted == 0,
                "Explicit retry has independent receipt");
        check(restored.notAttempted == 0, "Legacy snapshot default remains zero");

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
