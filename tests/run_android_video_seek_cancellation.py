"""Standalone native ordinary video scrubber cancellation, with synthetic local playback.

The host extracts production touch/preview methods, real seekbar state and
AnimatedFloat. Android MotionEvents, ViewGroup dispatch and property animators
remain native. Loop-back validation examines animation state, not rendered pixels. No Telegram application startup or media/remote service is used.
"""
from pathlib import Path
import sys

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram/ui"
PACKAGE = "app.materialless.videoseektest"


def generate(out):
    def write(name, body):
        (out / (name + ".java")).write_text("package " + PACKAGE + ";\n" + body, encoding="utf-8")

    seek = (JAVA / "Components/VideoPlayerSeekBar.java").read_text(encoding="utf-8")
    body = seek[seek.index("public class VideoPlayerSeekBar {"):seek.index("    private ArrayList<Pair<Float, CharSequence>> timestamps;")]
    # Expose only state observed by the instrumentation; no method body is changed.
    for field in ("boolean pressedDelayed", "int thumbX", "AnimatedFloat animateThumbLoopBackProgress", "float loopBackWasThumbX"):
        body = body.replace("private " + field, field, 1)
    write("VideoPlayerSeekBar", "import android.graphics.*;\nimport android.view.*;\n" + body + "}\n")

    animated = (JAVA / "Components/AnimatedFloat.java").read_text(encoding="utf-8")
    write("AnimatedFloat", "import android.animation.TimeInterpolator;\nimport android.os.SystemClock;\nimport android.view.View;\n" + animated[animated.index("public class AnimatedFloat {"):])
    bezier = (JAVA / "Components/CubicBezierInterpolator.java").read_text(encoding="utf-8")
    # Keep the actual DEFAULT/EASE_OUT_QUINT constants and interpolation algorithm;
    # unused PathParser-dependent lookup constants are not needed by this fixture.
    bezier = (bezier[bezier.index("public class CubicBezierInterpolator"):bezier.index("    public static final Interpolator Emphasized =")]
              + bezier[bezier.index("    protected PointF start;"):])
    write("CubicBezierInterpolator", "import android.graphics.PointF;\nimport android.view.animation.Interpolator;\n" + bezier)

    viewer = (JAVA / "PhotoViewer.java").read_text(encoding="utf-8")
    touch = java_block(viewer, "public boolean onTouchEvent(MotionEvent event)", "private class VideoPlayerControlFrameLayout")
    preview = "\n".join(java_block(viewer, signature) for signature in ("private void showVideoSeekPreviewPosition(",
                                                                          "private void updateVideoSeekPreviewPosition()"))
    delegate = java_block(viewer, "final VideoPlayerSeekBar.SeekBarDelegate seekBarDelegate = new VideoPlayerSeekBar.SeekBarDelegate()")
    ready = "() -> " + java_block(viewer, "{", "videoPreviewFrame = new VideoSeekPreviewImage(")
    fixture = (ROOT / "tests/android/VideoSeekCancellationNativeTest.java").read_text(encoding="utf-8")
    fixture = (fixture.replace("// PRODUCTION_TOUCH", touch).replace("// PRODUCTION_PREVIEW", preview)
               .replace("// PRODUCTION_DELEGATE", delegate + ";").replace("/* PRODUCTION_READY */", ready))
    (out / "VideoSeekCancellationNativeTest.java").write_text(fixture, encoding="utf-8")


if __name__ == "__main__":
    from run_android_formatting import run_instrumentation
    run_instrumentation(sys.argv[1], PACKAGE, "VideoSeekCancellationNativeTest", "video seek cancellation", generate,
                        components='<activity android:name=".VideoSeekCancellationNativeTest$Host" android:exported="false" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>')
