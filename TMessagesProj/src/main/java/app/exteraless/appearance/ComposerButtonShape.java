package app.exteraless.appearance;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;

import app.exteraless.features.AvatarShapeIds;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.AvatarShapePicker;
import app.exteraless.settingslist.ExpressiveStyle;
import app.exteraless.settingslist.ProfileAvatarShape;

import static app.exteraless.appearance.FloatingDockConfig.tr;

/** One shape for send, voice and round video. Touch bounds and recording geometry stay native. */
public final class ComposerButtonShape {
    private ComposerButtonShape() {}

    public static int active() {
        return BuiltInFeatures.redesignsEnabled() ? BuiltInFeatures.composerButtonShape() : 0;
    }

    public static int active(Theme.ResourcesProvider provider) {
        return BuiltInFeatures.redesignsEnabled()
                ? Theme.getLocalChatAppearance(provider).composerShape(BuiltInFeatures.composerButtonShape()) : 0;
    }

    public static String title() {
        return LocaleController.getString(R.string.ComposerButtonShape);
    }

    public static String name(int id) {
        return id == 0 ? LocaleController.getString(R.string.ComposerButtonShapeDefault) : AvatarShapePicker.name(id);
    }

    /** Returns false for the default or a wide price/count surface. Reuse caller's path. */
    public static boolean write(Path path, int shape, RectF bounds, float collapse) {
        if (shape == 0 || !AvatarShapeIds.composerAvailable(shape)
                || bounds.width() <= 0 || Math.abs(bounds.width() - bounds.height()) > 1f) return false;
        // A little circle interpolation softens the deeper contours at 38–46dp.
        ProfileAvatarShape.write(path, shape, bounds.left, bounds.top, bounds.width(), bounds.height(),
                0f, .20f + .80f * collapse);
        return true;
    }

    public static void draw(Canvas canvas, Path path, int shape, RectF bounds, float radius, Paint paint) {
        if (write(path, shape, bounds, 0f)) canvas.drawPath(path, paint);
        else canvas.drawRoundRect(bounds, radius, radius, paint);
    }

    /** Local interactive composer sample used by both surface and shape pickers. */
    public static Preview createPreview(Context context, Theme.ResourcesProvider provider, int shape,
                                        boolean inputPlate, boolean bottomSurface, boolean blur) {
        return new Preview(context, provider, shape, inputPlate, bottomSurface, blur);
    }

    public static AlertDialog create(Context context, Theme.ResourcesProvider provider, Runnable onApplied) {
        return createStaged(context, provider, BuiltInFeatures.composerButtonShape(), shape -> {
            if (BuiltInFeatures.composerButtonShape() == shape) return;
            BuiltInFeatures.setComposerButtonShape(shape);
            onApplied.run();
        });
    }

