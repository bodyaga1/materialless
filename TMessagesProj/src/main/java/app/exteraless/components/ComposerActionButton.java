package app.exteraless.components;

import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.PathInterpolator;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.appearance.InputPlate;
import app.exteraless.appearance.ChatHeaderUiHelper;
import app.exteraless.appearance.MaterialMotion;
import tw.nekomimi.nekogram.NekoConfig;

/** Left composer control with a hold-and-slide alternate action. */
public final class ComposerActionButton extends View {
    public interface Delegate {
        void onPrimary(ComposerActionState.Action action);
        void onSilentToggle();
        void onSelectionChanged();
    }

    private final ComposerActionState state = new ComposerActionState();
    private final Delegate delegate;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.text.TextPaint labelPaint = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Drawable attachIcon;
    private final Drawable bellIcon;
    private final int slop;
    private String botTitle = "Open";
    private boolean commands, compact;
    private boolean silent;
    private int diameter;
    private float downX, downY;
    private boolean tracking, held, moved;
    private ViewGroup overlayHost;
    private Theme.ResourcesProvider colors;
    private ValueAnimator resize;
    private int displayedWidth, targetWidth;
    private AlertDialog accessibilityDialog;
    private AlternateView alternateView;
    private final Rect alternateBounds = new Rect();
    private final Runnable longPress = this::showAlternate;

    public ComposerActionButton(Context context, Delegate delegate) {
        super(context);
        this.delegate = delegate;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        attachIcon = context.getDrawable(R.drawable.msg_input_attach2).mutate();
        bellIcon = context.getDrawable(R.drawable.input_notify_on).mutate();
        textPaint.setTypeface(AndroidUtilities.bold());
        textPaint.setTextSize(AndroidUtilities.dp(15));
        setClickable(true);
        setFocusable(true);
        setOnClickListener(v -> delegate.onPrimary(state.primary()));
        // TalkBack and keyboard users can choose the same action without dragging.
        setOnLongClickListener(v -> {
            if (state.alternate() == null) return false;
            cancelGesture();
            final ComposerActionState.Action alternate = state.alternate();
            final AlertDialog chooser = new AlertDialog.Builder(getContext())
                    .setItems(new String[]{alternateLabel()}, (dialog, which) -> {
                        if (isShown() && state.alternate() == alternate) selectAlternate();
                    }).create();
            accessibilityDialog = chooser;
            chooser.setOnDismissListener(dialog -> {
                if (accessibilityDialog == chooser) accessibilityDialog = null;
            });
            chooser.show();
            return true;
        });
    }

    public void configure(boolean bot, boolean channel, String title, boolean silent, int diameter) {
        configure(bot, channel, title, silent, diameter, false, false);
    }

    public void configure(boolean bot, boolean channel, String title, boolean silent, int diameter,
                          boolean commands, boolean compact) {
        ComposerActionState.Action before = state.primary();
        ComposerActionState.Action oldAlternate = state.alternate();
        state.configure(bot, channel);
        String caption = title == null || title.isEmpty() ? FloatingDockConfig.tr("Открыть", "Open") : title;
        boolean changed = before != state.primary() || oldAlternate != state.alternate()
                || this.commands != commands
                || !botTitle.equals(caption) || this.silent != silent || this.diameter != diameter;
        boolean resizeBot = !changed && this.compact != compact;
        this.commands = commands;
        this.compact = compact;
        botTitle = caption;
        this.silent = silent;
        this.diameter = diameter;
        if (changed) {
            cancelGesture();
            updateDescription();
            invalidate();
        }
        if (changed || resizeBot) updateWidth(resizeBot);
    }

    public void setPlateColors(Theme.ResourcesProvider provider) {
        colors = provider;
    }

    private void updateWidth(boolean animated) {
        if (resize != null) {
            resize.cancel();
            resize = null;
        }
        targetWidth = actionWidth(state.primary());
        if (!animated || !isAttachedToWindow() || !isShown() || !MaterialMotion.enabled()
                || displayedWidth <= 0 || displayedWidth == targetWidth) {
            displayedWidth = targetWidth;
            requestLayout();
            invalidate();
            return;
        }
        resize = ValueAnimator.ofInt(displayedWidth, targetWidth);
        resize.setDuration(MaterialMotion.duration(230));
        resize.setInterpolator(MaterialMotion.easing(new PathInterpolator(.2f, 0f, .2f, 1f)));
        resize.addUpdateListener(a -> {
            int width = (int) a.getAnimatedValue();
            if (width == displayedWidth) return;
            displayedWidth = width;
            requestLayout();
            invalidate();
            delegate.onSelectionChanged();
        });
        resize.start();
    }

