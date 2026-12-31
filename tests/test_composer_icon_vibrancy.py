"""Protect Materialless's opaque emoji/attach surfaces from upstream glyph-layer tint."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
ENTER = (JAVA / "org/telegram/ui/Components/ChatActivityEnterView.java").read_text()
PLATE = (JAVA / "app/exteraless/appearance/InputPlate.java").read_text()


def test_surface_has_independent_icon_tint():
    no_attach = java_block(PLATE, "private static void placeNoAttach(")
    assert "emo.setBackground(st.noattCircle)" in no_attach
    assert "GradientDrawable.OVAL" in no_attach
    tint = java_block(PLATE, "private static void tintIcons(")
    assert "getButtonIconColor" in tint
    assert "ChatActivityEnterViewStaticIconView" in tint and "setColorFilter(st.emoFilter)" in tint
    assert "!app.exteraless.appearance.InputPlate.supports(this)" in java_block(ENTER, "private void checkIosIconVibrant()")


def test_actual_layer_state_transitions(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    check = java_block(ENTER, "private void checkIosIconVibrant()").replace("app.exteraless.appearance.InputPlate", "InputPlate").replace("android.graphics.BlendMode.", "BlendMode.")
    layer = java_block(ENTER, "private void setIosIconLayer(")
    supports = java_block(PLATE, "public static boolean supports(ChatActivityEnterView view)").replace("ChatActivityEnterView view", "ComposerIconTest view")
    code = """
public class ComposerIconTest {
    static boolean defaultDark = true;
    static class Build { static class VERSION { static int SDK_INT = 37; } }
    static class Theme {
        static int key_chat_messagePanelSend = 1;
        static boolean isCurrentThemeDark() { return defaultDark; }
    }
    static class Provider { boolean dark; boolean isDark() { return dark; } }
    static class BlendMode { static int PLUS = 1; }
    static class PorterDuff { static class Mode { static int SRC_IN = 1; } }
    static class PorterDuffColorFilter { PorterDuffColorFilter(int color, int mode) {} }
    static class ColorUtils { static int blendARGB(int a, int b, float t) { return a; } }
    static class Paint {
        void setBlendMode(int mode) {}
        void setColorFilter(PorterDuffColorFilter f) {}
        void setAlpha(int a) {}
    }
    static class View {
        static final int LAYER_TYPE_NONE = 0, LAYER_TYPE_HARDWARE = 2;
        int layer, len;
        int getLayerType() { return layer; }
        void setLayerType(int type, Paint paint) { layer = type; }
        int length() { return len; }
    }
    static class InputPlate {
        static boolean enabled;
        static boolean enabled() { return enabled; }
        SUPPORTED
    }
    boolean isStories, forward;
    boolean hasForwardPlateInParent() { return forward; }
    Provider resourcesProvider;
    Paint iosIconLayerPaint, iosHintLayerPaint;
    boolean iosIconVibrantOn;
    static final float ICON_GLYPH_A = .70f, ICON_HINT_A = .54f, ICON_TINT_K = .20f;
    View emojiButton = new View(), attachButton = new View(), messageEditText = new View();
    int getThemedColor(int key) { return 0xffaaaaff; }
    CHECK
    LAYER
    void expect(boolean active, boolean hint) {
        if (iosIconVibrantOn != active || emojiButton.layer != (active ? 2 : 0)
          || attachButton.layer != (active ? 2 : 0) || messageEditText.layer != (hint ? 2 : 0))
            throw new AssertionError("incorrect hardware layer state");
    }
    public static void main(String[] args) {
        ComposerIconTest c = new ComposerIconTest();
        InputPlate.enabled = false;
        c.checkIosIconVibrant(); c.expect(true, true);
        c.messageEditText.len = 5;
        c.checkIosIconVibrant(); c.expect(true, false);
        InputPlate.enabled = true;
        c.checkIosIconVibrant(); c.expect(false, false);
        c.messageEditText.len = 0;
        c.checkIosIconVibrant(); c.expect(false, false);
        c.isStories = true;
        c.checkIosIconVibrant(); c.expect(true, true);
        c.isStories = false; c.forward = true;
        c.checkIosIconVibrant(); c.expect(true, true);
        c.forward = false;
        c.checkIosIconVibrant(); c.expect(false, false);
        InputPlate.enabled = false;
        c.checkIosIconVibrant(); c.expect(true, true);
        c.resourcesProvider = new Provider();
        c.checkIosIconVibrant(); c.expect(false, false);
        c.resourcesProvider.dark = true;
        c.checkIosIconVibrant(); c.expect(true, true);
        Build.VERSION.SDK_INT = 28;
        c.checkIosIconVibrant(); c.expect(false, false);
    }
}
""".replace("SUPPORTED", supports).replace("CHECK", check).replace("LAYER\n", layer + "\n")
    (tmp_path / "ComposerIconTest.java").write_text(code)
    subprocess.run(["javac", "ComposerIconTest.java"], cwd=tmp_path, check=True)
    subprocess.run(["java", "ComposerIconTest"], cwd=tmp_path, check=True)
