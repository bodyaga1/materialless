"""Chat-side controls must remain aligned to the composer when PhotoViewer scales their common root."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
PLATE = (ROOT / "app/exteraless/appearance/InputPlate.java").read_text()
CHAT = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
VIEWER = (ROOT / "org/telegram/ui/PhotoViewer.java").read_text()


class SideControlsMediaReturnTest(unittest.TestCase):
    def test_shared_stack_uses_chat_local_geometry(self):
        for signature in ("private boolean alignSideButtonsWithSendCircle()", "private void updatePagedownButtonsPosition()"):
            method = java_block(CHAT, signature)
            self.assertNotIn("getLocationOnScreen", method)
            self.assertNotIn("plateTopOnScreen", method)
        self.assertIn("sideControlsAnchorIn(chatActivityEnterView, contentView, sideControlsAnchor)", CHAT)
        self.assertIn("sideControlsButtonsLayout.getBottom() - contentView.getScrollY()", CHAT)
        self.assertIn("sideControlsButtonsLayout.showButton(ChatActivitySideControlsButtonsLayout.BUTTON_REACTIONS", CHAT)
        self.assertIn("view.setScaleX(scale);", java_block(VIEWER, "private void onDraw(Canvas canvas)"))

    @unittest.skipUnless(shutil.which("java"), "Java required")
    def test_anchor_does_not_inherit_chat_root_scale(self):
        methods = "\n".join(java_block(PLATE, sig) for sig in (
            "private static float scale(", "private static float rightX(",
            "public static boolean sideControlsAnchorIn(", "private static boolean mapPointToAncestor(",
        ))
        harness = """
class SideControlsAnchorTest {
    static final float DIAM = 140f, RIGHT_CX = 978f;
    static class AndroidUtilities { static int dp(float x) { return Math.round(x * 2); } }
    interface ViewParent {}
    static class Matrix {
        float s = 1f, x, y;
        void mapPoints(float[] p) { p[0] = p[0] * s + x; p[1] = p[1] * s + y; }
    }
    static class View implements ViewParent {
        ViewParent parent;
        int left, top, sx, sy, width;
        Matrix matrix = new Matrix();
        ViewParent getParent() { return parent; }
        Matrix getMatrix() { return matrix; }
        int getLeft() { return left; }
        int getTop() { return top; }
        int getScrollX() { return sx; }
        int getScrollY() { return sy; }
        int getWidth() { return width; }
    }
    static class State { int plateTopInset = -7; }
    static class ChatActivityEnterView extends View { State state = new State(); boolean styled = true; }
    static boolean styled(ChatActivityEnterView view) { return view != null && view.styled; }
    static State existing(ChatActivityEnterView view) { return view.state; }
    // METHODS
    static void near(float v, float expected) { assert Math.abs(v - expected) < .001f : v + " != " + expected; }
    public static void main(String[] args) {
        View root = new View(); root.width = 800; root.sx = 2; root.sy = 3;
        View island = new View(); island.parent = root; island.left = 10; island.top = 1200;
        island.matrix.y = -62; island.sx = 4;
        ChatActivityEnterView input = new ChatActivityEnterView();
        input.parent = island; input.width = 780; input.left = 7; input.top = 12;
        float[] p = new float[2];
        float wantX = rightX(input.width, scale(input.width), RIGHT_CX) + 7 - 4 + 10 - 2;
        float wantY = -7 + 12 + 1200 - 62 - 3;
        // Fullscreen viewer opens, closes and overshoots; the root matrix must never be applied.
        for (int i = 0; i <= 100; i++) {
            root.matrix.s = 1f + .12f * (float)Math.sin(i * Math.PI / 100);
            root.matrix.x = -40 * root.matrix.s;
            root.matrix.y = -70 * root.matrix.s;
            assert sideControlsAnchorIn(input, root, p);
            near(p[0], wantX); near(p[1], wantY);
        }
        // Actual keyboard/composer changes still move the shared stack.
        island.matrix.y -= 200;
        assert sideControlsAnchorIn(input, root, p);
        near(p[0], wantX); near(p[1], wantY - 200);
        input.state.plateTopInset -= 22;
        assert sideControlsAnchorIn(input, root, p);
        near(p[1], wantY - 222);
        input.styled = false;
        assert !sideControlsAnchorIn(input, root, p);
        input.styled = true;
        assert !sideControlsAnchorIn(input, new View(), p);
    }
}
"""
        with tempfile.TemporaryDirectory() as directory:
            p = Path(directory) / "SideControlsAnchorTest.java"
            p.write_text(harness.replace("// METHODS", methods))
            subprocess.run(["java", "-ea", str(p)], check=True)
