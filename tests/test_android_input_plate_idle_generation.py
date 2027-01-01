"""Ensure the standalone idle probe extracts the real local right-control methods."""
import os
from pathlib import Path
import subprocess
import sys


def test_input_plate_idle_generation(tmp_path):
    # The helper reads ANDROID_HOME at module import time. Do not initialize
    # or mutate that SDK global in pytest's shared process; use an isolated
    # child with an explicit copy of the environment and dummy SDK path.
    tests = Path(__file__).resolve().parent
    env = os.environ.copy()
    env["ANDROID_HOME"] = str(tmp_path / "unused-sdk")
    subprocess.run([sys.executable, "-c", """
from pathlib import Path
import sys
from java_source import java_block
from run_android_formatting import source
from run_android_input_plate_idle import COMPONENTS, SUITE, generate
out = Path(sys.argv[1])
generate(out)
fixture = (out / "InputPlateIdleTest.java").read_text(encoding="utf-8")
plate = source("app/exteraless/appearance/InputPlate.java")
for signature in ("private static void placeRight(", "private static Rect posInView(",
                  "private static float scale(", "private static float rightX(",
                  "private static int blend(", "public static int onAccentColor("):
    assert java_block(plate, signature) in fixture
composer = source("org/telegram/ui/Components/ChatActivityEnterView.java")
for signature in ("public void setCircleSize(int size)", "public void setCirclePadding(",
                  "public void setPlate("):
    assert java_block(composer, signature) in fixture
assert 'public static final int DEFAULT_HEIGHT = 44;' in composer and 'public static final int DEFAULT_HEIGHT = 44;' in fixture
for dims in ('LayoutHelper.createFrame(100, DEFAULT_HEIGHT, Gravity.BOTTOM | Gravity.RIGHT)',
             'LayoutHelper.createFrame(DEFAULT_HEIGHT, DEFAULT_HEIGHT, Gravity.RIGHT | Gravity.BOTTOM)',
             'LayoutHelper.createFrame(100, DEFAULT_HEIGHT, Gravity.RIGHT | Gravity.BOTTOM)'):
    assert dims in composer, dims
assert 'addView(state.sc,new LayoutParams(AndroidUtilities.dp(100),AndroidUtilities.dp(DEFAULT_HEIGHT)' in fixture
assert 'state.sc.addView(state.avc,new LayoutParams(AndroidUtilities.dp(DEFAULT_HEIGHT),AndroidUtilities.dp(DEFAULT_HEIGHT)' in fixture
assert 'state.sc.addView(sendButton,new LayoutParams(AndroidUtilities.dp(100),AndroidUtilities.dp(DEFAULT_HEIGHT)' in fixture
assert 'state.sc.setClipToPadding(false)' in fixture
assert 'android:exported="false"' in COMPONENTS
assert f"Android {SUITE} checks passed" in fixture
assert "PERSISTENT_REDRAW_LOOP_OBSERVED" in fixture and "NO_PERSISTENT_LOOP_OBSERVED" in fixture
assert 'INCONCLUSIVE_WINDOW_OR_FOCUS' in fixture and 'onWindowFocusChanged(boolean focused)' in fixture
for forbidden in ("MediaController", "MessagesController", "ApplicationLoader", "UserConfig",
                  "ConnectionsManager", "postOnAnimation", "Choreographer", "ValueAnimator"):
    assert forbidden not in fixture, forbidden
""", str(tmp_path)], cwd=tests, env=env, check=True, timeout=30)
