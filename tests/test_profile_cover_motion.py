"""Exercise the shared Orbit clock and the actual profile-cover composition route."""
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block


JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
RENDERER = JAVA / 'app/exteraless/settingslist/ExpressiveProfile.java'
STYLE = JAVA / 'app/exteraless/settingslist/ProfileStudioStyle.java'


def test_native_profile_cover_composition_and_lifecycle():
    renderer = RENDERER.read_text()
    profile = (JAVA / 'org/telegram/ui/ProfileActivity.java').read_text()
    top = java_block(profile, 'private class TopView extends FrameLayout')
    assert 'final boolean customized = hasEmoji || hasColorById || progressToGradient > 0f;' in top
    assert 'expressiveProfile.coverArtVisible(customized)' in top
    assert 'cover.setAlpha(showArt ? artAlpha : 0f)' in top
    assert '1f - Utilities.clamp01(currentExpandAnimatorValue * 4f)' in top
    assert 'openAnimationInProgress && playProfileAnimation == 2 ? 0f' in top
    assert 'artAlpha > 0f && y1 > height + dp(12)' in top
    assert 'cover.place(getMeasuredWidth(), height, y1, progressToGradient > 0, !showArt)' in top
    assert 'artAlpha <= 0 || hasEmoji' not in top
    assert top.index('canvas.drawRect(0, 0, getMeasuredWidth(), y1, backgroundPaint)') < top.index('StarGiftPatterns.drawProfileAnimatedPattern') < top.index('cover.place(')
    assert 'if (material && !capturing)' in top
    assert 'capturing = true;' in java_block(top, 'private void drawForCapture(')
    # Opting out of ornaments must not recolor the existing native peer gradient.
    assert 'showWithProfileCustomization' not in java_block(renderer, 'public void drawWash(')

    cover = java_block(renderer, 'public final class CoverArt extends View')
    drawing = java_block(cover, '@Override protected void onDraw(')
    assert 'isCoverAnimated(peer)' in drawing
    for guard in ('isAttachedToWindow()', 'hasWindowFocus()', 'getWindowVisibility() == VISIBLE',
                  'isShown()', 'getAlpha() > 0f', 'available <= dp(CARD_TOP_GAP)', '!coverArtVisible(peer)'):
        assert guard in drawing
    assert 'postOnAnimationDelayed(frame, 20)' in drawing
    assert 'clipCard(canvas, cardWidth, 0, available)' in drawing
    for callback in ('public void setActive(', 'public void onWindowFocusChanged(',
                     'protected void onWindowVisibilityChanged(', 'protected void onVisibilityChanged(',
                     'protected void onDetachedFromWindow('):
        assert 'stop();' in java_block(cover, callback)
    assert 'stopOrnament()' in java_block(cover, 'private void stop()')
    assert 'liveMotion.stop()' in java_block(cover, 'private void stop()')
    assert 'removeCallbacks(frame)' in java_block(cover, 'private void stopOrnament()')
    assert 'fullyVisible && !isPaused() && !profilePhotoViewerOpen' in java_block(profile, 'private void updateCoverMotion()')
    assert 'profilePhotoViewerOpen = true;' in java_block(profile, 'public void onPreOpen()')
    assert 'profilePhotoViewerOpen = false;' in java_block(profile, 'public void onClose()')


