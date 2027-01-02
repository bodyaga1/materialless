package app.exteraless.player;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.os.SystemClock;
import android.view.ViewGroup;

import org.telegram.messenger.R;

public class ControlsRow extends ViewGroup implements MorphButton.PressListener {

    public final MorphButton shuffle;
    public final MorphButton prev;
    public final MorphButton play;
    public final MorphButton next;
    public final MorphButton repeat;
    private final MorphButton[] buttons;
    private MorphButton pressed;
    private boolean playing;
    private boolean voiceMode;
    private boolean shuffleOn;
    private boolean repeatOn;
    private float scale = 1f;
    private float userScale = 1f;
    private boolean modesVisible = true;
    private int measuredVoiceWidth;
    private long lastFrame;
    private boolean ticking;
    private final Runnable tick = this::tick;

    public ControlsRow(Context context) {
        super(context);
        shuffle = new MorphButton(context, PlayerIcon.stroke(PlayerIcon.SHUFFLE, 22));
        prev = new MorphButton(context, PlayerIcon.fill(PlayerIcon.PREV, 28));
        play = new MorphButton(context, PlayerIcon.fill(PlayerIcon.PLAY, 36));
        play.setAltIcon(PlayerIcon.fill(PlayerIcon.PAUSE, 36));
        next = new MorphButton(context, PlayerIcon.fill(PlayerIcon.NEXT, 28));
        repeat = new MorphButton(context, PlayerIcon.stroke(PlayerIcon.REPEAT, 22));
        shuffle.setAltIcon(PlayerIcon.stroke(PlayerIcon.REVERSE, 22));
        repeat.setAltIcon(PlayerIcon.stroke(PlayerIcon.ONCE, 22));
        buttons = new MorphButton[]{shuffle, prev, play, next, repeat};
        float[] widths = {48, 64, 88, 64, 48};
        float[] heights = {48, 64, 88, 64, 48};
        for (int i = 0; i < buttons.length; i++) {
            MorphButton b = buttons[i];
            b.width.snap(dp(widths[i]));
            b.baseHeight = dp(heights[i]);
            b.setPressListener(this);
            addView(b);
        }
        shuffle.setRadius(dp(24), false);
        repeat.setRadius(dp(24), false);
        prev.setRadius(dp(32), false);
        next.setRadius(dp(32), false);
        play.setRadius(dp(44), false);
    }

    @Override
    public boolean shouldDelayChildPressedState() {
        return false;
    }

    public void setStyle(float userScale, boolean modesVisible) {
        if (this.userScale == userScale && this.modesVisible == modesVisible) {
            return;
        }
        this.userScale = userScale;
        this.modesVisible = modesVisible;
        if (!voiceMode && !modesVisible) {
            shuffle.setPressed(false);
            repeat.setPressed(false);
        }
        shuffle.setVisibility(voiceMode || modesVisible ? VISIBLE : GONE);
        repeat.setVisibility(voiceMode || modesVisible ? VISIBLE : GONE);
        requestLayout();
    }

    /** Compact voice transport still uses the same spring and press redistribution.
     * Its playing pause target is wider, matching the expanded M3 player pill. */
    public void setVoiceMode() {
        voiceMode = true;
        // Reuse the two otherwise-hidden mode buttons as actual voice navigation.
        shuffle.setIcon(getContext().getDrawable(R.drawable.msg_voice_previous).mutate());
        repeat.setIcon(getContext().getDrawable(R.drawable.msg_voice_next).mutate());
        shuffle.setAltIcon(null);
        repeat.setAltIcon(null);
        shuffle.setVisibility(VISIBLE);
        repeat.setVisibility(VISIBLE);
        updateTargets(false);
        requestLayout();
    }

    public void setPlaying(boolean value, boolean animated) {
        playing = value;
        play.setAlt(value, animated);
        updateTargets(animated);
    }

