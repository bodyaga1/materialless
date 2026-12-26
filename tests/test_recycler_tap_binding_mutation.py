"""RecyclerView may rebind the same holder at the same position during a pending tap."""

import subprocess
from pathlib import Path

from java_source import java_block

SOURCE = Path("TMessagesProj/src/main/java/org/telegram/ui/Components/RecyclerListView.java")


def test_binding_snapshot_occurs_at_down_and_lifecycle_expiration_is_scoped():
    source = SOURCE.read_text()
    down = java_block(source, "public boolean onInterceptTouchEvent(RecyclerView view, MotionEvent event)")
    assert down.index("currentChildPosition = getClickChildPosition(currentChildView)") < down.index("currentChildTapBinding = captureTapBinding(currentChildView, currentChildPosition)") < down.index("gestureDetector.onTouchEvent(event)")
    # Changing the list adapter or recycling its rows invalidates pending bindings.
    for hook in ("public void setAdapter(Adapter adapter)", "void onChildDetachedFromWindow(View child)",
                 "protected void onDetachedFromWindow()"):
        assert "invalidateTapBindings(" in java_block(source, hook)
    long_press = java_block(source, "public void onLongPress(MotionEvent event)")
    assert "invalidateTapBindings" not in long_press
    assert "isTapBindingCurrent" not in long_press


