"""Exercise local photo-curve adjustment using the actual gesture and value source."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Components"


@pytest.fixture(scope="module")
def compiled(tmp_path_factory):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    source = (JAVA / "PhotoFilterCurvesControl.java").read_text(encoding="utf-8")
    model = (JAVA / "PhotoFilterView.java").read_text(encoding="utf-8")
    fields = source[source.index("    public interface PhotoFilterCurvesControlDelegate"):source.index("    private Paint paint =")]
    methods = "\n".join(java_block(source, signature) for signature in (
        "public void setActualArea(", "public boolean onTouchEvent(", "private void handlePan(",
        "private void selectSegmentWithPoint(", "private void unselectSegments(",
    ))
    # Actual curve values and interpolation, omitting only serialization and GL buffer wiring.
    values = model[model.index("    public static class CurvesValue {"):model.index("        public void serializeToStream(", model.index("    public static class CurvesValue {"))] + "\n    }"
    tool = model[model.index("    public static class CurvesToolValue {"):model.index("        public CurvesToolValue() {")] + "\n    }"
    constants = "\n".join(line for line in model.splitlines() if "private final static int curveGranularity =" in line or "private final static int curveDataStep =" in line)
    code = (ROOT / "tests/updater/PhotoCurvesGestureDeltaTest.java").read_text(encoding="utf-8")
    code = (code.replace("// PRODUCTION_FIELDS", fields).replace("// PRODUCTION_METHODS", methods)
            .replace("// PRODUCTION_MODEL", constants + "\n" + values + "\n" + tool))
    out = tmp_path_factory.mktemp("photo-curves-gesture-delta")
    fixture = out / "PhotoCurvesGestureDeltaTest.java"
    fixture.write_text(code, encoding="utf-8")
    result = subprocess.run(["javac", "-encoding", "UTF-8", str(fixture)], capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
    return out


CASES = [f"channel-{channel}-{segment}" for channel in range(4) for segment in range(5)] + [
    "coarse-reversal", "coarse-return", "split-reversal", "upper-saturation", "lower-saturation", "slow-motion",
    "segment-lock", "cancel-reentry", "pointer-reentry", "outside-hit", "zero-motion-callback",
]


@pytest.mark.parametrize("case", CASES)
def test_curve_gesture_delta(compiled, case):
    result = subprocess.run(["java", "-cp", str(compiled), "PhotoCurvesGestureDeltaTest", case],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
