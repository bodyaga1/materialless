"""The retired visual NFT service cannot be opened, rendered or polled; native gifts and seals survive."""
from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"


def source(name):
    return (ROOT / name).read_text()


def test_no_visual_nft_client_entrypoints_or_network():
    # Keep one broad source check for regression: the five exclusive classes, all
    # their UI entry points and decoration/history service routes must stay absent.
    assert not list((ROOT / "app/exteraless/gifts").glob("*.java"))
    retired = (
        "app.exteraless.gifts", "VisualGiftSheet", "VisualGiftHistory",
        "VisualGiftProfileCard", "MateriallessGifts", "materialless_gifts",
        "materiallessGiftsRow", "hasMateriallessDecorations",
        "loadMateriallessDecorations", "setDecorationArtwork(",
        "requestGifts(", "/v1/gifts/",
    )
    for path in ROOT.rglob("*.java"):
        text = path.read_text(errors="replace")
        for marker in retired:
            assert marker not in text, (path, marker)


def test_native_gift_tab_and_profile_decoration_remain():
    profile = source("org/telegram/ui/ProfileActivity.java")
    shared = source("org/telegram/ui/Components/SharedMediaLayout.java")
    gifts = source("org/telegram/ui/Gifts/ProfileGiftsContainer.java")
    settings = source("app/exteraless/settingslist/ExpressiveSettings.java")
    chat = source("org/telegram/ui/ChatActivity.java")
    assert "new GiftSheet" in java_block(profile, "private void onGiftPermiumClicked()")
    assert "new GiftSheet" in java_block(chat, "case OPTION_GIFT:")
    assert "GiftSheet.GiftCell.Factory.asStarGift(0, userGift," in gifts
    assert "boolean hasGifts = giftsContainer != null && (giftsContainer.hasLoadedGifts()" in shared
    assert "userInfo.stargifts_count > 0" in shared
    assert "info.stargifts_count > 0" in shared
    assert "SharedLocalPremium.nameStatus(user)" in profile
    assert "SharedLocalPremium.nameStatus(user)" in settings
    assert "SharedLocalPremium.loadNameDecoration(currentUser" in chat
    assert "app.exteraless.badges.BadgesRepository.INSTANCE.firstCollectible(user.id)" in settings
    assert "app.exteraless.badges.BadgeGrant.show(ProfileActivity.this" in profile
    session = source("app/exteraless/premium/SharedLocalPremium.java")
    for route in ("/v1/seals/preferences", "/v1/seals/showcases", "/v1/seals/new-year", "/v1/seals/transfers/"):
        assert route in session
    assert "requestForAccount" in session
    assert "hasGiftSession" in session  # Shared authorization, not the retired visual NFT feature.
