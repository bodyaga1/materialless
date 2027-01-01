package app.exteraless.player;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;

public class WavySeekBar extends View {

    public interface Delegate {
        void onSeekStart();

        void onSeekMove(float progress);

        void onSeekEnd(float progress, boolean commit);
    }

    private static final float TAU = (float) (Math.PI * 2);

    private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private Delegate delegate;
    private float progress;
    private float dragProgress;
    private boolean dragging;
    private boolean playing;
    private float amplitude;
    private float phase;
    private long lastFrame;
    private boolean frozen;
    private boolean materialWave;
    private static final long SEEK_DURATION_MS = 180;
    private static final long MESSAGE_TRANSITION_MS = 260;
    private boolean animateNextSeek, seekAnimating, tapPending, messageTransition;
    private boolean hasRenderedProgress, pendingMessageTarget;
    private float seekFrom, tapFrom, downX, lastRenderedProgress;
    private long seekStart;
    private final int touchSlop;
    private float maxAmplitude = dp(4);
    private float wavelengthDp = 34f;
    private float phaseSpeed = 6f;

    /** Material 3 determinate progress metrics, while retaining the existing
     * player's legacy wave configuration for all other callers. */
    public void useMaterialWave() {
        materialWave = true;
        maxAmplitude = dp(3);
        wavelengthDp = 40f;
        phaseSpeed = TAU * 15f / wavelengthDp;
        invalidate();
    }

