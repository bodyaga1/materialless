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
import android.text.Layout;
import android.graphics.RectF;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

@SuppressLint("ViewConstructor")
public class VoIPStatusTextView extends FrameLayout {

    TextView[] textView = new TextView[2];
    TextView reconnectTextView;
    TextView badConnectionTextView;
    FrameLayout badConnectionLayer;
    VoIPTimerView timerView;

    CharSequence nextTextToSet;
    boolean animationInProgress;

    ValueAnimator animator;
    boolean timerShowing;

    VoIPBackgroundProvider backgroundProvider;
    private final MaterialCallStyle.Palette material = MaterialCallStyle.enabled() ? MaterialCallStyle.palette() : null;
    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillBounds = new RectF();
    private View pillOut, pillIn;
    private float pillProgress;
    private View pillView;
    private float drawnWidth;
    private ValueAnimator widthAnimator;

    private float contentWidth(View view) {
        if (view == timerView) return timerView.getContentWidth();
        if (view instanceof TextView text) return Layout.getDesiredWidth(text.getText(), text.getPaint());
        return 0f;
    }

    private float pillWidth(View view) {
        return Math.max(0, Math.min(getWidth(), contentWidth(view) + getPaddingLeft() + getPaddingRight()));
    }

    private float pillHeight(View view) {
        return getPaddingTop() + getPaddingBottom() + Math.max(dp(20), view == null ? 0 : view.getMeasuredHeight());
    }

    private void stopTransition() {
        nextTextToSet = null;
        if (animator != null) {
            animator.removeAllListeners();
            animator.cancel();
            animator = null;
        }
        if (widthAnimator != null) widthAnimator.cancel();
        for (View child : new View[]{textView[0], textView[1], timerView}) {
            child.setAlpha(1f);
            child.setTranslationY(0f);
        }
        pillOut = pillIn = null;
        animationInProgress = false;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (material == null) return;
        View active = pillView == null ? textView[0] : pillView;
        if (pillOut != null && pillIn != null) {
            drawnWidth = AndroidUtilities.lerp(pillWidth(pillOut), pillWidth(pillIn), pillProgress);
        } else if (widthAnimator == null || !widthAnimator.isRunning()) {
            drawnWidth = pillWidth(active);
        }
        float height = pillOut == null || pillIn == null ? pillHeight(active)
                : AndroidUtilities.lerp(pillHeight(pillOut), pillHeight(pillIn), pillProgress);
        pillBounds.set((getWidth() - drawnWidth) / 2f, 0, (getWidth() + drawnWidth) / 2f, height);
        pillPaint.setColor(material.highlight() | 0xff000000);
        canvas.drawRoundRect(pillBounds, height / 2f, height / 2f, pillPaint);
    }

