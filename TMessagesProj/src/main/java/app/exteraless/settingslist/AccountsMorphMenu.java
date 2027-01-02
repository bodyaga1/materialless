package app.exteraless.settingslist;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.appearance.TapFeedback;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.Supplier;

import static org.telegram.messenger.AndroidUtilities.dp;

/** One app-window surface morphs out of the account button, rather than a detached popup.
 * The original button owns the long-press pointer until release; later taps use ordinary
 * accessible, scrollable views in the menu. */
public final class AccountsMorphMenu extends FrameLayout {
    public record Row(int icon, CharSequence text, boolean destructive, Runnable action) {}

    private final ViewGroup root;
    private final View anchor;
    private final FrameLayout panel, header;
    private final LinearLayout headerLabel, rows;
    private final ScrollView scroller;
    private final ImageView chevron;
    private final List<Row> entries;
    private final ArrayList<View> rowViews = new ArrayList<>();
    private final IdentityHashMap<View, Integer> accessibility = new IdentityHashMap<>();
    private final int fill, ink;
    private final RectF source = new RectF(), target = new RectF(), visible = new RectF();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final float[] corners = new float[8];
    private final float[] sourceCorners = new float[8];
    private final int[] location = new int[2];
    private final int[] anchorLocation = new int[2];
    private final Runnable dismissed;
    private final AccountsMenuGeometry.Layout placement;
    private final int windowWidth, windowHeight;
    private final ArrayList<SideButton> sideButtons;
    private final float anchorAlpha;

    private static final class SideButton {
        final View view;
        final float translation, shift;
        SideButton(View view, float shift) {
            this.view = view;
            this.translation = view.getTranslationX();
            this.shift = shift;
        }
        void apply(float progress) {
            // Never scale the icon or the touch target to squeeze in the menu.
            view.setTranslationX(translation + shift * progress);
        }
    }
    private record Spread(int left, int right, ArrayList<SideButton> buttons) {}
    private ValueAnimator animator;
    private float progress;
    private boolean closing, removed, drag, edgeScrolling, blockNewTouch;
    private int selected = -1;
    private float fingerX, fingerY;
    private Runnable pendingAction;
    private View.OnAttachStateChangeListener anchorAttach;
    private android.view.ViewTreeObserver.OnPreDrawListener watcher;

