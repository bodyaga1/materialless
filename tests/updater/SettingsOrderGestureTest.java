import java.util.*;

public class SettingsOrderGestureTest {
    static class BuiltInFeatures { static boolean expressiveSettings() { return true; } }
    static class SettingsListTweaks { static int groupOf(int id) { return id / 10; } }
    static class MslConfig {
        static int moves;
        static int lastId, lastGroup;
        static void setItemGroup(int id, int group) { moves++; lastId = id; lastGroup = group; }
    }

    static class Parent {
        boolean intercepted;
        void requestDisallowInterceptTouchEvent(boolean value) { intercepted = value; }
    }
    static class View {
        interface OnTouchListener { boolean onTouch(View v, MotionEvent ev); }
        final Parent parent = new Parent();
        final int top;
        float translation;
        int clicks;
        View(int top) { this.top = top; }
        Parent getParent() { return parent; }
        int getTop() { return top; }
        boolean performClick() { clicks++; return true; }
        void setBackground(Object value) {}
        void setTranslationZ(float value) {}
        void setTranslationY(float value) { translation = value; }
    }
    static class MotionEvent {
        static final int ACTION_DOWN = 0, ACTION_UP = 1, ACTION_MOVE = 2, ACTION_CANCEL = 3;
        final int action;
        final float rawY;
        MotionEvent(int action, float rawY) { this.action = action; this.rawY = rawY; }
        int getActionMasked() { return action; }
        float getRawY() { return rawY; }
        float getRawX() { return 0; }
    }
    final ArrayList<Integer> knownIds = new ArrayList<>(Arrays.asList(10, 20, 30));
    final ArrayList<String> knownTitles = new ArrayList<>(Arrays.asList("A", "B", "C"));
    final ArrayList<View> rowViews = new ArrayList<>(Arrays.asList(new View(0), new View(56), new View(112), new View(178)));
    final int fixedCount = 1;
    int drag = -1, target = -1, saved, rebound;
    float startY;
    int dp(int value) { return value; }
    Object sectionBg(boolean a, boolean b, boolean c) { return null; }
    void saveOrder() { saved++; }
    void post(Runnable task) { task.run(); }
    void bindItems() { rebound++; for (View row : rowViews) row.setTranslationY(0); }
    View.OnTouchListener touchListener(final int index) {
        final int slop = 8;
        return // PRODUCTION_TOUCH
        ;
    }
    // PRODUCTION_DRAG

    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    void gesture(int end, float to) {
        View handle = new View(0);
        View.OnTouchListener listener = touchListener(0);
        check(listener.onTouch(handle, new MotionEvent(MotionEvent.ACTION_DOWN, 100)), "Handle did not consume down");
        check(handle.parent.intercepted, "Drag did not capture touch");
        listener.onTouch(handle, new MotionEvent(MotionEvent.ACTION_MOVE, to));
        listener.onTouch(handle, new MotionEvent(end, to));
        check(!handle.parent.intercepted, "Finished drag kept parent scrolling disabled");
        check(drag == -1 && rebound == 1, "Finished drag did not reset its presentation");
        check(handle.clicks == 0, "Drag triggered the move-options menu");
    }
    public static void main(String[] args) {
        SettingsOrderGestureTest canceled = new SettingsOrderGestureTest();
        canceled.gesture(MotionEvent.ACTION_CANCEL, 222);
        check(canceled.knownIds.equals(Arrays.asList(10, 20, 30)) && canceled.saved == 0,
                "Canceled drag persisted a new settings order");
        check(canceled.knownTitles.equals(Arrays.asList("A", "B", "C")), "Canceled drag changed title order");
        check(MslConfig.moves == 0, "Canceled drag changed the section");
        SettingsOrderGestureTest committed = new SettingsOrderGestureTest();
        committed.gesture(MotionEvent.ACTION_UP, 1000);
        check(committed.knownIds.equals(Arrays.asList(20, 30, 10)) && committed.saved == 1,
                "Released drag did not persist the clamped target");
        check(committed.knownTitles.equals(Arrays.asList("B", "C", "A")), "Titles no longer match IDs");
        check(MslConfig.moves == 1 && MslConfig.lastId == 10 && MslConfig.lastGroup == 3, "Released drag must move the card to the target section");

        SettingsOrderGestureTest unchanged = new SettingsOrderGestureTest();
        unchanged.gesture(MotionEvent.ACTION_UP, 110);
        check(unchanged.saved == 0 && MslConfig.moves == 1, "Drag staying in its initial slot wrote an unchanged order");
        check(unchanged.knownIds.equals(Arrays.asList(10, 20, 30)) && unchanged.knownTitles.equals(Arrays.asList("A", "B", "C")),
                "Drag staying in its initial slot changed card identity");

        SettingsOrderGestureTest stationary = new SettingsOrderGestureTest();
        View handle = new View(0);
        View.OnTouchListener listener = stationary.touchListener(0);
        listener.onTouch(handle, new MotionEvent(MotionEvent.ACTION_DOWN, 100));
        check(handle.parent.intercepted, "Tap did not capture touch");
        listener.onTouch(handle, new MotionEvent(MotionEvent.ACTION_MOVE, 100));
        listener.onTouch(handle, new MotionEvent(MotionEvent.ACTION_UP, 100));
        check(handle.clicks == 1 && !handle.parent.intercepted, "Stationary tap must click once and release parent scrolling");
        check(stationary.saved == 0 && stationary.rebound == 0 && stationary.drag == -1 && MslConfig.moves == 1,
                "Stationary tap unexpectedly started a drag or persisted order");
        System.out.println("Settings order gestures: all checks passed");
    }
}
