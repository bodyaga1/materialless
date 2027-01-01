"""Run actual local crop-wheel gesture methods with synthetic pointer IDs."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Components/Crop/CropRotationWheel.java"


@pytest.fixture(scope="module")
def compiled(tmp_path_factory):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    source = JAVA.read_text(encoding="utf-8")
    fields = "\n".join(line for line in source.splitlines() if any(token in line for token in (
        "private static final int MAX_ANGLE =", "private String degreesText;", "protected float rotation;",
        "private float prevX;", "private int activePointerId ", "private RotationWheelListener rotationListener;",
    )))
    interface = java_block(source, "public interface RotationWheelListener")
    methods = "\n".join(java_block(source, signature) for signature in (
        "public void setListener(", "public void setRotation(", "public float getRotation(", "public boolean onTouchEvent(",
    ))
    fixture = (ROOT / "tests/updater/CropRotationWheelPointerTest.java").read_text(encoding="utf-8")
    generated = fixture.replace("// PRODUCTION_INTERFACE", interface).replace("// PRODUCTION_FIELDS", fields).replace("// PRODUCTION_METHODS", methods)
    out = tmp_path_factory.mktemp("crop-wheel-pointer")
    path = out / "CropRotationWheelPointerTest.java"
    path.write_text(generated, encoding="utf-8")
    result = subprocess.run(["javac", "-encoding", "UTF-8", str(path)], capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
    return out


CASES = [
    "active-lift", "active-lift-index1", "reordered-ids", "secondary-lift", "three-pointer-handoff",
    "missing-id", "cancel-stale", "cancel-reentry", "single-density", "bound-haptics",
    "snap-zero", "stray-terminal",
]


@pytest.mark.parametrize("case", CASES)
def test_crop_rotation_pointer(compiled, case):
    result = subprocess.run(["java", "-cp", str(compiled), "CropRotationWheelPointerTest", case],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
