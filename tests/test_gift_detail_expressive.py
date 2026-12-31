"""Expressive gift detail preserves the native gift data/actions and scroll geometry."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
GIFT = (ROOT / "Stars/StarGiftSheet.java").read_text()
TABLE = (ROOT / "Components/TableView.java").read_text()


class ExpressiveGiftDetailTest(unittest.TestCase):
    def test_scoped_gift_paths_and_native_actions(self):
        config = java_block(GIFT, "private void configureGiftDetails()")
        self.assertIn("BuiltInFeatures.expressiveSettings()", config)
        self.assertIn("walletTransaction == null && walletCollectible == null", config)
        self.assertIn("!rolling && (roller == null || !roller.isRolling())", config)
        self.assertEqual(GIFT.count("configureGiftDetails();"), 3)
        self.assertIn("return giftCards ? new GiftCardRow(getContext()) : new TableRow(getContext());", TABLE)
        self.assertIn("hasOptions = backdrop[0] != null || showOptions || materialGiftCard", GIFT)
        self.assertIn("options.getItemsCount() == 0", GIFT)
        for action in ("this::toggleShow", "this::openTransfer", "this::openWalletTransfer", "this::openOnchainSell"):
            self.assertIn(action, java_block(GIFT, "private void onMenuPressed(View btn)"))
        self.assertIn("row = tableView.addRow(name, attr.name, rarity, onClick, color[0]);", GIFT)
        self.assertIn("((TableView.TableRowContent) row.getChildAt(1)).getChildAt(0)", GIFT)

    def test_scroll_reuses_live_views_and_keeps_fixed_spacers(self):
        method = java_block(GIFT, "private void updateGiftCollapse(float scroll)")
        for view in ("imageLayout", "infoHeading", "layout[PAGE_INFO]", "buttonsLayout", "messageTextView[PAGE_INFO]"):
            self.assertIn(view, method)
        self.assertNotIn("requestLayout", method)
        self.assertNotIn("setGiftImage", method)
        translation = java_block(GIFT, "public void updateTranslations()")
        self.assertIn("topView.updateGiftCollapse(top - raw)", translation)
        self.assertIn("infoLayout.setTranslationY(raw + topView.getRealHeight())", translation)
        self.assertIn("topView.getFinalHeight(),", GIFT)
        self.assertIn("topView.getY() + topView.getDisplayedHeight()", GIFT)
        self.assertIn("event.getY() >= getDisplayedHeight()", GIFT)
        self.assertIn("ev.getY() + getY() < topView.getY() + topView.getDisplayedHeight()", GIFT)

    def test_card_rows_are_gated_and_support_wide_narrow_rtl(self):
        self.assertIn("if (!giftCards || MeasureSpec.getMode(widthSpec)", TABLE)
        self.assertIn("getConfiguration().fontScale > 1.25f", TABLE)
        self.assertIn("int left = LocaleController.isRTL ? width - x - w : x", TABLE)
        self.assertIn("GRID_ATTRIBUTES = 3, GRID_PAIR = 2", TABLE)
        self.assertEqual(TABLE.count("if (table.giftCards) {"), 3)
        for attr in ("Gift2AttributeModel", "Gift2AttributeSymbol", "Gift2AttributeBackdrop", "Gift2Quantity", "GiftValue2"):
            self.assertIn(attr, java_block(TABLE, "private int giftGridKind(View row)"))

    @unittest.skipUnless(shutil.which("java"), "Java required")
    def test_collapse_endpoints_and_pinned_body_boundary(self):
        methods = "\n".join(java_block(GIFT, s) for s in (
            "static float giftPinnedTop(", "static float giftCollapseFraction(", "static float giftCompactHeight(",
        ))
        harness = """
class GiftCollapseTest {
    // METHODS
    static void near(float v, float expected) { assert Math.abs(v - expected) < .02f : v + " != " + expected; }
    public static void main(String[] args) {
        for (int headingTop : new int[]{170, 184}) {
            for (int heading : new int[]{24, 48, 96, 180}) {
                for (int extra : new int[]{0, 60, 160}) {
                    float expanded = headingTop + heading + extra;
                    float target = Math.max(92, heading * .8f + 20);
                    float compact = giftCompactHeight(expanded, headingTop, heading, target);
                    assert compact > 0 && compact <= expanded;
                    float distance = expanded - compact;
                    near(giftCollapseFraction(-10, distance), 0);
                    near(giftCollapseFraction(distance * 2, distance), 1);
                    float previous = expanded;
                    for (int i = 0; i <= 100; i++) {
                        float scroll = distance * i / 100;
                        float fraction = giftCollapseFraction(scroll, distance);
                        float visible = expanded + (compact - expanded) * fraction;
                        near(visible, expanded - scroll);
                        assert visible <= previous + .02f;
                        previous = visible;
                    }
                    near(previous, compact);
                    for (int opened : new int[]{0, 100, 300}) {
                        for (int i = 0; i <= 100; i++) {
                            float raw = opened - distance * i / 100;
                            float top = giftPinnedTop(raw, opened, distance);
                            near(top, opened);
                            near(giftCollapseFraction(top - raw, distance), i / 100f);
                        }
                        float raw = opened - distance - 20;
                        near(giftPinnedTop(raw, opened, distance), Math.max(0, opened - 20));
                    }
                    assert expanded - distance - 50 < compact; // body can scroll underneath pinned header
                    near(giftCollapseFraction(0, distance), 0); // reverse reaches expanded
                }
            }
        }
        near(giftCollapseFraction(100, 0), 0);
    }
}
"""
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp) / "GiftCollapseTest.java"
            path.write_text(harness.replace("// METHODS", methods))
            subprocess.run(["java", "-ea", str(path)], check=True)


def test_gift_to_stars_uses_destructive_native_bottom_sheet_confirmation():
    from java_source import java_block
    from pathlib import Path
    source = (Path(__file__).resolve().parents[1] /
              "TMessagesProj/src/main/java/org/telegram/ui/Stars/StarGiftSheet.java").read_text()
    convert = java_block(source, "private void convert()")
    sheet = java_block(source, "private void showExpressiveConvertConfirmation(")
    assert 'formatPluralString("Gift2ConvertText2", withinDays' in convert
    assert 'getString(R.string.StarsTransactionHidden)' in convert
    assert 'final Runnable confirm = () -> {' in convert
    assert convert.count('new TL_stars.convertStarGift()') == 1
    assert convert.index('!canConvert()', convert.index('final Runnable confirm')) < convert.index('sendRequest(req')
    assert 'messageObject != sourceMessage || savedStarGift != sourceGift' in convert
    assert 'action.convert_stars != convert_stars' in convert
    assert 'showExpressiveConvertConfirmation(confirmationText, convert_stars, confirm)' in convert
    assert '.setPositiveButton(getString(R.string.Gift2ConvertButton), (di, w) -> confirm.run())' in convert
    assert 'new app.exteraless.settingslist.ExpressiveActionSheet(' in sheet
    assert 'replaceStarsWithPlain("⭐️ " + LocaleController.formatNumber(stars' in sheet
    assert 'sheet.addContentView(detail)' in sheet
    assert 'sheet.addConfirmationButtons(getString(R.string.Cancel), getString(R.string.Gift2ConvertButton), true, confirm)' in sheet
    assert 'sheet.prioritizeContentScrolling()' in sheet
    assert 'sendRequest(' not in sheet and 'confirm.run()' not in sheet
