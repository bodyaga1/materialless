from pathlib import Path
import subprocess
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
CHAT = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
SHEET = (ROOT / "app/exteraless/chats/QuickProfileSheet.java").read_text()
CARD = (ROOT / "app/exteraless/settingslist/CompactProfileCard.java").read_text()


def test_avatar_entry_keeps_native_action_availability_and_classic_fallback():
    user = java_block(CHAT, "public boolean didLongPressUserAvatar(")
    channel = java_block(CHAT, "public boolean didLongPressChannelAvatar(")
    for entry in (user, channel):
        assert entry.index("if (enableMention)") < entry.index("QuickProfileSheet.show")
        assert entry.index("if (enableSearchMessages)") < entry.index("QuickProfileSheet.show")
        assert entry.index("QuickProfileSheet.show") < entry.index("AvatarPreviewer.getInstance().show")
        assert "isMaterial3ChatHeaderStyle()" not in entry
        assert "!actionBar.isActionModeShowed()" in entry and "!isReport()" in entry
        assert "!isSecretChat()" in entry and "!cell.getMessageObject().isSponsored()" in entry
        assert "cell.getMessageObject() != source" in entry
    assert channel.index("FeedChannelAvatarMenu.show") < channel.index("QuickProfileSheet.show")
    assert "!BuiltInFeatures.redesignsEnabled()" in java_block(SHEET, "public static boolean show(")
    assert "isMaterial3ChatHeaderStyle()" not in SHEET


def test_quick_profile_is_account_bound_and_only_uses_cached_full_info():
    assert "setCurrentAccount(account)" in CARD
    assert "placeholder.setInfo(account, peer)" in CARD
    assert "getClientUserId() == owner" in SHEET and "getDialogId() == dialog" in SHEET
    assert "fragment.isLastFragment()" in SHEET and "handled[0]" in SHEET
    assert "getUserFull(user.id)" in SHEET and "getChatFull(chat.id)" in SHEET
    assert "loadFullUser" not in SHEET and "loadFullChat" not in SHEET
    assert "username.equals(username(currentPeer(fragment, peer)))" in SHEET


def test_badges_obey_full_profile_visibility_and_lifecycle():
    lookup = java_block(SHEET, "private static List<BadgeDTO> visibleBadges(")
    assert "u.scam || u.fake || u.verified" in lookup
    assert "c.scam || c.fake || c.verified" in lookup
    assert "getProfileBadges(peer)" in lookup
    assert "BadgesRepository.INSTANCE.addListener(listener)" in SHEET
    assert "BadgesRepository.INSTANCE.removeListener(listener)" in SHEET
    assert "drawable.attach()" in SHEET and "drawable.detach()" in SHEET
    assert "visibleBadges(latest).contains(badge)" in SHEET
    assert "Math.min(list.size(), MultiBadgeDrawable.PROFILE_MAX)" in SHEET


def test_private_header_long_press_does_not_replace_single_tap():
    header = CHAT[CHAT.index("// The conventional private-chat avatar"):CHAT.index("setupGlassAvatarContainer(avatarContainer);")]
    assert "setOnLongClickListener" in header and "setOnClickListener" not in header
    assert "currentEncryptedChat == null" in header and "!isTitleCentered()" in header
    assert "!UserObject.isUserSelf(currentUser)" in header
    assert "avatarContainer.openProfile(false)" in header


