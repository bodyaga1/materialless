from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"


def test_add_action_uses_only_inset_pill_ripple():
    profile = (ROOT / "org/telegram/ui/ProfileActivity.java").read_text()
    expressive = (ROOT / "app/exteraless/settingslist/ExpressiveProfile.java").read_text()
    list_view = (ROOT / "org/telegram/ui/Components/RecyclerListView.java").read_text()
    add = java_block(expressive, "private View addAction(")
    assert 'outer.setPadding(dp(14), 0, dp(14), 0)' in add
    assert 'outer.setBackground' not in add
    assert 'bar.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(bg, 24, 24), ink))' in add
    assert 'bar.setDuplicateParentStateEnabled(true)' in add
    assert 'position == addMemberRow || position == addToContactsRow) ? Color.TRANSPARENT : null' in profile
    assert 'child.setPressed(pressed)' in java_block(list_view, "protected void onChildPressed(")
    assert 'color == null ? getThemedColor' in java_block(list_view, "public void setListSelectorColor(")

def test_add_action_uses_shared_press_motion_without_intercepting_list_taps():
    expressive = (ROOT / "app/exteraless/settingslist/ExpressiveProfile.java").read_text()
    motion = (ROOT / "app/exteraless/appearance/MaterialMotion.java").read_text()
    profile = (ROOT / "org/telegram/ui/ProfileActivity.java").read_text()
    add = java_block(expressive, "private View addAction(")
    assert 'MaterialMotion.pressCard(bar, false)' in add
    assert 'MaterialMotion.pressCard(outer' not in add
    assert 'setOnClickListener' not in add and 'setOnTouchListener' not in add
    assert 'bar.setDuplicateParentStateEnabled(true)' in add
    detached = java_block(add, "public void onViewDetachedFromWindow(View v)")
    assert 'v.setPressed(false)' in detached and 'bar.jumpDrawablesToCurrentState()' in detached
    shared = java_block(motion, "public static void pressCard(View view, boolean passive)")
    assert 'if (!enabled()) return;' in shared
    assert 'applyPress(view, .06f, .9f)' in shared
    assert 'ScaleStateListAnimator.reset(view)' in java_block(motion, 'public static void applyPress(')
    assert 'if (!passive) return;' in shared
    assert 'expressiveProfile.addMember(mContext) : expressiveProfile.addContact(mContext)' in profile
