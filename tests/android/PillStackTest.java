import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

class AndroidUtilities {
    static float lerp(float a, float b, float t) { return a + (b - a) * t; }
}
class CubicBezierInterpolator {
    static final DecelerateInterpolator EASE_OUT_QUINT = new DecelerateInterpolator();
}
class MaterialMotion { static boolean animated = true; static boolean enabled() { return animated; } }
class PillStackConfig {
    static int saved;
    static boolean loop;
    static boolean infiniteScrolling() { return loop; }
    static void saveLastActivePillId(int id) { saved = id; }
}
class BasePill extends View {
    final int id;
    boolean active;
    int clicks;
    BasePill(Context ctx, int id) { super(ctx); this.id = id; }
    void onPillSelected() {}
    void onPillUnselected() {}
    void onStackVisibilityChanged(boolean visible) { active = visible; }
    int getPillId() { return id; }
    void updateColors() {}
    boolean onPillLongClicked() { return false; }
    void onPillClicked() { clicks++; }
}
public class PillStackTest extends Instrumentation {
    private String error;
    private int passed;
    private void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        passed++;
    }
    private void touch(PillStackView stack, int action, float y) {
        MotionEvent event = MotionEvent.obtain(0, 1, action, 60, y, 0);
        stack.dispatchTouchEvent(event);
        event.recycle();
    }
    private void swipe(PillStackView stack, int finish) {
        touch(stack, MotionEvent.ACTION_DOWN, 90);
        touch(stack, MotionEvent.ACTION_MOVE, 40);
        touch(stack, MotionEvent.ACTION_MOVE, -25);
        touch(stack, finish, -25);
    }
    private void lateReverse(PillStackView stack) {
        touch(stack, MotionEvent.ACTION_DOWN, 90);
        touch(stack, MotionEvent.ACTION_MOVE, 40);
        touch(stack, MotionEvent.ACTION_MOVE, -40);
        touch(stack, MotionEvent.ACTION_UP, 100); // no MOVE in the final, opposite direction
    }

    private void driveFinalCoordinates(Context context) {
        PillStackView stack = new PillStackView(context);
        BasePill first = new BasePill(context, 11), middle = new BasePill(context, 12), last = new BasePill(context, 13);
        stack.addPill(first);
        stack.addPill(middle);
        stack.addPill(last);
        int spec = View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY);
        stack.measure(spec, spec);
        stack.layout(0, 0, 120, 120);
        MaterialMotion.animated = false; // commit/cancel synchronously, with real touch dispatch
        PillStackConfig.loop = false;
        PillStackConfig.saved = 0;
        lateReverse(stack);
        check(PillStackConfig.saved == 0 && first.active && !middle.active && !last.active,
                "blocked final direction must cancel without saving");

        touch(stack, MotionEvent.ACTION_DOWN, 90);
        touch(stack, MotionEvent.ACTION_MOVE, 40);
        touch(stack, MotionEvent.ACTION_MOVE, -40);
        check(first.getScaleX() < 1f, "valid swipe should preview the next pill");
        touch(stack, MotionEvent.ACTION_MOVE, 100);
        check(first.getScaleX() == 1f && first.getScaleY() == 1f && first.getAlpha() == 1f
                        && middle.getVisibility() == View.GONE,
                "blocked reversal retained the previous swipe transform");
        touch(stack, MotionEvent.ACTION_CANCEL, 100);
        check(PillStackConfig.saved == 0 && first.active && !middle.active, "cancel changed selection");

        stack.setCurrentIndex(1);
        lateReverse(stack);
        check(PillStackConfig.saved == 11 && first.active && !middle.active && !last.active,
                "final UP must choose previous rather than the last MOVE direction");

        PillStackConfig.loop = true;
        lateReverse(stack);
        check(PillStackConfig.saved == 13 && last.active && !first.active && !middle.active,
                "final reversed swipe did not wrap");
        stack.clearPills();
        PillStackConfig.loop = false;
    }

    private void drive() {
        Context c = getTargetContext();
        PillStackView stack = new PillStackView(c);
        stack.addPill(new BasePill(c, 1));
        stack.addPill(new BasePill(c, 2));
        int spec = View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY);
        stack.measure(spec, spec);
        stack.layout(0, 0, 120, 120);
        for (int end : new int[]{MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL}) {
            swipe(stack, end);
            stack.clearPills();
            touch(stack, MotionEvent.ACTION_DOWN, 30);
            BasePill first = new BasePill(c, 3), next = new BasePill(c, 4);
            stack.addPill(first);
            stack.addPill(next);
            touch(stack, MotionEvent.ACTION_DOWN, 60);
            touch(stack, MotionEvent.ACTION_UP, 60);
            check(first.clicks == 1 && next.clicks == 0 && PillStackConfig.saved == 0, "old swipe selected new pill");
            check(first.active && !next.active, "background pill timer enabled");
        }
        MaterialMotion.animated = false;
        swipe(stack, MotionEvent.ACTION_UP);
        check(PillStackConfig.saved == 4, "disabled motion still waiting for frame");
        check(!((BasePill)stack.getChildAt(0)).active && ((BasePill)stack.getChildAt(1)).active, "wrong timer after swipe");
        stack.onVisibilityAggregated(false);
        check(!((BasePill)stack.getChildAt(1)).active, "hidden timer");
        stack.clearPills();
        driveFinalCoordinates(c);
    }
    @Override public void onCreate(Bundle args) { start(); }
    @Override public void onStart() {
        runOnMainSync(() -> {
            try { drive(); } catch (Throwable e) { error = android.util.Log.getStackTraceString(e); }
        });
        Bundle result = new Bundle();
        result.putString("stream", error == null ? passed + " Android pill stack checks passed\n" : error);
        finish(error == null ? -1 : 0, result);
    }
}
