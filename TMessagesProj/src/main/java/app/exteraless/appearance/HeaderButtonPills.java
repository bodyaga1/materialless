package app.exteraless.appearance;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;

/** Draws one surface per run of adjacent header actions, using their rendered positions. */
public final class HeaderButtonPills {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float[] centers = new float[16];
    private final float[] radii = new float[16];
    private final float[] alphas = new float[16];
    private int count;

    public void reset() {
        count = 0;
    }

    public int size() {
        return count;
    }

    public void add(float center, float radius, float alpha) {
        if (radius <= 0f || alpha <= 0f || count >= centers.length) return;
        centers[count] = center;
        radii[count] = radius;
        alphas[count] = alpha;
        count++;
    }

    public void draw(Canvas canvas, float centerY, float alpha, Theme.ResourcesProvider provider) {
        if (count == 0 || alpha <= 0f) return;
        int color = ChatHeaderUiHelper.getHeaderButtonFillColor(provider);
        fill.setColor(color);
        for (int first = 0; first < count; ) {
            float left = centers[first] - radii[first];
            float right = centers[first] + radii[first];
            float radius = radii[first];
            float opacity = alphas[first];
            int next = first + 1;
            while (next < count && Math.abs(centers[next] - centers[next - 1])
                    <= radii[next] + radii[next - 1] + AndroidUtilities.dp(12)) {
                left = Math.min(left, centers[next] - radii[next]);
                right = Math.max(right, centers[next] + radii[next]);
                radius = Math.max(radius, radii[next]);
                opacity = Math.max(opacity, alphas[next]);
                next++;
            }
            int drawAlpha = Math.round(Color.alpha(color) * opacity * alpha);
            fill.setAlpha(drawAlpha);
            float corner = ChatHeaderUiHelper.localCornerRadius(provider, radius);
            rect.set(left, centerY - radius, right, centerY + radius);
            canvas.drawRoundRect(rect, corner, corner, fill);
            ChatHeaderUiHelper.drawHeaderOutline(canvas, fill, rect, corner,
                    ChatHeaderUiHelper.getHeaderOutlineColor(provider), opacity * alpha);
            first = next;
        }
    }
}
