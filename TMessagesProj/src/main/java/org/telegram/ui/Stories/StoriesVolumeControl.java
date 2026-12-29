package org.telegram.ui.Stories;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.AudioManager;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewParent;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;

import app.exteraless.settingslist.ExpressiveStyle;

public class StoriesVolumeControl extends View {

    static final int HEIGHT_DP = 7;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF segment = new RectF();
    private final float[] storyEdges = new float[4];
    private final int accent, track;
    private boolean material, hasStoryBounds;
    private float storyLeft, storyRight;

    boolean isVisible;
    public StoriesVolumeControl(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        final ExpressiveStyle tones = ExpressiveStyle.media(resourcesProvider);
        accent = tones.primary;
        track = ExpressiveStyle.mix(tones.surface, tones.primary, .40f);
    }

    /** Map the real story line endpoints through the page, pager and any viewer
     * scaling. Do not assume the selected page fills the window (e.g. landscape). */
    void alignTo(PeerStoriesView peer) {
        if (peer == null || peer.storyContainer.getMeasuredWidth() <= 0) {
            if (hasStoryBounds) {
                hasStoryBounds = false;
                invalidate();
            }
            return;
        }
        final boolean useMaterial = peer.useMaterialStoryLayout();
        final View story = peer.storyContainer;
        final float inset = StoryLinesDrawable.horizontalInset(useMaterial);
        storyEdges[0] = inset;
        storyEdges[1] = 0f;
        storyEdges[2] = story.getMeasuredWidth() - inset;
        storyEdges[3] = 0f;
        if (storyEdges[2] <= storyEdges[0] || !mapStoryEdges(story, getParent(), storyEdges)) {
            if (hasStoryBounds) {
                hasStoryBounds = false;
                invalidate();
            }
            return;
        }
        final float left = Math.min(storyEdges[0], storyEdges[2]) - getX();
        final float right = Math.max(storyEdges[0], storyEdges[2]) - getX();
        setTranslationY(storyEdges[1] - getTop() - getMeasuredHeight() - dp(2));
        if (!hasStoryBounds || material != useMaterial || storyLeft != left || storyRight != right) {
            hasStoryBounds = true;
            material = useMaterial;
            storyLeft = left;
            storyRight = right;
            invalidate();
        }
    }

    private static boolean mapStoryEdges(View child, ViewParent ancestor, float[] points) {
        while (child != ancestor) {
            if (!(child.getParent() instanceof View)) return false;
            final View parent = (View) child.getParent();
            child.getMatrix().mapPoints(points);
            for (int i = 0; i < points.length; i += 2) {
                points[i] += child.getLeft() - parent.getScrollX();
                points[i + 1] += child.getTop() - parent.getScrollY();
            }
            child = parent;
        }
        return true;
    }

    Runnable hideRunnable = new Runnable() {
        @Override
        public void run() {
            isVisible = false;
            invalidate();
        }
    };
    AnimatedFloat progressToVisible = new AnimatedFloat(this);
    AnimatedFloat volumeProgress = new AnimatedFloat(this);

    float currentProgress;

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            adjustVolume(true);
            return true;
        } else if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            adjustVolume(false);
            return true;
        }

        return super.onKeyDown(keyCode, event);
    }

    // unmutes only if muted
    public void unmute() {
        AudioManager audioManager = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
        int maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int minVolume = 0;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            minVolume = audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC);
        }
        int currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (currentVolume <= minVolume) {
            adjustVolume(true);
        } else if (!isVisible) {
            currentProgress = currentVolume / (float) maxVolume;
            volumeProgress.set(currentProgress, true);
            isVisible = true;
            invalidate();
            AndroidUtilities.cancelRunOnUIThread(hideRunnable);
            AndroidUtilities.runOnUIThread(hideRunnable, 2000);
        }
    }

    private void adjustVolume(boolean increase) {
        AudioManager audioManager = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
        int maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);

        int step = (int) Math.max(1, maxVolume / 15f);

        if (increase) {
            currentVolume += step;
            if (currentVolume > maxVolume) {
                currentVolume = maxVolume;
            }
        } else {
            currentVolume -= step;
            if (currentVolume < 0) {
                currentVolume = 0;
            }
        }


        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, currentVolume, 0);
        currentProgress = currentVolume / (float) maxVolume;
        if (!isVisible) {
            volumeProgress.set(currentProgress, true);
        }
        invalidate();
        isVisible = true;
        AndroidUtilities.cancelRunOnUIThread(hideRunnable);
        AndroidUtilities.runOnUIThread(hideRunnable, 2000);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        final float progress = clamp01(volumeProgress.set(currentProgress));
        final float alpha = progressToVisible.set(isVisible ? 1 : 0);
        if (!hasStoryBounds || alpha <= 0f || storyRight <= storyLeft) {
            return;
        }
        // Volume is a level, not playback: retain a straight track and indicator
        // throughout the existing level and fade animations.
        drawVolume(canvas, storyLeft, storyRight, progress, alpha, material,
                material && LocaleController.isRTL);
    }

    private static float clamp01(float progress) {
        return Float.isNaN(progress) ? 0f : Math.max(0f, Math.min(1f, progress));
    }

    private void drawVolume(Canvas canvas, float left, float right, float progress, float alpha,
                            boolean material, boolean rtl) {
        final float height = dpf2(material ? 4.5f : 2f);
        final float center = getMeasuredHeight() - dpf2(material ? 3.5f : 1f);
        final float end = left + (right - left) * progress;
        final int save = canvas.save();
        if (rtl) {
            canvas.translate(left + right, 0f);
            canvas.scale(-1f, 1f);
        }
        if (material) {
            // M3 determinate linear indicator: the gap is one stroke wide and
            // the remaining track ends in a contrasting stop dot.
            final float gap = Math.min(height, (right - left) * Math.min(progress, 1f - progress) * .75f);
            final float trackStart = end + gap / 2f;
            drawSegment(canvas, trackStart, right, center, height, track, alpha);
            drawSegment(canvas, left, end - gap / 2f, center, height, accent, alpha);
            // Keep the stop indicator inside the track as it shrinks to zero.
            final float stopRadius = Math.min(height / 2f, (right - trackStart) / 2f);
            if (stopRadius > 0f) {
                paint.setColor(accent);
                paint.setAlpha(Math.round(255f * clamp01(alpha)));
                canvas.drawCircle(right - stopRadius, center, stopRadius, paint);
            }
        } else {
            drawSegment(canvas, left, end, center, height, Color.WHITE, alpha);
        }
        canvas.restoreToCount(save);
    }

    private void drawSegment(Canvas canvas, float left, float right, float center, float height,
                             int color, float alpha) {
        if (right <= left) return;
        paint.setColor(color);
        paint.setAlpha(Math.round(255f * clamp01(alpha)));
        segment.set(left, center - height / 2f, right, center + height / 2f);
        final float radius = Math.min(height, right - left) / 2f;
        canvas.drawRoundRect(segment, radius, radius, paint);
    }

    public void hide() {
        AndroidUtilities.cancelRunOnUIThread(hideRunnable);
        hideRunnable.run();
    }
}
