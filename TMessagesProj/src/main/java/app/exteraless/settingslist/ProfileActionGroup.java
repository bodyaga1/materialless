package app.exteraless.settingslist;

import android.graphics.drawable.Drawable;
import android.view.View;

import app.exteraless.appearance.PressMorph;

/** Shared connected-button geometry for both versions of the profile card. */
public final class ProfileActionGroup {
    public static final int GAP_DP = 4;
    public static final float INNER_DP = 8f;
    public static final float PRESS_DP = 14f;

    private ProfileActionGroup() {}

    /** Logical edge roles, converted to physical TL/TR/BR/BL for Android drawables. */
    public static float[] corners(boolean first, boolean last, boolean rtl, float outer) {
        final float left = (rtl ? last : first) ? outer : INNER_DP;
        final float right = (rtl ? first : last) ? outer : INNER_DP;
        return new float[] {left, right, right, left};
    }

    public static Drawable surface(View button, int fill, int ink, boolean first, boolean last, float outer) {
        if (first && last) return PressMorph.Surface.flat(button, fill, ink, PRESS_DP, outer);
        // The row sets its direction before its newly added children are measured.
        View row = button.getParent() instanceof View parent ? parent : button;
        return PressMorph.Surface.grouped(button, fill, ink, PRESS_DP,
                corners(first, last, row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL, outer));
    }
}
