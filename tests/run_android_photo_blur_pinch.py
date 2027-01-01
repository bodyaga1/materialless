"""Standalone native local blur overlay first-pinch regression.

The full PhotoFilterBlurControl and its geometry classes run in an offscreen
native FrameLayout with real multi-pointer MotionEvents. Only density/status
bar and the never-instantiated BubbleActivity type are adapted. No photos,
GL renderer, media engine, account, Activity, or network are needed.
"""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Components"
PACKAGE = "app.materialless.photoblurtest"


def generate(out):
    for name in ("PhotoFilterBlurControl", "RectOld", "Size"):
        source = (JAVA / (name + ".java")).read_text(encoding="utf-8")
        source = re.sub(r"^(?:package |import org\.telegram\.).*$", "", source, flags=re.M)
        (out / (name + ".java")).write_text("package " + PACKAGE + ";\n" + source, encoding="utf-8")
    fixture = ROOT / "tests/android/PhotoBlurPinchNativeTest.java"
    (out / fixture.name).write_bytes(fixture.read_bytes())


if __name__ == "__main__":
    from run_android_formatting import run_instrumentation
    run_instrumentation(sys.argv[1], PACKAGE, "PhotoBlurPinchNativeTest", "photo blur pinch", generate)
