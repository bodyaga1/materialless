"""Run actual locked crop area gesture geometry with synthetic rectangles."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Components/Crop/CropAreaView.java"


@pytest.fixture(scope="module")
def compiled(tmp_path_factory):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    source = SOURCE.read_text(encoding="utf-8")
    fields = source[source.index("    private enum Control {"):source.index("    private float bottomPadding, topPadding;")]
    fields += "\n" + "\n".join(line for line in source.splitlines() if any(token in line for token in (
        "private float bottomPadding, topPadding;", "private float sidePadding;", "private float minWidth;",
        "private boolean inBubbleMode;", "private AreaViewListener listener;", "private boolean isDragging;", "private boolean freeform =",
    )))
    fields += "\n" + java_block(source, "enum GridType {")
    methods = "\n".join(java_block(source, signature) for signature in (
        "public void setActualRect(RectF rect)", "public void updateTouchAreas()", "public void setLockedAspectRatio(",
        "public float getAspectRatio()", "public void getCropRect(", "public void setFreeform(", "public void setListener(",
        "public boolean onTouchEvent(", "private void constrainRectByWidth(", "private void constrainRectByHeight(",
        "private boolean constrainLockedCorner(",
    ) if signature in source)
    fixture = (ROOT / "tests/updater/CropAreaLockedCornersTest.java").read_text(encoding="utf-8")
    fixture = fixture.replace("// PRODUCTION_FIELDS", fields).replace("// PRODUCTION_METHODS", methods)
    out = tmp_path_factory.mktemp("crop-area-locked-corners")
    path = out / "CropAreaLockedCornersTest.java"
    path.write_text(fixture, encoding="utf-8")
    result = subprocess.run(["javac", "-encoding", "UTF-8", str(path)], capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
    return out


CASES = [f"locked-{ratio}-{corner}-{motion}" for ratio in ("wide", "tall", "square")
         for corner in ("tl", "tr", "bl", "br") for motion in ("still", "horizontal", "vertical", "inward", "diagonal", "boundary", "verticalbound", "minimum", "verticalmin")]
CASES += [f"locked-{ratio}-{corner}-{motion}" for ratio in ("fractionwide", "fractiontall")
          for corner in ("tl", "tr", "bl", "br") for motion in ("still", "diagonal", "boundary", "minimum")]
CASES += [f"freeform-{corner}" for corner in ("tl", "tr", "bl", "br")]
CASES += ["edge-top", "edge-left", "edge-right", "edge-bottom", "cancel-reentry", "nonhit", "fallback-infeasible", "bounded-reverse-terminal-reentry", "nonfreeform"]


@pytest.mark.parametrize("case", CASES)
def test_locked_crop_corners(compiled, case):
    result = subprocess.run(["java", "-cp", str(compiled), "CropAreaLockedCornersTest", case],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
