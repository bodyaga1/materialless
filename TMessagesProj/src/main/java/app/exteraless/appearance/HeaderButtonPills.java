package app.exteraless.appearance;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;

/** Connected Expressive buttons: the group grows within its existing hit targets. */
public final class HeaderButtonPills {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final float[] corners = new float[8];
    private final float[] centers = new float[16];
    private final float[] radii = new float[16];
    private final float[] heights = new float[16];
    private final float[] alphas = new float[16];
    private final float[] connection = new float[16];
    private final float[] drawnLeft = new float[16], drawnRight = new float[16];
    private final float[] presses = new float[16];
    private final View[] glyphs = new View[16];
    private final View[] shiftedGlyphs = new View[16];
    private final float[] shiftedValues = new float[16];
    private int count, shiftedCount, drawnCount;
    private float drawnCenterY;

    public void reset() {
        for (int i = 0; i < count; i++) glyphs[i] = null;
        count = drawnCount = 0;
    }

    /** Hidden/rebuilt headers must not carry a pressed glyph into another layout. */
    public void clear() {
        reset();
        while (shiftedCount > 0) removeShift(shiftedCount - 1);
    }

    public int size() {
        return count;
    }

    public void add(float center, float radius, float halfHeight, float alpha, float press, View glyph) {
        add(center, radius, halfHeight, alpha, press, glyph, false);
    }

    /** The popup owns the anchor's paint, not its allocated geometry in the group. */
    public void add(float center, float radius, float halfHeight, float alpha, float press, View glyph, boolean reserved) {
        if (radius <= 0f || !reserved && alpha <= 0f || count >= centers.length) return;
        // Child traversal order may be reversed in RTL. Seams are always physical left to right.
        int i = count++;
        while (i > 0 && centers[i - 1] > center) {
            centers[i] = centers[i - 1];
            radii[i] = radii[i - 1];
            heights[i] = heights[i - 1];
            alphas[i] = alphas[i - 1];
            connection[i] = connection[i - 1];
            presses[i] = presses[i - 1];
            glyphs[i] = glyphs[i - 1];
            i--;
        }
        centers[i] = center;
        radii[i] = radius;
        heights[i] = halfHeight;
        alphas[i] = reserved ? 0f : Math.min(1f, alpha);
        connection[i] = reserved ? 1f : alphas[i];
        presses[i] = Math.max(0f, Math.min(1f, press));
        glyphs[i] = reserved ? null : glyph;
    }

    static boolean adjacent(float cx1, float r1, float cx2, float r2, float joinDistance) {
        return cx2 - cx1 <= r1 + r2 + joinDistance;
    }

    /** Both neighbours use identical seam coordinates: no overlap, gaps or changed click bounds. */
    static float seam(float cx1, float r1, float cx2, float r2, float p1, float p2, float maxPush) {
        float middle = (cx1 + r1 + cx2 - r2) * .5f;
        float push = Math.min(maxPush, Math.min(r1, r2) * .22f) * (p1 - p2);
        // Keep the seam between the button centres at tiny/narrow selection layouts.
        return Math.max(cx1, Math.min(cx2, middle + push));
    }

    private float leftEdge(int i, float gap, float maxPush, boolean connected) {
        float edge = centers[i] - radii[i];
        if (!connected) return edge;
        float boundary = seam(centers[i - 1], radii[i - 1], centers[i], radii[i],
                presses[i - 1], presses[i], maxPush) + gap;
        // A fading button lends its neighbour the shared edge progressively.
        return Math.max(boundary, edge + (boundary - edge) * connection[i - 1]);
    }

    private float rightEdge(int i, float gap, float maxPush, boolean connected) {
        float edge = centers[i] + radii[i];
        if (!connected) return edge;
        float boundary = seam(centers[i], radii[i], centers[i + 1], radii[i + 1],
                presses[i], presses[i + 1], maxPush) - gap;
        return Math.min(boundary, edge + (boundary - edge) * connection[i + 1]);
    }

    /** Bounds consumed by the existing native popup morph, in the same canvas coordinates. */
    public boolean getBounds(float center, RectF out) {
        for (int i = 0; i < drawnCount; i++) {
            if (Math.abs(centers[i] - center) <= .51f && drawnRight[i] > drawnLeft[i]) {
                out.set(drawnLeft[i], drawnCenterY - heights[i], drawnRight[i], drawnCenterY + heights[i]);
                return true;
            }
        }
        return false;
    }

