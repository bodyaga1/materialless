package app.exteraless.settingslist;

import java.util.ArrayList;
import java.util.List;

import app.exteraless.badges.MultiBadgeDrawable;
import app.exteraless.gifts.MateriallessGifts;
import app.exteraless.premium.SharedLocalPremium;

import com.exteragram.messenger.api.dto.BadgeDTO;
import com.exteragram.messenger.badges.BadgesController;

import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

/** Read-only snapshot of the same identity decorations the real profile resolves. Never part of a preset. */
record ProfileStudioIdentity(String name, long pattern, long status, boolean collectibleStatus, boolean premiumStar,
                             TLRPC.Document giftArtwork, String giftFallback, String giftName,
                             long botVerification, int warning, boolean verified, List<Badge> badges) {

    record Badge(long documentId, String label) {}

    static ProfileStudioIdentity resolve(int account, TLObject peer, CharSequence displayedName) {
        TLRPC.User user = peer instanceof TLRPC.User ? (TLRPC.User) peer : null;
        TLRPC.Chat chat = peer instanceof TLRPC.Chat ? (TLRPC.Chat) peer : null;
        String name = displayedName != null ? displayedName.toString()
                : user != null ? UserObject.getUserName(user) : chat != null && chat.title != null ? chat.title : "";
        long pattern = 0, bot = 0;
        TLRPC.EmojiStatus status = null;
        TLRPC.Document giftArtwork = null;
        String giftFallback = null, giftName = null;
        int warning = -1;
        boolean verified = false, premiumStar = false;
        if (user != null) {
            SharedLocalPremium.Appearance shared = user.self ? null : SharedLocalPremium.appearance(user.id);
            pattern = shared != null && shared.emoji != 0 ? shared.emoji : UserObject.getProfileEmojiId(user);
            // Do not infer Premium from the user's raw status: the same actual profile functions
            // distinguish server-owned Premium from hidden/expired Local Premium.
            status = SharedLocalPremium.nameStatus(user);
            premiumStar = DialogObject.getEmojiStatusDocumentId(status) == 0 && SharedLocalPremium.showNameStar(user);
            bot = user.bot_verification_icon;
            warning = user.scam ? 0 : user.fake ? 1 : -1;
            verified = user.verified;
            org.json.JSONObject gift = MateriallessGifts.badge(user.id);
            if (gift != null) {
                giftArtwork = MateriallessGifts.cachedArtwork(account, gift);
                giftFallback = gift.optString("icon", "🎁");
                giftName = gift.optString("title");
                status = null;
                premiumStar = false;
            }
        } else if (chat != null) {
            pattern = ChatObject.getProfileEmojiId(chat);
            status = chat.emoji_status;
            bot = chat.bot_verification_icon;
            warning = chat.scam ? 0 : chat.fake ? 1 : -1;
            verified = chat.verified;
        }
        // Scam/fake and Telegram verification always take precedence over local badges, as in ProfileActivity.
        ArrayList<Badge> badges = new ArrayList<>();
        if (peer != null && warning < 0 && !verified) {
            for (BadgeDTO badge : BadgesController.INSTANCE.getProfileBadges(peer)) {
                if (badge == null || badge.getDocumentId() <= 0
                        && !app.exteraless.badges.SupporterBadge.isDisplayId(badge.getDocumentId())) continue;
                badges.add(new Badge(badge.getDocumentId(), badge.getText()));
                if (badges.size() == MultiBadgeDrawable.PROFILE_MAX) break;
            }
        }
        long document = DialogObject.getEmojiStatusDocumentId(status);
        return new ProfileStudioIdentity(name, Math.max(0, pattern), document,
                document != 0 && status instanceof TLRPC.TL_emojiStatusCollectible, premiumStar,
                giftArtwork, giftFallback, giftName, Math.max(0, bot), warning,
                warning < 0 && verified, List.copyOf(badges));
    }

    boolean gift() { return giftFallback != null; }
    boolean hasPattern() { return pattern > 0; }
}
