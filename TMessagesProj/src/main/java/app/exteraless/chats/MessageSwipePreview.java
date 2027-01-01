package app.exteraless.chats;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.settingslist.ExpressiveStyle;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

/** A sample message using the same action column and gesture selector as the real message cell. */
public final class MessageSwipePreview extends LinearLayout {
    private final DemoView demo;
    private final TextView hint, play, status;
    private List<MessageSwipeAction> actions = List.of();
    private MessageSwipeAction displayedSelection;
    private boolean loop, reversed;

    public MessageSwipePreview(Context context, Theme.ResourcesProvider provider) {
        super(context);
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        setOrientation(VERTICAL);
        setPadding(dp(14), dp(10), dp(14), dp(4));
        demo = new DemoView(context, provider);
        addView(demo, ExpressiveStyle.row(LayoutParams.MATCH_PARENT, dp(172), 0, 0));

        status = ExpressiveStyle.label(context, "", 14, colors.primary, true);
        status.setGravity(Gravity.CENTER);
        status.setMinHeight(dp(24));
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(status, ExpressiveStyle.row(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, 0, 4));
        hint = ExpressiveStyle.label(context, "", 14, colors.secondary, false);
        addView(hint, ExpressiveStyle.row(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, 0, 6));

        play = ExpressiveStyle.label(context, getString(R.string.OEChatsSwipeDemo), 15,
                ExpressiveStyle.ink(colors.primary), true);
        play.setGravity(Gravity.CENTER);
        play.setPadding(dp(14), dp(8), dp(14), dp(8));
        play.setMinHeight(dp(48));
        play.setBackground(ExpressiveStyle.button(colors.primary, 24, 0));
        play.setFocusable(true);
        play.setOnClickListener(v -> demo.play());
        addView(play, ExpressiveStyle.row(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, 0, 10));
        refresh();
    }

    public void refresh() {
        refresh(MessageSwipeAction.enabled(), MessageSwipeAction.loop(), MessageSwipeAction.reversed());
    }

    /** Preview a staged configuration without applying it to the real swipe gesture. */
    public void refresh(List<MessageSwipeAction> stagedActions, boolean stagedLoop, boolean stagedReversed) {
        actions = List.copyOf(stagedActions);
        loop = stagedLoop;
        reversed = stagedReversed;
        demo.cancel();
        displayedSelection = null;
        boolean enabled = !actions.isEmpty();
        hint.setText(getString(enabled ? R.string.OEChatsSwipePreviewHint : R.string.OEChatsSwipePreviewDisabled));
        status.setText(enabled ? "" : getString(R.string.OEChatsSwipeEmpty));
        play.setEnabled(enabled);
        play.setAlpha(enabled ? 1f : .45f);
    }

    private void select(MessageSwipeAction action) {
        if (action != null && action != displayedSelection) {
            displayedSelection = action;
            status.setText(LocaleController.formatString(R.string.OEChatsSwipePreviewSelected, getString(action.titleRes)));
        }
    }

    private final class DemoView extends FrameLayout {
        private final TextView bubble;
        private final MessageSwipeActionsHelper helper;
        private final int slop;
        private float slide, downX, downY;
        private boolean tracking, touching;
        private ValueAnimator animator;

        DemoView(Context context, Theme.ResourcesProvider provider) {
            super(context);
            ExpressiveStyle colors = new ExpressiveStyle(provider);
            setBackground(ExpressiveStyle.shape(colors.surface, 28, 28));
            setClipChildren(true);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            helper = new MessageSwipeActionsHelper(this, provider);
            slop = ViewConfiguration.get(context).getScaledTouchSlop();

            int fill = Theme.getColor(Theme.key_chat_inBubble, provider);
            bubble = ExpressiveStyle.label(context, getString(R.string.OEChatsSwipePreviewMessage), 16,
                    Theme.getColor(Theme.key_chat_messageTextIn, provider), false);
            bubble.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            bubble.setPadding(dp(15), dp(12), dp(15), dp(12));
            bubble.setMinHeight(dp(64));
            bubble.setMaxLines(4);
            bubble.setBackground(ExpressiveStyle.shape(fill, 22, 22));
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT,
                    LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.LEFT);
            params.leftMargin = dp(16);
            params.rightMargin = dp(28);
            addView(bubble, params);
        }