    public void setModes(boolean shuffleActive, boolean reversed, boolean repeatActive, boolean repeatOne, boolean playOnce, boolean animated) {
        shuffleOn = shuffleActive || reversed;
        repeatOn = repeatActive || playOnce;
        shuffle.setAlt(reversed, animated);
        shuffle.setActive(shuffleOn, animated);
        repeat.setAlt(playOnce, animated);
        repeat.setActive(repeatOn, animated);
        repeat.setBadge(repeatOne ? "1" : null, animated);
        updateTargets(animated);
    }

    @Override
    public void onPressChanged(MorphButton button, boolean isPressed) {
        MorphButton previous = pressed;
        if (isPressed && button.isEnabled() && button.getVisibility() == VISIBLE) {
            pressed = button;
        } else if (pressed == button) {
            pressed = null;
            // Another finger may still be down on a sibling transport button.
            for (MorphButton sibling : buttons) {
                if (sibling != button && sibling.isPressed() && sibling.isEnabled()
                        && sibling.getVisibility() == VISIBLE) {
                    pressed = sibling;
                    break;
                }
            }
        }
        if (previous != pressed) updateTargets(true);
    }

    private void updateTargets(boolean animated) {
        animated &= isAttachedToWindow() && app.exteraless.appearance.MaterialMotion.enabled();
        if (voiceMode) {
            updateVoiceTargets(animated);
            return;
        }
        float prevW = pressed == prev ? 76 : pressed == play ? 58 : 64;
        float nextW = pressed == next ? 76 : pressed == play ? 58 : 64;
        float playRest = 88;
        float playW = pressed == play ? playRest + 12 : (pressed == prev || pressed == next) ? playRest - 8 : playRest;
        setWidth(prev, dp(prevW), animated);
        setWidth(next, dp(nextW), animated);
        setWidth(play, dp(playW), animated);
        prev.setRadius(dp(pressed == prev ? 18 : 32), animated);
        next.setRadius(dp(pressed == next ? 18 : 32), animated);
        play.setRadius(dp(pressed == play ? 20 : playing ? 28 : 44), animated);
        shuffle.setRadius(dp(shuffleOn ? 14 : 24), animated);
        repeat.setRadius(dp(repeatOn ? 14 : 24), animated);
        if (animated) {
            startTick();
        } else if (getWidth() > 0) {
            measureButtons();
            layoutButtons(getWidth(), getHeight());
        }
    }

    private void updateVoiceTargets(boolean animated) {
        // Paused play is round, playing pause is wide. Inner corners of the
        // paired transport buttons morph inwards without moving their hit areas.
        setWidth(play, dp((playing ? 84 : 64) + (pressed == play ? 6 : 0)), animated);
        shuffle.setRadius(dp(pressed == shuffle ? 18 : 34), dp(pressed == shuffle ? 18 : 7), animated);
        prev.setRadius(dp(pressed == prev ? 18 : 7), dp(pressed == prev ? 18 : 34), animated);
        next.setRadius(dp(pressed == next ? 18 : 34), dp(pressed == next ? 18 : 7), animated);
        repeat.setRadius(dp(pressed == repeat ? 18 : 7), dp(pressed == repeat ? 18 : 34), animated);
        play.setRadius(dp(pressed == play ? 40 : playing ? 27 : 40), animated);
        if (animated) {
            startTick();
        } else if (getWidth() > 0) {
            measureButtons();
            layoutButtons(getWidth(), getHeight());
        }
    }

    private void setWidth(MorphButton b, float w, boolean animated) {
        if (animated) {
            b.width.target = w;
        } else {
            b.width.snap(w);
        }
    }

    private void startTick() {
        if (!ticking) {
            ticking = true;
            lastFrame = 0;
            postOnAnimation(tick);
        }
    }

