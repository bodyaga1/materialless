package app.exteraless.appearance;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.ui.ActionBar.Theme;

/**
 * Карточки чатов в стиле Expressive: каждая строка — отдельная скруглённая плитка.
 * У первой плитки группы скруглён верх сильно, у последней — низ, у остальных углы маленькие.
 * Отступы по бокам и между плитками задаются через margin у LayoutParams ячейки,
 * поэтому работает в любом RecyclerView без правок самого списка.
 */
public final class ChatCardStyle {

    private static final String PREF_KEY = "exteraless_chat_cards";

    private static final float BIG_RADIUS_DP = 28f;
    private static final float SMALL_RADIUS_DP = 10f;
    private static final float GAP_DP = 1.5f;

    public static final String DENSITY_PREF_KEY = "materialless_chat_card_density";
    public static final String RADIUS_PREF_KEY = "materialless_chat_card_radius";
    public static final int DENSITY_COMPACT = 0, DENSITY_STANDARD = 1, DENSITY_SPACIOUS = 2;
    public static final int RADIUS_SUBTLE = 0, RADIUS_STANDARD = 1, RADIUS_ROUND = 2;

    /** Draft values for a real list preview. They never alter global preferences. */
    public record Options(boolean enabled, int backdrop, int density, int radius) {
        public Options {
            backdrop = Math.max(BACKDROP_THEME, Math.min(BACKDROP_CONTRAST, backdrop));
            density = validPreset(density, DENSITY_STANDARD);
            radius = validPreset(radius, RADIUS_STANDARD);
        }
    }

    private static int validPreset(int value, int fallback) {
        return value >= 0 && value <= 2 ? value : fallback;
    }

    /** Density is list spacing rather than shrinking native avatars or touch targets. */
    public static float gapDp(int density) {
        switch (density) {
            case DENSITY_COMPACT: return .5f;
            case DENSITY_SPACIOUS: return 5.5f;
            default: return GAP_DP;
        }
    }

    public static float outerRadiusDp(int preset) {
        switch (preset) {
            case RADIUS_SUBTLE: return 16f;
            case RADIUS_ROUND: return 36f;
            default: return BIG_RADIUS_DP;
        }
    }

    public static float innerRadiusDp(int preset) {
        switch (preset) {
            case RADIUS_SUBTLE: return 5f;
            case RADIUS_ROUND: return 16f;
            default: return SMALL_RADIUS_DP;
        }
    }

    public static final int BACKDROP_THEME = 0;
    public static final int BACKDROP_NEUTRAL = 1;
    public static final int BACKDROP_TONAL = 2;
    public static final int BACKDROP_CONTRAST = 3;
    private static final String BACKDROP_PREF_KEY = "materialless_chat_backdrop";

    private static Boolean enabled;
    private static int backdropPreset = -1;

    private static final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path path = new Path();
    private static final float[] radii = new float[8];

    private ChatCardStyle() {}

    public static boolean enabled() {
        if (!app.exteraless.features.BuiltInFeatures.redesignsEnabled()) return false;
        if (enabled == null) {
            enabled = MessagesController.getGlobalMainSettings().getBoolean(PREF_KEY, true);
        }
        return enabled;
    }

    private static boolean storedEnabled() {
        // Unlike enabled(), the editor may inspect its dormant saved choice.
        return MessagesController.getGlobalMainSettings().getBoolean(PREF_KEY, true);
    }

    private static int readPreset(String key, int fallback) {
        try {
            return validPreset(MessagesController.getGlobalMainSettings().getInt(key, fallback), fallback);
        } catch (ClassCastException malformed) {
            return fallback;
        }
    }

    public static int getDensityPreset() {
        return readPreset(DENSITY_PREF_KEY, DENSITY_STANDARD);
    }
    public static int getRadiusPreset() {
        return readPreset(RADIUS_PREF_KEY, RADIUS_STANDARD);
    }

