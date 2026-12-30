package app.exteraless.settingslist;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.PeerColorActivity;
import org.telegram.ui.Stars.StarGiftPatterns;

import java.util.ArrayList;

import app.exteraless.features.BuiltInFeatures;
import app.exteraless.premium.ProfileDesignSync;
import app.exteraless.premium.SharedLocalPremium;
import xyz.nextalone.nagram.NaConfig;

/** Compact read-only profile header, with the same artwork and appearance resolution as the full profile. */
public final class CompactProfileCard extends LinearLayout {
    private final int account;
    private final long owner, peerId;
    private final TLObject original;
    private final Theme.ResourcesProvider provider;
    private final ExpressiveProfile renderer;
    private final ProfileShapeAvatarView avatar;
    private final AvatarPalette palette;
    private final LiveProfileCover.Motion motion = new LiveProfileCover.Motion(this);
    private final AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable pattern;
    private final Path clip = new Path();
    private final RectF portrait = new RectF();
    private final Paint gradient = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArrayList<TextView> titles = new ArrayList<>(), subtitles = new ArrayList<>();
    private MessagesController.PeerColor peerColor;
    private long patternId, generation;
    private int gradientWidth, color1, color2;
    private boolean paletteEnabled;
    private final Runnable refresh = () -> revalidate(false);

    public CompactProfileCard(Context context, Theme.ResourcesProvider provider, int account, TLObject peer) {
        super(context);
        this.provider = provider;
        this.account = account;
        this.owner = UserConfig.getInstance(account).getClientUserId();
        this.original = peer;
        this.peerId = peer instanceof TLRPC.User user ? user.id : -((TLRPC.Chat) peer).id;
        TLRPC.Chat chat = peer instanceof TLRPC.Chat c ? c : null;
        boolean channel = ChatObject.isChannelAndNotMegaGroup(chat);
        renderer = new ExpressiveProfile(context, provider, chat != null && !channel, channel, false, (key, anchor) -> {});
        avatar = new ProfileShapeAvatarView(context, effectiveShape(), Theme.getColor(Theme.key_featuredStickers_addButton, provider));
        avatar.getImageReceiver().setCurrentAccount(account);
        AvatarDrawable placeholder = new AvatarDrawable();
        placeholder.setInfo(account, peer);
        placeholder.setBackgroundClippedByParent(true);
        avatar.setImage(ImageLocation.getForUserOrChat(account, peer, ImageLocation.TYPE_BIG), "320_320",
                ImageLocation.getForUserOrChat(account, peer, ImageLocation.TYPE_SMALL), "50_50",
                placeholder, null, null, 0, peer);
        pattern = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(this, false, dp(20),
                AnimatedEmojiDrawable.CACHE_TYPE_ALERT_PREVIEW_STATIC);
        pattern.setCurrentAccount(account);
        palette = new AvatarPalette(seed -> {
            if (isAttachedToWindow() && sameAccount() && renderer.setAvatarPaletteSeed(seed)) {
                for (TextView label : subtitles) label.setTextColor(subtitleColor());
                invalidate();
            }
        });
        avatar.observeImage(receiver -> palette.update(receiver, paletteEnabled && sameAccount()), palette::clear);
        setWillNotDraw(false);
        setOrientation(VERTICAL);
        setPadding(dp(14), dp(14), dp(14), dp(14));
        refreshAppearance();
    }

    private boolean sameAccount() {
        return owner > 0 && UserConfig.getInstance(account).getClientUserId() == owner;
    }

    private PublicProfileDesign ownDesign() {
        return peerId == owner && sameAccount() ? ProfileDesignSync.ownSnapshot(owner) : null;
    }

    private int effectiveShape() {
        PublicProfileDesign own = ownDesign();
        int shape = own != null ? own.shape() : peerId == owner ? ProfileStudioDraft.INHERIT : ProfileStudioSettings.readShape(account, peerId);
        return shape == ProfileStudioDraft.INHERIT ? BuiltInFeatures.profileAvatarShape() : shape;
    }

