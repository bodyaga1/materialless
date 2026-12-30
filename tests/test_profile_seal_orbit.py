"""Exercise the shared NFT spring/collision solver and the actual profile entry point."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
RENDERER = (JAVA / 'app/exteraless/badges/ProfileSealOrbitView.java').read_text()
PROFILE = (JAVA / 'org/telegram/ui/ProfileActivity.java').read_text()


def test_orbit_geometry_actual_java(tmp_path):
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    geometry = JAVA / 'app/exteraless/badges/SealOrbitGeometry.java'
    physics = JAVA / 'org/telegram/ui/Stars/ProfileGiftOrbit.java'
    (tmp_path / 'OrbitProbe.java').write_text('''
package app.exteraless.badges;
import org.telegram.ui.Stars.ProfileGiftOrbit;
public class OrbitProbe {
    static void check(boolean b) { if (!b) throw new AssertionError(); }
    static void fit(float x, float y, float s, float l, float t, float r, float b, float density) {
        SealOrbitGeometry g = new SealOrbitGeometry();
        for (int count = 1; count <= 8; count++) {
            check(g.fit(x, y, s, s, l, t, r, b, 24*density, 2*density, count));
            ProfileGiftOrbit.Body[] bodies = new ProfileGiftOrbit.Body[count];
            for (int i=0;i<count;i++) bodies[i]=new ProfileGiftOrbit.Body();
            for (float sec=0;sec<24;sec+=.016f) {
                ProfileGiftOrbit.Body held = null;
                if (sec>6 && sec<7) {
                    held=bodies[0]; held.x=r+50*density; held.y=t-50*density;
                    held.vx=1000*density; held.vy=-1000*density;
                }
                g.step(bodies,count,held,sec,.016f,true);
                for (ProfileGiftOrbit.Body a : bodies) {
                    check(Float.isFinite(a.x) && Float.isFinite(a.y));
                    check(a.x-a.radius>=l-.02 && a.x+a.radius<=r+.02 && a.y-a.radius>=t-.02 && a.y+a.radius<=b+.02);
                    // The lane's solid avatar obstacle keeps body centers away from the face.
                    check(Math.hypot((a.x-g.centerX)/s, (a.y-g.centerY)/s) >= .24);
                }
            }
            g.step(bodies,count,null,0,0,false);
            for (ProfileGiftOrbit.Body a : bodies) check(a.vx==0 && a.vy==0);
        }
        check(Math.abs(g.x(g.phase(0,0,1))-g.x(g.phase(12,0,1)))<.01);
        check(Math.abs(g.y(g.phase(0,0,1))-g.y(g.phase(12,0,1)))<.01);
    }
    public static void main(String[] args) {
        for (float d : new float[]{1, 1.25f, 2, 2.75f, 3.5f}) {
            for (int w : new int[]{240, 296, 360, 412, 700}) {
                fit((w-120)*d/2,32*d,120*d,12*d,12*d,(w-12)*d,163*d,d);
                float s=Math.min(Math.max(72, Math.min(92,w-248)),Math.max(24,w-110));
                float inset=Math.min(32,w/10f), y=(144-s)/2;
                fit(inset*d,y*d,s*d,12*d,3*d,(w-12)*d,158*d,d);
                fit((w-inset-s)*d,y*d,s*d,12*d,3*d,(w-12)*d,158*d,d);
            }
        }
        SealOrbitGeometry g=new SealOrbitGeometry();
        check(!g.fit(0,0,20,20,0,11,10,12,24,2,8));
        ProfileGiftOrbit.Body held=new ProfileGiftOrbit.Body(), free=new ProfileGiftOrbit.Body();
        held.radius=free.radius=20; held.advance(30,50,0); free.advance(65,50,0); held.vx=400;
        ProfileGiftOrbit.collide(held, free, held);
        check(held.x==30 && free.x==70 && free.vx>0);
        free.x=250; free.y=0; free.vy=-60;
        free.contain(12,200,15,150);
        check(free.x==180 && free.y==35 && free.vx<0 && free.vy>0);
        for (int i=0;i<300;i++) free.advance(100,75,.016f);
        check(Math.abs(free.x-100)<2 && Math.abs(free.y-75)<2);
    }
}
''')
    subprocess.run([javac, '-d', str(tmp_path), str(physics), str(geometry), str(tmp_path / 'OrbitProbe.java')], check=True, timeout=30)
    subprocess.run([java, '-cp', str(tmp_path), 'app.exteraless.badges.OrbitProbe'], check=True, timeout=30)


def test_live_profile_layer_routes_only_seal_touches_and_real_models():
    assert PROFILE.index('avatarContainer2.addView(storyView') < PROFILE.index('avatarContainer2.addView(sealOrbitView')
    assert PROFILE.index('avatarContainer2.addView(sealOrbitView') < PROFILE.index('ratingView.bringToFront()')
    assert 'sealOrbitView.hasActiveSealTouch()' in PROFILE
    assert 'setClickable(false)' in RENDERER and 'IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS' in RENDERER
    assert 'orbitSealsOf(peer)' in RENDERER
    assert 'new SupporterSealView(getContext(), badge, badge.kind, resourcesProvider, true)' in RENDERER
    assert 'model.setContinuousShowcase(true)' in RENDERER
    assert 'addListener(listener)' in java_block(RENDERER, 'protected void onAttachedToWindow()')
    assert 'removeListener(listener)' in java_block(RENDERER, 'protected void onDetachedFromWindow()')
    render = java_block(RENDERER, 'private boolean canRender()')
    assert 'transferOwnershipReady()' in render and 'isShown()' in render and 'active' in render
    draw = java_block(RENDERER, 'protected void dispatchDraw(Canvas canvas)')
    assert 'MaterialMotion.enabled()' in draw and 'geometry.step(bodies' in draw and 'super.dispatchDraw(canvas)' in draw
    assert 'if (motion) postInvalidateOnAnimation()' in draw
    touch = java_block(RENDERER, 'public boolean dispatchTouchEvent(MotionEvent event)')
    assert 'if (index < 0) return false' in touch and 'requestDisallowInterceptTouchEvent(true)' in touch
    assert 'velocity.computeCurrentVelocity' in touch and 'finishTouch(true, !dragging)' in touch
    hide = java_block(RENDERER, 'private void hideBodies()')
    assert 'finishTouch(false, false)' in hide and 'setVisibility(INVISIBLE)' in hide
    assert 'sealOrbitView.setActive(fullyVisible && !isPaused() && !profilePhotoViewerOpen)' in java_block(PROFILE, 'private void updateCoverMotion()')
    geometry = java_block(PROFILE, 'private void updateActionsPosition()')
    assert 'photo || searchMode || openAnimationInProgress || profileAvatarLayoutAnimator != null' in geometry
    assert 'sealOrbitView.setGeometry(newTop, bottom - dp(74), nameTextView.getY(), profileTextPosition(), reveal)' in geometry
