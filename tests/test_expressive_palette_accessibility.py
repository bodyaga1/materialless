"""Palette math from production with JVM colour primitives (no Android layout claim)."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/settingslist/ExpressiveStyle.java"


@pytest.mark.skipif(not shutil.which("java"), reason="Java source launcher required")
def test_generated_palette_text_roles_meet_contrast(tmp_path):
    source = SOURCE.read_text()
    # Execute the actual constructor and its pure colour helpers, including any
    # future helpers inserted between the constructor and drawable factories.
    end = java_block(source, "public static int ink(")
    palette = source[source.index("    ExpressiveStyle(int background, int accent)"):source.index(end) + len(end)]
    palette += "\n" + "\n".join(line for line in source.splitlines() if
                                "int[] SETTINGS_HUES" in line or "int[] settingsAccentColors" in line)
    palette += "\n" + java_block(source, "public int settingsAccent(")
    palette += "\n" + java_block(source, "public int settingsCardSurface(")
    preference = (SOURCE.parent / "ExpressivePreference.java").read_text()
    update = java_block(preference, "public void updateColors()")
    assert "int fill = colors.settingsCardSurface(accent)" in update
    assert "int secondary = colors.secondaryOn(fill)" in update
    assert "detail.setTextColor(secondary)" in update and "arrow.setColorFilter(secondary)" in update
    probe = tmp_path / "PaletteProbe.java"
    probe.write_text("""
