"""Standalone native local video timeline geometry and touch dispatch.

Actual touch handler, geometry helpers, trim coordinate prefix, and playhead
Canvas renderer run in a real offscreen Android View hierarchy. Readiness is an
Object sentinel; listener callbacks only record positions. No media is loaded.
"""
from pathlib import Path
import sys

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Components/VideoTimelinePlayView.java"
PACKAGE = "app.materialless.timelinegeometrytest"


def generate(out):
    source = SOURCE.read_text(encoding="utf-8")
    geometry = "\n".join(java_block(source, signature) for signature in ("private float timelineStartX()", "private float timelineWidth()") if signature in source)
    touch = java_block(source, "public boolean onTouchEvent(MotionEvent event)")
    draw = java_block(source, "private void drawProgress(Canvas canvas")
    start = source.index("        final float px = dpf2(12);", source.index("protected void onDraw(Canvas canvas)"))
    end = source.index("        final float top =", start)
    trim = source[start:end]
    delegate = java_block(source, "public interface VideoTimelineViewDelegate")
    type_start = source.index("    public static int TYPE_LEFT =")
    type_end = source.index("    private final Paint whitePaint", type_start)
    fixture = (ROOT / "tests/android/VideoTimelineGeometryNativeTest.java").read_text(encoding="utf-8")
    fixture = (fixture.replace("// PRODUCTION_GEOMETRY", geometry).replace("// PRODUCTION_TOUCH", touch)
               .replace("// PRODUCTION_PLAYHEAD", draw).replace("// PRODUCTION_TRIM_COORDINATES", trim)
               .replace("// PRODUCTION_DELEGATE", delegate).replace("// PRODUCTION_TYPES", source[type_start:type_end]))
    (out / "VideoTimelineGeometryNativeTest.java").write_text(fixture, encoding="utf-8")


if __name__ == "__main__":
    from run_android_formatting import run_instrumentation
    run_instrumentation(sys.argv[1], PACKAGE, "VideoTimelineGeometryNativeTest", "video timeline geometry", generate)