    private TLObject currentPeer() {
        MessagesController controller = MessagesController.getInstance(account);
        TLObject current = peerId > 0 ? controller.getUser(peerId) : controller.getChat(-peerId);
        return current != null ? current : original;
    }

    private void refreshAppearance() {
        if (!sameAccount()) return;
        TLObject current = currentPeer();
        TLRPC.User user = current instanceof TLRPC.User u ? u : null;
        PublicProfileDesign own = ownDesign();
        PublicProfileDesign shared = ProfileStudioSettings.foreignDesign(account, peerId);
        renderer.setStudioStyle(ProfileStudioSettings.read(account, peerId));
        int frame = own != null ? own.frame() : peerId == owner ? ProfileStudioDraft.INHERIT : ProfileStudioSettings.readFrame(account, peerId);
        if (frame == ProfileStudioDraft.INHERIT) frame = AvatarFrameStyle.current();
        boolean personal = user != null && user.photo != null && user.photo.personal;
        AvatarPhotoCropValues crop = peerId == owner
                ? own == null ? AvatarPhotoCrop.read() : AvatarPhotoCropValues.decode(own.crop())
                : shared != null && !personal ? AvatarPhotoCropValues.decode(shared.crop()) : AvatarPhotoCropValues.DEFAULT;
        avatar.setDraftAppearance(effectiveShape(), frame, crop);

        long nextPattern;
        if (user != null) {
            SharedLocalPremium.Appearance publicAppearance = peerId == owner ? null : SharedLocalPremium.appearance(peerId);
            peerColor = ExpressiveProfile.userColor(account, user, publicAppearance == null ? null : publicAppearance.color);
            nextPattern = publicAppearance != null && publicAppearance.emoji != 0
                    ? publicAppearance.emoji : UserObject.getProfileEmojiId(user);
        } else {
            TLRPC.Chat chat = (TLRPC.Chat) current;
            peerColor = MessagesController.PeerColor.fromCollectible(chat.emoji_status);
            if (peerColor == null) {
                MessagesController.PeerColors colors = MessagesController.getInstance(account).profilePeerColors;
                peerColor = colors == null ? null : colors.getColor(ChatObject.getProfileColorId(chat));
            }
            nextPattern = ChatObject.getProfileEmojiId(chat);
        }
        nextPattern = Math.max(0, nextPattern);
        if (nextPattern != patternId) {
            patternId = nextPattern;
            if (patternId == 0) pattern.set((android.graphics.drawable.Drawable) null, false);
            else pattern.set(patternId, false);
        }
        pattern.setColor(patternColor());
        paletteEnabled = peerColor == null && (peerId == owner
                ? own == null ? BuiltInFeatures.profileAvatarPalette() : own.palette()
                : peerId > 0 ? shared != null && shared.palette() && !personal : BuiltInFeatures.profileAvatarPalette());
        palette.update(avatar.getImageReceiver(), isAttachedToWindow() && paletteEnabled);
        for (TextView label : titles) label.setTextColor(titleColor());
        for (TextView label : subtitles) label.setTextColor(subtitleColor());
        invalidate();
    }

    private int patternColor() {
        if (peerColor != null) return peerColor.patternColor != 0 ? peerColor.patternColor
                : PeerColorActivity.adaptProfileEmojiColor(peerColor.getBgColor1(Theme.isCurrentThemeDark()));
        int base = Theme.getColor(Theme.key_actionBarDefault, provider);
        double brightness = AndroidUtilities.computePerceivedBrightness(base);
        if (brightness > .8f) {
            if (!NaConfig.INSTANCE.getDisableAvatarBlur().Bool()) return Color.WHITE;
            return Theme.getColor(Theme.getActiveTheme().isMonet() ? Theme.key_chat_botKeyboardButtonBackground
                    : Theme.key_windowBackgroundWhiteBlueText, provider);
        }
        if (brightness < .2f) return Theme.multAlpha(Theme.adaptHSV(base, .02f, .25f), .5f);
        return PeerColorActivity.adaptProfileEmojiColor(base);
    }

    private int titleColor() {
        return peerColor != null ? Color.WHITE : Theme.getColor(Theme.key_profile_title, provider);
    }

