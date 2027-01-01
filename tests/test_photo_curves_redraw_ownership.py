"""Exercise real curve draw/gesture code and actual filter mode redraw ownership."""
from pathlib import Path
import re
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
    # Keep whole production control, with only Android drawing/input seams in fixture.
    source = re.sub(r"^(?:package |import android\.|import org\.telegram\.).*$", "", source, flags=re.M)
    model = (JAVA / "PhotoFilterView.java").read_text(encoding="utf-8")
    constants = "\n".join(line for line in model.splitlines() if
                         "private final static int curveGranularity =" in line or "private final static int curveDataStep =" in line)
    values = model[model.index("    public static class CurvesValue {"):
                   model.index("        public void serializeToStream(", model.index("    public static class CurvesValue {"))]
    tool = model[model.index("    public static class CurvesToolValue {"):
                 model.index("        public void serializeToStream(", model.index("    public static class CurvesToolValue {"))]
    mode = java_block(model, "public void switchMode()")
    click_start = model.index("                int num = (Integer) v.getTag();", model.index("frameLayout1.setOnClickListener(v -> {"))
    click_end = model.index("            });", click_start)
    channel = model[click_start:click_end]
    fixture = (ROOT / "tests/updater/PhotoCurvesRedrawOwnershipTest.java").read_text(encoding="utf-8")
    fixture = (fixture.replace("// PRODUCTION_MODEL", constants + "\n" + values + "    }\n" + tool + "    }")
               .replace("// PRODUCTION_SWITCH_MODE", mode).replace("// PRODUCTION_CHANNEL_CLICK", channel))
    out = tmp_path_factory.mktemp("photo-curves-redraw-ownership")
    control = out / "PhotoFilterCurvesControl.java"
    harness = out / "PhotoCurvesRedrawOwnershipTest.java"
    control.write_text(source, encoding="utf-8")
    harness.write_text(fixture, encoding="utf-8")
    result = subprocess.run(["javac", "-encoding", "UTF-8", str(control), str(harness)], capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
    return out


CASES = ["idle-draw", "changed-geometry", "same-geometry", "visible-reset", "same-visible-mode",
         "hide-geometry-show", "channel-click", "gesture-order", "gesture-idle",
         "saved-model", "explicit-frame-real-interpolation", "fill-buffer-after-draw"]


@pytest.mark.parametrize("case", CASES)
def test_curves_redraw_ownership(compiled, case):
    result = subprocess.run(["java", "-cp", str(compiled), "PhotoCurvesRedrawOwnershipTest", case],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
