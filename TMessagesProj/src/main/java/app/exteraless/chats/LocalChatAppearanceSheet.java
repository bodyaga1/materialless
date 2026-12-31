package app.exteraless.chats;

import static org.telegram.messenger.AndroidUtilities.dp;
import static app.exteraless.appearance.FloatingDockConfig.tr;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;

import app.exteraless.appearance.ComposerButtonShape;
import app.exteraless.appearance.InputPlate;
import app.exteraless.appearance.MaterialMotion;
import app.exteraless.features.AvatarShapeIds;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ExpressiveActionSheet;
import app.exteraless.settingslist.ExpressiveStyle;

import java.util.ArrayList;
import java.util.function.IntUnaryOperator;
import java.util.function.UnaryOperator;

/** Local draft only. The preview never changes the real chat until Apply is pressed. */
public final class LocalChatAppearanceSheet {
    private LocalChatAppearanceSheet() {}

    public static String title() { return tr("Оформление чата", "Chat appearance"); }

    public static ExpressiveActionSheet create(Context context, Theme.ResourcesProvider provider, IntUnaryOperator base,
                                                int account, long owner, long dialog, Runnable applied) {
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, provider, title());
        sheet.prioritizeContentScrolling();
        sheet.addSubtitle(tr("Только этот чат на этом устройстве. У собеседника ничего не изменится.",
                "Only this chat on this device. Nothing changes for other participants."));
        Editor editor = new Editor(context, provider, base, LocalChatAppearanceStore.read(account, dialog));
        sheet.addContentView(editor);
        sheet.addConfirmationButtons(tr("Отмена", "Cancel"), tr("Применить", "Apply"), false, () -> {
            if (LocalChatAppearanceStore.write(account, owner, dialog, editor.draft)) {
                if (applied != null) applied.run();
            } else {
                Toast.makeText(context, tr("Аккаунт изменился. Откройте настройки заново.",
                        "The account changed. Please open this menu again."), Toast.LENGTH_SHORT).show();
            }
        });
        return sheet;
    }

    private static final class Editor extends LinearLayout {
        private LocalChatAppearance draft;
        private final ExpressiveStyle colors;
        private final Preview preview;
        private final ArrayList<Choice> choices = new ArrayList<>();

        Editor(Context context, Theme.ResourcesProvider provider, IntUnaryOperator base, LocalChatAppearance initial) {
            super(context);
            draft = initial;
            colors = new ExpressiveStyle(provider);
            setOrientation(VERTICAL);
            setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
            preview = new Preview(context, provider, base, this);
            addView(preview, new LayoutParams(-1, dp(166)));
            section(tr("Форма сообщений", "Message bubbles"));
            String[] bubbleNames = {tr("Как в теме", "Inherit"), tr("Квадратные", "Square"),
                    tr("Мягкие", "Soft"), tr("Круглые", "Rounded"), tr("Капсулы", "Pill")};
            HorizontalScrollView bubbleRow = newStrip();
            LinearLayout row = row(bubbleRow);
            for (int i = 0; i < bubbleNames.length; i++) {
                int choice = i;
                addChoice(row, bubbleNames[i], v -> v.bubble() == choice, v -> v.withBubble(choice), 0, -2);
            }
            section(tr("Цветовая палитра", "Color palette"));
            String[] paletteNames = {tr("Как в теме", "Inherit"), tr("Лёд", "Ice"), tr("Лаванда", "Lavender"),
                    tr("Мята", "Mint"), tr("Персик", "Peach"), tr("Роза", "Rose"), tr("Лайм", "Lime")};
            row = row(newStrip());
            for (int i = 0; i < paletteNames.length; i++) {
                int choice = i;
                int color = LocalChatAppearance.DEFAULT.withPalette(choice).paletteSeed();
                addChoice(row, paletteNames[i], v -> v.palette() == choice, v -> v.withPalette(choice), color, -2);
            }
            if (Theme.isCompactMode(provider)) {
                note(tr("В компактном режиме форма входящих сообщений и цвета пузырей остаются как в теме.",
                        "Compact mode retains its incoming layout and theme bubble colors."));
            }
            section(tr("Кнопка отправки и записи", "Send and record button"));
            row = row(newStrip());
            addChoice(row, tr("Как в теме", "Inherit"), v -> v.composer() == -1, v -> v.withComposer(-1), 0, -1);
            for (int id : AvatarShapeIds.composerSelectable()) {
                addChoice(row, ComposerButtonShape.name(id), v -> v.composer() == id, v -> v.withComposer(id), 0, id);
            }
            if (!BuiltInFeatures.redesignsEnabled()) {
                note(tr("Формы становятся видны при включённых редизайнах materialless.",
                        "Shapes are visible when materialless redesigns are enabled."));
            }
            section(tr("Подложки шапки", "Header plates"));
            String[] headerNames = {tr("Как в теме", "Inherit"), tr("Капсулы", "Pill"),
                    tr("Мягкие", "Soft"), tr("Квадратные", "Squared")};
            row = row(newStrip());
            for (int i = 0; i < headerNames.length; i++) {
                int choice = i;
                addChoice(row, headerNames[i], v -> v.header() == choice, v -> v.withHeader(choice), 0, -2);
            }
            note(tr("Формы подложек применяются в стиле Material 3; размеры и зоны нажатия не меняются.",
                    "Shapes apply to Material 3 plates; button sizes and touch targets stay unchanged."));
            TextView reset = ExpressiveStyle.label(context, tr("Сбросить к общей теме", "Reset to global appearance"), 15, colors.primary, true);
            reset.setGravity(Gravity.CENTER);
            reset.setMinimumHeight(dp(48));
            reset.setPadding(dp(8), dp(8), dp(8), dp(8));
            reset.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(colors.surface, 18, 18), colors.primary));
            LayoutParams params = new LayoutParams(-1, -2);
            params.topMargin = dp(12);
            addView(reset, params);
            reset.setOnClickListener(v -> update(LocalChatAppearance.DEFAULT));
            MaterialMotion.pressCard(reset, false);
            refresh();
        }

        private void section(String text) {
            TextView heading = ExpressiveStyle.label(getContext(), text, 14, colors.secondary, true);
            LayoutParams params = new LayoutParams(-1, -2);
            params.topMargin = dp(13);
            params.bottomMargin = dp(7);
            addView(heading, params);
        }

        private void note(String text) {
            TextView info = ExpressiveStyle.label(getContext(), text, 12, colors.secondary, false);
            LayoutParams params = new LayoutParams(-1, -2);
            params.topMargin = dp(4);
            addView(info, params);
        }

        private HorizontalScrollView newStrip() {
            HorizontalScrollView strip = new HorizontalScrollView(getContext());
            strip.setHorizontalScrollBarEnabled(false);
            strip.setClipToPadding(false);
            strip.setOverScrollMode(OVER_SCROLL_NEVER);
            addView(strip, new LayoutParams(-1, -2));
            return strip;
        }

        private LinearLayout row(HorizontalScrollView strip) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(HORIZONTAL);
            row.setBaselineAligned(false);
            strip.addView(row, new android.widget.FrameLayout.LayoutParams(-2, -2));
            return row;
        }

        private void addChoice(LinearLayout row, String label, java.util.function.Predicate<LocalChatAppearance> selected,
                               UnaryOperator<LocalChatAppearance> action, int swatch, int composerId) {
            Choice choice = new Choice(getContext(), label, selected, swatch, composerId);
            choices.add(choice);
            LayoutParams params = new LayoutParams(dp(composerId >= -1 ? 104 : 100), -1);
            if (row.getChildCount() != 0) params.setMarginStart(dp(6));
            row.addView(choice, params);
            choice.setOnClickListener(v -> update(action.apply(draft)));
            MaterialMotion.pressCard(choice, false);
        }

        private void update(LocalChatAppearance value) {
            if (!value.valid() || value.equals(draft)) return;
            draft = value;
            refresh();
        }

        private void refresh() {
            for (Choice choice : choices) choice.refresh();
            preview.invalidate();
        }

        private final class Choice extends LinearLayout {
            private final java.util.function.Predicate<LocalChatAppearance> selected;
            private final TextView label;

            Choice(Context context, String text, java.util.function.Predicate<LocalChatAppearance> selected,
                   int swatch, int composerId) {
                super(context);
                this.selected = selected;
                setOrientation(VERTICAL);
                setGravity(Gravity.CENTER);
                setMinimumHeight(dp(46));
                setPadding(dp(5), dp(8), dp(5), dp(8));
                setContentDescription(text);
                setFocusable(true);
                if (swatch != 0 || composerId >= -1) {
                    View sample = new View(context) {
                        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                        private final Path path = new Path();
                        private final RectF rect = new RectF();
                        @Override protected void onDraw(Canvas canvas) {
                            float radius = Math.min(getWidth(), getHeight()) / 2f - dp(2);
                            float x = getWidth() / 2f, y = getHeight() / 2f;
                            rect.set(x - radius, y - radius, x + radius, y + radius);
                            paint.setColor(swatch != 0 ? swatch : colors.primary);
                            int shape = composerId == -1 ? BuiltInFeatures.composerButtonShape() : composerId;
                            if (composerId >= -1) ComposerButtonShape.draw(canvas, path, shape, rect, radius, paint);
                            else canvas.drawCircle(x, y, radius, paint);
                        }
                    };
                    sample.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                    addView(sample, new LayoutParams(-1, dp(32)));
                }
                label = ExpressiveStyle.label(context, text, 13, colors.text, true);
                label.setGravity(Gravity.CENTER);
                label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                label.setMaxLines(2);
                addView(label, new LayoutParams(-1, -2));
            }

            void refresh() {
                boolean chosen = selected.test(draft);
                setSelected(chosen);
                int fill = chosen ? colors.hero : ExpressiveStyle.mix(colors.surface, colors.primary, .075f);
                int ink = chosen ? ExpressiveStyle.ink(fill) : colors.text;
                label.setTextColor(ink);
                setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(fill, 18, 18), ink));
            }
        }
    }

    /** Compact example of the selected shape and accent, using the real theme base and composer contour. */
    private static final class Preview extends View {
        private final Theme.ResourcesProvider provider;
        private final IntUnaryOperator base;
        private final Editor editor;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bounds = new RectF();
        private final Path path = new Path();
        private final Drawable send;

        Preview(Context context, Theme.ResourcesProvider provider, IntUnaryOperator base, Editor editor) {
            super(context);
            this.provider = provider;
            this.base = base;
            this.editor = editor;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            send = context.getResources().getDrawable(R.drawable.send_plane_24).mutate();
        }

        private int color(int key) {
            return LocalChatAppearanceColors.resolve(editor.draft, key, base, Theme.isCompactMode(provider));
        }

        private void rect(Canvas canvas, float left, float top, float right, float bottom, float radius, int color) {
            paint.setColor(color | 0xff000000);
            canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint);
        }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w < dp(140) || h < dp(130)) return;
            final boolean compact = Theme.isCompactMode(provider);
            final float edge = dp(10), plateSize = dp(30), headerTop = dp(8), headerBottom = headerTop + plateSize;
            final float bubbleRadius = dp(editor.draft.bubbleRadius(SharedConfig.bubbleRadius));
            final float headerRadius = Math.min(plateSize / 2f, dp(editor.draft.headerRadius(23)) * plateSize / dp(46));
            rect(canvas, 0, 0, w, h, dp(22), base.applyAsInt(Theme.key_windowBackgroundGray));
            int panel = color(Theme.key_chat_messagePanelBackground);
            rect(canvas, edge, headerTop, edge + plateSize, headerBottom, headerRadius, panel);
            rect(canvas, edge + plateSize + dp(5), headerTop, w - edge - plateSize - dp(5), headerBottom, headerRadius, panel);
            rect(canvas, w - edge - plateSize, headerTop, w - edge, headerBottom, headerRadius, panel);
            int headerInk = base.applyAsInt(Theme.key_chat_messagePanelText);
            paint.setColor(headerInk);
            paint.setTextSize(dp(14));
            paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(tr("Предпросмотр", "Preview"), w / 2f, headerTop + dp(20), paint);
            canvas.drawText("‹", edge + plateSize / 2f, headerTop + dp(21), paint);
            canvas.drawText("⋮", w - edge - plateSize / 2f, headerTop + dp(21), paint);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTypeface(android.graphics.Typeface.DEFAULT);
            float bubbleWidth = Math.min(w * .70f, dp(194));
            float y1 = dp(47), y2 = dp(83), bubbleHeight = dp(30);
            if (!compact) rect(canvas, edge, y1, edge + bubbleWidth, y1 + bubbleHeight, bubbleRadius, color(Theme.key_chat_inBubble));
            paint.setTextSize(dp(13));
            paint.setColor(base.applyAsInt(Theme.key_chat_messageTextIn));
            canvas.drawText(tr("Как дела?", "How are you?"), edge + dp(9), y1 + dp(19), paint);
            rect(canvas, w - edge - bubbleWidth, y2, w - edge, y2 + bubbleHeight, bubbleRadius, color(Theme.key_chat_outBubble));
            paint.setColor(base.applyAsInt(Theme.key_chat_messageTextOut));
            canvas.drawText(tr("Всё отлично!", "All good!"), w - edge - bubbleWidth + dp(9), y2 + dp(19), paint);
            float buttonSize = dp(34), bottom = h - dp(8), top = bottom - buttonSize;
            rect(canvas, edge, top, w - edge - buttonSize - dp(6), bottom, buttonSize / 2f, panel);
            paint.setColor(headerInk);
            paint.setTextSize(dp(12));
            canvas.drawText(tr("Сообщение", "Message"), edge + dp(12), top + dp(21), paint);
            int accent = color(Theme.key_chat_messagePanelSend);
            paint.setColor(accent);
            bounds.set(w - edge - buttonSize, top, w - edge, bottom);
            int shape = editor.draft.composerShape(BuiltInFeatures.composerButtonShape());
            ComposerButtonShape.draw(canvas, path, shape, bounds, buttonSize / 2f, paint);
            send.setTint(InputPlate.onAccentColor(accent));
            int icon = dp(20);
            int x = Math.round(bounds.centerX()), y = Math.round(bounds.centerY());
            send.setBounds(x - icon / 2, y - icon / 2, x + icon / 2, y + icon / 2);
            send.draw(canvas);
        }
    }
}
