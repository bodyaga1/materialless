package app.exteraless.onboarding;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.settingslist.ExpressiveStyle;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

/** Silent, local comparison of the native music layouts. Selecting a card
 * changes the onboarding draft only; playback and account state are untouched. */
final class OnboardingPlayerPanel extends LinearLayout {
    static final int MATERIALLESS = 0, EXTERAGRAM = 1, CLASSIC = 2;

    private final ExpressiveStyle colors;
    private final IntSupplier selection;
    private final IntConsumer onSelect;
    private final LinearLayout details;
    private final TextView header;
    private final ChoiceCard[] cards = new ChoiceCard[3];
    private boolean expanded = true;

    OnboardingPlayerPanel(Context context, Theme.ResourcesProvider provider, IntSupplier selection, IntConsumer onSelect) {
        super(context);
        this.selection = selection;
        this.onSelect = onSelect;
        colors = new ExpressiveStyle(provider);
        setOrientation(VERTICAL);

        header = ExpressiveStyle.label(context, "", 16, colors.text, true);
        header.setPaddingRelative(dp(14), dp(12), dp(14), dp(12));
        header.setMinHeight(dp(52));
        header.setBackground(ExpressiveStyle.button(colors.surface, 24, 0));
        header.setOnClickListener(v -> {
            expanded = !expanded;
            refresh();
        });
        addView(header, ExpressiveStyle.row(-1, -2, 0, 0));

        details = new LinearLayout(context);
        details.setOrientation(VERTICAL);
        addView(details, new LayoutParams(-1, -2));
        TextView hint = ExpressiveStyle.label(context, getString(R.string.OBPlayerCompare), 13, colors.secondary, false);
        hint.setPaddingRelative(dp(3), dp(8), dp(3), dp(2));
        details.addView(hint, new LayoutParams(-1, -2));

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setBaselineAligned(false);
        details.addView(row, ExpressiveStyle.row(-1, -2, 0, 8));
        for (int i = MATERIALLESS; i <= EXTERAGRAM; i++) {
            ChoiceCard card = new ChoiceCard(context, i, false);
            cards[i] = card;
            LayoutParams params = new LayoutParams(0, -1, 1f);
            if (i == EXTERAGRAM) params.setMarginStart(dp(8));
            // Equal-width miniature layouts; both selections have generous tap targets.
            row.addView(card, params);
        }
        // Existing users may have turned the modern player itself off. Give
        // them a way back to that exact raw selection without changing extera.
        if (current() == CLASSIC || selection.getAsInt() == CLASSIC) {
            cards[CLASSIC] = new ChoiceCard(context, CLASSIC, true);
            details.addView(cards[CLASSIC], ExpressiveStyle.row(-1, -2, 0, 8));
        }
        refresh();
    }

    static boolean valid(int value) { return value >= MATERIALLESS && value <= CLASSIC; }

    static int current() { return AppearanceConfig.onboardingMusicPlayer(); }

    /** The wizard calls this only for an explicitly changed draft. */
    static boolean save(int selected) { return valid(selected) && AppearanceConfig.commitOnboardingMusicPlayer(selected); }

    static String name(int selected) {
        return getString(switch (selected) {
            case EXTERAGRAM -> R.string.OBPlayerExtera;
            case CLASSIC -> R.string.OBPlayerClassic;
            default -> R.string.OBPlayerMaterialless;
        });
    }

    private static String description(int selected) {
        return getString(switch (selected) {
            case EXTERAGRAM -> R.string.OBPlayerExteraDescription;
            case CLASSIC -> R.string.OBPlayerClassicDescription;
            default -> R.string.OBPlayerMateriallessDescription;
        });
    }

    void refresh() {
        int selected = selection.getAsInt();
        header.setText(getString(R.string.OBPlayerTitle) + " · " + name(selected) + (expanded ? "  ⌃" : "  ⌄"));
        header.setContentDescription(getString(R.string.OBPlayerTitle) + ", " + name(selected) + ", "
                + getString(expanded ? R.string.OBPlayerCollapse : R.string.OBPlayerExpand));
        details.setVisibility(expanded ? VISIBLE : GONE);
        for (ChoiceCard card : cards) if (card != null) card.bind(selected == card.kind);
    }

