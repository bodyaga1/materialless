"""Staged material previews share native geometry, shader and composer shape state."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/appearance"
SCENE = (ROOT / "AppearancePreviewScene.java").read_text()
SURFACE = (ROOT / "SurfaceStylePicker.java").read_text()
COMPOSER = (ROOT / "ComposerButtonShape.java").read_text()


def test_surface_choices_stage_without_changing_live_settings_and_use_native_glass():
    assert "public static AlertDialog create(Activity activity, Theme.ResourcesProvider provider, Runnable applied)" in SURFACE
    assert "final Choice[] rows = new Choice[3]" in SURFACE
    assert SURFACE.index(".setPositiveButton(") < SURFACE.index("BuiltInFeatures.setInt(BuiltInFeatures.PLATE_STYLE")
    assert SURFACE.count("BuiltInFeatures.setInt(") == 1
    assert "sample.setSurfaceStyleOverride(mode);" in SURFACE
    assert "sample.setShowHeader(true);" in SURFACE
    assert 'Android 12+' in SURFACE and 'Android 13+' in SURFACE
    assert "liquidAvailable()" in SURFACE and "blurAvailable()" in SURFACE
    assert "new GlassSourceRenderNode(" in SCENE and "source.createDrawable()" in SCENE
    assert "canvas.isHardwareAccelerated()" in SCENE
    assert "PlateStyle.tint(mode, surface" in SCENE
    assert "glass.setLiquidGlassEffectAllowed(mode == PlateStyle.LIQUID)" in SCENE
    assert "drawScene(recording)" in SCENE
    assert "source.endRecording()" in SCENE and "finally" in java_block(SCENE, "void capture()")
    assert "BuiltInFeatures.set" not in SCENE
    assert "Theme.key_chat_wallpaper" in SCENE and "Theme.key_chat_inBubble" in SCENE and "Theme.key_chat_outBubble" in SCENE


def test_composer_preview_exercises_real_shapes_and_does_not_send_or_record():
    assert "public static Preview createPreview(" in COMPOSER
    assert "preview.setShape(id, true)" in COMPOSER
    assert "preview.setMode(mode, true)" in COMPOSER
    assert "InputPlate.circleDiameterPx(w)" in COMPOSER and "InputPlate.buttonEdgeInsetPx(w)" in COMPOSER
    assert "ChatHeaderUiHelper.getHeaderGap(headerStyle)" in COMPOSER
    assert "ChatHeaderUiHelper.getPlateBottomRadius()" in COMPOSER
    assert "write(path, shownShape, bounds, collapse())" in COMPOSER
    assert "MaterialMotion.duration(MaterialMotion.EMPHASIS)" in COMPOSER
    assert "MaterialMotion.easing(MaterialMotion.ROUTE_EASING)" in COMPOSER
    for icon in ("send_plane_24", "input_mic", "input_video", "input_attach", "input_smile"):
        assert "AppearancePreviewScene.icon(context, R.drawable." + icon in COMPOSER
    assert "new IconsResources(resources)" in SCENE
    assert "resources.getDrawable(id, context.getTheme()).mutate()" in SCENE
    preview = java_block(COMPOSER, "public static final class Preview extends View")
    assert "setComposerButtonShape" not in preview and "MediaController" not in preview
    assert "setSurface(boolean inputPlate, boolean bottomSurface, boolean blur)" in preview
    assert "if (bottomSurface)" in preview and "else if (inputPlate || blur)" in preview
    assert "scene.drawEdgeBlur(" in preview and "scene.drawPlate(" in preview
    assert "scene.release()" in java_block(preview, "protected void onDetachedFromWindow()")


@pytest.mark.skipif(not shutil.which("javac"), reason="requires JDK")
def test_actual_transition_math_is_continuous_and_reduced_motion_is_immediate(tmp_path):
    methods = "\n".join(java_block(COMPOSER, signature) for signature in (
        "private float collapse()", "private float iconAlpha()", "private void transitionTo(",
    ))
    effective = java_block(SCENE, "static int effectiveStyle(")
    test = tmp_path / "AppearancePreviewProbe.java"
    test.write_text("""
class AppearancePreviewProbe {
    int shape=1, fromShape=1, mode=0, fromMode=0;
    float transition=1, fromCollapse, fromIconAlpha=1;
    ValueAnimator animator;
    boolean attached=true;
    boolean isAttachedToWindow(){return attached;} void invalidate(){}
    static class MaterialMotion {
        static boolean on=true;
        static boolean enabled(){return on;}
        static final int EMPHASIS=320;
        static final Object ROUTE_EASING=new Object();
        static int duration(int value){return value;}
        static Object easing(Object easing){return easing;}
    }
    static class ValueAnimator {
        interface Listener{void changed(ValueAnimator a);}
        float value;Listener listener;boolean cancelled;
        static ValueAnimator ofFloat(float start,float end){return new ValueAnimator();}
        ValueAnimator setDuration(int duration){if(duration!=320)throw new AssertionError();return this;}
        void setInterpolator(Object value){}
        void addUpdateListener(Listener l){listener=l;} Object getAnimatedValue(){return value;}
        void start(){tick(0);} void cancel(){cancelled=true;}
        void tick(float v){value=v;listener.changed(this);}
    }
    static class PlateStyle {static final int CLASSIC=0,LIQUID=1,FROST=2;}
""" + methods + effective + """
    void equal(float a,float b){if(Math.abs(a-b)>.0001f)throw new AssertionError(a+" != "+b);}
    int visibleShape(){return transition<.5f?fromShape:shape;}
    int visibleMode(){return transition<.5f?fromMode:mode;}
    public static void main(String[] args) {
        AppearancePreviewProbe p=new AppearancePreviewProbe();
        for(int i=0;i<3;i++){
            int expected=i==1?2:i;
            if(effectiveStyle(i,false)!=expected||effectiveStyle(i,true)!=i)throw new AssertionError("style fallback");
        }
        p.transitionTo(2,1,true);
        p.equal(p.collapse(),0);p.equal(p.iconAlpha(),1);
        p.animator.tick(.25f);p.equal(p.collapse(),.5f);p.equal(p.iconAlpha(),.5f);
        if(p.visibleShape()!=1||p.visibleMode()!=0)throw new AssertionError("old half");
        p.animator.tick(.5f);p.equal(p.collapse(),1);p.equal(p.iconAlpha(),0);
        if(p.visibleShape()!=2||p.visibleMode()!=1)throw new AssertionError("circle handoff");
        p.animator.tick(.75f);p.equal(p.collapse(),.5f);p.equal(p.iconAlpha(),.5f);
        ValueAnimator previous=p.animator;
        p.transitionTo(3,2,true);
        if(!previous.cancelled||p.visibleShape()!=2||p.visibleMode()!=1)throw new AssertionError("interrupted previous target");
        p.equal(p.collapse(),.5f);p.equal(p.iconAlpha(),.5f);
        p.animator.tick(1);p.equal(p.collapse(),0);p.equal(p.iconAlpha(),1);
        if(p.visibleShape()!=3||p.visibleMode()!=2)throw new AssertionError("target");
        MaterialMotion.on=false;
        p.transitionTo(5,0,true);p.equal(p.collapse(),0);p.equal(p.iconAlpha(),1);
        if(p.animator!=null||p.visibleMode()!=0||p.visibleShape()!=5)throw new AssertionError("reduced motion");
        MaterialMotion.on=true;p.attached=false;
        p.transitionTo(6,2,true);
        if(p.animator!=null||p.visibleShape()!=6)throw new AssertionError("detached");
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(test)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "AppearancePreviewProbe"], check=True)
