/*

 Swipe motion adapted from exteraGram for Android, revision b4d852f48f2734a0bee1a74a0939be621612262a.
 https://github.com/exteraSquad/exteraGram
 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026
 Licensed under the GNU GPL v. 3 or later, with additional terms in
 ADDITIONAL_TERMS.exteragram.md at the root of this repository.

 Modified for materialless: themed paint, gesture/lifecycle safeguards, reduced motion.

*/
package app.exteraless.chats;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.View;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.settingslist.ExpressiveStyle;
import org.telegram.messenger.DocumentObject;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MediaDataController;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AnimatedEmojiSpan;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import tw.nekomimi.nekogram.NekoConfig;

/** One gesture's permitted actions, frozen in the chosen order until the finger is released. */
public final class MessageSwipeActionsHelper {
    public static final int TRIGGER_DP = 50;
    private static final float VISIBLE_DP = 20f, FIRST_STEP = 44f, STEP = 36f, BUBBLE = 16f;
    private static final float SPRING = 2000f;
    private final View parent;
    private final Theme.ResourcesProvider provider;
    private final List<MessageSwipeAction> actions = new ArrayList<>();
    private final EnumMap<MessageSwipeAction, Drawable> icons = new EnumMap<>(MessageSwipeAction.class);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Rect savedDrawableBounds = new Rect();
    private final Selection selection = new Selection();
    private final AnimatedFloat liveAlpha;
    private final FloatValueHolder position = new FloatValueHolder(0), visibility = new FloatValueHolder(0),
            fill = new FloatValueHolder(0), ring = new FloatValueHolder(0);
    private final SpringAnimation positionSpring, visibilitySpring, fillSpring, ringSpring;
    private boolean beyondMax;
    private ExpressiveStyle colors;
    private Drawable reactionDrawable;
    private AnimatedEmojiDrawable animatedReaction;
    private final AnimatedEmojiSpan.InvalidateHolder reactionInvalidator;
    private ImageReceiver reactionImage;

    public MessageSwipeActionsHelper(View parent, Theme.ResourcesProvider provider) {
        this.parent = parent;
        this.provider = provider;
        reactionInvalidator = parent::invalidate;
        liveAlpha = new AnimatedFloat(parent, 280, CubicBezierInterpolator.EASE_OUT);
        positionSpring = spring(position, 430f, .55f);
        visibilitySpring = spring(visibility, SpringForce.STIFFNESS_MEDIUM, SpringForce.DAMPING_RATIO_NO_BOUNCY)
                .setMinValue(0f).setMaxValue(SPRING);
        fillSpring = spring(fill, 400f, SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY).setMinValue(0f);
        ringSpring = spring(ring, 200f, SpringForce.DAMPING_RATIO_NO_BOUNCY).setMinValue(0f).setMaxValue(SPRING);
    }

    private SpringAnimation spring(FloatValueHolder value, float stiffness, float damping) {
        return new SpringAnimation(value)
                .setSpring(new SpringForce(0).setStiffness(stiffness).setDampingRatio(damping))
                .addUpdateListener((a, v, velocity) -> parent.invalidate());
    }

    private static void reset(SpringAnimation spring, FloatValueHolder holder, float target) {
        spring.cancel();
        spring.getSpring().setFinalPosition(target);
        holder.setValue(target);
    }

    private void aim(SpringAnimation spring, FloatValueHolder holder, float target) {
        if (!MaterialMotion.enabled()) {
            reset(spring, holder, target);
        } else if (spring.getSpring().getFinalPosition() != target) {
            spring.animateToFinalPosition(target);
        }
    }

    public boolean owns(View view) { return parent == view; }

    public void start(List<MessageSwipeAction> available, boolean loop, boolean reverse, float centerY) {
        clear();
        actions.addAll(available);
        // Keep a consistent direction throughout the gesture. Leave room for the neighboring
        // slots rather than changing direction whenever the wheel moves.
        float above = centerY - parent.getPaddingTop();
        float below = parent.getHeight() - parent.getPaddingBottom() - centerY;
        float needed = dp(FIRST_STEP) + Math.max(0, actions.size() - 2) * dp(STEP);
        int direction = below >= needed || below >= above ? 1 : -1;
        selection.start(actions.size(), loop, reverse, direction, dp(TRIGGER_DP), dp(FIRST_STEP), dp(STEP));
        selection.bounds(parent.getPaddingTop(), parent.getHeight() - parent.getPaddingBottom());
        colors = new ExpressiveStyle(provider);
        // Resolve drawables when the gesture is claimed, not in the first composited frame.
        for (MessageSwipeAction action : actions) {
            if (!icons.containsKey(action)) {
                Drawable drawable = ContextCompat.getDrawable(parent.getContext(), action.iconRes);
                if (drawable != null) icons.put(action, drawable.mutate());
            }
        }
    }

