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
            "static float giftSheetTop(", "static float giftCollapseFraction(", "static float giftCompactHeight(",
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
                    for (int free : new int[]{-300, -100, 0, 100, 300}) {
                        int E = Math.round(expanded), M = 400, V = E + M + free;
                        for (int i = 0; i <= (int) distance; i++) {
                            float top = giftSheetTop(V, E, M, i, distance);
                            near(top, Math.max(0, free + i));
                            float raw = top - i;
                            near(giftCollapseFraction(top - raw, distance), i / distance);
                            // Sender follows displayed hero without introducing a second gap.
                            near(raw + expanded, top + expanded - i);
                            if (free + i >= 0) near(raw + E + M, V);
                        }
                        near(giftSheetTop(V, E, M, (int) Math.ceil(distance) + 20, distance), Math.max(0, free + distance));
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
    assert 'giftVisualTop(0) - giftScrollY()' in container
    assert 'giftOpeningTop() - giftScrollY()' in container  # accessibility fallback when hero cannot morph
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


def test_material_gift_pager_uses_one_coordinate_space_and_settled_identity():
    transform = java_block(GIFT, "protected void setTranslationX(View view, float tx)")
    flat = transform.split("} else if (getMeasuredWidth()", 1)[0]
    assert 'if (useMaterialGiftPaging())' in flat
    assert 'view.setTranslationX(tx)' in flat
    assert 'view.setScaleX(1f)' in flat and 'view.setRotationY(0f)' in flat
    assert 'backgroundPaddingLeft' not in flat
    assert 'view.setRotationY(t * 10)' in transform  # classic non-Material view is unchanged
    assert "if (useMaterialGiftPaging()) return Math.max(1, getMeasuredWidth())" in GIFT
    swap = java_block(GIFT, "protected void swapViews()")
    assert swap.index("if (useMaterialGiftPaging()) return;") < swap.index("AndroidUtilities.runOnUIThread")
    assert "finishGiftPaging()" in java_block(GIFT, "protected void onScrollEnd()")
    assert 'finishGiftPaging()' in java_block(GIFT, 'public void onTabAnimationUpdate(boolean manual)')
    finish = java_block(GIFT, "private void finishGiftPaging()")
    assert 'viewPager.getCurrentView() != selectedPage' in finish
    assert 'viewPager.isPaging()' in finish
    assert 'selected.sheet()' in finish and 'selectedSheet.savedStarGift' in finish
    assert 'selectedSheet.slugStarGift' in finish
    assert 'getNeighbourSavedGift(' not in finish and 'getNeighbourSlugGift(' not in finish
    assert 'isDismissed()' in finish
    assert 'giftPagerHandoffPending' in finish
    assert 'giftPagerRefreshPending' in finish
    notify = java_block(GIFT, "public void didReceivedNotification(")
    assert 'viewPager.isPaging() || giftPagerHandoffPending' in notify
    assert 'giftPagerRefreshPending = true' in notify
    pager = (ROOT / 'Components/ViewPagerFixed.java').read_text()
    assert 'startedTracking || tabsAnimationInProgress || isManualScrolling()' in java_block(pager, 'public boolean isPaging()')


def test_mixed_height_pager_top_is_continuous_in_both_directions(tmp_path):
    method = java_block(GIFT, "static float giftPagerTop(")
    probe = tmp_path / "GiftPagerGeometry.java"
    probe.write_text("class GiftPagerGeometry {" + method + r"""
      static void near(float a, float b) { assert Math.abs(a-b)<.01f : a + " != " + b; }
      public static void main(String[] args) {
        for (int w : new int[]{240, 392, 700, 1600}) {
          for (int start : new int[]{0, 29, 250, 500}) {
            for (int end : new int[]{0, 89, 350, 600}) {
              for (int dir : new int[]{-1, 1}) {
                float prev = start;
                for (int pixel=0;pixel<=w;pixel++) {
                  float y=giftPagerTop(start,end,pixel*dir,w);
                  near(y, giftPagerTop(end,start,(w-pixel)*-dir,w));
                  assert Math.abs(y-prev)<=Math.abs(end-start)/(float)w+.01f;
                  assert y>=Math.min(start,end)-.01f && y<=Math.max(start,end)+.01f;
                  near(start+(y-start),end+(y-end));
                  prev=y;
                }
                near(giftPagerTop(start,end,0,w),start);
                near(giftPagerTop(start,end,dir*w,w),end);
                near(giftPagerTop(start,end,dir*w*2,w),end);
              }
            }
          }
        }
      }
    }""")
    subprocess.run(["java", "-ea", str(probe)], check=True)
    align = java_block(GIFT, "private void alignGiftPageTops(")
    assert 'fromTop = from.pagingTop(), toTop = to.pagingTop()' in align
    assert 'pages[0].getTranslationX(), width' in align
    assert 'from.setGiftPagerOffset(sharedTop - fromTop)' in align
    assert 'to.setGiftPagerOffset(sharedTop - toTop)' in align
    assert 'alignGiftPageTops(viewPages, getMeasuredWidth())' in GIFT
    translations = java_block(GIFT, "public void updateTranslations()")
    assert translations.index('topView.updateGiftCollapse(top - raw)') < translations.index('raw += giftPagerOffset')
    assert 'top += giftPagerOffset' in translations
    assert 'buttonContainer.setTranslationY' not in translations


def test_material_gift_top_gap_matches_side_gap_without_adding_a_second_margin(tmp_path):
    assert 'GIFT_CARD_SIDE_INSET = 14, GIFT_CARD_LOCAL_TOP_INSET = 4' in GIFT
    extra = java_block(GIFT, "private int giftHeaderExtraTop()")
    assert 'dp(GIFT_CARD_SIDE_INSET) - dp(GIFT_CARD_LOCAL_TOP_INSET)' in extra
    assert 'usesGiftScroller()' in extra
    assert 'getBottomHeight() - giftHeaderExtraTop()' in java_block(GIFT, "private int giftOpeningTop()")
    assert 'topView.getFinalHeight() + giftHeaderExtraTop(), metadata' in GIFT
    assert 'giftCardRect.set(getPaddingLeft() + dp(GIFT_CARD_SIDE_INSET), dp(GIFT_CARD_LOCAL_TOP_INSET)' in GIFT
    translations = java_block(GIFT, "public void updateTranslations()")
    assert translations.index('topView.updateGiftCollapse(top - raw)') < translations.index('raw += headerInset')
    assert 'top += headerInset' in translations
    assert translations.count('raw += headerInset') == 1
    assert translations.count('top += headerInset') == 1
    # True layout inset keeps the full metadata visible at max scroll, even when
    # the available viewport is short. Both expanded and compact origins share it.
    scroll_range = java_block(GIFT, "static int giftScrollRange(")
    sheet_top = java_block(GIFT, "static float giftSheetTop(")
    probe = tmp_path / "GiftGapGeometry.java"
    probe.write_text("class GiftGapGeometry {" + scroll_range + sheet_top + """
      public static void main(String[] args) {
        for(float density : new float[]{1,1.25f,2,2.7f,3.5f}){
          int side=(int)Math.ceil(14*density), local=(int)Math.ceil(4*density),extra=side-local;
          for(int viewport : new int[]{200,400,700,1100})
            for(int hero : new int[]{150,260,500})
              for(int details : new int[]{0,170,700,1500}){
                int opening=Math.max(0,viewport-hero-details-extra);
                int range=giftScrollRange(viewport,hero+extra,details,opening,100);
                assert opening+hero+extra+details-range<=viewport;
                for(int scroll=0;scroll<=range;scroll++){
                    float outer=giftSheetTop(viewport,hero+extra,details,scroll,100),raw=outer-scroll;
                    float heroOrigin=outer+extra, heroBg=heroOrigin+local;
                    assert Math.abs(heroBg-outer-side)<.01f;
                }
              }
        }
      }
    }""")
    subprocess.run(["java", "-ea", str(probe)], check=True)


def test_gift_pager_translation_clock_and_rebind_are_continuous(tmp_path):
    """Drive the real translation override without invoking dispatchDraw (GPU property-only frames)."""
    transform = java_block(GIFT, "protected void setTranslationX(View view, float tx)")
    methods = "\n".join(java_block(GIFT, signature) for signature in (
        "private ContainerView giftPageContainer(",
        "static float giftPagerTop(",
        "private void alignGiftPageTops(",
    ))
    container_methods = "\n".join(java_block(GIFT, signature) for signature in (
        "public float top()",
        "private float handoffOffset(",
        "private float pagingTop()",
        "private void stopGiftHandoffAnimation()",
        "private void clearGiftHandoff()",
        "private void beginGiftHandoff(",
        "private void finishGiftHandoff()",
    )).replace("app.exteraless.appearance.MaterialMotion", "MaterialMotion")
    # java_block resolves the first public top() above, which is the ContainerView method.
    probe = tmp_path / "GiftPagerClock.java"
    probe.write_text(r"""
import java.util.function.Consumer;
class GiftPagerClock {
    static final int VISIBLE=0;
    int width=1080, backgroundPaddingLeft=12;
    static class View{
        static final int VISIBLE=0;
        float tx;int w=1080, visibility=VISIBLE;boolean attached=true;
        void setTranslationX(float x){tx=x;}float getTranslationX(){return tx;}
        int getWidth(){return w;}int getMeasuredWidth(){return w;}
        int getMeasuredHeight(){return 2354;}int getVisibility(){return visibility;}
        boolean isAttachedToWindow(){return attached;}
        void setScaleX(float scale){}void setRotationY(float rotate){}void setPivotX(float pivot){}
        void setCameraDistance(float distance){}void invalidate(){}
    }
    static class Utilities{static float clamp(float x,float hi,float lo){return Math.max(lo,Math.min(hi,x));}}
    static class FrameLayout extends View {
        View child;FrameLayout(View c){child=c;}
        int getChildCount(){return child==null?0:1;}View getChildAt(int i){return child;}
    }
    static class Animator{}
    static class AnimatorListenerAdapter {public void onAnimationEnd(Animator a){}}
    static class CubicBezierInterpolator{static Object EASE_OUT_QUINT=new Object();}
    static class MaterialMotion{static boolean on=true;static boolean enabled(){return on;}}
    static class ValueAnimator extends Animator{
        float start,end,value;Consumer<ValueAnimator> update;AnimatorListenerAdapter listener;
        static ValueAnimator ofFloat(float start,float end){ValueAnimator a=new ValueAnimator();a.start=start;a.end=end;a.value=start;return a;}
        void setDuration(int d){}void setInterpolator(Object i){}
        void addUpdateListener(Consumer<ValueAnimator> c){update=c;}void addListener(AnimatorListenerAdapter l){listener=l;}
        void removeAllUpdateListeners(){update=null;}void removeAllListeners(){listener=null;}
        Object getAnimatedValue(){return value;}
        void start(){tick(0);}void cancel(){if(listener!=null)listener.onAnimationEnd(this);}
        void tick(float t){value=start+(end-start)*t;if(update!=null)update.accept(this);if(t==1&&listener!=null)listener.onAnimationEnd(this);}
    }
    class ContainerView extends View {
        float natural,giftPagerOffset,giftHandoffTop=Float.NaN,giftHandoffOffset;
        ValueAnimator giftHandoffAnimator;
        int giftViewport=2150;boolean usesGiftScroller(){return true;}
        ContainerView(float top){natural=top;}
        float unpagedTop(){return natural;}
        void updateTranslations(){}
        void setGiftPagerOffset(float off){giftPagerOffset=off;}
        void setSharedGiftFooter(boolean shared){}
        boolean canDrawGiftFooter(){return true;}
        float giftCollapseProgress(){return .5f;}
        int giftBodyScroll(){return 0;}
        void applyGiftScrollState(float collapse,int body){}
        """+container_methods+r"""
    }
    class Sheet {ContainerView container;View actionView=new View();}
    Sheet left,right;ContainerView container;View actionView;
    View[] viewPages=new View[2];
    class Pager { View[] getViewPages(){return viewPages;}int getMeasuredWidth(){return width;} boolean isAttachedToWindow(){return true;} }
    Pager viewPager=new Pager();
    boolean useMaterialGiftPaging(){return true;}
    boolean isDismissed(){return false;}
    int getMeasuredWidth(){return width;}
    void invalidate(){}
    """+methods+transform+r"""
    static void near(float a,float b){if(Math.abs(a-b)>.02f)throw new AssertionError(a+" != "+b);}
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        for(int w:new int[]{320,588,1080})for(int direction:new int[]{-1,1}){
            GiftPagerClock p=new GiftPagerClock();p.width=w;
            ContainerView from=p.new ContainerView(361),to=p.new ContainerView(555);
            FrameLayout a=new FrameLayout(from),b=new FrameLayout(to);
            a.w=b.w=w;p.viewPages[0]=a;p.viewPages[1]=b;
            // Do not call dispatchDraw: all motion comes from the transform path.
            for(int i=0;i<=120;i++){
                float f=i/120f;
                p.setTranslationX(a,direction*w*f);
                p.setTranslationX(b,-direction*w*(1-f));
                float expected=361+(555-361)*f;
                near(from.top(),expected);near(to.top(),expected);
            }
            // Simulate second finger catching the finishing animation with pages swapped.
            p.viewPages[0]=b;p.viewPages[1]=a;
            for(int i=0;i<=120;i++){
                float f=i/120f;
                p.setTranslationX(b,-direction*w*f);
                p.setTranslationX(a,direction*w*(1-f));
                float expected=555+(361-555)*f;
                near(from.top(),expected);near(to.top(),expected);
            }
            // Primary sheet reuses its previous measured layout until Android measures
            // the new message row. Keep incoming's actual visual edge the entire time.
            p.viewPages[0]=a;p.viewPages[1]=null;
            from.setGiftPagerOffset(0);from.beginGiftHandoff(555);
            near(from.top(),555);
            from.natural=549;near(from.top(),555);
            from.finishGiftHandoff();
            near(from.top(),555);
            ValueAnimator animator=from.giftHandoffAnimator;check(animator!=null);
            for(int i=0;i<=60;i++){float f=i/60f;animator.tick(f);near(from.top(),555-6*f);}
            near(from.top(),549);check(from.giftHandoffAnimator==null);
            // Equal measured heights need no second animation/flash at all.
            from.beginGiftHandoff(549);from.finishGiftHandoff();
            near(from.top(),549);check(from.giftHandoffAnimator==null);
            MaterialMotion.on=false;
            from.beginGiftHandoff(500);from.finishGiftHandoff();near(from.top(),549);
            MaterialMotion.on=true;
            // Another gesture can start while the residual layout correction
            // is running. Both sheets still share the same interpolated edge.
            from.beginGiftHandoff(555);from.finishGiftHandoff();
            ValueAnimator retouch=from.giftHandoffAnimator;
            p.viewPages[1]=b;p.setTranslationX(a,direction*w*.4f);
            near(from.top(),to.top());retouch.tick(.5f);near(from.top(),to.top());
            from.attached=false;retouch.tick(.6f);
            check(from.giftHandoffAnimator==null&&retouch.update==null&&retouch.listener==null);
        }
    }
}
""".replace("\\n", "\n"))
    subprocess.run(["java", str(probe)], check=True)
    finish = java_block(GIFT, "private void finishGiftPaging()")
    assert finish.index("container.beginGiftHandoff(settledTop)") < finish.index("set(selectedSheet.savedStarGift, giftsList)")
    assert "finishGiftHandoff()" in java_block(GIFT, "protected void onLayout(boolean changed, int left, int top, int right, int bottom)", after="private class ContainerView")
    assert "giftHandoffTop" not in java_block(GIFT, "private void resetGiftScroll()")
    assert "clearGiftHandoff()" in java_block(GIFT, "protected void onDetachedFromWindow()", after="private class ContainerView")
    assert "container.stopGiftHandoffAnimation()" in java_block(GIFT, "public void dismiss()")
    assert "!isAttachedToWindow() || isDismissed()" in java_block(GIFT, "private void finishGiftHandoff()")


def test_gift_pager_preserves_collapse_and_fixed_footer(tmp_path):
    methods = "\n".join(java_block(GIFT, marker) for marker in (
        "static int giftScrollForState(", "static float giftCollapseFraction(",
        "static float giftSheetTop(", "static int giftScrollRange(", "static float giftPagerTop(",
    ))
    probe = tmp_path / "GiftScrollState.java"
    probe.write_text("class GiftScrollState {" + methods + r"""
      static void near(float a,float b){assert Math.abs(a-b)<1.01f : a+" != "+b;}
      public static void main(String[] args){
        for(int fromDistance:new int[]{50,130,220})for(int toDistance:new int[]{80,180,270})
          for(int viewport:new int[]{400,800,1200})for(int fromBody:new int[]{100,240,900})for(int toBody:new int[]{80,250,1000}){
            int hero=310, E=hero+10;
            int fromMax=giftScrollRange(viewport,E,fromBody,Math.max(0,viewport-E-fromBody),fromDistance);
            int toMax=giftScrollRange(viewport,E,toBody,Math.max(0,viewport-E-toBody),toDistance);
            for(int fromScroll=0;fromScroll<=fromMax;fromScroll++){
              float p=giftCollapseFraction(fromScroll,fromDistance);
              int body=Math.max(0,fromScroll-fromDistance);
              int toScroll=giftScrollForState(toMax,toDistance,p,body);
              assert toScroll>=0 && toScroll<=toMax;
              near(Math.min(p,1f)*toDistance,Math.min(toScroll,toDistance));
              int expectedBody=Math.min(body,Math.max(0,toMax-toDistance));
              if(p==1f){assert toScroll>=toDistance; assert toScroll-toDistance==expectedBody;}
              float start=giftSheetTop(viewport,E,fromBody,fromScroll,fromDistance);
              float end=giftSheetTop(viewport,E,toBody,toScroll,toDistance);
              for(int i=0;i<=10;i++){
                float shared=giftPagerTop(start,end,i*32,320);
                near(shared,start+(end-start)*i/10f);
              }
              // When content fits, no gap between the last row's reserved footer space and bottom edge.
              if(end>0)near(end+E+toBody-toScroll,viewport);
            }
          }
        assert giftScrollForState(150,129.2f,1f,0)==130;
      }
    }""")
    subprocess.run(["java", "-ea", str(probe)], check=True)
    align = java_block(GIFT, "private void alignGiftPageTops(")
    assert align.index("to.applyGiftScrollState(") < align.index("float fromTop =")
    assert "from.setSharedGiftFooter(shareFooter)" in align and "to.setSharedGiftFooter(shareFooter)" in align
    assert "from.canDrawGiftFooter() && to.canDrawGiftFooter()" in align
    footer = java_block(GIFT, "private void drawGiftPagerFooter(")
    assert "footer.draw(canvas)" in footer and "footer.getLeft(), footer.getY()" in footer
    assert "getTranslationX()) <= Math.abs" in footer
    assert "fromReady && !from.sharedGiftFooter" in footer and "toReady && !to.sharedGiftFooter" in footer
    assert "saveLayerAlpha(" in footer and "footer.getAlpha()" in footer
    touch = java_block(GIFT, "public boolean dispatchTouchEvent(MotionEvent event)", after="viewPager = new ViewPagerFixed(context)")
    assert "isPaging() && event.getY() >= active.sheet().buttonContainer.getY()" in touch
    assert "!isPaging() && (giftPagerHandoffPending || active != container || !Float.isNaN(active.pendingGiftCollapse))" in touch
    gate = java_block(GIFT, "private boolean canDrawGiftFooter()")
    assert "buttonContainer.getVisibility() == VISIBLE" in gate and "buttonContainer.getAlpha() > 0f" in gate
    assert "child == buttonContainer && sharedGiftFooter" in java_block(GIFT, "protected boolean drawChild(")
    finish = java_block(GIFT, "private void finishGiftPaging()")
    assert finish.index("container.pendingGiftCollapse = selected.giftCollapseProgress()") < finish.index("set(selectedSheet.savedStarGift, giftsList)")
    layout = java_block(GIFT, "protected void onLayout(boolean changed, int left, int top, int right, int bottom)", after="private class ContainerView")
    assert layout.index("applyGiftScrollState(pendingGiftCollapse, pendingGiftBodyScroll)") < layout.index("finishGiftHandoff()")
    config = java_block(GIFT, "private void configureGiftDetails()")
    assert "Float.isNaN(container.pendingGiftCollapse)" in config
    assert "dp(expressive ? 12 + 48 + 12 : 12 + 48 + 8)" in config
    assert "Float.isNaN(pendingGiftCollapse)" in java_block(GIFT, "protected void onDetachedFromWindow()", after="private class ContainerView")
    hero = java_block(GIFT, "private void updateGiftCollapse(float scroll)")
    assert ": displayedHeight;" in hero  # no unused trailing header padding on normal gifts
    surface = java_block(GIFT, "private void updateGiftDetailSurface()")
    assert "lp.leftMargin = lp.rightMargin = dp(expressive ? 0 : 4)" in surface
    assert "afterTableTextView.setMinimumHeight(expressive ? dp(44) : 0)" in surface
    assert "giftSenderRow.getMeasuredHeight()" in GIFT
    assert "top + dp(5)" in java_block(GIFT,"protected void dispatchDraw(@NonNull Canvas canvas)",after="private class ContainerView")