    public int desiredWidth() {
        return Math.max(diameter, displayedWidth);
    }

    private int actionWidth(ComposerActionState.Action action) {
        if (action != ComposerActionState.Action.BOT || compact && state.primary() == action) return diameter;
        int labelWidth = (int) Math.ceil(textPaint.measureText(botTitle));
        int fullWidth = labelWidth + AndroidUtilities.dp(47);
        int maxWidth = Math.max(diameter, Math.min(AndroidUtilities.dp(120), Math.round(diameter * 2.3f)));
        return Math.max(diameter, Math.min(fullWidth, maxWidth));
    }

    public void reset() {
        cancelGesture();
        state.reset();
        updateDescription();
        updateWidth(false);
    }

    @Override
    protected void onMeasure(int width, int height) {
        setMeasuredDimension(desiredWidth(), diameter);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        drawAction(canvas, state.primary(), getWidth(), getHeight(), isPressed());
    }

    private void drawAction(Canvas canvas, ComposerActionState.Action action, int width, int height, boolean selected) {
        if (action == null) return;
        paint.setColor(selected ? InputPlate.circleLightIconColor() : ChatHeaderUiHelper.getButtonFillColor(colors) | 0xff000000);
        canvas.drawRoundRect(0, 0, width, height, height / 2f, height / 2f, paint);
        int color = selected ? InputPlate.circleOnLightColor() : ChatHeaderUiHelper.getButtonIconColor(colors);
        boolean showLabel = action == ComposerActionState.Action.BOT && width > height;
        float labelFraction = showLabel ? Math.min(1f, (width - height) / AndroidUtilities.dpf2(32)) : 0f;
        float cx = height / 2f + (AndroidUtilities.dp(20) - height / 2f) * labelFraction;
        float cy = height / 2f;
        int icon = AndroidUtilities.dp(23);
        paint.setColor(color);
        if (action == ComposerActionState.Action.BOT) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(AndroidUtilities.dpf2(2));
            float half = icon * .32f;
            if (commands) {
                for (int line = -1; line <= 1; line++) {
                    float y = cy + line * icon * .22f;
                    canvas.drawLine(cx - half, y, cx + half, y, paint);
                }
            } else {
                float radius = AndroidUtilities.dpf2(4);
                canvas.drawRoundRect(cx - half, cy - half, cx + half, cy + half, radius, radius, paint);
                canvas.drawLine(cx - half * .45f, cy - half * .38f, cx - half * .45f, cy + half * .38f, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            if (!showLabel) return;
            textPaint.setColor(color);
            textPaint.setAlpha(Math.round(255 * labelFraction));
            float left = AndroidUtilities.dp(34);
            float available = Math.max(0, width - left - AndroidUtilities.dp(12));
            labelPaint.set(textPaint);
            String label = android.text.TextUtils.ellipsize(botTitle, labelPaint, available,
                    android.text.TextUtils.TruncateAt.END).toString();
            canvas.drawText(label, left, cy - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint);
        } else {
            Drawable drawable = action == ComposerActionState.Action.ATTACH ? attachIcon : bellIcon;
            drawable.setColorFilter(color, PorterDuff.Mode.SRC_IN);
            drawable.setBounds(Math.round(cx - icon / 2f), Math.round(cy - icon / 2f), Math.round(cx + icon / 2f), Math.round(cy + icon / 2f));
            drawable.draw(canvas);
            if (action == ComposerActionState.Action.TOGGLE_SILENT && !silent) {
                paint.setStrokeWidth(AndroidUtilities.dp(2));
                canvas.drawLine(cx - icon / 2f, cy - icon / 2f, cx + icon / 2f, cy + icon / 2f, paint);
            }
        }
    }

    private String alternateLabel() {
        if (state.alternate() == ComposerActionState.Action.BOT) return botTitle;
        if (state.alternate() == ComposerActionState.Action.ATTACH) return LocaleController.getString(R.string.AccDescrAttachButton);
        return silent ? FloatingDockConfig.tr("Отправлять с уведомлением", "Send with notification")
                : FloatingDockConfig.tr("Отправлять без уведомления", "Send silently");
    }

    private void showAlternate() {
        if (!tracking || state.alternate() == null || !isAttachedToWindow() || !isShown()) return;
        if (!(getRootView() instanceof ViewGroup root) || held) return;
        held = true;
        removeCallbacks(longPress);
        setPressed(false);
        int[] screen = new int[2], window = new int[2];
        getLocationOnScreen(screen);
        root.getLocationOnScreen(window);
        Rect visible = new Rect();
        getWindowVisibleDisplayFrame(visible);
        final int width = actionWidth(state.alternate());
        int x = Math.max(visible.left + AndroidUtilities.dp(4), Math.min(visible.right - width - AndroidUtilities.dp(4),
                screen[0] + (getWidth() - width) / 2));
        int y = screen[1] - diameter - AndroidUtilities.dp(8);
        if (y < visible.top) y = screen[1] + getHeight() + AndroidUtilities.dp(8);
        alternateBounds.set(x, y, x + width, y + diameter);
        alternateView = new AlternateView(getContext());
        alternateView.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(diameter, MeasureSpec.EXACTLY));
        alternateView.layout(x - window[0], y - window[1], x - window[0] + width, y - window[1] + diameter);
        overlayHost = root;
        root.getOverlay().add(alternateView);
        if (MaterialMotion.enabled()) {
            alternateView.setAlpha(0f);
            alternateView.setTranslationY(AndroidUtilities.dp(10));
            alternateView.animate().alpha(1f).translationY(0).setDuration(140).start();
        }
        if (!NekoConfig.disableVibration.Bool()) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    private void selectAlternate() {
        ComposerActionState.Action action = state.selectAlternate();
        if (action == ComposerActionState.Action.TOGGLE_SILENT) delegate.onSilentToggle();
        updateDescription();
        updateWidth(true);
        delegate.onSelectionChanged();
    }

    private void updateDescription() {
        setContentDescription(state.primary() == ComposerActionState.Action.BOT ? botTitle
                : LocaleController.getString(R.string.AccDescrAttachButton));
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancelGesture();
                tracking = true;
                downX = event.getX();
                downY = event.getY();
                setPressed(true);
                getParent().requestDisallowInterceptTouchEvent(true);
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) return true;
                if (!held && state.alternate() != null && downY - event.getY() > slop
                        && Math.abs(event.getX() - downX) < getWidth() / 2f + slop) showAlternate();
                if (!held && Math.hypot(event.getX() - downX, event.getY() - downY) > slop) {
                    moved = true;
                    removeCallbacks(longPress);
                    setPressed(false);
                }
                if (held && alternateView != null) {
                    alternateView.setPressed(alternateBounds.contains((int) event.getRawX(), (int) event.getRawY()));
                    alternateView.invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                boolean select = tracking && held && alternateBounds.contains((int) event.getRawX(), (int) event.getRawY());
                boolean click = tracking && !held && !moved && event.getX() >= 0 && event.getX() < getWidth()
                        && event.getY() >= 0 && event.getY() < getHeight();
                cancelGesture();
                if (select) selectAlternate();
                else if (click) performClick();
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                cancelGesture();
                return true;
        }
        return true;
    }

    public void cancelGesture() {
        removeCallbacks(longPress);
        if (tracking && getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        tracking = held = moved = false;
        setPressed(false);
        if (overlayHost != null) {
            alternateView.animate().cancel();
            overlayHost.getOverlay().remove(alternateView);
            overlayHost = null;
            alternateView = null;
        }
        if (accessibilityDialog != null) {
            final AlertDialog dialog = accessibilityDialog;
            accessibilityDialog = null;
            dialog.dismiss();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelGesture();
        if (resize != null) updateWidth(false);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE) cancelGesture();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE && state != null) cancelGesture();
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.Button.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setLongClickable(state.alternate() != null);
        if (state.alternate() != null) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                AccessibilityNodeInfo.ACTION_LONG_CLICK, alternateLabel()));
    }

    private final class AlternateView extends View {
        AlternateView(Context context) { super(context); }
        @Override
        protected void onDraw(Canvas canvas) {
            drawAction(canvas, state.alternate(), getWidth(), getHeight(), isPressed());
        }
    }
}
