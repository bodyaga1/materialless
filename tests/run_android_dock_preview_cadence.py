"""Real attached View scheduling and native numeric/color editors in an isolated test dialog.

Run with an installed Android SDK and test emulator:
  python tests/run_android_dock_preview_cadence.py emulator-5554
The recording preview deliberately isolates draft delivery, not renderer performance.
"""
import re
import sys
from pathlib import Path

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/app/exteraless"
PACKAGE = "app.materialless.dockcadencetest"


def generate(out):
    source = (JAVA / "settings/FloatingDockSettingsActivity.java").read_text(encoding="utf-8")
    config = (JAVA / "appearance/FloatingDockConfig.java").read_text(encoding="utf-8")
    numeric = java_block(source, "private void showInput(")
    color = java_block(source, "private void editColor(")

    def cut(code, start, end):
        begin = code.index(start)
        return code[begin:code.index(end, begin)]

    def cleanup(code):
        body = re.search(r"showDialog\(dialog, dismissed -> (.*)\);", code).group(1).strip()
        return "cleanup = () -> " + body + ";"

    number_setup = cut(numeric, "Runnable update = () -> {", "box.addView(preview,")
    number_setup = number_setup.replace(
        "slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {",
        "slider.setOnSeekBarChangeListener(listener = new SeekBar.OnSeekBarChangeListener() {", 1)
    number_setup += "}\n" + cleanup(numeric)
    color_setup = cut(color, "Runnable update = () -> {", "List<String> recent =")
    color_setup = color_setup.replace("SeekBar[] sliders = new SeekBar[3];", "sliders = new SeekBar[3];", 1)
    color_setup = color_setup.replace(
        "slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {",
        "slider.setOnSeekBarChangeListener(listeners[index] = new SeekBar.OnSeekBarChangeListener() {", 1)
    color_setup += "\n" + cleanup(color)
    fixture = (ROOT / "tests/android/DockPreviewCadenceTest.java").read_text(encoding="utf-8")
    replacements = {
        "// THROTTLE": java_block(source, "private static final class PreviewUpdateThrottle"),
        "// NUMERIC_VALIDATION": java_block(source, "private static boolean validNumber(")
                               + "\n" + java_block(source, "private static int sliderNumber("),
        "// HEX_VALIDATION": re.search(r"private static final Pattern HEX = [^;]+;", config).group()
                            + "\n" + java_block(config, "public static Integer parseHex("),
        "// NUMERIC_SETUP": number_setup,
        "// COLOR_SETUP": color_setup,
    }
    for marker, body in replacements.items():
        if fixture.count(marker) != 1:
            raise ValueError(f"Expected one fixture placeholder: {marker}")
        fixture = fixture.replace(marker, body)
    (out / "DockPreviewCadenceTest.java").write_text(f"package {PACKAGE};\n" + fixture, encoding="utf-8")


if __name__ == "__main__":
    from run_android_formatting import run_instrumentation

    run_instrumentation(
        sys.argv[1], PACKAGE, "DockPreviewCadenceTest", "dock preview cadence", generate,
        components='<activity android:name=".DockPreviewCadenceTest$Host" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>',
        timeout=90,
    )
