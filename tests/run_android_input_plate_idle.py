"""Measure a real ViewRoot around extracted InputPlate.placeRight, without a real chat."""
import re
import sys
import tempfile
from pathlib import Path

from java_source import java_block
from run_android_formatting import ROOT, run_instrumentation, source

PACKAGE = "app.materialless.inputplateidletest"
SUITE = "input plate idle reproduction"
COMPONENTS = ('<activity android:name=".InputPlateIdleTest$Host" android:exported="false" '
              'android:theme="@android:style/Theme.Material.Light.NoActionBar"/>')


def generate(out):
    plate = source("app/exteraless/appearance/InputPlate.java")
    composer = source("org/telegram/ui/Components/ChatActivityEnterView.java")
    util = source("org/telegram/messenger/AndroidUtilities.java")
    constants = "\n".join(re.search(r"^\s*private static final float " + key + r" = [^;]+;", plate, re.M).group()
                          for key in ("DIAM", "RIGHT_CX", "ON_ACCENT_DARKEN"))
    constants += "\n" + re.search(r"^\s*public static final int DEFAULT_HEIGHT = [^;]+;", composer, re.M).group()
    geometry = "\n".join(java_block(plate, signature) for signature in (
        "private static float scale(", "private static float rightX(",
        "private static Rect posInView(", "private static int blend(",
        "public static int onAccentColor(", "private static void placeRight(",
    ))
    send = "\n".join(java_block(composer, signature) for signature in (
        "public void setCircleSize(int size)", "public void setCirclePadding(", "public void setPlate(",
    ))
    text = (ROOT / "tests/android/InputPlateIdleTest.java").read_text(encoding="utf-8")
    for key, code in (("CONSTANTS", constants), ("GEOMETRY", geometry), ("SEND", send),
                      ("DP", java_block(util, "public static int dp(float value)"))):
        marker = "// EXTRACT_" + key
        assert text.count(marker) == 1, marker
        text = text.replace(marker, code)
    (out / "InputPlateIdleTest.java").write_text("package " + PACKAGE + ";\n" + text, encoding="utf-8")


if __name__ == "__main__":
    with tempfile.TemporaryDirectory() as temp:
        run_instrumentation(sys.argv[1], PACKAGE, "InputPlateIdleTest", SUITE, generate,
                            components=COMPONENTS, permissions=(), timeout=90)
