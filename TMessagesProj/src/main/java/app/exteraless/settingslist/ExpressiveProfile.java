package app.exteraless.settingslist;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static app.exteraless.appearance.FloatingDockConfig.tr;
import static app.exteraless.settingslist.ExpressiveStyle.label;
import static app.exteraless.settingslist.ExpressiveStyle.row;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.ui.Components.ProfileActionsView.*;

import android.content.Context;

import app.exteraless.features.BuiltInFeatures;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import app.exteraless.appearance.MaterialMotion;

import java.util.ArrayList;

/** Presentation only. The profile supplies the live actions and handles each tap. */
public final class ExpressiveProfile {
    public interface Action { void click(int key, View anchor); }

    public final LinearLayout primary;
    public final CoverArt cover;
    public ExpressiveStyle colors;
    private final Action action;
    public static final int KEY_LOCAL_NAME = 30;
    private final boolean group;
    private final boolean channel, topic;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final int CARD_TOP_GAP = 12;
    public static final int CARD_GAP_DP = CARD_TOP_GAP;
    private static final int CENTERED_AVATAR_TOP = CARD_TOP_GAP + 20;
    private static final int CENTERED_AVATAR_SIZE = 120;
    private static final int CENTERED_TITLE_TOP = CENTERED_AVATAR_TOP + CENTERED_AVATAR_SIZE + 14;
    private static final int CENTERED_STATUS_TOP = CENTERED_TITLE_TOP + 28;
    private final Path header = new Path();
    private final Path flower = new Path();
    private final Path sparkle = new Path();
    private final Paint art = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Theme.ResourcesProvider resourcesProvider;
    private int avatarPaletteSeed;
    private int studioStyle;
    private LiveProfileCover liveArt;
    private int heroColor, nativeCoverHero, profileTitleColor;
    private ExpressiveStyle nativeCoverColors;
    private LinearGradient wash;
    private int washWidth, washBase, washInk;
    private boolean washRtl, washPeer;
    private final Rect visibleActions = new Rect();
    private int actions = -1;
    private boolean sound, ongoing;
    private final ArrayList<Integer> tiles = new ArrayList<>();

    public ExpressiveProfile(Context context, Theme.ResourcesProvider provider, boolean group, Action action) {
        this(context, provider, group, false, false, action);
    }