    private void tick() {
        long now = SystemClock.elapsedRealtime();
        float dt = lastFrame == 0 ? 0.016f : (now - lastFrame) / 1000f;
        lastFrame = now;
        boolean animating = false;
        for (MorphButton b : buttons) {
            animating |= b.width.step(dt);
        }
        if (getWidth() > 0) {
            measureButtons();
            layoutButtons(getWidth(), getHeight());
        } else {
            requestLayout();
        }
        if (animating) {
            postOnAnimation(tick);
        } else {
            ticking = false;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        pressed = null;
        for (MorphButton b : buttons) {
            if (b.isPressed()) b.setPressed(false);
        }
        removeCallbacks(tick);
        ticking = false;
        lastFrame = 0;
        // The last target may itself be the pressed width/radius. Recompute the
        // rest geometry instead of snapping to that stale target.
        updateTargets(false);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        if (voiceMode) {
            measuredVoiceWidth = width;
            scale = .8f;
            measureButtons();
            setMeasuredDimension(width, dp(64));
            return;
        }
        float base = modesVisible ? 312 : 232;
        scale = Math.max(0f, Math.min(userScale, (width - dp(16)) / (float) dp(base)));
        int height = Math.round(dp(88) * scale);
        measureButtons();
        setMeasuredDimension(width, height);
    }

    private void measureButtons() {
        if (voiceMode) {
            int[] dimensions = voiceWidths(measuredVoiceWidth, Math.round(play.width.value), dp(48), dp(58), dp(2), dp(8));
            for (MorphButton b : buttons) {
                b.scale = scale;
                b.measure(MeasureSpec.makeMeasureSpec(b == play ? dimensions[0] : dimensions[1], MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(dp(b == play ? 64 : 48), MeasureSpec.EXACTLY));
            }
            return;
        }
        for (MorphButton b : buttons) {
            b.scale = scale;
            int w = Math.max(1, Math.round(b.width.value * scale));
            int h = Math.max(1, Math.round(b.baseHeight * scale));
            b.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        layoutButtons(r - l, b - t);
    }

    /** Width, side width, pair gap, center gap. Compact screens lose whitespace before touch targets. */
    static int[] voiceWidths(int width, int desiredPlay, int min, int maxSide, int pairGap, int centerGap) {
        pairGap = Math.min(pairGap, Math.max(0, (width - 5 * min) / 4));
        centerGap = Math.min(centerGap, Math.max(0, (width - 5 * min - 2 * pairGap) / 2));
        int content = Math.max(0, width - 2 * (pairGap + centerGap));
        int center = Math.max(0, Math.min(desiredPlay, content >= 5 * min ? content - 4 * min : content / 5));
        int side = Math.max(0, Math.min(maxSide, (content - center) / 4));
        return new int[]{center, side, pairGap, centerGap};
    }

    private void layoutButtons(int width, int height) {
        if (voiceMode) {
            int[] dimensions = voiceWidths(width, Math.round(play.width.value), dp(48), dp(58), dp(2), dp(8));
            int total = dimensions[0] + 4 * dimensions[1] + 2 * (dimensions[2] + dimensions[3]);
            int x = (width - total) / 2;
            for (int i = 0; i < buttons.length; i++) {
                MorphButton b = buttons[i];
                int w = b.getMeasuredWidth(), h = b.getMeasuredHeight();
                int top = (height - h) / 2;
                b.layout(x, top, x + w, top + h);
                x += w + (i == 0 || i == 3 ? dimensions[2] : dimensions[3]);
            }
            return;
        }
        float total = 0;
        int count = 0;
        for (MorphButton button : buttons) {
            if (button.getVisibility() == GONE) {
                continue;
            }
            total += button.getMeasuredWidth();
            count++;
        }
        float gap;
        float x;
        if (modesVisible) {
            gap = (width - total) / Math.max(1f, count - 1f);
            x = 0;
        } else {
            gap = Math.min(dp(28) * scale, (width - total) / Math.max(1f, count - 1f));
            x = (width - total - gap * (count - 1)) / 2f;
        }
        for (MorphButton button : buttons) {
            if (button.getVisibility() == GONE) {
                continue;
            }
            int w = button.getMeasuredWidth();
            int h = button.getMeasuredHeight();
            int left = Math.round(x);
            int top = (height - h) / 2;
            button.layout(left, top, left + w, top + h);
            x += w + gap;
        }
    }
}
