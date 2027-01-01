"""Production row callbacks must not dispatch again during a sheet's close animation."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/settingslist/ExpressiveActionSheet.java"


@pytest.mark.skipif(not shutil.which("java"), reason="Java source launcher required")
def test_action_sheet_late_clicks_only_dispatch_once(tmp_path):
    source = SOURCE.read_text()
    row = java_block(source, "private void addAction(CharSequence title, int icon, int style, Runnable action, boolean defer)")
    start = row.index("row.setOnClickListener(v -> {")
    end = row.index("\n        });", start)
    listener = row[start:end + len("\n        });")]
    probe = tmp_path / "ActionSheetProbe.java"
    probe.write_text("""
import java.util.function.Consumer;
class ActionSheetProbe {
    static class Row {
        Consumer<Row> callback;
        void setOnClickListener(Consumer<Row> value) { callback = value; }
        void click() { callback.accept(this); }
    }
    boolean confirmationHandled, dismissed;
    int hides, actions;
    boolean isDismissed() { return dismissed; }
    // BottomSheet.dismiss sets dismissed=true before its close animation
    // and returns immediately if a queued event calls it again.
    void dismiss() { if (!dismissed) { dismissed = true; hides++; } }
    Row bind(boolean defer, Runnable action) {
        Row row = new Row();
        LISTENER
        return row;
    }
    static void test(boolean defer) {
        ActionSheetProbe p = new ActionSheetProbe();
        Row first = p.bind(defer, () -> {
            if (p.dismissed == defer) throw new AssertionError("callback ordering changed");
            p.actions++;
        });
        Row second = p.bind(defer, () -> p.actions++);
        first.click();
        first.click();
        second.click();
        if (p.actions != 1 || p.hides != 1 || !p.dismissed)
            throw new AssertionError("late click dispatched " + p.actions + " actions, defer=" + defer);
        ActionSheetProbe cancelled = new ActionSheetProbe();
        Row late = cancelled.bind(defer, () -> cancelled.actions++);
        cancelled.dismiss(); late.click();
        if (cancelled.actions != 0 || cancelled.hides != 1)
            throw new AssertionError("click ran after outside dismissal");
    }
    public static void main(String[] args) { test(false); test(true); }
}
""".replace("LISTENER", listener))
    subprocess.run(["java", str(probe)], check=True, timeout=30)