        private float center() { return getHeight() / 2f; }

        private void begin() {
            helper.start(actions, loop, reversed, center());
        }

        private void offset(float value) {
            slide = value;
            bubble.setTranslationX(value);
            invalidate();
        }

        @Override protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            helper.draw(canvas, slide, false, center(), bubble.getX() + bubble.getWidth(), 0, getHeight());
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (actions.isEmpty()) return false;
                    cancel();
                    touching = true;
                    downX = event.getX();
                    downY = event.getY();
                    begin();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!touching) return false;
                    float dx = event.getX() - downX;
                    float dy = event.getY() - downY;
                    if (!tracking && dx < -slop && -dx > Math.abs(dy)) {
                        tracking = true;
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (tracking) {
                        offset(Math.max(-dp(88), Math.min(0, dx)));
                        helper.update(slide, event.getX(), event.getY());
                        select(helper.selected(slide));
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!touching) return false;
                    if (tracking) select(helper.selected(slide));
                    finishSwipe();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    finishSwipe();
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    cancel();
                    return true;
                default:
                    return touching;
            }
        }

        void play() {
            if (actions.isEmpty() || getWidth() <= 0 || getHeight() <= 0 || !isAttachedToWindow()) return;
            cancel();
            begin();
            final float y = center();
            final float x = Math.max(0, getWidth() - dp(28));
            final float shift = -dp(72);
            if (!MaterialMotion.enabled()) {
                // Reduced-motion users can still inspect the real action column without animation.
                offset(shift);
                helper.update(shift, Math.max(0, x + shift), y, false);
                select(helper.selected(shift));
                return;
            }
            final int steps = actions.size() - 1 + (loop && actions.size() > 1 ? 1 : 0);
            final int[] shownStep = {-1};
            ValueAnimator running = ValueAnimator.ofFloat(0f, 1f);
            animator = running;
            running.setDuration(1500L + steps * 340L);
            running.setInterpolator(new android.view.animation.LinearInterpolator());
            running.addUpdateListener(value -> {
                if (animator != running) return;
                float t = (float) value.getAnimatedValue();
                if (t < .20f) {
                    offset(shift * t / .20f);
                    helper.update(slide, Math.max(0, x + slide), y, false);
                    return;
                }
                if (shownStep[0] < 0) {
                    // Arm even when a delayed frame skipped the entire reveal.
                    offset(shift);
                    helper.update(shift, Math.max(0, x + shift), y, false);
                    select(helper.selected(shift));
                    shownStep[0] = 0;
                }
                int target = Math.min(steps, (int) ((t - .20f) / .60f * (steps + 1)));
                while (shownStep[0] < target && helper.advanceDemoStep()) {
                    shownStep[0]++;
                    select(helper.selected(shift));
                }
                if (t > .80f) {
                    offset(shift * (1f - (t - .80f) / .20f));
                    helper.update(slide, Math.max(0, x + slide), y, false);
                }
            });
            running.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator animation) {
                    if (animator == running) {
                        animator = null;
                        helper.clear();
                        offset(0);
                    }
                }
            });
            running.start();
        }

        void cancel() {
            ValueAnimator running = animator;
            animator = null;
            if (running != null) running.cancel();
            if (tracking && getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            touching = tracking = false;
            helper.clear();
            offset(0);
        }

        private void finishSwipe() {
            if (tracking && getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            touching = tracking = false;
            if (slide == 0f || !MaterialMotion.enabled()) {
                cancel();
                return;
            }
            ValueAnimator running = ValueAnimator.ofFloat(slide, 0f);
            animator = running;
            running.setDuration(180);
            running.setInterpolator(org.telegram.messenger.AndroidUtilities.decelerateInterpolator);
            running.addUpdateListener(value -> {
                if (animator == running) offset((float) value.getAnimatedValue());
            });
            running.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator animation) {
                    if (animator == running) {
                        animator = null;
                        helper.clear();
                        offset(0);
                    }
                }
            });
            running.start();
        }

        @Override protected void onDetachedFromWindow() {
            cancel();
            super.onDetachedFromWindow();
        }
    }
}
