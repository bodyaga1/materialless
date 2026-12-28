"""Run actual dialog backdrop routing and color synchronization with small UI doubles."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

from java_source import java_block

CHAT_LIST = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui/DialogsActivity.java"


@unittest.skipUnless(shutil.which("java"), "Java required")
class ChatBackdropLifecycleTest(unittest.TestCase):
    def test_preset_changes_and_non_chat_routes_update_the_glass_under_source(self):
        source = CHAT_LIST.read_text(encoding="utf-8")
        methods = "\n".join(java_block(source, method) for method in (
            "private boolean usesChatBackdrop()",
            "public int getChatBackdropColor()",
        ))
        if "private void updateChatBackdropColors(" in source:
            methods += "\n" + java_block(source, "private void updateChatBackdropColors(")
        draw = java_block(source, "protected void dispatchDraw(Canvas canvas)", after="private class ContentView")
        # Keep the actual first stage, including the glass-engine invalidation it precedes.
        draw = draw.split("glassEngine.invalidate();", 1)[0] + "glassEngine.invalidate();\n}"
        resume = java_block(source, "public void onResume()")
        resume = resume.split("if (cornerButton != null)", 1)[0] + "}"
        code = """
class BackdropHarness extends Parent {
    static class ColorTarget {
        int color;
        void setColor(int color) { this.color = color; }
        int getColor() { return color; }
    }
    static class View {
        void setBackground(Object background) {}
        void invalidate() {}
    }
    static class Canvas {
        int drawn;
        void drawColor(int color) { drawn = color; }
    }
    static class Theme { static final int key_windowBackgroundWhite = 1; }
    static class ChatCardStyle {
        static boolean custom = true;
        static int selected = 0xff23313d;
        static boolean hasCustomBackdrop() { return custom; }
        static int backdropColor(Object provider) { return selected; }
    }
    class GlassEngine {
        int lastInvalidatedColor;
        void invalidate() { lastInvalidatedColor = iBlur3SourceColor.getColor(); }
    }
    static class UnconfirmedAuthController {
        int refreshes;
        void refreshPendingAuthorizations() { refreshes++; }
    }
    static class MessagesController {
        final UnconfirmedAuthController auth = new UnconfirmedAuthController();
        UnconfirmedAuthController getUnconfirmedAuthController() { return auth; }
    }

    static final int DIALOGS_TYPE_DEFAULT = 0, DIALOGS_TYPE_FORWARD = 3;
    boolean onlySelect, inPreviewMode;
    int initialDialogsType = DIALOGS_TYPE_DEFAULT, folderId;
    long communityId;
    final MessagesController messagesController = new MessagesController();
    int authorizationHintChecks, refreshesAtHintCheck;
    int lastChatBackdropColor;
    int baseColor = 0xff101010;
    ColorTarget actionBarDefaultPaint = new ColorTarget();
    ColorTarget iBlur3SourceColor = new ColorTarget();
    ColorTarget topBubblesFadeView = new ColorTarget();
    GlassEngine glassEngine = new GlassEngine();
    View searchViewPager = new View(), fragmentView = new View();
    Object getResourceProvider() { return null; }
    int getThemedColor(int key) { return baseColor; }
    MessagesController getMessagesController() { return messagesController; }
    void checkUnconfirmedAuthHintCellVisibility() {
        authorizationHintChecks++;
        refreshesAtHintCheck = messagesController.auth.refreshes;
    }
    // A real DialogsActivity creates the glass source before processing route arguments.
    BackdropHarness() { iBlur3SourceColor.setColor(getChatBackdropColor()); }

    METHODS
    RESUME
    DRAW

    void check(int expected, String stage) {
        if (iBlur3SourceColor.getColor() != expected
                || topBubblesFadeView.color != expected
                || actionBarDefaultPaint.color != expected) {
            throw new AssertionError(stage + ": inconsistent glass/header/fade backdrop");
        }
    }

    void checkAuthRefresh(int expected, String stage) {
        if (messagesController.auth.refreshes != expected
                || authorizationHintChecks != expected
                || refreshesAtHintCheck != expected) {
            throw new AssertionError(stage + ": pending authorization refresh/hint mismatch");
        }
    }

    public static void main(String[] args) {
        BackdropHarness screen = new BackdropHarness();
        screen.onResume();
        screen.check(ChatCardStyle.selected, "first resume");
        screen.checkAuthRefresh(1, "default chat list resumes");
        ChatCardStyle.selected = 0xff494949;
        screen.onResume(); // changed preference while settings covered the persistent list
        screen.check(ChatCardStyle.selected, "changed preset without changing theme");
        screen.checkAuthRefresh(2, "default chat list resumes again");

        screen.inPreviewMode = true;
        Canvas canvas = new Canvas();
        screen.dispatchDraw(canvas);
        screen.check(screen.baseColor, "preview uses unmodified theme");
        if (canvas.drawn != 0 || screen.glassEngine.lastInvalidatedColor != screen.baseColor) {
            throw new AssertionError("preview tinted or glass invalidated before color synchronization");
        }
        screen.inPreviewMode = false;
        screen.dispatchDraw(canvas);
        screen.check(ChatCardStyle.selected, "preview exited");
        if (canvas.drawn != ChatCardStyle.selected
                || screen.glassEngine.lastInvalidatedColor != ChatCardStyle.selected) {
            throw new AssertionError("custom preset not painted/sampled consistently");
        }
        screen.checkAuthRefresh(2, "drawing backdrop does not refresh authorization");

        // Picker flags may be set after the constructor has consulted the backdrop supplier.
        BackdropHarness picker = new BackdropHarness();
        picker.onlySelect = true;
        picker.onResume();
        picker.check(picker.baseColor, "selector");
        picker.checkAuthRefresh(0, "selector must not refresh authorization");
        picker.onlySelect = false;
        picker.communityId = 42;
        picker.dispatchDraw(new Canvas());
        picker.check(picker.baseColor, "community");
        picker.onResume();
        picker.checkAuthRefresh(0, "community must not refresh authorization");
        picker.communityId = 0;
        picker.folderId = 1;
        picker.onResume();
        picker.checkAuthRefresh(0, "folder must not refresh authorization");
        picker.folderId = 0;
        picker.initialDialogsType = DIALOGS_TYPE_FORWARD;
        picker.onResume();
        picker.checkAuthRefresh(0, "non-default dialog type must not refresh authorization");
        picker.initialDialogsType = DIALOGS_TYPE_DEFAULT;
        picker.onResume();
        picker.check(ChatCardStyle.selected, "return to root chat list");
        picker.checkAuthRefresh(1, "return to default root refreshes authorization");

        ChatCardStyle.custom = false;
        screen.onResume();
        screen.check(screen.baseColor, "return to theme default or disable cards");
        screen.checkAuthRefresh(3, "disabled backdrop must still refresh authorization at root");
    }
}
class Parent { public void onResume() {} }
""".replace("METHODS", methods).replace("RESUME", resume).replace("DRAW", draw)
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "BackdropHarness.java"
            path.write_text(code, encoding="utf-8")
            subprocess.run(["java", str(path)], check=True, timeout=30)
