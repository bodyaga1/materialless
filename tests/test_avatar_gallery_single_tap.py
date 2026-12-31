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


def test_avatar_picker_native_touch_route_uses_the_visible_photo_on_first_tap(tmp_path):
    picker = Path("TMessagesProj/src/main/java/org/telegram/ui/PhotoPickerActivity.java").read_text()
    cell = java_block(picker, "private class AvatarPickerCell extends PhotoAttachPhotoCell")
    open_avatar = java_block(picker, "private void openAvatarPhoto(AvatarPickerCell cell)")
    is_avatar = java_block(picker, "private boolean isAvatarPicker()")
    routing = java_block(picker, "protected boolean allowSelectChildAtPosition(View child)")
    java = """
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
class AvatarFirstTap {
    static class Context {}
    static class MotionEvent {
        static final int ACTION_DOWN = 0, ACTION_UP = 1, ACTION_CANCEL = 3;
        final int action;
        MotionEvent(int action) { this.action = action; }
        int getActionMasked() { return action; }
    }
    static class PhotoAlbumPickerActivity {
        static final int SELECT_TYPE_AVATAR = 1, SELECT_TYPE_AVATAR_VIDEO = 3;
    }
    static class View {
        Object parent;
        boolean attached = true;
        Object tag;
        Object getParent() { return parent; }
        boolean isAttachedToWindow() { return attached; }
        Object getTag() { return tag; }
    }
    static class PhotoAttachPhotoCell extends View {
        Consumer<View> click;
        void cancelPendingInputEvents() {}
        void setPressed(boolean pressed) {}
        PhotoAttachPhotoCell(Context context, Object provider) {}
        void setOnClickListener(Consumer<View> c) { click = c; }
        public boolean onTouchEvent(MotionEvent event) { return true; }
        public boolean performClick() {
            if (click == null) return false;
            click.accept(this);
            return true;
        }
    }
    static class Album {
        ArrayList<Object> photos = new ArrayList<>();
        java.util.List<Object> photosForViewer() {
            return java.util.Collections.unmodifiableList(photos);
        }
    }
    static class RecyclerListView {
        protected boolean allowSelectChildAtPosition(View child) { return true; }
    }
    RecyclerListView listView = new RecyclerListView() { ROUTING };
    static class PhotoViewer {
        static final PhotoViewer INSTANCE = new PhotoViewer();
        boolean closing, visible;
        static PhotoViewer getInstance() { return INSTANCE; }
        boolean isClosingAvatarPicker(Object provider) { return closing; }
        boolean isVisibleOrAnimating() { return visible; }
    }
    Object provider = new Object();
    Runnable pendingAvatarTap;
    int selectPhotoType = PhotoAlbumPickerActivity.SELECT_TYPE_AVATAR;
    boolean isFinished;
    boolean isRemovingFromStack() { return false; }
    Object getParentActivity() { return new Object(); }
    Album selectedAlbum = new Album();
    ArrayList<Object> searchResult = new ArrayList<>();
    Object opened;
    int calls;
    void openPickerPhoto(View view, List<Object> photos, int position) {
        opened = photos.get(position);
        calls++;
    }
    IS_AVATAR
    CELL
    OPEN_AVATAR
    void tap(AvatarPickerCell cell) {
        cell.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN));
        cell.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP));
        cell.performClick(); // the platform's posted native click
    }
    void verify() {
        Object a = new Object(), b = new Object(), c = new Object();
        selectedAlbum.photos.add(a);
        selectedAlbum.photos.add(b);
        AvatarPickerCell item = new AvatarPickerCell(new Context());
        item.parent = listView;
        item.tag = 0;
        item.bindEntry(a);
        if (listView.allowSelectChildAtPosition(item)) throw new AssertionError("synthetic recycler tap competes with native click");
        if (!listView.allowSelectChildAtPosition(new PhotoAttachPhotoCell(new Context(), null)))
            throw new AssertionError("ordinary media picker lost its native recycler route");

        tap(item);
        if (calls != 1 || opened != a) throw new AssertionError("first tap not delivered");
        // Close preview, tap again without an interposed scroll/hold.
        tap(item);
        if (calls != 2 || opened != a) throw new AssertionError("first tap after closing did not open");

        item.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN));
        selectedAlbum.photos.add(0, c); // pending dataset update; old visual still displays a.
        item.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP));
        item.performClick();
        if (calls != 3 || opened != a) throw new AssertionError("pending reorder lost tap or opened wrong image");

        item.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN));
        item.bindEntry(b); // a holder rebound to another photo during a gesture
        item.onTouchEvent(new MotionEvent(MotionEvent.ACTION_UP));
        item.performClick();
        if (calls != 3) throw new AssertionError("recycled cell performed stale tap");

        item.bindEntry(b);
        item.tag = 2;
        item.onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN));
        item.onTouchEvent(new MotionEvent(MotionEvent.ACTION_CANCEL));
        if (calls != 3) throw new AssertionError("cancelled scroll opened preview");
        tap(item);
        if (calls != 4 || opened != b) throw new AssertionError("tap after scrolling failed");

        selectedAlbum.photos.remove(b);
        tap(item);
        if (calls != 4) throw new AssertionError("removed thumbnail opened wrong item");

        // Native accessibility/programmatic click can also open a valid bound photo.
        item.bindEntry(c);
        item.tag = 0;
        item.performClick();
        if (calls != 5 || opened != c) throw new AssertionError("accessibility click failed");

        selectPhotoType = PhotoAlbumPickerActivity.SELECT_TYPE_AVATAR_VIDEO;
        tap(item);
        if (calls != 6 || opened != c) throw new AssertionError("video avatar path failed");

        selectedAlbum = null;
        searchResult.add(a);
        item.bindEntry(a);
        item.tag = 0;
        tap(item);
        if (calls != 7 || opened != a) throw new AssertionError("avatar search path failed");

        // Tap arrives as the previous preview is still finishing its close.
        PhotoViewer.INSTANCE.closing = true;
        PhotoViewer.INSTANCE.visible = true;
        tap(item);
        if (calls != 7 || pendingAvatarTap == null) throw new AssertionError("tap during close was lost");
        PhotoViewer.INSTANCE.closing = false;
        PhotoViewer.INSTANCE.visible = false;
        Runnable pending = pendingAvatarTap;
        pendingAvatarTap = null;
        pending.run();
        if (calls != 8 || opened != a) throw new AssertionError("queued tap failed after close");

        PhotoViewer.INSTANCE.closing = true;
        PhotoViewer.INSTANCE.visible = true;
        tap(item);
        pending = pendingAvatarTap;
        pendingAvatarTap = null;
        item.bindEntry(b);
        PhotoViewer.INSTANCE.closing = false;
        PhotoViewer.INSTANCE.visible = false;
        pending.run();
        if (calls != 8) throw new AssertionError("deferred click opened recycled thumbnail");
    }
    public static void main(String[] args) { new AvatarFirstTap().verify(); }
}
""".replace("ROUTING", routing).replace("IS_AVATAR", is_avatar).replace("CELL", cell).replace("OPEN_AVATAR", open_avatar)
    path = tmp_path / "AvatarFirstTap.java"
    path.write_text(java)
    subprocess.run(["javac", str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "AvatarFirstTap"], check=True)


def test_close_cleanup_does_not_remove_immediately_reopened_avatar_viewer():
    viewer = Path("TMessagesProj/src/main/java/org/telegram/ui/PhotoViewer.java").read_text()
    closed = java_block(viewer, "private void onPhotoClosed(PlaceProviderObject object)")
    cleanup = closed.index("containerView.post(() -> {")
    guard = closed.index("if (isVisible || isVisibleOrAnimating) return;", cleanup)
    assert guard < closed.index("animatingImageView.setImageBitmap(null)", cleanup)
    assert guard < closed.index("wm.removeView(windowView)", cleanup)
    closing = java_block(viewer, "boolean isClosingAvatarPicker(PhotoViewerProvider provider)")
    assert "placeProvider == provider" in closing and "sendPhotoType == SELECT_TYPE_AVATAR" in closing
    assert "animationInProgress == 2 || animationInProgress == 3" in closing
    picker = Path("TMessagesProj/src/main/java/org/telegram/ui/PhotoPickerActivity.java").read_text()
    callback = java_block(picker, "public void onClose()")
    assert "pendingAvatarTap = null" in callback and "runOnUIThread(tap)" in callback
