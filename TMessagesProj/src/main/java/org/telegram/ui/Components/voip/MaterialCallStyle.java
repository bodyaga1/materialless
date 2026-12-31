package org.telegram.ui.Components.voip;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ExpressiveSettings;

import org.telegram.messenger.LiteMode;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

/** The shared Material surfaces and decoration of call screens. */
public final class MaterialCallStyle {
    private static final long FLOWER_PERIOD_MS = 44_000L;

    private MaterialCallStyle() {
    }

    public static boolean enabled() {
        return BuiltInFeatures.redesignsEnabled();
    }

    public record Palette(int background, int surface, int control, int highlight, int foreground, int onHighlight, int endCall) {
    }

    public static Palette palette() {
        int accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText);
        int base = Theme.getColor(Theme.key_windowBackgroundWhite);
        // Keep white video controls legible even with a light app theme.
        int dark = ColorUtils.blendARGB(base, Color.BLACK,
                ColorUtils.calculateLuminance(base) > .22 ? .84f : .25f);
        int background = ColorUtils.blendARGB(dark, accent, .09f);
        int highlight = ColorUtils.blendARGB(accent, Color.WHITE, .62f);
        return new Palette(background, ColorUtils.blendARGB(dark, accent, .20f),
                ColorUtils.blendARGB(dark, accent, .34f), highlight,
                ColorUtils.blendARGB(Color.WHITE, highlight, .15f), background,
                ColorUtils.blendARGB(Theme.getColor(Theme.key_text_RedRegular), 0xffd43535, .50f));
    }

    public static final int BUTTON_HEIGHT = 68;

    public static final class CallResources extends org.telegram.ui.DarkBlueThemeResourcesProvider {
        public final Palette colors = palette();

        public CallResources() {
            sparseIntArray.put(Theme.key_dialogBackground, colors.surface());
            sparseIntArray.put(Theme.key_windowBackgroundWhite, colors.surface());
            sparseIntArray.put(Theme.key_windowBackgroundGray, colors.control());
            sparseIntArray.put(Theme.key_graySection, colors.surface());
            sparseIntArray.put(Theme.key_graySectionText, colors.highlight());
            sparseIntArray.put(Theme.key_groupcreate_spanBackground, colors.control());
            sparseIntArray.put(Theme.key_featuredStickers_addButton, colors.highlight());
            sparseIntArray.put(Theme.key_windowBackgroundWhiteBlueIcon, colors.highlight());
            sparseIntArray.put(Theme.key_windowBackgroundWhiteBlueButton, colors.highlight());
            sparseIntArray.put(Theme.key_actionBarDefaultSubmenuBackground, colors.surface());
            sparseIntArray.put(Theme.key_undo_background, colors.surface() | 0xff000000);
            sparseIntArray.put(Theme.key_undo_infoColor, contrastControlInk(colors.surface(), colors));
            sparseIntArray.put(Theme.key_undo_cancelColor, contrastControlInk(colors.surface(), colors));
        }
    }

    public static void alignBackButton(View button, Palette palette) {
        button.setScaleX(1);
        button.setScaleY(1);
        int side = dp(42);
        int x = Math.max(0, (button.getWidth() - side) / 2);
        int y = Math.max(0, (button.getHeight() - side) / 2);
        button.setTranslationX(dp(14) - button.getLeft() - x);
        button.setBackground(new android.graphics.drawable.InsetDrawable(
                control(21, palette.surface(), palette.foreground()), x, y, x, y));
    }

    /** Group-call header shares the global header geometry without changing previews. */
    public static void alignGroupHeaderBack(android.widget.ImageView button, Palette palette) {
        alignHeaderBack(button, palette.surface(), palette.foreground());
    }

    /** Source chooser uses the app's selected global header appearance, not the call's forced dark palette. */
    public static void alignBroadcastHeaderBack(android.widget.ImageView button) {
        alignHeaderBack(button,
                app.exteraless.appearance.ChatHeaderUiHelper.getHeaderButtonFillColor(null),
                app.exteraless.appearance.ChatHeaderUiHelper.getHeaderButtonIconColor(null));
    }

    private static void alignHeaderBack(android.widget.ImageView button, int fill, int ink) {
        if (button == null || button.getWidth() == 0 || button.getHeight() == 0) return;
        button.setScaleX(1f);
        button.setScaleY(1f);
        int side = Math.min(dp(46), Math.min(button.getWidth(), button.getHeight()));
        int x = (button.getWidth() - side) / 2;
        int y = (button.getHeight() - side) / 2;
        button.setTranslationX(app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin() - button.getLeft() - x);
        button.setBackground(new android.graphics.drawable.InsetDrawable(
                control(23, fill, ink), x, y,
                button.getWidth() - side - x, button.getHeight() - side - y));
        button.setPadding(0, 0, 0, 0);
        button.setColorFilter(ink);
    }

    /** Same rendered circle and action-slot width as ActionBar's Saved Messages header. */
    public static int groupHeaderSlotWidth() {
        return dp(48) + 2 * dp(2);
    }

    public static int groupHeaderPillRadius() {
        return dp(46) / 2;
    }

    public static int groupHeaderPillRightInset() {
        return groupHeaderSlotWidth() - Math.round(groupHeaderSlotWidth() / 2f) - groupHeaderPillRadius();
    }

    public static int groupHeaderRightMargin() {
        return app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin() - groupHeaderPillRightInset();
    }

    public static int groupHeaderPairWidth() {
        return groupHeaderSlotWidth() + 2 * groupHeaderPillRadius();
    }

    /** The row draws the common fill; each action retains an independent ripple. */
    public static void groupHeaderAction(org.telegram.ui.ActionBar.ActionBarMenuItem item, Palette palette, boolean joined) {
        if (item == null) return;
        int left = Math.round(groupHeaderSlotWidth() / 2f) - groupHeaderPillRadius();
        int right = groupHeaderPillRightInset();
        item.setBackground(new android.graphics.drawable.InsetDrawable(
                control(23, joined ? Color.TRANSPARENT : palette.surface(), palette.foreground()), left, dp(1), right, dp(1)));
        item.setIconColor(palette.foreground());
    }

    /** Group-call glyphs all use white. Preserve the theme fill unless its icon
     * contrast needs a small darkening (3:1 for non-text controls). */
    public static int groupControlFill(int fill) {
        fill |= 0xff000000;
        if (ColorUtils.calculateContrast(Color.WHITE, fill) >= 3.0) return fill;
        float low = 0f, high = 1f;
        for (int i = 0; i < 10; i++) {
            float mid = (low + high) / 2f;
            int candidate = ColorUtils.blendARGB(fill, Color.BLACK, mid) | 0xff000000;
            if (ColorUtils.calculateContrast(Color.WHITE, candidate) >= 3.0) {
                high = mid;
            } else {
                low = mid;
            }
        }
        return ColorUtils.blendARGB(fill, Color.BLACK, high) | 0xff000000;
    }

    /** Preserve theme ink when readable; fall back only when contrast requires it. */
    public static int contrastControlInk(int fill, Palette palette) {
        fill |= 0xff000000;
        int light = palette.foreground() | 0xff000000, dark = palette.onHighlight() | 0xff000000;
        if (ColorUtils.calculateContrast(light, fill) >= 4.5) return light;
        if (ColorUtils.calculateContrast(dark, fill) >= 4.5) return dark;
        return ColorUtils.calculateContrast(Color.WHITE, fill) >= ColorUtils.calculateContrast(Color.BLACK, fill) ? Color.WHITE : Color.BLACK;
    }

    static void attachBroadcastControls(android.widget.FrameLayout host, LinearLayout sources,
                                        TextView start, Palette palette) {
        host.removeView(sources);
        host.removeView(start);
        LinearLayout footer = new LinearLayout(host.getContext());
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.addView(sources, new LinearLayout.LayoutParams(-1, dp(92)));
        LinearLayout.LayoutParams action = new LinearLayout.LayoutParams(-1, dp(BUTTON_HEIGHT));
        action.topMargin = dp(10);
        start.setBackground(control(34, palette.highlight(), palette.onHighlight()));
        start.setVisibility(View.VISIBLE);
        start.setAlpha(1f);
        footer.addView(start, action);
        android.widget.FrameLayout.LayoutParams layout = new android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        layout.setMargins(dp(12), 0, dp(12), dp(12));
        host.addView(footer, layout);
    }

    static void positionFooter(TextView start, View preview, int padding) {
        View footer = (View) start.getParent();
        ((android.widget.FrameLayout.LayoutParams) footer.getLayoutParams()).bottomMargin = dp(12) + padding;
        ((android.widget.FrameLayout.LayoutParams) preview.getLayoutParams()).bottomMargin = dp(196) + padding;
        footer.requestLayout();
    }

    public static void topButton(View view, Palette palette) {
        view.setBackground(new android.graphics.drawable.InsetDrawable(
                control(24, palette.surface(), palette.foreground()), dp(3)));
    }

    public static Drawable control(int radiusDp, int color, int ink) {
        return Theme.createSimpleSelectorRoundRectDrawable(dp(radiusDp), color, ColorUtils.setAlphaComponent(ink, 46));
    }

    public static View backdrop(Context context, Palette palette, boolean... centeredBroadcast) {
        View view = new View(context) {
            private final Flowers flowers = new Flowers();
            private final Paint background = new Paint();

            @Override
            protected void onDraw(Canvas canvas) {
                background.setColor(palette.background() | 0xff000000);
                canvas.drawRect(0, 0, getWidth(), getHeight(), background);
                flowers.drawBackground(this, canvas, 0, 0, getWidth(), getHeight(), palette, centeredBroadcast.length > 0 && centeredBroadcast[0]);
            }
        };
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    static final class PreviewReveal {
        View origin;
        final Path path = new Path();
        final int[] originOnScreen = new int[2];
        final int[] hostOnScreen = new int[2];
        void clip(View host, Canvas canvas, float progress) {
            if (progress >= 1f) return;
            final float width = host.getWidth(), height = host.getHeight();
            if (width <= 0 || height <= 0) return;
            float l = width / 2f - dp(26), t = height - dp(92), r = l + dp(52), b = t + dp(52);
            if (origin != null && origin.isLaidOut() && origin.isShown()) {
                origin.getLocationOnScreen(originOnScreen);
                host.getLocationOnScreen(hostOnScreen);
                l = originOnScreen[0] - hostOnScreen[0];
                t = originOnScreen[1] - hostOnScreen[1];
                r = l + origin.getWidth();
                b = t + Math.min(origin.getHeight(), dp(BUTTON_HEIGHT));
            }
            float p = Math.max(0f, Math.min(1f, progress));
            float corner = dp(20) * (1f - p);
            path.rewind();
            path.addRoundRect(l * (1f - p), t * (1f - p), r + (width - r) * p, b + (height - b) * p,
                    corner, corner, Path.Direction.CW);
            canvas.clipPath(path);
        }
    }

    /** A transparent viewport over the one dialog-level animated backdrop.
     * Camera pages paint their own opaque content; the Screen page lets the
     * root figure show through rather than drawing a second displaced flower. */
    static android.widget.FrameLayout broadcastPreview(Context context, int radiusDp) {
        android.widget.FrameLayout preview = new android.widget.FrameLayout(context);
        preview.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(radiusDp));
            }
        });
        preview.setClipToOutline(true);
        return preview;
    }

    /** At rest the status inset belongs to the opaque full screen. While the
     * sheet leaves it, smoothly consume only the now-unneeded blank top. */
    public static float groupSheetCollapseProgress(float translationY, int statusInset) {
        return Math.max(0f, Math.min(1f, translationY / Math.max(dp(16), statusInset)));
    }

    public static float groupSheetCompactTop(float progress, float buttonTop, float sideEdge) {
        return Math.max(0f, buttonTop - sideEdge) * Math.max(0f, Math.min(1f, progress));
    }

    /** Match the 28dp top corners of the call participant picker once exposed.
     * Their radius grows only within the revealed sheet and its actual bounds. */
    public static float groupSheetCornerRadius(float translationY, float top, float width, float height) {
        return Math.max(0f, Math.min(dp(28), Math.min(translationY + top, Math.min(width / 2f, height - top))));
    }

    static int sourceTitle(int source, boolean compact) {
        return switch (source) {
            case 0 -> R.string.MateriallessCallScreen;
            case 1 -> compact ? R.string.MateriallessCallFront : R.string.MateriallessCallFrontCamera;
            default -> compact ? R.string.MateriallessCallBack : R.string.MateriallessCallBackCamera;
        };
    }

    static int sourceIcon(int source) {
        return switch (source) {
            case 0 -> R.drawable.msg_screencast;
            case 1 -> R.drawable.msg_contacts;
            default -> R.drawable.msg_camera;
        };
    }

    static final class BroadcastHeader extends LinearLayout {
        private final TextView subtitle;
        private int source = -1;

        BroadcastHeader(Context context, Palette palette) {
            super(context);
            setOrientation(VERTICAL);
            setGravity(Gravity.START);
            setPadding(dp(6), 0, dp(6), 0);

            TextView title = new TextView(context);
            title.setGravity(Gravity.START);
            title.setTypeface(AndroidUtilities.bold());
            title.setTextSize(30);
            title.setTextColor(palette.foreground());
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setText(LocaleController.getString(R.string.MateriallessCallBroadcast));
            addView(title, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            subtitle = new TextView(context);
            subtitle.setGravity(Gravity.START);
            subtitle.setTextColor(palette.highlight());
            subtitle.setTextSize(15);
            subtitle.setSingleLine(true);
            subtitle.setEllipsize(TextUtils.TruncateAt.END);
            addView(subtitle, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }

        void select(int source) {
            if (this.source == source) return;
            this.source = source;
            subtitle.setText(LocaleController.getString(sourceTitle(source, false)));
        }
    }

    static void configureBroadcastButton(TextView button, Palette palette) {
        Drawable icon = button.getContext().getDrawable(R.drawable.calls_video).mutate();
        icon.setTint(palette.onHighlight());
        icon.setBounds(0, 0, dp(24), dp(24));
        android.text.SpannableString label = new android.text.SpannableString(
                "  " + LocaleController.getString(R.string.MateriallessCallStartBroadcast));
        label.setSpan(new android.text.style.ImageSpan(icon), 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setTextColor(palette.onHighlight());
        button.setText(label);
    }

    static void fitPreview(View preview, View header, int availableHeight) {
        android.widget.FrameLayout.LayoutParams params = (android.widget.FrameLayout.LayoutParams) preview.getLayoutParams();
        boolean compact = availableHeight - params.bottomMargin < dp(260) + AndroidUtilities.statusBarHeight;
        params.topMargin = (compact ? dp(8) : dp(136)) + AndroidUtilities.statusBarHeight;
        header.setVisibility(compact ? View.GONE : View.VISIBLE);
    }

    static final class ButtonShape {
        private final Path path = new Path();
        private final float[] radii = new float[8];

        void draw(Canvas canvas, View cell, float inset, float height, boolean active, Paint paint) {
            View row = (View) cell.getParent();
            float left = active ? dp(22) : cell.getX() < dp(20) ? height / 2 : dp(8);
            float right = active ? dp(22) : cell.getX() + cell.getWidth() > row.getWidth() - dp(20) ? height / 2 : dp(8);
            radii[0] = radii[1] = radii[6] = radii[7] = left;
            radii[2] = radii[3] = radii[4] = radii[5] = right;
            path.rewind();
            path.addRoundRect(inset, 0, cell.getWidth() - inset, height, radii, Path.Direction.CW);
            canvas.drawPath(path, paint);
        }
    }

    static void addSource(LinearLayout row, TextView label, int source) {
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 11);
        label.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        label.setCompoundDrawablesWithIntrinsicBounds(0, sourceIcon(source), 0, 0);
        label.setCompoundDrawablePadding(dp(27));
        label.setText(LocaleController.getString(sourceTitle(source, true)));
        row.addView(label, org.telegram.ui.Components.LayoutHelper.createLinear(0, -1, 1f, row.getChildCount() == 0 ? 0 : 4, 0, 0, 0));
    }

    static void selectSource(TextView control, boolean selected, Palette palette) {
        if (control.getBackground() != null && control.isSelected() == selected && control.isLaidOut()) return;
        control.setSelected(selected);
        int ink = selected ? palette.onHighlight() : palette.foreground();
        control.setTextColor(palette.foreground());
        control.setCompoundDrawableTintList(ColorStateList.valueOf(ink));
        LinearLayout row = (LinearLayout) control.getParent();
        int left = dp(selected ? 22 : row.indexOfChild(control) == 0 ? 34 : 8);
        int right = dp(selected ? 22 : row.indexOfChild(control) == row.getChildCount() - 1 ? 34 : 8);
        control.setBackground(new android.graphics.drawable.InsetDrawable(
                Theme.createSimpleSelectorRoundRectDrawable(left, right, right, left,
                        selected ? palette.highlight() : palette.control(), ColorUtils.setAlphaComponent(ink, 46), Color.WHITE),
                0, 0, 0, dp(24)));
        control.setPadding(0, dp(22), 0, 0);
    }

    public static final class Flowers {
        private final Path cookie = new Path();
        private final Path avatarClip = new Path();
        private final Matrix avatarMatrix = new Matrix();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public Flowers() {
            ExpressiveSettings.cookie(cookie, 0, 0, 1, 9, .06f);
        }

        public void drawBackground(View host, Canvas canvas, float left, float top, float right, float bottom, Palette palette, boolean centeredBroadcast) {
            float width = right - left;
            float height = bottom - top;
            if (width <= 0 || height <= 0) return;

            float phase = phase(host);
            float scale = Math.min(width, height);
            canvas.save();
            canvas.clipRect(left, top, right, bottom);
            float centerY = top + height * (centeredBroadcast ? .5f : .35f);
            float radius = centeredBroadcast ? Math.max(scale * .62f, height * .47f) : scale * .62f;
            draw(canvas, cookie, left + width * .5f, centerY, radius, phase, palette.surface());
            canvas.restore();
        }

        public void drawAvatar(View host, Canvas canvas, float x, float y, float radius, int color) {
            draw(canvas, cookie, x, y, radius, phase(host), color);
        }

        public void clipAvatar(Canvas canvas, float x, float y, float radius) {
            avatarMatrix.setScale(radius, radius);
            avatarMatrix.postTranslate(x, y);
            cookie.transform(avatarMatrix, avatarClip);
            canvas.clipPath(avatarClip);
        }

        private float phase(View host) {
            if (!LiteMode.isEnabled(LiteMode.FLAG_CALLS_ANIMATIONS) || Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()
                    || !host.isAttachedToWindow() || !host.isShown() || host.getWindowVisibility() != View.VISIBLE) {
                return 0f;
            }
            host.postInvalidateOnAnimation();
            return (SystemClock.uptimeMillis() % FLOWER_PERIOD_MS) * 360f / FLOWER_PERIOD_MS;
        }

        private void draw(Canvas canvas, Path path, float x, float y, float radius, float angle, int color) {
            paint.setColor(color);
            canvas.save();
            canvas.translate(x, y);
            canvas.rotate(angle);
            canvas.scale(radius, radius);
            canvas.drawPath(path, paint);
            canvas.restore();
        }
    }
}
