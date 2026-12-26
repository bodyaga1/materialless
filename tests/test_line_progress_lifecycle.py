"""Exercise the classic progress draw loop without an Android device."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
LINE_PROGRESS = ROOT / 'TMessagesProj/src/main/java/org/telegram/ui/Components/LineProgressView.java'

HARNESS = r"""
public final class LineProgressLifecycleTest {
    private static final int VISIBLE = 0;
    private static final Paint progressPaint = new Paint();
    private final RectF rect = new RectF();
    private final Interpolator decelerateInterpolator = new Interpolator();
    private Indicator m3Indicator;
    private CellFlickerDrawable cellFlickerDrawable;
    private int backColor = 1, progressColor = 2;
    private int invalidates;
    private float currentProgress, animationProgressStart, animatedProgressValue;
    private float animatedAlphaValue = 1f;
    private long currentProgressTime, lastUpdateTime = System.now;

    int getWidth() { return 200; }
    int getHeight() { return 4; }
    int getMeasuredWidth() { return getWidth(); }
    void invalidate() { invalidates++; }
    boolean useM3() { return false; }
    // METHODS

    static final class System {
        static long now = 100;
        static long currentTimeMillis() { return now; }
    }
    static final class Interpolator {
        float getInterpolation(float x) { return x; }
    }
    static final class MaterialMotion {
        static boolean enabled() { return true; }
    }
    static final class Indicator {
        int getVisibility() { return VISIBLE; }
        void setProgressCompat(int progress, boolean animated) {}
    }
    static final class Paint {
        void setColor(int color) {}
        void setAlpha(int alpha) {}
    }
    static final class RectF {
        boolean empty;
        void set(float l, float t, float r, float b) { empty = l >= r || t >= b; }
        boolean isEmpty() { return empty; }
    }
    static final class Canvas {
        int nonemptyRects;
        void drawRoundRect(RectF rect, float rx, float ry, Paint paint) {
            if (!rect.isEmpty()) nonemptyRects++;
        }
    }
    static final class CellFlickerDrawable {
        int draws;
        boolean drawFrame;
        float animationSpeedScale, repeatProgress;
        CellFlickerDrawable(int a1, int a2) {}
        void setParentWidth(int width) {}
        void draw(Canvas canvas, RectF rect, float radius, Object view) { draws++; }
    }
    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        LineProgressLifecycleTest view = new LineProgressLifecycleTest();
        Canvas canvas = new Canvas();
        view.setProgress(0f, false);
        view.invalidates = 0;
        view.onDraw(canvas);
        check(canvas.nonemptyRects == 1, "The empty bar still draws its track");
        check(view.cellFlickerDrawable == null, "Zero-width progress allocates a shimmer");
        check(view.invalidates == 0, "Zero-width progress schedules another draw");

        view.setProgress(0.5f, true);
        view.invalidates = 0;
        System.now += 16;
        view.onDraw(canvas);
        check(view.cellFlickerDrawable == null, "The first frame still has zero fill");
        check(view.invalidates == 1, "Progress interpolation must request the next frame");
        view.onDraw(canvas);
        CellFlickerDrawable shimmer = view.cellFlickerDrawable;
        check(shimmer != null && shimmer.draws == 1, "Nonempty progress still shimmers");

        view.setProgress(0f, false);
        view.invalidates = 0;
        view.onDraw(canvas);
        check(shimmer.draws == 1, "A reset must stop drawing an existing shimmer");
        check(view.invalidates == 0, "A reset must stop the empty draw loop");
    }
}
"""


@unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'JDK required')
class LineProgressLifecycleTest(unittest.TestCase):
    def test_classic_progress_does_not_animate_an_empty_fill(self):
        source = LINE_PROGRESS.read_text(encoding='utf-8')
        methods = '\n'.join(java_block(source, signature) for signature in (
            'private void updateAnimation()', 'public void setProgress(float value, boolean animated)',
            'public void onDraw(Canvas canvas)',
        ))
        with tempfile.TemporaryDirectory() as work:
            java = Path(work) / 'LineProgressLifecycleTest.java'
            java.write_text(HARNESS.replace('// METHODS', methods), encoding='utf-8')
            subprocess.run(['javac', '-encoding', 'UTF-8', '-d', work, str(java)], check=True)
            subprocess.run(['java', '-cp', work, 'LineProgressLifecycleTest'], check=True)
