package app.exteraless.appearance;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.widget.LinearLayout;

import androidx.core.content.ContextCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

/**
 * Выбор формы плавающей кнопки: две карточки-превью, круг и «squircle».
 * Порт {@code com.exteragram.messenger.preferences.appearance.components.FabShapeCell} (12.9.0).
 *
 * Значение живёт в {@link AppearanceConfig#squareFab} и реально применяется:
 * FragmentFloatingButton:74 берёт из него форму и радиус.
 */
@SuppressLint("ViewConstructor")
public class FabShapeCell extends LinearLayout {

    /** Одна карточка: макет списка чатов с кнопкой нужной формы в правом нижнем углу. */
    private static class FabShape extends ShapePreview {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final boolean squareFab;
        private final Drawable icon;
        private int iconColor;

        FabShape(Context context, boolean squareFab) {
            super(context, LocaleController.getString(squareFab ? R.string.OEAppearanceAvatarCornersLeft
                    : R.string.OEAppearanceAvatarCornersRight), 12);
            this.squareFab = squareFab;
            Drawable compose = ContextCompat.getDrawable(context, R.drawable.filled_fab_compose_32);
            icon = compose == null ? null : compose.mutate();
            if (icon != null) icon.setTint(iconColor = Theme.getColor(Theme.key_chats_actionIcon));
        }

        @Override
        protected void drawSample(Canvas canvas, int width, int height, float selection) {
            int save = canvas.save();
            if (LocaleController.isRTL) canvas.scale(-1, 1, width / 2f, 0);
            float centerX = dp(22), half = dp(11);
            float corners = AppearanceConfig.getAvatarCorners(half * 2f);
            float lineSpace = width - dp(91);
            for (int a = 0; a < 2; a++) {
                int centerY = dp(21 + a * 32);
                paint.setColor(PreviewColors.getMockColor(true));
                canvas.drawRoundRect(centerX - half, centerY - half, centerX + half, centerY + half,
                        corners, corners, paint);
                for (int b = 0; b < 2 && lineSpace > 0; b++) {
                    paint.setColor(PreviewColors.getMockColor(b == 0));
                    float top = centerY + dp(10 * b) - dp(7);
                    rect.set(dp(41), top, dp(41) + lineSpace * (b == 0 ? .72f : 1f), top + dp(4));
                    canvas.drawRoundRect(rect, dp(2), dp(2), paint);
                }
            }
            canvas.restoreToCount(save);
            float x = LocaleController.isRTL ? dp(27) : width - dp(27);
            float y = height - dp(27) - dp(2) * selection;
            paint.setColor(Theme.getColor(Theme.key_featuredStickers_addButton));
            rect.set(x - dp(15), y - dp(15), x + dp(15), y + dp(15));
            int radius = dp(squareFab ? 9 : 15);
            canvas.drawRoundRect(rect, radius, radius, paint);
            if (icon != null) {
                int color = Theme.getColor(Theme.key_chats_actionIcon);
                if (iconColor != color) icon.setTint(iconColor = color);
                icon.setBounds((int) x - dp(10), (int) y - dp(10), (int) x + dp(10), (int) y + dp(10));
                icon.draw(canvas);
            }
        }
    }

    private final FabShape[] fabShape = new FabShape[2];

    private Runnable onChanged;
    private boolean needDivider = true;

    public FabShapeCell(Context context) {
        this(context, null);
    }

    /**
     * @param onChanged зовётся после сохранения настройки — экрану обычно нужно
     *                  пересобрать фрагменты, чтобы кнопка сменила форму сразу
     */
    public FabShapeCell(Context context, Runnable onChanged) {
        super(context);
        this.onChanged = onChanged;
        setWillNotDraw(false);
        setOrientation(HORIZONTAL);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        setBaselineAligned(false);
        setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        setPadding(AndroidUtilities.dp(13), AndroidUtilities.dp(15), AndroidUtilities.dp(13), AndroidUtilities.dp(21));

        for (int a = 0; a < 2; a++) {
            final boolean square = a == 1;
            fabShape[a] = new FabShape(context, square);
            addView(fabShape[a], LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f, 8, 0, 8, 0));
            fabShape[a].setOnClickListener(v -> {
                if (AppearanceConfig.squareFab() == square) return;
                AppearanceConfig.squareFab.setConfigBool(square);
                updateSelection(true);
                if (this.onChanged != null) {
                    this.onChanged.run();
                }
            });
        }
        updateSelection(false);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateSelection(false);
    }

    public void setOnChanged(Runnable onChanged) {
        this.onChanged = onChanged;
    }

    public void setNeedDivider(boolean needDivider) {
        if (this.needDivider != needDivider) {
            this.needDivider = needDivider;
            invalidate();
        }
    }

    /** Перечитать настройку, если её поменяли снаружи (например сбросом настроек). */
    public void updateSelection(boolean animated) {
        boolean square = AppearanceConfig.squareFab();
        for (FabShape option : fabShape) option.setChecked(option.squareFab == square, animated);
    }

    @Override
    public void invalidate() {
        super.invalidate();
        if (fabShape == null) return;
        if (!org.telegram.ui.Components.RecyclerListView.isMaterialSettingsRow(this)) {
            setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        }
        for (int a = 0; a < 2; a++) {
            if (fabShape[a] != null) {
                fabShape[a].invalidate();
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!needDivider || org.telegram.ui.Components.RecyclerListView.isMaterialSettingsRow(this)) {
            return;
        }
        canvas.drawLine(LocaleController.isRTL ? 0 : AndroidUtilities.dp(21), getMeasuredHeight() - 1,
                getMeasuredWidth() - (LocaleController.isRTL ? AndroidUtilities.dp(21) : 0), getMeasuredHeight() - 1,
                Theme.dividerPaint);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(
                MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(110), MeasureSpec.EXACTLY));
    }
}