    private final class ChoiceCard extends LinearLayout {
        final int kind;
        private final TextView check, label, subtitle;

        ChoiceCard(Context context, int kind, boolean compact) {
            super(context);
            this.kind = kind;
            setOrientation(compact ? HORIZONTAL : VERTICAL);
            setGravity(compact ? Gravity.CENTER_VERTICAL : Gravity.TOP);
            setPaddingRelative(dp(8), dp(8), dp(8), dp(10));
            setFocusable(true);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            setContentDescription(name(kind) + ", " + description(kind));

            View preview = new Preview(context, kind);
            preview.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(preview, compact ? new LayoutParams(dp(88), -2) : new LayoutParams(-1, -2));

            LinearLayout words = new LinearLayout(context);
            words.setOrientation(VERTICAL);
            words.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            LayoutParams wordParams = compact ? new LayoutParams(0, -2, 1f) : new LayoutParams(-1, -2);
            if (compact) wordParams.setMarginStart(dp(10));
            else wordParams.topMargin = dp(8);
            addView(words, wordParams);

            LinearLayout titleRow = new LinearLayout(context);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);
            titleRow.setOrientation(HORIZONTAL);
            words.addView(titleRow, new LayoutParams(-1, -2));
            label = ExpressiveStyle.label(context, name(kind), 14, colors.text, true);
            titleRow.addView(label, new LayoutParams(0, -2, 1f));
            check = ExpressiveStyle.label(context, "", 15, colors.primary, true);
            check.setGravity(Gravity.CENTER);
            LayoutParams checkParams = new LayoutParams(dp(20), dp(20));
            checkParams.setMarginStart(dp(4));
            titleRow.addView(check, checkParams);

            subtitle = ExpressiveStyle.label(context, description(kind), 11, colors.secondary, false);
            words.addView(subtitle, ExpressiveStyle.row(-1, -2, 0, 5));
            setOnClickListener(v -> {
                if (selection.getAsInt() != kind) onSelect.accept(kind);
                refresh();
            });
        }

