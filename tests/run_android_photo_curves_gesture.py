"""Run native photo-curve gestures and drawing with synthetic local values.

The full production control and native Canvas/ViewGroup/MotionEvent are real.
Only the enclosing GL editor is omitted: copy its curve state/math verbatim,
including the value constructor. No images, app initialization or permissions.
"""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Components"
PACKAGE = "app.materialless.photocurvestest"


def generate(out):
    for name in ("PhotoFilterCurvesControl", "RectOld"):
        source = (JAVA / (name + ".java")).read_text(encoding="utf-8")
        source = re.sub(r"^(?:package |import org\.telegram\.).*$", "", source, flags=re.M)
        (out / (name + ".java")).write_text("package " + PACKAGE + ";\n" + source, encoding="utf-8")
    model = (JAVA / "PhotoFilterView.java").read_text(encoding="utf-8")
    constants = "\n".join(line for line in model.splitlines() if
                          "private final static int curveGranularity =" in line or
                          "private final static int curveDataStep =" in line)
    values = model[model.index("    public static class CurvesValue {"):
                   model.index("        public void serializeToStream(", model.index("    public static class CurvesValue {"))]
    tool = model[model.index("    public static class CurvesToolValue {"):
                 model.index("        public void serializeToStream(", model.index("    public static class CurvesToolValue {"))]
    (out / "PhotoFilterView.java").write_text(
        "package " + PACKAGE + ";\nimport java.util.ArrayList;\nimport java.nio.ByteBuffer;\nimport java.nio.ByteOrder;\n"
        "class PhotoFilterView {\n" + constants + "\n" + values + "    }\n" + tool + "    }\n}\n",
        encoding="utf-8")
    fixture = ROOT / "tests/android/PhotoCurvesGestureNativeTest.java"
    (out / fixture.name).write_bytes(fixture.read_bytes())


if __name__ == "__main__":
    from run_android_formatting import run_instrumentation
    run_instrumentation(sys.argv[1], PACKAGE, "PhotoCurvesGestureNativeTest", "photo curves gesture", generate)
