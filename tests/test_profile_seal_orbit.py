"""Orbit layout stays inside the decorative area and cannot claim interaction or ownership."""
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
    (tmp_path / 'OrbitProbe.java').write_text('''
package app.exteraless.badges;
public class OrbitProbe {
    static void check(boolean b) { if (!b) throw new AssertionError(); }
    static void fit(float x, float y, float s, float l, float t, float r, float b, float density) {
        SealOrbitGeometry g = new SealOrbitGeometry();
        check(g.fit(x, y, s, s, l, t, r, b, 14*density, 2*density));
        for (int count = 1; count <= 3; count++) {
            for (double sec = 0; sec <= 12; sec += .01) {
                for (int index = 0; index < count; index++) {
                    double p = g.phase(sec,index,count);
                    float cx = g.x(p), cy = g.y(p), half = g.halfSize*g.depth(p);
                    check(cx-half>=l-.01 && cx+half<=r+.01 && cy-half>=t-.01 && cy+half<=b+.01);
                    // The lane stays outside the central portrait focal region.
                    check(Math.hypot((cx-g.centerX)/s, (cy-g.centerY)/s) >= .35);
                    check(g.depth(p) >= .81 && g.depth(p) <= 1.01);
                    for (int j=index+1; j<count; j++) {
                        double pp=g.phase(sec,j,count);
                        check(Math.hypot(cx-g.x(pp),cy-g.y(pp))>=half+g.halfSize*g.depth(pp));
                    }
                }
            }
        }
        check(Math.abs(g.x(g.phase(0,0,1))-g.x(g.phase(12,0,1)))<.01);
        check(Math.abs(g.y(g.phase(0,0,1))-g.y(g.phase(12,0,1)))<.01);
    }
    public static void main(String[] args) {
        for (float d : new float[]{1, 1.25f, 2, 2.75f, 3.5f}) {
            for (int w : new int[]{240, 296, 360, 412, 700}) {
                // Centered avatar: real 120dp, top +32, title after avatar +14.
                fit((w-120)*d/2,32*d,120*d,12*d,12*d,(w-12)*d,163*d,d);
                float s=Math.min(Math.max(72, Math.min(92,w-248)),Math.max(24,w-110));
                float inset=Math.min(32,w/10f), y=(144-s)/2;
                fit(inset*d,y*d,s*d,12*d,12*d,(inset+s+15)*d,144*d,d);
                fit((w-inset-s)*d,y*d,s*d,(w-inset-s-15)*d,12*d,(w-12)*d,144*d,d);
            }
        }
        SealOrbitGeometry g=new SealOrbitGeometry();
        check(!g.fit(0,0,20,20,0,11,10,12,14,2));
    }
}
''')
    subprocess.run([javac, '-d', str(tmp_path), str(geometry), str(tmp_path / 'OrbitProbe.java')], check=True, timeout=30)
    subprocess.run([java, '-cp', str(tmp_path), 'app.exteraless.badges.OrbitProbe'], check=True, timeout=30)


def test_live_profile_layer_is_passive_and_lifecycle_bound():
    assert PROFILE.index('avatarContainer2.addView(avatarGooey') < PROFILE.index('avatarContainer2.addView(sealOrbitView')
    assert PROFILE.index('avatarContainer2.addView(sealOrbitView') < PROFILE.index('avatarContainer2.addView(nameTextView')
    assert PROFILE.index('avatarContainer2.addView(sealOrbitView') < PROFILE.index('avatarContainer2.addView(ratingView')
    assert 'setClickable(false)' in RENDERER and 'setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO)' in RENDERER
    assert 'orbitSealsOf(peer)' in RENDERER
    assert 'SupporterSealDrawable.artwork(getContext(), seals.get(i).kind)' in RENDERER
    assert 'addListener(listener)' in java_block(RENDERER, 'protected void onAttachedToWindow()')
    assert 'removeListener(listener)' in java_block(RENDERER, 'protected void onDetachedFromWindow()')
    draw = java_block(RENDERER, 'protected void onDraw(Canvas canvas)')
    assert 'transferOwnershipReady()' in draw and '!isShown()' in draw and '!active' in draw
    assert 'MaterialMotion.enabled()' in draw and 'motion ? seconds : 0' in draw
    assert 'if (motion) postInvalidateOnAnimation()' in draw
    assert 'sealOrbitView.setActive(fullyVisible && !isPaused() && !profilePhotoViewerOpen)' in java_block(PROFILE, 'private void updateCoverMotion()')
    geometry = java_block(PROFILE, 'private void updateActionsPosition()')
    assert 'photo || searchMode || openAnimationInProgress || profileAvatarLayoutAnimator != null' in geometry
    assert 'sealOrbitView.setGeometry(newTop, bottom - dp(74), nameTextView.getY(), profileTextPosition(), reveal)' in geometry