def test_user_long_press_routes_independently_of_header_style(tmp_path):
    # Execute the real user-avatar delegate's dispatch up to the native fallback
    # and the real quick-profile entrance gate; Android rendering is stubbed.
    entry = java_block(CHAT, "public boolean didLongPressUserAvatar(")
    entry = entry[:entry.index("final TLRPC.UserFull userFull")]
    entry += "nativePreviews++; return true; } return false; }"
    gate = java_block(SHEET, "public static boolean show(")
    gate = gate[:gate.index("final TLRPC.User user")]
    gate += "fragment.quickPreviews++; return true; }"
    fixture = """
public class ChatActivity {
    static class Context {}
    static class TLObject {}
    static class TLRPC {
        static class User extends TLObject { long id = 1; }
        static class Chat { boolean megagroup = true; }
    }
    static class AvatarPreviewer {
        enum MenuItem { OPEN_PROFILE, SEND_MESSAGE, MENTION, SEARCH_MESSAGES }
        interface Callback { void onMenuClick(MenuItem item); }
    }
    static class BuiltInFeatures {
        static boolean redesigns;
        static boolean redesignsEnabled() { return redesigns; }
    }
    static class app { static class exteraless {
        static class appearance { static class ChatHeaderUiHelper {
            static boolean header;
            static boolean isMaterial3ChatHeaderStyle() { return header; }
        }}
        static class chats { static class QuickProfileSheet {
            /*ENTRANCE*/
        }}
    }}
    static class ChatHeaderUiHelper extends app.exteraless.appearance.ChatHeaderUiHelper {}
    static class View {
        static final int VISIBLE = 0;
        int getVisibility() { return VISIBLE; }
    }
    static class ChatObject { static boolean isChannel(TLRPC.Chat chat) { return false; } }
    static class MessageObject {
        boolean sponsored;
        boolean isSponsored() { return sponsored; }
    }
    static class ChatMessageCell {
        int currentAccount = 1;
        MessageObject message = new MessageObject();
        MessageObject getMessageObject() { return message; }
    }
    static class ActionBar { boolean selected; boolean isActionModeShowed() { return selected; } }
    static class Controller { TLRPC.User getUser(long id) { return null; } }
    Controller getMessagesController() { return new Controller(); }
    Context getParentActivity() { return new Context(); }
    boolean isRemovingFromStack() { return false; }
    boolean isLastFragment() { return true; }
    boolean isReport() { return false; }
    boolean isInPreviewMode() { return false; }
    boolean isSecretChat() { return false; }
    int currentAccount = 1, threadMessageId = 0, quickPreviews, nativePreviews;
    boolean isTopic, isFinished;
    TLRPC.Chat currentChat = new TLRPC.Chat();
    View bottomChannelButtonsLayout, bottomOverlay;
    ActionBar actionBar = new ActionBar();
    class Delegate {
        boolean isAvatarPreviewerEnabled() { return true; }
        void openDialog(ChatMessageCell cell, TLRPC.User user) {}
        void openProfile(TLRPC.User user) {}
        void appendMention(TLRPC.User user) {}
        void openSearchWithUser(TLRPC.User user) {}
        /*ENTRY*/
    }
    public static void main(String[] args) {
        for (boolean header : new boolean[]{false, true}) {
            for (boolean enabled : new boolean[]{false, true}) {
                app.exteraless.appearance.ChatHeaderUiHelper.header = header;
                BuiltInFeatures.redesigns = enabled;
                ChatActivity chat = new ChatActivity();
                ChatMessageCell cell = new ChatMessageCell();
                assert chat.new Delegate().didLongPressUserAvatar(cell, new TLRPC.User(), 0, 0);
                assert chat.quickPreviews == (enabled ? 1 : 0);
                assert chat.nativePreviews == (enabled ? 0 : 1);
            }
        }
        BuiltInFeatures.redesigns = true;
        ChatActivity chat = new ChatActivity();
        ChatMessageCell cell = new ChatMessageCell();
        cell.currentAccount = 2;
        assert chat.new Delegate().didLongPressUserAvatar(cell, new TLRPC.User(), 0, 0);
        cell.currentAccount = 1;
        cell.message.sponsored = true;
        assert chat.new Delegate().didLongPressUserAvatar(cell, new TLRPC.User(), 0, 0);
        cell.message.sponsored = false;
        chat.actionBar.selected = true;
        assert chat.new Delegate().didLongPressUserAvatar(cell, new TLRPC.User(), 0, 0);
        assert chat.quickPreviews == 0 && chat.nativePreviews == 3;
    }
}
"""
    src = tmp_path / "ChatActivity.java"
    src.write_text(fixture.replace("/*ENTRY*/", entry).replace("/*ENTRANCE*/", gate))
    subprocess.run(["javac", str(src)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "ChatActivity"], check=True)


def test_compact_card_resolves_full_profile_design_without_changing_actions():
    identity = java_block(SHEET, "public static LinearLayout createIdentity(")
    assert "new CompactProfileCard(context, provider, account, peer)" in identity
    assert "identity.avatar()" in identity and "createLinear(84, 84)" in identity
    assert identity.index("header.addView(avatar") < identity.index("header.addView(labels")
    assert "ProfileDesignSync.ownSnapshot(owner)" in CARD
    assert "ProfileStudioSettings.foreignDesign(account, peerId)" in CARD
    assert "ProfileStudioSettings.read(account, peerId)" in CARD
    assert "ProfileStudioSettings.readShape(account, peerId)" in CARD
    assert "ProfileStudioSettings.readFrame(account, peerId)" in CARD
    assert "avatar.setDraftAppearance(effectiveShape(), frame, crop)" in CARD
    assert "shared != null && !personal" in CARD
    assert "ExpressiveProfile.userColor(account, user" in CARD
    assert "StarGiftPatterns.drawProfileAnimatedPattern" in CARD
    assert "renderer.coverArtVisible(personalized)" in CARD and "renderer.drawLiveCover" in CARD
    assert "motion.setEnabled(renderer.isCoverAnimated(personalized)" in CARD
    assert "request == generation && sameAccount() && isAttachedToWindow()" in CARD
    assert "loadFullUser" not in CARD and "loadFullChat" not in CARD
    assert "pattern.attach()" in CARD and "pattern.detach()" in CARD and "motion.stop()" in CARD
    assert "card.bindIdentityText(bio, false)" in SHEET
