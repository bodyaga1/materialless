"""Opening a topic must not manufacture pending RecyclerView updates on touch-down."""
import subprocess
from pathlib import Path

from java_source import java_block

SOURCE = Path("TMessagesProj/src/main/java/org/telegram/ui/TopicsFragment.java")


def test_topic_taps_after_initial_layout_and_diff(tmp_path):
    source = SOURCE.read_text()
    touch = java_block(source, "public boolean onInterceptTouchEvent(MotionEvent e)")
    # Include the old recovery method if present so the regression runs against
    # either revision, with the same simulated RecyclerView pending-update state.
    recovery = (java_block(source, "private void checkIfAdapterValid()")
                if "private void checkIfAdapterValid()" in source else "")
    java = """
class TopicTaps {
    static class MotionEvent {
        static final int ACTION_DOWN = 0, ACTION_UP = 1;
        final int action;
        MotionEvent(int action) { this.action = action; }
        int getAction() { return action; }
    }
    static class RecyclerView {
        abstract static class Adapter {
            abstract int getItemCount();
            abstract void notifyDataSetChanged();
        }
        boolean pending, requested, accepted;
        int clicks;
        public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.action == MotionEvent.ACTION_DOWN) accepted = !pending;
            else if (accepted && !pending) clicks++;
            return false;
        }
    }
    static class Parent {
        boolean isInPreviewMode() { return false; }
    }
    static class ActionBar {
        boolean isActionModeShowed() { return false; }
    }
    static class TopicsRecyclerView extends RecyclerView {
        boolean fastScrollAnimationRunning, waitingForScrollFinished;
        int dialogRemoveFinished, dialogInsertFinished, dialogChangeFinished;
        boolean allowSwipeDuringCurrentTouch, forumTopicsListFrozen, ignoreLayout;
        int lastItemsCount, count = 4;
        ActionBar actionBar = new ActionBar();
        Parent getParentLayout() { return new Parent(); }
        Adapter adapter = new Adapter() {
            int getItemCount() { return count; }
            void notifyDataSetChanged() {
                lastItemsCount = count;
                pending = true;
                if (!ignoreLayout) requested = true;
            }
        };
        Adapter getAdapter() { return adapter; }
        void layout() { pending = requested = false; }
        void diff(int newCount) { count = newCount; pending = requested = true; }
        void tap() {
            onInterceptTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN));
            onInterceptTouchEvent(new MotionEvent(MotionEvent.ACTION_UP));
        }
        INSERT_RECOVERY
        INSERT_TOUCH
    }
    public static void main(String[] args) {
        TopicsRecyclerView list = new TopicsRecyclerView();
        list.layout();
        list.tap();
        if (list.clicks != 1 || list.pending)
            throw new AssertionError("initial topic tap invalidated a laid-out row");
        list.diff(6);
        list.layout();
        list.tap();
        list.tap();
        if (list.clicks != 3 || list.pending)
            throw new AssertionError("insertion made topic taps stop working");
        list.diff(3);
        list.layout();
        list.tap();
        if (list.clicks != 4 || list.pending)
            throw new AssertionError("removal made topic taps stop working");
        list.fastScrollAnimationRunning = true;
        list.tap();
        if (list.clicks != 4) throw new AssertionError("animation guard bypassed");
    }
}
""".replace("INSERT_RECOVERY", recovery).replace("INSERT_TOUCH", touch)
    file = tmp_path / "TopicTaps.java"
    file.write_text(java)
    subprocess.run(["javac", str(file)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "TopicTaps"], check=True)
