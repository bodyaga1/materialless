/*
 * Inspired by exteraGram's InlineHighlights.kt and highlight UI (13.5.0, 216aa7de).
 * Copyright @exteraGram, 2022-2026; GPL v3 or later and additional terms in
 * ADDITIONAL_TERMS.exteragram.md. https://github.com/exteraSquad/exteraGram
 */
package app.exteraless.math;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.CharacterStyle;
import android.text.style.ClickableSpan;
import android.text.style.ReplacementSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.PopupWindow;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.TextStyleSpan;
import org.telegram.ui.Components.URLSpanMono;
import org.telegram.utils.code.highlight.CodeHighlighting;

import java.lang.ref.WeakReference;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.WeakHashMap;

import app.exteraless.chats.ChatsConfig;
import app.exteraless.pillstack.ExchangeRates;

public final class MessageInlineHighlights {
    private static final CharacterStyle[] NO_LINKS = new CharacterStyle[0];
    private static final WeakHashMap<Layout, List<Chip>> CHIPS = new WeakHashMap<>();
    private static final Paint PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static Hint currentHint;

    private MessageInlineHighlights() {}

    public static boolean enabled() {
        ChatsConfig.ensureLoaded();
        return ChatsConfig.inlineMathResult.Bool() && ChatsConfig.inlineMathHighlights.Bool();
    }

    private static InlineOptions options(int account) {
        Locale locale = LocaleController.getInstance().getCurrentLocale();
        return InlineResults.highlightOptions(account, DecimalFormatSymbols.getInstance(locale == null ? Locale.US : locale).getDecimalSeparator());
    }

    /** Invalidate cached Telegram text and caption layouts when the highlight policy changes. */
    public static String revision(int account) {
        if (!enabled()) return "";
        InlineOptions options = options(account);
        return (options.units ? "1" : "0") + (options.imperial ? "1" : "0") + ":" + options.localCurrency +
                ":" + (options.localZone == null ? "" : options.localZone.getId());
    }

    public static final class ConversionSpan extends ClickableSpan {
        final MessageConversions.Highlight highlight;

        ConversionSpan(MessageConversions.Highlight highlight) { this.highlight = highlight; }

        @Override public void updateDrawState(TextPaint paint) {}
        /** Clicks are handled only by ChatMessageCell, with explicit account/header guards. */
        @Override public void onClick(View widget) {}
    }

    public static CharSequence strip(CharSequence text) {
        if (!(text instanceof Spanned)) return text;
        Spanned old = (Spanned) text;
        ConversionSpan[] spans = old.getSpans(0, old.length(), ConversionSpan.class);
        if (spans.length == 0) return text;
        SpannableStringBuilder copy = new SpannableStringBuilder(text);
        for (ConversionSpan span : spans) copy.removeSpan(span);
        return copy;
    }

