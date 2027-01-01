"""Avatar outline packing, reset, drawing branches and isolated draft changes."""
from pathlib import Path
import shutil
import subprocess
import xml.etree.ElementTree as ET

import pytest

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"
JAVA = MAIN / "java/app/exteraless/settingslist"


def test_frame_preference_and_drawing(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    stubs = {
        "android/content/Context.java": "package android.content; public class Context {}",
        "org/telegram/messenger/ImageReceiver.java": "package org.telegram.messenger; public class ImageReceiver {}",
        "org/telegram/ui/Components/BackupImageView.java": """
package org.telegram.ui.Components;
import android.content.Context;
import android.graphics.Canvas;
import org.telegram.messenger.ImageReceiver;
public class BackupImageView {
    public Object animatedEmojiDrawable;
    public int width=240,height=240;
    private final ImageReceiver receiver=new ImageReceiver();
    public BackupImageView(Context c){}
    public int getWidth(){return width;} public int getHeight(){return height;}
    public ImageReceiver getImageReceiver(){return receiver;}
    public void invalidate(){} public void postInvalidateOnAnimation(){}
    public boolean isAttachedToWindow(){return true;}
    public void setRoundRadius(int radius){}
    protected void onImageReceiverContentChanged(ImageReceiver receiver){}
    public void onNewImageSet(){}
    protected void onAttachedToWindow(){} protected void onDetachedFromWindow(){}
    protected void onDraw(Canvas canvas){}
    public void draw(Canvas canvas){onDraw(canvas);}
}
""",
        "app/exteraless/settingslist/ProfileAvatarShape.java": """
package app.exteraless.settingslist;
import android.graphics.Path;
public class ProfileAvatarShape {
    public static float lastCollapse;
    public static int lastShape;
    public static class Morph {
        private int shape, revision;
        public Morph(int shape,Runnable invalidate){this.shape=shape;}
        public boolean select(int shape){this.shape=shape;revision++;return true;}
        public int update(){return revision;}
        public void write(Path path,float x,float y,float width,float height,float expand,float collapse){
            lastShape=shape;lastCollapse=collapse;
        }
    }
}
""",
        "app/exteraless/settingslist/AvatarPhotoCropValues.java": """
package app.exteraless.settingslist;
public class AvatarPhotoCropValues {}
""",
        "app/exteraless/settingslist/AvatarPhotoCrop.java": """
package app.exteraless.settingslist;
import android.graphics.Canvas;
import org.telegram.messenger.ImageReceiver;
public class AvatarPhotoCrop {
    public static float lastStrength;
    public static AvatarPhotoCropValues read(){return new AvatarPhotoCropValues();}
    public static boolean canCrop(ImageReceiver receiver){return true;}
    public static int apply(Canvas canvas,AvatarPhotoCropValues crop,int x,int y,int w,int h,float strength){
        lastStrength=strength;return canvas.save();
    }
}
""",
        "android/graphics/Matrix.java": """
package android.graphics;
public class Matrix {
    public float scale,x,y;
    public void setScale(float sx,float sy){scale=sx;x=y=0;}
    public boolean postTranslate(float dx,float dy){x=dx;y=dy;return true;}
}
""",
        "android/graphics/Shader.java": """
package android.graphics;
public class Shader { public enum TileMode { CLAMP }
    public float scale, x, y;
    public void setLocalMatrix(Matrix m){scale=m.scale;x=m.x;y=m.y;}
}
""",
        "android/graphics/RadialGradient.java": """
package android.graphics;
public class RadialGradient extends Shader {
    public final float radius;
    public final int[] colors;
    public final float[] stops;
    public RadialGradient(float x,float y,float radius,int[] colors,float[] stops,TileMode tile){
        this.radius=radius;this.colors=colors;this.stops=stops;
    }
}
""",
        "android/graphics/Path.java": """
package android.graphics;
public class Path { public void rewind() {} }
""",
        "android/graphics/Paint.java": """
package android.graphics;
public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1;
    public enum Style { STROKE }
    public enum Join { MITER, ROUND }
    public int color, alpha;
    public Shader shader;
    public void setShader(Shader value) { shader = value; }
    public float width;
    public Join join;
    public Paint(int flags) {}
    public void setColor(int value) { color = value; }
    public void setAlpha(int value) { alpha = value; }
    public void setStyle(Style value) {}
    public void setStrokeJoin(Join value) { join = value; }
    public void setStrokeWidth(float value) { width = value; }
    public boolean getFillPath(Path path, Path out) { return path != out; }
}
""",
        "android/graphics/Region.java": """
package android.graphics;
public class Region { public enum Op { DIFFERENCE } }
""",
        "android/graphics/Canvas.java": """
package android.graphics;
public class Canvas {
    public int draws, clips, saves, color, alpha;
    public float firstWidth, lastWidth;
    public Paint.Join lastJoin;
    public RadialGradient lastGradient;
    public int save() { return ++saves; }
    public void restoreToCount(int count) { if (count != saves--) throw new AssertionError("restore"); }
    public boolean clipOutPath(Path path) { clips++; return true; }
    public boolean clipPath(Path path) { return true; }
    public boolean clipPath(Path path, Region.Op op) {
        if (op != Region.Op.DIFFERENCE) throw new AssertionError("clip");
        clips++; return true;
    }
    public void drawPath(Path path, Paint paint) {
        if (++draws == 1) firstWidth = paint.width;
        lastWidth = paint.width;
        color = paint.color;
        alpha = paint.alpha;
        lastJoin = paint.join;
        if(paint.shader instanceof RadialGradient) lastGradient = (RadialGradient) paint.shader;
    }
}
""",
        "android/os/Build.java": """
package android.os;
public class Build {
    public static class VERSION { public static int SDK_INT = 37; }
    public static class VERSION_CODES { public static final int O = 26; }
}
""",
        "app/exteraless/features/BuiltInFeatures.java": """
package app.exteraless.features;
public class BuiltInFeatures {
    public static Object value;
    public static int writes;
    public static String key;
    public static int integer(String name, int sample) { return value == null ? sample : (Integer) value; }
    public static void setInt(String name, int state) { key = name; value = state; writes++; }
}
""",
        "org/telegram/messenger/AndroidUtilities.java": """
package org.telegram.messenger;
public class AndroidUtilities { public static int dp(float d) { return Math.round(d * 2); } }
""",
        "AvatarFrameStyleHarness.java": """
package app.exteraless.settingslist;
import android.graphics.*;
import android.os.Build;
import app.exteraless.features.BuiltInFeatures;
import static app.exteraless.settingslist.AvatarFrameValues.*;

public class AvatarFrameStyleHarness {
    static void expect(boolean v, String message) { if (!v) throw new AssertionError(message); }

    public static void main(String[] args) {
        expect(DEFAULT == 167772160 && mode(DEFAULT) == SINGLE && halfDp(DEFAULT) == 5
                && color(DEFAULT, 0xff968297) == 0xffffffff, "exact legacy default");
        for (int m : new int[]{SINGLE, DOUBLE, NONE}) {
            for (int h = MIN_HALF_DP; h <= MAX_HALF_DP; h++) {
                for (int s : new int[]{STANDARD, THEME, customColor(0), customColor(0xbbff00ee), customColor(-1)}) {
                    int value = of(m, h, s);
                    expect(validPreference(value) && mode(value) == m && halfDp(value) == h && colorSpec(value) == s,
                            "round-trip all width/mode combinations and color flag boundaries");
                }
            }
        }
        int draft = of(SINGLE, MAX_HALF_DP, customColor(0x00123456));
        expect(color(draft, 0) == 0xff123456, "custom alpha not persisted");
        expect(color(withColorSpec(draft, THEME), 0x00876543) == 0xff876543, "live theme color");
        for (int malformed : new int[]{-1, 0, DEFAULT | 2, DEFAULT | 0xffffff,
                                      1 << 25, 11 << 25, DEFAULT | 3 << 29}) {
            expect(!validPreference(malformed) && resolve(malformed) == DEFAULT, "reject malformed");
        }
        expect(of(4, 5, THEME) == DEFAULT && of(SINGLE, 5, 1 << 29) == DEFAULT, "reject aliased fields");
        expect(AvatarFrameStyle.current() == DEFAULT, "no migration write on read");
        BuiltInFeatures.value = "bad prefs type";
        expect(AvatarFrameStyle.current() == DEFAULT, "wrong pref type is safe");
        expect(!AvatarFrameStyle.apply(-1) && BuiltInFeatures.writes == 0, "invalid state cannot be saved");
        expect(AvatarFrameStyle.apply(draft) && BuiltInFeatures.writes == 1
                   && KEY.equals(BuiltInFeatures.key) && AvatarFrameStyle.current() == draft, "one atomic apply");
        expect(!AvatarFrameStyle.apply(draft) && BuiltInFeatures.writes == 1, "same-value apply is a no-op");
        expect(AvatarFrameStyle.apply(DEFAULT) && AvatarFrameStyle.current() == DEFAULT, "reset round-trip");

        Path contour = new Path();
        Canvas legacy = new Canvas();
        AvatarFrameStyle.draw(legacy, contour, 100, 100, .75f, 0xffff0099);
        expect(legacy.draws == 1 && legacy.clips == 0 && legacy.firstWidth == 10f
                && legacy.alpha == 191 && legacy.color == -1 && legacy.lastJoin == Paint.Join.MITER,
                "same stroke width, alpha, color and join as before");
        for (int sdk : new int[]{25, 26, 37}) {
            Build.VERSION.SDK_INT = sdk;
            Canvas canvas = new Canvas();
            AvatarFrameStyle.draw(canvas, contour, 70, 72, 1, 0, withMode(draft, DOUBLE));
            expect(canvas.draws == 2 && canvas.clips == 1 && canvas.saves == 0
                    && canvas.firstWidth == 20 && canvas.lastWidth < 10 && canvas.color == 0xff123456,
                    "double uses two strips of same contour with a balanced inward gap clip");
        }
        // A 240px measured Settings avatar (120dp) vs Profile's 200px
        // source (100dp) scaled 1.2 by its parent. Match the actual stroke,
        // both strips of double and configured theme/custom/none.
        ProfileShapeAvatarView settings = new ProfileShapeAvatarView(new android.content.Context(), 5, 0xffcda175);
        settings.useMeasuredProfileFrame();
        for (int wm : new int[]{MIN_HALF_DP,5,MAX_HALF_DP}) for(int m : new int[]{SINGLE,DOUBLE,NONE})
            for(int spec : new int[]{STANDARD,THEME,customColor(0x00123456)}) {
                int val=of(m,wm,spec);
                settings.setDraftAppearance(5,val,new AvatarPhotoCropValues());
                Canvas canonical=new Canvas(), measured=new Canvas();
                AvatarFrameStyle.draw(canonical,contour,200,200,1f,0xffcda175,val);
                settings.draw(measured);
                expect(canonical.draws==measured.draws,"same visible frame mode");
                if(canonical.draws>0) {
                    expect(Math.abs(measured.firstWidth-canonical.firstWidth*1.2f)<.001f
                           && Math.abs(measured.lastWidth-canonical.lastWidth*1.2f)<.001f
                           && measured.color==canonical.color && measured.alpha==canonical.alpha
                           && measured.lastGradient==null,"same normalized outline incl both double strips and actual color");
                }
            }
        settings.setDraftAppearance(6,DEFAULT,new AvatarPhotoCropValues());
        settings.setProfileCollapseProgress(.5f);
        Canvas collapsing=new Canvas();settings.draw(collapsing);
        expect(ProfileAvatarShape.lastShape==6 && ProfileAvatarShape.lastCollapse==.5f
               && collapsing.alpha==128 && AvatarPhotoCrop.lastStrength==.5f,
               "profile-equivalent morph, frame/crop fade");
        settings.setProfileCollapseProgress(1f);
        Canvas fullyCollapsed=new Canvas();settings.draw(fullyCollapsed);
        expect(fullyCollapsed.draws==0,"frame hidden once fully collapsed");
        settings.setProfileCollapseProgress(0f);
        Canvas restored=new Canvas();settings.draw(restored);
        expect(restored.draws==1&&restored.alpha==255&&restored.firstWidth==12f
                && ProfileAvatarShape.lastCollapse==0f,"frame returns on reverse scroll");
        ProfileShapeAvatarView preview = new ProfileShapeAvatarView(new android.content.Context(), 5, 0xffcda175);
        preview.setDraftAppearance(5,DEFAULT,new AvatarPhotoCropValues());
        preview.setProfileCollapseProgress(.8f);
        Canvas chooser=new Canvas();preview.draw(chooser);
        expect(chooser.firstWidth==10f && chooser.alpha==255 && ProfileAvatarShape.lastCollapse==0f,
               "chooser/Studio preview metrics stay unchanged");
        Canvas tint = new Canvas();
        AvatarFrameStyle.draw(tint, contour, 100, 100, 1f, 0, draft, 0xfff0a000, .5f);
        expect(tint.draws == 1 && tint.color == 0xff816a2b && tint.firstWidth == 20,
                "temporary bubble tint blends into configured custom frame");
        AvatarFrameStyle.draw(tint, contour, 100, 100, 1f, 0, draft, 0xfff0a000, Float.NaN);
        expect(tint.color == 0xff123456 && AvatarFrameStyle.current() == DEFAULT,
                "tint disappears without changing persisted studio frame");
        AvatarFrameStyle.draw(tint, contour, 100, 100, 1f, 0, withMode(draft, NONE), -1, 1f);
        expect(tint.draws == 2, "frame off remains off under pulse");
        AvatarFrameStyle.Lighting lights = new AvatarFrameStyle.Lighting();
        lights.beginUpdate();
        lights.add(1.2f,.5f,.2f,.5f,0xfffd00ab,1f);
        expect(lights.finishUpdate(), "new light invalidates avatar");
        lights.beginUpdate();
        lights.add(1.2f,.5f,.2f,.5f,0xfffd00ab,1f);
        expect(!lights.finishUpdate(), "unchanged lights do not cause infinite redraw");
        Canvas spatial = new Canvas();
        AvatarFrameStyle.draw(spatial, contour, 100, 100, 1f, 0, draft, lights);
        expect(spatial.draws == 2 && spatial.lastGradient != null
                && Math.abs(spatial.lastGradient.x-120)<.001f && spatial.lastGradient.y==50
                && spatial.lastGradient.scale==50 && spatial.lastGradient.stops[1]==.4f
                && (spatial.lastGradient.colors[3]>>>24)==0,
                "local light fades to transparent outside bubble radius/reach; base frame remains");
        expect(lights.clear() && !lights.hasLights(), "clear light without preference reset");
        Canvas cleared = new Canvas();
        AvatarFrameStyle.draw(cleared, contour, 100, 100, 1f, 0, draft, lights);
        expect(cleared.draws==1 && cleared.color==0xff123456 && cleared.lastGradient==null, "base frame after moving away");
        Canvas blank = new Canvas();
        AvatarFrameStyle.draw(blank, contour, 100, 100, 1f, 0, withMode(draft, NONE));
        AvatarFrameStyle.draw(blank, contour, 100, 100, Float.NaN, 0, draft);
        AvatarFrameStyle.draw(blank, contour, 0, 100, 1f, 0, draft);
        expect(blank.draws == 0 && blank.clips == 0, "omit none, hidden, and empty contours");
    }
}
""",
    }
    inputs = []
    for name, content in stubs.items():
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
        inputs.append(str(path))
    subprocess.run([javac, "-d", str(tmp_path), str(JAVA / "AvatarFrameValues.java"),
                    str(JAVA / "AvatarFrameStyle.java"), str(JAVA / "ProfileShapeAvatarView.java"), *inputs], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path),
                    "app.exteraless.settingslist.AvatarFrameStyleHarness"], check=True, timeout=30)


