from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
CHAT = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
SHEET = (ROOT / "app/exteraless/chats/QuickProfileSheet.java").read_text()


def test_avatar_entry_keeps_native_action_availability_and_classic_fallback():
    user = java_block(CHAT, "public boolean didLongPressUserAvatar(")
    channel = java_block(CHAT, "public boolean didLongPressChannelAvatar(")
    for entry in (user, channel):
        assert entry.index("if (enableMention)") < entry.index("QuickProfileSheet.show")
        assert entry.index("if (enableSearchMessages)") < entry.index("QuickProfileSheet.show")
        assert entry.index("QuickProfileSheet.show") < entry.index("AvatarPreviewer.getInstance().show")
        assert "isMaterial3ChatHeaderStyle()" in entry
        assert "!actionBar.isActionModeShowed()" in entry and "!isReport()" in entry
        assert "!isSecretChat()" in entry and "!cell.getMessageObject().isSponsored()" in entry
        assert "cell.getMessageObject() != source" in entry
    assert channel.index("FeedChannelAvatarMenu.show") < channel.index("QuickProfileSheet.show")


def test_quick_profile_is_account_bound_and_only_uses_cached_full_info():
    assert "setCurrentAccount(account)" in SHEET
    assert "placeholder.setInfo(account, peer)" in SHEET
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
    assert "Math.min(list.size(), MultiBadgeDrawable.MAX)" in SHEET


def test_private_header_long_press_does_not_replace_single_tap():
    header = CHAT[CHAT.index("// The conventional private-chat avatar"):CHAT.index("setupGlassAvatarContainer(avatarContainer);")]
    assert "setOnLongClickListener" in header and "setOnClickListener" not in header
    assert "currentEncryptedChat == null" in header and "!isTitleCentered()" in header
    assert "!UserObject.isUserSelf(currentUser)" in header
    assert "avatarContainer.openProfile(false)" in header
