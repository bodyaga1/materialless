from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"

def test_user_info_entry_does_not_focus_or_animate_before_user_can_edit():
    source = (ROOT / "org/telegram/ui/UserInfoActivity.java").read_text()
    create = java_block(source, "public View createView(")
    assert create.index("contentView.setFocusableInTouchMode(true)") < create.index("contentView.requestFocus()") < create.index("setValue()")
    assert "FOCUS_BEFORE_DESCENDANTS" in create
    for route in ["private void setValue()", "public void onResume()", "public void didReceivedNotification("]:
        assert "listView.adapter.update(entryFinished)" in java_block(source, route)
    assert "if (isOpen) entryFinished = true" in java_block(source, "public void onTransitionAnimationEnd(")
    assert "entryFinished = true" in java_block(source, "public void onBecomeFullyVisible(")
    assert "FOCUS_BLOCK_DESCENDANTS" not in source

def test_settings_avatar_palette_kept_only_during_same_identity_navigation():
    src = (ROOT / "app/exteraless/settingslist/ExpressiveSettings.java").read_text()
    assert "avatarPalette::suspend" in src
    assert "if (avatarView.isAttachedToWindow()) avatarPalette.update" in java_block(src, "private void syncAvatarPalette()")
    assert "profileAccount != account || profileOwner != owner" in java_block(src, "public void setProfile(")
