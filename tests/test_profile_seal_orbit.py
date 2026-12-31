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
                }
            }
            // The held seal freely crosses the avatar center and never bounces off its frame.
            ProfileGiftOrbit.Body across=bodies[0];
            float midX=Math.max(l+across.radius,Math.min(r-across.radius,g.centerX));
            float midY=Math.max(t+across.radius,Math.min(b-across.radius,g.centerY));
            across.x=midX; across.y=midY;
            g.step(bodies,count,across,0,.016f,true);
            check(Math.abs(across.x-midX)<.01 && Math.abs(across.y-midY)<.01);
            g.step(bodies,count,null,0,0,false);
            for (ProfileGiftOrbit.Body a : bodies) check(a.vx==0 && a.vy==0);
        }
        check(Math.abs(g.x(g.phase(0,0,1))-g.x(g.phase(12,0,1)))<.01);
        check(Math.abs(g.y(g.phase(0,0,1))-g.y(g.phase(12,0,1)))<.01);
    }
    static void capsule(float d, int widthDp, int count) {
        float width=widthDp*d;
        float preferred=Math.max(24, Math.min(Math.max(72, Math.min(92,widthDp-248)),Math.max(24,widthDp-110)))*d;
        var layout = new SealOrbitGeometry.SideLayout(width,d,preferred);
        float top=16*d,bottom=layout.headerHeight+14*d, l=18*d,r=width-l;
        SealOrbitGeometry g=new SealOrbitGeometry();
        check(SealOrbitGeometry.sideFits(width,d));
        check(g.fitSide(l,top,r,bottom,layout.radius,count));
        float identityHalf=Math.max(76*d,layout.avatarSize+20*d)*.5f;
        float identityTop=layout.identityCenter-identityHalf, identityBottom=layout.identityCenter+identityHalf;
        ProfileGiftOrbit.Body[] bodies=new ProfileGiftOrbit.Body[count];
        for(int i=0;i<count;i++)bodies[i]=new ProfileGiftOrbit.Body();
        float extent=layout.radius*1.3f;
        float minSpeed=Float.MAX_VALUE,maxSpeed=0;
        for(int frame=0;frame<1000;frame++){
            float lastX=bodies[0].x,lastY=bodies[0].y;
            ProfileGiftOrbit.Body held=null;
            if(frame>=760&&frame<900){held=bodies[0];held.x=width*(frame%2);held.y=(frame%3==0)?top:bottom;held.vx=1100*d;held.vy=-1100*d;}
            g.step(bodies,count,held,frame*.016,.016f,true);
            for(ProfileGiftOrbit.Body a:bodies){
                check(a.x-extent>=l-.02f && a.x+extent<=r+.02f && a.y-extent>=top-.02f && a.y+extent<=bottom+.02f);
                // Both left and right identity placements fit the same protected rect.
                float dx=Math.max(0, Math.max(layout.identityInset-a.x,a.x-(width-layout.identityInset)));
                float dy=Math.max(0, Math.max(identityTop-a.y,a.y-identityBottom));
                check(Math.hypot(dx,dy)>=extent-.03f);
                // Top corners of actual cover (32dp radius, 14dp left/right and 12dp top).
                float cornerDX=Math.max(0, Math.max(46*d-a.x,a.x-(width-46*d)));
                float cornerDY=Math.max(0,44*d-a.y);
                if(cornerDX>0 && cornerDY>0)check(Math.hypot(cornerDX,cornerDY)<=32*d-extent+.04f);
            }
            for(int i=0;i<count;i++)for(int j=i+1;j<count;j++)check(Math.hypot(bodies[i].x-bodies[j].x,bodies[i].y-bodies[j].y)>=2*layout.radius-.05f);
            if(frame>0&&frame<750){float speed=(float)Math.hypot(bodies[0].x-lastX,bodies[0].y-lastY);minSpeed=Math.min(minSpeed,speed);maxSpeed=Math.max(maxSpeed,speed);}
        }
        check(maxSpeed/minSpeed<1.035f);
        g.step(bodies,count,null,0,0,false);
        for(ProfileGiftOrbit.Body a:bodies)check(a.vx==0&&a.vy==0);
        check(!SealOrbitGeometry.sideFits(179*d,d));
    }
    public static void main(String[] args) {
        for(float d:new float[]{1,1.25f,2,2.75f,3.5f})for(int w:new int[]{180,240,296,360,412,700})for(int count=1;count<=8;count++)capsule(d,w,count);
        for (float d : new float[]{1, 1.25f, 2, 2.75f, 3.5f}) {
            for (int w : new int[]{240, 296, 360, 412, 700}) {
                fit((w-120)*d/2,32*d,120*d,12*d,12*d,(w-12)*d,163*d,d);
                float s=Math.min(Math.max(72, Math.min(92,w-248)),Math.max(24,w-110));
                float inset=Math.min(32,w/10f), y=(144-s)/2;
                fit(inset*d,y*d,s*d,12*d,3*d,(w-12)*d,158*d,d);
                fit((w-inset-s)*d,y*d,s*d,12*d,3*d,(w-12)*d,158*d,d);
            }
        }
        // Scroll-linked collapse is reversible and follows the actual moving
        // avatar even while the solver's full-size playfield remains fixed.
        for (int step=0;step<=100;step++) {
            float diff=step/100f;
            float progress=SealOrbitGeometry.collapseProgress(diff);
            float actualCenter=210*diff+65*(1-diff);
            float position=SealOrbitGeometry.collapseCoordinate(actualCenter,210,310,progress);
            check(position>=actualCenter && position<=310);
            if(step>0) check(progress>=SealOrbitGeometry.collapseProgress((step-1)/100f));
            if(step<=17) check(Math.abs(position-actualCenter)<.001f);
            if(step>=85) check(Math.abs(position-310)<.001f);
            for (float dx : new float[]{-180,-50,0,50,180}) {
                float x=SealOrbitGeometry.collapseCoordinate(actualCenter,210,210+dx,progress);
                check(Math.abs(x-actualCenter)<=Math.abs(210+dx-actualCenter)+.001f);
            }
        }
        // Entry is slow enough to remain visible, eased and exact at the endpoints.
        check(SealOrbitGeometry.entryProgress(0)==0 && SealOrbitGeometry.entryProgress(.36f)==1);
        for(int i=1;i<=360;i++) {
            float prev=SealOrbitGeometry.entryProgress((i-1)/1000f), next=SealOrbitGeometry.entryProgress(i/1000f);
            check(next>=prev && next-prev<.005f);
        }
        check(SealOrbitGeometry.entryProgress(.09f)<.2f && SealOrbitGeometry.entryProgress(.27f)>.8f);
        SealOrbitGeometry g=new SealOrbitGeometry();
        check(!g.fit(0,0,20,20,0,11,10,12,24,2,8));
        // The visual shell follows both bodies' actual contact normal while
        // their position and bounce still come exclusively from ProfileGiftOrbit.
        check(g.fit(120,32,120,120,12,12,348,180,24,2,2));
        ProfileGiftOrbit.Body[] pair={new ProfileGiftOrbit.Body(),new ProfileGiftOrbit.Body()};
        pair[0].advance(45,50,0); pair[1].advance(70,50,0);
        pair[0].vx=350;
        g.step(pair,2,pair[0],0,0,true);
        check(pair[0].x==45 && pair[1].x>70 && pair[1].vx>0);
        check(g.bubbles[0].compression>.1 && g.bubbles[1].compression>.1);
        check(Math.abs(g.bubbles[0].angle)<.01 && Math.abs(Math.abs(g.bubbles[1].angle)-180)<.01);
        check(g.bubbles[0].along()<1 && g.bubbles[0].across()>1);
        // Vertical wall collision replaces the deformation axis for a fresh bubble.
        g.resetBubbles();
        pair[0].x=45; pair[0].y=0; pair[0].vy=-300;
        pair[1].x=90; pair[1].y=90; pair[1].vx=pair[1].vy=0;
        g.step(pair,2,pair[0],0,0,true);
        check(Math.abs(pair[0].y-(g.top+pair[0].radius))<.01 && pair[0].vy>0);
        check(g.bubbles[0].compression>.1 && Math.abs(g.bubbles[0].angle+90)<.01);
        for (float dt : new float[]{.008f,.016f,.032f}) {
            SealOrbitGeometry.Bubble bubble=new SealOrbitGeometry.Bubble();
            bubble.contact(1,0,15,350,20);
            bubble.finish();
            boolean rebounded=false;
            for (float t=0;t<2;t+=dt) {
                bubble.begin(dt,true);
                bubble.finish();
                check(Float.isFinite(bubble.along()) && Float.isFinite(bubble.across()));
                check(.89f*Math.max(bubble.along(),bubble.across())+.0275f<1f);
                rebounded|=bubble.compression<0;
            }
            check(rebounded && Math.abs(bubble.compression)<.001f);
        }
        g.step(pair,2,null,0,0,false);
        for (int i=0;i<2;i++) check(g.bubbles[i].compression==0 && g.bubbles[i].along()==1 && g.bubbles[i].across()==1);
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
    assert 'avatarContainer2.addView(sealOrbitView, LayoutHelper.createFrame' in PROFILE
    assert PROFILE.index('avatarContainer2.addView(avatarGooey,') < PROFILE.index('avatarContainer2.addView(sealOrbitView')
    assert PROFILE.index('avatarContainer2.addView(nameTextView,') < PROFILE.index('avatarContainer2.addView(sealOrbitView')
    assert PROFILE.index('avatarContainer2.addView(storyView,') < PROFILE.index('avatarContainer2.addView(sealOrbitView')
    assert PROFILE.index('avatarContainer2.addView(sealOrbitView') < PROFILE.index('ratingView.bringToFront()')
    assert 'sealOrbitView.hasActiveSealTouch()' in PROFILE
    assert 'setClickable(false)' in RENDERER and 'IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS' in RENDERER
    assert 'orbitSealsOf(peer)' in RENDERER
    assert 'new SupporterSealView(getContext(), badge, badge.kind, resourcesProvider, true)' in RENDERER
    assert 'model.setContinuousShowcase(true)' in RENDERER
    assert 'addListener(listener)' in java_block(RENDERER, 'protected void onAttachedToWindow()')
    assert 'removeListener(listener)' in java_block(RENDERER, 'protected void onDetachedFromWindow()')
    render = java_block(RENDERER, 'private boolean hasRenderableSeals()')
    assert 'transferOwnershipReady()' not in render and 'isShown()' in render and 'active' in render
    expiry = java_block(RENDERER, 'private void refreshExpiredOwnership()')
    assert 'SealTransferProof.transferable(seal)' in expiry and 'transferOwnershipReady()' in expiry
    assert 'refresh();' in expiry
    refresh = java_block(RENDERER, 'private void refresh()')
    assert 'BadgesRepository.INSTANCE.orbitSealsOf(peer)' in refresh
    assert 'survivors.retainAll(next)' in refresh and 'survivors.equals(next)' in refresh
    assert refresh.index('removeViewAt(i)') < refresh.index('hideBodies()')
    assert 'System.arraycopy(bodies' in refresh and 'System.arraycopy(geometry.bubbles' in refresh
    draw = java_block(RENDERER, 'protected void dispatchDraw(Canvas canvas)')
    assert draw.index('refreshExpiredOwnership()') < draw.index('if (!hasRenderableSeals())')
    assert 'MaterialMotion.enabled()' in draw and 'geometry.step(bodies' in draw and 'super.dispatchDraw(canvas)' in draw
    assert 'if (motion) postInvalidateOnAnimation()' in draw
    touch = java_block(RENDERER, 'public boolean dispatchTouchEvent(MotionEvent event)')
    assert touch.index('refreshExpiredOwnership()') < touch.index('int action')
    assert 'if (hadTouch && held < 0' in touch
    assert 'if (index < 0) return false' in touch and 'requestDisallowInterceptTouchEvent(true)' in touch
    assert 'velocity.computeCurrentVelocity' in touch and 'finishTouch(true, !dragging)' in touch
    hide = java_block(RENDERER, 'private void hideBodiesForCollapse()')
    assert 'finishTouch(false, false)' in hide and 'setVisibility(INVISIBLE)' in hide
    assert 'sealOrbitView.setActive(fullyVisible && !isPaused() && !profilePhotoViewerOpen)' in java_block(PROFILE, 'private void updateCoverMotion()')
    geometry = java_block(PROFILE, 'private void updateActionsPosition()')
    assert 'searchMode || openAnimationInProgress || profileAvatarLayoutAnimator != null' in geometry
    assert 'photo || searchMode' not in geometry
    assert 'ExpressiveProfile.photoPatternAlpha(currentExpandAnimatorValue)' in geometry
    assert 'expandedTop, size, reveal, photoAlpha, photo,' in geometry
    assert 'sealOrbitView.setGeometry(newTop, orbitBottom, expandedBottom,' in geometry
    assert '? 0f : calculateHeaderExtraDiff()' in geometry
    assert 'profilePortraitLeft(width, size, profileAvatarPosition)' in geometry
    assert 'ready = reveal >= 1f && entry >= 1f && !photoTransition' in draw
    assert 'boolean useLiveAvatar = reveal >= 1f && !photoTransition' in draw
    assert 'float alpha = collapse * avatar.getAlpha() * photoAlpha;' in draw
    assert 'photoTransition ? geometry.centerX' in draw and 'photoTransition ? geometry.centerY' in draw
    assert 'entryElapsed = motion ? Math.min(.36f, entryElapsed + elapsed) : .36f' in draw
    assert 'collapseProgress(reveal) * entry' in draw
    assert 'entryElapsed = 0' in java_block(RENDERER, 'private void hideBodies()')
    assert 'entryElapsed' not in hide
    assert 'hideBodies()' in java_block(RENDERER, 'private void refresh()')
    assert 'hideBodies()' in java_block(RENDERER, 'public void setActive(boolean value)')
    assert 'hideBodiesForCollapse()' in java_block(RENDERER, 'public void setGeometry(')
    assert 'if (!hasRenderableSeals())' in draw
    assert 'geometry.fit(fitX, fitY, fitW, fitH' in draw
    assert 'Math.min(expandedBottom - dpf2(4), getHeight())' in draw
    assert 'collapseCoordinate(cx, geometry.centerX, body.x, collapse)' in draw
    assert 'collapseCoordinate(cy, geometry.centerY, body.y, collapse)' in draw
    assert 'radiusScale = .35f + .65f * collapse' in draw
    setter = java_block(RENDERER, 'public void setGeometry(')
    assert 'else if (reveal < 1f || photoTransition)' in setter and 'finishTouch(false, false)' in setter
    assert 'photoAlpha <= 0f) hideBodiesForCollapse()' in setter
    can_render = java_block(RENDERER, 'private boolean canRender()')
    assert 'photoAlpha > 0f' in can_render and 'avatar.isShown()' in can_render
    # The actual animation callback drives the geometry every frame.
    assert 'updateActionsPosition()' in java_block(PROFILE, 'private void setAvatarExpandProgress(')

def test_bubbles_tinted_and_drawn_below_unmodified_models():
    draw = java_block(RENDERER, 'protected void dispatchDraw(Canvas canvas)')
    assert draw.index('canvas.clipRect(left, top, right, bottom)') < draw.index('drawBubble(canvas, body,') < draw.index('super.dispatchDraw(canvas)')
    assert 'model.setScaleX(scale)' in draw and 'model.setScaleY(scale)' in draw
    color = java_block(RENDERER, 'private static int bubbleColor(')
    assert color.count('case ') == 11
    bubble = java_block(RENDERER, 'private void drawBubble(')
    assert 'canvas.translate(x, y)' in bubble and 'canvas.scale(scale, scale)' in bubble
    assert 'canvas.rotate(bubble.angle)' in bubble and 'bubble.along()' in bubble and 'bubble.across()' in bubble
    assert 'setAlpha(Math.round(72 * alpha))' in bubble
    assert 'geometry.resetBubbles()' in java_block(RENDERER, 'private void hideBodiesForCollapse()')

def test_seal_grab_uses_nft_press_scale_without_changing_physics():
    draw = java_block(RENDERER, 'protected void dispatchDraw(Canvas canvas)')
    assert '1f + .30f * press[i].set(i == held, !motion || !ready)' in draw
    assert 'model.getScaleX() * model.getWidth() / (2 * body.radius)' in draw
    assert 'geometry.step(bodies, count, held < 0 ? null : bodies[held]' in draw
    touch = java_block(RENDERER, 'public boolean dispatchTouchEvent(MotionEvent event)')
    assert 'getChildAt(index).setTranslationZ(dp(2))' in touch
    assert 'bodies[index].vx = bodies[index].vy = 0' in touch
    assert touch.index('held = index') < touch.index('invalidate();')
    finish = java_block(RENDERER, 'private void finishTouch(')
    assert 'held = -1' in finish and 'setTranslationZ(0)' in finish
    assert 'press[i].force(0f)' in java_block(RENDERER, 'private void hideBodiesForCollapse()')
    assert 'System.arraycopy(press' in java_block(RENDERER, 'private void refresh()')
    assert 'model.getWidth() * model.getScaleX() * .5f' in java_block(RENDERER, 'private int hit(')



def test_side_rail_reserves_only_for_real_seals_and_keeps_native_gifts():
    layout = java_block(PROFILE, 'private app.exteraless.badges.SealOrbitGeometry.SideLayout profileSealSideLayout(')
    assert 'sealOrbitView.hasSeals()' in layout and 'sideFits(width, density)' in layout
    header = java_block(PROFILE, 'private int getHeaderOnlyExtraHeight()')
    assert 'layout == null ? dp(134)' in header and 'profileSealGiftShelf()' in header
    geometry = java_block(PROFILE, 'private void updateActionsPosition()')
    assert 'orbitBottom -= profileSealGiftShelf()' in geometry and 'centeredTitleTop(newTop)' in geometry
    assert 'this::updateProfileAvatarPlacement' in PROFILE and 'giftsView.update();' in PROFILE
    draw = java_block(RENDERER, 'protected void dispatchDraw(Canvas canvas)')
    assert 'geometry.fitSide(left, top, right, fitBottom, wideRadius, count)' in draw
    assert 'wideOrbit ? body.x' in draw and 'wideOrbit ? body.y' in draw
    hit = java_block(RENDERER, 'private int hit(')
    assert 'model.getTranslationX()' in hit and 'model.getTranslationY()' in hit