    private void removeShift(int index) {
        shiftedGlyphs[index].setTranslationX(0f);
        --shiftedCount;
        shiftedGlyphs[index] = shiftedGlyphs[shiftedCount];
        shiftedValues[index] = shiftedValues[shiftedCount];
        shiftedGlyphs[shiftedCount] = null;
    }

    private void shiftGlyph(View glyph, float offset) {
        for (int i = 0; i < shiftedCount; i++) {
            if (shiftedGlyphs[i] != glyph) continue;
            if (Math.abs(offset) <= .01f) removeShift(i);
            else if (Math.abs(shiftedValues[i] - offset) > .01f) {
                shiftedValues[i] = offset;
                glyph.setTranslationX(offset);
            }
            return;
        }
        if (Math.abs(offset) > .01f && shiftedCount < shiftedGlyphs.length) {
            shiftedGlyphs[shiftedCount] = glyph;
            shiftedValues[shiftedCount++] = offset;
            glyph.setTranslationX(offset);
        }
    }

    public void draw(Canvas canvas, float centerY, float alpha, Theme.ResourcesProvider provider) {
        // Reset only glyphs that are no longer participating; never rewrite every icon each frame.
        for (int i = shiftedCount - 1; i >= 0; i--) {
            boolean found = false;
            for (int j = 0; j < count && alpha > 0f; j++) {
                if (glyphs[j] == shiftedGlyphs[i]) { found = true; break; }
            }
            if (!found) removeShift(i);
        }
        drawnCount = 0;
        if (count == 0 || alpha <= 0f) return;
        drawnCenterY = centerY;
        drawnCount = count;
        final int color = ChatHeaderUiHelper.getHeaderButtonFillColor(provider);
        final float joinDistance = AndroidUtilities.dp(12), gap = AndroidUtilities.dp(1), maxPush = AndroidUtilities.dp(5);
        for (int i = 0; i < count; i++) {
            final float radius = radii[i];
            final float halfHeight = heights[i];
            final boolean before = i > 0 && adjacent(centers[i - 1], radii[i - 1], centers[i], radius, joinDistance);
            final boolean after = i + 1 < count && adjacent(centers[i], radius, centers[i + 1], radii[i + 1], joinDistance);
            final float left = leftEdge(i, gap, maxPush, before);
            final float right = rightEdge(i, gap, maxPush, after);
            drawnLeft[i] = left;
            drawnRight[i] = right;
            final float opacity = alphas[i] * alpha;
            if (right <= left || halfHeight <= 0f || opacity <= 0f) continue;
            // Keep the baseline local shape choice, with smaller connected corners and a
            // quick rounded-square press morph rather than a second overlapping ripple layer.
            final float full = ChatHeaderUiHelper.localCornerRadius(provider, halfHeight);
            final float small = Math.min(full, AndroidUtilities.dp(6));
            final float active = Math.min(full, AndroidUtilities.dp(13));
            float l = before ? full + (small - full) * connection[i - 1] : full;
            float r = after ? full + (small - full) * connection[i + 1] : full;
            l += (active - l) * presses[i];
            r += (active - r) * presses[i];
            final float maxCorner = Math.min(halfHeight, (right - left) / 2f);
            l = Math.min(maxCorner, l);
            r = Math.min(maxCorner, r);
            rect.set(left, centerY - halfHeight, right, centerY + halfHeight);
            fill.setColor(color);
            fill.setAlpha(Math.round(Color.alpha(color) * opacity));
            if (Math.abs(l - r) < .01f) {
                canvas.drawRoundRect(rect, l, l, fill);
                ChatHeaderUiHelper.drawHeaderOutline(canvas, fill, rect, l,
                        ChatHeaderUiHelper.getHeaderOutlineColor(provider), opacity);
            } else {
                corners[0] = corners[1] = corners[6] = corners[7] = l;
                corners[2] = corners[3] = corners[4] = corners[5] = r;
                path.rewind();
                path.addRoundRect(rect, corners, Path.Direction.CW);
                canvas.drawPath(path, fill);
            }
            View glyph = glyphs[i];
            if (glyph != null) {
                // Visual centering follows the morph; the real item and popup anchor never move.
                final float offset = Math.max(-maxPush, Math.min(maxPush, (left + right) * .5f - centers[i]));
                shiftGlyph(glyph, offset);
            }
        }
    }
}
