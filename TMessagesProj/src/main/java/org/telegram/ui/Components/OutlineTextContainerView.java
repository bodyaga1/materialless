package org.telegram.ui.Components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Region;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.Log;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;

import tw.nekomimi.nekogram.helpers.LoginTheme;

public class OutlineTextContainerView extends FrameLayout implements Theme.Colorable {

    @Override
    public void updateColors() {
        try {
            updateColor();
        } catch (Exception e) {
            org.telegram.messenger.FileLog.e(e);
        }
    }

    @Override
    public void addColorKeys(java.util.HashSet<Integer> colors) {
        colors.add(Theme.key_windowBackgroundWhiteHintText);
        colors.add(Theme.key_windowBackgroundWhiteValueText);
        colors.add(Theme.key_text_RedBold);
        colors.add(Theme.key_windowBackgroundWhiteInputField);
        colors.add(Theme.key_windowBackgroundWhiteInputFieldActivated);
    }
    private final static int PADDING_LEFT = 14, PADDING_TEXT = 4;

    private final static float SPRING_MULTIPLIER = 100;
    private final static SimpleFloatPropertyCompat<OutlineTextContainerView> SELECTION_PROGRESS_PROPERTY =
            new SimpleFloatPropertyCompat<OutlineTextContainerView>("selectionProgress", obj -> obj.selectionProgress, (obj, value) -> {
                obj.selectionProgress = value;
                if (!obj.forceUseCenter || obj.forceForceUseCenter) {
                    obj.outlinePaint.setStrokeWidth(AndroidUtilities.lerp(obj.strokeWidthRegular, obj.strokeWidthSelected, obj.selectionProgress));
                    obj.updateColor();
                }
                obj.invalidate();
            }).setMultiplier(SPRING_MULTIPLIER);
    private final static SimpleFloatPropertyCompat<OutlineTextContainerView> TITLE_PROGRESS_PROPERTY =
            new SimpleFloatPropertyCompat<OutlineTextContainerView>("titleProgress", obj -> obj.titleProgress, (obj, value) -> {
                obj.titleProgress = value;
                if (!obj.forceUseCenter || obj.forceForceUseCenter) {
                    obj.updateColor();
                }
                obj.invalidate();
            }).setMultiplier(SPRING_MULTIPLIER);

    private final static SimpleFloatPropertyCompat<OutlineTextContainerView> ERROR_PROGRESS_PROPERTY =
            new SimpleFloatPropertyCompat<OutlineTextContainerView>("errorProgress", obj -> obj.errorProgress, (obj, value) -> {
                obj.errorProgress = value;
                obj.updateColor();
            }).setMultiplier(SPRING_MULTIPLIER);

    private final RectF rect = new RectF();
    private String mText = "";
    private final Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    private final SpringAnimation selectionSpring = new SpringAnimation(this, SELECTION_PROGRESS_PROPERTY);
    private float selectionProgress;

    private final SpringAnimation titleSpring = new SpringAnimation(this, TITLE_PROGRESS_PROPERTY);
    private float titleProgress;

    private final SpringAnimation errorSpring = new SpringAnimation(this, ERROR_PROGRESS_PROPERTY);
    private float errorProgress;

    private float strokeWidthRegular = Math.max(2, AndroidUtilities.dp(0.5f));
    private float strokeWidthSelected = AndroidUtilities.dp(1.6667f);

    private EditText attachedEditText;
    private boolean forceUseCenter, forceUseCenter2, forceForceUseCenter;

    private final Theme.ResourcesProvider resourcesProvider;
    private final boolean loginStyle = LoginTheme.isActive();
    private boolean tonalStyle;
    private final android.graphics.Path tonalPath = new android.graphics.Path();
    private final float[] tonalRadii = new float[8];
    private int tonalTop = 24, tonalBottom = 24;

    /** Scoped filled fields for expressive forms; validation and focus state remain native. */
    public void setTonalStyle(boolean enabled, int top, int bottom) {
        tonalStyle = enabled;
        tonalTop = top;
        tonalBottom = bottom;
        setPadding(0, enabled || loginStyle ? 0 : AndroidUtilities.dp(6), 0, 0);
        invalidate();
    }

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public OutlineTextContainerView(Context context) {
        this(context, null);
    }

    public OutlineTextContainerView(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;

        setWillNotDraw(false);
        textPaint.setTextSize(AndroidUtilities.dp(16));
        textPaint.setTypeface(AndroidUtilities.regular());
        outlinePaint.setStyle(Paint.Style.STROKE);
        outlinePaint.setStrokeCap(Paint.Cap.ROUND);
        outlinePaint.setStrokeWidth(strokeWidthRegular);
        updateColor();

        setPadding(0, loginStyle ? 0 : AndroidUtilities.dp(6), 0, 0);
    }

    public void setForceUseCenter2(boolean forceUseCenter2) {
        this.forceUseCenter2 = forceUseCenter2;
    }

    public void setForceUseCenter(boolean forceUseCenter) {
        this.forceUseCenter = forceUseCenter;
        invalidate();
    }

