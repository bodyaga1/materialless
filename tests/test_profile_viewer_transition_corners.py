"""ProfilePhotoViewer's animated and settled square card must meet without a corner jump."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

UI = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'


def test_avatar_viewer_transition_route():
    profile = (UI / 'ProfileActivity.java').read_text()
    viewer = (UI / 'PhotoViewer.java').read_text()
    clip = (UI / 'Components/ClippingImageView.java').read_text()

    # Real user/chat profile tap/swipe provider, including a video avatar.
    avatar = java_block(profile, 'private void openAvatar(boolean ignoreDragging)')
    assert avatar.count('openPhotoWithVideo(fileLocation, carouselImageLocation, videoLocation, provider)') == 2
    path = java_block(viewer, 'public boolean openPhotoWithVideo(final TLRPC.FileLocation fileLocation, ImageLocation imageLocation, ImageLocation videoLocation,')
    assert 'openPhoto(' in path

    opening = java_block(viewer, 'public boolean openPhoto(final MessageObject messageObject, final TLRPC.FileLocation fileLocation,')
    assert 'if (useMaterialProfileViewer()) {\n                            setProfileTransitionCard(animatingImageViews[i], scale, false);' in opening
    assert opening.index('setProfileTransitionCard(animatingImageViews[i], scale, false)') < opening.index('animatingImageViews[i].setAnimationProgress(0)')
    assert 'if (useMaterialProfileViewer() && scale <= 1.001f)' in viewer
    assert 'setProfileTransitionCard(animatingImageViews[i], scale2, object == null)' in viewer
    assert 'image.setAnimationProgress(0f)' in viewer
    assert 'profileMediaRadius(size)' in java_block(viewer, 'private void drawProfileMediaCard(')
    assert 'canvas.clipPath(profileMediaPlatePath)' in java_block(viewer, 'private void drawProfileMediaCard(')

    # Clip both shader-rounded and unrounded source thumbnails, before the bitmap draw.
    draw = java_block(clip, 'public void onDraw(Canvas canvas)')
    assert draw.index('canvas.save()') < draw.index('clipTransitionCard(canvas)') < draw.index('if (needRadius)')


def test_reverse_profile_viewer_uses_live_photo_target():
    profile = (UI / 'ProfileActivity.java').read_text()
    viewer = (UI / 'PhotoViewer.java').read_text()
    clip = (UI / 'Components/ClippingImageView.java').read_text()
    provider = java_block(profile, 'public PhotoViewer.PlaceProviderObject getPlaceForPhoto(')
    closing = java_block(viewer, 'public void closePhoto(boolean animated, boolean fromEditMode)')
    assert 'if (!materialReturn && avatarContainer.getScaleX() > 0.96f && closing)' in provider
    assert 'if (materialReturn) return null;\n                        avatarsViewPager.setCurrentRealPosition' in provider
    assert 'if (!fromCarousel && (!matchesPrimary || carouselVisible)) return null;' in provider
    assert 'anchorView.isAttachedToWindow()' in provider and 'anchorView.getGlobalVisibleRect(new Rect())' in provider
    assert 'object.profileAvatarReturnShape = effectiveStudioShape()' in provider
    assert 'object.profileAvatarReturnBounds = new RectF(' in provider
    assert 'object.profileAvatarReturn = true' in provider
    assert 'object.thumb.release();' in provider
    assert 'getPlaceForPhoto(currentMessageObject, getFileLocation(currentFileLocation), currentIndex, true, true)' in closing
    assert 'final boolean materialProfileDismiss = useMaterialProfileViewer() && parentFragment instanceof ProfileActivity;' in closing
    assert 'if (profileAvatarReturn) armDeferredHide(object);' in closing
    assert 'setProfileReturnShape(object.profileAvatarReturnShape,' in closing
    assert 'object.viewX + drawRegion.left * object.scale' in closing
    assert 'object.viewY + drawRegion.top * object.scale' in closing
    assert 'clippingImageProgress >= .83f' in closing and 'isStillBound(object)' in closing
    assert 'if (object != null && !object.keepImageReceiverVisible && !profileAvatarReturn)' in closing
    assert 'if (object != null && (!object.profileAvatarReturn || isStillBound(object)))' in java_block(viewer, 'private void onPhotoClosed(')
    assert 'if (!materialProfileDismiss) {\n                        dismissAnimators.add(ObjectAnimator.ofFloat(animatingImageView, View.TRANSLATION_Y' in closing
    assert 'animatorSet.setDuration(profileAvatarReturn ? 320 : materialProfileDismiss ? 220 : 200)' in closing
    assert 'returnShape = -1;' in java_block(clip, 'public void setAnimationValues(')
    drawing = java_block(clip, 'public void onDraw(Canvas canvas)')
    assert drawing.index('clipTransitionCard(canvas)') < drawing.index('clipProfileReturnShape(canvas)') < drawing.index('if (needRadius)')


@pytest.mark.skipif(not shutil.which('java'), reason='JDK required')
def test_scaled_transition_masks_match_viewer_geometry(tmp_path):
    viewer = (UI / 'PhotoViewer.java').read_text()
    clip = (UI / 'Components/ClippingImageView.java').read_text()
    viewer_methods = '\n'.join(java_block(viewer, signature) for signature in (
        'private int profileMediaSize(', 'private float mediaFitScale(', 'private float profileMediaRadius(',
        'private void setProfileTransitionCard('))
    clip_methods = '\n'.join(java_block(clip, signature) for signature in (
        'public void setAnimationValues(', 'public void setTransitionCardClip(', 'private void clipTransitionCard(',
        'public void setProfileReturnShape(', 'private void clipProfileReturnShape('))
    probe = tmp_path / 'AvatarCardTransition.java'
    # Execute the production geometry and clipping code; Canvas just captures the requested path.
    probe.write_text('''
    class AvatarCardTransition {
        int vw = 390, vh = 844;
        boolean material = true;
        static int dp(int x) { return x; }
        boolean useMaterialProfileViewer() { return material; }
        int getContainerViewWidth() { return vw; }
        int getContainerViewHeight() { return vh; }
    ''' + viewer_methods + '''
        static class RectF {
            float left, top, right, bottom;
            void set(float l, float t, float r, float b) { left=l; top=t; right=r; bottom=b; }
            void set(RectF rect) { set(rect.left, rect.top, rect.right, rect.bottom); }
            boolean isEmpty() { return right<=left || bottom<=top; }
        }
        static class Path {
            enum Direction { CW }
            RectF bounds;
            float radius;
            float expand, collapse;
            int shape;
            void rewind() { bounds = null; }
            void addRoundRect(RectF rect, float rx, float ry, Direction direction) {
                bounds=rect; radius=rx; near(rx,ry);
            }
        }
        static class Canvas {
            Path path;
            void clipPath(Path p) { path=p; }
        }
        static class ProfileAvatarShape {
            static void write(Path path, int shape, float l, float t, float w, float h, float expand, float collapse) {
                path.bounds=new RectF(); path.bounds.set(l,t,l+w,t+h);
                path.shape=shape; path.expand=expand; path.collapse=collapse;
            }
        }
        static class ClippingImageView {
            float cardClipHalf, cardClipRadius, animationProgress;
            boolean staticCardClip, in, fade;
            float[][] animationValues;
            final RectF cardClipRect = new RectF();
            final Path cardClipPath = new Path();
            int returnShape = -1;
            float returnExpand, returnCollapse;
            final RectF returnBounds = new RectF();
            final Path returnPath = new Path();
            int w, h;
            ClippingImageView(int w, int h) { this.w=w; this.h=h; }
            int getWidth() { return w; }
            int getHeight() { return h; }
            void invalidate() {}
    ''' + clip_methods + '''
            Path frame(float progress) {
                animationProgress=progress;
                Canvas canvas = new Canvas();
                clipTransitionCard(canvas);
                return canvas.path;
            }
            Path portrait(float progress) {
                animationProgress=progress;
                Canvas canvas = new Canvas();
                clipProfileReturnShape(canvas);
                return canvas.path;
            }
        }
        static void check(boolean yes) { if (!yes) throw new AssertionError(); }
        static void near(float a, float b) { if (Math.abs(a-b) > 0.0003f) throw new AssertionError(a+" != "+b); }
        void endpoint(ClippingImageView image, float progress, float fit) {
            Path p=image.frame(progress);
            check(p != null);
            int size=profileMediaSize(vw, vh);
            near((p.bounds.right-p.bounds.left)*fit, size);
            near((p.bounds.bottom-p.bounds.top)*fit, size);
            near((p.bounds.right+p.bounds.left)/2, image.w/2f);
            near((p.bounds.bottom+p.bounds.top)/2, image.h/2f);
            near(p.radius*fit, profileMediaRadius(size));
        }
        void checkTransition(int w, int h) {
            ClippingImageView image=new ClippingImageView(w,h);
            float fit=mediaFitScale(vw,vh,w,h);
            float[][] values=new float[2][13];
            image.setAnimationValues(values,true,false);
            setProfileTransitionCard(image,fit,false);
            check(image.frame(0)==null); // exact source, not a new mask over it
            check(image.frame(.01f).radius>0);
            float early=image.frame(.5f).radius;
            check(image.frame(.99f).radius>early); // no square frame just before handoff
            endpoint(image,1f,fit);

            image.setAnimationValues(values,false,false);
            setProfileTransitionCard(image,fit,false);
            endpoint(image,0f,fit);
            check(image.frame(.5f).radius>0);
            check(image.frame(1f)==null); // exact return image

            image.setAnimationValues(values,false,false);
            setProfileTransitionCard(image,fit,true);
            endpoint(image,0f,fit);
            endpoint(image,1f,fit); // dismiss without an anchor keeps the same mask

            image.setAnimationValues(values,true,false); // reused for ordinary chat media
            check(image.frame(1f)==null);
        }
        void checkPortraitReturn() {
            ClippingImageView image=new ClippingImageView(100,120);
            float[][] values=new float[2][13];
            RectF visible=new RectF(); visible.set(9,20,91,100);
            image.setAnimationValues(values,false,false);
            image.setProfileReturnShape(6,visible,.2f,.15f);
            check(image.portrait(0f)==null);
            Path middle=image.portrait(.5f);
            near(middle.expand,.6f); near(middle.collapse,.075f);
            near(middle.bounds.left,4.5f); near(middle.bounds.bottom,110f);
            Path end=image.portrait(1f);
            check(end.shape==6); near(end.expand,.2f); near(end.collapse,.15f);
            near(end.bounds.left,9); near(end.bounds.top,20);
            near(end.bounds.right,91); near(end.bounds.bottom,100);
            image.setAnimationValues(values,true,false);
            check(image.portrait(1f)==null);
        }
        public static void main(String[] args) {
            AvatarCardTransition v=new AvatarCardTransition();
            v.checkTransition(1000,1000);
            v.checkTransition(17,17); // tiny thumbnails still need precise, fractional local radii
            v.checkTransition(380,640); // don't round the inner corners of letterboxed videos
            v.checkTransition(640,380);
            v.vw=844;v.vh=390;
            v.checkTransition(500,500);
            v.vw=5;v.vh=5;
            v.checkTransition(500,500); // radius must also respect half of the very small card
            v.checkPortraitReturn();
        }
    }
    ''')
    subprocess.run([shutil.which('java'), str(probe)], check=True, timeout=30)
