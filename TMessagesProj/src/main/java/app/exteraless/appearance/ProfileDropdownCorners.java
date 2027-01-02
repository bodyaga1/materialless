package app.exteraless.appearance;

import android.graphics.Outline;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;
import android.view.RoundedCorner;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;

import org.telegram.messenger.AndroidUtilities;

/** Temporarily clips only the trailing edge of the upward-moving profile to the display corners. */
public final class ProfileDropdownCorners extends ViewOutlineProvider {
    private final View panel;
    private final ViewOutlineProvider previousOutline;
    private final boolean previousClip;
    private final float leftRadius, rightRadius;
    private final Path path = new Path();
    private final RectF bounds = new RectF();
    private final float[] radii = new float[8];

    public ProfileDropdownCorners(View panel) {
        this.panel = panel;
        previousOutline = panel.getOutlineProvider();
        previousClip = panel.getClipToOutline();
        float left = AndroidUtilities.dp(24), right = left;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            WindowInsets insets = panel.getRootWindowInsets();
            if (insets != null) {
                RoundedCorner l = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT);
                RoundedCorner r = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT);
                left = l == null ? 0f : l.getRadius();
                right = r == null ? 0f : r.getRadius();
            }
        }
        leftRadius = left;
        rightRadius = right;
        panel.setOutlineProvider(this);
        panel.setClipToOutline(true);
    }

    @Override
    public void getOutline(View view, Outline outline) {
        int width = view.getWidth(), height = view.getHeight();
        float max = Math.min(width / 2f, height);
        float left = Math.min(leftRadius, max), right = Math.min(rightRadius, max);
        if (Build.VERSION.SDK_INT >= 33) {
            bounds.set(0, 0, width, height);
            radii[4] = radii[5] = right;
            radii[6] = radii[7] = left;
            path.rewind();
            path.addRoundRect(bounds, radii, Path.Direction.CW);
            outline.setPath(path);
        } else {
            // Older Android only supports outline clipping to a uniform round rect.
            // Move its top corners out of the panel so the leading edge stays square.
            float radius = Math.max(left, right);
            outline.setRoundRect(0, -(int) Math.ceil(radius), width, height, radius);
        }
    }

    public void clear() {
        if (panel.getOutlineProvider() != this) return;
        panel.setOutlineProvider(previousOutline);
        panel.setClipToOutline(previousClip);
    }
}
