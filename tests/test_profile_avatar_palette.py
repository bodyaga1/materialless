"""Run the production avatar-palette controller with a controlled UI/worker queue."""
import os
from pathlib import Path
import shutil
import subprocess
import xml.etree.ElementTree as ET
import zipfile

import pytest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"


def test_palette_translations():
    for locale in ("values", "values-ru-rRU"):
        strings = ET.parse(ROOT / f"TMessagesProj/src/main/res/{locale}/profile_avatar_palette.xml")
        assert {entry.attrib["name"] for entry in strings.getroot() if entry.text} == {
            "ProfileAvatarColorsTitle", "ProfileAvatarColorsSummary",
        }


def test_palette_controller_and_contrast(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    aars = sorted(cache.glob("caches/modules-2/files-2.1/androidx.core/core/1.19.0/*/*.aar"))
    if not aars:
        pytest.skip("AndroidX Core Gradle cache required")
    core = tmp_path / "core.jar"
    with zipfile.ZipFile(aars[-1]) as aar:
        core.write_bytes(aar.read("classes.jar"))
    files = {
        "android/graphics/Color.java": """
package android.graphics;
public class Color {
    public static final int BLACK = 0xff000000, WHITE = 0xffffffff;
    public static int alpha(int c) { return c >>> 24; }
    public static int red(int c) { return (c >> 16) & 255; }
    public static int green(int c) { return (c >> 8) & 255; }
    public static int blue(int c) { return c & 255; }
    public static int argb(int a, int r, int g, int b) { return a << 24 | r << 16 | g << 8 | b; }
    public static int rgb(int r, int g, int b) { return argb(255, r, g, b); }
}
""",
        "android/graphics/Bitmap.java": """
package android.graphics;
public class Bitmap {
    public enum Config { HARDWARE, ARGB_8888 }
    public static int samples;
    public boolean recycled;
    final int color, size;
    public Bitmap(int color) { this(color, 320); }
    Bitmap(int color, int size) { this.color = color; this.size = size; }
    public static Bitmap createScaledBitmap(Bitmap image, int width, int height, boolean filter) {
        if (width > 24 || height > 24 || image.recycled) throw new AssertionError("unsafe sampling");
        samples++;
        return new Bitmap(image.color, width);
    }
    public boolean isRecycled() { return recycled; }
    public int getWidth() { return size; }
    public int getHeight() { return size; }
    public Config getConfig() { return Config.ARGB_8888; }
    public Bitmap copy(Config config, boolean mutable) { throw new AssertionError(); }
    public void getPixels(int[] p, int o, int stride, int x, int y, int w, int h) {
        java.util.Arrays.fill(p, color);
    }
    public void recycle() { recycled = true; }
}
""",
        "android/graphics/drawable/BitmapDrawable.java": """
package android.graphics.drawable;
import android.graphics.Bitmap;
public class BitmapDrawable {
    private final Bitmap bitmap;
    public BitmapDrawable(Bitmap bitmap) { this.bitmap = bitmap; }
    public Bitmap getBitmap() { return bitmap; }
}
""",
        "android/os/Build.java": """
package android.os;
public class Build { public static class VERSION { public static final int SDK_INT = 37; } }
""",
        "org/telegram/messenger/ImageReceiver.java": """
package org.telegram.messenger;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
public class ImageReceiver {
    public static int leases;
    public String image, media, loaded;
    public Bitmap bitmap;
    public boolean hasImageLoaded() { return bitmap != null; }
    public String getImageKey() { return image; }
    public String getMediaKey() { return media; }
    public BitmapHolder getDrawableSafe() { return new BitmapHolder(loaded, bitmap); }
    public static class BitmapHolder {
        final String key;
        public final BitmapDrawable drawable;
        BitmapHolder(String key, Bitmap bitmap) {
            leases++;
            this.key = key;
            drawable = new BitmapDrawable(bitmap);
        }
        public String getKey() { return key; }
        public void release() { leases--; }
    }
}
""",
        "org/telegram/messenger/AndroidUtilities.java": """
package org.telegram.messenger;
public class AndroidUtilities {
    public static final java.util.ArrayDeque<Runnable> ui = new java.util.ArrayDeque<>();
    public static void runOnUIThread(Runnable r) { ui.add(r); }
}
""",
        "org/telegram/messenger/Utilities.java": """
package org.telegram.messenger;
public class Utilities {
    public static final Queue themeQueue = new Queue();
    public static class Queue extends java.util.ArrayDeque<Runnable> {
        public boolean accept = true;
        public boolean postRunnable(Runnable r) { return accept && add(r); }
    }
}
""",
        "org/telegram/ui/ActionBar/Theme.java": """
package org.telegram.ui.ActionBar;
public class Theme {
    public interface ResourcesProvider {}
    public static final int key_windowBackgroundGray = 1;
    public static int getColor(int key, ResourcesProvider provider) { return 0xff000000; }
}
""",
        "app/exteraless/settingslist/ExpressiveStyle.java": """
package app.exteraless.settingslist;
import org.telegram.ui.ActionBar.Theme;
public class ExpressiveStyle {
    final int background, seed;
    ExpressiveStyle(Theme.ResourcesProvider provider) { this(0, 0); }
    ExpressiveStyle(int background, int seed) { this.background = background; this.seed = seed; }
}
""",
        "app/exteraless/settingslist/AvatarPaletteHarness.java": """
package app.exteraless.settingslist;
import java.util.ArrayList;
import java.util.Arrays;
import android.graphics.Bitmap;
import androidx.core.graphics.ColorUtils;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.ImageReceiver;

public class AvatarPaletteHarness {
    static final int RED = 0xfff03030, GREEN = 0xff4aab48, BLUE = 0xff308af0;
    static void expect(boolean b, String reason) { if (!b) throw new AssertionError(reason); }
    static float hue(int color) {
        float[] hsl = new float[3]; ColorUtils.colorToHSL(color, hsl); return hsl[0];
    }
    static void load(ImageReceiver receiver, String key, int color) {
        receiver.image = receiver.loaded = key;
        receiver.bitmap = new Bitmap(color);
    }
    static void drain() {
        while (!Utilities.themeQueue.isEmpty()) Utilities.themeQueue.remove().run();
        while (!AndroidUtilities.ui.isEmpty()) AndroidUtilities.ui.remove().run();
    }
    public static void main(String[] args) {
        int[] pixels = new int[100];
        Arrays.fill(pixels, 0xffaaaaaa);
        pixels[0] = RED;
        pixels[1] = 0x00ff0000;
        expect(AvatarPalette.selectSeed(pixels) == 0, "neutral photos or tiny saturated spots preserve theme");
        Arrays.fill(pixels, 35, 100, BLUE);
        float h = hue(AvatarPalette.selectSeed(pixels));
        expect(h > 200 && h < 230, "dominant color keeps its hue through tonal theme conversion");
        Arrays.fill(pixels, RED);
        Arrays.fill(pixels, 20, 54, 0xffe6272b);
        h = hue(AvatarPalette.selectSeed(pixels));
        expect(h < 10 || h > 350, "red correctly averages across hue wraparound");
        for (int surface : new int[]{RED, GREEN, BLUE, 0xffc7cfdf, 0xff13151e}) {
            for (int foreground : new int[]{0xff111112, 0xffeeeeff, 0xff777777, 0xff7c7970}) {
                int output = AvatarPalette.contrastSurface(surface, foreground);
                expect(ColorUtils.calculateContrast(foreground, output) >= 4.5, "all card surfaces retain readable ink");
                if (ColorUtils.calculateContrast(foreground, surface) >= 4.5) {
                    expect(output == surface, "do not change already accessible surfaces");
                }
            }
        }
        expect(AvatarPalette.style(null, 0).seed == 0 && AvatarPalette.style(null, BLUE).seed == BLUE,
               "default and custom styles passed unchanged");

        ImageReceiver avatar = new ImageReceiver();
        ArrayList<Integer> events = new ArrayList<>();
        AvatarPalette palette = new AvatarPalette(events::add);
        load(avatar, "first", RED);
        avatar.loaded = "thumbnail";
        palette.update(avatar, true);
        expect(Utilities.themeQueue.isEmpty(), "never tint from a placeholder/thumbnail");
        avatar.loaded = "first";
        Bitmap first = avatar.bitmap;
        palette.update(avatar, true);
        palette.update(avatar, true);
        expect(Utilities.themeQueue.size() == 1 && Bitmap.samples == 0 && ImageReceiver.leases == 1,
                "one bounded decode per image, never on UI thread");
        Utilities.themeQueue.remove().run();
        expect(events.isEmpty(), "result not applied on worker");
        load(avatar, "second", BLUE);
        palette.update(avatar, true);
        AndroidUtilities.ui.remove().run();
        expect(events.isEmpty() && !first.recycled, "stale results never apply and source bitmap is not recycled");
        drain();
        expect(events.size() == 1 && hue(events.get(0)) > 200 && ImageReceiver.leases == 0,
                "replacement applies its own hue and all bitmap holds are returned");
        palette.update(avatar, true);
        expect(Utilities.themeQueue.isEmpty(), "completed palette is cached for the visible image");
        // A temporary trip into account editing must not flash the theme accent.
        int originalSeed = palette.seed();
        palette.suspend();
        expect(palette.seed() == originalSeed && events.size() == 1, "same photo survives detach");
        palette.update(avatar, true);
        expect(palette.seed() == originalSeed && events.size() == 1, "no intermediate fallback");
        drain();
        expect(events.size() == 1, "same image remains the same color");
        palette.suspend();
        palette.update(avatar, false);
        expect(events.size() == 2 && events.get(1) == 0, "turning off restores the theme immediately");

        load(avatar, "discarded", GREEN);
        palette.update(avatar, true);
        palette.clear();
        int previous = Bitmap.samples;
        drain();
        expect(Bitmap.samples == previous && events.size() == 2 && ImageReceiver.leases == 0,
                "detach cancels queued work before sampling and releases bitmap");
        load(avatar, "detached-after-processing", GREEN);
        palette.update(avatar, true);
        Utilities.themeQueue.remove().run();
        palette.clear();
        drain();
        expect(events.size() == 2 && ImageReceiver.leases == 0,
                "detach also invalidates a finished but not-yet-delivered result");
        load(avatar, "queue-rejection", GREEN);
        Utilities.themeQueue.accept = false;
        palette.update(avatar, true);
        expect(ImageReceiver.leases == 0, "queue rejection releases the hold immediately");
        Utilities.themeQueue.accept = true;
        palette.update(avatar, true);
        drain();
        expect(events.size() == 3 && hue(events.get(2)) > 100 && hue(events.get(2)) < 140,
                "retry after queue rejection applies correctly");
        palette.suspend();
        load(avatar, "different-photo", RED);
        palette.update(avatar, true);
        expect(palette.seed() == 0 && events.size() == 4, "changed photo cannot reuse stale seed");
        drain();
        expect(events.size() == 5 && hue(events.get(4)) < 10, "new photo gets its own color");
        palette.suspend();
        palette.clear();
        expect(events.size() == 6 && palette.seed() == 0, "identity change clears retained palette");

    }
}
""",
    }
    source_paths = []
    for name, content in files.items():
        source = tmp_path / name
        source.parent.mkdir(parents=True, exist_ok=True)
        source.write_text(content, encoding="utf-8")
        source_paths.append(source)
    subprocess.run([javac, "-cp", core, "-d", tmp_path, *source_paths,
                    JAVA / "app/exteraless/settingslist/AvatarPalette.java"], check=True)
    subprocess.run([java, "-cp", f"{tmp_path}{os.pathsep}{core}",
                    "app.exteraless.settingslist.AvatarPaletteHarness"], check=True)