    public boolean active() { return !actions.isEmpty(); }

    public void setReaction(int account, String emojicon, long documentId) {
        clearReaction();
        if (!actions.contains(MessageSwipeAction.REACTION)) return;
        if (documentId != 0) {
            animatedReaction = AnimatedEmojiDrawable.make(account, AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, documentId);
            animatedReaction.addView(reactionInvalidator);
            reactionDrawable = animatedReaction;
        } else if (emojicon != null) {
            reactionDrawable = Emoji.getEmojiDrawable(emojicon);
            TLRPC.TL_availableReaction available = MediaDataController.getInstance(account).getReactionsMap().get(emojicon);
            if (available != null && available.center_icon != null) {
                reactionImage = new ImageReceiver(parent);
                reactionImage.setCurrentAccount(account);
                reactionImage.ignoreNotifications = true;
                reactionImage.onAttachedToWindow();
                reactionImage.setImage(ImageLocation.getForDocument(available.center_icon), "40_40_lastreactframe",
                        DocumentObject.getSvgThumb(available.static_icon, Theme.key_windowBackgroundGray, 1f),
                        "webp", available, 1);
            }
        }
    }

    private void clearReaction() {
        if (animatedReaction != null) {
            animatedReaction.removeView(reactionInvalidator);
            animatedReaction = null;
        }
        if (reactionImage != null) {
            reactionImage.onDetachedFromWindow();
            reactionImage = null;
        }
        reactionDrawable = null;
    }

    public void update(float offset, float x, float y) {
        update(offset, x, y, true);
    }

    public void update(float offset, float x, float y, boolean feedback) {
        int previous = selection.slot;
        boolean wasArmed = selection.armed;
        boolean changed = selection.update(offset, x, y);
        if (previous != selection.slot) {
            if (Math.abs(previous - selection.slot) > actions.size()) {
                reset(positionSpring, position, selection.slot * SPRING);
            } else {
                aim(positionSpring, position, selection.slot * SPRING);
            }
        }
        if (wasArmed != selection.armed) {
            aim(fillSpring, fill, selection.armed ? SPRING : 0f);
            aim(ringSpring, ring, selection.armed ? SPRING : 0f);
            if (!selection.armed) beyondMax = false;
        }
        aim(visibilitySpring, visibility, offset <= -dp(VISIBLE_DP) ? SPRING : 0f);
        if (feedback && (changed || !wasArmed && selection.armed) && !NekoConfig.disableVibration.Bool()) {
            try {
                parent.performHapticFeedback(wasArmed ? HapticFeedbackConstants.CLOCK_TICK
                        : HapticFeedbackConstants.KEYBOARD_TAP);
            } catch (RuntimeException ignored) {}
        }
        parent.invalidate();
    }

    // Automatic settings demo only: animate a logical step without inventing off-screen pointer travel.
    boolean advanceDemoStep() {
        int count = actions.size();
        int last = count - 1 + (selection.loop && count > 1 ? 1 : 0);
        if (!selection.armed || selection.slot < 0 || selection.slot >= last) return false;
        selection.slot++;
        selection.stepped = selection.scrubbing = true;
        aim(positionSpring, position, selection.slot * SPRING);
        parent.invalidate();
        return true;
    }

    public MessageSwipeAction selected(float releasedOffset) {
        return selection.canCommit(releasedOffset) && selection.index() < actions.size()
                ? actions.get(selection.index()) : null;
    }

    public void clear() {
        actions.clear();
        clearReaction();
        selection.start(0, false, false, 1, dp(TRIGGER_DP), dp(FIRST_STEP), dp(STEP));
        reset(positionSpring, position, 0f);
        reset(visibilitySpring, visibility, 0f);
        reset(fillSpring, fill, 0f);
        reset(ringSpring, ring, 0f);
        liveAlpha.set(0f, true);
        beyondMax = false;
    }

