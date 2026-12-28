"""A hidden multiselect overlay must never consume the avatar preview's first tap."""
import subprocess
from pathlib import Path

from java_source import java_block

CELL = Path("TMessagesProj/src/main/java/org/telegram/ui/Cells/PhotoAttachPhotoCell.java")


def test_hidden_checkbox_never_steals_photo_picker_taps(tmp_path):
    method = java_block(CELL.read_text(), "public boolean onTouchEvent(MotionEvent event)")
    java = """
class AvatarGalleryTap {
    static final int VISIBLE = 0, GONE = 8;
    static class MotionEvent {
        static final int ACTION_DOWN = 0, ACTION_UP = 1, ACTION_MOVE = 2, ACTION_CANCEL = 3;
        int action, x, y;
        MotionEvent(int action, int x, int y) { this.action = action; this.x = x; this.y = y; }
        int getAction() { return action; }
        int getX() { return x; }
        int getY() { return y; }
    }
    static class Rect {
        boolean contains(int x, int y) { return x >= 60 && x < 100 && y >= 0 && y < 40; }
    }
    static class CheckView {
        int visibility = VISIBLE;
        int getVisibility() { return visibility; }
        void getHitRect(Rect rect) {}
    }
    static class Parent {
        void requestDisallowInterceptTouchEvent(boolean disallow) {}
    }
    static class SoundEffectConstants { static final int CLICK = 1; }
    static class AccessibilityEvent { static final int TYPE_VIEW_CLICKED = 1; }
    static class BaseCell {
        public boolean onTouchEvent(MotionEvent event) { return false; }
    }
    static class Cell extends BaseCell {
        final CheckView checkBox = new CheckView(), checkFrame = new CheckView();
        final Rect rect = new Rect();
        boolean pressed;
        int checks, previewClicks;
        interface Delegate { void onCheckClick(Cell cell); }
        final Delegate delegate = cell -> checks++;
        Parent getParent() { return new Parent(); }
        void invalidate() {}
        void playSoundEffect(int effect) {}
        void sendAccessibilityEvent(int event) {}
        INSERT_TOUCH
        void tap(int x, int y) {
            // RecyclerListView dispatches DOWN to cells before its item click;
            // when the cell consumes it the photo preview never opens.
            boolean intercepted = onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, x, y));
            if (intercepted) onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, x, y));
            else previewClicks++;
        }
    }
    public static void main(String[] args) {
        Cell avatar = new Cell();
        avatar.checkBox.visibility = GONE;
        avatar.tap(80, 20);
        if (avatar.previewClicks != 1 || avatar.checks != 0 || avatar.pressed)
            throw new AssertionError("hidden check box stole first avatar tap");
        avatar.tap(80, 20);
        avatar.tap(50, 50);
        if (avatar.previewClicks != 3 || avatar.checks != 0)
            throw new AssertionError("repeated gallery opens or center tap failed");
        Cell picker = new Cell();
        picker.checkFrame.visibility = GONE;
        picker.tap(80, 20);
        if (picker.previewClicks != 1 || picker.checks != 0)
            throw new AssertionError("hidden check frame retained stale hit bounds");
        Cell multiple = new Cell();
        multiple.tap(80, 20);
        multiple.tap(50, 50);
        if (multiple.checks != 1 || multiple.previewClicks != 1)
            throw new AssertionError("normal multiselect/preview was broken");
        multiple.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN, 80, 20));
        multiple.checkBox.visibility = GONE;
        multiple.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP, 80, 20));
        if (multiple.pressed || multiple.checks != 1)
            throw new AssertionError("recycled or hidden overlay retained a multiselect press");
        multiple.checkBox.visibility = VISIBLE;
        multiple.tap(80, 20);
        if (multiple.checks != 2)
            throw new AssertionError("restoring visible multiselect did not restore its hit target");
    }
}
""".replace("INSERT_TOUCH", method)
    file = tmp_path / "AvatarGalleryTap.java"
    file.write_text(java)
    subprocess.run(["javac", str(file)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "AvatarGalleryTap"], check=True)
