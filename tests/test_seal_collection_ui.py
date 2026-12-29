"""Collection entry points keep issued seals separate from the public preference."""
from pathlib import Path
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"

def test_profile_collection_row_and_click():
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
    rows = java_block(profile, "public void updateRowsIds()")
    assert "sealCollectionRow = -1;" in rows
    assert "collectionOf(userId).isEmpty()" in rows
    assert "sealCollectionRow = rowCount++" in rows
    assert "new app.exteraless.badges.ProfileSealCollectionCard" in profile
    assert "new app.exteraless.badges.SealCollectionActivity(userId)" in profile
    assert "if (newItemPosition == sealCollectionRow) return false;" in profile
    assert "put(++pointer, sealCollectionRow, sparseIntArray);" in profile

def test_main_seal_choice_and_previews():
    root = JAVA / "app/exteraless/badges"
    screen = (root / "SealCollectionActivity.java").read_text()
    preference = (root / "SealPreferences.java").read_text()
    controller = (JAVA / "com/exteragram/messenger/badges/BadgesController.java").read_text()
    settings = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    assert "Badge" in screen and "collectionOf(owner)" in screen
    assert "if (own())" in screen and "toggleProfile(badge)" in screen
    assert "selected.size() >= 3" in screen
    assert "seal.setOnClickListener(v -> open.run())" in screen
    assert "SharedLocalPremium.linkForGifts" in screen
    assert "getClientUserId() != owner" in preference
    assert "collectibleOf(owner, badge.kind.displayId)" in preference
    assert "displayBadgesOf(id)" in controller
    assert "profileBadgesOf(user.id)" in controller
    assert "selectProfile(currentAccount, owner, selected" in screen
    assert "SealCollectionActivity(getUserConfig().getClientUserId())" in settings