def test_picker_keeps_draft_until_apply_and_has_localized_labels():
    source = (JAVA / "AvatarFramePicker.java").read_text()
    assert ".setNegativeButton(getString(R.string.Cancel), null)" in source
    assert source.count("AvatarFrameStyle.apply(") == 1
    assert source.index(".setPositiveButton(") < source.index("AvatarFrameStyle.apply(") < source.index(".create();")
    assert "draft = AvatarFrameValues.DEFAULT;" in source
    assert "ImageLocation.getForUserOrChat(account, user" in source
    assert source.index("setCurrentAccount(account)") < source.index("preview.setImage(")
    assert "PublicProfileDesign own = app.exteraless.premium.ProfileDesignSync.own(account)" in source
    assert "AvatarPhotoCropValues photoCrop = AvatarPhotoCropValues.decode(own.crop())" in source
    assert "AvatarPhotoCrop.apply(canvas, photoCrop" in source
    available = []
    for locale in ("values", "values-ru-rRU"):
        resources = ET.parse(MAIN / "res" / locale / "profile_avatar_frame.xml")
        available.append({element.attrib["name"] for element in resources.getroot()})
    assert available[0] == available[1]
    assert all(f"R.string.{name}" in source for name in available[0])

def test_live_settings_header_uses_profile_frame_scale_and_effective_studio_values():
    settings = (JAVA / "ExpressiveSettings.java").read_text()
    profile = (MAIN / "java/org/telegram/ui/ProfileActivity.java").read_text()
    assert "avatarView.useMeasuredProfileFrame()" in settings
    assert "avatarView.setProfileCollapseProgress(identity)" in settings
    assert "avatarView.setDraftAppearance(own.shape(), own.frame(), AvatarPhotoCropValues.decode(own.crop()))" in settings
    assert "ProfileDesignSync.ownSnapshot(profileOwner)" in settings
    assert "avatarView.setFrameThemeAccent(colors.get(Theme.key_featuredStickers_addButton))" in settings
    assert "Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider), effectiveStudioFrame()" in profile
    assert "ownSnapshot(userId)" in profile
    assert "profileAvatarSize(listView.getMeasuredWidth()) / dp(100)" in profile