class PaletteProbe {
    static class Color {
        static final int BLACK = 0xff000000, WHITE = 0xffffffff;
        static int rgb(int r, int g, int b) {
            return 0xff000000 | r << 16 | g << 8 | b;
        }
    }
    static class ColorUtils {
        static int hslConversions;
        static int channel(int c, int shift) { return (c >>> shift) & 255; }
        static double linear(int c) {
            double n = c / 255.0;
            return n <= .04045 ? n / 12.92 : Math.pow((n + .055) / 1.055, 2.4);
        }
        static double calculateLuminance(int c) {
            return .2126 * linear(channel(c, 16)) + .7152 * linear(channel(c, 8)) + .0722 * linear(channel(c, 0));
        }
        static double calculateContrast(int f, int b) {
            if ((b >>> 24) != 255) throw new AssertionError("translucent background");
            if ((f >>> 24) != 255) f = blendARGB(b, f | 0xff000000, (f >>> 24) / 255f);
            double a = calculateLuminance(f) + .05, z = calculateLuminance(b) + .05;
            return Math.max(a, z) / Math.min(a, z);
        }
        // AndroidX blendARGB truncates the interpolated channel values.
        static int blendARGB(int a, int b, float t) {
            int result = 0;
            for (int shift = 0; shift <= 24; shift += 8)
                result |= (int)(channel(a, shift) * (1f - t) + channel(b, shift) * t) << shift;
            return result;
        }
        static void colorToHSL(int c, float[] out) {
            float r = channel(c, 16) / 255f, g = channel(c, 8) / 255f, b = channel(c, 0) / 255f;
            float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
            float l = (max + min) / 2f, h = 0, s = 0;
            if (d != 0) {
                if (max == r) h = ((g - b) / d) % 6f;
                else if (max == g) h = (b - r) / d + 2f;
                else h = (r - g) / d + 4f;
                h = (h * 60f + 360f) % 360f;
                s = d / (1f - Math.abs(2f * l - 1f));
            }
            out[0] = h; out[1] = Math.max(0, Math.min(1, s)); out[2] = l;
        }
        static int HSLToColor(float[] hsl) {
            hslConversions++;
            float h = hsl[0], s = hsl[1], l = hsl[2];
            float c = (1f - Math.abs(2f * l - 1f)) * s, m = l - .5f * c;
            float x = c * (1f - Math.abs((h / 60f % 2f) - 1f));
            float[] rgb = switch ((int)(h / 60f)) {
                case 0 -> new float[]{c, x, 0};
                case 1 -> new float[]{x, c, 0};
                case 2 -> new float[]{0, c, x};
                case 3 -> new float[]{0, x, c};
                case 4 -> new float[]{x, 0, c};
                default -> new float[]{c, 0, x};
            };
            return Color.rgb(Math.round((rgb[0] + m) * 255f), Math.round((rgb[1] + m) * 255f),
                             Math.round((rgb[2] + m) * 255f));
        }
    }
    static class ExpressiveStyle {
        final int canvas, surface, hero, primary, text, secondary, outline;
        final boolean dark;
        private final float[] seed = new float[3];
        PALETTE
    }
    static double primaryWorst(int primary, ExpressiveStyle p) {
        double worst = Double.POSITIVE_INFINITY;
        for (int background : new int[]{p.canvas, p.surface, p.hero,
                ColorUtils.blendARGB(p.surface, primary, .09f) | 0xff000000})
            worst = Math.min(worst, ColorUtils.calculateContrast(primary, background));
        return worst;
    }
    static double secondaryWorst(int secondary, ExpressiveStyle p, int primary) {
        double worst = Double.POSITIVE_INFINITY;
        for (int background : new int[]{p.canvas, p.surface, p.hero,
                ColorUtils.blendARGB(p.surface, primary, .09f) | 0xff000000})
            worst = Math.min(worst, ColorUtils.calculateContrast(secondary, background));
        return worst;
    }
    public static void main(String[] args) {
        int cases = 0, unchanged = 0;
        double minPrimary = Double.POSITIVE_INFINITY, minSecondary = Double.POSITIVE_INFINITY, minSettings = Double.POSITIVE_INFINITY;
        // White, black, near light/dark threshold and saturated custom canvas.
        int[] backgrounds = {0xffffffff,0xff121212,0xff9f9f9f,0xffa0a0a0,0xffefcf80,0xff234744,0xffeef3ff,0xff150f21};
        for (int bg : backgrounds) {
            for (int h = 0; h < 360; h += 2) {
                for (float saturation : new float[]{0, .04f, .34f, .5f, .69f, 1}) {
                    int accent = ColorUtils.HSLToColor(new float[]{h, saturation, .5f});
                    ExpressiveStyle p = new ExpressiveStyle(bg, accent);
                    int oldPrimary = p.tone(0, p.dark ? .754f : .367f, 1f);
                    int oldSecondary = ColorUtils.blendARGB(p.text, p.surface, p.dark ? .27f : .24f) | 0xff000000;
                    if ((p.canvas >>> 24) != 255 || (p.primary >>> 24) != 255 || (p.secondary >>> 24) != 255)
                        throw new AssertionError("palette roles must be opaque");
                    double primaryRatio = primaryWorst(p.primary, p);
                    double secondaryRatio = secondaryWorst(p.secondary, p, p.primary);
                    minPrimary = Math.min(minPrimary, primaryRatio);
                    minSecondary = Math.min(minSecondary, secondaryRatio);
                    if (primaryRatio < 4.5 || secondaryRatio < 4.5)
                        throw new AssertionError(String.format("bg=%08x accent=%08x primary=%08x %.3f secondary=%08x %.3f",
                            bg, accent, p.primary, primaryRatio, p.secondary, secondaryRatio));
                    // Every group hue in the actual settings menu.
                    for (int i = 0; i < ExpressiveStyle.SETTINGS_HUES.length; i++) {
                        int fill = p.settingsCardSurface(p.settingsAccent(i));
                        int muted = p.secondaryOn(fill);
                        double ratio = ColorUtils.calculateContrast(muted, fill);
                        minSettings = Math.min(minSettings, ratio);
                        if (ratio < 4.5 || ColorUtils.calculateContrast(p.text, fill) < 4.5)
                            throw new AssertionError("unreadable grouped settings row");
                        if (ColorUtils.calculateContrast(p.secondary, fill) >= 4.5 && muted != p.secondary)
                            throw new AssertionError("unnecessary settings text change");
                    }
                    // Primary already meeting every actual text background must not be changed.
                    if (primaryWorst(oldPrimary, p) >= 4.5) {
                        if (p.primary != oldPrimary) throw new AssertionError("unnecessary primary change");
                        unchanged++;
                    }
                    if (secondaryWorst(oldSecondary, p, p.primary) >= 4.5 && p.secondary != oldSecondary)
                        throw new AssertionError("unnecessary secondary change");
                    if (ColorUtils.calculateContrast(ExpressiveStyle.ink(p.primary), p.primary) < 4.5)
                        throw new AssertionError("filled primary action lost contrast");
                    cases++;
                }
            }
        }
        // A grouped RecyclerListView resolves the same finite hue set on every draw.
        ExpressiveStyle stable = new ExpressiveStyle(0xfff0f0f0, 0xffc88834);
        int[] seeds = {0, 1, 5, 11, 12, -1, 12345, Integer.MIN_VALUE, Integer.MAX_VALUE};
        int[] expected = new int[seeds.length];
        for (int i = 0; i < seeds.length; i++) {
            int seed = seeds[i];
            expected[i] = stable.pastel(ExpressiveStyle.SETTINGS_HUES[Math.floorMod(seed ^ (seed >>> 11), ExpressiveStyle.SETTINGS_HUES.length)]);
        }
        ColorUtils.hslConversions = 0;
        for (int frame = 0; frame < 1000; frame++)
            for (int i = 0; i < seeds.length; i++)
                if (stable.settingsAccent(seeds[i]) != expected[i]) throw new AssertionError("cached settings hue changed");
        System.out.println("9000 grouped-row hue lookups: " + ColorUtils.hslConversions + " HSL conversions");
        if (ColorUtils.hslConversions > 12) throw new AssertionError("unchanged palette repeatedly converts hues");
        System.out.printf("%d palettes, %d unchanged primaries, minimum primary %.3f secondary %.3f settings %.3f%n",
                          cases, unchanged, minPrimary, minSecondary, minSettings);
    }
}
""".replace("PALETTE", palette))
    subprocess.run(["java", str(probe)], check=True, timeout=30)
