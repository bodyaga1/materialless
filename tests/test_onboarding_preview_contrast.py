"""Exercise the production preview palette against Android's float alpha rounding."""
from pathlib import Path
import shutil
import subprocess
import pytest

ROOT = Path(__file__).resolve().parents[1]


def test_preview_contrast_backgrounds_remain_opaque(tmp_path):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    source = (ROOT / 'TMessagesProj/src/main/java/app/exteraless/onboarding/OnboardingPersonalization.java').read_text()
    start = source.index('            neutral = sample.surface')
    end = source.index('            shifts[0]', start)
    palette = source[start:end]
    code = '''
public class PreviewPaletteTest {
    static class ColorUtils {
        static int blendARGB(int a, int b, float ratio) {
            float inverse = 1 - ratio;
            return ((int)((a >>> 24) * inverse + (b >>> 24) * ratio) << 24)
                | ((int)(((a >> 16) & 255) * inverse + ((b >> 16) & 255) * ratio) << 16)
                | ((int)(((a >> 8) & 255) * inverse + ((b >> 8) & 255) * ratio) << 8)
                | (int)((a & 255) * inverse + (b & 255) * ratio);
        }
        static double calculateContrast(int fg, int bg) {
            if ((bg >>> 24) != 255) throw new IllegalArgumentException("translucent background");
            return 5;
        }
    }
    static class ExpressiveStyle { static int ink(int bg) { return 0xffeeeeee; } }
    static class Colors { int primary; }
    static class Sample {
        final int surface, surfaceHigh, primary, onSurface, onSurfaceVariant, outlineVariant;
        Sample(int color, boolean dark) {
            surface = dark ? 0xff161616 : 0xfff8f8f8;
            surfaceHigh = dark ? 0xff242424 : 0xffeeeeee;
            primary = color; onSurface = dark ? 0xffffffff : 0xff000000;
            onSurfaceVariant = onSurface; outlineVariant = color;
        }
    }
    public static void main(String[] args) {
        for (boolean dark : new boolean[]{true, false}) {
            for (int color = 0; color < 256; color++) {
                Colors currentColors = new Colors();
                currentColors.primary = 0xff000000 | color * 65793;
                Sample sample = new Sample(currentColors.primary, dark);
                int neutral, panel, primary, ink, muted, divider;
                PALETTE
                if ((panel >>> 24) != 255 || (primary >>> 24) != 255) throw new AssertionError("opaque palette");
            }
        }
    }
}
'''.replace('PALETTE', palette)
    path = tmp_path / 'PreviewPaletteTest.java'
    path.write_text(code)
    subprocess.run(['javac', '-d', str(tmp_path), str(path)], check=True)
    subprocess.run(['java', '-ea', '-cp', str(tmp_path), 'PreviewPaletteTest'], check=True)