@pytest.mark.skipif(not shutil.which('java'), reason='JDK required')
def test_orbit_clock_runs_actual_renderer_geometry(tmp_path):
    source = RENDERER.read_text()
    methods = '\n'.join(java_block(source, signature) for signature in (
        'public boolean coverArtVisible(', 'public boolean isCoverAnimated(', 'void drawOrnament(',
        'private void drawStudioOrbits(', 'private void drawSpark('))
    style = STYLE.read_text().replace('package app.exteraless.settingslist;', '').replace('public final class ProfileStudioStyle', 'final class ProfileStudioStyle')
    probe = tmp_path / 'OrbitProbe.java'
    probe.write_text('''
    class OrbitProbe {
        private static final long TURN_MS = 48000L;
        private static final int CARD_TOP_GAP = 12;
        int studioStyle;
        Path flower = new Path(), sparkle = new Path();
        Colors colors = new Colors();
        Paint art = new Paint();
        static int dp(int x) { return x; }
        void morph(long phase) {}
        static class Colors { int primary=0xff12abcd; }
        static class Path {}
        static class LocaleController { static boolean isRTL; }
        static class MaterialMotion { static boolean enabled=true; static boolean expressive(){return enabled;} }
        static class Paint {
            enum Style {FILL,STROKE}
            void setStyle(Style style) {} void setShader(Object shader) {}
            void setColor(int color) {} void setAlpha(int alpha) {} void setStrokeWidth(float width) {}
        }
        static class Canvas {
            StringBuilder ops = new StringBuilder();
            float angle, sx, sy;
            int ovals, saves, paths;
            void log(float... values) {for(float v:values) ops.append(Float.floatToIntBits(v)).append(',');}
            int save() { return ++saves; } void restore(){} void restoreToCount(int count){}
            void translate(float x,float y){log(x,y);} void rotate(float angle){this.angle=angle; log(angle);}
            void scale(float x,float y){if(ovals==0 && angle!=0){sx=x;sy=y;} log(x,y);}
            void drawPath(Path p,Paint paint){paths++;log(90);} void drawOval(float l,float t,float r,float b,Paint paint){ovals++;log(l,t,r,b);}
        }
    ''' + methods + '''
        static void check(boolean yes){if(!yes)throw new AssertionError();}
        static void near(float a,float b){if(Math.abs(a-b)>.0005f)throw new AssertionError(a+" != "+b);}
        Canvas render(long elapsed,boolean peer){Canvas c=new Canvas();drawOrnament(c,390,208,peer,elapsed);return c;}
        void run(){
            studioStyle=ProfileStudioStyle.withCover(ProfileStudioStyle.DEFAULT, ProfileStudioStyle.COVER_ORBIT);
            for(boolean rtl:new boolean[]{false,true})for(boolean peer:new boolean[]{false,true}){
                LocaleController.isRTL=rtl;
                Canvas start=render(0,peer), middle=render(12000,peer), before=render(47984,peer), after=render(16,peer), end=render(48000,peer);
                check(start.ovals==5 && middle.ovals==5);
                check(start.ops.toString().equals(end.ops.toString()));
                check(!start.ops.toString().equals(middle.ops.toString()));
                near(start.angle,-28f); near(middle.angle,-16f);
                near(start.sx,1f); near(start.sy,1f); near(middle.sy,.925f);
                check(Math.abs(before.angle-after.angle)<.1f && Math.abs(before.sy-after.sy)<.002f);
                MaterialMotion.enabled=false;
                check(render(12345,peer).ops.toString().equals(start.ops.toString()));
                check(!isCoverAnimated(peer)); MaterialMotion.enabled=true;
            }
            check(coverArtVisible(true));
            studioStyle=ProfileStudioStyle.withProfileCustomization(studioStyle,false);
            check(!coverArtVisible(true) && coverArtVisible(false));
            check(render(12000,true).ovals==0 && render(12000,false).ovals==5);
            studioStyle=ProfileStudioStyle.withCover(studioStyle,ProfileStudioStyle.COVER_SOLID);
            check(!coverArtVisible(false));
            studioStyle=ProfileStudioStyle.withCover(studioStyle,ProfileStudioStyle.COVER_DEFAULT);
            check(coverArtVisible(false) && !coverArtVisible(true));
            studioStyle=ProfileStudioStyle.withProfileCustomization(studioStyle,true);
            check(isCoverAnimated(true));
            // The two ornament paths must both draw even with every live layer selected.
            studioStyle=ProfileStudioStyle.DEFAULT;
            for(int cover=1;cover<8;cover++) studioStyle=ProfileStudioStyle.toggleCover(studioStyle,cover);
            MaterialMotion.enabled=true;
            Canvas all=render(12000,false), combined=render(0,false);
            check(all.ovals==5 && all.paths==7 && combined.paths==7);
            check(!all.ops.toString().equals(combined.ops.toString()));
            MaterialMotion.enabled=false;
            check(render(12345,false).ops.toString().equals(combined.ops.toString()));
        }
        public static void main(String[] args){new OrbitProbe().run();}
    }
    ''' + style)
    subprocess.run([shutil.which('java'), str(probe)], check=True, timeout=30)
