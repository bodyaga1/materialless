"""Exercise the actual contour and morph code without an Android device."""
import re
import shutil
import subprocess
from pathlib import Path
from xml.etree import ElementTree

import pytest

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"
SHAPES = MAIN / "java/app/exteraless/settingslist"


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_avatar_shape_masks_and_morph(tmp_path):
    files = {
        "android/graphics/Path.java": """
package android.graphics;
public class Path {
    public enum Direction { CW }
    public final java.util.List<float[]> points = new java.util.ArrayList<>();
    public void rewind() { points.clear(); }
    public void moveTo(float x,float y) { lineTo(x,y); }
    public void lineTo(float x,float y) { points.add(new float[]{x,y}); }
    public void addRect(float x,float y,float right,float bottom,Direction d) {
        lineTo(x,y); lineTo(right,y); lineTo(right,bottom); lineTo(x,bottom);
    }
    public void close() {}
}""",
        "app/exteraless/appearance/MaterialMotion.java": """
package app.exteraless.appearance;
public class MaterialMotion {
    public static boolean motion = true;
    public static boolean enabled() { return motion; }
    public static final int EMPHASIS = 320;
}""",
        "org/telegram/ui/Components/CubicBezierInterpolator.java": """
package org.telegram.ui.Components;
public class CubicBezierInterpolator { public static final Object EASE_OUT_QUINT = new Object(); }""",
        "org/telegram/ui/Components/AnimatedFloat.java": """
package org.telegram.ui.Components;
public class AnimatedFloat {
    public static float now;
    private float epoch;
    public AnimatedFloat(float initial,Runnable invalidation,int delay,int duration,Object curve) {}
    public void force(float value) { epoch = now; }
    public float set(float target,boolean force) { return force ? target : Math.min(1,now - epoch); }
}""",
        "AvatarContoursTest.java": """
import android.graphics.Path;
import app.exteraless.settingslist.ProfileAvatarShape;
import app.exteraless.features.AvatarShapeIds;
import app.exteraless.appearance.MaterialMotion;
import org.telegram.ui.Components.AnimatedFloat;

public class AvatarContoursTest {
    static void expect(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    static double area(Path p) {
        double a=0;
        for(int i=0;i<p.points.size();i++) {
            float[] x=p.points.get(i), y=p.points.get((i+1)%p.points.size());
            a+=x[0]*y[1]-x[1]*y[0];
        }
        return a/2;
    }
    static void equal(Path p,Path q,String reason) {
        expect(p.points.size()==q.points.size(),reason);
        for(int i=0;i<p.points.size();i++) {
            expect(Math.abs(p.points.get(i)[0]-q.points.get(i)[0])<.001f,reason);
            expect(Math.abs(p.points.get(i)[1]-q.points.get(i)[1])<.001f,reason);
        }
    }
    public static void main(String[] args) {
        int[] ids=AvatarShapeIds.selectable();
        expect(ids.length==40,"40 selectable presets");
        int[] composerIds=AvatarShapeIds.composerSelectable();
        expect(composerIds.length==16 && composerIds[0]==0, "15 extra composer shapes plus default");
        java.util.Set<Integer> distinctComposer = new java.util.HashSet<>();
        for(int shape:composerIds) {
            expect(AvatarShapeIds.available(shape) && AvatarShapeIds.composerAvailable(shape), "valid shared contour");
            expect(distinctComposer.add(shape), "unique composer shape");
            Path path=new Path();
            ProfileAvatarShape.write(path,shape,0,0,38,38,0,.2f);
            for(float[] point:path.points) {
                expect(point[0]>=-.001f && point[0]<=38.001f && point[1]>=-.001f && point[1]<=38.001f,"composer bounds");
                expect(Math.hypot(point[0]-19,point[1]-19)>11,"composer icon safe center");
            }
        }
        expect(!AvatarShapeIds.composerAvailable(-1) && !AvatarShapeIds.composerAvailable(54)
            && !AvatarShapeIds.composerAvailable(9), "reject unsupported composer choices");

        Path[] shapes=new Path[AvatarShapeIds.SLOTS];
        for(int shape:ids) {
            Path p=shapes[shape]=new Path();
            ProfileAvatarShape.write(p,shape,0,0,100,100,0,0);
            expect(p.points.size()==128, "contour sample count");
            expect(area(p)>(shape==49?3000:4000) && area(p)<10000,"contour area "+shape+": "+area(p));
            for(float[] point:p.points) {
                expect(point[0]>=-.001f&&point[0]<=100.001f&&point[1]>=-.001f&&point[1]<=100.001f,"clip overflow "+shape);
                expect(Math.hypot(point[0]-50,point[1]-50)>14,"collapsed segment "+shape);
            }
            for(int other:ids) {
                if(other>=shape) break;
                double d=0, biggest=0;
                for(int i=0;i<p.points.size();i++) {
                    float[] a=p.points.get(i), b=shapes[other].points.get(i);
                    double difference=Math.hypot(a[0]-b[0],a[1]-b[1]);
                    d+=difference;
                    biggest=Math.max(biggest,difference);
                }
                // The reference cookie family deliberately varies subtle lobe counts.
                boolean bothLegacy=shape<30 && other<30;
                expect(d/p.points.size() > (bothLegacy?1.6:.55) && biggest > (bothLegacy?4:2.4),"near-identical presets: "+shape+" and "+other);
            }
            double previous=0;
            Path opened=new Path();
            for(int stage=0;stage<=10;stage++) {
                ProfileAvatarShape.write(opened,shape,0,0,100,100,stage/10f,0);
                double a=area(opened);
                expect(a>previous, "avatar-to-gallery contour must expand continuously "+shape);
                previous=a;
            }
            expect(previous==10000,"fully expanded avatar is a rectangle");
        }
        // Every pair of persisted presets follows the same bounded radial morph.
        for(int from:ids) {
            for(int to:ids) {
                if (from==to) continue;
                AnimatedFloat.now=0;
                ProfileAvatarShape.Morph pair=new ProfileAvatarShape.Morph(from, () -> {});
                expect(pair.select(to), "new target selected");
                Path middle=new Path();
                pair.write(middle,0,0,100,100,0,0);
                equal(middle,shapes[from],"pair starts at source");
                AnimatedFloat.now=.5f;
                pair.update();
                pair.write(middle,0,0,100,100,0,0);
                for(float[] point:middle.points) {
                    expect(point[0]>=-.001f&&point[0]<=100.001f&&point[1]>=-.001f&&point[1]<=100.001f,
                        "pair midpoint outside image");
                }
                AnimatedFloat.now=1f;
                pair.update();
                pair.write(middle,0,0,100,100,0,0);
                equal(middle,shapes[to],"pair finishes at target");
            }
        }
        Path retired=new Path();
        for(int id:new int[]{4,8,11,15,16,17,18,19,20,21,22,23,27,29,-1,54}) {
            expect(!AvatarShapeIds.available(id),"retired ID hidden");
            ProfileAvatarShape.write(retired,id,0,0,100,100,0,0);
            equal(retired,shapes[2],"retired ID safely falls back");
        }
        Path a=new Path(), b=new Path();
        ProfileAvatarShape.Morph morph = new ProfileAvatarShape.Morph(2, () -> {});
        AnimatedFloat.now=0;
        expect(morph.select(9),"changed target");
        morph.write(a,0,0,100,100,0,0);
        equal(a,shapes[2],"animation starts at the displayed outline");
        AnimatedFloat.now=.5f;
        morph.update();
        morph.write(a,0,0,100,100,0,0);
        MaterialMotion.motion=false;
        morph.select(14);
        morph.write(b,0,0,100,100,0,0);
        equal(b,shapes[14],"reduced motion snaps to the target");
        MaterialMotion.motion=true;
        AnimatedFloat.now=0;
        morph.select(2);
        AnimatedFloat.now=.4f;
        morph.update();
        morph.write(a,0,0,100,100,0,0);
        // Retarget with no clock advance. The next tween begins at the exact displayed frame.
        morph.select(45);
        morph.write(b,0,0,100,100,0,0);
        equal(a,b,"rapid selection must not snap before animating");
        expect(area(a)!=area(shapes[14]) && area(a)!=area(shapes[2]), "in-between outline was not drawn");
        AnimatedFloat.now=2;
        morph.update();
        morph.write(b,0,0,100,100,0,0);
        equal(b,shapes[45],"retarget finishes on the exact new outline");
    }
}
""",
    }
    for name, content in files.items():
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
    subprocess.run(["javac", "-d", str(tmp_path), str(SHAPES / "ProfileAvatarShape.java"), str(SHAPES / "MaterialAvatarContours.java"),
                    str(MAIN / "java/app/exteraless/features/AvatarShapeIds.java"),
                    *(str(tmp_path / name) for name in files)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "AvatarContoursTest"], check=True)


