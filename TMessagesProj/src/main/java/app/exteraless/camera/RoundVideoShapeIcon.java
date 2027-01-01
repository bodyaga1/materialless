package app.exteraless.camera;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.utils.roundvideo.RoundVideoShapes;

import app.exteraless.appearance.FloatingDockConfig;

/** A live outline of the selected camera mask, tinted by the native camera controls. */
public final class RoundVideoShapeIcon extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    public RoundVideoShapeIcon() {
        paint.setColor(Color.WHITE);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(AndroidUtilities.dp(2));
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    public static String description() {
        String[] names = {
                FloatingDockConfig.tr("Круг", "Circle"),
                FloatingDockConfig.tr("Сердце", "Heart"),
                FloatingDockConfig.tr("Шестиугольник", "Hexagon"),
                FloatingDockConfig.tr("Скруглённый квадрат", "Squircle")
        };
        return FloatingDockConfig.tr("Форма видеокружка (только у вас): ", "Video message shape (local only): ")
                + names[LocalRoundVideoShape.selected()];
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        RoundVideoShapes.outline(path, RoundVideoShapes.profile(LocalRoundVideoShape.selected()),
                b.exactCenterX(), b.exactCenterY(), Math.min(b.width(), b.height()) / 2f - AndroidUtilities.dp(2));
        canvas.drawPath(path, paint);
    }

    @Override public int getIntrinsicWidth() { return AndroidUtilities.dp(26); }
    @Override public int getIntrinsicHeight() { return AndroidUtilities.dp(26); }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
