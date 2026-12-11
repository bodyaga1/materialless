package app.exteraless.appearance;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import org.telegram.messenger.FileLog;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;

import app.exteraless.features.BuiltInFeatures;

/**
 * Общая подложка под всей шапкой чата: от верхнего края до низа панели закрепа, на всю ширину,
 * с закруглёнными нижними углами. Блюр тот же, что у стеклянных кнопок шапки (blur3), поверх него
 * полупрозрачная заливка в цвет панели ввода. Пока подложка включена, отдельные «таблетки» шапки
 * (назад, заголовок, меню, закреп) не рисуются, их роль выполняет она.
 */
public final class HeaderPlate extends View {

    /** Радиус нижних углов подложки: как у подложки панели ввода (102 px на ширине 1080, круг кнопки). */
    private static final float BOTTOM_RADIUS_PX_1080 = 102f;
    /** Прозрачность заливки (как у подложки панели ввода). */
    private static final int FILL_ALPHA = (int) (78f * 2.55f);

    /** Бесцветный провайдер: стекло даёт только размытие, заливку рисуем сами. */
    private static final BlurredBackgroundColorProvider GLASS_COLORS = new BlurredBackgroundColorProvider() {
        @Override public int getShadowColor() { return 0; }
        @Override public int getBackgroundColor() { return 0; }
        @Override public int getStrokeColorTop() { return 0; }
        @Override public int getStrokeColorBottom() { return 0; }
    };

    private final BlurredBackgroundDrawable glass;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final float[] radii = new float[8];

    private float plateBottom;
    private boolean blurFailed;

    public static boolean enabled() {
        return BuiltInFeatures.headerPlate();
    }

    public HeaderPlate(Context context, BlurredBackgroundDrawableViewFactory factory) {
        super(context);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
        BlurredBackgroundDrawable g = null;
        try {
            g = factory.create(this, GLASS_COLORS);
            g.setRadius(0);
            g.setShadowAlpha(0f);
        } catch (Throwable e) {
            blurFailed = true;
            FileLog.e(e);
        }
        glass = g;
    }

    /** Нижняя граница подложки в координатах родителя; 0 или меньше: подложка скрыта. */
    public void setPlateBottom(float bottom) {
        if (Math.abs(plateBottom - bottom) > 0.01f) {
            plateBottom = bottom;
            invalidate();
        }
    }

    public void updateColors() {
        if (glass != null) {
            glass.updateColors();
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final int w = getWidth();
        if (w <= 0 || plateBottom <= 0) {
            return;
        }
        final float r = ChatHeaderUiHelper.isSeparateButtonsStyle()
                ? ChatHeaderUiHelper.getPlateBottomRadius()
                : BOTTOM_RADIUS_PX_1080 * w / 1080f;
        radii[0] = radii[1] = radii[2] = radii[3] = 0f;
        radii[4] = radii[5] = radii[6] = radii[7] = Math.min(r, plateBottom / 2f);
        rect.set(0, 0, w, plateBottom);
        path.rewind();
        path.addRoundRect(rect, radii, Path.Direction.CW);

        final int color = (FILL_ALPHA << 24) | (InputPlate.surfaceColor() & 0xFFFFFF);
        fill.setColor(color);

        canvas.save();
        canvas.clipPath(path);
        if (glass != null && !blurFailed) {
            try {
                glass.setBounds(0, 0, w, (int) Math.ceil(plateBottom));
                glass.draw(canvas);
            } catch (Throwable e) {
                blurFailed = true;
                FileLog.e(e);
            }
        }
        canvas.drawPaint(fill);
        canvas.restore();
    }
}
