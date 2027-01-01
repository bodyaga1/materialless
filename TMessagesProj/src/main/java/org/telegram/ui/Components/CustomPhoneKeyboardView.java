package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.PorterDuff;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.TextPaint;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.EditText;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.GestureDetectorCompat;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;

import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.helpers.LoginTheme;

public class CustomPhoneKeyboardView extends ViewGroup {
    public final static int KEYBOARD_HEIGHT_DP = 230;

    private final static int SIDE_PADDING = 10, BUTTON_PADDING = 6;

    private final ImageView backButton;
    private final boolean loginStyle;
    private int lastLoginFill;
    private EditText editText;
    private final View[] views = new View[12];

    private View viewToFindFocus;

    private boolean dispatchBackWhenEmpty;
    private boolean runningLongClick;
    private final Runnable onBackButton = () -> {
        checkFindEditText();
        final EditText target = editText;
        if (target == null || target.length() == 0 && !dispatchBackWhenEmpty) return;

        try {
            if (!NekoConfig.disableVibration.Bool()) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
            playSoundEffect(SoundEffectConstants.CLICK);
        } catch (Exception ignore) {}
        if (target instanceof AnimatedPhoneNumberEditText) {
            if (target.length() == 0) {
                // The phone field forwards an empty backspace to the country code.
                // Call the field directly; this keyboard has no IME input connection.
                target.onKeyDown(KeyEvent.KEYCODE_DEL, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL));
            } else {
                editPhoneNumber(target, "");
            }
        } else {
            // Keep the code/PIN fields' key handling (including advancing between fields).
            target.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL));
            target.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL));
        }

        if (runningLongClick) {
            postDelayed(this.onBackButton, 50);
        }
    };

    private boolean postedLongClick;
    private final Runnable detectLongClick = () -> {
        postedLongClick = false;
        runningLongClick = true;
        onBackButton.run();
    };

    public CustomPhoneKeyboardView(Context context) {
        this(context, LoginTheme.isActive());
    }

    public CustomPhoneKeyboardView(Context context, boolean loginStyle) {
        super(context);
        this.loginStyle = loginStyle;

        for (int i = 0; i < 11; i++) {
            if (i == 9) continue;

            String symbols;
            switch (i) {
                default:
                case 0:
                    symbols = "";
                    break;
                case 1:
                    symbols = "ABC";
                    break;
                case 2:
                    symbols = "DEF";
                    break;
                case 3:
                    symbols = "GHI";
                    break;
                case 4:
                    symbols = "JKL";
                    break;
                case 5:
                    symbols = "MNO";
                    break;
                case 6:
                    symbols = "PQRS";
                    break;
                case 7:
                    symbols = "TUV";
                    break;
                case 8:
                    symbols = "WXYZ";
                    break;
                case 10:
                    symbols = "+";
                    break;
            }
            String num = String.valueOf(i != 10 ? i + 1 : 0);
            views[i] = new NumberButtonView(context, num, loginStyle ? "" : symbols, loginStyle);
            views[i].setOnClickListener(v -> {
                checkFindEditText();
                final EditText target = editText;
                if (target == null) return;

                try {
                    if (!NekoConfig.disableVibration.Bool()) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                } catch (Exception ignore) {}
                // Phone number formatters must see the real insertion/deletion and cursor,
                // not a synthetic notification of replacing the entire field.
                if (target instanceof AnimatedPhoneNumberEditText) {
                    editPhoneNumber(target, num);
                    return;
                }
                if (target instanceof EditTextBoldCursor) {
                    ((EditTextBoldCursor) target).setTextWatchersSuppressed(true, false);
                }

                try {
                    Editable text = target.getText();
                    int newSelection = target.getSelectionEnd() == target.length() ? -1 : target.getSelectionStart() + num.length();
                    if (target.getSelectionStart() != -1 && target.getSelectionEnd() != -1) {
                        target.setText(text.replace(target.getSelectionStart(), target.getSelectionEnd(), num));
                        target.setSelection(newSelection == -1 ? target.length() : newSelection);
                    } else {
                        target.setText(num);
                        target.setSelection(target.length());
                    }
                } finally {
                    // A watcher can move focus to the next code cell. Always restore the
                    // exact field whose listeners we suppressed, not the mutable binding.
                    if (target instanceof EditTextBoldCursor) {
                        ((EditTextBoldCursor) target).setTextWatchersSuppressed(false, true);
                    }
                }
            });
            addView(views[i]);
        }

        GestureDetectorCompat backDetector = setupBackButtonDetector(context);
        backButton = new ImageView(context) {
            @SuppressLint("ClickableViewAccessibility")
            @Override
            public boolean onTouchEvent(MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                    if (postedLongClick || runningLongClick) {
                        postedLongClick = false;
                        runningLongClick = false;
                        removeCallbacks(detectLongClick);
                        removeCallbacks(onBackButton);
                    }
                }
                super.onTouchEvent(event);
                return backDetector.onTouchEvent(event);
            }
        };
        backButton.setImageResource(R.drawable.msg_clear_input);
        if (loginStyle) {
            backButton.setColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), PorterDuff.Mode.SRC_ATOP);
        } else {
            ThemeBind.colorFilter(backButton, Theme.key_windowBackgroundWhiteBlackText, PorterDuff.Mode.SRC_ATOP);
        }
        int pad = dp(11);
        backButton.setPadding(pad, pad, pad, pad);
        backButton.setOnClickListener(v -> {});
        addView(views[11] = backButton);

        for (int a = 0; a < views.length; a++) {
            final View v = views[a];
            if (v == null) continue;
            ScaleStateListAnimator.apply(v, 0.02f, 1.2f);
            if (loginStyle) {
                v.setBackground(loginButtonDrawable());
            } else {
                setButtonBackground(v, a);
            }
        }
    }

    @Override
    public boolean canScrollHorizontally(int direction) {
        return true;
    }

    public void setDispatchBackWhenEmpty(boolean dispatchBackWhenEmpty) {
        this.dispatchBackWhenEmpty = dispatchBackWhenEmpty;
    }

    private GestureDetectorCompat setupBackButtonDetector(Context context) {
        int touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        return new GestureDetectorCompat(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(@NonNull MotionEvent e) {
                if (postedLongClick) {
                    removeCallbacks(detectLongClick);
                }
                postedLongClick = true;
                postDelayed(detectLongClick, 200);
                onBackButton.run();
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, @NonNull MotionEvent e2, float distanceX, float distanceY) {
                if ((postedLongClick || runningLongClick) && (Math.abs(distanceX) >= touchSlop || Math.abs(distanceY) >= touchSlop)) {
                    postedLongClick = false;
                    runningLongClick = false;
                    removeCallbacks(detectLongClick);
                    removeCallbacks(onBackButton);
                }
                return false;
            }
        });
    }

    public void setViewToFindFocus(View viewToFindFocus) {
        this.viewToFindFocus = viewToFindFocus;
        if (viewToFindFocus != null) {
            for (View key : views) {
                if (key != null) key.setFocusable(false);
            }
        }
    }

    private static void editPhoneNumber(EditText target, String digit) {
        Editable number = target.getText();
        int start = target.getSelectionStart(), end = target.getSelectionEnd();
        if (start < 0 || end < 0) {
            start = end = number.length();
            target.setSelection(end);
        }
        int from = Math.min(start, end), to = Math.max(start, end);
        if (digit.isEmpty() && from == to) {
            if (from == 0) return;
            from--;
        }
        number.replace(from, to, digit);
    }

    public void checkFindEditText() {
        if (viewToFindFocus == null) return;
        View focus = viewToFindFocus.findFocus();
        if (focus instanceof EditText && focus.isShown() && focus.isEnabled()) {
            if (focus != editText) {
                setEditText((EditText) focus);
            }
            return;
        }
        // A previous login step can remain alive (or visible during its exit
        // animation). Never let its cached field consume this step's taps.
        if (editText != null) {
            ViewParent parent = editText.getParent();
            while (parent != null && parent != viewToFindFocus) {
                parent = parent.getParent();
            }
            if (parent == null || !editText.isShown() || !editText.isEnabled()) {
                setEditText(null);
            }
        }
    }

    public void setEditText(EditText editText) {
        this.editText = editText;
        dispatchBackWhenEmpty = false;
    }

    private int btnWidth() {
        return loginStyle
                ? (getWidth() - dp(18 * 2 + 8 * 2)) / 3
                : (getWidth() - dp(SIDE_PADDING * 2 + BUTTON_PADDING * 2)) / 3;
    }

    private int btnHeight() {
        return loginStyle
                ? (getHeight() - dp(2 + 8 * 3 + 8)) / 4
                : (getHeight() - dp(SIDE_PADDING * 3 + BUTTON_PADDING * 2)) / 4;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int btnWidth = btnWidth();
        int btnHeight = btnHeight();
        int side = dp(loginStyle ? 18 : SIDE_PADDING);
        int gap = dp(loginStyle ? 8 : BUTTON_PADDING);
        int topPad = dp(loginStyle ? 2 : SIDE_PADDING);

        for (int i = 0; i < views.length; i++) {
            int rowX = i % 3, rowY = i / 3;
            int left = rowX * (btnWidth + gap) + side;
            int top = rowY * (btnHeight + gap) + topPad;
            if (views[i] != null) {
                views[i].layout(left, top, left + btnWidth, top + btnHeight);
            }
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec));

        int btnWidth = btnWidth();
        int btnHeight = btnHeight();

        for (View v : views) {
            if (v != null) {
                v.measure(MeasureSpec.makeMeasureSpec(btnWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(btnHeight, MeasureSpec.EXACTLY));
            }
        }
    }

    private static Drawable loginButtonDrawable() {
        return Theme.createSimpleSelectorRoundRectDrawable(dp(18), LoginTheme.containerHigh(),
                ColorUtils.setAlphaComponent(LoginTheme.primary(), 0x33));
    }

    private static Drawable getButtonDrawable(int index) {
        final boolean isTop = index < 3;        // 0 1 2
        final boolean isLeft = index % 3 == 0;  // 0 3 6 9
        final boolean isRight = index % 3 == 2; // 2 5 8 11
        final boolean isBottom = index > 8;     // 9 10 11

        final int defaultColor = Theme.getColor(Theme.key_listSelector);
        final int pressedColor = ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_listSelector), 30);

        return Theme.createSimpleSelectorRoundRectDrawable(
            dp(isLeft && isTop ? 24 : 12),
            dp(isRight && isTop ? 24 : 12),
            dp(isRight && isBottom ? 24 : 12),
            dp(/*index == 10 || index == 6 ||*/ isLeft && isBottom ? 24 : 12),
            defaultColor, pressedColor, pressedColor);
    }

    // background recolored in place on theme changes (content: listSelector, ripple: listSelector with alpha 30)
    private static void setButtonBackground(View v, int index) {
        ThemeBind.selectorBackground(v, getButtonDrawable(index), ThemeBind.of(Theme.key_listSelector), ThemeBind.alpha(Theme.key_listSelector, 30));
    }

    private int lastBackButtonColor, lastButtonsSelectorColor;

    // called from LoginActivity.updateColors (every theme frame): recolor in place, no allocations
    public void updateColors() {
        if (loginStyle) {
            backButton.setColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText), PorterDuff.Mode.SRC_ATOP);
            final int fill = LoginTheme.containerHigh();
            final boolean fillChanged = fill != lastLoginFill;
            lastLoginFill = fill;
            for (View v : views) {
                if (v == null) continue;
                if (fillChanged || v.getBackground() == null) {
                    v.setBackground(loginButtonDrawable());
                }
                if (v instanceof NumberButtonView) {
                    ((NumberButtonView) v).updateColors();
                }
            }
            return;
        }
        final int backColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        if (backColor != lastBackButtonColor || backButton.getColorFilter() == null) {
            lastBackButtonColor = backColor;
            backButton.setColorFilter(backColor, PorterDuff.Mode.SRC_ATOP);
        }
        final int defaultColor = Theme.getColor(Theme.key_listSelector);
        final int pressedColor = ColorUtils.setAlphaComponent(defaultColor, 30);
        final boolean selectorChanged = defaultColor != lastButtonsSelectorColor;
        lastButtonsSelectorColor = defaultColor;
        for (int a = 0; a < views.length; a++) {
            View v = views[a];
            if (v != null) {
                if (v.getBackground() != null) {
                    if (selectorChanged) {
                        Theme.setSelectorDrawableColor(v.getBackground(), defaultColor, false);
                        Theme.setSelectorDrawableColor(v.getBackground(), pressedColor, true);
                    }
                } else {
                    setButtonBackground(v, a);
                }

                if (v instanceof NumberButtonView) {
                    ((NumberButtonView) v).updateColors();
                }
            }
        }
    }

    private final static class NumberButtonView extends View implements Theme.Colorable {
        private final TextPaint numberTextPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint symbolsTextPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final String mNumber;
        private final String mSymbols;
        private final Rect rect = new Rect();

        private final boolean loginStyle;

        public NumberButtonView(Context context, String number, String symbols, boolean loginStyle) {
            super(context);
            mNumber = number;
            mSymbols = symbols;
            this.loginStyle = loginStyle;

            numberTextPaint.setTextSize(dp(loginStyle ? 26 : 24));
            if (loginStyle) {
                numberTextPaint.setTypeface(org.telegram.messenger.AndroidUtilities.bold());
            }
            symbolsTextPaint.setTextSize(dp(14));

            applyColors();
        }

        private void applyColors() {
            numberTextPaint.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            symbolsTextPaint.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText));
        }

        @Override
        public void updateColors() {
            applyColors();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float symbolsWidth = symbolsTextPaint.measureText(mSymbols);
            float numberWidth = numberTextPaint.measureText(mNumber);

            numberTextPaint.getTextBounds(mNumber, 0, mNumber.length(), rect);
            float textOffsetNumber = rect.height() / 2f;
            symbolsTextPaint.getTextBounds(mSymbols, 0, mSymbols.length(), rect);
            float textOffsetSymbols = rect.height() / 2f;

            if (loginStyle) {
                canvas.drawText(mNumber, (getWidth() - numberWidth) / 2f, getHeight() / 2f + textOffsetNumber, numberTextPaint);
                return;
            }
            canvas.drawText(mNumber, getWidth() * 0.25f - numberWidth / 2f, getHeight() / 2f + textOffsetNumber, numberTextPaint);
            canvas.drawText(mSymbols, getWidth() * 0.7f - symbolsWidth / 2f, getHeight() / 2f + textOffsetSymbols, symbolsTextPaint);
        }
    }
}
