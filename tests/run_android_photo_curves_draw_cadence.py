"""Measure attached native curve drawing cadence with synthetic values only.

The real production onDraw remains unchanged in both arms. The test subclass
counts onDraw and in-draw invalidate calls, suppressing the latter only in B.
No media, GL, app initialization, account, permission, or network is used.
"""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Components"
PACKAGE = "app.materialless.photocurvescadencetest"
HOST = ('<activity android:name=".PhotoCurvesDrawCadenceTest$Host" android:exported="false" '
        'android:hardwareAccelerated="true" android:theme="@android:style/Theme.Material.NoActionBar"/>')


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
    fixture = ROOT / "tests/android/PhotoCurvesDrawCadenceTest.java"
    (out / fixture.name).write_bytes(fixture.read_bytes())


if __name__ == "__main__":
    from run_android_formatting import run_instrumentation
    run_instrumentation(sys.argv[1], PACKAGE, "PhotoCurvesDrawCadenceTest", "photo curves draw cadence",
                        generate, components=HOST, timeout=60)