    public void setForceForceUseCenter(boolean forceForceUseCenter) {
        this.forceUseCenter = forceForceUseCenter;
        this.forceForceUseCenter = forceForceUseCenter;
        invalidate();
    }

    public EditText getAttachedEditText() {
        return attachedEditText;
    }

    public void attachEditText(EditText attachedEditText) {
        this.attachedEditText = attachedEditText;
        invalidate();
    }

    public void setText(@NonNull String text) {
        this.mText = text;
        invalidate();
    }

    private void setColor(int color) {
        outlinePaint.setColor(color);
        invalidate();
    }

    public void updateColor() {
        int textSelectionColor = ColorUtils.blendARGB(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, resourcesProvider), Theme.getColor(Theme.key_windowBackgroundWhiteValueText, resourcesProvider), forceUseCenter && !forceForceUseCenter ? 0f : titleProgress);
        textPaint.setColor(ColorUtils.blendARGB(textSelectionColor, Theme.getColor(Theme.key_text_RedBold, resourcesProvider), errorProgress));
        int selectionColor = ColorUtils.blendARGB(Theme.getColor(Theme.key_windowBackgroundWhiteInputField, resourcesProvider), Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated, resourcesProvider), forceUseCenter && !forceForceUseCenter ? 0f : selectionProgress);
        setColor(ColorUtils.blendARGB(selectionColor, Theme.getColor(Theme.key_text_RedBold, resourcesProvider), errorProgress));
    }

    private void applyThemeColorsOnDraw() {
        int textSelectionColor = ColorUtils.blendARGB(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, resourcesProvider), Theme.getColor(Theme.key_windowBackgroundWhiteValueText, resourcesProvider), forceUseCenter && !forceForceUseCenter ? 0f : titleProgress);
        textPaint.setColor(ColorUtils.blendARGB(textSelectionColor, Theme.getColor(Theme.key_text_RedBold, resourcesProvider), errorProgress));
        int selectionColor = ColorUtils.blendARGB(Theme.getColor(Theme.key_windowBackgroundWhiteInputField, resourcesProvider), Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated, resourcesProvider), forceUseCenter && !forceForceUseCenter ? 0f : selectionProgress);
        outlinePaint.setColor(ColorUtils.blendARGB(selectionColor, Theme.getColor(Theme.key_text_RedBold, resourcesProvider), errorProgress));
    }

    public void animateSelection(boolean selected) {
        animateSelection(selected ? 1f : 0f, selected ? 1f : 0f, true);
    }

    public void animateSelection(float selected) {
        animateSelection(selected, selected, true);
    }

    public void animateSelection(float selected, float title) {
        animateSelection(selected, title, true);
    }

    public void animateSelection(boolean selected, boolean title) {
        animateSelection(selected ? 1f : 0f, title ? 1f : 0f, true);
    }

    public void animateSelection(float selected, boolean animated) {
        animateSelection(selected, selected, animated);
    }

    public void animateSelection(boolean selected, boolean title, boolean animated) {
        animateSelection(selected ? 1f : 0f, title ? 1f : 0f, animated);
    }

    public void animateSelection(float selected, float title, boolean animate) {
        if (!animate) {
            selectionProgress = selected;
            titleProgress = title;
            if (!forceUseCenter) {
                outlinePaint.setStrokeWidth(strokeWidthRegular + (strokeWidthSelected - strokeWidthRegular) * selectionProgress);
            }
            updateColor();
            return;
        }
        animateSpring(selectionSpring, selected);
        animateSpring(titleSpring, title);
    }

    public void animateError(float newValue) {
        animateSpring(errorSpring, newValue);
    }

    private void animateSpring(SpringAnimation spring, float newValue) {
        newValue *= SPRING_MULTIPLIER;
        if (spring.getSpring() != null && newValue == spring.getSpring()
                .getFinalPosition()) return;

        spring.cancel();
        spring.setSpring(new SpringForce(newValue)
                .setStiffness(500f)
                .setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY)
                .setFinalPosition(newValue))
                .start();
    }

    private void drawLoginStyle(Canvas canvas) {
        final float radius = AndroidUtilities.dp(tonalStyle ? 24 : 18);
        rect.set(0, 0, getWidth(), getHeight());
        fillPaint.setColor(tonalStyle ? (ColorUtils.blendARGB(
                Theme.getColor(Theme.key_windowBackgroundGray, resourcesProvider),
                Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider), .10f) | 0xff000000)
                : LoginTheme.containerHigh());
        if (tonalStyle) {
            drawTonalShape(canvas, fillPaint, 0);
        } else {
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
        }

        float selected = forceUseCenter && !forceForceUseCenter ? 0f : selectionProgress;
        float strokeAlpha = Math.max(selected, errorProgress);
        if (strokeAlpha > 0.01f) {
            float stroke = AndroidUtilities.dp(2);
            int c = ColorUtils.blendARGB(Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated, resourcesProvider), Theme.getColor(Theme.key_text_RedBold, resourcesProvider), errorProgress);
            outlinePaint.setColor(ColorUtils.setAlphaComponent(c, (int) (255 * strokeAlpha)));
            outlinePaint.setStrokeWidth(stroke);
            rect.set(stroke / 2f, stroke / 2f, getWidth() - stroke / 2f, getHeight() - stroke / 2f);
            if (tonalStyle) drawTonalShape(canvas, outlinePaint, stroke / 2f);
            else canvas.drawRoundRect(rect, radius - stroke / 2f, radius - stroke / 2f, outlinePaint);
        }

        boolean useCenter = attachedEditText != null && attachedEditText.length() == 0 && TextUtils.isEmpty(attachedEditText.getHint()) || forceUseCenter || forceUseCenter2;
        float labelAlpha = labelHidden ? 0f : (forceUseCenter && !forceForceUseCenter ? 1f : (useCenter ? 1f - titleProgress : 0f));
        if (tonalStyle) labelAlpha = !labelHidden && attachedEditText != null && attachedEditText.length() == 0 ? 1f : 0f;
        if (labelAlpha > 0.01f && !TextUtils.isEmpty(mText)) {
            int color = textPaint.getColor();
            textPaint.setColor(ColorUtils.setAlphaComponent(color, (int) (Color.alpha(color) * labelAlpha)));
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float y = getHeight() / 2f - (fm.ascent + fm.descent) / 2f;
            canvas.drawText(mText, AndroidUtilities.dp(16) + leftPadding, y, textPaint);
            textPaint.setColor(color);
        }
    }

    private void drawTonalShape(Canvas canvas, Paint paint, float inset) {
        float top = Math.max(0, AndroidUtilities.dp(tonalTop) - inset);
        float bottom = Math.max(0, AndroidUtilities.dp(tonalBottom) - inset);
        for (int i = 0; i < 8; i++) tonalRadii[i] = i < 4 ? top : bottom;
        tonalPath.rewind();
        tonalPath.addRoundRect(rect, tonalRadii, android.graphics.Path.Direction.CW);
        canvas.drawPath(tonalPath, paint);
    }

    private boolean labelHidden;

    /** Скрыть подпись-заглушку (когда в поле уже есть значение, например выбранная страна). */
    public void setLabelHidden(boolean hidden) {
        if (labelHidden != hidden) {
            labelHidden = hidden;
            invalidate();
        }
    }

    private float leftPadding;
    public void setLeftPadding(float padding) {
        this.leftPadding = padding;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        applyThemeColorsOnDraw();
        if (loginStyle || tonalStyle) {
            drawLoginStyle(canvas);
            return;
        }

        float textOffset = textPaint.getTextSize() / 2f - AndroidUtilities.dp(1.75f);
        float topY = getPaddingTop() + textOffset;
        float centerY = getHeight() / 2f + textPaint.getTextSize() / 2f;
        boolean useCenter = attachedEditText != null && attachedEditText.length() == 0 && TextUtils.isEmpty(attachedEditText.getHint()) || forceUseCenter || forceUseCenter2;
        float textY = useCenter ? topY + (centerY - topY) * (1f - titleProgress) : topY;
        float textX = useCenter ? leftPadding * (1f - titleProgress) : 0;
        float stroke = outlinePaint.getStrokeWidth();

        float scaleX = useCenter ? 0.75f + 0.25f * (1f - titleProgress) : 0.75f;
        float textWidth = textPaint.measureText(mText) * scaleX;

        canvas.save();
        rect.set(getPaddingLeft() + AndroidUtilities.dp(PADDING_LEFT - PADDING_TEXT), getPaddingTop(), getWidth() - AndroidUtilities.dp(PADDING_LEFT + PADDING_TEXT) - getPaddingRight(), getPaddingTop() + stroke * 2);
        canvas.clipRect(rect, Region.Op.DIFFERENCE);
        rect.set(getPaddingLeft() + stroke, getPaddingTop() + stroke, getWidth() - stroke - getPaddingRight(), getHeight() - stroke - getPaddingBottom());
        canvas.drawRoundRect(rect, AndroidUtilities.dp(8), AndroidUtilities.dp(8), outlinePaint);
        canvas.restore();

        float left = getPaddingLeft() + AndroidUtilities.dp(PADDING_LEFT - PADDING_TEXT), lineY = getPaddingTop() + stroke,
                right = getWidth() - stroke - getPaddingRight() - AndroidUtilities.dp(6);

        float activeLeft = left + textWidth + AndroidUtilities.dp(PADDING_LEFT - PADDING_TEXT);
        float fromLeft = left + textWidth / 2f;
        canvas.drawLine(fromLeft + (activeLeft - fromLeft) * (useCenter ? titleProgress : 1f), lineY, right, lineY, outlinePaint);

        float fromRight = left + textWidth / 2f + AndroidUtilities.dp(PADDING_TEXT);
        canvas.drawLine(left, lineY, fromRight + (left - fromRight) * (useCenter ? titleProgress : 1f), lineY, outlinePaint);

        canvas.save();
        canvas.scale(scaleX, scaleX, getPaddingLeft() + AndroidUtilities.dp(PADDING_LEFT + PADDING_TEXT), textY);
        canvas.drawText(mText, getPaddingLeft() + AndroidUtilities.dp(PADDING_LEFT) + textX, textY, textPaint);
        canvas.restore();
    }
}
