/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.exteragram.md at the root of the materialless repository.

*/

package app.exteraless.player;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.AnimationUtils;

import androidx.core.graphics.ColorUtils;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import org.telegram.messenger.Utilities;

import app.exteraless.appearance.MaterialMotion;

/**
 * Port of the pause-button progress from exteraGram's MiniPlayerUiHelper and Material3Tokens.
 * Upstream revision b4d852f48f2734a0bee1a74a0939be621612262a:
 * https://github.com/exteraSquad/exteraGram/blob/b4d852f48f2734a0bee1a74a0939be621612262a/TMessagesProj/src/main/java/com/exteragram/messenger/player/mini/MiniPlayerUiHelper.java
 * Modified for materialless's existing joined pin/voice panel, theme and lifecycle.
 */
public final class ExteraMiniPlayerProgress {
    public static final float RING_RADIUS_DP = 15f;
    private static final float RING_STROKE_DP = 2.5f;
    private static final float RING_GAP_DP = 2f;
    private static final float RING_TRACK_ALPHA = 0.3f;
    private static final float WAVE_AMPLITUDE_DP = 1f;
    private static final float WAVE_LENGTH_DP = 11f;
    private static final float WAVE_SPEED_DP = 7f;
    private static final float WAVE_STEP_DP = 1f;
    private static final float WAVE_RAMP = 0.1f;
    private static final long WAVE_MIN_FRAME_GAP_MS = 10;
    private static final float RESET_THRESHOLD = 0.02f;
    private static final float RESET_MIN_DROP = 0.05f;
    private static final long RESET_DURATION_MS = 400;

    private final View host;
    private final SpringAnimation waveSpring;
    private boolean hasDrawn;
    private int account = -1;
    private long dialogId;
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wavePath = new Path();
    private final RectF ringRect = new RectF();
    private float waveFactor;
    private float wavePhase;
    private long lastWaveFrame;
    private float lastProgress;
    private float displayedProgress;
    private float previousTarget;
    private float resetFrom;
    private long resetStart;
    private boolean playing;

    public ExteraMiniPlayerProgress(View host) {
        this.host = host;
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeCap(Paint.Cap.ROUND);
        ringPaint.setStrokeJoin(Paint.Join.ROUND);
        ringPaint.setStrokeWidth(dpf2(RING_STROKE_DP));
        // Material3Tokens.createSpring(EFFECTS_DAMPING, DEFAULT_SPATIAL_STIFFNESS,
        // MIN_VISIBLE_CHANGE, ...), upstream constants and spring implementation.
        waveSpring = new SpringAnimation(new FloatValueHolder(0f));
        waveSpring.setMinimumVisibleChange(1f / 500f);
        waveSpring.setSpring(new SpringForce(0f).setDampingRatio(1f).setStiffness(380f));
        waveSpring.addUpdateListener((animation, value, velocity) -> {
            waveFactor = Utilities.clamp01(value);
            host.invalidate();
        });
    }

    /** Keep the original cubic reset between consecutive tracks, but never across accounts/dialogs. */
    public void bind(int account, long dialogId) {
        if (this.account != account || this.dialogId != dialogId) {
            this.account = account;
            this.dialogId = dialogId;
            resetMotion();
        }
    }

    public void resetMotion() {
        waveSpring.cancel();
        playing = hasDrawn = false;
        waveFactor = wavePhase = lastProgress = displayedProgress = previousTarget = resetFrom = 0f;
        lastWaveFrame = resetStart = 0;
    }

    private void setPlaying(boolean playing, boolean animated) {
        if (this.playing == playing && (animated || waveFactor == (playing ? 1f : 0f))) {
            return;
        }
        this.playing = playing;
        lastWaveFrame = 0;
        if (animated && host.isAttachedToWindow()) {
            // Material3Tokens.animate, upstream implementation.
            waveSpring.cancel();
            waveSpring.setStartValue(waveFactor);
            waveSpring.getSpring().setFinalPosition(playing ? 1f : 0f);
            waveSpring.start();
        } else {
            waveSpring.cancel();
            waveFactor = playing ? 1f : 0f;
            host.invalidate();
        }
    }