    public static Options options() {
        return new Options(storedEnabled(), getBackdropPreset(), getDensityPreset(), getRadiusPreset());
    }

    /** Commit the entire staged editor in one preference transaction. Cancel never calls this. */
    public static void applyOptions(Options options) {
        MessagesController.getGlobalMainSettings().edit()
                .putBoolean(PREF_KEY, options.enabled())
                .putInt(BACKDROP_PREF_KEY, options.backdrop())
                .putInt(DENSITY_PREF_KEY, options.density())
                .putInt(RADIUS_PREF_KEY, options.radius()).apply();
        enabled = options.enabled();
        backdropPreset = options.backdrop();
    }

    public static void setEnabled(boolean value) {
        enabled = value;
        MessagesController.getGlobalMainSettings().edit().putBoolean(PREF_KEY, value).apply();
    }

    /** Checked write; a failed disk commit may still update the in-memory preference. */
    public static boolean setEnabledChecked(boolean value) {
        SharedPreferences preferences;
        try {
            preferences = MessagesController.getGlobalMainSettings();
        } catch (RuntimeException error) {
            FileLog.e(error);
            return false;
        }
        boolean committed = false;
        try {
            committed = preferences.edit().putBoolean(PREF_KEY, value).commit();
        } catch (RuntimeException error) {
            FileLog.e(error);
        }
        try {
            boolean observed = preferences.getBoolean(PREF_KEY, true);
            enabled = observed;
            return committed && preferences.contains(PREF_KEY) && observed == value;
        } catch (RuntimeException error) {
            // Keep the last known cache if even the memory read fails.
            FileLog.e(error);
            return false;
        }
    }

    public static int getBackdropPreset() {
        if (backdropPreset < 0) {
            int value = MessagesController.getGlobalMainSettings().getInt(BACKDROP_PREF_KEY, BACKDROP_THEME);
            backdropPreset = Math.max(BACKDROP_THEME, Math.min(BACKDROP_CONTRAST, value));
        }
        return backdropPreset;
    }

    public static void setBackdropPreset(int preset) {
        if (preset < BACKDROP_THEME || preset > BACKDROP_CONTRAST || preset == getBackdropPreset()) return;
        backdropPreset = preset;
        MessagesController.getGlobalMainSettings().edit().putInt(BACKDROP_PREF_KEY, preset).apply();
    }

    public static boolean hasCustomBackdrop() {
        return enabled() && getBackdropPreset() != BACKDROP_THEME;
    }

    public static int backdropColor(Theme.ResourcesProvider provider) {
        return backdropColor(provider, hasCustomBackdrop() ? getBackdropPreset() : BACKDROP_THEME);
    }

    /** Preview a preset without changing the saved setting. */
    public static int backdropColor(Theme.ResourcesProvider provider, int preset) {
        final int background = Theme.getColor(Theme.key_windowBackgroundWhite, provider);
        final boolean dark = ColorUtils.calculateLuminance(background) < .5;
        final int neutral = dark ? android.graphics.Color.BLACK : android.graphics.Color.WHITE;
        switch (preset) {
            case BACKDROP_NEUTRAL:
                return ColorUtils.blendARGB(background, neutral, .24f);
            case BACKDROP_TONAL:
                final app.exteraless.player.PlayerColors colors = app.exteraless.player.PlayerColors.fromTheme(provider);
                // Leave at least half the luminance gap between the base and the cards.
                final int tinted = ColorUtils.blendARGB(background, colors.primaryContainer, .07f);
                final double baseLightness = ColorUtils.calculateLuminance(background);
                final double tintLightness = ColorUtils.calculateLuminance(tinted);
                final double midpoint = (baseLightness + ColorUtils.calculateLuminance(cardColor(provider, preset))) * .5;
                return (dark ? tintLightness <= midpoint : tintLightness >= midpoint) ? tinted : background;
            case BACKDROP_CONTRAST:
                return ColorUtils.blendARGB(background, neutral, .55f);
            default:
                return background;
        }
    }