def test_shape_picker_and_both_headers_share_the_localized_contours():
    en, ru = [
        {node.attrib["name"]: node.text for node in ElementTree.parse(
            MAIN / "res" / folder / "profile_avatar_shape.xml").getroot()}
        for folder in ("values", "values-ru-rRU")
    ]
    assert len(en) == len(ru) == 41 and en.keys() == ru.keys()
    assert all(en[key] != ru[key] for key in en)
    picker = (SHAPES / "AvatarShapePicker.java").read_text()
    labels = re.findall(r"R\.string\.(ProfileAvatarShape\w+)", picker.split("private AvatarShapePicker()", 1)[0])
    assert len(labels) == len(set(labels)) == 40
    assert set(labels) == set(en) - {"ProfileAvatarShape"}
    assert "AvatarShapeIds.selectable()" in picker
    assert all(not any(x in label for x in ("Puffy","Pixel")) for label in labels)
    for retired in ("Oval","Drop","FourPetals","Triangle","InvertedTriangle","Shield","Arch","Pill","VerticalPill","Leaf","Pebble","Cloud","Sparkle","Trapezoid"):
        assert "ProfileAvatarShape"+retired not in labels
    assert "preview.selectShape(id)" in picker and "setPositiveButton" in picker
    native, staged = picker.split("public static AlertDialog createStaged(", 1)
    assert "BuiltInFeatures.setProfileAvatarShape(shape);" in native
    assert "onSelected.accept(selected[0]);" in staged and "BuiltInFeatures.setProfileAvatarShape" not in staged
    profile = (MAIN / "java/org/telegram/ui/ProfileActivity.java").read_text()
    assert "new ProfileAvatarShape.Morph(effectiveStudioShape()" in profile
    assert "profileStudioShape == ProfileStudioDraft.INHERIT ? BuiltInFeatures.profileAvatarShape() : profileStudioShape" in profile
    assert "avatarImage.getMaterialAvatarShape().select(effectiveStudioShape())" in profile
    studio = (SHAPES / "ProfileStudioAvatarPanel.java").read_text()
    assert "AvatarShapeIds.selectable()" in studio and "AvatarShapePicker.name(id)" in studio
    assert "shape.write(mask, 0f, 0f, maskWidth, maskHeight" in profile
    settings = (SHAPES / "ExpressiveSettings.java").read_text()
    assert "new ProfileShapeAvatarView(context, BuiltInFeatures.profileAvatarShape()" in settings
    assert "avatarView.selectShape(BuiltInFeatures.profileAvatarShape())" in settings
    assert "avatarDrawable.setBackgroundClippedByParent(expressiveProfile != null)" in profile
    assert "avatarDrawable.setBackgroundClippedByParent(true)" in settings
    assert "placeholder.setBackgroundClippedByParent(true)" in picker
    ring = (MAIN / "java/org/telegram/ui/Stories/ProfileStoriesView.java").read_text()
    assert "ring.update(bounds, shape, ExpressiveProfile.photoFrameProgress(expandProgress))" in ring and "shape.write(avatarMorph" in ring
