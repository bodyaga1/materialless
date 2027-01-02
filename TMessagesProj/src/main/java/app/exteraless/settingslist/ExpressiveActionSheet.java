package app.exteraless.settingslist;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.content.res.Resources;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import app.exteraless.appearance.PressMorph;

import java.util.ArrayList;

import tw.nekomimi.nekogram.ui.icons.IconsResources;

/** Grouped, scrollable profile actions. Each callback runs after the sheet is dismissed. */
public final class ExpressiveActionSheet extends BottomSheet {
    private final LinearLayout card;
    private final ScrollView scroll;
    private final ArrayList<View> actions = new ArrayList<>();
    private final ArrayList<Integer> actionStyles = new ArrayList<>();
    private final ExpressiveStyle colors;
    private final IconsResources iconResources;
    private InputSheetImeMotion inputImeMotion;
    private Runnable onInputReady;
    private boolean showInputWithoutAnimation;

    public ExpressiveActionSheet(Context context, Theme.ResourcesProvider provider, CharSequence title) {
        this(context, provider, title, false);
    }

    public ExpressiveActionSheet(Context context, Theme.ResourcesProvider provider, CharSequence title, boolean focusable) {
        super(context, focusable, provider);
        // Dialog theme wrappers may expose regular Resources. Resolve the row icons
        // through the original activity's pack-aware resources just like ShareAlert.
        Resources resources = context.getResources();
        iconResources = resources instanceof IconsResources ? (IconsResources) resources : new IconsResources(resources);
        colors = new ExpressiveStyle(provider);
        setApplyTopPadding(false);
        setApplyBottomPadding(false);
        fullWidth = true;
        occupyNavigationBar = true;
        drawNavigationBar = false;
        backgroundPaddingLeft = backgroundPaddingTop = 0;
        setDimBehindAlpha(0x99);
        setBackgroundColor(colors.surface);
        setOverlayNavBarColor(colors.surface);
        containerView = new FrameLayout(context);
        containerView.setBackground(ExpressiveStyle.shape(colors.surface, 40, 0));
        card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(24), dp(16), dp(16));

