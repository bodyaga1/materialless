package app.exteraless.appearance;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.TargetApi;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import tw.nekomimi.nekogram.ui.icons.IconsResources;

import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ExpressiveStyle;

/** Staged examples of the three redesigned headers and native Telegram. */
public final class HeaderStylePicker {
    private HeaderStylePicker() {}

    public static String title() { return tr("Стиль шапок", "Header style"); }

    public static String name(int style) {
        return switch (style) {
            case 1 -> tr("Студия профиля", "Profile Studio");
            case 2 -> tr("Telegram · капсулы", "Telegram · capsules");
            case BuiltInFeatures.HEADER_STYLE_ORIGINAL -> tr("Telegram · оригинал", "Telegram · original");
            default -> "materialless";
        };
    }

    public static AlertDialog create(Context context, Theme.ResourcesProvider provider, Runnable applied) {
        // Do not lose the saved backdrop when previewing another style from original mode.
        final boolean blur = BuiltInFeatures.bool(BuiltInFeatures.HEADER_PLATE_BLUR, true);
        final int blurMode = BuiltInFeatures.bool(BuiltInFeatures.CHAT_HEADER_STACK_BLUR, blur) ? 2 : blur ? 1 : 0;
        return create(context, provider, applied, BuiltInFeatures.bool(BuiltInFeatures.HEADER_SURFACE, true),
                blurMode, BuiltInFeatures.bool(BuiltInFeatures.HEADER_PLATE, true));
    }