def test_rebound_holder_cannot_receive_an_old_click_or_accessibility_event(tmp_path):
    source = SOURCE.read_text()
    methods = "\n".join(java_block(source, signature) for signature in (
        "public boolean onSingleTapUp(MotionEvent e)",
        "public boolean onSingleTapConfirmed(MotionEvent e)",
        "public boolean onDoubleTap(MotionEvent e)",
        "private void onPressItem(",
        "public boolean matchesDoubleTapTarget(MotionEvent e)",
    ))
    position = java_block(source, "private int getClickChildPosition(View child)")
    binding = "\n".join(java_block(source, signature) for signature in (
        "private static final class TapBinding",
        "private TapBinding captureTapBinding(",
        "private boolean isTapBindingCurrent(",
        "private void invalidateTapBindings(long",
        "private void invalidateTapBindings(View",
    ))
    observer = java_block(source, "private final AdapterDataObserver observer = new AdapterDataObserver()") + ";"
    down = java_block(source, "public boolean onInterceptTouchEvent(RecyclerView view, MotionEvent event)")
    snapshot = next((line.strip() for line in down.splitlines() if "currentChildTapBinding = captureTapBinding" in line), "")
    java = """
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

class RecyclerListView {
    static final int NO_POSITION = -1;
    static class View {
        RecyclerListView parent;
        int position, peer;
        int clicks, sounds, accessibility, feedback;
        boolean pressed;
        View(RecyclerListView parent, int position, int peer) {
            this.parent = parent; this.position = position; this.peer = peer;
        }
        RecyclerListView getParent() { return parent; }
        float getX() { return 0; }
        float getY() { return 0; }
        void playSoundEffect(int effect) { sounds++; }
        void sendAccessibilityEvent(int event) { accessibility++; }
    }
    static class MotionEvent {
        float getX() { return 0; }
        float getY() { return 0; }
    }
    static class AndroidUtilities {
        static final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        static void runOnUIThread(Runnable task, long delay) { tasks.add(task); }
        static void cancelRunOnUIThread(Runnable task) { tasks.remove(task); }
        static void flush() { while (!tasks.isEmpty()) tasks.remove().run(); }
    }
    static class SoundEffectConstants { static final int CLICK = 1; }
    static class AccessibilityEvent { static final int TYPE_VIEW_CLICKED = 1; }
    static class ViewConfiguration { static int getPressedStateDuration() { return 64; } }
    static class app {
        static class exteraless {
            static class appearance {
                static class TapFeedback { static void perform(View view) { view.feedback++; } }
            }
        }
    }
    static abstract class AdapterDataObserver {
        public void onChanged() {}
        public void onItemRangeChanged(int positionStart, int itemCount) {}
        public void onItemRangeChanged(int positionStart, int itemCount, Object payload) {
            onItemRangeChanged(positionStart, itemCount);
        }
        public void onItemRangeInserted(int positionStart, int itemCount) {}
        public void onItemRangeRemoved(int positionStart, int itemCount) {}
        public void onItemRangeMoved(int fromPosition, int toPosition, int itemCount) {}
    }
    static class SelectorRect { void setEmpty() {} }
    static class Header { float getAlpha() { return 0; } }
    interface ClickListener { void onItemClick(View view, int p); }
    interface ExtendedListener {
        boolean hasDoubleTap(View view, int p);
        void onDoubleTap(View view, int p, float x, float y);
        void onItemClick(View view, int p, float x, float y);
    }
    boolean instantClick, interceptedByChild, useLayoutPositionOnClick, resetSelectorOnChanged, pendingAdapterUpdates;
    int currentChildPosition, currentFirst, clickedPeer, doubleTappedPeer;
    static class Adapter {}
    Adapter adapter = new Adapter();
    Adapter getAdapter() { return adapter; }
    TapBinding currentChildTapBinding;
    final Set<TapBinding> tapBindings = Collections.newSetFromMap(new WeakHashMap<>());
    View currentChildView;
    Runnable clickRunnable, selectChildRunnable, removeHighlighSelectionRunnable;
    Header pinnedHeader;
    final SelectorRect selectorRect = new SelectorRect();
    final MotionEvent tap = new MotionEvent();
    ClickListener onItemClickListener = (view, p) -> { view.clicks++; clickedPeer = view.peer; };
    ExtendedListener onItemClickListenerExtended;
    void enableExtendedClicks() {
        onItemClickListener = null;
        onItemClickListenerExtended = new ExtendedListener() {
            public boolean hasDoubleTap(View view, int p) { return true; }
            public void onDoubleTap(View view, int p, float x, float y) {
                doubleTappedPeer = view.peer;
            }
            public void onItemClick(View view, int p, float x, float y) {
                view.clicks++; clickedPeer = view.peer;
            }
        };
    }
    void checkIfEmpty(boolean animated) {}
    void invalidate() {}
    void invalidateViews() {}
    boolean hasPendingAdapterUpdates() { return pendingAdapterUpdates; }
    int getChildLayoutPosition(View child) { return child.position; }
    int getChildAdapterPosition(View child) { return child.position; }
    void onChildPressed(View view, float x, float y, boolean pressed) { view.pressed = pressed; }
    void removeSelection(View view, MotionEvent e) {}
    INSERT_POSITION_METHOD
    INSERT_BINDING_METHOD
    INSERT_OBSERVER
    class Gesture {
        private TapBinding doubleTapBinding;
        INSERT_GESTURE_METHODS
    }
    final Gesture gesture = new Gesture();
    void down(View view) {
        currentChildView = view;
        currentChildPosition = getClickChildPosition(view);
        INSERT_DOWN_SNAPSHOT
    }
    void click(View view) { down(view); gesture.onSingleTapUp(tap); }
    static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
    static void quiet(View view, String reason) {
        require(view.clicks == 0 && view.sounds == 0 && view.accessibility == 0 &&
                view.feedback == 0, reason);
    }

    public static void main(String[] args) {
        // Search results can replace the selected peer, rebind the same attached holder,
        // and leave its position unchanged while the pressed-state delay is running.
        for (String mutation : new String[] {"changed", "payload", "inserted", "removed", "moved"}) {
            RecyclerListView list = new RecyclerListView();
            View row = new View(list, 4, 101);
            list.click(row);
            switch (mutation) {
                case "changed" -> list.observer.onChanged();
                case "payload" -> list.observer.onItemRangeChanged(4, 1, new Object());
                case "inserted" -> list.observer.onItemRangeInserted(4, 1);
                case "removed" -> list.observer.onItemRangeRemoved(4, 1);
                case "moved" -> list.observer.onItemRangeMoved(4, 5, 1);
            }
            row.peer = 202; // same View and adapter index; not the same logical row
            AndroidUtilities.flush();
            quiet(row, "rebound peer clicked after " + mutation);
            require(!row.pressed, "stale pressed feedback was left enabled");

            list.click(row);
            AndroidUtilities.flush();
            require(row.clicks == 1 && row.accessibility == 1 && row.feedback == 1 && row.sounds == 1
                    && list.clickedPeer == 202, "fresh click after rebind lost");
        }

        // A lightweight status/avatar update in B must not swallow a click on A. Even
        // while the unrelated update awaits layout, A's exact position remains valid.
        for (String mutation : new String[] {"other-payload", "insert-after", "remove-after",
                                            "move-after", "other-detach"}) {
            RecyclerListView list = new RecyclerListView();
            View aRow = new View(list, 4, 101);
            View bRow = new View(list, 9, 202);
            list.click(aRow);
            list.pendingAdapterUpdates = true;
            switch (mutation) {
                case "other-payload" -> list.observer.onItemRangeChanged(9, 1, new Object());
                case "insert-after" -> list.observer.onItemRangeInserted(9, 1);
                case "remove-after" -> list.observer.onItemRangeRemoved(9, 1);
                case "move-after" -> list.observer.onItemRangeMoved(9, 10, 1);
                case "other-detach" -> list.invalidateTapBindings(bRow);
            }
            AndroidUtilities.flush();
            require(aRow.clicks == 1 && aRow.accessibility == 1 && list.clickedPeer == 101,
                    "unrelated mutation discarded valid tap: " + mutation);
        }

        RecyclerListView shifted = new RecyclerListView();
        View shiftedRow = new View(shifted, 4, 101);
        shifted.click(shiftedRow);
        shifted.observer.onItemRangeInserted(1, 1);
        shiftedRow.peer = 202; // layout has rebound old index
        AndroidUtilities.flush();
        quiet(shiftedRow, "structural shift before row was not invalidated");
        shifted.click(shiftedRow);
        shifted.observer.onItemRangeMoved(1, 3, 2);
        shiftedRow.peer = 303;
        AndroidUtilities.flush();
        quiet(shiftedRow, "bulk moved interval failed to invalidate shifted row");
        shifted.click(shiftedRow);
        shifted.invalidateTapBindings(shiftedRow); // detached and then reattached at same index
        AndroidUtilities.flush();
        quiet(shiftedRow, "detached/rebound holder accepted stale tap");
        shifted.click(shiftedRow);
        shifted.adapter = new Adapter(); // swap to a different source using same holder
        AndroidUtilities.flush();
        quiet(shiftedRow, "different adapter accepted stale tap");

        RecyclerListView pending = new RecyclerListView();
        pending.useLayoutPositionOnClick = true;
        View oldRow = new View(pending, 4, 101);
        pending.observer.onChanged(); // version changes before touch, but view still represents prior layout
        pending.pendingAdapterUpdates = true;
        pending.down(oldRow);
        oldRow.peer = 202;
        pending.pendingAdapterUpdates = false; // layout catches up with notification before UP
        pending.gesture.onSingleTapUp(pending.tap);
        AndroidUtilities.flush();
        quiet(oldRow, "touch-down on pending old layout clicked the replacement peer");
        pending.click(oldRow);
        AndroidUtilities.flush();
        require(oldRow.clicks == 1 && pending.clickedPeer == 202, "fresh tap lost after pending layout resolved");

        RecyclerListView instant = new RecyclerListView();
        instant.instantClick = true;
        View row = new View(instant, 4, 101);
        instant.down(row);
        instant.observer.onChanged();
        row.peer = 202;
        instant.gesture.onSingleTapUp(instant.tap);
        AndroidUtilities.flush();
        quiet(row, "instant click selected a rebound peer between down and up");
        instant.click(row);
        instant.instantClick = false; // changing mode after accepted instant click cannot replay it
        AndroidUtilities.flush();
        require(row.clicks == 1 && row.accessibility == 1, "instant click replayed in delayed callback");

        RecyclerListView doubleTap = new RecyclerListView();
        doubleTap.enableExtendedClicks();
        row = new View(doubleTap, 4, 101);
        doubleTap.click(row);
        doubleTap.observer.onChanged();
        row.peer = 202;
        doubleTap.down(row);
        require(!doubleTap.gesture.matchesDoubleTapTarget(doubleTap.tap),
                "second tap matched a different peer rebound at the same index");
        require(!doubleTap.gesture.onSingleTapConfirmed(doubleTap.tap),
                "old confirmation accepted a rebound peer");
        AndroidUtilities.flush();
        quiet(row, "invalidated confirmed tap dispatched feedback");
        doubleTap.click(row);
        doubleTap.observer.onItemRangeChanged(9, 1, new Object());
        doubleTap.down(row);
        require(doubleTap.gesture.matchesDoubleTapTarget(doubleTap.tap) &&
                doubleTap.gesture.onDoubleTap(doubleTap.tap) &&
                doubleTap.doubleTappedPeer == 202, "valid same-row double tap no longer works");

        RecyclerListView separate = new RecyclerListView();
        separate.enableExtendedClicks();
        View first = new View(separate, 1, 100);
        View second = new View(separate, 2, 200);
        separate.click(first);
        separate.down(second);
        Runnable newerSelection = () -> {};
        separate.selectChildRunnable = newerSelection;
        require(separate.gesture.onSingleTapConfirmed(separate.tap), "valid first confirmation lost");
        require(separate.currentChildView == second && separate.selectChildRunnable == newerSelection,
                "confirming the original tap cancelled a newer pressed row");
        AndroidUtilities.flush();
        require(first.clicks == 1 && first.accessibility == 1, "valid confirmed first tap lost");
    }
}
""".replace("INSERT_POSITION_METHOD", position).replace("INSERT_BINDING_METHOD", binding).replace("INSERT_OBSERVER", observer).replace("INSERT_GESTURE_METHODS", methods).replace("INSERT_DOWN_SNAPSHOT", snapshot)
    path = tmp_path / "RecyclerListView.java"
    path.write_text(java)
    subprocess.run(["javac", str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "RecyclerListView"], check=True)