    public ExpressiveProfile(Context context, Theme.ResourcesProvider provider, boolean group, boolean channel, boolean topic, Action action) {
        this.action = action;
        this.group = group;
        this.channel = channel;
        this.topic = topic;
        primary = new LinearLayout(context) {
            @Override
            public boolean dispatchTouchEvent(android.view.MotionEvent event) {
                // The visible portion follows the collapsing card's clip, not its
                // full measured height. Do not start a hidden action behind the header.
                if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                    Rect clip = getClipBounds();
                    if (getAlpha() <= 0f || clip != null && !clip.contains((int) event.getX(), (int) event.getY())) return false;
                }
                return super.dispatchTouchEvent(event);
            }
        };
        primary.setGravity(Gravity.CENTER_VERTICAL);
        primary.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        primary.setPadding(dp(30), dp(8), dp(30), dp(14));
        cover = new CoverArt(context);
        theme(provider);
        sparkle.moveTo(0, -1);
        sparkle.cubicTo(.1f, -.28f, .28f, -.1f, 1, 0);
        sparkle.cubicTo(.28f, .1f, .1f, .28f, 0, 1);
        sparkle.cubicTo(-.1f, .28f, -.28f, .1f, -1, 0);
        sparkle.cubicTo(-.28f, -.1f, -.1f, -.28f, 0, -1);
        sparkle.close();
    }

    public void theme(Theme.ResourcesProvider provider) {
        resourcesProvider = provider;
        int accentSeed = ProfileStudioStyle.accentSeed(studioStyle);
        int actionSeed = effectivePaletteSeed();
        colors = AvatarPalette.style(provider, actionSeed);
        // Avatar-derived colors style actions, but never tint a genuine peer cover.
        nativeCoverColors = accentSeed == actionSeed ? colors : AvatarPalette.style(provider, accentSeed);
        profileTitleColor = Theme.getColor(Theme.key_profile_title, provider);
        heroColor = readableAvatarSurface(colors.hero, actionSeed);
        nativeCoverHero = readableAvatarSurface(nativeCoverColors.hero, accentSeed);
        wash = null;
        cover.invalidate();
        actions = -1;
    }

    private int effectivePaletteSeed() {
        int seed = ProfileStudioStyle.accentSeed(studioStyle);
        return seed == 0 ? avatarPaletteSeed : seed;
    }

    public boolean setStudioStyle(int value) {
        value = ProfileStudioStyle.resolve(value);
        if (studioStyle == value) return false;
        studioStyle = value;
        cover.refreshExtent();
        theme(resourcesProvider);
        return true;
    }

    public boolean setAvatarPaletteSeed(int seed) {
        if (avatarPaletteSeed == seed) return false;
        avatarPaletteSeed = seed;
        theme(resourcesProvider);
        return true;
    }

    public int heroColor() {
        return heroColor;
    }

    private int readableAvatarSurface(int background, int seed) {
        return seed == 0 && ProfileStudioStyle.coverMask(studioStyle) == 1 << ProfileStudioStyle.COVER_DEFAULT
                ? background : AvatarPalette.contrastSurface(background, profileTitleColor);
    }

    public static float nativeProfileGradientRadius() {
        return dp(96) * 2f;
    }

    public static float nativeProfileGradientCenterY(float avatarTop) {
        return avatarTop + nativeProfileGradientRadius() / 2f;
    }

    public static MessagesController.PeerColor userColor(
            int account, TLRPC.User user, Integer override) {
        if (user == null) return null;
        if (override == null) {
            var collectible = MessagesController.PeerColor.fromCollectible(user.emoji_status);
            if (collectible != null) return collectible;
        }
        var palette = MessagesController.getInstance(account).profilePeerColors;
        return palette == null ? null : palette.getColor(override != null ? override
                : UserObject.getProfileColorId(user));
    }

    public static int avatarSize(int width) {
        int preferred = Math.max(dp(72), Math.min(dp(92), width - dp(248)));
        return Math.min(preferred, Math.max(dp(24), width - dp(110)));
    }

    public static int centeredAvatarSize() { return dp(CENTERED_AVATAR_SIZE); }

    public static float centeredPortraitTop(float bar) {
        return bar + dp(CENTERED_AVATAR_TOP);
    }

    public static float centeredTitleTop(float bar) {
        return bar + dp(CENTERED_TITLE_TOP);
    }

    public static float centeredStatusTop(float bar) { return bar + dp(CENTERED_STATUS_TOP); }
    public static int centeredHeaderHeight() { return dp(CENTERED_STATUS_TOP + 18); }

    private static int portraitInset(int width) { return Math.min(dp(32), width / 10); }
    public static int titleStart(int width) { return portraitInset(width) + dp(18) + avatarSize(width); }
    public static int titleWidth(int width) { return Math.max(dp(1), width - titleStart(width) - portraitInset(width)); }

    /** Physical left and right: a drop goes where the finger was, in both LTR and RTL. */
    public static float portraitLeft(int width, float size, int position) {
        if (position == BuiltInFeatures.AVATAR_CENTER) return (width - size) / 2f;
        int inset = portraitInset(width);
        return position == BuiltInFeatures.AVATAR_RIGHT ? width - inset - size : inset;
    }

    public static float portraitTop(int width, float bar, float available, float progress) {
        float end = bar + (dp(144) - avatarSize(width)) / 2f;
        float size = dp(24) + (avatarSize(width) - dp(24)) * progress;
        // The action row scrolls linearly while the portrait eases into the toolbar.
        return Math.min(-dp(29) + (end + dp(29)) * progress, bar + available - size - dp(11));
    }

    /** Keep the text column opposite the portrait, anchored to the compact title on collapse. */
    public static float textLeft(int width, float textWidth, float progress, int position) {
        float centered = (width - textWidth) * .5f;
        if (position == BuiltInFeatures.AVATAR_CENTER || progress == 0f) return centered;
        float edge = position == BuiltInFeatures.AVATAR_RIGHT
                ? Math.min(portraitInset(width), width - titleStart(width) - textWidth) : titleStart(width);
        return centered + (edge - centered) * progress;
    }

    public static int columnWidth(int width, int side, float progress, int position) {
        int compact = Math.max(dp(24), width - 2 * side);
        int expanded = position == BuiltInFeatures.AVATAR_CENTER ? width - dp(36) : titleWidth(width);
        return (int) (compact + (Math.max(dp(1), expanded) - compact) * progress);
    }

    public static void positionLevel(View level, View portrait, boolean visible, float progress, float opening) {
        float reveal = visible && portrait != null && portrait.getWidth() > 0
                ? Math.max(0f, Math.min(1f, (progress - .75f) * 4f)) * opening : 0f;
        level.setVisibility(reveal > 0f ? View.VISIBLE : View.INVISIBLE);
        level.setEnabled(reveal > .5f);
        level.setClickable(reveal > .5f);
        level.setAlpha(reveal);
        if (reveal > 0f) {
            float size = portrait.getWidth() * portrait.getScaleX();
            level.setTranslationX(levelX(portrait.getX(), size));
            level.setTranslationY(levelY(portrait.getY(), size));
        }
    }

    /** The badge overlaps the portrait, while its 44 dp touch target stays clear of the text and actions. */
    public static float levelX(float avatarLeft, float size) {
        return avatarLeft + size * (LocaleController.isRTL ? .16f : .84f) - dp(22);
    }

    public static float levelY(float avatarTop, float size) {
        return avatarTop + size * .84f - dp(22);
    }

    public static int photoDuration(float remaining, boolean opening) {
        if (!MaterialMotion.enabled() || remaining <= 0) return 0;
        return Math.round((opening ? 410 : 360) * (float) Math.sqrt(Math.min(1f, remaining)));
    }

    /** Reach the gallery bounds before the expanded photo settles, including while the list moves. */
    public static float photoFrameProgress(float progress) {
        if (progress >= .9f) return 1f;
        float t = Math.max(0f, (progress - .5f) / .4f);
        return progress + (1f - progress) * t * t * (3f - 2f * t);
    }

    /** Keep the existing animator's timing, with no hidden interval or delayed position jump. */
    public static float photoTitleProgress(float progress) {
        return Math.max(0f, Math.min(1f, progress));
    }

    /** Fade away the decorative pattern as the picture grows, not at a boolean pull-down boundary. */
    public static float photoPatternAlpha(float progress) {
        float t = 1f - photoTitleProgress(progress);
        return t * t * (3f - 2f * t);
    }

    /** Keep the name status present at both anchors, but soften the moving/reflowing emoji. */
    public static float photoNameEmojiAlpha(float progress) {
        float t = photoTitleProgress(progress);
        float moving = 4f * t * (1f - t);
        return 1f - .72f * moving * moving;
    }

    /** Reserve the counter's full space before it fades in on the right of the moving title. */
    public static float photoCounterReserve(float width, float progress) {
        return Math.max(0f, width) * Math.min(1f, photoTitleProgress(progress) * 2f);
    }

    public static float photoCounterReveal(float progress) {
        float t = Math.max(0f, Math.min(1f, (progress - .5f) * 2f));
        return t * t * (3f - 2f * t);
    }

    /** Auxiliary photo descriptions and their touch targets still fade; the real name does not. */
    public static float photoTitleAlpha(int width, float progress) {
        // The near edge travels across the 18 dp gutter first (mirrored for RTL).
        // Leave room for the status padding and the lobes of the mask on the way back.
        float travel = Math.max(1, width - dp(32) - avatarSize(width));
        float fade = Math.min(.12f, dp(14) / travel);
        float t = Math.max(0f, Math.max(1f - progress / fade, (progress - .9f) / .1f));
        t = Math.min(1f, t);
        return t * t * (3f - 2f * t);
    }

    /** Default contour used by previews without a bound avatar. */
    public static void avatarMask(Path path, int width, int height, float progress) {
        ProfileAvatarShape.write(path, BuiltInFeatures.AVATAR_SHAPE_DEFAULT, 0f, 0f, width, height, progress, 0f);
    }

    public int headerColor() {
        return ExpressiveStyle.mix(colors.canvas, colors.primary, .095f) | 0xff000000;
    }

    public void drawBar(Canvas canvas, int width, int height, float radius) {
        if (!BuiltInFeatures.headerSurface()) return;
        paint.setColor(headerColor());
        canvas.drawRoundRect(0, -radius, width, height, radius, radius, paint);
    }

    public void clipCard(Canvas canvas, int width, int barHeight, int bottom) {
        header.rewind();
        int top = barHeight + dp(CARD_TOP_GAP);
        if (bottom > top) {
            float radius = Math.min(dp(32), (bottom - top) / 2f);
            header.addRoundRect(dp(14), top, width - dp(14), bottom, radius, radius, Path.Direction.CW);
        }
        canvas.clipPath(header);
    }

    public void clipHeader(Canvas canvas, int width, int barHeight, int bottom) {
        header.rewind();
        header.addRoundRect(0, -dp(28), width, barHeight, dp(28), dp(28), Path.Direction.CW);
        int top = barHeight + dp(CARD_TOP_GAP);
        if (bottom > top) {
            float radius = Math.min(dp(32), (bottom - top) / 2f);
            header.addRoundRect(dp(14), top, width - dp(14), bottom, radius, radius, Path.Direction.CW);
        }
        canvas.clipPath(header);
    }

    public void drawHeader(Canvas canvas, int width, int barHeight, int bottom) {
        drawHeader(canvas, width, barHeight, bottom, 0);
    }

    /** The detached preset thumbnails use phase zero; the live editor can supply its own clock. */
    public void drawHeader(Canvas canvas, int width, int barHeight, int bottom, long elapsed) {
        drawHeader(canvas, width, barHeight, bottom, elapsed, 0f, 0f);
    }

    public void drawHeader(Canvas canvas, int width, int barHeight, int bottom, long elapsed, float tiltX, float tiltY) {
        drawBar(canvas, width, barHeight, dp(28));
        canvas.save();
        clipCard(canvas, width, barHeight, bottom);
        canvas.drawColor(heroColor);
        drawWash(canvas, width, barHeight, bottom, false);
        canvas.translate(0, barHeight);
        if (hasLiveCover()) drawLiveCover(canvas, width, bottom - barHeight, false, elapsed, tiltX, tiltY);
        drawOrnament(canvas, width, bottom - barHeight, false, elapsed);
        canvas.restore();
    }

    /** Personal colors and background emoji always remain intact. Only the decorative layer is optional. */
    public boolean coverArtVisible(boolean personalized) {
        return (ProfileStudioStyle.hasOrnaments(studioStyle) || ProfileStudioStyle.hasLiveCover(studioStyle))
                && (!personalized || ProfileStudioStyle.showWithProfileCustomization(studioStyle));
    }

    public boolean hasLiveCover() { return ProfileStudioStyle.hasLiveCover(studioStyle); }

    void drawLiveCover(Canvas canvas, int width, int height, boolean peer, long elapsed, float tiltX, float tiltY) {
        if (!hasLiveCover()) return;
        if (liveArt == null) liveArt = new LiveProfileCover();
        liveArt.drawStyle(canvas, studioStyle, width, height, peer ? nativeCoverHero : heroColor,
                profileTitleColor, peer, elapsed, tiltX, tiltY);
    }

    public boolean isCoverAnimated(boolean personalized) {
        return coverArtVisible(personalized) && MaterialMotion.expressive();
    }

    /** Called inside clipCard, above the optional peer gradient and below the avatar and gifts. */
    public void drawWash(Canvas canvas, int width, int barHeight, int bottom, boolean peer) {
        drawWash(canvas, width, barHeight, bottom, peer, peer ? nativeCoverHero : heroColor, profileTitleColor);
    }

    /** Settings provides its actual card and foreground colors for the same wash. */
    void drawWash(Canvas canvas, int width, int barHeight, int bottom, boolean peer, int base, int ink) {
        if (width <= 0 || bottom <= barHeight + dp(6)) return;
        boolean aurora = ProfileStudioStyle.hasCover(studioStyle, ProfileStudioStyle.COVER_AURORA);
        boolean material = ProfileStudioStyle.hasCover(studioStyle, ProfileStudioStyle.COVER_DEFAULT);
        boolean orbit = ProfileStudioStyle.hasCover(studioStyle, ProfileStudioStyle.COVER_ORBIT);
        // Solid establishes the flat base; Aurora adds its independent wash.
        // Material and Orbits may keep their own motifs above that base.
        if (!aurora && (ProfileStudioStyle.hasCover(studioStyle, ProfileStudioStyle.COVER_SOLID)
                || !material && !orbit) || peer && !material
                && (!aurora || ProfileStudioStyle.coverMask(studioStyle) == (1 << ProfileStudioStyle.COVER_AURORA))) return;
        boolean rtl = LocaleController.isRTL;
        if (wash == null || washWidth != width || washRtl != rtl || washPeer != peer || washBase != base || washInk != ink) {
            washWidth = width;
            washRtl = rtl;
            washBase = base;
            washInk = ink;
            washPeer = peer;
            ExpressiveStyle coverColors = peer ? nativeCoverColors : colors;
            int coverSeed = peer ? ProfileStudioStyle.accentSeed(studioStyle) : effectivePaletteSeed();
            boolean profilePalette = base == (peer ? nativeCoverHero : heroColor) && ink == profileTitleColor;
            int source = profilePalette ? coverColors.hero : base;
            int left = ExpressiveStyle.mix(source, coverColors.pastel(aurora ? -70 : -32), aurora ? .55f : coverColors.dark ? .18f : .34f);
            int right = ExpressiveStyle.mix(source, coverColors.pastel(aurora ? 80 : 32), aurora ? .48f : coverColors.dark ? .11f : .25f);
            left = profilePalette ? readableAvatarSurface(left, coverSeed) : AvatarPalette.contrastSurface(left, ink);
            right = profilePalette ? readableAvatarSurface(right, coverSeed) : AvatarPalette.contrastSurface(right, ink);
            wash = new LinearGradient(rtl ? width : 0, 0, rtl ? 0 : width, dp(142),
                    new int[]{left, base, right}, null, Shader.TileMode.CLAMP);
        }
        art.setStyle(Paint.Style.FILL);
        art.setShader(wash);
        art.setAlpha(peer ? 26 : ProfileStudioStyle.hasCover(studioStyle, ProfileStudioStyle.COVER_SOLID) ? 160 : 255);
        canvas.drawRect(0, barHeight, width, bottom, art);
        art.setShader(null);
        art.setAlpha(255);
    }

    // Shared polar samples keep the four rings concentric even as petals split and merge.
    private static final long TURN_MS = 48_000L;
    private static final int[] PETALS = {8, 5, 9, 6, 11, 7, 4, 10};
    private static final float[][] OUTLINES = outlines();

    private static float[][] outlines() {
        final int steps = 240;
        float[][] points = new float[PETALS.length][steps * 2];
        for (int i = 0; i < steps; i++) {
            double angle = 2 * Math.PI * i / steps;
            double x = Math.cos(angle), y = Math.sin(angle);
            for (int j = 0; j < PETALS.length; j++) {
                float depth = PETALS[j] <= 6 ? .12f : .078f;
                double r = 100 * (1 - depth + depth * Math.cos(PETALS[j] * angle));
                points[j][2 * i] = (float) (r * x);
                points[j][2 * i + 1] = (float) (r * y);
            }
        }
        return points;
    }

    private void morph(long time) {
        long step = TURN_MS / OUTLINES.length;
        int index = (int) (time / step);
        float[] from = OUTLINES[index], to = OUTLINES[(index + 1) % OUTLINES.length];
        float t = (time % step) / (float) step;
        t = t * t * (3f - 2f * t);
        flower.rewind();
        flower.moveTo(100, 0);
        for (int i = 2; i < from.length; i += 2) {
            flower.lineTo(from[i] + (to[i] - from[i]) * t, from[i + 1] + (to[i + 1] - from[i + 1]) * t);
        }
        flower.close();
    }

    void drawOrnament(Canvas canvas, int width, int height, boolean peer, long elapsed) {
        if (width <= 0 || height <= dp(CARD_TOP_GAP) || !coverArtVisible(peer)) return;
        boolean material = ProfileStudioStyle.hasCover(studioStyle, ProfileStudioStyle.COVER_DEFAULT);
        boolean orbits = ProfileStudioStyle.hasCover(studioStyle, ProfileStudioStyle.COVER_ORBIT);
        boolean motion = MaterialMotion.expressive();
        long time = motion ? Math.floorMod(elapsed, TURN_MS) : 0;
        if (orbits) drawStudioOrbits(canvas, width, height, peer, time);
        if (!material) return;
        morph(time);
        float reveal = Math.min(1f, (height - dp(6)) / (float) dp(192));
        int ink = peer ? 0xffffffff : colors.primary;
        float turn = motion ? (1f - reveal) * 14f : 0f;
        int save = canvas.save();
        if (LocaleController.isRTL) { canvas.translate(width, 0); canvas.scale(-1, 1); }
        // A large cropped contour at the trailing edge echoes the small portrait mask.
        canvas.save();
        canvas.translate(width - dp(orbits ? 6 : 16), dp(orbits ? 12 : 24) - turn * dp(1));
        canvas.rotate(12f + turn + time * (360f / TURN_MS));
        if (orbits) canvas.scale(.78f, .78f);
        art.setColor(ink);
        art.setShader(null);
        art.setAlpha(255);
        float opacity = orbits || ProfileStudioStyle.hasLiveCover(studioStyle) ? .72f : 1f;
        for (int i = 0; i < 4; i++) {
            float s = dp(52 + i * 16) / 100f;
            canvas.save();
            canvas.scale(s, s);
            art.setStyle(i == 0 ? Paint.Style.FILL : Paint.Style.STROKE);
            art.setStrokeWidth(dp(1) / s);
            art.setAlpha(Math.round((i == 0 ? 19 : 46 - 7 * i) * reveal * opacity));
            canvas.drawPath(flower, art);
            canvas.restore();
        }
        canvas.restore();
        art.setStyle(Paint.Style.FILL);
        art.setAlpha(Math.round(164 * reveal * opacity));
        float shimmer = (float) Math.sin(2 * Math.PI * time / 4800);
        drawSpark(canvas, width - dp(55), dp(33), dp(7) * (1f + .08f * shimmer));
        drawSpark(canvas, width - dp(39), dp(47), dp(3) * (1f - .13f * shimmer));
        art.setAlpha(255);
        canvas.restoreToCount(save);
    }

    private void drawStudioOrbits(Canvas canvas, int width, int height, boolean peer, long time) {
        int save = canvas.save();
        if (LocaleController.isRTL) { canvas.translate(width, 0); canvas.scale(-1, 1); }
        canvas.translate(width - dp(22), dp(28));
        // All the ellipses precess and breathe together, rather than looking like
        // independent loading indicators. Integral periods make the loop seamless.
        double phase = 2 * Math.PI * time / TURN_MS;
        float sway = (float) Math.sin(phase), breathe = (float) Math.sin(phase * 2);
        canvas.rotate(-28f + 12f * sway + 3f * breathe);
        canvas.scale(1f + .035f * breathe, 1f - .075f * sway);
        art.setColor(peer ? 0xffffffff : colors.primary);
        art.setShader(null);
        art.setAlpha(255);
        float opacity = ProfileStudioStyle.hasCover(studioStyle, ProfileStudioStyle.COVER_DEFAULT)
                || ProfileStudioStyle.hasLiveCover(studioStyle) ? .72f : 1f;
        float reveal = Math.min(1f, height / (float) dp(120));
        art.setStyle(Paint.Style.FILL);
        art.setAlpha(Math.round(15 * reveal * opacity));
        canvas.drawOval(-dp(92), -dp(35), dp(92), dp(35), art);
        art.setStyle(Paint.Style.STROKE);
        art.setStrokeWidth(dp(1));
        for (int i = 0; i < 4; i++) {
            art.setAlpha(Math.round((48 - i * 8) * reveal * opacity));
            int x = dp(50 + i * 20), y = dp(22 + i * 12);
            canvas.drawOval(-x, -y, x, y, art);
        }
        art.setStyle(Paint.Style.FILL);
        art.setAlpha(Math.round(160 * reveal * opacity));
        float shimmer = (float) Math.sin(2 * Math.PI * time / 4800);
        drawSpark(canvas, -dp(66), dp(20), dp(6) * (1f + .08f * shimmer));
        art.setAlpha(255);
        canvas.restoreToCount(save);
    }

    private void drawSpark(Canvas canvas, float x, float y, float radius) {
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(radius, radius);
        canvas.drawPath(sparkle, art);
        canvas.restore();
    }

    /** Independent cover redraws keep the profile header and glass capture static. */
    public final class CoverArt extends View {
        private int cardWidth, available;
        private boolean peer, personalized, active, pending;
        private final LiveProfileCover.Motion liveMotion = new LiveProfileCover.Motion(this);
        private long lastFrame, elapsed;
        private final Runnable frame = () -> {
            pending = false;
            invalidate();
        };

        private CoverArt(Context context) {
            super(context);
            // Accommodate the widest orbit pose without clipping its inner edge;
            // the actual art is still clipped by the profile's rounded card.
            setLayoutParams(new FrameLayout.LayoutParams(dp(144), dp(128), Gravity.LEFT | Gravity.TOP));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        private void refreshExtent() {
            int w = hasLiveCover() ? MATCH_PARENT : dp(144);
            int h = hasLiveCover() ? MATCH_PARENT : dp(128);
            if (getLayoutParams().width != w || getLayoutParams().height != h) {
                setLayoutParams(new FrameLayout.LayoutParams(w, h, Gravity.LEFT | Gravity.TOP));
                stop();
            }
        }

        public void place(int width, int bar, int bottom, boolean colored, boolean hidden) {
            int height = hidden ? 0 : Math.max(0, bottom - bar);
            int left = hasLiveCover() || LocaleController.isRTL ? 0 : width - getLayoutParams().width;
            if (cardWidth == width && available == height && peer == colored && getTranslationX() == left && getTranslationY() == bar) return;
            cardWidth = width;
            available = height;
            peer = colored;
            setTranslationX(left);
            setTranslationY(bar);
            if (height <= dp(CARD_TOP_GAP)) stop();
            invalidate();
        }

        public void setPersonalized(boolean value) {
            if (personalized == value) return;
            personalized = value;
            invalidate();
        }

        public void setActive(boolean value) {
            if (active == value) return;
            active = value;
            if (!active) stop();
            else invalidate();
        }

        private void stop() {
            if (liveMotion != null) liveMotion.stop();
            stopOrnament();
        }

        private void stopOrnament() {
            if (pending) removeCallbacks(frame);
            pending = false;
            lastFrame = 0;
        }

        @Override protected void onDraw(Canvas canvas) {
            if (available <= dp(CARD_TOP_GAP) || cardWidth <= dp(28) || !coverArtVisible(peer)
                    || !coverArtVisible(personalized)) {
                stop();
                return;
            }
            boolean animate = active && isAttachedToWindow() && hasWindowFocus() && getWindowVisibility() == VISIBLE
                    && isShown() && getAlpha() > 0f && isCoverAnimated(peer);
            if (hasLiveCover()) {
                stopOrnament();
                liveMotion.setEnabled(active && coverArtVisible(personalized));
            } else if (animate) {
                liveMotion.stop();
                long now = SystemClock.uptimeMillis();
                if (lastFrame != 0) elapsed = (elapsed + now - lastFrame) % TURN_MS;
                lastFrame = now;
                if (!pending) {
                    pending = true;
                    postOnAnimationDelayed(frame, 20);
                }
            } else {
                stop();
            }
            canvas.save();
            canvas.translate(-getTranslationX(), 0);
            clipCard(canvas, cardWidth, 0, available);
            if (hasLiveCover()) drawLiveCover(canvas, cardWidth, available, personalized, liveMotion.time(), liveMotion.x(), liveMotion.y());
            drawOrnament(canvas, cardWidth, available, peer, hasLiveCover() ? liveMotion.time() : elapsed);
            canvas.restore();
        }

        @Override public void onWindowFocusChanged(boolean focused) {
            super.onWindowFocusChanged(focused);
            if (focused) invalidate(); else stop();
        }

        @Override protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility == VISIBLE) invalidate(); else stop();
        }

        @Override protected void onVisibilityChanged(View changed, int visibility) {
            super.onVisibilityChanged(changed, visibility);
            if (visibility == VISIBLE) invalidate(); else stop();
        }

        @Override protected void onDetachedFromWindow() {
            stop();
            super.onDetachedFromWindow();
        }
    }

    public void position(int top, float bottom, boolean photo, float alpha) {
        int height = dp(74);
        float y = bottom - height;
        primary.setTranslationY(y);
        int clipped = photo ? 0 : Math.max(0, Math.round(top + dp(CARD_TOP_GAP) - y));
        if (clipped > 0) {
            visibleActions.set(0, Math.min(height, clipped), primary.getWidth(), height);
            primary.setClipBounds(visibleActions);
        } else {
            primary.setClipBounds(null);
        }
        int padding = primary.getPaddingBottom();
        float visible = Math.max(0, Math.min(1, (height - padding - clipped) / (float) (height - padding - primary.getPaddingTop())));
        float progress = visible * visible * (3f - 2f * visible);
        primary.setVisibility(visible > 0 && alpha > 0 ? View.VISIBLE : View.INVISIBLE);
        primary.setAlpha(alpha * progress);
        primary.setPivotY(height - padding);
        primary.setScaleY(MaterialMotion.enabled() ? .93f + .07f * progress : 1f);
    }

    private boolean has(int key) { return (actions & (1 << key)) != 0; }

    public boolean bind(int mask, boolean notifications, boolean inCall) {
        return bind(mask, notifications, inCall, false);
    }

    public boolean bind(int mask, boolean notifications, boolean inCall, boolean animateActions) {
        if (mask == actions && notifications == sound && inCall == ongoing) return false;
        if (animateActions && actions != -1 && mask != actions) beginActionReflow();
        actions = mask;
        sound = notifications;
        ongoing = inCall;
        tiles.clear();
        int main = -1;
        for (int key : new int[]{KEY_JOIN, KEY_MESSAGE, KEY_EDIT_INFO, KEY_DISCUSS, KEY_NOTIFICATION, KEY_SHARE, KEY_SET_PHOTO, KEY_SETTINGS}) {
            if (has(key) && (key != KEY_EDIT_INFO || !(group || channel))) { main = key; break; }
        }
        int shortcut = main == KEY_EDIT_INFO ? KEY_SET_PHOTO : group || channel
                ? (has(KEY_VOICE_CHAT) ? KEY_VOICE_CHAT : KEY_STREAM) : KEY_CALL;
        boolean split = main >= 0 && has(shortcut) && shortcut != main;
        if (main >= 0) {
            int icon;
            String text;
            switch (main) {
                case KEY_JOIN: icon = R.drawable.msg_contact_add; text = channel ? tr("Подписаться", "Join channel") : tr("Вступить", "Join"); break;
                case KEY_DISCUSS: icon = R.drawable.msg_discussion; text = tr("Обсуждение", "Discussion"); break;
                case KEY_EDIT_INFO: icon = R.drawable.msg_edit; text = tr("Изменить", "Edit profile"); break;
                case KEY_SET_PHOTO: icon = R.drawable.filled_premium_camera; text = tr("Сменить фото", "Change photo"); break;
                case KEY_SETTINGS: icon = R.drawable.msg_settings; text = tr("Настройки", "Settings"); break;
                case KEY_SHARE: icon = R.drawable.msg_share; text = tr("Поделиться", "Share"); break;
                case KEY_NOTIFICATION:
                    icon = sound ? R.drawable.msg_notifications : R.drawable.msg_mute;
                    text = sound ? tr("Звук включён", "Sound on") : tr("Звук выключен", "Sound off"); break;
                default: icon = R.drawable.filled_profile_message_24;
                    text = topic ? tr("Открыть тему", "Open topic") : group ? tr("Чат", "Chat") : tr("Написать", "Message");
            }
            final int key = main;
            mainButton = bindActionButton(key, icon, text, false);
        } else {
            mainButton = null;
        }
        if (split) {
            String text = shortcut == KEY_SET_PHOTO ? tr("Сменить фото", "Change photo")
                    : shortcut == KEY_STREAM ? tr("Трансляция", "Live stream") : shortcut == KEY_VOICE_CHAT
                    ? tr("Видеочат", "Voice chat") : tr("Позвонить", "Call");
            int icon = shortcut == KEY_SET_PHOTO ? R.drawable.filled_premium_camera
                    : shortcut == KEY_CALL ? R.drawable.filled_profile_call_24 : R.drawable.msg_voicechat;
            trailingShortcut = bindActionButton(shortcut, icon, text, true);
        } else {
            trailingShortcut = null;
        }
        syncPrimaryActions();
        final boolean botActionTiles = has(KEY_STOP) && has(KEY_EDIT_INFO);
        for (int key : new int[]{KEY_NOTIFICATION, KEY_VIDEO, KEY_CALL, KEY_DISCUSS, KEY_VOICE_CHAT, KEY_STREAM,
                KEY_STORY, KEY_GIFT, KEY_SHARE, KEY_SET_PHOTO, KEY_EDIT_USERNAME, KEY_SETTINGS, KEY_STOP}) {
            if (key == KEY_STOP && botActionTiles && main != KEY_EDIT_INFO) tiles.add(KEY_EDIT_INFO);
            if (has(key) && key != main && !(split && shortcut == key)) tiles.add(key);
        }
        if (has(KEY_EDIT_INFO) && main != KEY_EDIT_INFO && !botActionTiles) tiles.add(KEY_EDIT_INFO);
        if (has(KEY_REPORT)) tiles.add(KEY_REPORT);
        if (has(KEY_LOCAL_NAME)) tiles.add(KEY_LOCAL_NAME);
        if (has(KEY_LEAVE)) tiles.add(KEY_LEAVE);
        return true;
    }

    private static String actionTransitionName(int key) {
        return "profile_action_" + key;
    }

    private LinearLayout mainButton, leadingShortcut, trailingShortcut;

    private void beginActionReflow() {
        if (!MaterialMotion.enabled() || primary.getChildCount() == 0 || !primary.isLaidOut()
                || !primary.isAttachedToWindow() || !primary.isShown()) return;
        // ChangeBounds captures the current, possibly mid-animation bounds. Do not
        // endTransitions(): that would jump the existing buttons to their old target.
        // The new shortcut is already at its final layout bounds. Fading it
        // in together with ChangeBounds draws it on top of the still-wide main
        // button. Shrink the existing row first, then reveal the new shortcut.
        TransitionSet transition = new TransitionSet().setOrdering(TransitionSet.ORDERING_SEQUENTIAL)
                .addTransition(new ChangeBounds()).addTransition(new Fade(Fade.IN));
        transition.setDuration(MaterialMotion.duration(MaterialMotion.ENTER / 2));
        transition.setInterpolator(MaterialMotion.easing(MaterialMotion.ROUTE_EASING));
        for (int key : new int[]{KEY_JOIN, KEY_MESSAGE, KEY_EDIT_INFO, KEY_DISCUSS, KEY_NOTIFICATION,
                KEY_SHARE, KEY_SET_PHOTO, KEY_SETTINGS, KEY_CALL, KEY_VOICE_CHAT, KEY_STREAM}) {
            transition.addTarget(actionTransitionName(key));
        }
        transition.addTarget("profile_action_leading");
        TransitionManager.beginDelayedTransition(primary, transition);
    }

    /** Keep persistent action views (and their in-flight pressed state) by logical key. */
    private LinearLayout bindActionButton(int key, int icon, CharSequence title, boolean iconOnly) {
        final String name = actionTransitionName(key);
        LinearLayout button = null;
        for (int i = 0; i < primary.getChildCount(); i++) {
            if (name.equals(primary.getChildAt(i).getTransitionName())) {
                button = (LinearLayout) primary.getChildAt(i);
                break;
            }
        }
        View.OnClickListener click = v -> action.click(key, v);
        if (button == null) {
            button = pill(icon, title, iconOnly, click);
            button.setTransitionName(name);
        } else {
            bindPill(button, icon, title, iconOnly, click);
        }
        return button;
    }

    public void setLeadingShortcut(int icon, CharSequence title, View.OnClickListener click,
                                   View.OnLongClickListener longClick, boolean animateActions) {
        if (icon == 0 || mainButton == null) {
            if (leadingShortcut == null) return;
            if (animateActions) beginActionReflow();
            leadingShortcut = null;
        } else {
            if (leadingShortcut == null) {
                if (animateActions) beginActionReflow();
                leadingShortcut = pill(icon, title, true, click);
                leadingShortcut.setTransitionName("profile_action_leading");
            } else {
                bindPill(leadingShortcut, icon, title, true, click);
                leadingShortcut.setOnLongClickListener(longClick);
                return; // the existing slot and its neighbors do not need a reflow
            }
            leadingShortcut.setOnLongClickListener(longClick);
        }
        syncPrimaryActions();
    }

    /** One weighted primary, square side targets, a shared seam and RTL edge roles. */
    private void syncPrimaryActions() {
        ArrayList<LinearLayout> wanted = new ArrayList<>(3);
        if (mainButton != null) {
            if (leadingShortcut != null) wanted.add(leadingShortcut);
            wanted.add(mainButton);
            if (trailingShortcut != null) wanted.add(trailingShortcut);
        }
        for (int i = primary.getChildCount() - 1; i >= 0; i--) {
            if (!wanted.contains(primary.getChildAt(i))) primary.removeViewAt(i);
        }
        for (int i = 0; i < wanted.size(); i++) {
            LinearLayout button = wanted.get(i);
            boolean isMain = button == mainButton;
            int width = isMain ? 0 : dp(52);
            float weight = isMain ? 1f : 0f;
            int margin = i == 0 ? 0 : dp(ProfileActionGroup.GAP_DP);
            LinearLayout.LayoutParams lp = button.getLayoutParams() instanceof LinearLayout.LayoutParams current
                    ? current : row(width, MATCH_PARENT, weight, 0);
            boolean changed = lp.width != width || lp.height != MATCH_PARENT || lp.weight != weight
                    || lp.getMarginStart() != margin || lp.getMarginEnd() != 0;
            lp.width = width;
            lp.height = MATCH_PARENT;
            lp.weight = weight;
            lp.setMarginStart(margin);
            lp.setMarginEnd(0);
            if (primary.indexOfChild(button) != i) {
                if (button.getParent() == primary) primary.removeView(button);
                primary.addView(button, i, lp);
            } else if (changed) {
                button.setLayoutParams(lp);
            }
            int bg = isMain ? colors.primary : colors.surface;
            int ink = isMain ? ExpressiveStyle.ink(bg) : colors.text;
            Drawable surface = ProfileActionGroup.surface(button, bg, ink, i == 0, i == wanted.size() - 1, 26f);
            if (button.getBackground() != surface) button.setBackground(surface);
        }
    }

    private LinearLayout pill(int icon, CharSequence title, boolean iconOnly, View.OnClickListener click) {
        Context c = primary.getContext();
        LinearLayout button = new LinearLayout(c);
        button.setGravity(Gravity.CENTER);
        ImageView picture = new ImageView(c);
        picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        button.addView(picture, row(dp(23), dp(23), 0, 0));
        bindPill(button, icon, title, iconOnly, click);
        return button;
    }

    private void bindPill(LinearLayout button, int icon, CharSequence title, boolean iconOnly, View.OnClickListener click) {
        int ink = iconOnly ? colors.text : ExpressiveStyle.ink(colors.primary);
        ImageView picture = (ImageView) button.getChildAt(0);
        if (!Integer.valueOf(icon).equals(picture.getTag())) {
            picture.setTag(icon);
            picture.setImageResource(icon);
        }
        picture.setColorFilter(ink);
        if (iconOnly) {
            if (button.getChildCount() > 1) button.removeViewAt(1);
        } else {
            TextView text;
            if (button.getChildCount() > 1) {
                text = (TextView) button.getChildAt(1);
                if (!TextUtils.equals(text.getText(), title)) text.setText(title);
                text.setTextColor(ink);
            } else {
                text = label(button.getContext(), title, 16, ink, true);
                text.setPaddingRelative(dp(8), 0, dp(4), 0);
                text.setSingleLine();
                text.setEllipsize(TextUtils.TruncateAt.END);
                if (android.os.Build.VERSION.SDK_INT >= 26) text.setAutoSizeTextTypeUniformWithConfiguration(11, 16, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
                button.addView(text);
            }
        }
        if (!TextUtils.equals(button.getContentDescription(), title)) button.setContentDescription(title);
        button.setOnClickListener(click);
    }

    private static void pressFeedback(View button) {
        button.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN || action == android.view.MotionEvent.ACTION_CANCEL
                    || action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_POINTER_DOWN) {
                boolean press = action == android.view.MotionEvent.ACTION_DOWN;
                v.animate().cancel();
                if (MaterialMotion.enabled()) {
                    float scale = press ? .965f : 1f;
                    v.animate().scaleX(scale).scaleY(scale).setDuration(press ? 105 : 185).start();
                } else {
                    v.setScaleX(1f);
                    v.setScaleY(1f);
                }
            }
            return false;
        });
    }

    public void bindTiles(LinearLayout grid) {
        grid.removeAllViews();
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(dp(14), dp(tiles.isEmpty() ? 0 : CARD_GAP_DP), dp(14), dp(CARD_GAP_DP));
        // Keep the selected layout independent of action type and text size.
        // Tile labels wrap and the row grows to fit larger accessibility fonts.
        boolean single = ProfileStudioStyle.list(studioStyle);
        LinearLayout pair = null;
        for (int i = 0; i < tiles.size(); i++) {
            int key = tiles.get(i);
            if (single || pair == null || pair.getChildCount() == 2) {
                pair = new LinearLayout(grid.getContext());
                grid.addView(pair, row(MATCH_PARENT, WRAP_CONTENT, 0, i == 0 ? 0 : CARD_GAP_DP));
            }
            LinearLayout.LayoutParams lp = row(0, MATCH_PARENT, 1, 0);
            if (pair.getChildCount() > 0) lp.setMarginStart(dp(CARD_GAP_DP));
            pair.addView(tile(grid.getContext(), key), lp);
        }
    }

    private View tile(Context c, int key) {
        String title, sub;
        int icon, shift, outline;
        switch (key) {
            case KEY_CALL:
                title = tr("Звонок", "Call"); sub = tr("Позвонить", "Start call");
                icon = R.drawable.filled_profile_call_24; shift = 68; outline = 6; break;
            case KEY_DISCUSS:
                title = tr("Обсуждение", "Discussion"); sub = tr("Открыть чат", "Open chat");
                icon = R.drawable.msg_discussion; shift = 48; outline = 3; break;
            case KEY_SET_PHOTO:
                title = tr("Фото", "Photo"); sub = tr("Сменить фото", "Change photo");
                icon = R.drawable.filled_premium_camera; shift = 102; outline = 6; break;
            case KEY_EDIT_USERNAME:
                title = tr("Имя пользователя", "Username"); sub = tr("Изменить или скопировать", "Edit or copy");
                icon = R.drawable.msg_edit; shift = -44; outline = 3; break;
            case KEY_SETTINGS:
                title = tr("Настройки", "Settings"); sub = tr("Открыть настройки", "Open settings");
                icon = R.drawable.msg_settings; shift = 55; outline = 1; break;
            case KEY_STOP:
                title = tr("Остановить", "Stop"); sub = tr("Остановить бота", "Stop bot");
                icon = R.drawable.msg_block; shift = -32; outline = 6; break;
            case KEY_NOTIFICATION:
                title = tr("Звук", "Sound");
                sub = sound ? tr("Уведомления вкл.", "Notifications on") : tr("Уведомления выкл.", "Notifications off");
                icon = sound ? R.drawable.msg_notifications : R.drawable.msg_mute; shift = 0; outline = 1; break;
            case KEY_STREAM: case KEY_VOICE_CHAT:
                title = key == KEY_STREAM ? tr("Трансляция", "Live stream") : tr("Видеочат", "Voice chat");
                sub = ongoing ? tr("Присоединиться", "Join") : tr("Начать", "Start");
                icon = R.drawable.msg_voicechat; shift = 61; outline = 7; break;
            case KEY_STORY:
                title = tr("Новая история", "New story"); sub = channel ? tr("В канале", "Post to channel") : tr("Опубликовать", "Post to group");
                icon = R.drawable.outline_profile_story; shift = -47; outline = 15; break;
            case KEY_VIDEO:
                title = tr("Видеозвонок", "Video call"); sub = tr("Позвонить", "Start call");
                icon = R.drawable.msg_video; shift = 66; outline = 3; break;
            case KEY_GIFT:
                title = tr("Подарок", "Gift"); sub = tr("Выбрать подарок", "Choose a gift");
                icon = R.drawable.msg_gift_premium; shift = -48; outline = 13; break;
            case KEY_SHARE:
                title = tr("Поделиться", "Share"); sub = tr("Ссылка на профиль", "Profile link");
                icon = R.drawable.msg_share; shift = 178; outline = 9; break;
            case KEY_REPORT:
                title = tr("Пожаловаться", "Report"); sub = tr("Выбрать причину", "Choose a reason");
                icon = R.drawable.msg_report; shift = -25; outline = 6; break;
            case KEY_LOCAL_NAME:
                title = tr("Локальное имя", "Local name"); sub = tr("Изменить имя", "Edit name");
                icon = R.drawable.msg_edit; shift = 58; outline = 10; break;
            case KEY_EDIT_INFO:
                title = tr("Изменить", "Edit");
                sub = has(KEY_STOP) ? tr("Настройки бота", "Bot settings")
                        : group || channel ? tr("Название и настройки", "Name and settings") : tr("Локальное имя", "Local name");
                icon = R.drawable.msg_edit; shift = 58; outline = 10; break;
            case KEY_LEAVE:
                title = tr("Покинуть", "Leave"); sub = channel ? tr("Отписаться", "Leave channel") : tr("Выйти из группы", "Leave group");
                icon = R.drawable.msg_leave; shift = -25; outline = 6; break;
            default: throw new IllegalArgumentException();
        }
        LinearLayout tile = new LinearLayout(c);
        tile.setOrientation(LinearLayout.VERTICAL);
        int tileColor = ExpressiveStyle.mix(colors.surface, colors.primary, colors.dark ? .09f : .07f) | 0xff000000;
        tile.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(tileColor, 24, 24), colors.text));
        tile.setPadding(dp(15), dp(14), dp(12), dp(15));
        tile.addView(profileBadge(c, icon, colors.pastel(shift), outline, 11), row(dp(46), dp(46), 0, 0));
        tile.addView(label(c, title, 16, colors.text, true), row(MATCH_PARENT, WRAP_CONTENT, 0, 11));
        tile.addView(label(c, sub, 13, colors.secondary, false), row(MATCH_PARENT, WRAP_CONTENT, 0, 3));
        tile.setContentDescription(title + ", " + sub);
        pressFeedback(tile);
        tile.setOnClickListener(v -> action.click(key, v));
        return tile;
    }

    public View addMember(Context c) {
        return addAction(c, LocaleController.getString(R.string.AddMember), 0);
    }

    public View addContact(Context c) {
        return addAction(c, LocaleController.getString(R.string.AddToContacts), 155);
    }

    private View addAction(Context c, String text, int shift) {
        FrameLayout outer = new FrameLayout(c);
        outer.setPadding(dp(14), 0, dp(14), 0);
        LinearLayout bar = new LinearLayout(c);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14), dp(10), dp(14), dp(10));
        int bg = colors.pastel(shift), ink = ExpressiveStyle.ink(bg);
        // The list owns the tap; mirror its pressed state on the inset pill only.
        bar.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(bg, 24, 24), ink));
        bar.setDuplicateParentStateEnabled(true);
        MaterialMotion.pressCard(bar, false);
        outer.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) {
                v.setPressed(false);
                bar.jumpDrawablesToCurrentState();
            }
        });
        bar.addView(profileBadge(c, R.drawable.msg_contact_add, colors.hero, 7, 11), row(dp(44), dp(44), 0, 0));
        TextView title = label(c, text, 16, ink, true);
        title.setPaddingRelative(dp(12), 0, dp(8), 0);
        bar.addView(title, row(0, WRAP_CONTENT, 1, 0));
        ImageView arrow = new ImageView(c);
        arrow.setBackground(ExpressiveStyle.shape(ink, 20, 20));
        arrow.setImageResource(R.drawable.msg_arrowright);
        arrow.setScaleType(ImageView.ScaleType.FIT_CENTER);
        arrow.setColorFilter(bg);
        arrow.setPadding(dp(7), dp(7), dp(7), dp(7));
        arrow.setScaleX(LocaleController.isRTL ? -1 : 1);
        bar.addView(arrow, row(dp(36), dp(36), 0, 0));
        outer.addView(bar, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        return outer;
    }

    public void decorateDetail(FrameLayout cell, int icon, int hue) {
        final String tag = "materialless.profile.detail";
        View previous = cell.findViewWithTag(tag);
        if (previous != null) cell.removeView(previous);
        int outline = 4;
        if (icon == R.drawable.msg_info) outline = 12;
        else if (icon == R.drawable.msg_link) outline = 9;
        else if (icon == R.drawable.msg_calendar) outline = 10;
        else if (icon == R.drawable.msg_calls) outline = 3;
        else if (icon == R.drawable.msg_location) outline = 14;
        ImageView badge = detailBadge(cell.getContext(), icon, colors.pastel(hue), outline);
        badge.setTag(tag);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.START | Gravity.CENTER_VERTICAL);
        p.setMarginStart(dp(16));
        cell.addView(badge, p);
    }

    public static ImageView detailBadge(Context context, int icon, int fill, int variant) {
        return profileBadge(context, icon, fill, variant, 10);
    }

    private static ImageView profileBadge(Context context, int icon, int fill, int outline, int inset) {
        ImageView badge = new ImageView(context);
        ExpressiveSettings.SectionShapeDrawable shape = new ExpressiveSettings.SectionShapeDrawable(outline);
        shape.setColor(fill);
        badge.setBackground(shape);
        badge.setImageResource(icon);
        badge.setColorFilter(ExpressiveStyle.ink(fill));
        badge.setPadding(dp(inset), dp(inset), dp(inset), dp(inset));
        badge.setScaleType(ImageView.ScaleType.FIT_CENTER);
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return badge;
    }
}
