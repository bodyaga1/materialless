"""Avatar overflow menu and profile seal clicks use the standard guarded vibration."""
from pathlib import Path
import subprocess
from java_source import java_block

JAVA = Path("TMessagesProj/src/main/java")


def test_avatar_overflow_haptic_on_click_and_shared_open_callback():
    viewer = (JAVA / "org/telegram/ui/PhotoViewer.java").read_text()
    click = java_block(viewer, "menuItem.setOnClickListener(v ->")
    delegate = java_block(viewer, "menuItem.setSubMenuDelegate(new ActionBarMenuItem.ActionBarSubMenuItemDelegate()")
    assert "avatarsDialogId != 0" in click and "TapFeedback.perform(v)" in click
    assert click.index("TapFeedback.perform(v)") < click.index("menuItem.toggleSubMenu()")
    assert "avatarsDialogId != 0" in delegate and "TapFeedback.perform(menuItem)" in delegate
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
    expanded = java_block(profile, "otherItem.setSubMenuDelegate(new ActionBarMenuItem.ActionBarSubMenuItemDelegate()")
    assert "if (isPulledDown)" in expanded and "TapFeedback.perform(otherItem)" in expanded
    assert "updateScrimSourceBitmap()" in expanded
    menu = (JAVA / "org/telegram/ui/ActionBar/ActionBarMenuItem.java").read_text()
    assert "toggleSubMenu();" in java_block(menu, "public boolean onTouchEvent(MotionEvent event)")
    assert "subMenuDelegate.onShowSubMenu()" in java_block(menu, "public void toggleSubMenu(View topView, View fromView, boolean fromStickersAlert)")


def test_native_badge_click_haptic_and_no_duplicate_or_disabled_vibration(tmp_path):
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
    method = java_block(profile, "private BadgeDTO tappedBadgeWithFeedback(View view)")
    feedback = java_block((JAVA / "app/exteraless/appearance/TapFeedback.java").read_text(), "public static void perform(View view)")
    method = method.replace("app.exteraless.appearance.TapFeedback", "TapFeedback")
    assert profile.count("tappedBadgeWithFeedback(v)") == 2
    collection = (JAVA / "app/exteraless/badges/SealCollectionActivity.java").read_text()
    assert "TapFeedback.perform(seal)" in collection
    java = """
class AvatarHapticTest {
    static class BadgeDTO {}
    static class View {
        boolean enabled = true, global = true;
        int pulses;
        boolean isEnabled() { return enabled; }
        boolean performHapticFeedback(int type) {
            if (!global) return false;
            pulses++; return true;
        }
    }
    static class HapticFeedbackConstants { static final int VIRTUAL_KEY = 1; }
    static class SystemClock { static long now = 100; static long uptimeMillis(){return now;} }
    static class NekoConfig {
        static class Flag { boolean disabled; boolean Bool(){return disabled;} }
        static final Flag disableVibration = new Flag();
    }
    static class TapFeedback {
        static long lastPulse = -100;
        FEEDBACK
    }
    BadgeDTO selected;
    BadgeDTO tappedBadge() { return selected; }
    METHOD
    public static void main(String[] args) {
        AvatarHapticTest host = new AvatarHapticTest(); View view = new View();
        if (host.tappedBadgeWithFeedback(view) != null || view.pulses != 0) throw new AssertionError("invalid badge vibrated");
        host.selected = new BadgeDTO();
        if (host.tappedBadgeWithFeedback(view) != host.selected || view.pulses != 1) throw new AssertionError("badge tap missing");
        TapFeedback.perform(view); // window touch callback or overflow's open callback
        if (view.pulses != 1) throw new AssertionError("duplicate click pulse");
        SystemClock.now += 60;
        NekoConfig.disableVibration.disabled = true;
        host.tappedBadgeWithFeedback(view);
        if (view.pulses != 1) throw new AssertionError("disabled vibration ignored");
        NekoConfig.disableVibration.disabled = false;
        view.global = false;
        host.tappedBadgeWithFeedback(view);
        if (view.pulses != 1) throw new AssertionError("system setting ignored");
        view.global = true;
        host.tappedBadgeWithFeedback(view);
        if (view.pulses != 2) throw new AssertionError("enabled vibration not restored");
    }
}
""".replace("FEEDBACK", feedback).replace("METHOD", method)
    file = tmp_path / "AvatarHapticTest.java"
    file.write_text(java)
    subprocess.run(["javac", str(file)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "AvatarHapticTest"], check=True)
