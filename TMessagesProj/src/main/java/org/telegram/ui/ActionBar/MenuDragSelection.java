package org.telegram.ui.ActionBar;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;

import org.telegram.ui.Components.PopupSwipeBackLayout;

/** A press-and-drag activates the same visible, enabled listener as a direct tap. */
public final class MenuDragSelection {
    private final Rect rect = new Rect();
    private final int[] location = new int[2];
    private View pressed;
    private Runnable onTargetChanged;

    public void setOnTargetChanged(Runnable callback) {
        onTargetChanged = callback;
    }

    public void update(View root, float x, float y) {
        final View hit = findAction(root, x, y);
        if (hit != pressed) {
            clear();
            pressed = hit;
            if (hit != null) {
                hit.setPressed(true);
                if (onTargetChanged != null) onTargetChanged.run();
            }
        }
        if (pressed != null) {
            pressed.getLocationOnScreen(location);
            pressed.drawableHotspotChanged(x - location[0], y - location[1]);
        }
    }

    public void clear() {
        if (pressed != null) {
            pressed.setPressed(false);
            pressed = null;
        }
    }

    public View take() {
        final View result = pressed;
        clear();
        return result;
    }

    private View findAction(View view, float x, float y) {
        if (view == null || !view.isShown() || !view.isEnabled() || view.getAlpha() <= 0f
                || !view.getLocalVisibleRect(rect)) return null;
        view.getLocationOnScreen(location);
        // Press animations may scale a row around its centre. Keep its original hit area
        // while selected, so it does not flicker in and out under a stationary finger.
        if (view == pressed && view.getParent() instanceof View parent) {
            parent.getLocationOnScreen(location);
            location[0] += Math.round(view.getX()) - parent.getScrollX();
            location[1] += Math.round(view.getY()) - parent.getScrollY();
        }
        float localX = x - location[0], localY = y - location[1];
        if (localX < rect.left || localX >= rect.right || localY < rect.top || localY >= rect.bottom) return null;
        if (view instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout popup && !popup.acceptsGestureAt(x, y)) return null;
        // During the swipe-back animation neither page accepts a new touch in the native path.
        if (view instanceof PopupSwipeBackLayout swipe && swipe.transitionProgress > 0f && swipe.transitionProgress < 1f) return null;
        if (view instanceof ViewGroup group) {
            for (int i = group.getChildCount() - 1; i >= 0; --i) {
                final View hit = findAction(group.getChildAt(i), x, y);
                if (hit != null) return hit;
            }
        }
        // Layouts may have a click handler solely for dismissing outside the content.
        // They are not selectable actions. Ordinary IDs (including plugin IDs) have no bearing on clicks.
        return view.hasOnClickListeners() && view.isClickable()
                && !(view instanceof PopupSwipeBackLayout)
                && !(view instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout)
                && !ActionBarPopupWindow.ActionBarPopupWindowLayout.isMenuSpacer(view) ? view : null;
    }
}
