"""Exercise the shared NFT spring/collision solver and the actual profile entry point."""
from pathlib import Path
import shutil
import re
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
    static void sideTargets(float d, int widthDp, int count) {
        float width=widthDp*d, l=12*d,r=width-l,top=3*d;
        float oldBottom=176*d, fullBottom=274*d, railBottom=152*d;
        float preferred=Math.max(24, Math.min(Math.max(72, Math.min(92,widthDp-248)),Math.max(24,widthDp-110)))*d;
        SealOrbitGeometry g=new SealOrbitGeometry(), old=new SealOrbitGeometry();
        check(g.fit(32*d,32*d,preferred,preferred,l,top,r,oldBottom,24*d,2*d,count));
        check(old.fit(32*d,32*d,preferred,preferred,l,top,r,oldBottom,24*d,2*d,count));
        float oldRadius=old.halfSize;
        g.setPlayfield(fullBottom, false, 12*d, railBottom, 2*d);
        check(g.halfSize==oldRadius && g.bottom==fullBottom);
        for(int frame=0;frame<750;frame++){
            double sec=frame*.016;
            for(int i=0;i<count;i++){
                check(g.targetX(sec,i,count)==old.targetX(sec,i,count));
                check(g.targetY(sec,i,count)==old.targetY(sec,i,count));
            }
        }
        g.setPlayfield(fullBottom, true, 12*d, railBottom, 2*d);
        check(g.halfSize==oldRadius && g.bottom==fullBottom);
        boolean differs=false;
        for(int frame=0;frame<750;frame++){
            double sec=frame*.016;
            for(int i=0;i<count;i++){
                float x=g.targetX(sec,i,count),y=g.targetY(sec,i,count);
                check(x>=l+oldRadius-0.01 && x<=r-oldRadius+0.01);
                check(y>=12*d+oldRadius-0.01 && y<=railBottom-oldRadius+0.01);
                differs|=Math.abs(x-old.targetX(sec,i,count))>d;
            }
        }
        check(differs);
        ProfileGiftOrbit.Body[] bodies=new ProfileGiftOrbit.Body[count];
        for(int i=0;i<count;i++)bodies[i]=new ProfileGiftOrbit.Body();
        g.step(bodies,count,null,0,0,true);
        // Drag well outside the automatic trajectory, across the identity,
        // primary actions and to the actual bottom (Gram/music pill).
        ProfileGiftOrbit.Body held=bodies[0];
        for(float x:new float[]{l+oldRadius,width/2,r-oldRadius}) {
            for(float y:new float[]{top+oldRadius,oldBottom,fullBottom-oldRadius}) {
                held.x=x;held.y=y;
                g.step(bodies,count,held,0,.016f,true);
                check(Math.abs(held.x-x)<.02 && Math.abs(held.y-y)<.02);
                check(held.radius==oldRadius);
            }
        }
        float prev=held.y;
        for(int frame=0;frame<150;frame++)g.step(bodies,count,null,frame*.016,.016f,true);
        check(held.y<prev-10*d);
    }
    public static void main(String[] args) {
        for(float d:new float[]{1,1.25f,2,2.75f,3.5f})for(int w:new int[]{240,296,360,412,700})for(int count=1;count<=8;count++)sideTargets(d,w,count);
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
            check(position>=actualCenter && position<=actualCenter+100);
            if(step>0) check(progress>=SealOrbitGeometry.collapseProgress((step-1)/100f));
            if(step<=30) check(Math.abs(position-actualCenter)<.001f);
            if(step==100) check(Math.abs(position-actualCenter-100)<.001f);
            for (float dx : new float[]{-180,-50,0,50,180}) {
                float x=SealOrbitGeometry.collapseCoordinate(actualCenter,210,210+dx,progress);
                check(Math.abs(x-actualCenter)<=Math.abs(dx)+.001f);
                float horizontal=SealOrbitGeometry.collapseXCoordinate(actualCenter,210,210+dx,progress);
                check(Math.abs(horizontal-actualCenter)>=Math.abs(x-actualCenter)-.001f);
                check(Math.abs(horizontal-actualCenter)<=Math.abs(dx)+.001f);
            }
            // Both radii contract at the lesser of the two center-axis scales,
            // so two separated elastic bodies can't overlap during collapse.
            float ax=SealOrbitGeometry.collapseXCoordinate(actualCenter,210,190,progress);
            float bx=SealOrbitGeometry.collapseXCoordinate(actualCenter,210,230,progress);
            check(bx-ax>=40*progress-.001f);
            check(SealOrbitGeometry.collapseClipTop(96,progress)<=96);
            if(progress>=.24f)check(SealOrbitGeometry.collapseOpacity(progress)==1);
            if(progress==0)check(SealOrbitGeometry.collapseOpacity(progress)==0);
            if(step>0)check(SealOrbitGeometry.collapseOpacity(progress)>=SealOrbitGeometry.collapseOpacity(SealOrbitGeometry.collapseProgress((step-1)/100f)));
        }
        // Entry is slow enough to remain visible, eased and exact at the endpoints.
        check(SealOrbitGeometry.entryProgress(0)==0 && SealOrbitGeometry.entryProgress(.36f)==1);
        for(int i=1;i<=360;i++) {
            float prev=SealOrbitGeometry.entryProgress((i-1)/1000f), next=SealOrbitGeometry.entryProgress(i/1000f);
            check(next>=prev && next-prev<.005f);
        }
        check(SealOrbitGeometry.entryProgress(.09f)<.2f && SealOrbitGeometry.entryProgress(.27f)>.8f);
        // Each seal starts its visual flight 55ms after the previous one.
        // Clocks use frame deltas, stop at one, and motion-off skips the effect.
        float[] clocks=new float[8];
        for (int i=0;i<8;i++) clocks[i]=SealOrbitGeometry.sealEntryStart(i);
        boolean oneAtATime=false;
        for (int f=0;f<=120;f++) {
            float last=1;
            for (int i=0;i<8;i++) {
                float prev=SealOrbitGeometry.sealEntryProgress(clocks[i]);
                clocks[i]=SealOrbitGeometry.advanceSealEntry(clocks[i],.008f,true);
                float next=SealOrbitGeometry.sealEntryProgress(clocks[i]);
                check(next>=prev && next<=last && next-prev<.04f);
                last=next;
                float mask=SealOrbitGeometry.avatarOcclusion(next);
                check(mask>=0 && mask<=1 && mask<=SealOrbitGeometry.avatarOcclusion(prev));
                if (next<=.78f) check(mask==1f);
                if (next==1f) check(mask==0f);
            }
            oneAtATime|=SealOrbitGeometry.sealEntryProgress(clocks[0])>0f
                    && SealOrbitGeometry.sealEntryProgress(clocks[7])==0f;
        }
        check(oneAtATime);
        for (float clock:clocks) check(SealOrbitGeometry.sealEntryProgress(clock)==1f);
        check(SealOrbitGeometry.sealEntryProgress(SealOrbitGeometry.advanceSealEntry(
                SealOrbitGeometry.sealEntryStart(7),0,false))==1f);
        // Returning towards the live moving avatar reverses occlusion too.
        check(SealOrbitGeometry.avatarOcclusion(0f)==1f);
        check(SealOrbitGeometry.avatarOcclusion(.9f)>0f && SealOrbitGeometry.avatarOcclusion(.9f)<1f);
        check(SealOrbitGeometry.avatarOcclusion(1f)==0f);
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
    assert 'previous.put(items.get(i).id(), i)' in refresh
    assert 'if (!keys.contains(items.get(i).id())) removeViewAt(i)' in refresh
    assert 'if (items.isEmpty() || updated.isEmpty()) hideBodies()' in refresh
    assert 'oldBodies[index]' in refresh and 'oldBubbles[index]' in refresh
    assert 'extera.invalidateHitState()' in refresh
    assert 'art = items.get(index).model()' in refresh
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
    assert 'sealOrbitView.setGeometry(newTop, expandedBottom,' in geometry
    assert '? 0f : calculateHeaderExtraDiff()' in geometry
    assert 'ExpressiveProfile.portraitLeft(width, size, profileAvatarPosition)' in geometry
    assert 'ready = reveal >= 1f && (!hasNft || entry >= 1f) && sealsReady && !photoTransition' in draw
    assert 'boolean useLiveAvatar = reveal >= 1f && !photoTransition' in draw
    assert 'model.setAlpha(SealOrbitGeometry.collapseOpacity(progress) * avatar.getAlpha() * photoAlpha)' in draw
    assert 'photoTransition ? geometry.centerX' in draw and 'photoTransition ? geometry.centerY' in draw
    assert 'entryElapsed = motion ? Math.min(.36f, entryElapsed + elapsed) : .36f' in draw
    assert 'float scrollProgress = SealOrbitGeometry.collapseProgress(reveal)' in draw
    assert 'float collapse = scrollProgress * entry' in draw
    assert 'sealProgress[i] = scrollProgress * progress' in draw
    assert 'entryElapsed = 0' in java_block(RENDERER, 'private void hideBodies()')
    assert 'entryElapsed' not in hide
    assert 'hideBodies()' in java_block(RENDERER, 'private void refresh()')
    assert 'hideBodies()' in java_block(RENDERER, 'public void setActive(boolean value)')
    assert 'hideBodiesForCollapse()' in java_block(RENDERER, 'public void setGeometry(')
    assert 'if (!hasRenderableSeals())' in draw
    assert 'geometry.fit(fitX, fitY, fitW, fitH' in draw
    assert 'Math.min(expandedBottom + dpf2(24), getHeight())' in draw
    assert 'collapseXCoordinate(cx, geometry.centerX, body.x, progress)' in draw
    assert 'collapseCoordinate(cy, geometry.centerY, body.y, progress)' in draw
    assert '2 * body.radius * progress' in draw
    setter = java_block(RENDERER, 'public void setGeometry(')
    assert 'else if (reveal < 1f || photoTransition)' in setter and 'finishTouch(false, false)' in setter
    assert 'photoAlpha <= 0f) hideBodiesForCollapse()' in setter
    assert 'bottom <= top' not in draw
    assert 'collapseClipTop(top, collapse)' in draw
    assert 'updateClassicRhythm(motion && collapse > 0f' in draw
    assert 'extera.getAvatarPulse() * SealOrbitGeometry.collapseProgress(reveal)' in java_block(RENDERER, 'public float getAvatarPulse()')
    assert 'motion && collapse > 0f' in (JAVA / 'app/exteraless/badges/ExteraSealOrbitRenderer.java').read_text()
    can_render = java_block(RENDERER, 'private boolean canRender()')
    assert 'photoAlpha > 0f' in can_render and 'avatar.isShown()' in can_render
    # The actual animation callback drives the geometry every frame.
    assert 'updateActionsPosition()' in java_block(PROFILE, 'private void setAvatarExpandProgress(')
    # Real close/open routes replay only when appropriate and don't replace
    # either physics solver, while the actual child and its shell share a mask.
    assert 'resetSealEntry()' in java_block(RENDERER, 'private void hideBodies()')
    assert 'oldEntryTimes[index]' in refresh
    assert 'SealOrbitGeometry.sealEntryStart(newSealIndex++)' in refresh
    assert 'clipBehindAvatar(canvas, hiddenAvatarPath' in draw
    draw_child = java_block(RENDERER, 'protected boolean drawChild(')
    assert 'sealProgress[index]' in draw_child
    assert 'photoTransition || ready' in draw_child
    mask = java_block(RENDERER, 'static void clipBehindAvatar(')
    assert 'shape.write(path,' in mask and 'Region.Op.DIFFERENCE' in mask
    assert 'if (mask <= 0f' in mask


