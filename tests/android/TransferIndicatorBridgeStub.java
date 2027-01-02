import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

/**
 * The standalone geometry/lifecycle harness does not package Material's AAR
 * or resources. Record the bridge's active and track routing with flat arcs;
 * the actual Material delegate is covered by the native bridge tests.
 */
class MateriallessCircularIndicator {
    private final Paint piece = new Paint(Paint.ANTI_ALIAS_FLAG);

    MateriallessCircularIndicator(Context context) {}

    void drawArc(Canvas canvas, RectF oval, float start, float sweep, Paint paint) {
        drawArc(canvas, oval, start, sweep, paint, 0, 0f);
    }

    void drawArc(Canvas canvas, RectF oval, float start, float sweep, Paint paint,
                 int trackColor, float gapPx) {
        piece.set(paint);
        piece.setStrokeCap(Paint.Cap.ROUND);
        piece.setStrokeJoin(Paint.Join.ROUND);
        if (sweep == 0f) {
            if ((trackColor >>> 24) != 0) {
                piece.setColor(trackColor);
                canvas.drawArc(oval, 0f, 360f, false, piece);
            }
            return;
        }
        if ((trackColor >>> 24) != 0 && Math.abs(sweep) < 360f) {
            final float radius = Math.min(oval.width(), oval.height()) / 2f;
            final float gap = (float) Math.toDegrees(gapPx / Math.max(1f, radius));
            final float rest = 360f - Math.abs(sweep) - gap * 2f;
            if (rest > 0) {
                final float direction = Math.signum(sweep);
                piece.setColor(trackColor);
                canvas.drawArc(oval, start + sweep + direction * gap, direction * rest, false, piece);
            }
        }
        piece.setColor(paint.getColor());
        canvas.drawArc(oval, start, sweep, false, piece);
    }
}
