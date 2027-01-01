"""Native local crop rotation wheel with real pointer dispatch; no media editor.

Copy the full wheel and the two frame sizing methods verbatim. Only app
resource labels/icons/theme and vibration/accessibility calls use local seams.
"""
from pathlib import Path
import re
import sys

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Components"
PACKAGE = "app.materialless.cropwheelnativetest"


def generate(out):
    source = (JAVA / "Crop/CropRotationWheel.java").read_text(encoding="utf-8")
    source = re.sub(r"^(?:package |import (?:org\.telegram|tw\.nekomimi)\.).*$", "", source, flags=re.M)
    (out / "CropRotationWheel.java").write_text("package " + PACKAGE + ";\n" + source, encoding="utf-8")
    layout = (JAVA / "LayoutHelper.java").read_text(encoding="utf-8")
    methods = "\n".join(java_block(layout, signature) for signature in (
        "private static int getSize(float size)", "public static FrameLayout.LayoutParams createFrame(int width, int height, int gravity)",
    ))
    (out / "LayoutHelper.java").write_text(
        "package " + PACKAGE + ";\nimport android.widget.FrameLayout;\nclass LayoutHelper {\n" + methods + "\n}\n",
        encoding="utf-8")
    fixture = ROOT / "tests/android/CropRotationPointerNativeTest.java"
    (out / fixture.name).write_bytes(fixture.read_bytes())


if __name__ == "__main__":
    from run_android_formatting import run_instrumentation
    run_instrumentation(sys.argv[1], PACKAGE, "CropRotationPointerNativeTest", "crop rotation pointer", generate)