def test_bubbles_tinted_and_drawn_below_unmodified_models():
    draw = java_block(RENDERER, 'protected void dispatchDraw(Canvas canvas)')
    assert draw.index('canvas.clipRect(left, SealOrbitGeometry.collapseClipTop(top, collapse), right, bottom)') < draw.index('drawBubble(canvas, body,') < draw.index('super.dispatchDraw(canvas)')
    assert 'model.setScaleX(scale)' in draw and 'model.setScaleY(scale)' in draw
    color = java_block(RENDERER, 'private static int bubbleColor(')
    kinds = java_block((JAVA / 'app/exteraless/badges/SupporterBadge.java').read_text(), 'public enum Kind')
    expected = set(re.findall(r'^        ([A-Z_]+)\(', kinds, re.M))
    assert set(re.findall(r'case ([A-Z_]+) ->', color)) == expected
    assert {'END_CRYSTAL', 'TOTEM', 'SKIPPY', 'GOLDEN_APPLE'} <= expected
    bubble = java_block(RENDERER, 'private void drawBubble(')
    assert 'canvas.translate(x, y)' in bubble and 'canvas.scale(scale, scale)' in bubble
    assert 'canvas.rotate(bubble.angle)' in bubble and 'bubble.along()' in bubble and 'bubble.across()' in bubble
    assert 'setAlpha(Math.round(72 * alpha))' in bubble
    assert 'geometry.resetBubbles()' in java_block(RENDERER, 'private void hideBodiesForCollapse()')

