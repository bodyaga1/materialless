"""Group call header applies global geometry without changing native call actions."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
CALL = (ROOT / "GroupCallActivity.java").read_text()
STYLE = (ROOT / "Components/voip/MaterialCallStyle.java").read_text()


def test_actual_header_draws_single_pair_plate_and_retains_native_actions():
    draw = java_block(CALL, "protected void dispatchDraw(Canvas canvas)", after="menuItemsContainer = new LinearLayout(context)")
    for marker in ("materialCallPalette != null", "item == screenShareItem", "item.getVisibility() != View.VISIBLE",
                   "item.getAlpha() <= 0f", "item.getX() + item.getWidth()", "Math.min(dp(46), getHeight())",
                   "materialCallPalette.surface()", "super.dispatchDraw(canvas)"):
        assert marker in draw
    assert draw.count("canvas.drawRoundRect(") == 1
    assert "groupHeaderAction(pipItem, materialCallPalette, true)" in CALL
    assert "groupHeaderAction(otherItem, materialCallPalette, true)" in CALL
    assert "groupHeaderAction(screenShareItem, materialCallPalette, false)" in CALL
    assert "materialCallPalette == null ? 48 : 46" in CALL
    assert "joined ? Color.TRANSPARENT : palette.surface()" in STYLE
    assert "getEdgeMargin()" in CALL and "getRightGap()" in CALL
    assert "otherItem.toggleSubMenu()" in java_block(CALL, "otherItem.setOnClickListener(v ->")
    pip = java_block(CALL, "pipItem.setOnClickListener(v ->")
    assert "RtmpStreamPipContent.openFloating(parentActivity)" in pip
    assert "GroupCallPip.clearForce()" in pip and "dismiss()" in pip
    assert "onBackPressed();" in java_block(CALL, "public void onItemClick(int id)", after="actionBar.setActionBarMenuOnItemClick")
    assert "setContentDescription(getString(R.string.AccDescrPipMode))" in CALL
    assert "setContentDescription(getString(R.string.AccDescrMoreOptions))" in CALL
    assert "if (materialCallPalette == null) actionBar.getBackButton().animate()" in CALL


def test_native_back_geometry_multiple_densities_and_header_presets(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    method = java_block(STYLE, "public static void alignGroupHeaderBack(")
    method = method.replace("android.widget.ImageView", "Button").replace("new android.graphics.drawable.InsetDrawable", "new Inset")
    method = method.replace("app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin()", "edge")
    src = tmp_path / "CallHeaderProbe.java"
    src.write_text("""
class CallHeaderProbe {
    static double density;
    static int edge;
    static int dp(int d) { return (int)Math.ceil(d*density); }
    record Palette(int surface, int foreground) {}
    record Inset(Object bg, int l, int t, int r, int b) {}
    static Object control(int radius, int surface, int foreground) { return null; }
    static class Button {
        int w,h; float tx, sx=.9f, sy=.9f; Inset background;
        int getWidth(){return w;} int getHeight(){return h;} int getLeft(){return 0;}
        void setTranslationX(float x){tx=x;} void setScaleX(float x){sx=x;}
        void setScaleY(float y){sy=y;} void setBackground(Inset i){background=i;}
        void setPadding(int l,int t,int r,int b){} void setColorFilter(int c){}
    }
    """ + method + """
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        for(double d : new double[]{.75,1,1.25,2,2.625,4}) {
            density=d;
            for(int e : new int[]{dp(21)/2,dp(16),dp(4)}) {
                edge=e;
                for(int height : new int[]{40,48,56,64}) {
                    Button b=new Button(); b.w=dp(54); b.h=dp(height);
                    alignGroupHeaderBack(b,new Palette(0,1));
                    int diameter=Math.min(dp(46),b.h);
                    check(b.sx==1 && b.sy==1);
                    check(b.tx + b.background.l() == edge);
                    check(b.w-b.background.l()-b.background.r()==diameter);
                    check(b.h-b.background.t()-b.background.b()==diameter);
                    check(Math.abs(b.background.t()-b.background.b()) <= 1);
                }
            }
        }
        alignGroupHeaderBack(null,new Palette(0,1));
    }
}
""")
    subprocess.run([javac,"-d",str(tmp_path),str(src)],check=True)
    subprocess.run([java,"-cp",str(tmp_path),"CallHeaderProbe"],check=True)
