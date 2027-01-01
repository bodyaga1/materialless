package app.exteraless.appearance;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;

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

    private final PlateStyle plate;

    private float plateBottom;
    private int fillAlpha = FILL_ALPHA;
    private boolean roundedTop;

    /** Bottom action panels use the same frosted surface with rounded upper corners. */
    public void setRoundedTop(boolean value) {
        if (roundedTop != value) {
            roundedTop = value;
            invalidate();
        }
    }

    /** Прозрачность заливки поверх блюра, 0..1 (по умолчанию как у подложки панели ввода). */
    public void setFillAlpha(float alpha) {
        final int value = Math.round(255f * Math.max(0f, Math.min(1f, alpha)));
        if (fillAlpha != value) {
            fillAlpha = value;
            invalidate();
        }
    }

    public static boolean enabled() {
        return BuiltInFeatures.headerPlate();
    }

    public HeaderPlate(Context context, BlurredBackgroundDrawableViewFactory factory) {
        super(context);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
        plate = new PlateStyle(this, factory);
    }

    /** Нижняя граница подложки в координатах родителя; 0 или меньше: подложка скрыта. */
    public void setPlateBottom(float bottom) {
        if (Math.abs(plateBottom - bottom) > 0.01f) {
            plateBottom = bottom;
            invalidate();
        }
    }

    public void updateColors() {
        plate.updateColors();
        invalidate();
    }

    private boolean drawBackdrop = true;
    private boolean edgeOnly;
    private boolean chatHeaderStack;
    private float chatHeaderBottom;

    public void setChatHeaderStack(boolean value) {
        chatHeaderStack = value;
        invalidate();
    }

    public void setChatHeaderBottom(float value) {
        if (chatHeaderBottom != value) {
            chatHeaderBottom = value;
            invalidate();
        }
    }

    public static int chatStackFadeTail() {
        return org.telegram.messenger.AndroidUtilities.dp(18);
    }

    public void setEdgeOnly(boolean value) {
        edgeOnly = value;
        invalidate();
    }

    public void setDrawBackdrop(boolean draw) {
        drawBackdrop = draw;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final int w = getWidth();
        if (!drawBackdrop) return;
        if (w <= 0 || plateBottom <= 0) {
            return;
        }
        final boolean stackBlur = chatHeaderStack && BuiltInFeatures.chatHeaderStackBlur();
        final boolean blur = roundedTop ? BuiltInFeatures.inputPlateBlur()
                : stackBlur || BuiltInFeatures.headerPlateBlur();
        final boolean surface = roundedTop ? BuiltInFeatures.bottomSurface() : BuiltInFeatures.headerSurface();
        // Just the header can blur even when the pinned/player/translation stack is disabled.
        final float bottom = chatHeaderStack && !stackBlur && chatHeaderBottom > 0
                ? Math.min(chatHeaderBottom, plateBottom) : plateBottom;
        if (!surface) {
            if (blur || edgeOnly && BuiltInFeatures.headerPlate()) {
                plate.drawEdgeBlur(canvas, 0, 0, w, (int) Math.ceil(bottom), roundedTop, blur,
                        stackBlur ? chatStackFadeTail() : 0);
            }
            return;
        }
        final float r = roundedTop ? org.telegram.messenger.AndroidUtilities.dp(28) + ChatHeaderUiHelper.getInputEdgeMargin()
                : ChatHeaderUiHelper.isSeparateButtonsStyle() ? ChatHeaderUiHelper.getPlateBottomRadius()
                : BOTTOM_RADIUS_PX_1080 * w / 1080f;
        final float radius = Math.min(r, bottom / 2f);
        plate.draw(canvas, 0, 0, w, (int) Math.ceil(bottom), roundedTop ? radius : 0,
                roundedTop ? 0 : radius, InputPlate.surfaceColor(), fillAlpha, blur);
    }
}