    @Override protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
        if (material == null || child != textView[0] && child != textView[1] && child != timerView) {
            return super.drawChild(canvas, child, drawingTime);
        }
        int save = canvas.save();
        canvas.clipRect(pillBounds);
        boolean result = super.drawChild(canvas, child, drawingTime);
        canvas.restoreToCount(save);
        return result;
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        // Long-running calls grow by a digit only; animate that small content width
        // change too instead of resizing the screen-wide parent or flashing the pill.
        if (material != null && pillOut == null && pillView == timerView && drawnWidth > 0) {
            float target = pillWidth(timerView);
            if (Math.abs(drawnWidth - target) > .5f) {
                if (widthAnimator != null) widthAnimator.cancel();
                widthAnimator = ValueAnimator.ofFloat(drawnWidth, target);
                widthAnimator.addUpdateListener(animation -> {
                    drawnWidth = (float) animation.getAnimatedValue();
                    invalidate();
                });
                widthAnimator.setDuration(180);
                widthAnimator.setInterpolator(CubicBezierInterpolator.DEFAULT);
                widthAnimator.start();
            }
        }
        invalidate();
    }

    public VoIPStatusTextView(@NonNull Context context, VoIPBackgroundProvider backgroundProvider) {
        super(context);
        this.backgroundProvider = backgroundProvider;
        if (material != null) setWillNotDraw(false);

        for (int i = 0; i < 2; i++) {
            textView[i] = new TextView(context);
            textView[i].setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            textView[i].setTextColor(MaterialCallStyle.enabled() ? MaterialCallStyle.palette().onHighlight() : Color.WHITE);
            textView[i].setGravity(Gravity.CENTER_HORIZONTAL);
            if (material == null) addView(textView[i]);
            else addView(textView[i], LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        }

        badConnectionLayer = new FrameLayout(context);
        badConnectionTextView = new TextView(context) {

            private final RectF bgRect = new RectF();

            {
                backgroundProvider.attach(this);
            }

            @Override
            protected void onDraw(Canvas canvas) {
                bgRect.set(0, 0, getWidth(), getHeight());
                float x = getX() + ((View) getParent()).getX() + VoIPStatusTextView.this.getX() + ((View) VoIPStatusTextView.this.getParent()).getX();
                float y = getY() + ((View) getParent()).getY() + VoIPStatusTextView.this.getY() + ((View) VoIPStatusTextView.this.getParent()).getY();
                backgroundProvider.setDarkTranslation(x, y);
                canvas.drawRoundRect(bgRect, dp(16), dp(16), backgroundProvider.getDarkPaint());
                super.onDraw(canvas);
            }
        };
        badConnectionTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        badConnectionTextView.setTextColor(Color.WHITE);
        badConnectionTextView.setGravity(Gravity.CENTER_HORIZONTAL);
        badConnectionTextView.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(2), AndroidUtilities.dp(12), AndroidUtilities.dp(2));
        badConnectionTextView.setText(LocaleController.getString(R.string.VoipWeakNetwork));
        badConnectionLayer.addView(badConnectionTextView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 0));
        badConnectionLayer.setVisibility(View.GONE);
        addView(badConnectionLayer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, material == null ? 44 : 60, 0, 0));

        reconnectTextView = new TextView(context);
        reconnectTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        reconnectTextView.setTextColor(Color.WHITE);
        reconnectTextView.setGravity(Gravity.CENTER_HORIZONTAL);
        addView(reconnectTextView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, material == null ? 22 : 38, 0, 0));

        SpannableStringBuilder ssb = new SpannableStringBuilder(LocaleController.getString(R.string.VoipReconnecting));
        SpannableString ell = new SpannableString(".");
        ell.setSpan(new VoIPEllipsizeSpan(reconnectTextView), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ssb.append(ell);
        reconnectTextView.setText(ssb);
        reconnectTextView.setVisibility(View.GONE);

        timerView = new VoIPTimerView(context);
        addView(timerView, material == null
                ? LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT)
                : LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        if (material != null) timerView.setVisibility(View.GONE);
    }

    public void setText(String text, boolean ellipsis, boolean animated) {
        CharSequence nextString = text;
        if (ellipsis) {
            SpannableStringBuilder ssb = new SpannableStringBuilder(text);
            SpannableString ell = new SpannableString(".");
            ell.setSpan(new VoIPEllipsizeSpan(textView), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ssb.append(ell);
            nextString = ssb;
        }

        setTextInternal(nextString, animated);
    }

    private void setTextInternal(CharSequence nextString, boolean animated) {
        if (TextUtils.isEmpty(textView[0].getText())) {
            animated = false;
        }

        if (!animated) {
            stopTransition();
            timerShowing = false;
            pillOut = pillIn = null;
            pillView = textView[0];
            textView[0].setText(nextString);
            textView[0].setVisibility(View.VISIBLE);
            textView[1].setVisibility(View.GONE);
            timerView.setVisibility(View.GONE);
            invalidate();

        } else {
            if (animationInProgress) {
                nextTextToSet = nextString;
                return;
            }

            if (timerShowing) {
                textView[0].setText(nextString);
                timerShowing = false;
                replaceViews(timerView, textView[0], null);
            } else {
                if (!TextUtils.equals(textView[0].getText(), nextString)) {
                    textView[1].setText(nextString);
                    replaceViews(textView[0], textView[1], () -> {
                        TextView v = textView[0];
                        textView[0] = textView[1];
                        textView[1] = v;
                    });
                }
            }
        }
    }

    public void showTimer(boolean animated) {
        if (TextUtils.isEmpty(textView[0].getText())) {
            animated = false;
        }
        if (timerShowing) {
            return;
        }
        timerView.updateTimer();
        if (!animated) {
            stopTransition();
            timerShowing = true;
            pillOut = pillIn = null;
            pillView = timerView;
            textView[0].setVisibility(View.GONE);
            textView[1].setVisibility(View.GONE);
            timerView.setVisibility(View.VISIBLE);
            invalidate();
        } else {
            if (animationInProgress) {
                nextTextToSet = "timer";
                return;
            }
            timerShowing = true;
            replaceViews(textView[0], timerView, null);
        }
    }


    private void replaceViews(View out, View in, Runnable onEnd) {
        out.setVisibility(View.VISIBLE);
        in.setVisibility(View.VISIBLE);
        if (material != null) {
            if (widthAnimator != null) widthAnimator.cancel();
            pillOut = out;
            pillIn = in;
            pillProgress = 0f;
            invalidate();
        }

        in.setTranslationY(AndroidUtilities.dp(15));
        in.setAlpha(0f);
        animationInProgress = true;
        animator = ValueAnimator.ofFloat(0, 1f);
        animator.addUpdateListener(valueAnimator -> {
            float v = (float) valueAnimator.getAnimatedValue();
            in.setTranslationY(AndroidUtilities.dp(8) * (1f - v));
            in.setAlpha(material == null ? v : Math.max(0f, (v - .35f) / .65f));
            out.setTranslationY(-AndroidUtilities.dp(6) * v);
            out.setAlpha(material == null ? 1f - v : Math.max(0f, 1f - v / .65f));
            if (material != null) {
                pillProgress = v;
                invalidate();
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                out.setVisibility(View.GONE);
                out.setAlpha(1f);
                out.setTranslationY(0);
                out.setScaleY(1f);
                out.setScaleX(1f);

                in.setAlpha(1f);
                in.setTranslationY(0);
                in.setVisibility(View.VISIBLE);
                in.setScaleY(1f);
                in.setScaleX(1f);

                if (onEnd != null) {
                    onEnd.run();
                }
                animationInProgress = false;
                pillOut = pillIn = null;
                pillView = in;
                invalidate();
                if (nextTextToSet != null) {
                    CharSequence queued = nextTextToSet;
                    nextTextToSet = null;
                    if (queued.equals("timer")) {
                        showTimer(true);
                    } else {
                        setTextInternal(queued, true);
                    }
                }
            }
        });
        animator.setDuration(250).setInterpolator(CubicBezierInterpolator.DEFAULT);
        animator.start();
    }

    public void setSignalBarCount(int count) {
        timerView.setSignalBarCount(count);
    }

    public void showReconnect(boolean showReconnecting, boolean animated) {
        if (!animated) {
            reconnectTextView.animate().setListener(null).cancel();
            reconnectTextView.setVisibility(showReconnecting ? View.VISIBLE : View.GONE);
        } else {
            if (showReconnecting) {
                if (reconnectTextView.getVisibility() != View.VISIBLE) {
                    reconnectTextView.setVisibility(View.VISIBLE);
                    reconnectTextView.setAlpha(0);
                }
                reconnectTextView.animate().setListener(null).cancel();
                reconnectTextView.animate().alpha(1f).setDuration(150).start();
            } else {
                reconnectTextView.animate().alpha(0).setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        reconnectTextView.setVisibility(View.GONE);
                    }
                }).setDuration(150).start();
            }
        }
    }

    public void showBadConnection(boolean showBadConnection, boolean animated) {
        if (!animated) {
            badConnectionLayer.animate().setListener(null).cancel();
            badConnectionLayer.setVisibility(showBadConnection ? View.VISIBLE : View.GONE);
        } else {
            if (showBadConnection) {
                if (badConnectionLayer.getVisibility() == View.VISIBLE) {
                    return;
                }
                badConnectionLayer.setVisibility(View.VISIBLE);
                badConnectionLayer.setAlpha(0f);
                badConnectionLayer.setScaleY(0.6f);
                badConnectionLayer.setScaleX(0.6f);
                badConnectionLayer.animate().setListener(null).cancel();
                badConnectionLayer.animate().alpha(1f).scaleX(1f).scaleY(1f)
                        .setInterpolator(CubicBezierInterpolator.EASE_OUT_BACK)
                        .setDuration(300).start();
            } else {
                if (badConnectionLayer.getVisibility() == View.GONE) {
                    return;
                }
                badConnectionLayer.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setInterpolator(CubicBezierInterpolator.DEFAULT).setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        badConnectionLayer.setVisibility(View.GONE);
                    }
                }).setDuration(300).start();
            }
        }
    }

    public void setDrawCallIcon() {
        timerView.setDrawCallIcon();
    }
}
