"""Both header menu hosts use one bounded, reversible outline without stretching rows."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'
POPUP = JAVA / 'org/telegram/ui/ActionBar/ActionBarPopupWindow.java'
GEOMETRY = JAVA / 'app/exteraless/appearance/LiquidMenuGeometry.java'


def test_contour_open_close_and_mirrored_anchor(tmp_path):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    harness = tmp_path / 'LiquidGeometryCheck.java'
    harness.write_text('''
import java.util.Arrays;
import app.exteraless.appearance.LiquidMenuGeometry;
public class LiquidGeometryCheck {
    static void check(boolean yes) { if (!yes) throw new AssertionError(); }
    static boolean near(float a, float b) { return Math.abs(a-b)<.002f; }
    static void matrix(float[] source, float[] end) {
        final int n=LiquidMenuGeometry.OUTLINE_VALUES;
        float[] shape=new float[n], mirror=new float[n], reverse=new float[n];
        float[] last=new float[n];
        for (int step=0; step<=100; step++) {
            float p=step/100f;
            float r=Math.min(23f,Math.min(end[2]-end[0],end[3]-end[1])/2);
            LiquidMenuGeometry.outline(p,source[0],source[1],source[2],source[3],end[0],end[1],end[2],end[3],r,shape);
            LiquidMenuGeometry.outline(p,500-source[2],source[1],500-source[0],source[3],500-end[2],end[1],500-end[0],end[3],r,mirror);
            LiquidMenuGeometry.outline(p,source[0],source[1],source[2],source[3],end[0],end[1],end[2],end[3],r,reverse);
            check(Arrays.equals(shape,reverse));
            check(near(shape[0]+mirror[2],500)); check(near(shape[2]+mirror[0],500));
            check(near(shape[1],mirror[1])); check(near(shape[3],mirror[3]));
            check(near(shape[4],mirror[5])); check(near(shape[5],mirror[4]));
            check(near(shape[6],mirror[7])); check(near(shape[7],mirror[6]));
            for(int i=0;i<4;i++) {
                check(Float.isFinite(shape[i]));
                check(shape[i]>=Math.min(source[i],end[i])-.002f && shape[i]<=Math.max(source[i],end[i])+.002f);
                if(step==0) check(near(shape[i],source[i]));
                if(step==100) check(near(shape[i],end[i]));
                if(step>0) check(end[i]>=source[i] ? shape[i]>=last[i]-.002f : shape[i]<=last[i]+.002f);
            }
            check(shape[2]>shape[0] && shape[3]>shape[1]);
            for(int i=4;i<8;i++) {
                check(Float.isFinite(shape[i]));
                check(shape[i]>=0 && shape[i]<=Math.min(shape[2]-shape[0],shape[3]-shape[1])/2+.002f);
                if(step==100) check(near(shape[i],r));
            }
            check(LiquidMenuGeometry.contains(shape,(shape[0]+shape[2])/2,(shape[1]+shape[3])/2));
            check(!LiquidMenuGeometry.contains(shape,shape[0]-1,(shape[1]+shape[3])/2));
            if(shape[4]>1) check(!LiquidMenuGeometry.contains(shape,shape[0],shape[1]));
            System.arraycopy(shape,0,last,0,n);
        }
    }
    public static void main(String[] args) {
        for(int w : new int[]{24,36,46,80,138})
            for(int h : new int[]{24,46,48})
                for(int menuW : new int[]{48,196,220,340})
                    for(int menuH : new int[]{48,96,312,650}) {
                        matrix(new float[]{400-w,24,400,24+h},new float[]{400-menuW,24,400,24+menuH});
                        matrix(new float[]{26,24,26+w,24+h},new float[]{26,24,26+menuW,24+menuH});
                        matrix(new float[]{400-w,700-h,400,700},new float[]{400-menuW,700-menuH,400,700});
                        matrix(new float[]{400-w,24,400,24+h},new float[]{20,34,350,34+menuH});
                    }
        check(LiquidMenuGeometry.rows(0)==0 && LiquidMenuGeometry.rows(.4f)>.15f && LiquidMenuGeometry.rows(1)==1);
        check(LiquidMenuGeometry.surface(0)==1 && LiquidMenuGeometry.surface(1)==0);
        check(LiquidMenuGeometry.icon(0)==1 && LiquidMenuGeometry.icon(.5f)==0);
        for(int i=1;i<=100;i++) {
            float p=i/100f, prev=(i-1)/100f;
            check(LiquidMenuGeometry.rows(p)>=LiquidMenuGeometry.rows(prev));
            check(LiquidMenuGeometry.surface(p)<=LiquidMenuGeometry.surface(prev));
        }
        check(LiquidMenuGeometry.OPEN_MS==700 && LiquidMenuGeometry.CLOSE_MS==200);
    }
}
''')
    subprocess.run(['javac', '-d', str(tmp_path), str(GEOMETRY), str(harness)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'LiquidGeometryCheck'], check=True)


def test_only_header_popups_opt_in_and_reversal_cleans_up():
    popup = POPUP.read_text()
    entry = (JAVA / 'org/telegram/ui/ActionBar/ActionBarMenuItem.java').read_text()
    assert 'boolean liquidHeader = container == popupLayout && ActionBarPopupWindow.usesLiquidHeaderStyle()' in entry
    assert 'setLiquidHeaderMorph(liquidHeader)' in entry
    header = java_block(entry, 'private static boolean isHeaderMenuButton(')
    assert 'instanceof ActionBarMenuItem' in header and 'isHeaderAnchor(view)' in header
    anchor = java_block(entry, 'private static boolean isHeaderAnchor(')
    assert 'instanceof ActionBar || current instanceof SimpleActionBar' in anchor
    assert entry.index('popupLayout.getSwipeBack().closeForeground(false);') < entry.index('updateOrShowPopup(true, container.getMeasuredWidth() == 0);')
    reveal = java_block(popup, 'public void startAnimation(boolean fromStickersAlert)')
    assert 'MaterialMotion.expressive()' in reveal and 'liquidHeaderEnabled && replaceRevealAnchor' in reveal
    assert 'startLiquidHeaderReveal(viewGroup, content)' in reveal and 'startExpressiveHeaderReveal(viewGroup, content)' in reveal
    open_anim = java_block(popup, 'private void startLiquidHeaderReveal(')
    assert 'ValueAnimator.ofFloat(0f, LiquidMenuGeometry.OPEN_MS)' in open_anim and 'group.setScaleX(1f)' in open_anim and 'group.setScaleY(1f)' in open_anim
    assert 'if (!cancelled)' in open_anim and 'content.liquidMorph = null' in open_anim
    assert 'addOnPreDrawListener' in open_anim and 'if (windowAnimatorSet == reveal && isShowing()) reveal.start();' in open_anim
    assert 'reveal.setDuration(LiquidMenuGeometry.OPEN_MS)' in open_anim
    assert 'MaterialMotion.duration(LiquidMenuGeometry.OPEN_MS)' not in open_anim
    # Mask actual Android View background as well as dispatch content.
    draw = java_block(popup, 'public void draw(Canvas canvas)')
    assert 'morph.draw(this, canvas)' in draw and 'canvas.clipPath(morph.outline)' in draw
    assert draw.index('canvas.clipPath(morph.outline)') < draw.rindex('super.draw(canvas)')
    trace = java_block(popup, 'static void traceLiquidOutline(')
    assert 'LiquidMenuGeometry.outline(' in trace and 'addRoundRect(' in trace
    close = java_block(popup, 'public void dismiss(boolean animated)')
    assert 'windowAnimatorSet.cancel()' in close and 'ValueAnimator.ofFloat(0f, LiquidMenuGeometry.CLOSE_MS)' in close
    assert 'liquidHeaderEnabled && !MaterialMotion.enabled()' in close
    assert close.count('clearLiquidMorph();') >= 2
    end = java_block(close, 'public void onAnimationEnd(Animator animation)')
    assert end.index('clearLiquidMorph();') < end.index('ActionBarPopupWindow.super.dismiss();')
    assert 'setOnDismissListener' in popup and 'restoreAnchor()' in popup


def test_other_header_overlay_uses_same_shape_without_squashing_rows():
    overlay = (JAVA / 'org/telegram/ui/ActionBar/SimpleActionBarMenuOverlay.java').read_text()
    opened = java_block(overlay, 'void open(MenuOverlayHost bar,')
    assert 'item != null && !pillBelow && !centered && ActionBarPopupWindow.usesLiquidHeaderStyle()' in opened
    step = java_block(overlay, 'private void stepAnimation()')
    assert 'menuW = liquidMotion.width' in step
    assert 'liquidAnimationSeconds' in step and 'if (liquidHeader)' in step
    draw = java_block(overlay, 'private void drawLiquidHeader(')
    assert 'ActionBarPopupWindow.traceLiquidOutline(' in draw
    assert 'liquidMotion.contentAlpha()' in draw and 'super.dispatchDraw(canvas)' in draw
    assert 'liquidMotion.anchorAlpha()' in draw and 'menuBackingAlpha(1f)' in draw
    assert 'liquidMotion.surfaceAlpha()' in draw and 'glass.setRadius(liquidBounds[4])' in draw
    assert 'ColorUtils.blendARGB(color, destination, reveal)' not in draw
    assert 'canvas.scale(scale, scale,' in draw
    assert 'drawLiquidHeader(canvas)' in java_block(overlay, 'protected void dispatchDraw(')
    assert '!MaterialMotion.enabled()' in java_block(overlay, 'private void startAnimation()')
    close = java_block(overlay, 'public void close(boolean animated)')
    assert 'if (!opened && (!animating || animated))' in close
    assert 'item.getAnchor() != null ? item.getAnchor()' in java_block(overlay, 'private View menuAnchorVisual()')
    assert 'replacedVisual.setAlpha(replacedVisualAlpha)' in java_block(overlay, 'private void finish()')


def test_chat_selection_overflow_is_routed_to_overlay_and_back_does_not_clear_selection():
    dialogs = (JAVA / 'org/telegram/ui/DialogsActivity.java').read_text()
    create = java_block(dialogs, 'private void createActionMode(')
    assert 'otherItem.setSubMenuOverlayProvider(this::getSimpleMenuOverlay)' in create
    assert create.index('ActionBarPopupWindow.usesLiquidHeaderStyle()') < create.index('otherItem.setSubMenuOverlayProvider(')
    back = java_block(dialogs, 'public boolean onBackPressed(boolean invoked)')
    assert back.index('actionBar.closeMenuOverlay(true)') < back.index('hideActionMode(true)')
    bar = (JAVA / 'org/telegram/ui/ActionBar/ActionBar.java').read_text()
    anchor = java_block(bar, 'public boolean getMenuItemGlassRect(')
    assert 'selection ? Math.min(s, item.getWidth())' in anchor
    assert 'itemMenu.getPaddingTop()' in anchor and 'itemMenu == actionMode' in anchor
    draw = java_block(bar, 'public ActionBarMenu createActionMode(boolean needTop, String tag)')
    assert 'item == openMenuItem && openMenuOverlay != null && openMenuOverlay.takesAnchorSurface()' in draw


def test_invisible_rows_do_not_accept_touches_or_drag_selection():
    popup = POPUP.read_text()
    overlay = (JAVA / 'org/telegram/ui/ActionBar/SimpleActionBarMenuOverlay.java').read_text()
    entry = (JAVA / 'org/telegram/ui/ActionBar/ActionBarMenuItem.java').read_text()
    assert 'LiquidMenuGeometry.contains(morph.outlineValues' in java_block(popup, 'boolean acceptsGestureAt(')
    assert 'LiquidMenuGeometry.contains(liquidBounds' in java_block(overlay, 'boolean acceptsGestureAt(')
    assert 'suppressMorphTouch || super.dispatchTouchEvent(event)' in java_block(popup, 'public boolean dispatchTouchEvent(android.view.MotionEvent event)')
    assert '!liquidMotion.acceptsRows()' in java_block(overlay, 'public boolean dispatchTouchEvent(MotionEvent ev)')
    selection = java_block(entry, 'private void selectMenuViewUnder(')
    assert 'overlay.acceptsGestureAt(screenX, screenY) : popupLayout.acceptsGestureAt(screenX, screenY)' in selection
    assert 'menuDragSelection.update(visible && !processedPopupClick ? popupLayout : null' in selection


def test_dialogs_main_three_dots_itemoptions_is_opted_in_too():
    dialogs = (JAVA / 'org/telegram/ui/DialogsActivity.java').read_text()
    options = (JAVA / 'org/telegram/ui/Components/ItemOptions.java').read_text()
    show = java_block(dialogs, 'private void showItemOptions()')
    assert 'headerPlateOn && ActionBarPopupWindow.usesLiquidHeaderStyle()' in show
    assert 'io.useHeaderMenuAnimation()' in show
    assert 'if (!animateHeaderPopup) io.setTranslationY(-dp(64));' in show
    popup = java_block(options, 'public ItemOptions show()')
    assert 'setLiquidHeaderMorph(headerMenuAnimation && layout == lastLayout' in popup
    assert 'scrimView instanceof org.telegram.ui.ActionBar.ActionBarMenuItem' in popup
    assert 'ActionBarPopupWindow.usesLiquidHeaderStyle()' in popup
    assert 'headerMenuAnimation && ActionBarPopupWindow.usesLiquidHeaderStyle()' in java_block(options, 'private boolean alignsWithButton()')

def test_extera_independent_springs_cascade_and_interrupted_close(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    harness = tmp_path / "ExteraMotionCheck.java"
    harness.write_text("""
