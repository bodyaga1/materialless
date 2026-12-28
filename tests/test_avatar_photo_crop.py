"""Run the production crop math and draw wrapper without a device."""
import shutil
import subprocess
from pathlib import Path
from xml.etree import ElementTree

import pytest

MAIN = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main"
SOURCE = MAIN / "java/app/exteraless/settingslist"


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_crop_storage_focal_point_and_stationary_mask(tmp_path):
    stubs = {
        "android/graphics/Canvas.java": """
package android.graphics;
public class Canvas {
    public float x, y, zoom = 1, cx, cy;
    public int saves;
    public int save() { return ++saves; }
    public void translate(float x, float y) { this.x = x; this.y = y; }
    public void scale(float x, float y, float cx, float cy) {
        if (x != y) throw new AssertionError("Unequal scaling");
        zoom = x; this.cx = cx; this.cy = cy;
    }
    public void restoreToCount(int count) {
        if (count != saves) throw new AssertionError("Wrong restore level");
        saves--; x = y = cx = cy = 0; zoom = 1;
    }
}""",
        "android/graphics/drawable/Drawable.java": """
package android.graphics.drawable;
public class Drawable {}
""",
        "org/telegram/ui/Components/AvatarDrawable.java": """
package org.telegram.ui.Components;
public class AvatarDrawable extends android.graphics.drawable.Drawable {}
""",
        "org/telegram/messenger/ImageReceiver.java": """
package org.telegram.messenger;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
public class ImageReceiver {
    public Drawable image;
    public float x, y, zoom, cx, cy;
    public int draws;
    public Drawable getDrawable() { return image; }
    public float getImageX() { return 20; }
    public float getImageY() { return 30; }
    public float getImageWidth() { return 200; }
    public float getImageHeight() { return 100; }
    public void draw(Canvas canvas) {
        draws++; x = canvas.x; y = canvas.y; zoom = canvas.zoom; cx = canvas.cx; cy = canvas.cy;
    }
}""",
        "app/exteraless/features/BuiltInFeatures.java": """
package app.exteraless.features;
public class BuiltInFeatures {
    public static Object value;
    public static int integer(String key, int fallback) {
        if (!key.equals("profile_avatar_photo_crop")) throw new AssertionError(key);
        return value == null ? fallback : (Integer)value;
    }
    public static void setInt(String key, int a) {
        if (!key.equals("profile_avatar_photo_crop")) throw new AssertionError(key);
        value = a;
    }
}""",
        "CropHarness.java": """
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.AvatarPhotoCrop;
import app.exteraless.settingslist.AvatarPhotoCropValues;
import org.telegram.messenger.ImageReceiver;
import org.telegram.ui.Components.AvatarDrawable;

public class CropHarness {
    static void expect(boolean pass, String message) {
        if (!pass) throw new AssertionError(message);
    }

    static void close(float measured, float expected) {
        expect(Math.abs(measured - expected) < .001f, measured + " != " + expected);
    }

    public static void main(String[] args) {
        AvatarPhotoCropValues identity = AvatarPhotoCropValues.DEFAULT;
        expect(identity.encode() == 20200, "Stable default");
        expect(AvatarPhotoCropValues.MAX_PREFERENCE == 8120600, "Stable max");
        expect(AvatarPhotoCrop.read().equals(identity), "Missing preference is identity");
        BuiltInFeatures.value = "bad";
        expect(AvatarPhotoCrop.read().equals(identity), "Malformed preference is identity");
        BuiltInFeatures.value = Integer.MAX_VALUE;
        expect(AvatarPhotoCrop.read().equals(identity), "Out of range is identity");
        expect(!AvatarPhotoCropValues.validPreference(-1), "Negative packed value rejected");
        expect(AvatarPhotoCropValues.validPreference(8120600), "Largest packed value valid");

        for (int zoom : new int[]{100, 101, 175, 200, 300}) {
            for (int x : new int[]{-100, -23, 0, 25, 100}) {
                for (int y : new int[]{-100, -43, 0, 33, 100}) {
                    AvatarPhotoCropValues crop = new AvatarPhotoCropValues(zoom, x, y);
                    AvatarPhotoCrop.save(crop);
                    expect(crop.equals(AvatarPhotoCrop.read()), "Round trip");
                    for (float strength : new float[]{0, .15f, .8f, 1}) {
                        // Panning must never expose an unpainted strip, including during expansion.
                        expect(crop.scale(strength) * 100 - Math.abs(crop.shiftX(200, strength)) >= 99.999f,
                                "Horizontal mask coverage");
                        expect(crop.scale(strength) * 50 - Math.abs(crop.shiftY(100, strength)) >= 49.999f,
                                "Vertical mask coverage");
                    }
                }
            }
        }

        AvatarPhotoCropValues crop = new AvatarPhotoCropValues(200, 0, 0);
        AvatarPhotoCropValues dragged = crop.gesture(200, 100, 100, 35, 40, 60, 25);
        expect(dragged.equals(new AvatarPhotoCropValues(200, 50, -30)), "Drag follows focus");
        AvatarPhotoCropValues pinched = identity.gesture(200, 100, 100, 35, 40, 40, 40);
        expect(pinched.equals(new AvatarPhotoCropValues(200, 40, 20)), "Pinch preserves photo point");
        expect(dragged.gesture(100, 100, 100, 50, 50, 50, 50).equals(identity), "Unzoom resets pan");
        expect(crop.gesture(990, 100, 100, 0, 0, 1000, -1000)
                .equals(new AvatarPhotoCropValues(300, 100, -100)), "Gesture bounds");

        Canvas canvas = new Canvas();
        ImageReceiver receiver = new ImageReceiver();
        AvatarPhotoCrop.drawImage(canvas, receiver, dragged, 1);
        close(receiver.zoom, 1);
        receiver.image = new AvatarDrawable();
        AvatarPhotoCrop.drawImage(canvas, receiver, dragged, 1);
        close(receiver.zoom, 1);
        receiver.image = new Drawable();
        AvatarPhotoCrop.drawImage(canvas, receiver, dragged, .5f);
        close(receiver.zoom, 1.5f);
        close(receiver.x, 25);
        close(receiver.y, -7.5f);
        close(receiver.cx, 120);
        close(receiver.cy, 80);
        close(canvas.zoom, 1);
        close(canvas.x, 0);
        expect(canvas.saves == 0, "No leaked transform onto avatar decorations");
        AvatarPhotoCrop.drawImage(canvas, receiver, dragged, 0);
        close(receiver.zoom, 1);
        expect(receiver.draws == 4, "One draw per call");
    }
}
""",
    }
    for name, contents in stubs.items():
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(contents, encoding="utf-8")
    subprocess.run(["javac", "-d", str(tmp_path),
                    *(str(SOURCE / filename) for filename in ("AvatarPhotoCrop.java", "AvatarPhotoCropValues.java")),
                    *(str(tmp_path / filename) for filename in stubs)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "CropHarness"], check=True)


def test_crop_picker_resources_exist_in_en_and_ru():
    def read(locale):
        return {node.attrib["name"] for node in ElementTree.parse(
            MAIN / f"res/values{locale}/profile_avatar_crop.xml").getroot()}

    import re
    picker = (SOURCE / "AvatarPhotoCropPicker.java").read_text(encoding="utf-8")
    keys = set(re.findall(r"R\.string\.(AvatarPhotoCrop\w+)", picker))
    assert keys == read("") == read("-ru-rRU")
