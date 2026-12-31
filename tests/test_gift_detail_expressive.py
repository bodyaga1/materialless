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


def test_short_gift_sheet_has_scroll_range_and_wraps_native_prices(tmp_path):
    method = java_block(GIFT, "static int giftScrollRange(")
    probe = tmp_path / "GiftScrollRange.java"
    probe.write_text("class GiftScrollRange {" + method + """
      public static void main(String[] args) {
        for (int h : new int[]{200,400,700,1100,1600})
          for (int hero : new int[]{150,260,500})
            for (int details : new int[]{0,170,700,1500})
              for (int collapse : new int[]{0,50,100,150}) {
                int opening=Math.max(0,h-hero-details);
                int range=giftScrollRange(h,hero,details,opening,collapse);
                assert range>=collapse;
                assert opening+hero+details-range<=h;
                assert range==Math.max(collapse,Math.max(0,hero+details-h));
              }
        assert giftScrollRange(800,280,400,120,165)==165;
      }
    }""")
    subprocess.run(["java", "-ea", str(probe)], check=True)
    container=java_block(GIFT,"private class ContainerView extends FrameLayout")
    assert 'new ScrollView(context)' in container
    assert 'giftViewport + giftMaxScroll' in container
    assert 'setMeasuredDimension(MeasureSpec.getSize(widthSpec), Math.max(0, getLayoutParams().height))' in container
    assert 'giftScroller.onInterceptTouchEvent(event)' in container and 'giftScroller.onTouchEvent(event)' in container
    assert 'giftOpeningTop() - giftScrollY()' in container
    assert 'giftScroller.smoothScrollTo(0, next)' in container
    assert 'recyclerListView.setVisibility(active ? INVISIBLE : VISIBLE)' in container
    assert 'container.usesGiftScroller() && container.giftScrollY() > 0' in java_block(GIFT,"protected boolean canDismissWithSwipe()")
    price=java_block(GIFT,"private void addExpressiveGiftValue(")
    assert 'R.drawable.star_small_inner' in price and 'value.setCompoundDrawablesRelative(star, null, null, null)' in price
    assert 'control.setSingleLine(false)' in price and 'LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT' in price
    assert 'control.setOnClickListener(v -> action.run())' in price
    assert 'addExpressiveGiftValue(getString(R.string.Gift2Value), amount, true, sale, this::convert)' in GIFT
    assert 'addExpressiveGiftValue(getString(R.string.GiftValue2), "~" + roundedValue, false' in GIFT
    assert 'addGiftPriceRow(savedStarGift.gift.stars + savedStarGift.upgrade_stars' in GIFT
    assert 'addGiftPriceRow(stargift.stars + upgrade_stars' in GIFT