    /** The same row spacing for real RecyclerView cells and staged native previews. */
    public static void applyMargins(View view) {
        applyMargins(view, enabled(), getDensityPreset());
    }

    public static void applyMargins(View view, boolean cards, int density) {
        final ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            final int side = cards ? ChatHeaderUiHelper.getInputEdgeMargin() : 0;
            final int gap = cards ? Math.max(1, AndroidUtilities.dp(gapDp(density))) : 0;
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) lp;
            if (margins.leftMargin != side || margins.rightMargin != side
                    || margins.topMargin != gap || margins.bottomMargin != gap) {
                margins.setMargins(side, gap, side, gap);
                view.setLayoutParams(margins);
            }
        }
    }

    /** Цвет плитки: фон списка, чуть сдвинутый к цвету текста (светлее на тёмной теме, темнее на светлой). */
    public static int cardColor(Theme.ResourcesProvider resourcesProvider) {
        return cardColor(resourcesProvider, getBackdropPreset());
    }

    public static int cardColor(Theme.ResourcesProvider resourcesProvider, int preset) {
        final int bg = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
        final int fg = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
        return cardColorFromResolvedColors(bg, fg, preset);
    }

    private static int cardColorFromResolvedColors(int bg, int fg, int preset) {
        float separation = preset == BACKDROP_CONTRAST ? .17f : preset == BACKDROP_THEME ? .07f : .11f;
        return ColorUtils.blendARGB(bg, fg, separation);
    }

    /** Tonal pinned surface, constrained by the real theme's text contrast. */
    public static int pinnedCardColor(Theme.ResourcesProvider provider) {
        return pinnedCardColor(provider, getBackdropPreset());
    }

    public static int pinnedCardColor(Theme.ResourcesProvider provider, int preset) {
        final int base = cardColor(provider, preset);
        final int accent = Theme.getColor(Theme.key_chats_unreadCounter, provider);
        final int toned = contrastSafeTone(base, accent, provider, PINNED_TONE_STRENGTHS);
        if (toned != base) return toned;
        // A theme may use the same accent for small text; choose a lighter/darker neutral
        // tint of that hue when blending the full accent would reduce its existing contrast.
        final int background = Theme.getColor(Theme.key_windowBackgroundWhite, provider);
        return contrastSafeTone(base, ColorUtils.blendARGB(background, accent, .08f), provider,
                PINNED_FALLBACK_STRENGTHS);
    }

    private static final float[] PINNED_TONE_STRENGTHS = {.28f, .20f, .12f, .06f};
    private static final float[] PINNED_FALLBACK_STRENGTHS = {1f, .5f, .25f};
    private static final float[] PINNED_SELECTION_STRENGTHS = {.13f, .08f, .04f};

    private static final ThreadLocal<ToneCache> TONE_CACHE = new ThreadLocal<>();

    /** Key by resolved colors rather than providers: themes can animate in place. */
    private static final class ToneCache {
        private final Entry[] entries = new Entry[8];
        private int next;

        private static final class Entry {
            int base, target, name, preview, date, sender, typing, unreadDate, secret, result;
            float[] strengths;

            boolean matches(int base, int target, float[] strengths, int name, int preview, int date,
                            int sender, int typing, int unreadDate, int secret) {
                return this.base == base && this.target == target && this.strengths == strengths
                        && this.name == name && this.preview == preview && this.date == date
                        && this.sender == sender && this.typing == typing && this.unreadDate == unreadDate
                        && this.secret == secret;
            }
        }

        Entry find(int base, int target, float[] strengths, int name, int preview, int date,
                   int sender, int typing, int unreadDate, int secret) {
            for (Entry entry : entries) {
                if (entry != null && entry.matches(base, target, strengths, name, preview, date,
                        sender, typing, unreadDate, secret)) return entry;
            }
            return null;
        }

        void store(int base, int target, float[] strengths, int name, int preview, int date,
                   int sender, int typing, int unreadDate, int secret, int result) {
            Entry entry = entries[next];
            if (entry == null) entries[next] = entry = new Entry();
            entry.base = base;
            entry.target = target;
            entry.strengths = strengths;
            entry.name = name;
            entry.preview = preview;
            entry.date = date;
            entry.sender = sender;
            entry.typing = typing;
            entry.unreadDate = unreadDate;
            entry.secret = secret;
            entry.result = result;
            next = (next + 1) % entries.length;
        }
    }

    public static int pinnedSelectionColor(int base, Theme.ResourcesProvider provider) {
        return contrastSafeTone(base, Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, provider),
                provider, PINNED_SELECTION_STRENGTHS);
    }

    private static int contrastSafeTone(int base, int target, Theme.ResourcesProvider provider, float[] strengths) {
        final int name = Theme.getColor(Theme.key_chats_name, provider);
        final int preview = Theme.getColor(Theme.key_chats_message, provider);
        final int date = Theme.getColor(Theme.key_chats_date, provider);
        final int sender = Theme.getColor(Theme.key_chats_nameMessage_threeLines, provider);
        final int typing = Theme.getColor(Theme.key_chats_actionMessage, provider);
        final int unreadDate = Theme.getColor(Theme.key_telegram_color_text, provider);
        final int secret = Theme.getColor(Theme.key_chats_secretName, provider);
        ToneCache cache = TONE_CACHE.get();
        if (cache == null) TONE_CACHE.set(cache = new ToneCache());
        final ToneCache.Entry cached = cache.find(base, target, strengths, name, preview, date, sender, typing, unreadDate, secret);
        if (cached != null) return cached.result;
        int result = base;
        for (float amount : strengths) {
            final int tone = ColorUtils.blendARGB(base, target, amount);
            if (preservesContrast(name, base, tone) && preservesContrast(preview, base, tone)
                    && preservesContrast(date, base, tone) && preservesContrast(sender, base, tone)
                    && preservesContrast(typing, base, tone) && preservesContrast(unreadDate, base, tone)
                    && preservesContrast(secret, base, tone)) {
                result = tone;
                break;
            }
        }
        cache.store(base, target, strengths, name, preview, date, sender, typing, unreadDate, secret, result);
        return result;
    }

    private static boolean preservesContrast(int foreground, int oldSurface, int newSurface) {
        return ColorUtils.calculateContrast(foreground, ColorUtils.setAlphaComponent(newSurface, 255))
                >= Math.min(4.5, ColorUtils.calculateContrast(foreground, ColorUtils.setAlphaComponent(oldSurface, 255)));
    }

    /** In a custom theme, the accent/ink pair may not be readable; retain the tone with readable ink. */
    public static int pinnedBadgeInk(int fill, Theme.ResourcesProvider provider) {
        final int ink = Theme.getColor(Theme.key_chats_unreadCounterText, provider);
        final int opaqueFill = ColorUtils.setAlphaComponent(fill, 255);
        if (ColorUtils.calculateContrast(ink, opaqueFill) >= 4.5) return ink;
        return ColorUtils.calculateContrast(android.graphics.Color.BLACK, opaqueFill) >= 4.5
                ? android.graphics.Color.BLACK : android.graphics.Color.WHITE;
    }

    /** The center follows the outside bottom of the avatar, away from presence and selection badges. */
    public static float pinnedBadgeCenterX(float left, float right, float inset, boolean rtl,
                                          boolean physicalRightOccupied, boolean physicalLeftOccupied) {
        return rtl && (!physicalRightOccupied || physicalLeftOccupied) ? right - inset : left + inset;
    }

    public static float pinnedBadgeCenterY(float top, float bottom, float inset, boolean rtl,
                                          boolean physicalRightOccupied, boolean physicalLeftOccupied) {
        return rtl && physicalRightOccupied && physicalLeftOccupied ? top + inset : bottom - inset;
    }

    public static void drawCard(Canvas canvas, RectF rect, boolean first, boolean last, Theme.ResourcesProvider resourcesProvider) {
        drawCard(canvas, rect, first, last, cardColor(resourcesProvider));
    }

    public static void drawCard(Canvas canvas, RectF rect, boolean first, boolean last, int color) {
        drawCard(canvas, rect, first ? 1f : 0f, last ? 1f : 0f, color);
    }

    public static void drawCard(Canvas canvas, RectF rect, float first, float last, int color) {
        drawCard(canvas, rect, first, last, color, 0f);
    }

    public static void drawCard(Canvas canvas, RectF rect, float first, float last, int color,
                                float selection) {
        drawCard(canvas, rect, first, last, color, selection, path);
    }

    /** Retain the exact rendered outline when a dialog's parent also draws its touch ripple. */
    public static void drawCard(Canvas canvas, RectF rect, float first, float last, int color,
                                float selection, Path outline) {
        drawCard(canvas, rect, first, last, color, selection, outline, getRadiusPreset());
    }

    public static void drawCard(Canvas canvas, RectF rect, float first, float last, int color,
                                float selection, Path outline, int radiusPreset) {
        final float target = Math.max(0, Math.min(rect.width(), rect.height()) / 2f);
        final float big = AndroidUtilities.dp(outerRadiusDp(radiusPreset));
        final float small = AndroidUtilities.dp(innerRadiusDp(radiusPreset));
        final float top = small + (big - small) * first;
        final float bottom = small + (big - small) * last;
        for (int corner = 0; corner < 4; corner++) {
            float base = corner < 2 ? top : bottom;
            float radius = AndroidUtilities.lerp(base, target, selection);
            radii[corner * 2] = radii[corner * 2 + 1] = radius;
        }
        outline.reset();
        outline.addRoundRect(rect, radii, Path.Direction.CW);
        paint.setColor(color);
        canvas.drawPath(outline, paint);
    }

    /** Returns the fill (high 32 bits) and ink (low 32 bits) from the same live palette. */
    public static long counterColors(boolean muted, Theme.ResourcesProvider resourcesProvider) {
        return counterColors(muted, resourcesProvider, muted ? getBackdropPreset() : BACKDROP_THEME);
    }

    public static long counterColors(boolean muted, Theme.ResourcesProvider resourcesProvider, int preset) {
        final int fill, ink;
        if (muted) {
            final int bg = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
            final int fg = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
            final int card = cardColorFromResolvedColors(bg, fg, preset);
            fill = ColorUtils.blendARGB(card, fg, 0.16f);
            ink = ColorUtils.blendARGB(card, fg, 0.8f);
        } else {
            fill = Theme.getColor(Theme.key_chats_unreadCounter, resourcesProvider);
            ink = Theme.getColor(Theme.key_chats_unreadCounterText, resourcesProvider);
        }
        return ((long) fill << 32) | (ink & 0xffffffffL);
    }

    /** Заливка таблетки счётчика: у чата без звука тусклая, у чата со звуком яркая (акцентная). */
    public static int counterFill(boolean muted, Theme.ResourcesProvider resourcesProvider) {
        if (muted) {
            final int fg = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
            return ColorUtils.blendARGB(cardColor(resourcesProvider), fg, 0.16f);
        }
        return Theme.getColor(Theme.key_chats_unreadCounter, resourcesProvider);
    }

    public static int counterText(boolean muted, Theme.ResourcesProvider resourcesProvider) {
        if (muted) {
            final int fg = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
            return ColorUtils.blendARGB(cardColor(resourcesProvider), fg, 0.8f);
        }
        return Theme.getColor(Theme.key_chats_unreadCounterText, resourcesProvider);
    }
}
