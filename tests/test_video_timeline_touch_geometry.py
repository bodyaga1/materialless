"""Exercise local trim/playhead touch mapping against actual drawn positions."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Components/VideoTimelinePlayView.java"


@pytest.fixture(scope="module")
def compiled(tmp_path_factory):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    source = SOURCE.read_text(encoding="utf-8")
    geometry = "\n".join(java_block(source, signature) for signature in ("private float timelineStartX()", "private float timelineWidth()") if signature in source)
    touch = java_block(source, "public boolean onTouchEvent(MotionEvent event)")
    draw = java_block(source, "private void drawProgress(Canvas canvas")
    # Rendered trim boundaries, before any thumbnail decoding or media use.
    start = source.index("        final float px = dpf2(12);", source.index("protected void onDraw(Canvas canvas)"))
    end = source.index("        final float top =", start)
    code = (ROOT / "tests/updater/VideoTimelineTouchGeometryTest.java").read_text(encoding="utf-8")
    code = (code.replace("// PRODUCTION_GEOMETRY", geometry).replace("// PRODUCTION_TOUCH", touch)
            .replace("// PRODUCTION_DRAW_PLAYHEAD", draw).replace("// PRODUCTION_DRAW_TRIM_COORDINATES", source[start:end]))
    out = tmp_path_factory.mktemp("video-timeline-touch-geometry")
    fixture = out / "VideoTimelineTouchGeometryTest.java"
    fixture.write_text(code, encoding="utf-8")
    result = subprocess.run(["javac", "-encoding", "UTF-8", str(fixture)], capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
    return out


@pytest.mark.parametrize("case", ["play-no-motion", "play-tap", "play-drag", "left-no-motion", "right-no-motion",
                                 "left-endpoint", "right-endpoint", "play-trim-clamp", "max-span", "min-span",
                                 "fractional-density-play", "fractional-density-trim", "fractional-density-tap",
                                 "fractional-left-endpoint", "fractional-right-endpoint", "fractional-right-inner", "fractional-trim-render",
                                 "narrow-valid-track", "hit-width", "hit-priority",
                                 "narrow-resize", "narrow-width", "cancel"])
def test_timeline_touch_geometry(compiled, case):
    result = subprocess.run(["java", "-cp", str(compiled), "VideoTimelineTouchGeometryTest", case],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