import app.exteraless.appearance.LiquidMenuGeometry;
public class ExteraMotionCheck {
    static void check(boolean yes) { if (!yes) throw new AssertionError(); }
    static boolean near(float a, float b) { return Math.abs(a-b)<.00001f; }
    public static void main(String[] args) {
        var m = new LiquidMenuGeometry.Motion();
        m.beginOpen();
        m.sample(15f);
        check(m.width > 0 && m.height == 0);
        m.sample(35f);
        check(m.surfaceAlpha()>0 && m.rowProgress(0)==0 && !m.acceptsRows());
        m.sample(70f);
        check(m.surfaceAlpha()>.95f && m.rowProgress(0)<.6f && m.rowProgress(2)==0);

        m.sample(80f);
        check(m.width > m.height && m.rowProgress(0)>m.rowProgress(1));
        check(m.rowProgress(4)==0);
        m.sample(350f);
        check(m.rowProgress(0)>.99f && m.rowProgress(4)<1);
        m.sample(700f);
        check(m.width==1 && m.height==1 && m.contentAlpha()==1);
        m.beginClose();
        m.sample(120f);
        check(m.surfaceAlpha()>m.contentAlpha());
        m.sample(170f);
        check(m.width==0 && m.height>0);
        m.sample(200f);
        check(m.width==0 && m.height==0 && m.contentAlpha()==0);
        m.beginOpen();
        m.sample(60f);
        float w=m.width, h=m.height, a=m.contentAlpha();
        m.beginClose();
        m.sample(0);
        check(near(m.width,w) && near(m.height,h) && m.contentAlpha()<=a);
        m.sample(60);
        check(m.width<w && m.height<h);
        float rw=m.width, rh=m.height, ra=m.contentAlpha(), rs=m.surfaceAlpha();
        m.reopen(); m.sample(0);
        check(near(m.width,rw)&&near(m.height,rh)&&near(m.contentAlpha(),ra)&&near(m.surfaceAlpha(),rs));
        m.sample(700);
        check(m.width==1 && m.height==1 && m.surfaceAlpha()==1);
        m.beginClose(); m.sample(200);
        check(m.width==0 && m.height==0);
        m.beginOpen();
        var out=new float[8];
        for(int t=0;t<=700;t++) {
            m.sample(t);
            LiquidMenuGeometry.outline(m, 354, 10, 400, 56, 160, 10, 400, 430, 23, out);
            check(out[0] <= out[2] && out[1] <= out[3]);
            check(out[2]==400 && out[1]==10);
            if(t==0)check(out[0]==400&&out[3]==10);
            var rtl=new float[8];
            LiquidMenuGeometry.outline(m,100,10,146,56,100,10,340,430,23,rtl);
            check(near(out[0]+rtl[2],500)&&near(out[2]+rtl[0],500));
            check(near(out[1],rtl[1])&&near(out[3],rtl[3]));
            for (int i=4;i<8;i++) check(out[i]>=0 && out[i]<=Math.min(out[2]-out[0], out[3]-out[1])/2);
        }
    }
}""")
    subprocess.run(["javac", "-d", str(tmp_path), str(GEOMETRY), str(harness)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "ExteraMotionCheck"], check=True)
    popup = POPUP.read_text()
    assert "BuiltInFeatures.redesignsEnabled()" in java_block(popup, "public static boolean usesLiquidHeaderStyle()")
    assert "child.setTranslationY(dp(shownFromBottom ? 12 : -12)" in popup
    assert "content.updateHeaderCascade(liquidMotion)" in popup
    assert "liquidMotion.beginClose()" in popup

def test_imported_motion_uses_raw_timing_and_single_surface():
    popup = POPUP.read_text()
    overlay = (JAVA / 'org/telegram/ui/ActionBar/SimpleActionBarMenuOverlay.java').read_text()
    assert "reveal.setDuration(LiquidMenuGeometry.OPEN_MS)" in popup
    assert "windowAnimatorSet.setDuration(LiquidMenuGeometry.CLOSE_MS)" in popup
    assert "liquidAnimationSeconds = (opened ? LiquidMenuGeometry.OPEN_MS : LiquidMenuGeometry.CLOSE_MS)" in overlay
    assert "float alpha = morph.motion.surfaceAlpha()" in popup
    assert "motion.anchorAlpha()" in popup and "liquidMotion.anchorAlpha()" in overlay
    assert "ColorUtils.blendARGB(anchorColor, surface" not in popup
    assert "liquidMotion.reopen()" in overlay