def test_seal_grab_uses_nft_press_scale_without_changing_physics():
    draw = java_block(RENDERER, 'protected void dispatchDraw(Canvas canvas)')
    assert '1f + .30f * press[i].set(i == held, !motion || !ready)' in draw
    assert 'getChildAt(i).getScaleX() * getChildAt(i).getWidth() / (2 * body.radius)' in draw
    assert 'geometry.step(bodies, count, held < 0 ? null : bodies[held]' in draw
    touch = java_block(RENDERER, 'public boolean dispatchTouchEvent(MotionEvent event)')
    assert 'getChildAt(index).setTranslationZ(dp(2))' in touch
    assert 'bodies[index].vx = bodies[index].vy = 0' in touch
    assert touch.index('held = index') < touch.index('invalidate();')
    finish = java_block(RENDERER, 'private void finishTouch(')
    assert 'held = -1' in finish and 'setTranslationZ(0)' in finish
    assert 'press[i].force(0f)' in java_block(RENDERER, 'private void hideBodiesForCollapse()')
    assert 'oldPress[index]' in java_block(RENDERER, 'private void refresh()')
    assert 'model.getWidth() * model.getScaleX() * .5f' in java_block(RENDERER, 'private int hit(')



def test_only_idle_route_changes_and_full_main_card_is_draggable():
    size = java_block(PROFILE, 'private float profileAvatarSize(')
    assert 'ExpressiveProfile.avatarSize(width)' in size
    assert 'profileSealSideLayout' not in PROFILE
    header = java_block(PROFILE, 'private int getHeaderOnlyExtraHeight()')
    assert 'lerp(dp(134), ExpressiveProfile.centeredHeaderHeight(), profileCenteredAmount())' in header
    position = java_block(PROFILE, 'private void updateActionsPosition()')
    assert 'profileAvatarPosition != BuiltInFeatures.AVATAR_CENTER' in position
    assert 'cardBottom = newTop + extraHeight + searchTransitionOffset' in position
    assert 'expandedCardBottom = newTop + getHeaderExtraHeight() + searchTransitionOffset' in position
    assert 'centeredTitleTop' not in position
    assert 'giftsView.update();' in PROFILE
    draw = java_block(RENDERER, 'protected void dispatchDraw(Canvas canvas)')
    assert 'geometry.fit(fitX, fitY, fitW, fitH' in draw
    assert 'geometry.setPlayfield(Math.min(expandedCardBottom, getHeight()), sideAvatar' in draw
    assert 'Math.min(cardBottom, getHeight())' in draw
    assert 'Math.min(cardBottom, getHeight())' in java_block(RENDERER, 'private int hit(')
    physics = (JAVA / 'app/exteraless/badges/SealOrbitGeometry.java').read_text()
    assert 'stepSide' not in physics and 'body.advance(targetX(time, i, count), targetY(time, i, count), dt)' in physics
