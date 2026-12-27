"""Exercise the nearest-slot logic used by both avatar drag entry points."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

SOURCE = (Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless'
          / 'settingslist/AvatarPositionDrag.java')


def test_nearest_avatar_slot_and_midpoint_stability(tmp_path):
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    method = java_block(SOURCE.read_text(), 'static int nearestPosition(')
    flash = tmp_path / 'AvatarDragProbe.java'
    flash.write_text('public class AvatarDragProbe {\n' + method + '''
        static void check(int expected, int actual) {
            if (expected != actual) throw new AssertionError(expected + " != " + actual);
        }
        public static void main(String[] args) {
            // Fixed left/right positions are physical, even with asymmetric actual header padding.
            float[] anchors = {62f, 160f, 247f};
            check(0, nearestPosition(-200f, anchors, 1));
            check(0, nearestPosition(110.99f, anchors, 2));
            check(1, nearestPosition(111.01f, anchors, 0));
            check(1, nearestPosition(203.49f, anchors, 2));
            check(2, nearestPosition(203.51f, anchors, 0));
            check(2, nearestPosition(600f, anchors, 1));
            // Neither side of a midpoint steals focus until the pointer crosses it.
            check(0, nearestPosition(111f, anchors, 0));
            check(1, nearestPosition(111f, anchors, 1));
            check(1, nearestPosition(203.5f, anchors, 1));
            check(2, nearestPosition(203.5f, anchors, 2));
        }
    }
''')
    subprocess.run([javac, '-d', str(tmp_path), str(flash)], check=True, timeout=30)
    subprocess.run([java, '-cp', str(tmp_path), 'AvatarDragProbe'], check=True, timeout=30)
