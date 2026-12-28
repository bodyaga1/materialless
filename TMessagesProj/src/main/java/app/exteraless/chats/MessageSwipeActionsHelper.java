package app.exteraless.chats;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.View;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.settingslist.ExpressiveStyle;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import tw.nekomimi.nekogram.NekoConfig;

/**
 * One gesture's permitted actions, frozen in the chosen order until the finger is released.
 * Interaction inspired by exteraGram (https://github.com/exteraSquad/exteraGram), with
 * Materialless rendering and a separate, deterministic gesture state.
 */
public final class MessageSwipeActionsHelper {
    private final View parent;
    private final Theme.ResourcesProvider provider;
    private final List<MessageSwipeAction> actions = new ArrayList<>();
    private final EnumMap<MessageSwipeAction, Drawable> icons = new EnumMap<>(MessageSwipeAction.class);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Selection selection = new Selection();
    private final AnimatedFloat position;
    private ExpressiveStyle colors;

    public MessageSwipeActionsHelper(View parent, Theme.ResourcesProvider provider) {
        this.parent = parent;
        this.provider = provider;
        position = new AnimatedFloat(parent, 145, CubicBezierInterpolator.EASE_OUT_QUINT);
    }

    public boolean owns(View view) { return parent == view; }

    public void start(List<MessageSwipeAction> available, boolean loop, boolean reverse, float centerY) {
        actions.clear();
        actions.addAll(available);
        // Scroll the action column towards the half with more available finger travel.
        int direction = parent.getHeight() - centerY >= centerY ? 1 : -1;
        selection.start(actions.size(), loop, reverse, direction, dp(50), dp(44), dp(36));
        selection.bounds(parent.getPaddingTop(), parent.getHeight() - parent.getPaddingBottom());
        colors = new ExpressiveStyle(provider);
        position.set(0f, true);
    }

    public boolean active() { return !actions.isEmpty(); }

    public void update(float offset, float x, float y) {
        update(offset, x, y, true);
    }

    public void update(float offset, float x, float y, boolean feedback) {
        int previous = selection.slot;
        if (selection.update(offset, x, y)) {
            if (Math.abs(previous - selection.slot) > actions.size()) position.set(selection.slot, true);
            if (feedback && !NekoConfig.disableVibration.Bool()) {
                try {
                    parent.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                } catch (RuntimeException ignored) {}
            }
            parent.invalidate();
        }
    }

    public MessageSwipeAction selected(float releasedOffset) {
        return selection.canCommit(releasedOffset) && selection.index() < actions.size()
                ? actions.get(selection.index()) : null;
    }

    public void clear() {
        actions.clear();
        selection.start(0, false, false, 1, dp(50), dp(44), dp(36));
        position.set(0f, true);
    }

    public void draw(Canvas canvas, float translationX, float centerY, int top, int bottom) {
        if (!active() || translationX > -dp(12) || bottom <= top || Looper.myLooper() != Looper.getMainLooper()) return;
        float visibility = Math.max(0, Math.min(1, (-translationX - dp(12)) / dp(26.0f)));
        float x = parent.getWidth() - dp(24);
        centerY = Math.max(top + dp(22), Math.min(bottom - dp(22), centerY));
        final float slot = position.set(selection.slot, !MaterialMotion.enabled());
        canvas.save();
        canvas.clipRect(0, top, parent.getWidth(), bottom);
        // Draw neighbors behind the emphasized current action. Their order follows the
        // physical selection direction, including reverse and wrapped actions.
        if (selection.armed && actions.size() > 1) {
            for (int delta = -2; delta <= 2; delta++) {
                if (delta == 0) continue;
                int logicalSlot = selection.slot + delta;
                if (!selection.loop && (logicalSlot < 0 || logicalSlot >= actions.size())) continue;
                // With a two-action loop, show only one copy in each usable direction.
                if (selection.loop && Math.abs(delta) >= actions.size()) continue;
                float y = centerY + (logicalSlot - slot) * dp(36) * selection.visualDirection();
                if (y - dp(14) < top || y + dp(14) > bottom) continue;
                drawAction(canvas, actions.get(Math.floorMod(logicalSlot, actions.size())), x, y,
                        dp(14), colors.surface, colors.text, visibility * .85f);
            }
        }
        drawAction(canvas, actions.get(selection.index()), x, centerY,
                dp(selection.armed ? 20 : 16), selection.armed ? colors.primary : colors.surface,
                selection.armed ? ExpressiveStyle.ink(colors.primary) : colors.text, visibility);
        canvas.restore();
    }