    public static AlertDialog create(Context context, Theme.ResourcesProvider provider, Runnable applied,
                                     boolean backdrop, int blurMode, boolean chatPlate) {
        final ExpressiveStyle colors = new ExpressiveStyle(provider);
        final int[] selected = {BuiltInFeatures.headerStyle()};
        final TextView[] labels = new TextView[BuiltInFeatures.HEADER_STYLE_ORIGINAL + 1];
        final LinearLayout[] choices = new LinearLayout[BuiltInFeatures.HEADER_STYLE_ORIGINAL + 1];
        final LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), dp(6), dp(12), dp(6));
        Preview livePreview = createPreview(context, provider, selected[0], backdrop, blurMode, chatPlate);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(-1, dp(170));
        previewParams.bottomMargin = dp(12);
        list.addView(livePreview, previewParams);
        for (int id = 0; id < choices.length; id++) {
            final int choice = id;
            LinearLayout row = choices[id] = new LinearLayout(context);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(8), 0, dp(4));
            TextView label = labels[id] = ExpressiveStyle.label(context, name(id), 16, colors.text, true);
            label.setPaddingRelative(dp(12), 0, dp(12), 0);
            row.addView(label, new LinearLayout.LayoutParams(-1, -2));
            label.setPaddingRelative(dp(12), dp(6), dp(12), dp(10));
            row.setFocusable(true);
            row.setOnClickListener(v -> {
                selected[0] = choice;
                livePreview.setState(choice, backdrop, blurMode, chatPlate);
                updateSelection(choices, labels, selected[0], colors);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = dp(6);
            list.addView(row, lp);
        }
        updateSelection(choices, labels, selected[0], colors);
        ScrollView scroll = new ScrollView(context);
        scroll.addView(list, new android.widget.FrameLayout.LayoutParams(-1, -2));
        scroll.setVerticalScrollBarEnabled(false);
        return new AlertDialog.Builder(context, provider).setTitle(title()).setView(scroll)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.ApplyTheme), (d, which) -> {
                    if (BuiltInFeatures.headerStyle() == selected[0] || !BuiltInFeatures.redesignsEnabled()) return;
                    BuiltInFeatures.setInt(BuiltInFeatures.HEADER_STYLE, selected[0]);
                    applied.run();
                }).create();
    }

    private static void updateSelection(LinearLayout[] rows, TextView[] labels, int selected, ExpressiveStyle colors) {
        for (int i = 0; i < rows.length; i++) {
            boolean active = i == selected;
            String label = name(i) + (active ? " · " + tr("Выбрано", "Selected") : "");
            labels[i].setText(label);
            rows[i].setContentDescription(label);
            rows[i].setSelected(active);
            rows[i].setBackground(ExpressiveStyle.button(active ? colors.hero : colors.surface, 22,
                    active ? colors.primary : colors.outline));
        }
    }

    public static Preview createPreview(Context context, Theme.ResourcesProvider provider,
                                        int style, boolean backdrop, int blurMode, boolean chatPlate) {
        return new Preview(context, provider, style, backdrop, blurMode, chatPlate);
    }

    /** Local draft of a regular chat, including the pinned-message row and wallpaper.
     *  Never modifies global theme, header preferences or wallpaper drawable state. */
    public static final class Preview extends View {
        private final Theme.ResourcesProvider provider;
        private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path clip = new Path();
        private final AvatarDrawable avatar;
        private final Drawable back, search, menu, pin;
        private final Drawable wallpaper;
        private int style, blurMode;
        private boolean backdrop, chatPlate;

        private Preview(Context context, Theme.ResourcesProvider provider, int style,
                        boolean backdrop, int blurMode, boolean chatPlate) {
            super(context);
            this.provider = provider;
            Resources resources = context.getResources();
            if (!(resources instanceof IconsResources)) resources = new IconsResources(resources);
            back = resources.getDrawable(R.drawable.ic_ab_back, context.getTheme()).mutate();
            search = resources.getDrawable(R.drawable.outline_header_search, context.getTheme()).mutate();
            menu = resources.getDrawable(R.drawable.ic_ab_other, context.getTheme()).mutate();
            pin = resources.getDrawable(R.drawable.msg_pinnedlist, context.getTheme()).mutate();
            avatar = new AvatarDrawable(provider);
            avatar.setInfo(0L, "materialless", null);
            Drawable current = Theme.getCachedWallpaperNonBlocking();
            wallpaper = current != null && current.getConstantState() != null
                    ? current.getConstantState().newDrawable(resources).mutate() : null;
            setState(style, backdrop, blurMode, chatPlate);
        }

        public void setState(int style, boolean backdrop, int blurMode, boolean chatPlate) {
            this.style = Math.max(0, Math.min(BuiltInFeatures.HEADER_STYLE_ORIGINAL, style));
            this.backdrop = backdrop;
            this.blurMode = Math.max(0, Math.min(2, blurMode));
            this.chatPlate = chatPlate;
            setContentDescription(tr("Предпросмотр шапки чата", "Chat header preview") + " · " + name(this.style));
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            final int width = getWidth(), height = getHeight();
            if (width <= 0 || height <= 0) return;
            final float edge = Math.min(ChatHeaderUiHelper.getEdgeMargin(style), width / 12f);
            final float gap = Math.min(ChatHeaderUiHelper.getHeaderGap(style), width / 14f);
            final float size = Math.min(dp(46), Math.max(0, (width - edge * 2 - gap * 2) / 4.5f));
            if (size <= 0) return;
            final float top = dp(7), bottom = top + size, cy = top + size / 2f;
            final float pinTop = bottom + dp(5), pinBottom = pinTop + dp(38);
            final boolean iosLayout = AppearanceConfig.iosChatHeader();
            final float titleLeft = edge + size + gap;
            final float titleRight = width - edge - (iosLayout ? size : 2 * size) - gap;
            final int fill = ChatHeaderUiHelper.getHeaderButtonFillColor(provider, style);
            final int ink = ChatHeaderUiHelper.getHeaderButtonIconColor(provider, style);
            final float outerRadius = dp(22);
            clip.reset();
            rect.set(0, 0, width, height);
            clip.addRoundRect(rect, outerRadius, outerRadius, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clip);
            drawConversation(canvas, width, height, bottom, pinBottom);
            if (style == BuiltInFeatures.HEADER_STYLE_ORIGINAL) {
                // Approximate the native translucent material in this draft; the
                // real chat uses Telegram's own linked glass/render-node engine.
                final int nativeFill = Theme.getColor(Theme.key_actionBarDefault, provider);
                final int nativeInk = Theme.getColor(Theme.key_actionBarDefaultIcon, provider);
                final float nativeEdge = Math.min(ChatHeaderUiHelper.getEdgeMargin(style), width / 14f);
                final float nativeGap = ChatHeaderUiHelper.getHeaderGap(style);
                final float nativeTitleLeft = nativeEdge + size + nativeGap;
                final float nativeTitleRight = width - nativeEdge - size - nativeGap;
                final float nativeRadius = size / 2f;
                final float nativePinRadius = Math.min(dp(18), (pinBottom - pinTop) / 2f);
                clip.reset();
                addPreviewGlassPill(nativeEdge, top, nativeEdge + size, bottom, nativeRadius);
                addPreviewGlassPill(nativeTitleLeft, top, nativeTitleRight, bottom, nativeRadius);
                addPreviewGlassPill(width - nativeEdge - size, top, width - nativeEdge, bottom, nativeRadius);
                addPreviewGlassPill(nativeEdge, pinTop, width - nativeEdge, pinBottom, nativePinRadius);
                canvas.save();
                canvas.clipPath(clip);
                final boolean blur = AppearancePreviewScene.blurAvailable() && canvas.isHardwareAccelerated();
                if (blur) BlurPreview.draw(this, canvas, width, height, bottom, pinBottom);
                canvas.drawColor((nativeFill & 0x00ffffff) | (blur ? 0x90000000 : 0xe0000000));
                canvas.restore();
                paint.setColor(Theme.isCurrentThemeDark() ? 0x28ffffff : 0x24000000);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1));
                canvas.drawPath(clip, paint);
                paint.setStyle(Paint.Style.FILL);
                icon(canvas, back, nativeEdge + size / 2f, cy, nativeInk, dp(22));
                if (!iosLayout) icon(canvas, menu, width - nativeEdge - size / 2f, cy, nativeInk, dp(20));
                final float a = Math.min(dp(40), size - dp(4));
                final float avatarX = iosLayout ? width - nativeEdge - size / 2f : nativeTitleLeft + a / 2f + dp(2);
                avatar.setBounds(Math.round(x(avatarX) - a / 2f), Math.round(cy - a / 2f),
                        Math.round(x(avatarX) + a / 2f), Math.round(cy + a / 2f));
                avatar.draw(canvas);
                final float textLeft = nativeTitleLeft + (iosLayout ? dp(5) : a + dp(7)), textWidth = nativeTitleRight - textLeft - dp(5);
                identityText(canvas, "materialless", textLeft, cy - dp(3), textWidth, 14,
                        Theme.getColor(Theme.key_actionBarDefaultTitle, provider), true, iosLayout);
                identityText(canvas, tr("в сети", "online"), textLeft, cy + dp(12), textWidth, 10,
                        Theme.getColor(Theme.key_actionBarDefaultSubtitle, provider), false, iosLayout);
                icon(canvas, pin, width - nativeEdge - dp(23), (pinTop + pinBottom) / 2f,
                        Theme.getColor(Theme.key_chat_topPanelClose, provider), dp(20));
                text(canvas, tr("Закреплённое сообщение", "Pinned message"), nativeEdge + dp(12), pinTop + dp(14), width - nativeEdge * 2 - dp(54), 10,
                        Theme.getColor(Theme.key_chat_topPanelTitle, provider), true);
                text(canvas, tr("Добро пожаловать!", "Welcome!"), nativeEdge + dp(12), pinTop + dp(28), width - nativeEdge * 2 - dp(54), 11,
                        Theme.getColor(Theme.key_chat_topPanelMessage, provider), false);
                canvas.restore();
                return;
            }
            if (backdrop || blurMode != 0 || chatPlate) {
                final float surfaceBottom = blurMode == 2 ? pinBottom + dp(4) : bottom + dp(4);
                final float radius = Math.min(dp(23) + edge, surfaceBottom / 2f);
                clip.reset();
                rect.set(0, 0, width, surfaceBottom);
                clip.addRoundRect(rect, new float[]{0,0,0,0,radius,radius,radius,radius}, Path.Direction.CW);
                int surfaceSave = canvas.save();
                canvas.clipPath(clip);
                final boolean blurred = blurMode != 0 && AppearancePreviewScene.blurAvailable() && canvas.isHardwareAccelerated();
                if (blurred) {
                    BlurPreview.draw(this, canvas, width, height, bottom, pinBottom);
                }
                int color = Theme.getColor(Theme.key_chat_messagePanelBackground, provider);
                if (backdrop) {
                    canvas.drawColor(PlateStyle.tint(AppearancePreviewScene.effectiveStyle(BuiltInFeatures.plateStyle(), AppearancePreviewScene.liquidAvailable()), color, fill, 198, blurred));
                } else {
                    canvas.drawColor(Theme.isCurrentThemeDark() ? (blurMode == 2 ? 0x39000000 : 0x29000000)
                            : (blurMode == 2 ? 0x20ffffff : 0x10ffffff));
                }
                canvas.restoreToCount(surfaceSave);
            }

            pill(canvas, edge, top, edge + size, bottom, fill, size / 2f);
            pill(canvas, titleLeft, top, titleRight, bottom, fill, size / 2f);
            pill(canvas, width - edge - (iosLayout ? size : 2 * size), top, width - edge, bottom, fill, size / 2f);
            icon(canvas, back, edge + size / 2f, cy, ink, Math.min(dp(22), size * .5f));
            if (!iosLayout) {
                icon(canvas, search, width - edge - 1.5f * size, cy, ink, Math.min(dp(22), size * .5f));
                icon(canvas, menu, width - edge - .5f * size, cy, ink, Math.min(dp(22), size * .5f));
            }

            final float avatarSize = Math.min(dp(iosLayout ? 40 : 32), size * (iosLayout ? .87f : .76f));
            final float avatarX = iosLayout ? width - edge - size / 2f : titleLeft + dp(6) + avatarSize / 2f;
            avatar.setBounds(Math.round(x(avatarX) - avatarSize / 2f), Math.round(cy - avatarSize / 2f),
                    Math.round(x(avatarX) + avatarSize / 2f), Math.round(cy + avatarSize / 2f));
            avatar.draw(canvas);
            final float textLeft = titleLeft + (iosLayout ? dp(7) : dp(10) + avatarSize);
            final float textWidth = titleRight - textLeft - dp(7);
            identityText(canvas, "materialless", textLeft, cy - dp(3), textWidth, 13, ink, true, iosLayout);
            identityText(canvas, tr("в сети", "online"), textLeft, cy + dp(12), textWidth, 10,
                    Theme.getColor(Theme.key_actionBarDefaultSubtitle, provider), false, iosLayout);

            final float rowInset = ChatHeaderUiHelper.getTopPanelPillInset();
            pill(canvas, edge + rowInset, pinTop, width - edge - rowInset, pinBottom, fill,
                    ChatHeaderUiHelper.localCornerRadius(provider, dp(19)));
            final float pinX = width - edge - dp(20);
            icon(canvas, pin, pinX, (pinTop + pinBottom) / 2f, ink, dp(20));
            text(canvas, tr("Закреплённое сообщение", "Pinned message"), edge + dp(12),
                    pinTop + dp(14), width - edge * 2 - dp(45), 10,
                    Theme.getColor(Theme.key_chat_topPanelTitle, provider), true);
            text(canvas, tr("Добро пожаловать!", "Welcome!"), edge + dp(12), pinTop + dp(28),
                    width - edge * 2 - dp(45), 11, Theme.getColor(Theme.key_chat_topPanelMessage, provider), false);
            canvas.restore();
        }

        private void drawConversation(Canvas canvas, int width, int height, float headerBottom, float pinBottom) {
            canvas.drawColor(Theme.getColor(Theme.key_chat_wallpaper, provider));
            if (wallpaper != null) {
                wallpaper.setBounds(0, 0, width, height);
                wallpaper.draw(canvas);
            }
            // Content behind the chrome makes the blur selection visible without real chat data.
            bubble(canvas, dp(14), dp(10), width * .73f, dp(35), true, tr("Привет!", "Hello!"));
            bubble(canvas, width * .37f, headerBottom - dp(4), width - dp(12),
                    headerBottom + dp(22), false, tr("Как дела?", "How are you?"));
            bubble(canvas, dp(12), pinBottom + dp(8), width * .72f, pinBottom + dp(36),
                    true, tr("Это новая шапка", "This is the new header"));
            bubble(canvas, width * .40f, pinBottom + dp(41), width - dp(12), pinBottom + dp(69),
                    false, tr("Выглядит здорово!", "Looks great!"));
        }

        private void bubble(Canvas canvas, float l, float t, float r, float b, boolean incoming, String message) {
            final int fill = Theme.getColor(incoming ? Theme.key_chat_inBubble : Theme.key_chat_outBubble, provider);
            round(canvas, l, t, r, b, fill, ChatHeaderUiHelper.localCornerRadius(provider, dp(14)));
            text(canvas, message, l + dp(9), t + dp(18), r - l - dp(18), 11,
                    Theme.getColor(incoming ? Theme.key_chat_messageTextIn : Theme.key_chat_messageTextOut, provider), false);
        }

        private void addPreviewGlassPill(float l, float t, float r, float b, float radius) {
            if (r <= l || b <= t) return;
            rect.set(Math.min(x(l), x(r)), t, Math.max(x(l), x(r)), b);
            clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
        }

        private float x(float logicalX) { return LocaleController.isRTL ? getWidth() - logicalX : logicalX; }

        private void round(Canvas canvas, float l, float t, float r, float b, int color, float radius) {
            if (r <= l || b <= t) return;
            rect.set(Math.min(x(l), x(r)), t, Math.max(x(l), x(r)), b);
            paint.setColor(color);
            canvas.drawRoundRect(rect, radius, radius, paint);
        }

        private void pill(Canvas canvas, float l, float t, float r, float b, int color, float radius) {
            if (r <= l || b <= t) return;
            round(canvas, l, t, r, b, color, radius);
            ChatHeaderUiHelper.drawHeaderOutline(canvas, paint, rect, radius,
                    ChatHeaderUiHelper.getHeaderOutlineColor(provider, style), 1f);
        }

        private void identityText(Canvas canvas, String label, float l, float baseline, float width,
                                  int size, int color, boolean bold, boolean centered) {
            if (!centered) {
                text(canvas, label, l, baseline, width, size, color, bold);
                return;
            }
            if (width <= 0) return;
            paint.setTextSize(dp(size));
            paint.setColor(color);
            paint.setTypeface(bold ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(TextUtils.ellipsize(label, paint, width, TextUtils.TruncateAt.END).toString(),
                    x(l + width / 2f), baseline, paint);
        }

        private void text(Canvas canvas, String label, float l, float baseline, float width, int size,
                          int color, boolean bold) {
            if (width <= 0) return;
            paint.setTextSize(dp(size));
            paint.setColor(color);
            paint.setTypeface(bold ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
            paint.setTextAlign(LocaleController.isRTL ? Paint.Align.RIGHT : Paint.Align.LEFT);
            CharSequence text = TextUtils.ellipsize(label, paint, width, TextUtils.TruncateAt.END);
            canvas.drawText(text.toString(), x(l), baseline, paint);
        }

        private void icon(Canvas canvas, Drawable drawable, float cx, float cy, int color, float size) {
            int half = Math.round(size / 2f), px = Math.round(x(cx)), py = Math.round(cy);
            drawable.setBounds(px - half, py - half, px + half, py + half);
            drawable.setTint(color);
            drawable.draw(canvas);
        }
    }

    @TargetApi(31)
    private static final class BlurPreview {
        static void draw(Preview preview, Canvas canvas, int width, int height, float header, float pin) {
            RenderNode node = new RenderNode("Header draft backdrop");
            node.setPosition(0, 0, width, height);
            Canvas recording = node.beginRecording();
            preview.drawConversation(recording, width, height, header, pin);
            node.endRecording();
            node.setRenderEffect(RenderEffect.createBlurEffect(dp(12), dp(12), Shader.TileMode.CLAMP));
            canvas.drawRenderNode(node);
        }
    }
}