    public void draw(Canvas canvas, float translationX, boolean out, float centerY, float bubbleRight, int top, int bottom) {
        if (!active() || bottom <= top || Looper.myLooper() != Looper.getMainLooper()) return;
        // These targets also run on return frames, when there are no more touch events.
        aim(visibilitySpring, visibility, translationX <= -dp(VISIBLE_DP) ? SPRING : 0f);
        float iconProgress = visibility.getValue() / SPRING;
        float fillProgress = fill.getValue() / SPRING;
        if (fillProgress > 1f) beyondMax = true;
        if (iconProgress <= 0f) return;
        float progress = selection.armed ? 1f : unit((-translationX - dp(VISIBLE_DP)) / dp(TRIGGER_DP - VISIBLE_DP));
        float width = parent.getWidth();
        // Follow the moving message, including the space after an incoming or grouped bubble.
        float x = Math.max(width + translationX * (out ? .5f : 1f), Math.min((bubbleRight + width) / 2f, width));
        centerY = Math.max(top + dp(BUBBLE), Math.min(bottom - dp(BUBBLE), centerY));
        final float scale = beyondMax ? fillProgress : iconProgress;
        final float clearScale = beyondMax ? 0f : Math.max(0f, 1f - fillProgress);
        final float carriage = position.getValue() / SPRING;
        final float step = dp(STEP) * selection.visualDirection();
        final float live = liveAlpha.set(selection.scrubbing, !MaterialMotion.enabled());
        final int count = actions.size();
        int first = (int) Math.ceil(carriage - 2f);
        int last = (int) Math.floor(carriage + 2f);
        if (!selection.loop || count < 2) {
            first = Math.max(first, 0);
            last = Math.min(last, count - 1);
        }
        canvas.save();
        canvas.clipRect(0, top, parent.getWidth(), bottom);
        // The selected glyph also rides the spring; it never swaps instantaneously at center.
        for (int slot = first; slot <= last; slot++) {
            if (slot != selection.slot) {
                drawBubble(canvas, x, centerY + (slot - carriage) * step, scale, clearScale,
                        iconProgress, progress, Math.abs(slot - carriage), live, slot, false);
            }
        }
        drawBubble(canvas, x, centerY + (selection.slot - carriage) * step, scale, clearScale,
                iconProgress, progress, Math.abs(selection.slot - carriage), 1f, selection.slot, true);
        canvas.restore();
    }