    public WavySeekBar(Context context) {
        super(context);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        wavePaint.setStyle(Paint.Style.STROKE);
        wavePaint.setStrokeWidth(dp(4));
        wavePaint.setStrokeCap(Paint.Cap.ROUND);
        wavePaint.setStrokeJoin(Paint.Join.ROUND);
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(dp(4));
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    public void setDelegate(Delegate delegate) {
        this.delegate = delegate;
    }

    public void setColors(int active, int inactive) {
        wavePaint.setColor(active);
        fillPaint.setColor(active);
        trackPaint.setColor(inactive);
        invalidate();
    }

    public void setFrozen(boolean value) {
        if (frozen == value) {
            return;
        }
        frozen = value;
        lastFrame = 0;
        if (value) {
            clearSeekAnimation();
            hasRenderedProgress = false;
        } else invalidate();
    }

    public void setMaxAmplitude(float px) {
        maxAmplitude = px;
        invalidate();
    }

    private static float clampProgress(float value) {
        return Float.isNaN(value) ? 0f : Math.max(0f, Math.min(1f, value));
    }

    public void animateNextSeek() {
        animateNextSeek = materialWave && !dragging;
    }

    public void cancelNextSeekAnimation() {
        animateNextSeek = false;
    }

    private void clearSeekAnimation() {
        animateNextSeek = false;
        seekAnimating = false;
        tapPending = false;
        messageTransition = false;
        pendingMessageTarget = false;
    }

    public void resetProgress(float value) {
        clearSeekAnimation();
        progress = clampProgress(value);
        invalidate();
    }

    /**
     * Bind another voice note without using a stale playback notification as
     * the visual starting point. In particular MediaController can publish a
     * reset of the old note synchronously before publishing the new note.
     */
    public void bindMessageProgress(float value) {
        long now = SystemClock.elapsedRealtime();
        final boolean wasRendered = hasRenderedProgress;
        final float from = wasRendered ? lastRenderedProgress : renderedProgress(now);
        // Release the old pointer with commit=false before adopting another note.
        cancelDrag();
        clearSeekAnimation();
        if (wasRendered) {
            beginSeek(from, value, now);
            messageTransition = seekAnimating;
            // A just-bound note may publish its saved fraction only after the
            // player becomes ready, including when both initial positions are zero.
            pendingMessageTarget = canAnimateSeek();
        } else {
            // The first appearance of the player, or a hidden/downloaded view.
            resetProgress(value);
        }
    }

    private boolean canAnimateSeek() {
        return materialWave && !frozen && app.exteraless.appearance.MaterialMotion.enabled();
    }

    private void beginSeek(float from, float target, long now) {
        progress = clampProgress(target);
        messageTransition = false;
        pendingMessageTarget = false;
        seekFrom = from;
        seekStart = now;
        seekAnimating = canAnimateSeek() && Math.abs(progress - from) > .0001f;
        invalidate();
    }

    /** The thumb and elapsed wave interpolate together, while progress stays
     * the authoritative position used by time, accessibility and playback. */
    private float renderedProgress(long now) {
        if (dragging) return tapPending ? tapFrom : dragProgress;
        if (!seekAnimating || !canAnimateSeek()) {
            seekAnimating = false;
            messageTransition = false;
            return progress;
        }
        long duration = messageTransition ? MESSAGE_TRANSITION_MS : SEEK_DURATION_MS;
        float t = Math.max(0f, Math.min(1f, (now - seekStart) / (float) duration));
        if (t >= 1f) {
            seekAnimating = false;
            messageTransition = false;
            return progress;
        }
        float remaining = 1f - t;
        // A message switch starts and ends at rest; direct seeking keeps its
        // existing responsive fast-out feel.
        float eased = messageTransition ? t * t * (3f - 2f * t)
                : 1f - remaining * remaining * remaining;
        return seekFrom + (progress - seekFrom) * eased;
    }

    public void setProgress(float value) {
        value = clampProgress(value);
        if (dragging) return;
        if (animateNextSeek) {
            animateNextSeek = false;
            if (progress == value) return; // repeated taps at a boundary don't restart the morph
            long now = SystemClock.elapsedRealtime();
            beginSeek(renderedProgress(now), value, now);
        } else if (progress != value) {
            // A reset of the old message may arrive before the new message's
            // bind. A late resume fraction can also change the destination
            // substantially during the morph. Rebase those discontinuities
            // from the last drawn frame instead of replacing its position.
            boolean rebase = materialWave && (value == 0f && progress > 0f
                    || (pendingMessageTarget || messageTransition && seekAnimating) && Math.abs(progress - value) > .05f);
            pendingMessageTarget = false;
            if (rebase) {
                long now = SystemClock.elapsedRealtime();
                beginSeek(hasRenderedProgress ? lastRenderedProgress : renderedProgress(now), value, now);
                messageTransition = seekAnimating;
            } else {
                // Ordinary playback ticks track the real target, including
                // ticks received while an animated transition is running.
                progress = value;
                invalidate();
            }
        }
    }

    public float getProgress() {
        return dragging ? dragProgress : progress;
    }

    public void setPlaying(boolean value) {
        if (playing != value) {
            playing = value;
            lastFrame = 0;
            invalidate();
        }
    }

    public boolean isDragging() {
        return dragging;
    }

    private float left() {
        return dp(3);
    }

    private float right() {
        return getWidth() - dp(3);
    }

    private float progressAt(float x) {
        float w = right() - left();
        if (w <= 0) {
            return 0;
        }
        return Math.max(0f, Math.min(1f, (x - left()) / w));
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                tapFrom = renderedProgress(SystemClock.elapsedRealtime());
                clearSeekAnimation();
                tapPending = canAnimateSeek();
                dragging = true;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                dragProgress = progressAt(event.getX());
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                if (delegate != null) {
                    delegate.onSeekStart();
                    delegate.onSeekMove(dragProgress);
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    if (tapPending && Math.abs(event.getX() - downX) > touchSlop) tapPending = false;
                    dragProgress = progressAt(event.getX());
                    if (delegate != null) {
                        delegate.onSeekMove(dragProgress);
                    }
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    boolean tap = tapPending && Math.abs(event.getX() - downX) <= touchSlop;
                    dragging = false;
                    tapPending = false;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    float value = progressAt(event.getX());
                    if (tap) beginSeek(tapFrom, value, SystemClock.elapsedRealtime());
                    else progress = value;
                    if (delegate != null) {
                        delegate.onSeekEnd(progress, true);
                    }
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                cancelDrag();
                return true;
        }
        return super.onTouchEvent(event);
    }

    void cancelDrag() {
        if (!dragging) return;
        dragging = false;
        clearSeekAnimation();
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        if (delegate != null) delegate.onSeekEnd(progress, false);
        invalidate();
    }

    @Override public void setEnabled(boolean enabled) {
        if (!enabled) {
            // Downloading can temporarily hide/disable the seek control.
            // Revoke touch ownership, but keep the message's visual binding.
            cancelDrag();
            cancelNextSeekAnimation();
        } else if (!isEnabled() && hasRenderedProgress && materialWave && !frozen) {
            // When the transfer plate gives way to the waveform, time may
            // have elapsed off-screen. Start from the last visible thumb.
            beginSeek(lastRenderedProgress, progress, SystemClock.elapsedRealtime());
            messageTransition = seekAnimating;
            pendingMessageTarget = canAnimateSeek();
        }
        super.setEnabled(enabled);
    }

    @Override protected void onDetachedFromWindow() {
        cancelDrag();
        clearSeekAnimation();
        hasRenderedProgress = false;
        lastFrame = 0;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        boolean motion = app.exteraless.appearance.MaterialMotion.enabled();
        long now = SystemClock.elapsedRealtime();
        float dt = frozen ? 0f : lastFrame == 0 ? 0.016f : Math.min(0.05f, (now - lastFrame) / 1000f);
        lastFrame = frozen ? 0 : now;
        float targetAmp = playing && motion ? maxAmplitude : 0f;
        if (!motion) amplitude = 0;
        amplitude += (targetAmp - amplitude) * (1f - (float) Math.pow(0.85, dt / 0.04f));
        if (Math.abs(amplitude - targetAmp) < dpf2(0.05f)) {
            amplitude = targetAmp;
        }
        if (amplitude > 0f) {
            phase = (phase + phaseSpeed * dt) % TAU;
        }

        float cy = getHeight() / 2f;
        float left = left();
        float right = right();
        float p = renderedProgress(now);
        if (!frozen) {
            lastRenderedProgress = p;
            hasRenderedProgress = true;
        }
        float thumbW = dragging ? dp(3) : dp(5);
        float x = left + p * (right - left);
        float gap = dp(6);
        float waveEnd = x - gap - thumbW / 2f;
        float lambda = dp(wavelengthDp);
        float step = dp(2);
        if (waveEnd > left) {
            path.rewind();
            boolean first = true;
            for (float px = left; ; px += step) {
                boolean last = px >= waveEnd;
                float cx = last ? waveEnd : px;
                float y = cy + amplitude * (float) Math.sin(TAU * cx / lambda + phase);
                if (first) {
                    path.moveTo(cx, y);
                    first = false;
                } else {
                    path.lineTo(cx, y);
                }
                if (last) {
                    break;
                }
            }
            canvas.drawPath(path, wavePaint);
        }
        float stopX = right - dp(1);
        float restX = Math.min(stopX, x + thumbW / 2f + gap);
        if (restX < stopX) {
            canvas.drawLine(restX, cy, stopX, cy, trackPaint);
        }
        canvas.drawCircle(stopX, cy, dp(2), fillPaint);
        rect.set(x - thumbW / 2f, cy - dp(14), x + thumbW / 2f, cy + dp(14));
        canvas.drawRoundRect(rect, dpf2(1.5f), dpf2(1.5f), fillPaint);

        if (!frozen && (seekAnimating || amplitude > 0f || targetAmp != amplitude)) {
            postInvalidateOnAnimation();
        } else {
            lastFrame = 0;
        }
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0, 100, getProgress() * 100f));
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (!isEnabled() || dragging) return false;
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            float value = Math.max(0f, Math.min(1f, progress + (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 0.05f : -0.05f)));
            long now = SystemClock.elapsedRealtime();
            beginSeek(renderedProgress(now), value, now);
            if (delegate != null) {
                delegate.onSeekEnd(value, true);
            }
            invalidate();
            return true;
        }
        return super.performAccessibilityAction(action, arguments);
    }
}