    private void drawAction(Canvas canvas, MessageSwipeAction action, float x, float y, float radius,
                            int background, int foreground, float alpha) {
        paint.setColor(background);
        paint.setAlpha(Math.round(alpha * 255f));
        canvas.drawCircle(x, y, radius, paint);
        Drawable icon = icons.get(action);
        if (icon == null) {
            icon = ContextCompat.getDrawable(parent.getContext(), action.iconRes);
            if (icon == null) return;
            icon = icon.mutate();
            icons.put(action, icon);
        }
        int half = Math.round(radius * .58f);
        icon.setBounds(Math.round(x)-half, Math.round(y)-half, Math.round(x)+half, Math.round(y)+half);
        icon.setTint(foreground);
        icon.setAlpha(Math.round(alpha * 255f));
        icon.draw(canvas);
    }

    /** Motion only. No UI/dispatch state, so cancellation and slot boundaries can be unit tested. */
    static final class Selection {
        int count, slot, direction;
        boolean loop, reverse, armed, stepped;
        float trigger, first, step, baseFirst, baseStep, top, bottom, anchorX, anchorY;

        void start(int count, boolean loop, boolean reverse, int direction, float trigger, float first, float step) {
            this.count = count;
            this.loop = loop;
            this.reverse = reverse;
            this.direction = direction;
            this.trigger = trigger;
            this.first = this.baseFirst = first;
            this.step = this.baseStep = step;
            top = bottom = 0f;
            armed = stepped = false;
            slot = 0;
        }

        int visualDirection() { return direction * (reverse ? -1 : 1); }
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
            direction = below >= above ? 1 : -1;
            float room = visualDirection() > 0 ? below : above;
            // Reverse is honored normally. At the extreme edge, avoid making the next
            // action unreachable and turn the wheel into the screen instead.
            if (room < (baseFirst + (count - 2) * baseStep) * .19f && Math.max(above, below) > room) {
                direction = -direction;
                room = Math.max(above, below);
            }
            float required = baseFirst + (count - 2) * baseStep;
            float factor = Math.min(1f, Math.max(.19f, room / Math.max(1f, required)));
            first *= factor;
            step *= factor;
        }

        boolean canCommit(float offset) { return count > 0 && armed && offset <= -trigger; }

        boolean update(float offset, float x, float y) {
            if (count == 0) return false;
            if (offset > -trigger) {
                armed = stepped = false;
                slot = 0;
                return false;
            }
            if (!armed) {
                armed = true;
                anchorX = x;
                anchorY = y;
                adaptToFinger(y);
                return true;
            }
            if (count < 2) return false;
            float travel = (y - anchorY) * visualDirection();
            float threshold = stepped ? step : first;
            // Do not turn diagonal continuation of the horizontal swipe into a vertical selection.
            if (Math.abs(travel) < threshold || !stepped && Math.abs(y - anchorY) < Math.abs(x - anchorX) * 1.3f) {
                return false;
            }
            int sign = travel > 0 ? 1 : -1;
            int moves = 1 + (int) Math.min(255, (Math.abs(travel) - threshold) / step);
            if (moves == 256) anchorY = y;
            else anchorY += sign * visualDirection() * (threshold + (moves - 1) * step);
            anchorX = x;
            stepped = true;
            int next = slot + moves * sign;
            if (!loop) next = Math.max(0, Math.min(count - 1, next));
            else if (Math.abs(next) > count * 64) next = Math.floorMod(next, count);
            boolean changed = next != slot;
            slot = next;
            return changed;
        }
    }
}