    /** Normal click and accessibility click open the same menu; a long press can carry
     * the original pointer stream into its rows even when the finger leaves the button. */
    public static void bind(View anchor, Supplier<AccountsMorphMenu> open) {
        final class Gesture implements View.OnTouchListener, View.OnLongClickListener {
            private AccountsMorphMenu held;
            private int pointer = -1;

            @Override public boolean onLongClick(View v) {
                AccountsMorphMenu menu = open.get();
                // A null morph may mean the host opened its accessible fallback sheet.
                // Consume the long press so release cannot launch another copy.
                if (menu == null) return true;
                if (pointer >= 0) {
                    held = menu;
                    held.beginDrag();
                    if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                    v.setPressed(false);
                }
                return true;
            }

            @Override public boolean onTouch(View v, MotionEvent event) {
                final int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    held = null;
                    pointer = event.getPointerId(0);
                    return false; // let View handle press, click, and the long-press timeout
                }
                if (held == null) {
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                            || action == MotionEvent.ACTION_POINTER_DOWN) pointer = -1;
                    return false;
                }
                AccountsMorphMenu menu = held;
                int index = event.findPointerIndex(pointer);
                if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN
                        || index < 0 || !menu.isShown()) {
                    menu.cancelDrag();
                    finish(v);
                    return true;
                }
                // API 24 compatible: root-relative raw position for the tracked pointer.
                float x = event.getRawX() + event.getX(index) - event.getX();
                float y = event.getRawY() + event.getY(index) - event.getY();
                if (action == MotionEvent.ACTION_MOVE) menu.moveDrag(x, y);
                if (action == MotionEvent.ACTION_UP) {
                    menu.releaseDrag(x, y);
                    finish(v);
                }
                return true;
            }

            private void finish(View v) {
                held = null;
                pointer = -1;
                v.cancelLongPress();
                v.setPressed(false);
                if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
            }
        }
        Gesture gesture = new Gesture();
        anchor.setOnTouchListener(gesture);
        anchor.setOnLongClickListener(gesture);
        anchor.setOnClickListener(v -> open.get());
    }

    /** Returns null if the anchor is not fully visible or one complete row cannot fit. */
    public static AccountsMorphMenu show(Activity activity, View anchor, int fill, int ink,
                                         CharSequence label, boolean centered, List<Row> entries,
                                         Runnable dismissed) {
        if (activity == null || !anchor.isAttachedToWindow() || entries.isEmpty()) return null;
        Rect visibleAnchor = new Rect();
        if (!anchor.getGlobalVisibleRect(visibleAnchor) || visibleAnchor.width() + 1 < anchor.getWidth()
                || visibleAnchor.height() + 1 < anchor.getHeight()) return null;
        View content = activity.findViewById(android.R.id.content);
        if (!(content instanceof ViewGroup root) || root.getWidth() == 0 || root.getHeight() == 0) return null;
        int[] rootPosition = new int[2], position = new int[2];
        root.getLocationOnScreen(rootPosition);
        anchor.getLocationOnScreen(position);
        Rect frame = new Rect();
        anchor.getWindowVisibleDisplayFrame(frame);
        final int x = position[0] - rootPosition[0], y = position[1] - rootPosition[1];
        final int left = Math.max(0, frame.left - rootPosition[0]), top = Math.max(0, frame.top - rootPosition[1]);
        final int right = Math.min(root.getWidth(), frame.right - rootPosition[0]);
        final int bottom = Math.min(root.getHeight(), frame.bottom - rootPosition[1]);
        final int rowHeight = Math.max(dp(48), Math.round(36 * anchor.getResources().getDisplayMetrics().scaledDensity + dp(12)));
        final Spread spread = findSideButtons(anchor, centered, rootPosition[0], x, left, right);
        final AccountsMenuGeometry.Layout placement = AccountsMenuGeometry.fit(x, y, anchor.getWidth(), anchor.getHeight(),
                spread.left, top, spread.right, bottom, dp(232), entries.size() * rowHeight + dp(13), rowHeight + dp(8));
        // On very narrow layouts use the accessible fallback, not crushed side buttons or labels.
        if (placement == null || placement.width < dp(132)) return null;
        AccountsMorphMenu menu = new AccountsMorphMenu(root, anchor, fill, ink, label, centered, entries,
                dismissed, placement, spread.buttons, x, y, rowHeight);
        menu.attach();
        return menu;
    }

    private AccountsMorphMenu(ViewGroup root, View anchor, int fill, int ink, CharSequence label,
                              boolean centered, List<Row> entries, Runnable dismissed,
                              AccountsMenuGeometry.Layout placement, ArrayList<SideButton> sideButtons, int x, int y, int rowHeight) {
        super(anchor.getContext());
        this.root = root;
        this.anchor = anchor;
        this.anchorAlpha = anchor.getAlpha();
        this.entries = new ArrayList<>(entries);
        this.dismissed = dismissed;
        this.placement = placement;
        this.fill = fill | 0xff000000;
        this.ink = ink | 0xff000000;
        windowWidth = root.getWidth();
        windowHeight = root.getHeight();
        source.set(x, y, x + anchor.getWidth(), y + anchor.getHeight());
        target.set(placement.left, placement.top, placement.left + placement.width, placement.top + placement.height);
        this.sideButtons = sideButtons;
        final float outer = anchor.getHeight() / 2f / org.telegram.messenger.AndroidUtilities.density;
        final float[] sourceShape = ProfileActionGroup.corners(!centered, false,
                anchor.getLayoutDirection() == LAYOUT_DIRECTION_RTL, outer);
        for (int i = 0; i < 8; i++) sourceCorners[i] = org.telegram.messenger.AndroidUtilities.dpf2(sourceShape[i / 2]);
        setWillNotDraw(false);
        setFocusableInTouchMode(true);
        setClickable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClipChildren(false);
        setOnClickListener(v -> dismiss(true));
        setOnKeyListener((v, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_BACK && keyCode != KeyEvent.KEYCODE_ESCAPE) return false;
            if (event.getAction() == KeyEvent.ACTION_UP) dismiss(true);
            return true;
        });
        if (Build.VERSION.SDK_INT >= 28) setAccessibilityPaneTitle(label);

        panel = new FrameLayout(getContext());
        panel.setLayoutDirection(anchor.getLayoutDirection());
        panel.setClickable(true); // consume empty surface and scroll margins
        panel.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams panelParams = new LayoutParams(placement.width, placement.height, Gravity.TOP | Gravity.LEFT);
        panelParams.leftMargin = placement.left;
        panelParams.topMargin = placement.top;
        addView(panel, panelParams);

        header = new FrameLayout(getContext());
        header.setOnClickListener(v -> dismiss(true));
        header.setFocusable(true);
        header.setContentDescription(label);
        header.setLayoutDirection(anchor.getLayoutDirection());
        LayoutParams headerParams = new LayoutParams(LayoutParams.MATCH_PARENT, anchor.getHeight(), Gravity.TOP);
        headerParams.topMargin = placement.headerOffset;
        panel.addView(header, headerParams);

        headerLabel = new LinearLayout(getContext());
        headerLabel.setGravity(Gravity.CENTER_VERTICAL);
        headerLabel.setOrientation(LinearLayout.HORIZONTAL);
        headerLabel.setLayoutDirection(anchor.getLayoutDirection());
        ImageView accountIcon = icon(R.drawable.msg_openprofile, this.ink);
        headerLabel.addView(accountIcon, new LinearLayout.LayoutParams(dp(20), dp(20)));
        // Mirror the real narrow account button at the two ends of the morph.
        if (anchor instanceof LinearLayout sourceLabel && sourceLabel.getChildCount() > 0) {
            accountIcon.setVisibility(sourceLabel.getChildAt(0).getVisibility());
        }
        TextView headerText = label(label, this.ink, 14);
        if (anchor instanceof LinearLayout sourceLabel && sourceLabel.getChildCount() > 1
                && sourceLabel.getChildAt(1) instanceof TextView text) {
            headerText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, text.getTextSize());
        }
        headerText.setMaxWidth(Math.max(dp(24), anchor.getWidth() - dp(16)
                - (accountIcon.getVisibility() == VISIBLE ? dp(24) : 0)));
        LinearLayout.LayoutParams headerTextParams = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        headerTextParams.setMarginStart(accountIcon.getVisibility() == VISIBLE ? dp(4) : 0);
        headerLabel.addView(headerText, headerTextParams);
        headerLabel.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        header.addView(headerLabel, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.CENTER));
        chevron = icon(placement.down ? R.drawable.baseline_keyboard_arrow_up_24 : R.drawable.baseline_keyboard_arrow_down_24, this.ink);
        LayoutParams chevronParams = new LayoutParams(dp(24), dp(24), Gravity.END | Gravity.CENTER_VERTICAL);
        chevronParams.setMarginEnd(dp(12));
        header.addView(chevron, chevronParams);
        chevron.setAlpha(0f);

        scroller = new ScrollView(getContext());
        scroller.setFillViewport(false);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.setOverScrollMode(OVER_SCROLL_NEVER);
        scroller.setClipToPadding(true);
        LayoutParams scrollParams = new LayoutParams(LayoutParams.MATCH_PARENT, placement.rowsHeight, Gravity.TOP);
        scrollParams.topMargin = placement.down ? anchor.getHeight() : 0;
        panel.addView(scroller, scrollParams);
        rows = new LinearLayout(getContext());
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(6), dp(6), dp(6), dp(6));
        rows.setLayoutDirection(anchor.getLayoutDirection());
        View separator = new View(getContext());
        separator.setBackgroundColor(ColorUtils.setAlphaComponent(this.ink, 52));
        separator.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (placement.down) addSeparator(separator);
        for (int i = 0; i < entries.size(); i++) {
            final int index = i;
            final Row entry = entries.get(i);
            final int red = ColorUtils.calculateLuminance(this.fill) > .35 ? 0xff933629 : 0xffffb4a9;
            final int textColor = entry.destructive ? red : this.ink;
            FrameLayout row = new FrameLayout(getContext());
            row.setLayoutDirection(anchor.getLayoutDirection());
            row.setBackground(rowBackground());
            row.setFocusable(true);
            row.setContentDescription(entry.text);
            row.setOnClickListener(v -> {
                if (!drag && !closing) choose(index);
            });
            LinearLayout body = new LinearLayout(getContext());
            body.setGravity(Gravity.CENTER_VERTICAL);
            body.setPaddingRelative(dp(12), 0, dp(12), 0);
            body.setLayoutDirection(anchor.getLayoutDirection());
            body.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            body.addView(icon(entry.icon, textColor), new LinearLayout.LayoutParams(dp(24), dp(24)));
            TextView text = label(entry.text, textColor, 14);
            // Cap the panel width before ever shrinking a neighbor. Allow the
            // longer actions to wrap rather than hiding half of their names.
            text.setSingleLine(false);
            text.setMaxLines(2);
            LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
            textParams.setMarginStart(dp(12));
            body.addView(text, textParams);
            row.addView(body, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            rows.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, rowHeight));
            rowViews.add(row);
        }
        if (!placement.down) addSeparator(separator);
        scroller.addView(rows, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        scroller.setAlpha(0f);
        scroller.setOnScrollChangeListener((v, sx, sy, oldX, oldY) -> updateRowReveal());
    }

    private void addSeparator(View separator) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        lp.setMargins(dp(6), 0, dp(6), 0);
        rows.addView(separator, lp);
    }

    private TextView label(CharSequence text, int color, float size) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextColor(color);
        view.setTextSize(size);
        view.setTypeface(AndroidUtilities.bold());
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        return view;
    }

    private ImageView icon(int resource, int color) {
        ImageView image = new ImageView(getContext());
        image.setImageResource(resource);
        image.setImageTintList(ColorStateList.valueOf(color));
        image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        image.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return image;
    }

    private StateListDrawable rowBackground() {
        int selected = ColorUtils.blendARGB(fill, ink, .17f);
        StateListDrawable background = new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_selected}, rounded(selected));
        background.addState(new int[]{android.R.attr.state_pressed}, rounded(selected));
        background.addState(new int[]{android.R.attr.state_focused}, rounded(selected));
        background.addState(new int[0], rounded(Color.TRANSPARENT));
        return background;
    }

    private GradientDrawable rounded(int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(22));
        return bg;
    }

    private static Spread findSideButtons(View anchor, boolean centered, int rootX,
                                          int x, int left, int right) {
        ArrayList<SideButton> buttons = new ArrayList<>();
        if (!(anchor.getParent() instanceof ViewGroup row)) return new Spread(left, right, buttons);
        View bounds = row;
        // The centered row may use the card inset. Side-aligned layouts must
        // stay in their column so we do not move into the avatar.
        if (centered && row.getParent() instanceof View column
                && column.getParent() instanceof View card) bounds = card;
        int[] location = new int[2];
        bounds.getLocationOnScreen(location);
        int outerLeft = Math.max(left, location[0] - rootX + dp(5));
        int outerRight = Math.min(right, location[0] - rootX + bounds.getWidth() - dp(5));
        int sourceRight = x + anchor.getWidth();
        int menuLeft = Math.min(x, outerLeft), menuRight = Math.max(sourceRight, outerRight);
        for (int i = 0; i < row.getChildCount(); i++) {
            View button = row.getChildAt(i);
            if (button == anchor || button.getVisibility() != VISIBLE || button.getWidth() == 0) continue;
            button.getLocationOnScreen(location);
            final float center = location[0] - rootX + button.getWidth() * .5f;
            final boolean physicalLeft = center < x + anchor.getWidth() * .5f;
            final AccountsMenuGeometry.Side end = AccountsMenuGeometry.side(center, button.getWidth(),
                    physicalLeft ? outerLeft : outerRight, physicalLeft ? x : sourceRight, dp(7), physicalLeft);
            if (physicalLeft) menuLeft = Math.max(menuLeft, end.menuLimit());
            else menuRight = Math.min(menuRight, end.menuLimit());
            buttons.add(new SideButton(button, end.center() - center));
        }
        return new Spread(menuLeft, menuRight, buttons);
    }

    private void attach() {
        // The menu is modal to both touch and accessibility, including the bottom tabs.
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            accessibility.put(child, child.getImportantForAccessibility());
            child.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
        root.addView(this, new ViewGroup.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        // The overlay is the one visible account surface; keep the real anchor
        // as a touch owner for held-pointer selection, not as a second drawing.
        anchor.setAlpha(0f);
        anchorAttach = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) { dismiss(false); }
        };
        anchor.addOnAttachStateChangeListener(anchorAttach);
        watcher = () -> {
            if (!closing) {
                root.getLocationOnScreen(location);
                anchor.getLocationOnScreen(anchorLocation);
                // Do not float the old menu over a recycled card or move it independently.
                if (root.getWidth() != windowWidth || root.getHeight() != windowHeight
                        || !anchor.isShown() || Math.abs(anchorLocation[0] - location[0] - source.left) > dp(2)
                        || Math.abs(anchorLocation[1] - location[1] - source.top) > dp(2)
                        || anchor.getWidth() != (int) source.width() || anchor.getHeight() != (int) source.height()) {
                    dismiss(false);
                }
            }
            return true;
        };
        root.getViewTreeObserver().addOnPreDrawListener(watcher);
        requestFocus();
        animateTo(1f, true);
    }

    private void animateTo(float value, boolean animated) {
        if (animator != null) {
            animator.removeAllListeners();
            animator.cancel();
            animator = null;
        }
        if (!animated || !MaterialMotion.enabled()) {
            setProgress(value);
            if (value == 0f) remove();
            return;
        }
        ValueAnimator next = ValueAnimator.ofFloat(progress, value);
        animator = next;
        next.setDuration(MaterialMotion.duration(250));
        next.setInterpolator(MaterialMotion.easing(MaterialMotion.ROUTE_EASING));
        next.addUpdateListener(a -> setProgress((float) a.getAnimatedValue()));
        next.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (animator != next) return;
                animator = null;
                if (value == 0f) remove();
            }
        });
        next.start();
    }

    private void setProgress(float value) {
        progress = Math.max(0f, Math.min(1f, value));
        for (SideButton button : sideButtons) button.apply(progress);
        final float centeredOffset = source.centerX() - target.centerX();
        final float remaining = placement.width - headerLabel.getMeasuredWidth();
        final boolean arrowFits = remaining >= dp(56); // 16 + 4 + 24 + 12
        final float end = arrowFits ? Math.max(0, remaining / 2f - dp(16)) : 0f;
        chevron.setAlpha(arrowFits ? progress : 0f);
        final boolean rtl = header.getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        headerLabel.setTranslationX(AccountsMenuGeometry.lerp(centeredOffset, rtl ? end : -end, progress));
        updateClip();
        updateRowReveal();
        if (drag && Float.isFinite(fingerX)) select(hitRow(fingerX, fingerY));
        invalidate();
    }

    private void updateRowReveal() {
        // The scroll views keep their final positions. Fade each label before
        // the moving clip reaches its text, rather than drawing cut-off glyphs.
        scroller.setAlpha(progress);
        final float viewportTop = placement.top + scroller.getTop();
        final float viewportBottom = viewportTop + scroller.getHeight();
        final float rowsTop = viewportTop + rows.getTop() - scroller.getScrollY();
        for (View row : rowViews) {
            if (progress >= 1f) {
                row.setAlpha(1f);
                continue;
            }
            ViewGroup body = (ViewGroup) ((ViewGroup) row).getChildAt(0);
            float contentTop = row.getHeight(), contentBottom = 0;
            for (int i = 0; i < body.getChildCount(); i++) {
                View child = body.getChildAt(i);
                contentTop = Math.min(contentTop, body.getTop() + child.getTop());
                contentBottom = Math.max(contentBottom, body.getTop() + child.getBottom());
            }
            final float top = rowsTop + row.getTop() + contentTop;
            final float bottom = rowsTop + row.getTop() + contentBottom;
            final float alpha = placement.down
                    ? AccountsMenuGeometry.rowReveal(visible.bottom, Math.min(viewportBottom, bottom), viewportBottom, dp(8))
                    : AccountsMenuGeometry.rowReveal(-visible.top, -Math.max(viewportTop, top), -viewportTop, dp(8));
            // The side edges may also expand on a narrow phone. Do not expose
            // labels until the width can contain the padded row content.
            final float contentLeft = placement.left + row.getLeft() + dp(12);
            final float contentRight = placement.left + row.getRight() - dp(12);
            final float horizontal = Math.min(
                    AccountsMenuGeometry.rowReveal(-visible.left, -contentLeft, -target.left, dp(8)),
                    AccountsMenuGeometry.rowReveal(visible.right, contentRight, target.right, dp(8)));
            row.setAlpha(Math.min(alpha, horizontal));
        }
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        setProgress(progress);
    }

    private void updateClip() {
        visible.set(AccountsMenuGeometry.lerp(source.left, target.left, progress),
                AccountsMenuGeometry.lerp(source.top, target.top, progress),
                AccountsMenuGeometry.lerp(source.right, target.right, progress),
                AccountsMenuGeometry.lerp(source.bottom, target.bottom, progress));
        float r = Math.min(dp(26), visible.width() / 2f);
        for (int i = 0; i < 8; i++) corners[i] = AccountsMenuGeometry.lerp(sourceCorners[i], r, progress);
        clip.rewind();
        clip.addRoundRect(visible, corners, Path.Direction.CW);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(ColorUtils.setAlphaComponent(Color.BLACK, Math.round(62 * progress)));
        updateClip();
        paint.setColor(fill);
        canvas.drawPath(clip, paint);
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        int save = canvas.save();
        canvas.clipPath(clip);
        super.dispatchDraw(canvas);
        canvas.restoreToCount(save);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            // The final rows already exist during the reveal, but a separate tap
            // may not activate a row that is still outside the visible shape.
            blockNewTouch = closing || progress < .99f;
            if (blockNewTouch && !visible.contains(event.getX(), event.getY())) dismiss(true);
        }
        if (blockNewTouch) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) blockNewTouch = false;
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    private void beginDrag() {
        drag = true;
        fingerX = fingerY = Float.NaN;
        select(-1);
    }

    private int hitRow(float rawX, float rawY) {
        if (closing || !isAttachedToWindow()) return -1;
        getLocationOnScreen(location);
        if (!visible.contains(rawX - location[0], rawY - location[1])) return -1;
        scroller.getLocationOnScreen(location);
        if (rawX < location[0] || rawX >= location[0] + scroller.getWidth()
                || rawY < location[1] || rawY >= location[1] + scroller.getHeight()) return -1;
        for (int i = 0; i < rowViews.size(); i++) {
            View row = rowViews.get(i);
            if (row.getAlpha() < .5f) continue;
            row.getLocationOnScreen(location);
            if (rawX >= location[0] && rawX < location[0] + row.getWidth()
                    && rawY >= location[1] && rawY < location[1] + row.getHeight()) return i;
        }
        return -1;
    }

    private void select(int next) {
        if (selected == next) return;
        if (selected >= 0) rowViews.get(selected).setSelected(false);
        selected = next;
        if (selected >= 0) {
            View row = rowViews.get(selected);
            row.setSelected(true);
            TapFeedback.perform(row);
        }
    }

    private void moveDrag(float x, float y) {
        if (!drag || closing) return;
        fingerX = x;
        fingerY = y;
        select(hitRow(x, y));
        if (!edgeScrolling) {
            edgeScrolling = true;
            postOnAnimation(edgeScroll);
        }
    }

    private final Runnable edgeScroll = new Runnable() {
        @Override public void run() {
            edgeScrolling = false;
            if (!drag || closing || !Float.isFinite(fingerX)) return;
            scroller.getLocationOnScreen(location);
            float x = fingerX - location[0], y = fingerY - location[1];
            if (x < 0 || x >= scroller.getWidth() || y < 0 || y >= scroller.getHeight()) return;
            int edge = dp(22);
            int delta = y < edge && scroller.canScrollVertically(-1) ? -dp(4)
                    : y > scroller.getHeight() - edge && scroller.canScrollVertically(1) ? dp(4) : 0;
            if (delta != 0) {
                scroller.scrollBy(0, delta);
                select(hitRow(fingerX, fingerY));
                edgeScrolling = true;
                postOnAnimation(this);
            }
        }
    };

    private void releaseDrag(float x, float y) {
        if (!drag || closing) return;
        int index = hitRow(x, y);
        drag = false;
        select(-1);
        removeCallbacks(edgeScroll);
        edgeScrolling = false;
        if (index >= 0) {
            choose(index);
        } else {
            // A stationary long press opens the menu. Releasing outside the anchor
            // and all rows is cancellation, never an implicit account selection.
            header.getLocationOnScreen(location);
            if (x < location[0] || x >= location[0] + header.getWidth()
                    || y < location[1] || y >= location[1] + header.getHeight()) dismiss(true);
        }
    }

    private void cancelDrag() {
        if (!removed) dismiss(false);
    }

    private void choose(int index) {
        if (closing || index < 0 || index >= entries.size()) return;
        pendingAction = entries.get(index).action;
        dismiss(true);
    }

    public void dismiss(boolean animated) {
        if (removed) return;
        if (closing) {
            if (!animated) {
                pendingAction = null;
                animateTo(0f, false);
            }
            return;
        }
        closing = true;
        drag = false;
        select(-1);
        removeCallbacks(edgeScroll);
        edgeScrolling = false;
        if (anchor.getParent() != null) anchor.getParent().requestDisallowInterceptTouchEvent(false);
        anchor.setPressed(false);
        animateTo(0f, animated);
    }

    private void remove() {
        if (removed) return;
        removed = true;
        for (SideButton button : sideButtons) button.apply(0f);
        anchor.setAlpha(anchorAlpha);
        drag = false;
        removeCallbacks(edgeScroll);
        if (anchorAttach != null) anchor.removeOnAttachStateChangeListener(anchorAttach);
        if (watcher != null && root.getViewTreeObserver().isAlive()) root.getViewTreeObserver().removeOnPreDrawListener(watcher);
        for (View child : accessibility.keySet()) child.setImportantForAccessibility(accessibility.get(child));
        accessibility.clear();
        if (getParent() == root) root.removeView(this);
        if (dismissed != null) dismissed.run();
        Runnable action = pendingAction;
        pendingAction = null;
        if (action != null && anchor.isAttachedToWindow() && anchor.isShown()) action.run();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (!removed) {
            pendingAction = null;
            dismiss(false);
        }
    }
}
