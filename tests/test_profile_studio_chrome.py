"""Protect the real Studio entry points, rounded tab viewport, and visible preview gutter."""
from pathlib import Path
import re

from java_source import java_block

SRC = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
STUDIO = SRC / "app/exteraless/settingslist"


def test_checkmark_header_keeps_the_existing_draft_transaction():
    editor = (STUDIO / "ProfileStudioEditor.java").read_text()
    header = java_block(editor, "private void createHeader()")
    assert "ImageView cancel = icon(R.drawable.msg_close," in header
    assert "ImageView done = icon(R.drawable.ic_ab_done," in header
    assert "done.setContentDescription(LocaleController.getString(R.string.Done))" in header
    assert "done.setFocusable(true)" in header
    for name in ("cancel", "done"):
        assert f"header.addView({name}, new LinearLayout.LayoutParams(dp(48), dp(48)))" in header
    for helper in ("getEdgeMargin()", "getLeftGap()", "getRightGap()", "getHeaderButtonFillColor(", "getHeaderPositiveFillColor(", "getHeaderOutlineColor("):
        assert "ChatHeaderUiHelper." + helper in header
    assert "plate.setStroke(dp(1), outline)" in java_block(editor, "private static Drawable studioHeaderPlate(")
    assert "cancel.setOnClickListener(v -> finishFragment())" in header
    assert editor.count("apply.accept(draft)") == 1
    assert header.index("preview.finishPlacementForApply()") < header.index("committed = true;") < header.index("apply.accept(draft)")
    for caller in (SRC / "org/telegram/ui/ProfileActivity.java",
                   SRC / "app/exteraless/settings/MateriallessSettingsActivity.java"):
        assert "presentFragment(ProfileStudioEditor.create(" in caller.read_text()


def test_studio_visible_card_alignment_not_just_slot_alignment():
    editor = (STUDIO / "ProfileStudioEditor.java").read_text()
    renderer = (STUDIO / "ExpressiveProfile.java").read_text()
    preview = (STUDIO / "ProfileStudioPreview.java").read_text()
    outer = int(re.search(r"private static final int GUTTER = (\d+);", editor).group(1))
    inner = int(re.search(r"PREVIEW_GUTTER = GUTTER - (\d+);", editor).group(1))
    assert outer - inner >= 0
    clip = java_block(renderer, "public void clipCard(")
    assert f"header.addRoundRect(dp({inner}), top, width - dp({inner}), bottom" in clip
    assert f"tiles.setPadding(dp({inner}), dp(6), dp({inner}), 0)" in preview
    create = java_block(editor, "public View createView(Context context)")
    assert "previewParams.leftMargin = previewParams.rightMargin = dp(PREVIEW_GUTTER)" in create
    assert "portrait.setMargins(dp(PREVIEW_GUTTER), dp(4), dp(PREVIEW_GUTTER), dp(split ? 4 : 0))" in create
    assert "portrait.gravity = split ? Gravity.CENTER_VERTICAL : Gravity.TOP" in create
    # Slot is physically symmetric, so RTL and repeated split/portrait measurement cannot
    # apply an old logical end gutter. Card and list edges both total 16dp.
    assert "portrait.setMarginEnd" not in create and "previewParams.setMarginStart" not in create


def test_scrollable_tab_strip_has_a_real_rounded_clip_and_selected_reveal():
    editor = (STUDIO / "ProfileStudioEditor.java").read_text()
    tabs = java_block(editor, "private void createTabs(")
    assert "GradientDrawable viewport = new GradientDrawable()" in tabs
    assert "viewport.setCornerRadius(dp(28))" in tabs
    assert tabs.index("bar.setBackground(viewport)") < tabs.index("bar.setClipToOutline(true)")
    assert "bar.setOverScrollMode(View.OVER_SCROLL_NEVER)" in tabs
    # Natural widths + weights fit normal fonts; wrap-content still permits a scrollable
    # child wider than the viewport (large text or translated labels).
    assert "bar.setFillViewport(true)" in tabs
    assert "label.setMinWidth(dp(48))" in tabs
    assert "label.setSingleLine(true)" in tabs and "label.setEllipsize(null)" in tabs
    assert "new LinearLayout.LayoutParams(-2, -2, 1f)" in tabs
    reveal = java_block(editor, "private void revealSelectedTab(")
    assert "selected.getLeft() - inset" in reveal and "selected.getRight() + inset" in reveal
    assert "tabBar.requestChildRectangleOnScreen(row, bounds, immediate)" in reveal
    assert "if (tabBar == bar) revealSelectedTab(true)" in tabs
    assert "else revealSelectedTab(" in tabs
    assert "revealSelectedTab(" in java_block(editor, "private void showTab(")
    assert "LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR" in editor


def test_login_and_update_chrome_follow_only_header_style():
    login = (SRC / 'org/telegram/ui/LoginActivity.java').read_text()
    chrome = java_block(login, 'private void applyLoginChrome()')
    assert 'headerStyle != 1 ? LoginTheme.containerHigh() | 0xff000000' in chrome
    assert 'if (headerStyle == 1)' in chrome
    assert 'ChatHeaderUiHelper.getHeaderButtonFillColor(resourceProvider)' in chrome
    assert 'ChatHeaderUiHelper.getHeaderOutlineColor(resourceProvider)' in chrome
    assert 'circle.setStroke(dp(1), outline)' in chrome
    assert 'outline == loginChromeOutline' in chrome
    # The settings header and bottom action surface must use independent geometry.
    update = (SRC / 'app/exteraless/settings/MateriallessUpdateActivity.java').read_text()
    assert 'ChatHeaderUiHelper.getInputEdgeMargin()' in java_block(update, 'private void applyInsets()')
    assert 'ChatHeaderUiHelper.getEdgeMargin()' in java_block(update, 'private int plateBottomPx()')
    plate = (SRC / 'app/exteraless/appearance/HeaderPlate.java').read_text()
    assert 'roundedTop ? org.telegram.messenger.AndroidUtilities.dp(28) + ChatHeaderUiHelper.getInputEdgeMargin()' in plate


def test_dialogs_preset_does_not_force_disabled_backdrop():
    dialogs = (SRC / 'org/telegram/ui/DialogsActivity.java').read_text()
    # All three presets, including materialless (0), request header pills even
    # when the user explicitly disables the independent full-width backdrop.
    assert 'headerPlateOn = usesMaterialDialogsHeader()' in dialogs
    assert 'BuiltInFeatures.headerRedesignsEnabled()' in java_block(dialogs, 'private boolean usesMaterialDialogsHeader()')
    assert 'HeaderPlate.enabled()' not in java_block(dialogs, 'private boolean usesMaterialDialogsHeader()')
    assert 'if (headerPlateOn && app.exteraless.appearance.HeaderPlate.enabled()) {' in dialogs
    assert 'if (headerPlate == null || actionBar == null)' in java_block(dialogs, 'private void updateHeaderPlate(')
