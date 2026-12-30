package org.telegram.ui.Components.voip;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.ToggleButton;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

@SuppressLint("ViewConstructor")
public class VoIPToggleButton extends FrameLayout {

    Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean drawBackground = true;
    private boolean drawRipple = true;
    private boolean materialShape;
    private boolean materialPill;
    private boolean animateBackground;
    Drawable[] icon = new Drawable[2];

    FrameLayout textLayoutContainer;
    TextView[] textView = new TextView[2];

    int backgroundColor;
    int animateToBackgroundColor;

    float replaceProgress;
    ValueAnimator replaceAnimator;

    int currentIconRes;
    int currentIconColor;
    int currentBackgroundColor;
    String currentText;
    public int animationDelay;

    private boolean iconChangeColor;
    private int replaceColorFrom;

    private final Paint crossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint xRefPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float crossProgress;
    private boolean drawCross;

    private float crossOffset;

    Drawable rippleDrawable;

    private boolean checkable;
    private boolean checked;
    private float checkedProgress;
    private ImageView contrastTintView;
    private MaterialCallStyle.Palette contrastPalette;
    private int contrastFill;
    private int contrastInk;
    private boolean contrastInitialized;

    public void setContrastTintView(ImageView view, MaterialCallStyle.Palette palette) {
        contrastTintView = view;
        contrastPalette = palette;
        contrastInitialized = false;
        invalidate();
    }
    private int backgroundCheck1;
    private int backgroundCheck2;

    private final float diameter;
    private ValueAnimator checkAnimator;
    private ValueAnimator pressedScaleAnimator;
    private float pressedScale = 1.0f;

    public VoIPToggleButton(@NonNull Context context, float diameter) {
        super(context);
        this.diameter = diameter;
        setWillNotDraw(false);

        textLayoutContainer = new FrameLayout(context);
        addView(textLayoutContainer);

        for (int i = 0; i < 2; i++) {
            TextView textView = new TextView(context);
            textView.setGravity(Gravity.CENTER_HORIZONTAL);
            textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
            textView.setTextColor(Color.WHITE);
            textView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            textLayoutContainer.addView(textView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, diameter + 6, 0, 0));
            this.textView[i] = textView;
        }
        textView[1].setVisibility(View.GONE);


        xRefPaint.setColor(0xff000000);
        xRefPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        xRefPaint.setStrokeWidth(dp(3));

        crossPaint.setStrokeWidth(dp(2));
        crossPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setTextSize(int size) {
        for (int i = 0; i < 2; i++) {
            textView[i].setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        }
    }

    private final MaterialCallStyle.ButtonShape shape = new MaterialCallStyle.ButtonShape();
    private boolean materialCompact;

    public void setMaterialCompact(boolean compact) {
        if (materialCompact == compact) return;
        materialCompact = compact;
        materialShape = false;
        setMaterialShape(materialPill);
    }

