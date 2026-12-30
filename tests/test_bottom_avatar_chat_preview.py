"""Bottom avatar preview must be live, independently scrollable and read-only."""
from pathlib import Path
import unittest
import shutil
import subprocess
import tempfile
from java_source import java_block

UI = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
CHAT = (UI / "ChatActivity.java").read_text()
DIALOGS = (UI / "DialogsActivity.java").read_text()
LAYOUT = (UI / "ActionBar/ActionBarLayout.java").read_text()
POPUP = (UI / "ActionBar/ActionBarPopupWindow.java").read_text()
TILE = (UI / "ActionBar/ActionBarMenuSubItem.java").read_text()

class BottomAvatarChatPreviewTest(unittest.TestCase):
    def test_scoped_entry_points(self):
        self.assertIn("return showChatPreview(cell, true);", DIALOGS)
        self.assertIn("return showChatPreview(cell, false);", DIALOGS)
        self.assertIn("avatarPreview && !isCommunityCell && !onlySelect", DIALOGS)
        self.assertIn("chatActivity1.bottomAvatarPreview = bottomPreview;", DIALOGS)
        self.assertIn("!bottomPreview && AndroidUtilities.displaySize.x > AndroidUtilities.displaySize.y", DIALOGS)
        self.assertIn("presentFragmentAsPreviewWithMenu(previewActivity[0] = chatActivity1, previewMenu[0])", DIALOGS)
        self.assertIn("parentFragment.showChatPreview(cell, true)", (UI / "Adapters/DialogsAdapter.java").read_text())
        self.assertIn("parentFragment.showChatPreview(this, true)", (UI / "Cells/DialogCell.java").read_text())

    def test_live_scroll_and_explicit_entry(self):
        self.assertIn("containerViewBack.addView(wrappedView)", LAYOUT)
        self.assertIn("layoutParams.topMargin = bottom - layoutParams.height", LAYOUT)
        self.assertIn("layoutParams.topMargin = getMeasuredHeight()", LAYOUT.replace("menuParams.topMargin", "layoutParams.topMargin"))
        self.assertIn("&& !pressActionBar && MathUtils.distance", CHAT)
        self.assertIn("return super.dispatchTouchEvent(ev) || r;", CHAT)
        self.assertIn("if (ev.getY() < y) parentLayout.expandPreviewFragment();", CHAT)
        self.assertIn("openItem.setOnClickListener(v -> parentLayout.expandPreviewFragment())", DIALOGS)
        self.assertIn("AndroidUtilities.removeFromParent(previewMenu)", java_block(LAYOUT, "public void expandPreviewFragment()"))

    def test_no_preview_read_acknowledgement_or_draft_save(self):
        self.assertIn("return bottomAvatarPreview;", java_block(CHAT, "private boolean isBottomAvatarPreview()"))
        self.assertIn("if (isBottomAvatarPreview()) return;", java_block(CHAT, "public void saveDraft()"))
        self.assertIn("if (!isBottomAvatarPreview()) getMessagesController().markDialogAsReadNow", java_block(CHAT, "public void onPause()"))
        self.assertIn("if (isBottomAvatarPreview() || object == null)", java_block(CHAT, "private void markSponsoredAsRead("))
        self.assertIn("!isBottomAvatarPreview() && messageObject != null && fragmentOpened", CHAT)
        self.assertIn("!paused && !inPreviewMode", CHAT)
        self.assertIn("bottomAvatarPreview = false;", java_block(CHAT, "public void setInPreviewMode("))

    def test_menu_actions_keep_confirmation(self):
        self.assertIn("performSelectedDialogsAction(dialogIdArray, delete, false, false);", DIALOGS)
        self.assertIn("AlertsCreator.createClearOrDeleteDialogAlert(DialogsActivity.this", DIALOGS)
        self.assertIn("previewMenu[0].setBottomChatPreview()", DIALOGS)
        self.assertIn("previewMenu[0].layoutBottomChatPreviewTiles", DIALOGS)
        self.assertIn("row.addView(item, lp)", POPUP)
        self.assertIn("linearLayout.addView(item, lp)", POPUP)
        self.assertIn("getSwipeBack().openForeground(foldersMenu[0])", DIALOGS)
        self.assertIn("getSwipeBack().closeForeground()", DIALOGS)
        self.assertIn("scrollViewForBottomPreview(foldersMenuView)", DIALOGS)

    def test_reduced_motion_and_outside_dismiss(self):
        self.assertIn("previewMenu.bottomChatPreview && !routeMotionEnabled", LAYOUT)
        self.assertIn("if (bottomPreview && !routeMotionEnabled)", java_block(LAYOUT, "public void expandPreviewFragment()"))
        self.assertIn("if (ev.getY() < bottomPreviewSheetTop())", LAYOUT)
        self.assertIn("else if (dy > dp(48)) finishPreviewFragment();", LAYOUT)
        self.assertIn("drawBottomChatPreviewSheet(canvas)", LAYOUT)
        self.assertIn("new float[]{radius, radius, radius, radius, 0, 0, 0, 0}", LAYOUT)
        self.assertIn("return super.dispatchTouchEvent(ev) || ev.getY() >= bottomPreviewSheetTop()", LAYOUT)
        self.assertIn("setBackground(null)", java_block(POPUP, "public void setBottomChatPreview()"))

    @unittest.skipUnless(shutil.which("java"), "JDK required")
    def test_action_tile_grouping_at_all_counts_and_accessible_widths(self):
        methods = "\n".join(java_block(POPUP, signature) for signature in (
            "static boolean bottomPreviewUsesTwoColumns(", "static boolean bottomPreviewCompactTile(",
        ))
        harness = """
class TileGroupingTest {
    // METHODS
    public static void main(String[] args) {
        for (int width = 180; width <= 900; width += 10) {
            for (float scale : new float[]{1f, 1.4f, 1.65f, 2f}) {
                boolean paired = bottomPreviewUsesTwoColumns(width, 280, scale);
                assert paired == (width >= 280 && scale < 1.65f);
                for (int count = 2; count < 10; count++) {
                    int compact = 0;
                    for (int i = 0; i < count; i++) {
                        boolean tile = bottomPreviewCompactTile(i, count, paired);
                        if (i == 0 || i == count - 1 || !paired) assert !tile;
                        if (tile) compact++;
                    }
                    assert compact == (paired ? ((count - 2) / 2) * 2 : 0);
                }
            }
        }
        assert bottomPreviewCompactTile(1, 6, true);
        assert bottomPreviewCompactTile(4, 6, true);
    }
}
"""
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "TileGroupingTest.java"
            path.write_text(harness.replace("// METHODS", methods))
            subprocess.run(["java", "-ea", str(path)], check=True)
        self.assertIn("new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f)", POPUP)
        self.assertIn("lp.setMarginStart(dp(6))", POPUP)
        self.assertIn("TypedValue.COMPLEX_UNIT_SP", java_block(TILE, "void configureBottomPreviewTile("))
        self.assertIn("Gravity.START", java_block(TILE, "void configureBottomPreviewTile("))
