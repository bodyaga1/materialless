"""Exercise the local blur overlay's first two-finger gesture without media or GL."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Components/PhotoFilterBlurControl.java"


@pytest.fixture(scope="module")
def compiled(tmp_path_factory):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    source = SOURCE.read_text(encoding="utf-8")
    fields = source[source.index("    public interface PhotoFilterLinearBlurControlDelegate"):
                    source.index("    private Paint paint =")]
    methods = "\n".join(java_block(source, signature) for signature in (
        "public void setType(", "private float getDistance(", "private float degreesToRadians(",
        "public boolean onTouchEvent(", "private void handlePan(", "private void handlePinch(",
        "private void setSelected(", "public void setActualAreaSize(", "private PointF getActualCenterPoint()",
        "private float getActualInnerRadius()", "private float getActualOuterRadius()",
    ))
    fixture = (ROOT / "tests/updater/PhotoBlurFirstPinchTest.java").read_text(encoding="utf-8")
    code = fixture.replace("// PRODUCTION_FIELDS", fields).replace("// PRODUCTION_METHODS", methods)
    out = tmp_path_factory.mktemp("photo-blur-first-pinch")
    harness = out / "PhotoBlurFirstPinchTest.java"
    harness.write_text(code, encoding="utf-8")
    result = subprocess.run(["javac", "-encoding", "UTF-8", str(harness)], capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
    return out


@pytest.mark.parametrize("case", ["first-linear", "first-radial", "first-nonhit", "first-reordered-pointers",
                                 "fresh-visibility-type", "second-pinch", "cancel-reentry", "pointer-up-reentry",
                                 "three-pointers", "single-center-linear", "single-center-radial",
                                 "single-inner-linear", "single-inner-radial", "single-nonhit"])
def test_blur_gesture(compiled, case):
    result = subprocess.run(["java", "-cp", str(compiled), "PhotoBlurFirstPinchTest", case],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