    public void setMaterialShape(boolean pill) {
        if (materialShape && materialPill == pill) return;
        materialShape = true;
        materialPill = pill;
        for (TextView label : textView) {
            label.setGravity(pill ? Gravity.CENTER : Gravity.CENTER_HORIZONTAL);
            label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, pill ? 19 : 11);
            label.setTypeface(pill ? AndroidUtilities.bold() : android.graphics.Typeface.DEFAULT);
            label.setLayoutParams(LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT,
                    pill ? MaterialCallStyle.BUTTON_HEIGHT : LayoutHelper.WRAP_CONTENT, 0,
                    pill ? 34 : 0, pill ? 0 : materialCompact ? diameter + 6 : 75, 0, 0));
        }
        rippleDrawable = null;
        invalidate();
    }

    public float getIconCenterX() {
        if (materialPill && currentText != null) {
            return getWidth() / 2f - textView[0].getPaint().measureText(currentText) / 2f - dp(5);
        }
        return getWidth() / 2f;
    }

    public void setDrawBackground(boolean value) {
        drawBackground = value;
    }

    public void setDrawRipple(boolean value) {
        drawRipple = value;
    }

    public void setPressedBtn(boolean pressed) {
        if (pressedScaleAnimator != null) {
            pressedScaleAnimator.cancel();
        }
        pressedScaleAnimator = ValueAnimator.ofFloat(pressedScale, pressed ? 0.8f : 1f);
        pressedScaleAnimator.addUpdateListener(animation -> {
            pressedScale = (float) animation.getAnimatedValue();
            invalidate();
        });
        pressedScaleAnimator.setDuration(150);
        pressedScaleAnimator.start();
    }

    @SuppressLint("DrawAllocation")
    @Override
    protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.scale(pressedScale, pressedScale, getMeasuredWidth() / 2f, getMeasuredHeight() / 2f);

        if (animateBackground && replaceProgress != 0) {
            circlePaint.setColor(ColorUtils.blendARGB(backgroundColor, animateToBackgroundColor, replaceProgress));
        } else {
            circlePaint.setColor(backgroundColor);
        }

        if (contrastTintView != null && contrastPalette != null) {
            final int fill = circlePaint.getColor();
            if (!contrastInitialized || contrastFill != fill) {
                final int ink = MaterialCallStyle.contrastControlInk(fill, contrastPalette);
                if (!contrastInitialized || ink != contrastInk) contrastTintView.setColorFilter(ink, PorterDuff.Mode.SRC_IN);
                contrastFill = fill;
                contrastInk = ink;
                contrastInitialized = true;
            }
        }

        float cx = getIconCenterX();
        float face = materialShape && !materialCompact ? MaterialCallStyle.BUTTON_HEIGHT : diameter;
        float cy = dp(face) / 2f;
        float radius = dp(face) / 2f;
        float shapeWidth = materialShape ? getWidth() / 2f - (materialPill ? 0 : dp(2)) : radius;
        float round = materialPill ? radius : dp(18);
        if (drawBackground) {
            if (materialShape && !materialCompact && !materialPill) {
                shape.draw(canvas, this, dp(2), cy + radius, false, circlePaint);
            } else if (materialShape) {
                canvas.drawRoundRect(getWidth() / 2f - shapeWidth, 0, getWidth() / 2f + shapeWidth, cy + radius,
                        round, round, circlePaint);
            } else {
                canvas.drawCircle(cx, cy, radius, circlePaint);
            }
        }
        if (rippleDrawable == null) {
            rippleDrawable = materialShape
                    ? MaterialCallStyle.control(Math.round(materialPill ? face / 2f : 18), Color.TRANSPARENT, Color.WHITE)
                    : Theme.createSimpleSelectorCircleDrawable(dp(diameter), 0, Color.BLACK);
            rippleDrawable.setCallback(this);
        }
        if (drawRipple) {
            rippleDrawable.setBounds((int) (getWidth() / 2f - shapeWidth), (int) (cy - radius),
                    (int) (getWidth() / 2f + shapeWidth), (int) (cy + radius));
            rippleDrawable.draw(canvas);
        }

        if (currentIconRes != 0) {
            if (drawCross || crossProgress != 0) {
                if (iconChangeColor) {
                    int color = ColorUtils.blendARGB(replaceColorFrom, currentIconColor, replaceProgress);
                    icon[0].setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.MULTIPLY));
                    crossPaint.setColor(color);
                }
                icon[0].setAlpha(255);

                if (replaceProgress != 0 && iconChangeColor) {
                    int color = ColorUtils.blendARGB(replaceColorFrom, currentIconColor, replaceProgress);
                    icon[0].setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.MULTIPLY));
                    crossPaint.setColor(color);
                }
                icon[0].setAlpha(255);

                if (drawCross && crossProgress < 1f) {
                    crossProgress += 0.08f;
                    if (crossProgress > 1f) {
                        crossProgress = 1f;
                    } else {
                        invalidate();
                    }
                } else if (!drawCross) {
                    crossProgress -= 0.08f;
                    if (crossProgress < 0) {
                        crossProgress = 0;
                    } else {
                        invalidate();
                    }
                }
                if (crossProgress > 0) {
                    int left = (int) (cx - icon[0].getIntrinsicWidth() / 2f);
                    int top = (int) (cy - icon[0].getIntrinsicHeight() / 2f);

                    float startX = materialShape ? cx - dp(12) : left + AndroidUtilities.dpf2(8) + crossOffset;
                    float startY = materialShape ? cy - dp(12) : top + AndroidUtilities.dpf2(8);

                    float endX = startX - (materialShape ? 0 : dp(1)) + dp(materialShape ? 24 : 17) * CubicBezierInterpolator.DEFAULT.getInterpolation(crossProgress);
                    float endY = startY + dp(materialShape ? 24 : 17) * CubicBezierInterpolator.DEFAULT.getInterpolation(crossProgress);

                    canvas.saveLayerAlpha(0, 0, getMeasuredWidth(), getMeasuredHeight(), 255, Canvas.ALL_SAVE_FLAG);
                    icon[0].setBounds(
                            (int) (cx - icon[0].getIntrinsicWidth() / 2f), (int) (cy - icon[0].getIntrinsicHeight() / 2f),
                            (int) (cx + icon[0].getIntrinsicWidth() / 2f), (int) (cy + icon[0].getIntrinsicHeight() / 2f)
                    );
                    icon[0].draw(canvas);

                    canvas.drawLine(startX, startY - dp(2f), endX, endY - dp(2f), xRefPaint);
                    canvas.drawLine(startX, startY, endX, endY, crossPaint);
                    canvas.restore();
                } else {
                    icon[0].setBounds(
                            (int) (cx - icon[0].getIntrinsicWidth() / 2f), (int) (cy - icon[0].getIntrinsicHeight() / 2f),
                            (int) (cx + icon[0].getIntrinsicWidth() / 2f), (int) (cy + icon[0].getIntrinsicHeight() / 2f)
                    );
                    icon[0].draw(canvas);
                }
            } else {
                for (int i = 0; i < ((replaceProgress == 0 || iconChangeColor) ? 1 : 2); i++) {
                    if (icon[i] != null) {
                        canvas.save();
                        if (replaceProgress != 0 && !iconChangeColor && icon[0] != null && icon[1] != null) {
                            float p = i == 0 ? 1f - replaceProgress : replaceProgress;
                            canvas.scale(p, p, cx, cy);
                            icon[i].setAlpha((int) (255 * p));
                        } else {
                            if (iconChangeColor) {
                                int color = ColorUtils.blendARGB(replaceColorFrom, currentIconColor, replaceProgress);
                                icon[i].setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.MULTIPLY));
                                crossPaint.setColor(color);
                            }
                            icon[i].setAlpha(255);
                        }
                        icon[i].setBounds(
                                (int) (cx - icon[i].getIntrinsicWidth() / 2f), (int) (cy - icon[i].getIntrinsicHeight() / 2f),
                                (int) (cx + icon[i].getIntrinsicWidth() / 2f), (int) (cy + icon[i].getIntrinsicHeight() / 2f)
                        );
                        icon[i].draw(canvas);

                        canvas.restore();
                    }
                }
            }
        }
        canvas.restore();
    }

    public void setBackgroundColor(int backgroundColor, int backgroundColorChecked) {
        backgroundCheck1 = backgroundColor;
        backgroundCheck2 = backgroundColorChecked;
        this.backgroundColor = ColorUtils.blendARGB(backgroundColor, backgroundColorChecked, checkedProgress);
        invalidate();
    }

    public void setData(int iconRes, int iconColor, int backgroundColor, String text, boolean cross, boolean animated) {
        setData(iconRes, iconColor, backgroundColor, 1.0f, true, text, cross, animated);
    }

    public void setData(int iconRes, int iconColor, int backgroundColor, float selectorAlpha, boolean recreateRipple, String text, boolean cross, boolean animated) {
        if (getVisibility() != View.VISIBLE) {
            animated = false;
            setVisibility(View.VISIBLE);
        }

        if (currentIconRes == iconRes && currentIconColor == iconColor && (checkable || currentBackgroundColor == backgroundColor) && (currentText != null && currentText.equals(text)) && cross == this.drawCross) {
            return;
        }

        if (rippleDrawable == null || recreateRipple) {
            if (Color.alpha(backgroundColor) == 255 && AndroidUtilities.computePerceivedBrightness(backgroundColor) > 0.5) {
                rippleDrawable = Theme.createSimpleSelectorCircleDrawable(dp(diameter), 0, ColorUtils.setAlphaComponent(Color.BLACK, (int) (255 * 0.1f * selectorAlpha)));
                rippleDrawable.setCallback(this);
            } else {
                rippleDrawable = Theme.createSimpleSelectorCircleDrawable(dp(diameter), 0, ColorUtils.setAlphaComponent(Color.WHITE, (int) (255 * 0.3f * selectorAlpha)));
                rippleDrawable.setCallback(this);
            }
        }

        if (replaceAnimator != null) {
            replaceAnimator.cancel();
        }
        animateBackground = currentBackgroundColor != backgroundColor;

        iconChangeColor = currentIconRes == iconRes;
        if (iconChangeColor) {
            replaceColorFrom = currentIconColor;
        }
        currentIconRes = iconRes;
        currentIconColor = iconColor;
        currentBackgroundColor = backgroundColor;
        currentText = text;
        drawCross = cross;

        if (!animated) {
            if (iconRes != 0) {
                icon[0] = ContextCompat.getDrawable(getContext(), iconRes).mutate();
                icon[0].setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.MULTIPLY));
            }
            crossPaint.setColor(iconColor);
            if (!checkable) {
                this.backgroundColor = backgroundColor;
            }
            textView[0].setText(text);
            crossProgress = drawCross ? 1f : 0;
            iconChangeColor = false;
            replaceProgress = 0f;
            invalidate();
        } else {
            if (!iconChangeColor && iconRes != 0) {
                icon[1] = ContextCompat.getDrawable(getContext(), iconRes).mutate();
                icon[1].setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.MULTIPLY));
            }
            if (!checkable) {
                this.animateToBackgroundColor = backgroundColor;
            }

            boolean animateText = !textView[0].getText().toString().equals(text);

            if (!animateText) {
                textView[0].setText(text);
            } else {
                textView[1].setText(text);
                textView[1].setVisibility(View.VISIBLE);
                textView[1].setAlpha(0);
                textView[1].setScaleX(0);
                textView[1].setScaleY(0);
            }
            replaceAnimator = ValueAnimator.ofFloat(0, 1f);
            replaceAnimator.addUpdateListener(valueAnimator -> {
                replaceProgress = (float) valueAnimator.getAnimatedValue();
                invalidate();

                if (animateText) {
                    textView[0].setAlpha(1f - replaceProgress);
                    textView[0].setScaleX(1f - replaceProgress);
                    textView[0].setScaleY(1f - replaceProgress);

                    textView[1].setAlpha(replaceProgress);
                    textView[1].setScaleX(replaceProgress);
                    textView[1].setScaleY(replaceProgress);
                }
            });
            replaceAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    replaceAnimator = null;
                    if (animateText) {
                        TextView tv = textView[0];
                        textView[0] = textView[1];
                        textView[1] = tv;
                        textView[1].setVisibility(View.GONE);
                    }

                    if (!iconChangeColor && icon[1] != null) {
                        icon[0] = icon[1];
                        icon[1] = null;
                    }
                    iconChangeColor = false;
                    if (!checkable) {
                        VoIPToggleButton.this.backgroundColor = animateToBackgroundColor;
                    }
                    replaceProgress = 0f;
                    invalidate();
                }
            });
            replaceAnimator.setDuration(150).start();
            invalidate();
        }
    }

    public void setCrossOffset(float crossOffset) {
        this.crossOffset = crossOffset;
    }

    public View getTextView() {
        return textView[0];
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        if (rippleDrawable != null) {
            rippleDrawable.setState(getDrawableState());
        }
    }

    @Override
    public boolean verifyDrawable(@NonNull Drawable drawable) {
        return rippleDrawable == drawable || super.verifyDrawable(drawable);
    }

    @Override
    public void jumpDrawablesToCurrentState() {
        super.jumpDrawablesToCurrentState();
        if (rippleDrawable != null) {
            rippleDrawable.jumpToCurrentState();
        }
    }

    //animate background if true
    public void setCheckable(boolean checkable) {
        this.checkable = checkable;
    }

    public void setChecked(boolean value, boolean animated) {
        if (checked == value) {
            return;
        }
        checked = value;
        if (checkable) {
            if (animated) {
                if (checkAnimator != null) {
                    checkAnimator.removeAllListeners();
                    checkAnimator.cancel();
                }
                checkAnimator = ValueAnimator.ofFloat(checkedProgress, checked ? 1f : 0);
                checkAnimator.addUpdateListener(valueAnimator -> {
                    checkedProgress = (float) valueAnimator.getAnimatedValue();
                    setBackgroundColor(backgroundCheck1, backgroundCheck2);
                });
                checkAnimator.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        checkedProgress = checked ? 1f : 0;
                        setBackgroundColor(backgroundCheck1, backgroundCheck2);
                    }
                });
                checkAnimator.setDuration(150);
                checkAnimator.start();
            } else {
                checkedProgress = checked ? 1f : 0;
                setBackgroundColor(backgroundCheck1, backgroundCheck2);
            }
        }
    }

    public boolean isChecked() {
        return checked;
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setText(currentText);
        if (checkable) {
            info.setClassName(ToggleButton.class.getName());
            info.setCheckable(true);
            info.setChecked(checked);
        } else {
            info.setClassName(Button.class.getName());
        }
    }

    public void shakeView() {
        AndroidUtilities.shakeView(textView[0]);
        AndroidUtilities.shakeView(textView[1]);
    }

    public void showText(boolean show, boolean animated) {
        if (animated) {
            float a = show ? 1f : 0;
            if (textLayoutContainer.getAlpha() != a) {
                textLayoutContainer.animate().alpha(a).start();
            }
        } else {
            textLayoutContainer.animate().cancel();
            textLayoutContainer.setAlpha(show ? 1f : 0);
        }
    }
}