    private void drawBubble(Canvas canvas, float x, float y, float scale, float clearScale, float iconProgress,
                            float progress, float distance, float live, int slot, boolean current) {
        if (distance >= 2f) return;
        final float positionFactor = Math.max(0f, 1f - distance);
        final float alphaFactor = Math.max(positionFactor, (2f - distance) * .45f);
        final float shrink = (.7f + .3f * positionFactor)
                * (.85f + .15f * CubicBezierInterpolator.EASE_OUT_BACK.getInterpolation(live));
        scale *= shrink;
        clearScale *= shrink;
        final float alpha = unit(iconProgress * alphaFactor * live);
        final float radius = dp(BUBBLE) * scale;
        if (alpha <= 0f || radius <= 0f) return;
        // Same upstream progress/fill/ring motion, using Materialless's contrasting palette.
        // The highlight identifies the logical action even before its spring has settled.
        // Do not let the previously centered action remain accent-colored on a quick release.
        final float emphasis = current ? unit(fill.getValue() / SPRING) * (.65f + .35f * positionFactor) : 0f;
        final int background = ColorUtils.blendARGB(colors.surface, colors.primary, emphasis);
        final int foreground = ColorUtils.blendARGB(colors.text, ExpressiveStyle.ink(colors.primary), emphasis);
        if (current && progress > 0f && fill.getValue() == 0f && radius > dp(1)) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(colors.primary);
            paint.setAlpha(Math.round(alpha * 255f));
            float arcRadius = radius - dp(1);
            rect.set(x - arcRadius, y - arcRadius, x + arcRadius, y + arcRadius);
            canvas.drawArc(rect, -90, 360f * progress, false, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(background);
        paint.setAlpha(Math.round(alpha * .6f * progress * 255f));
        canvas.drawCircle(x, y, radius, paint);
        // Fill the expanding outer band until the spring reaches the center.
        float inner = Math.min(radius, dp(BUBBLE) * clearScale);
        if (inner < radius) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(radius - inner);
            paint.setAlpha(Math.round(alpha * .4f * 255f));
            canvas.drawCircle(x, y, (radius + inner) / 2f, paint);
        }
        final float ringProgress = unit(ring.getValue() / SPRING);
        if (current && ringProgress > 0f && ringProgress < 1f) {
            float stroke = (1f - ringProgress) * dp(2);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setColor(colors.primary);
            paint.setAlpha(Math.round(alpha * 255f));
            canvas.drawCircle(x, y, dp(BUBBLE) * (1f + ringProgress) - stroke, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        final MessageSwipeAction action = actions.get(Math.floorMod(slot, actions.size()));
        if (action == MessageSwipeAction.REACTION) {
            float half = dp(20) / 2f * scale;
            if (reactionImage != null && reactionImage.hasBitmapImage()) {
                reactionImage.setImageCoords(x - half, y - half, half * 2f, half * 2f);
                reactionImage.setAlpha(alpha);
                reactionImage.draw(canvas);
                return;
            }
            if (reactionDrawable != null) {
                savedDrawableBounds.set(reactionDrawable.getBounds());
                int savedAlpha = reactionDrawable.getAlpha();
                reactionDrawable.setBounds(Math.round(x-half), Math.round(y-half), Math.round(x+half), Math.round(y+half));
                reactionDrawable.setAlpha(Math.round(alpha * 255f));
                reactionDrawable.draw(canvas);
                reactionDrawable.setAlpha(savedAlpha);
                reactionDrawable.setBounds(savedDrawableBounds);
                return;
            }
        }
        Drawable icon = icons.get(action);
        if (icon == null) return;
        float iconW = Math.max(1, icon.getIntrinsicWidth()), iconH = Math.max(1, icon.getIntrinsicHeight());
        float iconFit = Math.min(dp(15) / iconW, dp(16.5f) / iconH) * scale / 2f;
        float halfW = iconW * iconFit, halfH = iconH * iconFit;
        icon.setBounds(Math.round(x-halfW), Math.round(y-halfH), Math.round(x+halfW), Math.round(y+halfH));
        icon.setTint(foreground);
        icon.setAlpha(Math.round(alpha * 255f));
        icon.draw(canvas);
    }

    private static float unit(float value) { return Math.max(0f, Math.min(1f, value)); }

    /** Motion only. No UI/dispatch state, so cancellation and slot boundaries can be unit tested. */
    static final class Selection {
        int count, slot, direction;
        boolean loop, reverse, armed, stepped, scrubbing;
        float trigger, first, step, baseFirst, baseStep, top, bottom, anchorY, lastX, lastY, driftX, driftY;

        void start(int count, boolean loop, boolean reverse, int direction, float trigger, float first, float step) {
            this.count = count;
            this.loop = loop;
            this.reverse = reverse;
            this.direction = direction;
            this.trigger = trigger;
            this.first = this.baseFirst = first;
            this.step = this.baseStep = step;
            top = bottom = 0f;
            armed = stepped = scrubbing = false;
            anchorY = lastX = lastY = driftX = driftY = 0f;
            slot = 0;
        }

        int visualDirection() { return direction; }
        int gestureDirection() { return direction * (reverse ? -1 : 1); }
        int index() { return count == 0 ? 0 : Math.floorMod(slot, count); }

        void bounds(float top, float bottom) {
            this.top = top;
            this.bottom = bottom;
        }

        private void adaptToFinger(float y) {
            first = baseFirst;
            step = baseStep;
            if (count < 2 || bottom <= top) return;
            float above = Math.max(0, y - top), below = Math.max(0, bottom - y);
            float room = gestureDirection() > 0 ? below : above;
            // Keep the original direction and reversed semantics unless they would strand
            // the finger at an edge. Compress only when the screen cannot fit every slot.
            float required = baseFirst + (count - 2) * baseStep;
            if (room < required * .19f && Math.max(above, below) > room) {
                direction = -direction;
                room = Math.max(above, below);
            }
            // Leave a pixel/dp of real travel for event rounding at the screen edge.
            float factor = Math.min(1f, Math.max(.19f, Math.max(0f, room - baseStep / 36f) / Math.max(1f, required)));
            first *= factor;
            step *= factor;
        }

        boolean canCommit(float offset) { return count > 0 && armed && offset <= -trigger; }

        boolean update(float offset, float x, float y) {
            if (count == 0) return false;
            if (offset > -trigger) {
                armed = stepped = scrubbing = false;
                slot = 0;
                return false;
            }
            if (!armed) {
                armed = true;
                lastX = x;
                anchorY = lastY = y;
                driftX = driftY = 0f;
                adaptToFinger(y);
                return true;
            }
            if (count < 2) return false;
            float movedX = Math.abs(x - lastX), movedY = y - lastY;
            float previousY = lastY;
            lastX = x;
            lastY = y;
            if (!scrubbing) {
                driftX = driftX * .7f + movedX * .3f;
                driftY = driftY * .7f + Math.abs(movedY) * .3f;
                if (driftY < baseStep / 72f || driftY <= driftX * 1.5f) return false;
                scrubbing = true;
                anchorY = previousY;
            }
            float travel = (y - anchorY) * gestureDirection();
            float threshold = stepped ? step : first;
            if (Math.abs(travel) < threshold) return false;
            int sign = travel > 0 ? 1 : -1;
            // Like the original, move one slot at a time; don't leap to a destructive
            // action when a large motion event arrives.
            anchorY = y;
            stepped = true;
            int next = slot + sign;
            if (!loop) next = Math.max(0, Math.min(count - 1, next));
            else if (Math.abs(next) > count * 64) next = Math.floorMod(next, count);
            boolean changed = next != slot;
            slot = next;
            return changed;
        }
    }
}