    private int subtitleColor() {
        return peerColor != null ? 0xD9FFFFFF : ColorUtils.blendARGB(titleColor(), renderer.heroColor(), .17f);
    }

    public ProfileShapeAvatarView avatar() { return avatar; }

    /** Keep text in the compact card readable; actions outside it retain their own theme. */
    public void bindIdentityText(TextView label, boolean title) {
        (title ? titles : subtitles).add(label);
        label.setTextColor(title ? titleColor() : subtitleColor());
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        pattern.attach();
        generation++;
        revalidate(true);
    }

    private void revalidate(boolean opened) {
        AndroidUtilities.cancelRunOnUIThread(refresh);
        if (!sameAccount() || !isAttachedToWindow()) return;
        refreshAppearance();
        // This is the same public-design endpoint used when opening the full profile.
        // Never load full user/chat information, and never rebind another account on completion.
        if (peerId <= 0 || peerId == owner) return;
        long delay = SharedLocalPremium.appearanceRefreshDelay(peerId);
        if (delay < 0) return;
        if (!opened && delay > 0) {
            AndroidUtilities.runOnUIThread(refresh, delay);
            return;
        }
        long request = generation;
        Runnable complete = () -> {
            if (request == generation && sameAccount() && isAttachedToWindow()) {
                refreshAppearance();
                long next = SharedLocalPremium.appearanceRefreshDelay(peerId);
                if (next >= 0) AndroidUtilities.runOnUIThread(refresh, Math.max(1000L, next));
            }
        };
        if (opened) SharedLocalPremium.loadFresh(peerId, complete);
        else SharedLocalPremium.load(peerId, complete);
        // An expired public design must not remain visible during the request.
        refreshAppearance();
    }

    @Override protected void onDetachedFromWindow() {
        generation++;
        AndroidUtilities.cancelRunOnUIThread(refresh);
        motion.stop();
        pattern.detach();
        palette.clear();
        super.onDetachedFromWindow();
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        if (sameAccount()) super.dispatchDraw(canvas);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth(), height = getHeight();
        if (width <= 0 || height <= 0 || !sameAccount()) {
            motion.stop();
            return;
        }
        boolean personalized = peerColor != null || patternId != 0;
        motion.setEnabled(renderer.isCoverAnimated(personalized), renderer.hasLiveCover());
        clip.rewind();
        clip.addRoundRect(0, 0, width, height, dp(28), dp(28), Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clip);
        canvas.drawColor(renderer.heroColor());
        if (peerColor != null) {
            boolean dark = Theme.isCurrentThemeDark();
            int base = peerColor.getBgColor1(dark), light = peerColor.getBgColor2(dark);
            if (gradientWidth != width || color1 != base || color2 != light) {
                gradientWidth = width;
                color1 = base;
                color2 = light;
                gradient.setShader(new RadialGradient(width / 2f, dp(91), dp(192),
                        light, base, Shader.TileMode.CLAMP));
            }
            canvas.drawRect(0, 0, width, height, gradient);
        }
        renderer.drawWash(canvas, width, 0, height, peerColor != null);
        if (patternId != 0 && pattern.getDrawable() instanceof AnimatedEmojiDrawable emoji
                && emoji.getImageReceiver() != null && emoji.getImageReceiver().hasImageLoaded()
                && avatar.getParent() instanceof View row && avatar.getWidth() > 0) {
            portrait.set(row.getX() + avatar.getX(), row.getY() + avatar.getY(),
                    row.getX() + avatar.getX() + avatar.getWidth(), row.getY() + avatar.getY() + avatar.getHeight());
            StarGiftPatterns.drawProfileAnimatedPattern(canvas, pattern, width, row.getBottom(), 1f, portrait, 1f);
        }
        if (renderer.coverArtVisible(personalized)) {
            if (renderer.hasLiveCover()) renderer.drawLiveCover(canvas, width, height, personalized,
                    motion.time(), motion.x(), motion.y());
            renderer.drawOrnament(canvas, width, height, peerColor != null, motion.time());
        }
        canvas.restoreToCount(save);
    }
}
