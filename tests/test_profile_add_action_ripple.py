from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"


def test_add_action_uses_only_inset_pill_ripple():
    profile = (ROOT / "org/telegram/ui/ProfileActivity.java").read_text()
    expressive = (ROOT / "app/exteraless/settingslist/ExpressiveProfile.java").read_text()
    list_view = (ROOT / "org/telegram/ui/Components/RecyclerListView.java").read_text()
    add = java_block(expressive, "private View addAction(")
    assert 'outer.setPadding(dp(14), dp(2), dp(14), dp(6))' in add
    assert 'bar.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(bg, 24, 24), ink))' in add
    assert 'bar.setDuplicateParentStateEnabled(true)' in add
    assert 'position == addMemberRow || position == addToContactsRow) ? Color.TRANSPARENT : null' in profile
    assert 'child.setPressed(pressed)' in java_block(list_view, "protected void onChildPressed(")
    assert 'color == null ? getThemedColor' in java_block(list_view, "public void setListSelectorColor(")