    public static AlertDialog createStaged(Context context, Theme.ResourcesProvider provider,
                                           int initial, java.util.function.IntConsumer onSelected) {
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        int[] selected = {AvatarShapeIds.composerAvailable(initial) ? initial : 0};
        int[] ids = AvatarShapeIds.composerSelectable();
        ShapePreview[] choices = new ShapePreview[AvatarShapeIds.SLOTS];
        LinearLayout grid = new LinearLayout(context);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        grid.setPadding(dp(16), dp(12), dp(16), dp(12));
        Preview preview = createPreview(context, provider, selected[0], BuiltInFeatures.inputPlate(),
                BuiltInFeatures.bottomSurface(), BuiltInFeatures.inputPlateBlur());
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(-1, dp(122));
        previewParams.bottomMargin = dp(8);
        grid.addView(preview, previewParams);
        // All three states can be exercised without opening a chat or recording anything.
        LinearLayout modes = new LinearLayout(context);
        modes.setBaselineAligned(false);
        TextView[] modeViews = new TextView[3];
        for (int i = 0; i < modeViews.length; i++) {
            final int mode = i;
            TextView label = modeViews[i] = new TextView(context) {
                @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(info);
                    info.setClassName(RadioButton.class.getName());
                    info.setCheckable(true);
                    info.setChecked(isSelected());
                }
            };
            label.setText(Preview.modeName(i));
            label.setTextSize(13);
            label.setTypeface(org.telegram.messenger.AndroidUtilities.bold());
            label.setGravity(Gravity.CENTER);
            label.setPadding(dp(4), dp(9), dp(4), dp(9));
            label.setFocusable(true);
            label.setMinimumHeight(dp(44));
            MaterialMotion.pressCard(label, false);
            LinearLayout.LayoutParams modeLp = new LinearLayout.LayoutParams(0, -1, 1f);
            if (i > 0) modeLp.setMarginStart(dp(5));
            modes.addView(label, modeLp);
            label.setOnClickListener(v -> {
                preview.setMode(mode, true);
                updateModes(modeViews, mode, colors);
            });
        }
        updateModes(modeViews, Preview.SEND, colors);
        LinearLayout.LayoutParams modeParams = new LinearLayout.LayoutParams(-1, -2);
        modeParams.bottomMargin = dp(12);
        grid.addView(modes, modeParams);
        int columns = context.getResources().getConfiguration().fontScale > 1.15f
                || context.getResources().getConfiguration().screenWidthDp < 360 ? 2 : 3;
        for (int first = 0; first < ids.length; first += columns) {
            LinearLayout row = new LinearLayout(context);
            row.setBaselineAligned(false);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            rowParams.bottomMargin = dp(6);
            grid.addView(row, rowParams);
            for (int column = 0; column < columns; column++) {
                int index = first + column;
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1f);
                params.setMargins(dp(3), 0, dp(3), 0);
                if (index >= ids.length) {
                    row.addView(new View(context), params);
                    continue;
                }
                int id = ids[index];
                String label = name(id);
                ShapePreview choice = new ShapePreview(context, label, 16) {
                    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                    private final Path path = new Path();
                    private final RectF bounds = new RectF();
                    private final Drawable icon = AppearancePreviewScene.icon(context, R.drawable.send_plane_24);

                    @Override
                    protected void drawSample(Canvas canvas, int width, int height, float selection) {
                        float size = Math.min(dp(46), width * .7f);
                        bounds.set((width - size) / 2f, dp(8), (width + size) / 2f, dp(8) + size);
                        int accent = Theme.getColor(Theme.key_chat_messagePanelSend, provider);
                        paint.setColor(accent);
                        ComposerButtonShape.draw(canvas, path, id, bounds, size / 2f, paint);
                        icon.setTint(BuiltInFeatures.inputPlate() ? InputPlate.onAccentColor(accent) : 0xffffffff);
                        int half = dp(11);
                        icon.setBounds(Math.round(bounds.centerX()) - half, Math.round(bounds.centerY()) - half,
                                Math.round(bounds.centerX()) + half, Math.round(bounds.centerY()) + half);
                        icon.draw(canvas);
                    }
                };
                TextView caption = ExpressiveStyle.label(context, label, 12, colors.text, false);
                caption.setGravity(Gravity.CENTER);
                caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                caption.setMinLines(2);
                caption.setPadding(dp(3), dp(56), dp(3), dp(7));
                choice.addView(caption, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
                choices[id] = choice;
                choice.setChecked(id == selected[0], false);
                choice.setOnClickListener(v -> {
                    if (id == selected[0]) return;
                    choices[selected[0]].setChecked(false, true);
                    selected[0] = id;
                    choice.setChecked(true, true);
                    preview.setShape(id, true);
                });
                row.addView(choice, params);
            }
        }
        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(grid, new FrameLayout.LayoutParams(-1, -2));
        return new AlertDialog.Builder(context, provider)
                .setTitle(title())
                .setView(scroll)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.ApplyTheme), (d, which) -> {
                    onSelected.accept(selected[0]);
                }).create();
    }
    private static void updateModes(TextView[] views, int selected, ExpressiveStyle colors) {
        for (int i = 0; i < views.length; i++) {
            boolean active = selected == i;
            int fill = active ? colors.primary : colors.surface;
            int ink = active ? ExpressiveStyle.ink(fill) : colors.text;
            views[i].setTextColor(ink);
            views[i].setSelected(active);
            views[i].setBackground(ExpressiveStyle.button(fill, 22, active ? 0 : colors.outline));
        }
    }

    /** Staged only: no message composer, permission request, keyboard, recorder or preference write. */
    public static final class Preview extends View {
        public static final int SEND = 0, VOICE = 1, VIDEO = 2;
        private final Theme.ResourcesProvider provider;
        private final AppearancePreviewScene scene;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bounds = new RectF();
        private final Path path = new Path(), containerPath = new Path();
        private final Drawable[] icons;
        private final Drawable attach, emoji, back, more;
        private int shape, fromShape, mode = SEND, fromMode = SEND;
        private float transition = 1f, fromCollapse, fromIconAlpha = 1f;
        private boolean inputPlate, bottomSurface, blur, showHeader;
        private int styleOverride = -1;
        private ValueAnimator animator;

        private Preview(Context context, Theme.ResourcesProvider provider, int initialShape,
                        boolean inputPlate, boolean bottomSurface, boolean blur) {
            super(context);
            this.provider = provider;
            this.scene = new AppearancePreviewScene(provider);
            this.shape = this.fromShape = AvatarShapeIds.composerAvailable(initialShape) ? initialShape : 0;
            this.inputPlate = inputPlate;
            this.bottomSurface = bottomSurface;
            this.blur = blur;
            setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
            icons = new Drawable[]{
                    AppearancePreviewScene.icon(context, R.drawable.send_plane_24),
                    AppearancePreviewScene.icon(context, R.drawable.input_mic),
                    AppearancePreviewScene.icon(context, R.drawable.input_video)
            };
            attach = AppearancePreviewScene.icon(context, R.drawable.input_attach);
            emoji = AppearancePreviewScene.icon(context, R.drawable.input_smile);
            back = AppearancePreviewScene.icon(context, R.drawable.ic_ab_back);
            more = AppearancePreviewScene.icon(context, R.drawable.ic_ab_other);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        public static String modeName(int mode) {
            return switch (mode) {
                case VOICE -> tr("Голос", "Voice");
                case VIDEO -> tr("Кружок", "Round video");
                default -> tr("Отправка", "Send");
            };
        }

        public void setShape(int value, boolean animate) {
            transitionTo(AvatarShapeIds.composerAvailable(value) ? value : 0, mode, animate);
        }

        public void setMode(int value, boolean animate) {
            transitionTo(shape, Math.max(SEND, Math.min(VIDEO, value)), animate);
        }

        public void setSurface(boolean inputPlate, boolean bottomSurface, boolean blur) {
            this.inputPlate = inputPlate;
            this.bottomSurface = bottomSurface;
            this.blur = blur;
            invalidate();
        }

        void setSurfaceStyleOverride(int style) {
            styleOverride = style;
            invalidate();
        }

        void setShowHeader(boolean value) {
            showHeader = value;
            invalidate();
        }

        private float collapse() {
            return transition < .5f
                    ? fromCollapse + (1f - fromCollapse) * transition * 2f
                    : (1f - transition) * 2f;
        }

        private float iconAlpha() {
            return transition < .5f ? fromIconAlpha * (1f - 2f * transition) : 2f * transition - 1f;
        }

        private void transitionTo(int nextShape, int nextMode, boolean animate) {
            if (shape == nextShape && mode == nextMode) return;
            // Keep the frame currently visible on fast repeated selections, not the old target.
            fromShape = transition < .5f ? fromShape : shape;
            fromMode = transition < .5f ? fromMode : mode;
            fromCollapse = collapse();
            fromIconAlpha = iconAlpha();
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
            shape = nextShape;
            mode = nextMode;
            if (!animate || !isAttachedToWindow() || !MaterialMotion.enabled()) {
                transition = 1f;
                invalidate();
                return;
            }
            transition = 0f;
            animator = ValueAnimator.ofFloat(0f, 1f).setDuration(MaterialMotion.duration(MaterialMotion.EMPHASIS));
            animator.setInterpolator(MaterialMotion.easing(MaterialMotion.ROUTE_EASING));
            animator.addUpdateListener(a -> {
                transition = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }

        @Override protected void onDetachedFromWindow() {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
            transition = 1f;
            scene.release();
            super.onDetachedFromWindow();
        }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            int save = canvas.save();
            try {
                bounds.set(0, 0, w, h);
                containerPath.rewind();
                containerPath.addRoundRect(bounds, dp(18), dp(18), Path.Direction.CW);
                canvas.clipPath(containerPath);
                scene.drawBackdrop(canvas, w, h);
                int surfaceStyle = styleOverride < 0 ? BuiltInFeatures.plateStyle() : styleOverride;
                if (showHeader) drawHeader(canvas, w, surfaceStyle);
                drawComposer(canvas, w, h, surfaceStyle);
            } finally {
                canvas.restoreToCount(save);
            }
        }

        private void drawHeader(Canvas canvas, int width, int style) {
            int headerStyle = ChatHeaderUiHelper.getHeaderStyle();
            float edge = ChatHeaderUiHelper.getEdgeMargin(headerStyle);
            float gap = ChatHeaderUiHelper.getHeaderGap(headerStyle);
            float d = Math.min(dp(46), Math.max(0, (width - edge * 2 - gap * 2) / 3f));
            if (d <= 0) return;
            int bottom = Math.round(d + edge * 2);
            int header = Theme.getColor(Theme.key_windowBackgroundWhite, provider);
            scene.drawPlate(canvas, 0, 0, width, bottom, 0, ChatHeaderUiHelper.getPlateBottomRadius(),
                    style, header, 211, true, true);
            int fill = ChatHeaderUiHelper.getHeaderButtonFillColor(provider, headerStyle);
            int ink = ChatHeaderUiHelper.getHeaderButtonIconColor(provider, headerStyle);
            scene.pill(canvas, edge, edge, edge + d, edge + d, d / 2f, fill);
            scene.pill(canvas, width - edge - d, edge, width - edge, edge + d, d / 2f, fill);
            float l = edge + d + gap, r = width - edge - d - gap;
            scene.pill(canvas, l, edge, r, edge + d, d / 2f, fill);
            boolean rtl = LocaleController.isRTL;
            scene.drawIcon(canvas, rtl ? more : back, edge + d / 2f, edge + d / 2f, dp(22), ink, 255);
            scene.drawIcon(canvas, rtl ? back : more, width - edge - d / 2f, edge + d / 2f, dp(22), ink, 255);
            scene.label(canvas, tr("Чат", "Chat"), l + dp(5), r - dp(5), edge + d / 2f,
                    dp(14), ExpressiveStyle.readableInk(ink, fill), true, rtl);
        }

        private void drawComposer(Canvas canvas, int w, int h, int style) {
            boolean rtl = LocaleController.isRTL;
            int fill = Theme.getColor(Theme.key_chat_messagePanelBackground, provider) | Color.BLACK;
            int accent = Theme.getColor(Theme.key_chat_messagePanelSend, provider) | Color.BLACK;
            int ink = ChatHeaderUiHelper.getButtonIconColor(provider);
            float d = inputPlate ? InputPlate.circleDiameterPx(w) : dp(38);
            d = Math.min(d, Math.min(w * .25f, h * .45f));
            if (d <= 0) return;
            float edge = inputPlate ? InputPlate.buttonEdgeInsetPx(w) : dp(6);
            float gap = inputPlate ? d * 38f / 140f : dp(6);
            float cy = h - edge - d / 2f;
            float leading = rtl ? w - edge - d / 2f : edge + d / 2f;
            float action = rtl ? edge + d / 2f : w - edge - d / 2f;
            int plateTop = Math.max(0, Math.round(cy - d / 2f - edge));
            // The common lower backdrop is independent of the pill layout, as in ChatInputViewsContainer.
            if (bottomSurface) {
                int surface = ExpressiveStyle.mix(fill, Color.WHITE, .10f);
                scene.drawPlate(canvas, 0, plateTop, w, h, dp(32), 0, style, surface, 199, blur, false);
            } else if (inputPlate || blur) {
                scene.drawEdgeBlur(canvas, 0, Math.max(0, plateTop - dp(14)), w, h, blur);
            }
            if (inputPlate) {
                scene.pill(canvas, leading - d / 2f, cy - d / 2f, leading + d / 2f, cy + d / 2f, d / 2f, fill);
            } else {
                // Native layout is one island, rather than three separate Material surfaces.
                scene.pill(canvas, edge, cy - d / 2f, w - edge, cy + d / 2f, d / 2f, fill);
            }
            scene.drawIcon(canvas, attach, leading, cy, Math.min(dp(23), d * .55f), ink, 255);
            float l = edge + d + gap, r = w - edge - d - gap;
            if (r > l) {
                scene.pill(canvas, l, cy - d / 2f, r, cy + d / 2f, inputPlate ? d / 2f : dp(10), fill);
                float iconX = rtl ? r - dp(13) : l + dp(13);
                scene.drawIcon(canvas, emoji, iconX, cy, Math.min(dp(20), d * .48f), ink, 255);
                int shownMode = transition < .5f ? fromMode : mode;
                boolean typed = shownMode == SEND;
                String value = typed ? tr("Привет!", "Hello!") : LocaleController.getString(R.string.TypeMessage);
                int textColor = Theme.getColor(typed ? Theme.key_chat_messagePanelText : Theme.key_chat_messagePanelHint, provider);
                scene.label(canvas, value, l + (rtl ? dp(9) : dp(28)), r - (rtl ? dp(28) : dp(9)),
                        cy, dp(14), ExpressiveStyle.readableInk(textColor, fill), false, rtl);
            }
            bounds.set(action - d / 2f, cy - d / 2f, action + d / 2f, cy + d / 2f);
            paint.setColor(accent);
            int shownShape = transition < .5f ? fromShape : shape;
            // Exactly the same shaped path/circle collapse as the real send/voice/video actions.
            if (write(path, shownShape, bounds, collapse())) canvas.drawPath(path, paint);
            else canvas.drawRoundRect(bounds, d / 2f, d / 2f, paint);
            int shownMode = transition < .5f ? fromMode : mode;
            float alpha = iconAlpha();
            int actionInk = inputPlate ? InputPlate.onAccentColor(accent) : Color.WHITE;
            scene.drawIcon(canvas, icons[shownMode], action, cy,
                    Math.min(dp(24), d * .58f) * (.8f + .2f * alpha),
                    ExpressiveStyle.readableInk(actionInk, accent), Math.round(255 * alpha));
        }
    }

}
