"""The gallery uses one real, theme-aware header for both the title and right-side menu."""
from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
SOURCE = (ROOT / "Components/ChatAttachAlert.java").read_text()
BAR = (ROOT / "ActionBar/SimpleActionBar.java").read_text()
STATE = (ROOT / "Components/ChatAttachAlertHeader.java").read_text()


def test_gallery_menu_fill_is_never_delayed_until_end_of_header_animation():
    assert "simpleActionBar.setSolidButtons(true)" in SOURCE
    assert "headerMoreItem = simpleActionBar.createMenu().addItem(" in SOURCE
    assert "containerView.addView(selectedMenuItem," not in SOURCE
    draw = java_block(BAR, "private void drawSolidButtons(")
    assert "getRowTop() + getRowHeight() / 2f" in draw
    assert "item.getAlpha() * (1f - s) * (1f - a)" in draw
    assert "dp(23)" in draw
    transition = java_block(STATE, "private void apply()")
    assert "simpleBar.setAlpha(simpleAlpha)" in transition
    assert "simpleBar.setVisibility(simpleAlpha > 0 ? View.VISIBLE : View.INVISIBLE)" in transition


def test_relayout_and_selection_keep_menu_in_correct_surface():
    placement = java_block(SOURCE, "private void applyHeaderPlacement(")
    assert "simpleActionBar.setTranslationY(m.headerRowTop - m.insetTop)" in placement
    assert "m.headerRowTop = Math.max(m.insetTop, m.sheetTop - dp(1))" in SOURCE
    assert "simpleActionBar.setRowHeight(m.headerRowHeight)" in SOURCE
    assert "simpleActionBar.setStatusBarInset" in SOURCE
    anchor = java_block(BAR, "public boolean getMenuItemGlassRect(")
    assert "getRowTop() + getRowHeight() / 2f" in anchor
    assert "itemMenu.getX() + item.getX() + item.getWidth() / 2f" in anchor


def test_selected_media_title_matches_menu_capsule_without_changing_other_pickers():
    selection = java_block(SOURCE, "void fillPhotoHeaderSpec(")
    assert "avatarPicker != 0 || storyMediaPicker || isPhotoPicker" in selection
    assert "spec.halfTitle = selectedTextView" in selection
    assert "spec.halfTitleClick" in selection
    apply = java_block(SOURCE, "private void applyHeaderSpec(")
    assert "simpleActionBar.setTitleAnimated(title, titleArrow" in apply
    assert "headerMoreItem.setShown(spec.more, animated)" in apply
    assert "simpleActionBar.setSettingsTitlePlate(true)" in SOURCE
    assert "getTitlePillLeft()" in java_block(BAR, "public boolean getMenuItemGlassRect(")
    assert "if (solidButtons && settingsTitlePlate) return settingsTitleInset" in BAR
