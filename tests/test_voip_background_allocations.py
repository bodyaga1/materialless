"""Test reuse of the call screen's reveal scratch buffers on repeated layouts."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
PROVIDER = ROOT / 'TMessagesProj/src/main/java/org/telegram/ui/Components/voip/VoIPBackgroundProvider.java'

HARNESS = r"""
public final class VoipBackgroundAllocationsTest {
    private static final int REVEAL_SCALE_FACTOR = 4;
    private int totalWidth, totalHeight;
    private BitmapShaderTools revealShaderTools, revealDarkShaderTools;
    // SET_SIZE

    record Bitmap(int width, int height) {
        int getWidth() { return width; }
        int getHeight() { return height; }
    }

    static final class Paint {
        int alpha = 255;
        void setAlpha(int value) { alpha = value; }
    }

    static final class BitmapShaderTools {
        static int allocations;
        final Paint paint = new Paint();
        final Bitmap bitmap;
        BitmapShaderTools(int width, int height) {
            bitmap = new Bitmap(Math.max(1, width), Math.max(1, height));
            allocations++;
        }
        Bitmap getBitmap() { return bitmap; }
    }

    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        VoipBackgroundAllocationsTest view = new VoipBackgroundAllocationsTest();
        view.setTotalSize(1080, 2400);
        check(BitmapShaderTools.allocations == 2, "Create both buffers on the first layout");
        Bitmap light = view.revealShaderTools.getBitmap();
        Bitmap dark = view.revealDarkShaderTools.getBitmap();
        check(light.width() == 270 && light.height() == 600, "Downsample both dimensions");
        check(view.revealDarkShaderTools.paint.alpha == 180, "Preserve the dark reveal alpha");

        view.setTotalSize(1080, 2400);
        check(BitmapShaderTools.allocations == 2, "Same-size layouts must not reallocate buffers");
        view.setTotalSize(1083, 2402);
        check(view.revealShaderTools.getBitmap() == light && view.revealDarkShaderTools.getBitmap() == dark,
              "Reuse both buffers when the scaled dimensions are unchanged");
        check(view.totalWidth == 1083 && view.totalHeight == 2402, "Keep the latest logical dimensions");

        view.setTotalSize(2402, 1083);
        check(BitmapShaderTools.allocations == 4, "Rotation must replace both buffers");
        light = view.revealShaderTools.getBitmap();
        check(light.width() == 600 && light.height() == 270, "Use the rotated dimensions");
        check(view.revealDarkShaderTools.paint.alpha == 180, "Preserve dark alpha after rotation");

        view.setTotalSize(0, 0);
        view.setTotalSize(1, 1);
        check(BitmapShaderTools.allocations == 6, "Reuse the clamped 1 x 1 buffers");
    }
}
"""


@unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'JDK required')
class VoipBackgroundAllocationsTest(unittest.TestCase):
    def test_reuses_call_reveal_buffers_until_scaled_size_changes(self):
        method = java_block(PROVIDER.read_text(encoding='utf-8'), 'public void setTotalSize(')
        with tempfile.TemporaryDirectory() as work:
            java = Path(work) / 'VoipBackgroundAllocationsTest.java'
            java.write_text(HARNESS.replace('// SET_SIZE', method), encoding='utf-8')
            subprocess.run(['javac', '-encoding', 'UTF-8', '-d', work, str(java)], check=True)
            subprocess.run(['java', '-cp', work, 'VoipBackgroundAllocationsTest'], check=True)