        if (title != null && title.length() > 0) {
            TextView heading = ExpressiveStyle.label(context, title, 28, colors.text, true);
            heading.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(heading, LayoutHelper.createLinear(-1, -2, 0, 0, 0, 16));
        }
        scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(card);
        setCustomView(scroll);
    }

    /** Native nested scrolling consumes the gesture first. Only the unused drag
     * at the top reaches BottomSheet, so scrolling back up cannot dismiss it. */
    public void prioritizeContentScrolling() {
        setCanDismissWithSwipe(false);
        scroll.setNestedScrollingEnabled(true);
    }

    private boolean adaptiveContentScrolling, overflowPriority, defaultNestedScrolling;

    public void prioritizeContentScrollingWhenOverflowing() {
        adaptiveContentScrolling = true;
        defaultNestedScrolling = scroll.isNestedScrollingEnabled();
    }

    private void updateAdaptiveContentScrolling() {
        int viewport = scroll.getHeight() - scroll.getPaddingTop() - scroll.getPaddingBottom();
        if (viewport <= 0) return;
        boolean overflowing = card.getHeight() > viewport;
        if (overflowing == overflowPriority) return;
        overflowPriority = overflowing;
        if (overflowing) {
            prioritizeContentScrolling();
        } else {
            scroll.setNestedScrollingEnabled(defaultNestedScrolling);
            setCanDismissWithSwipe(true);
        }
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        // Choose ownership before the initial DOWN, never during an active gesture.
        if (adaptiveContentScrolling && event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            updateAdaptiveContentScrolling();
        }
        return super.dispatchTouchEvent(event);
    }

    /** A themed, accessible confirmation with the same equal-width actions as the other sheets. */
    public static ExpressiveActionSheet createIconConfirmation(Context context, Theme.ResourcesProvider provider,
                                                               CharSequence title, int icon, CharSequence message,
                                                               CharSequence cancel, CharSequence confirm, Runnable action) {
        return createIconConfirmation(context, provider, title, icon, message, cancel, confirm, false, action);
    }

    public static ExpressiveActionSheet createIconConfirmation(Context context, Theme.ResourcesProvider provider,
                                                               CharSequence title, int icon, CharSequence message,
                                                               CharSequence cancel, CharSequence confirm, boolean destructive, Runnable action) {
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, provider, null);
        final ImageView badge = new ImageView(context);
        final int fill = destructive ? ExpressiveStyle.mix(sheet.colors.surface,
                sheet.getThemedColor(Theme.key_text_RedRegular), .48f) : sheet.colors.primary;
        badge.setBackground(ExpressiveStyle.settingsBadge(4, fill));
        badge.setImageDrawable(sheet.iconResources.getDrawable(icon).mutate());
        badge.setColorFilter(ExpressiveStyle.ink(fill));
        badge.setScaleType(ImageView.ScaleType.FIT_CENTER);
        badge.setPadding(dp(13), dp(13), dp(13), dp(13));
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (title == null || title.length() == 0) {
            sheet.card.addView(badge, LayoutHelper.createLinear(56, 56, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 12));
        } else {
            LinearLayout header = new LinearLayout(context);
            header.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setLayoutDirection(org.telegram.messenger.LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(dp(56), dp(56));
            badgeParams.setMarginEnd(dp(12));
            header.addView(badge, badgeParams);
            TextView heading = ExpressiveStyle.label(context, title, 24, sheet.colors.text, true);
            header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1f));
            sheet.card.addView(header, LayoutHelper.createLinear(-1, -2, 0, 0, 0, 12));
        }
        TextView body = ExpressiveStyle.label(context, message, 16, sheet.colors.text, false);
        body.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        sheet.addContentView(body);
        sheet.addConfirmationButtons(cancel, confirm, destructive, action);
        return sheet;
    }

    /** For this one resize-driven editor; other action sheets keep their existing motion. */
    public void synchronizeInputWithKeyboard(Runnable afterEntrance) {
        if (inputImeMotion != null) return;
        inputImeMotion = new InputSheetImeMotion(getContainer(), getContainerView(),
                () -> isShowing() && !isDismissed(), this::isKeyboardVisible);
        onInputReady = afterEntrance;
    }

    @Override public void setShowWithoutAnimation(boolean value) {
        super.setShowWithoutAnimation(value);
        showInputWithoutAnimation = value;
    }

    @Override public void show() {
        super.show();
        // BottomSheet's non-animated show returns without onOpenAnimationEnd.
        if (showInputWithoutAnimation) onInputEntranceFinished();
    }

    @Override public void onOpenAnimationEnd() {
        super.onOpenAnimationEnd();
        onInputEntranceFinished();
    }

    private void onInputEntranceFinished() {
        if (inputImeMotion != null && isShowing() && !isDismissed()) {
            inputImeMotion.opened();
            Runnable ready = onInputReady;
            onInputReady = null;
            if (ready != null) ready.run();
        }
    }

    @Override protected boolean canDismissWithSwipe() {
        return (inputImeMotion == null || !inputImeMotion.moving()) && super.canDismissWithSwipe();
    }

    @Override protected boolean isTouchOutside(float x, float y) {
        // During the closing-keyboard translation the layout top is already
        // down but the upper part of the visible sheet is still interactive.
        if (inputImeMotion != null && inputImeMotion.moving() && getContainerView() != null
                && x >= getContainerView().getLeft() && x <= getContainerView().getRight()
                && y >= getContainerView().getY() && y <= getContainerView().getY() + getContainerView().getHeight()) return false;
        return super.isTouchOutside(x, y);
    }

    private int contentBottomInset() {
        int bottom = getSystemBottomInset();
        if (inputImeMotion != null) {
            // Legacy system-window insets may include the whole IME. Card
            // padding is only for the navigation bar, never the keyboard.
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.view.WindowInsets insets = getContainer().getRootWindowInsets();
                if (insets != null) return insets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.navigationBars()).bottom;
            }
            return Math.min(bottom, org.telegram.messenger.AndroidUtilities.navigationBarHeight);
        }
        return bottom;
    }

    @Override public int getLeftInset() { return 0; }
    @Override public int getRightInset() { return 0; }

    @Override protected void onInsetsChanged() {
        super.onInsetsChanged();
        if (card != null) {
            int paddingBottom = inputImeMotion == null ? dp(16) + getSystemBottomInset() : dp(16) + contentBottomInset();
            card.setPadding(dp(16) + super.getLeftInset(), dp(24), dp(16) + super.getRightInset(), paddingBottom);
        }
    }

    @Override public void setCalcMandatoryInsets(boolean value) {
        super.setCalcMandatoryInsets(value);
        drawNavigationBar = false;
    }

    public void addSubtitle(CharSequence value) {
        TextView subtitle = ExpressiveStyle.label(getContext(), value, 14, colors.secondary, false);
        subtitle.setTypeface(Typeface.DEFAULT);
        card.addView(subtitle, LayoutHelper.createLinear(-1, -2, 0, -8, 0, 16));
    }

    /** Custom editors and non-dismissing controls share the same insets and scroll container. */
    public void addContentView(View view) {
        addContentView(view, 8);
    }

    public void addContentView(View view, int bottomMargin) {
        card.addView(view, LayoutHelper.createLinear(-1, -2, 0, 0, 0, bottomMargin));
    }

    /** Reuse the native checkbox rows and listeners created by the original dialog. */
    public void addConfirmationOptions(ViewGroup options) {
        if (options == null) return;
        boolean first = true;
        while (options.getChildCount() != 0) {
            View child = options.getChildAt(0);
            options.removeViewAt(0);
            if (child.getVisibility() == View.GONE) continue;
            if (child instanceof org.telegram.ui.Cells.CheckBoxCell cell) {
                cell.setTextColor(colors.text);
                cell.getTextView().setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                cell.getTextView().setTypeface(Typeface.DEFAULT_BOLD);
                cell.setMultiline(true);
                cell.setPadding(0, dp(12), 0, dp(12));
                cell.setMinimumHeight(dp(56));
            }
            boolean last = true;
            for (int i = 0; i < options.getChildCount(); i++) {
                if (options.getChildAt(i).getVisibility() != View.GONE) {
                    last = false;
                    break;
                }
            }
            int top = first ? 24 : 4;
            int bottom = last ? 24 : 4;
            child.setBackground(PressMorph.Surface.grouped(child,
                    ExpressiveStyle.mix(colors.surface, colors.primary, .09f), colors.text, 13, top, top, bottom, bottom));
            card.addView(child, LayoutHelper.createLinear(-1, -2, 0, first ? 0 : 2, 0, last ? 8 : 0));
            first = false;
        }
    }

    private boolean confirmationHandled;

    private TextView confirmationButton(CharSequence title, int style, Runnable action, float... connectedCorners) {
        // style: 0 = tonal, 1 = accent, 2 = error, 3 = text, 4 = tonal error
        int fill = style == 1 ? colors.primary
                : style == 2 ? getThemedColor(Theme.key_text_RedRegular) | 0xff000000
                : style == 4 ? ExpressiveStyle.mix(colors.surface, getThemedColor(Theme.key_text_RedRegular), .48f)
                : style == 3 ? Color.TRANSPARENT : ExpressiveStyle.mix(colors.surface, colors.primary, .09f);
        int ink = style == 1 || style == 2 || style == 4 ? ExpressiveStyle.ink(fill) : colors.primary;
        TextView button = ExpressiveStyle.label(getContext(), title, 16, ink, true);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(56));
        button.setPadding(dp(12), dp(12), dp(12), dp(12));
        button.setBackground(connectedCorners.length != 0
                ? PressMorph.Surface.grouped(button, fill, ink, 13, connectedCorners)
                : PressMorph.Surface.flat(button, fill, ink, 13, style == 1 || style == 2 || style == 4 ? 40 : 20));
        button.setOnClickListener(v -> {
            if (isDismissed() || confirmationHandled) return;
            confirmationHandled = true;
            // Keep native confirmation ordering: the explicit choice sets its state
            // before the hide/dismiss listeners execute; cancellation never invokes it.
            try {
                if (action != null) action.run();
            } finally {
                dismiss();
            }
        });
        return button;
    }

    public TextView addConfirmationButtons(CharSequence cancel, CharSequence confirm, boolean destructive, Runnable action) {
        return addConfirmationButtons(cancel, confirm, destructive, null, action);
    }

    /** For native dialogs that must also receive an explicit negative-button callback. */
    public TextView addConfirmationButtons(CharSequence cancel, CharSequence confirm, boolean destructive, Runnable cancelAction, Runnable action) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        TextView cancelButton = confirmationButton(cancel, 0, cancelAction,
                ExpressiveStyle.connectedActionCorners(true, LocaleController.isRTL));
        TextView confirmButton = confirmationButton(confirm, destructive ? 2 : 1, action,
                ExpressiveStyle.connectedActionCorners(false, LocaleController.isRTL));
        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, -1, 1f);
        left.setMarginEnd(dp(4));
        row.addView(cancelButton, left);
        row.addView(confirmButton, new LinearLayout.LayoutParams(0, -1, 1f));
        card.addView(row, LayoutHelper.createLinear(-1, -2, 0, 8, 0, 0));
        return confirmButton;
    }

    public void addCenteredChoice(CharSequence title, boolean primary, boolean textOnly, Runnable action) {
        TextView button = confirmationButton(title, textOnly ? 3 : primary ? 1 : 0, action);
        card.addView(button, LayoutHelper.createLinear(-1, -2, 0, 0, 0, 8));
    }

    public void addDestructiveChoice(CharSequence title, Runnable action) {
        TextView button = confirmationButton(title, 4, action);
        card.addView(button, LayoutHelper.createLinear(-1, -2, 0, 0, 0, 8));
    }

    public void addAction(CharSequence title, int icon, boolean destructive, Runnable action) {
        addAction(title, icon, destructive ? 1 : 0, action);
    }

    /** Replace a normal icon with untinted artwork while preserving its text alignment and click handling. */
    public void addPreviewAction(CharSequence title, Drawable preview, Runnable action) {
        addAction(title, 0, false, action);
        TextView row = (TextView) actions.get(actions.size() - 1);
        row.setPaddingRelative(dp(16), dp(12), dp(20), dp(12));
        row.setCompoundDrawablePadding(dp(16));
        preview.setBounds(0, 0, dp(32), dp(32));
        row.setCompoundDrawablesRelative(preview, null, null, null);
    }

    /** Two independent hit targets: the artwork/label opens one item, the
     * trailing checkbox selects it without running the action or dismissing. */
    public CheckBox addSelectablePreviewAction(CharSequence title, Drawable preview, Runnable action) {
        addPreviewAction(title, preview, action);
        int index = actions.size() - 1;
        TextView row = (TextView) actions.get(index);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) row.getLayoutParams();
        FrameLayout item = new FrameLayout(getContext());
        row.setBackground(null);
        row.setPaddingRelative(dp(16), dp(12), dp(60), dp(12));
        card.removeView(row);
        card.addView(item, lp);
        item.addView(row, LayoutHelper.createFrame(-1, -2f));
        item.setAddStatesFromChildren(true);
        actions.set(index, item);
        refreshActionSurfaces();
        CheckBox check = new CheckBox(getContext());
        check.setButtonTintList(ColorStateList.valueOf(colors.primary));
        check.setContentDescription(title);
        check.setPaddingRelative(dp(14), 0, 0, 0);
        item.addView(check, LayoutHelper.createFrame(56, -1, Gravity.END | Gravity.CENTER_VERTICAL));
        return check;
    }

    /** Return the actual action to allow live count and disabled-state updates. */
    public TextView addSelectionAction(CharSequence title, int icon, Runnable action) {
        addPrimaryAction(title, icon, action);
        return (TextView) actions.get(actions.size() - 1);
    }

    public void addPrimaryAction(CharSequence title, int icon, Runnable action) {
        addAction(title, icon, 2, action);
    }

    /** Record a choice before dismissing, so a host can execute it after the sheet has left. */
    public void addDeferredAction(CharSequence title, int icon, boolean destructive, Runnable select) {
        addAction(title, icon, destructive ? 1 : 0, select, true);
    }

    public void addDeferredPrimaryAction(CharSequence title, int icon, Runnable select) {
        addAction(title, icon, 2, select, true);
    }

    private void addAction(CharSequence title, int icon, int style, Runnable action) {
        addAction(title, icon, style, action, false);
    }

    private int actionFill(int style) {
        if (style == 2) return colors.primary;
        return ExpressiveStyle.mix(colors.surface, style == 1 ? getThemedColor(Theme.key_text_RedRegular) : colors.primary,
                style == 1 ? .30f : .09f) | 0xff000000;
    }

    private int actionInk(int style) {
        if (style == 2) return ExpressiveStyle.ink(actionFill(style));
        if (style == 1) return ExpressiveStyle.readableInk(getThemedColor(Theme.key_text_RedRegular), actionFill(style));
        return colors.text;
    }

    private void addAction(CharSequence title, int icon, int style, Runnable action, boolean defer) {
        TextView row = new TextView(getContext());
        row.setText(title);
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        row.setTypeface(Typeface.DEFAULT_BOLD);
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        row.setMinHeight(dp(56));
        row.setPaddingRelative(dp(20), dp(12), dp(20), dp(12));
        row.setCompoundDrawablePadding(dp(20));
        int ink = actionInk(style);
        row.setTextColor(ink);
        if (icon != 0) {
            android.graphics.drawable.Drawable drawable = iconResources.getDrawable(icon).mutate();
            drawable.setTint(ink);
            drawable.setBounds(0, 0, dp(24), dp(24));
            row.setCompoundDrawablesRelative(drawable, null, null, null);
        }
        row.setOnClickListener(v -> {
            if (isDismissed() || confirmationHandled) return;
            confirmationHandled = true;
            if (defer) {
                try {
                    action.run();
                } finally {
                    dismiss();
                }
            } else {
                dismiss();
                action.run();
            }
        });
        actions.add(row);
        actionStyles.add(style);
        card.addView(row, LayoutHelper.createLinear(-1, -2));
        refreshActionSurfaces();
    }

    private void refreshActionSurfaces() {
        for (int i = 0; i < actions.size(); i++) {
            int rowStyle = actionStyles.get(i);
            boolean primary = rowStyle == 2;
            boolean first = i == 0 || rowStyle != actionStyles.get(i - 1);
            boolean last = i == actions.size() - 1 || rowStyle != actionStyles.get(i + 1);
            View item = actions.get(i);
            int top = primary ? 40 : first ? 24 : 4;
            int bottom = primary ? 40 : last ? 24 : 4;
            // Bind to the actual wrapper (not the label inside a selectable row).
            item.setBackground(PressMorph.Surface.grouped(item, actionFill(rowStyle), actionInk(rowStyle),
                    13, top, top, bottom, bottom));
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) item.getLayoutParams();
            lp.topMargin = i == 0 ? 0 : dp(first ? 12 : 2);
            item.setLayoutParams(lp);
        }
    }
}