    public void drawProgress(Canvas canvas, View playButton, float progress, int accentColor, boolean playing) {
        // Materialless lifecycle/reduced-motion adaptation; the drawing and reset
        // formulas below are the original MiniPlayerUiHelper implementation.
        final boolean animate = host.isAttachedToWindow() && host.isShown()
                && host.getWindowVisibility() == View.VISIBLE && MaterialMotion.enabled();
        setPlaying(playing && animate, animate && hasDrawn);
        hasDrawn = true;
        lastProgress = progress;
        if (!animate) {
            previousTarget = displayedProgress = Utilities.clamp01(progress);
            resetStart = 0;
        }
        final float opacity = playButton.getAlpha();
        final int ringTrackColor = ColorUtils.setAlphaComponent(accentColor, (int) (0xFF * RING_TRACK_ALPHA * opacity));
        accentColor = ColorUtils.setAlphaComponent(accentColor, Math.round(Color.alpha(accentColor) * opacity));
        final long frameTime = AnimationUtils.currentAnimationTimeMillis();
        final float target = Utilities.clamp01(lastProgress);
        if (target <= RESET_THRESHOLD && previousTarget - target >= RESET_MIN_DROP) {
            resetFrom = displayedProgress;
            resetStart = frameTime;
        }
        previousTarget = target;
        float resetValue = 0f;
        if (resetStart != 0) {
            final float t = (frameTime - resetStart) / (float) RESET_DURATION_MS;
            if (t >= 1f) {
                resetStart = 0;
            } else {
                final float inverse = 1f - Math.max(0f, t);
                resetValue = resetFrom * inverse * inverse * inverse;
            }
        }
        displayedProgress = Math.max(target, resetValue);
        if (resetStart != 0 && host.isShown()) {
            host.postInvalidateOnAnimation();
        }
        if (playButton.getVisibility() != View.VISIBLE || playButton.getWidth() == 0) {
            return;
        }
        final float cx = playButton.getX() + playButton.getWidth() / 2f;
        final float cy = playButton.getY() + playButton.getHeight() / 2f;
        final float radius = dpf2(RING_RADIUS_DP);
        final float stroke = dpf2(RING_STROKE_DP);
        final float p = displayedProgress;
        final float circumference = (float) (2 * Math.PI * radius);
        ringRect.set(cx - radius, cy - radius, cx + radius, cy + radius);
        if (p < 1f) {
            final float gap = p > 0f ? (dpf2(RING_GAP_DP) + stroke) / circumference * 360f : 0f;
            final float sweep = 360f * (1f - p) - gap * 2f;
            if (sweep > 0f) {
                ringPaint.setColor(ringTrackColor);
                canvas.drawArc(ringRect, -90f + 360f * p + gap, sweep, false, ringPaint);
            }
        }
        if (p <= 0f) {
            lastWaveFrame = 0;
            return;
        }
        final long now = AnimationUtils.currentAnimationTimeMillis();
        final boolean moving = this.playing && waveFactor > 0f;
        if (moving && lastWaveFrame != 0) {
            wavePhase = (wavePhase + (now - lastWaveFrame) / 1000f * WAVE_SPEED_DP / WAVE_LENGTH_DP * 2f * (float) Math.PI) % (2f * (float) Math.PI * 1000f);
        }
        lastWaveFrame = moving ? now : 0;
        final float ramp = p < WAVE_RAMP ? p / WAVE_RAMP : p > 1f - WAVE_RAMP ? (1f - p) / WAVE_RAMP : 1f;
        final float amplitude = dpf2(WAVE_AMPLITUDE_DP) * waveFactor * Utilities.clamp01(ramp);
        ringPaint.setColor(accentColor);
        if (amplitude < 0.25f) {
            canvas.drawArc(ringRect, -90f, 360f * p, false, ringPaint);
        } else {
            final float length = circumference * p;
            final float wavelength = dpf2(WAVE_LENGTH_DP);
            final float step = dpf2(WAVE_STEP_DP);
            final int count = Math.max(2, (int) Math.ceil(length / step));
            wavePath.rewind();
            for (int i = 0; i <= count; i++) {
                final float arc = length * i / count;
                final double angle = -Math.PI / 2 + arc / radius;
                final float r = radius + amplitude * (float) Math.sin(arc / wavelength * 2 * Math.PI + wavePhase);
                final float x = cx + r * (float) Math.cos(angle);
                final float y = cy + r * (float) Math.sin(angle);
                if (i == 0) {
                    wavePath.moveTo(x, y);
                } else {
                    wavePath.lineTo(x, y);
                }
            }
            canvas.drawPath(wavePath, ringPaint);
        }
        if (moving && host.isShown()) {
            host.postInvalidateDelayed(Math.max(0, now + WAVE_MIN_FRAME_GAP_MS - SystemClock.uptimeMillis()));
        }
    }

}
