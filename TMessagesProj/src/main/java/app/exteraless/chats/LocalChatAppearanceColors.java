package app.exteraless.chats;

import android.graphics.Color;

import androidx.core.graphics.ColorUtils;

import org.telegram.ui.ActionBar.Theme;

import java.util.function.IntUnaryOperator;

/** Tint existing local theme colors without replacing server themes, wallpapers or message colors. */
public final class LocalChatAppearanceColors {
    private LocalChatAppearanceColors() {}

    public static int resolve(LocalChatAppearance style, int key, IntUnaryOperator base, boolean compact) {
        final int original = base.applyAsInt(key), seed = style.paletteSeed();
        if (seed == 0) return original;
        // A selected local palette makes outgoing bubbles solid. It cannot change a Telegram
        // theme or its wallpaper, and disabling the preference restores the original gradient.
        if (!compact && (key == Theme.key_chat_outBubbleGradient1 || key == Theme.key_chat_outBubbleGradient2
                || key == Theme.key_chat_outBubbleGradient3 || key == Theme.key_chat_outBubbleGradientAnimated)) return 0;
        if (!compact && (key == Theme.key_chat_inBubble || key == Theme.key_chat_inBubbleSelected)) {
            return tintReadable(original, seed, .20f, base.applyAsInt(Theme.key_chat_messageTextIn),
                    base.applyAsInt(Theme.key_chat_messageLinkIn), base.applyAsInt(Theme.key_chat_inTimeText));
        }
        if (!compact && (key == Theme.key_chat_outBubble || key == Theme.key_chat_outBubbleSelected)) {
            return tintReadable(original, seed, .57f, base.applyAsInt(Theme.key_chat_messageTextOut),
                    base.applyAsInt(Theme.key_chat_messageLinkOut), base.applyAsInt(Theme.key_chat_outTimeText));
        }
        // Compact chat content keeps its established (including mandatory bot) bubble/text
        // scheme; the local palette still colors the header and send/record surfaces.
        if (key == Theme.key_chat_messagePanelBackground) {
            return tintReadable(original, seed, .18f, base.applyAsInt(Theme.key_chat_messagePanelText),
                    base.applyAsInt(Theme.key_chat_messagePanelIcons), base.applyAsInt(Theme.key_chat_messagePanelIcons));
        }
        if (key == Theme.key_actionBarDefault) {
            return tintReadable(original, seed, .15f, base.applyAsInt(Theme.key_actionBarDefaultTitle),
                    base.applyAsInt(Theme.key_actionBarDefaultIcon), base.applyAsInt(Theme.key_actionBarDefaultSubtitle));
        }
        if (key == Theme.key_chat_messagePanelSend) {
            // The classic send icon is white. Material's input plate derives its on-accent
            // color itself, but keep this tint legible for both routes.
            int mixed = ColorUtils.blendARGB(original | 0xff000000, seed, .82f);
            int panel = base.applyAsInt(Theme.key_chat_messagePanelBackground) | 0xff000000;
            if (ColorUtils.calculateContrast(Color.WHITE, mixed) < 3.0
                    || ColorUtils.calculateContrast(mixed, panel) < 3.0) {
                for (int step = 1; step <= 20; step++) {
                    int candidate = ColorUtils.blendARGB(mixed, original | 0xff000000, step / 20f);
                    if (ColorUtils.calculateContrast(Color.WHITE, candidate) >= 3.0
                            && ColorUtils.calculateContrast(candidate, panel) >= 3.0) {
                        mixed = candidate;
                        break;
                    }
                    if (step == 20) mixed = original | 0xff000000;
                }
            }
            return mixed;
        }
        return original;
    }

    private static int tintReadable(int original, int seed, float amount, int text, int link, int detail) {
        int base = original | 0xff000000;
        // Never reduce the original contrast of small text below 4.5:1 or the
        // existing link/detail contrast below 3:1. Keep the original alpha.
        double textMin = Math.min(4.5, contrast(text, base));
        double linkMin = Math.min(3.0, contrast(link, base));
        double detailMin = Math.min(3.0, contrast(detail, base));
        for (int step = 0; step < 12; step++) {
            int candidate = ColorUtils.blendARGB(base, seed, amount * (12 - step) / 12f);
            if (contrast(text, candidate) >= textMin && contrast(link, candidate) >= linkMin
                    && contrast(detail, candidate) >= detailMin) {
                return ColorUtils.setAlphaComponent(candidate, Color.alpha(original));
            }
        }
        return original;
    }

    private static double contrast(int foreground, int background) {
        return ColorUtils.calculateContrast(ColorUtils.compositeColors(foreground, background), background);
    }
}
