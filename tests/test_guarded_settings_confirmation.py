"""Run the actual guarded AlertUtil confirmation body with a synthetic UI queue."""
import os
from pathlib import Path
import shutil
import subprocess

from java_source import java_block
from kotlin_harness import kotlin_toolchain

ROOT = Path(__file__).resolve().parents[1]
ALERT = ROOT / "TMessagesProj/src/main/java/tw/nekomimi/nekogram/utils/AlertUtil.kt"
HELPER = ROOT / "TMessagesProj/src/main/java/tw/nekomimi/nekogram/helpers/SettingsBackupHelper.java"

HARNESS = r"""
import java.util.ArrayDeque
import java.util.function.BooleanSupplier

class Context

object AndroidUtilities {
    val queue = ArrayDeque<Runnable>()
    fun runOnUIThread(action: Runnable) { queue.add(action) }
    fun drain() { while (queue.isNotEmpty()) queue.removeFirst().run() }
}

class BottomBuilder(val ctx: Context) {
    companion object {
        var created = 0
        var shown = 0
        var last: BottomBuilder? = null
    }
    init { created++; last = this }
    var title = ""
    var subtitle: String? = null
    var text = ""
    var icon = 0
    var red = false
    var cancel = false
    var positive: ((Any) -> Unit)? = null
    fun addTitle(value: String) { title = value; subtitle = null }
    fun addTitle(value: String, description: String) { title = value; subtitle = description }
    fun addItem(value: String, image: Int, warning: Boolean, click: (Any) -> Unit) {
        text = value
        icon = image
        red = warning
        positive = click
    }
    fun addCancelItem() { cancel = true }
    fun show() { shown++ }
}

object AlertUtil {
    @JvmStatic
    // PRODUCTION_GUARDED
}

object GuardedConfirmationFixture {
    @JvmStatic fun main(args: Array<String>) {
        var current = true
        var accepted = 0
        val guard = BooleanSupplier { current }
        val listener = Runnable { accepted++ }
        fun prompt() {
            AlertUtil.showConfirmIf(Context(), "title", 42, "import", true, guard, listener)
        }

        // A stale queued picker prompt must not even create a bottom sheet.
        prompt()
        check(BottomBuilder.created == 0 && BottomBuilder.shown == 0)
        current = false
        AndroidUtilities.drain()
        check(BottomBuilder.created == 0 && BottomBuilder.shown == 0 && accepted == 0)

        // If ownership changes during construction, the display check also aborts.
        var checks = 0
        AlertUtil.showConfirmIf(Context(), "title", 42, "import", true,
            BooleanSupplier { ++checks == 1 }, listener)
        AndroidUtilities.drain()
        check(BottomBuilder.created == 1 && BottomBuilder.shown == 0 && accepted == 0)

        // Valid confirmation retains its original visual content and action.
        current = true
        prompt()
        AndroidUtilities.drain()
        check(BottomBuilder.created == 2 && BottomBuilder.shown == 1)
        val old = BottomBuilder.last!!
        check(old.title == "title" && old.subtitle == null && old.text == "import" && old.icon == 42 && old.red && old.cancel)
        current = false
        old.positive!!.invoke(Unit)
        check(accepted == 0)

        current = true
        prompt()
        AndroidUtilities.drain()
        BottomBuilder.last!!.positive!!.invoke(Unit)
        check(BottomBuilder.shown == 2 && accepted == 1)
        AlertUtil.showConfirmIf(Context(), "etg", "17 settings", 9, "import", false, guard, listener)
        current = false
        AndroidUtilities.drain()
        check(BottomBuilder.shown == 2 && accepted == 1)
        current = true
        AlertUtil.showConfirmIf(Context(), "etg", "17 settings", 9, "import", false, guard, listener)
        AndroidUtilities.drain()
        val etg = BottomBuilder.last!!
        check(etg.title == "etg" && etg.subtitle == "17 settings" && etg.text == "import" && etg.icon == 9 && !etg.red && etg.cancel)
        current = false
        etg.positive!!.invoke(Unit)
        check(accepted == 1)
        current = true
        AlertUtil.showConfirmIf(Context(), "etg", "17 settings", 9, "import", false, guard, listener)
        AndroidUtilities.drain()
        BottomBuilder.last!!.positive!!.invoke(Unit)
        check(accepted == 2)
        println("PASS actual queued confirmation: original and subtitle guard before display/positive")
    }
}
"""


def test_guarded_confirmation_source_wiring():
    source = ALERT.read_text(encoding="utf-8")
    guarded = java_block(source, "fun showConfirmIf(ctx: Context, title: String, text: String?")
    assert "AndroidUtilities.runOnUIThread" in guarded
    assert guarded.index("if (!stillCurrent.getAsBoolean())") < guarded.index("BottomBuilder(ctx)")
    assert "if (stillCurrent.getAsBoolean()) builder.show()" in guarded
    assert "if (stillCurrent.getAsBoolean()) listener.run()" in guarded
    assert "if (text == null) builder.addTitle(title) else builder.addTitle(title, text)" in guarded
    assert "showConfirmIf(ctx, title, null, icon, button, red, stillCurrent, listener)" in source
    original = java_block(source, "fun showConfirm(")
    assert "stillCurrent" not in original and "builder.show()" in original
    helper = java_block(HELPER.read_text(encoding="utf-8"), "private static void confirmLocalRestore(")
    assert "AlertUtil.showConfirmIf(" in helper
    assert "origin.currentActivity() == activity && checkLocalRoute(stillCurrent)" in helper


def test_actual_guarded_confirmation_queue(tmp_path):
    _, jars, stdlib = kotlin_toolchain()
    alert = ALERT.read_text(encoding="utf-8")
    start = alert.index("fun showConfirmIf(ctx: Context, title: String, icon:")
    end = alert.index("\n    @JvmStatic\n    fun showTransFailedDialog(", start)
    body = alert[start:end]
    source = tmp_path / "GuardedConfirmationFixture.kt"
    source.write_text(HARNESS.replace("// PRODUCTION_GUARDED", body), encoding="utf-8")
    out = tmp_path / "classes"
    out.mkdir()
    java = shutil.which("java")
    subprocess.run([java, "-cp", os.pathsep.join(map(str, jars)),
                    "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect",
                    "-classpath", str(stdlib), "-d", str(out), str(source)], check=True, timeout=60)
    subprocess.run([java, "-ea", "-cp", os.pathsep.join(map(str, (out, stdlib))),
                    "GuardedConfirmationFixture"], check=True, timeout=15)