    /** Call AFTER all normal Telegram entities / login-code spoilers / timestamps have been added. */
    public static CharSequence decorate(CharSequence text, int account) {
        text = strip(text);
        if (!enabled() || text == null) return text;
        InlineOptions options = options(account);
        SpannableStringBuilder copy = null;
        for (MessageConversions.Highlight highlight : MessageConversions.find(text, options)) {
            if (text instanceof Spanned && hasConflict((Spanned) text, highlight.start, highlight.end)) continue;
            if (copy == null) copy = new SpannableStringBuilder(text);
            copy.setSpan(new ConversionSpan(highlight), highlight.start, highlight.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return copy == null ? text : copy;
    }

    private static boolean hasConflict(Spanned text, int start, int end) {
        for (Object span : text.getSpans(start, end, Object.class)) {
            if (text.getSpanStart(span) >= end || text.getSpanEnd(span) <= start) continue;
            if (span instanceof ClickableSpan || span instanceof URLSpanMono || span instanceof ReplacementSpan ||
                    span instanceof CodeHighlighting.Span) return true;
            if (span instanceof TextStyleSpan) {
                TextStyleSpan style = (TextStyleSpan) span;
                if (style.isMono() || style.isSpoiler()) return true;
            }
        }
        return false;
    }

    private static boolean active(ConversionSpan span) {
        return enabled() && (span.highlight.isCurrency() ? ChatsConfig.inlineMathCurrency.Bool() :
                span.highlight.isTime() ? ChatsConfig.inlineMathTimeZones.Bool() : ChatsConfig.inlineMathUnits.Bool());
    }

    private static final class Chip {
        final ConversionSpan span;
        final List<RectF> rects;
        Chip(ConversionSpan span, List<RectF> rects) { this.span = span; this.rects = rects; }
    }

    private static final class SelectionRects extends Path {
        final List<RectF> rects = new ArrayList<>();
        @Override public void addRect(float left, float top, float right, float bottom, Direction dir) {
            if (right > left && bottom > top) rects.add(new RectF(left, top, right, bottom));
        }
    }

    private static List<Chip> chips(Layout layout) {
        List<Chip> list = CHIPS.get(layout);
        if (list != null) return list;
        if (!(layout.getText() instanceof Spanned)) return Collections.emptyList();
        Spanned text = (Spanned) layout.getText();
        ConversionSpan[] spans = text.getSpans(0, text.length(), ConversionSpan.class);
        list = spans.length == 0 ? Collections.emptyList() : new ArrayList<>(spans.length);
        for (ConversionSpan span : spans) {
            int start = text.getSpanStart(span), end = text.getSpanEnd(span);
            if (start < 0 || end <= start) continue;
            SelectionRects rects = new SelectionRects();
            // Android's native selection geometry is bidi-aware and keeps disjoint runs separate.
            for (int line = layout.getLineForOffset(start); line < layout.getLineCount(); line++) {
                int from = Math.max(start, layout.getLineStart(line)), to = Math.min(end, layout.getLineEnd(line));
                if (from >= end) break;
                while (to > from && Character.isWhitespace(text.charAt(to - 1))) to--;
                if (to > from) layout.getSelectionPath(from, to, rects);
            }
            list.add(new Chip(span, rects.rects));
        }
        CHIPS.put(layout, list);
        return list;
    }

    public static void draw(Canvas canvas, Layout layout, int accent, float alpha) {
        if (layout == null || !enabled() || alpha <= 0f) return;
        PAINT.setColor(Theme.multAlpha(accent, .16f * Math.min(1f, alpha)));
        float gap = AndroidUtilities.dpf2(1f);
        for (Chip chip : chips(layout)) {
            if (!active(chip.span)) continue;
            for (RectF rect : chip.rects) {
                float radius = Math.min(AndroidUtilities.dpf2(6f), (rect.height() - 2 * gap) / 2);
                if (radius > 0) {
                    canvas.drawRoundRect(rect.left, rect.top + gap, rect.right, rect.bottom - gap, radius, radius, PAINT);
                }
            }
        }
    }

    /** Native links always win; exact geometry also protects a neighbouring URL at a boundary. */
    public static CharacterStyle[] linksAt(Spanned text, int offset, Layout layout, float x, float y) {
        ClickableSpan[] links = text.getSpans(offset, offset, ClickableSpan.class);
        for (ClickableSpan link : links) {
            if (!(link instanceof ConversionSpan)) return new CharacterStyle[]{link};
        }
        if (layout != null && enabled()) for (ClickableSpan link : links) {
            ConversionSpan span = (ConversionSpan) link;
            if (!active(span)) continue;
            for (Chip chip : chips(layout)) {
                if (chip.span != span) continue;
                for (RectF rect : chip.rects) if (rect.contains(x, y)) return new CharacterStyle[]{span};
            }
        }
        return NO_LINKS;
    }

    /** A price tap may refresh generic USD-based rates; no message, sender or query is sent. */
    public static void show(ChatMessageCell cell, MessageObject message, CharacterStyle style, float x, float y) {
        if (!(style instanceof ConversionSpan) || message == null || cell.getMessageObject() == null ||
                !cell.isAttachedToWindow() || !active((ConversionSpan) style)) return;
        final ConversionSpan span = (ConversionSpan) style;
        final int account = message.currentAccount;
        UserConfig.AccountSession session = UserConfig.getInstance(account).getAccountSession();
        if (!UserConfig.getInstance(account).matchesAccountSession(session)) return;
        if (currentHint != null) currentHint.dismiss();
        String converted = MessageConversions.convert(span.highlight, options(account), !LocaleController.is24HourFormat);
        final boolean refresh = span.highlight.isCurrency() && !DialogObject.isEncryptedDialog(message.getDialogId());
        String display = converted != null ? converted : LocaleController.getString(refresh ?
                R.string.OEMessageConversionRatesLoading : R.string.OEMessageConversionUnavailable);
        Hint hint = new Hint(cell, message, span, session, x, y);
        if (!hint.open(display)) return;
        if (refresh) {
            WeakReference<Hint> ref = new WeakReference<>(hint);
            ExchangeRates.fetch(ignored -> {
                Hint alive = ref.get();
                if (alive == null || !alive.valid()) return;
                String value = MessageConversions.convert(span.highlight, options(account), !LocaleController.is24HourFormat);
                alive.update(value == null ? LocaleController.getString(R.string.OEMessageConversionUnavailable) : value);
            });
        }
    }

    private static final class Hint implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        final ChatMessageCell cell;
        final MessageObject cellMessage, message;
        final ConversionSpan span;
        final UserConfig.AccountSession session;
        final float x, y;
        final int[] location = new int[2];
        final int[] startLocation = new int[2];
        final Runnable expire = this::dismiss;
        final PopupWindow window;
        final TextView label;

        Hint(ChatMessageCell cell, MessageObject message, ConversionSpan span, UserConfig.AccountSession session, float x, float y) {
            this.cell = cell; this.cellMessage = cell.getMessageObject(); this.message = message;
            this.span = span; this.session = session; this.x = x; this.y = y;
            label = new TextView(cell.getContext());
            label.setTextSize(15);
            label.setGravity(Gravity.CENTER);
            label.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, cell.getResourcesProvider()));
            label.setTypeface(AndroidUtilities.bold());
            label.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(10), AndroidUtilities.dp(16), AndroidUtilities.dp(10));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Theme.getColor(Theme.key_dialogBackground, cell.getResourcesProvider()));
            bg.setCornerRadius(AndroidUtilities.dp(18));
            window = new PopupWindow(label, -2, -2, false);
            window.setBackgroundDrawable(bg);
            window.setTouchable(false);
            window.setOutsideTouchable(false);
            window.setElevation(AndroidUtilities.dp(6));
            window.setOnDismissListener(this::cleanup);
        }

        boolean valid() {
            if (currentHint != this || !window.isShowing() || !cell.isAttachedToWindow() ||
                    !cell.isShown() || cell.getMessageObject() != cellMessage || !active(span) ||
                    !UserConfig.getInstance(message.currentAccount).matchesAccountSession(session)) return false;
            return contains(message.messageText) || contains(message.caption);
        }

        private boolean contains(CharSequence text) {
            return text instanceof Spanned && ((Spanned) text).getSpanStart(span) >= 0;
        }

        boolean open(String value) {
            label.setText(value);
            Rect frame = new Rect();
            cell.getWindowVisibleDisplayFrame(frame);
            if (frame.isEmpty()) return false;
            label.setMaxWidth(Math.max(AndroidUtilities.dp(64), frame.width() - AndroidUtilities.dp(16)));
            label.measure(View.MeasureSpec.makeMeasureSpec(label.getMaxWidth(), View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            cell.getLocationOnScreen(startLocation);
            int px = Math.max(frame.left + AndroidUtilities.dp(4), Math.min(frame.right - AndroidUtilities.dp(4) - label.getMeasuredWidth(),
                    startLocation[0] + Math.round(x) - label.getMeasuredWidth() / 2));
            int py = startLocation[1] + Math.round(y) - label.getMeasuredHeight() - AndroidUtilities.dp(16);
            if (py < frame.top) py = startLocation[1] + Math.round(y) + AndroidUtilities.dp(16);
            py = Math.max(frame.top, Math.min(frame.bottom - label.getMeasuredHeight(), py));
            try {
                window.showAtLocation(cell.getRootView(), Gravity.TOP | Gravity.LEFT, px, py);
            } catch (RuntimeException ignored) {
                return false;
            }
            currentHint = this;
            cell.addOnAttachStateChangeListener(this);
            cell.getViewTreeObserver().addOnPreDrawListener(this);
            cell.postDelayed(expire, 3500);
            return true;
        }

        void update(String value) {
            if (valid()) label.setText(value);
        }

        void dismiss() {
            if (window.isShowing()) window.dismiss();
            else cleanup();
        }

        private void cleanup() {
            cell.removeCallbacks(expire);
            cell.removeOnAttachStateChangeListener(this);
            ViewTreeObserver observer = cell.getViewTreeObserver();
            if (observer.isAlive()) observer.removeOnPreDrawListener(this);
            if (currentHint == this) currentHint = null;
        }

        @Override public boolean onPreDraw() {
            cell.getLocationOnScreen(location);
            if (!valid() || startLocation[0] != location[0] || startLocation[1] != location[1]) dismiss();
            return true;
        }

        @Override public void onViewAttachedToWindow(View view) {}
        @Override public void onViewDetachedFromWindow(View view) { dismiss(); }
    }
}