        void bind(boolean checked) {
            setSelected(checked);
            check.setText(checked ? "✓" : "○");
            setBackground(ExpressiveStyle.button(checked ? colors.hero : colors.surface, 20, checked ? colors.primary : colors.outline));
            label.setTextColor(colors.text);
            subtitle.setTextColor(colors.secondary);
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.RadioButton");
            info.setCheckable(true);
            info.setChecked(isSelected());
            info.setSelected(isSelected());
        }
    }

    /** A lightweight native Canvas illustration, not a second media player.
     * The same imaginary track and abstract cover make both layouts comparable. */
    private final class Preview extends View {
        private static final float W = 144, H = 208;
        private final int kind, accent, panel, ink, muted, pill, accentInk;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final LinearGradient coverGradient;

        Preview(Context context, int kind) {
            super(context);
            this.kind = kind;
            accent = kind == EXTERAGRAM ? colors.accent(120) : colors.primary;
            panel = kind == EXTERAGRAM ? ExpressiveStyle.mix(colors.canvas, accent, .10f) : colors.canvas;
            ink = colors.text;
            muted = colors.secondary;
            pill = ExpressiveStyle.mix(colors.surface, ink, .12f);
            accentInk = ExpressiveStyle.ink(accent);
            coverGradient = new LinearGradient(22, 24, 122, 114, colors.pastel(120), colors.accent(32), Shader.TileMode.CLAMP);
            p.setTypeface(Typeface.DEFAULT);
            p.setTextAlign(Paint.Align.LEFT);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec);
            if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED) w = dp(120);
            setMeasuredDimension(w, resolveSize(Math.min(dp(204), Math.round(w * H / W)), heightSpec));
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (getWidth() <= 0 || getHeight() <= 0) return;
            float scale = Math.min(getWidth() / W, getHeight() / H);
            canvas.save();
            canvas.translate((getWidth() - W * scale) / 2f, (getHeight() - H * scale) / 2f);
            canvas.scale(scale, scale);

            box(canvas, 0, 0, W, H, 16, panel);
            // exteraGram's header is two lines, materialless a centred playlist.
            glyph(canvas, "⌄", 13, 14, 11, ink, true);
            if (kind == EXTERAGRAM) {
                center(canvas, getString(R.string.OBPlayerSampleSource), 72, 10, 5.7f, muted, false, 96);
                center(canvas, getString(R.string.OBPlayerSampleArtist), 72, 17, 7.0f, ink, true, 96);
            } else {
                center(canvas, getString(R.string.OBPlayerSamplePlaylist), 72, 14, 7.5f, ink, true, 96);
            }
            glyph(canvas, "⋮", 126, 14, 10, ink, true);
            cover(canvas);

            float left = 12;
            glyph(canvas, getString(R.string.OBPlayerSampleTrack), left, 124, 9.0f, ink, true, 98);
            glyph(canvas, getString(R.string.OBPlayerSampleArtist), left, 135, 7.0f, muted, false, 98);
            if (kind == EXTERAGRAM) box(canvas, 116, 117, 132, 133, 5, ExpressiveStyle.mix(panel, accent, .36f));
            heart(canvas, 124, 125, kind == EXTERAGRAM ? accent : muted);

            seek(canvas, kind != CLASSIC);
            glyph(canvas, "0:48", 12, 151, 6, muted, false);
            glyph(canvas, kind == EXTERAGRAM ? "−2:12" : "3:00", 112, 151, 6, muted, false, 20);

            // The miniatures mirror the actual native control arrangement:
            // materialless uses neutral skips and a broad pause pill;
            // exteraGram uses cover-tinted skips and a taller central square.
            boolean ex = kind == EXTERAGRAM;
            if (kind != CLASSIC) {
                roundButton(canvas, 37, 166, 12, ex ? ExpressiveStyle.mix(panel, accent, .45f) : pill);
                roundButton(canvas, 107, 166, 12, ex ? ExpressiveStyle.mix(panel, accent, .45f) : pill);
                if (ex) box(canvas, 55, 152.5f, 89, 180, 9, accent);
                else box(canvas, 53, 153, 91, 179, 10, accent);
            }
            skip(canvas, 37, 166, false, ink);
            skip(canvas, 107, 166, true, ink);
            int playInk = kind == CLASSIC ? ink : accentInk;
            box(canvas, 67, 159.5f, 70, 172.5f, 1.4f, playInk);
            box(canvas, 74, 159.5f, 77, 172.5f, 1.4f, playInk);
            glyph(canvas, "↝", 13, 169, 10, muted, true);
            glyph(canvas, "↻", 126, 169, 10, muted, true);

            if (kind == EXTERAGRAM) {
                box(canvas, 9, 185, 48, 201, 6, pill);
                box(canvas, 52, 185, 92, 201, 6, pill);
                box(canvas, 96, 185, 135, 201, 6, pill);
                center(canvas, "1×", 28.5f, 196, 7, ink, true, 34);
                center(canvas, getString(R.string.OBPlayerSampleLyrics), 72, 196, 7, ink, true, 35);
                center(canvas, getString(R.string.OBPlayerSampleNext), 115.5f, 196, 7, ink, true, 34);
            } else {
                box(canvas, 11, 187, 39, 200, 8, pill);
                box(canvas, 96, 187, 132, 200, 8, pill);
                center(canvas, "1×", 25, 196, 7, ink, true, 25);
                center(canvas, "❞   ≡", 114, 196, 7.5f, ink, true, 32);
            }
            canvas.restore();
        }

        private void cover(Canvas c) {
            c.save();
            path.rewind();
            path.addRoundRect(22, 24, 122, 114, 12, 12, Path.Direction.CW);
            c.clipPath(path);
            p.setShader(coverGradient);
            c.drawRect(22, 24, 122, 114, p);
            p.setShader(null);
            p.setColor(colors.pastel(35));
            c.drawCircle(95, 48, 17, p);
            p.setColor(ExpressiveStyle.mix(colors.accent(120), colors.text, .16f));
            path.rewind();
            path.moveTo(20, 90); path.cubicTo(44, 58, 68, 109, 124, 66);
            path.lineTo(124, 114); path.lineTo(20, 114); path.close();
            c.drawPath(path, p);
            p.setColor(ExpressiveStyle.mix(colors.accent(32), colors.canvas, .28f));
            path.rewind();
            path.moveTo(20, 101); path.cubicTo(49, 80, 87, 124, 124, 92);
            path.lineTo(124, 115); path.lineTo(20, 115); path.close();
            c.drawPath(path, p);
            c.restore();
            // The original illustration is intentionally silent and abstract.
        }

        private void seek(Canvas c, boolean wavy) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(1.7f);
            p.setColor(muted);
            c.drawLine(13, 143, 131, 143, p);
            p.setColor(accent);
            p.setStrokeWidth(2.2f);
            path.rewind();
            path.moveTo(13, 143);
            if (wavy) {
                for (int i = 0; i < 4; i++) {
                    float x = 13 + 12 * i;
                    path.cubicTo(x + 3, 140, x + 3, 140, x + 6, 143);
                    path.cubicTo(x + 9, 146, x + 9, 146, x + 12, 143);
                }
            } else path.lineTo(61, 143);
            c.drawPath(path, p);
            c.drawLine(62, 139.5f, 62, 146.5f, p);
            p.setStyle(Paint.Style.FILL);
        }

        private void heart(Canvas c, float x, float y, int color) {
            p.setColor(color);
            path.rewind();
            path.moveTo(x, y + 3.8f);
            path.cubicTo(x - 9, y - 2, x - 3.5f, y - 7, x, y - 3.4f);
            path.cubicTo(x + 3.5f, y - 7, x + 9, y - 2, x, y + 3.8f);
            path.close();
            c.drawPath(path, p);
        }

        private void skip(Canvas c, float x, float y, boolean forward, int color) {
            p.setColor(color);
            float d = forward ? 1 : -1;
            path.rewind();
            path.moveTo(x - 3 * d, y - 4.5f);
            path.lineTo(x + 3 * d, y);
            path.lineTo(x - 3 * d, y + 4.5f);
            path.close();
            c.drawPath(path, p);
            c.drawRoundRect(x + 3.5f * d - .8f, y - 4.5f, x + 3.5f * d + .8f, y + 4.5f, .8f, .8f, p);
        }

        private void box(Canvas c, float l, float t, float r, float b, float rad, int color) {
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
            c.drawRoundRect(l, t, r, b, rad, rad, p);
        }

        private void roundButton(Canvas c, float x, float y, float radius, int color) {
            p.setColor(color);
            c.drawCircle(x, y, radius, p);
        }

        private void glyph(Canvas c, String text, float x, float y, float size, int color, boolean bold) {
            glyph(c, text, x, y, size, color, bold, W - x);
        }

        private void glyph(Canvas c, String text, float x, float y, float size, int color, boolean bold, float maxWidth) {
            p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            p.setColor(color);
            p.setTextSize(size);
            p.setTextAlign(Paint.Align.LEFT);
            c.drawText(ellipsize(text, maxWidth), x, y, p);
        }

        private void center(Canvas c, String text, float x, float y, float size, int color, boolean bold, float maxWidth) {
            p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            p.setColor(color);
            p.setTextSize(size);
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText(ellipsize(text, maxWidth), x, y, p);
            p.setTextAlign(Paint.Align.LEFT);
        }

        private String ellipsize(String text, float maxWidth) {
            if (p.measureText(text) <= maxWidth) return text;
            int end = text.length();
            while (end > 0 && p.measureText(text.substring(0, end) + "…") > maxWidth) end--;
            return text.substring(0, end) + "…";
        }
    }
}
