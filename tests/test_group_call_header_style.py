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
                   "item.getAlpha() <= 0f", "item.getX() + item.getWidth() / 2f", "MaterialCallStyle.groupHeaderPillRadius()",
                   "materialCallPalette.surface()", "super.dispatchDraw(canvas)"):
        assert marker in draw
    assert draw.count("canvas.drawRoundRect(") == 1
    assert "groupHeaderAction(pipItem, materialCallPalette, true)" in CALL
    assert "groupHeaderAction(otherItem, materialCallPalette, true)" in CALL
    assert "groupHeaderAction(screenShareItem, materialCallPalette, false)" in CALL
    assert "materialCallPalette == null ? dp(48) : MaterialCallStyle.groupHeaderSlotWidth()" in CALL
    assert "joined ? Color.TRANSPARENT : palette.surface()" in STYLE
    assert "groupHeaderRightMargin()" in CALL and "getRightGap()" in CALL
    assert "otherItem.toggleSubMenu()" in java_block(CALL, "otherItem.setOnClickListener(v ->")
    pip = java_block(CALL, "pipItem.setOnClickListener(v ->")
    # Streams now have their own activity; dismissing this sheet hands off to the native bubble.
    cleanup = java_block(CALL, "public void dismissInternal()")
    assert cleanup.index("groupCallUiVisible = false") < cleanup.index("GroupCallPip.updateVisibility(getContext())")
    assert "GroupCallPip.clearForce()" in pip and "dismiss()" in pip
    assert "onBackPressed();" in java_block(CALL, "public void onItemClick(int id)", after="actionBar.setActionBarMenuOnItemClick")
    assert "setContentDescription(getString(R.string.AccDescrPipMode))" in CALL
    assert "setContentDescription(getString(R.string.AccDescrMoreOptions))" in CALL
    assert "if (materialCallPalette == null) actionBar.getBackButton().animate()" in CALL


def test_native_back_geometry_multiple_densities_and_header_presets(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    method = java_block(STYLE, "public static void alignGroupHeaderBack(") + "\n" + java_block(STYLE, "private static void alignHeaderBack(")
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

def test_group_backdrop_and_actual_speaker_glyph_use_readable_surface():
    draw = java_block(CALL, "protected void onDraw(Canvas canvas)", after="containerView = sizeNotifierFrameLayout")
    assert "usesOpaqueGroupBackdrop()" in draw
    assert "opaqueGroupBackgroundPaint.setColor(materialCallPalette.background() | 0xff000000)" in draw
    assert "canvas.drawRect(0, 0, getMeasuredWidth(), getMeasuredHeight(), opaqueGroupBackgroundPaint)" in draw
    assert "canvas.drawColor(" not in draw
    assert "} else if (renderersContainer.progressToFullscreenMode != 1f)" in draw
    assert "if (renderersContainer.progressToFullscreenMode != 0)" in draw
    progress = java_block(CALL, "private void setColorProgress(")
    assert "backgroundColor |= 0xff000000" in progress
    assert "actionBarBackground.setBackgroundColor(backgroundColor)" in progress
    assert "navBarColor = ColorUtils.blendARGB(backgroundColor, navBarColor | 0xff000000, fullscreen)" in progress
    assert "speakerButton.setContrastTintView(" not in CALL
    assert "speakerImageView.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN))" in CALL
    toggle = (ROOT / "Components/voip/VoIPToggleButton.java").read_text()
    actual_draw = java_block(toggle, "protected void onDraw(Canvas canvas)")
    assert "circlePaint.getColor()" in actual_draw
    assert "soundButtonColor = materialGroupControl;" in CALL
    assert "soundButtonColorChecked = materialGroupControlChecked;" in CALL
    assert "MaterialCallStyle.groupControlFill(materialCallPalette.control())" in CALL
    assert "setAudioOutputValue(newValue)" in java_block(CALL, "speakerButton.setOnClickListener(view ->")


def test_pair_width_matches_saved_header_and_ink_contrast(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    methods = "\n".join(java_block(STYLE, name) for name in (
       "public static int groupHeaderSlotWidth()", "public static int groupHeaderPillRadius()",
       "public static int groupHeaderPillRightInset()", "public static int groupHeaderRightMargin()",
       "public static int groupHeaderPairWidth()", "public static int contrastControlInk(",
       "public static int groupControlFill(",
    )).replace("app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin()", "edge")
    bar = (ROOT / "ActionBar/ActionBar.java").read_text()
    methods += java_block(bar, "private int menuPillRadius(")
    src = tmp_path / "GroupCallSurfaceProbe.java"
    src.write_text("""
class GroupCallSurfaceProbe {
    static double density;
    static int edge;
    static int dp(int d) { return (int)Math.ceil(d*density); }
    record Palette(int foreground, int onHighlight) {}
    static class Color {static int WHITE=0xffffffff, BLACK=0xff000000;}
    static class ColorUtils {
        static double linear(int c) {
            double x=c/255.0; return x<=.04045?x/12.92:Math.pow((x+.055)/1.055,2.4);
        }
        static double lum(int c){return .2126*linear(c>>16&255)+.7152*linear(c>>8&255)+.0722*linear(c&255);}
        static int blendARGB(int a,int b,float f) {
            int result=0;
            for(int shift=0;shift<=24;shift+=8) {
                result |= (int)(((a>>>shift)&255)*(1-f)+((b>>>shift)&255)*f) << shift;
            }
            return result;
        }
        static double calculateContrast(int a,int b) {
            double x=lum(a),y=lum(b); return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);
        }
    }
""" + methods + """
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        GroupCallSurfaceProbe probe=new GroupCallSurfaceProbe();
        for(double d : new double[]{.75,1,1.1,1.25,2,2.625,4}) {
            density=d;
            for(int e : new int[]{dp(21)/2,dp(16),dp(4)}) {
                edge=e;
                int rightCenter=groupHeaderSlotWidth()+Math.round(groupHeaderSlotWidth()/2f);
                int localRight=rightCenter+groupHeaderPillRadius();
                check(groupHeaderRightMargin()+groupHeaderPillRightInset()==e);
                check(groupHeaderPairWidth()==dp(48)+2*dp(2)+2*probe.menuPillRadius(dp(48)));
                check(localRight==2*groupHeaderSlotWidth()-groupHeaderPillRightInset());
            }
        }
        Palette palette=new Palette(0xfffafafa,0xff121620);
        check(contrastControlInk(0xfff8f8f8,palette)==palette.onHighlight());
        check(contrastControlInk(0xff212132,palette)==palette.foreground());
        for(int i=0;i<256;i++) for(int hue=0;hue<6;hue++) {
            int fill=0xff000000 | i<<16 | (hue*47&255)<<8 | ((i*3+hue*19)&255);
            int ink=contrastControlInk(fill,palette);
            check(ColorUtils.calculateContrast(ink,fill)>=4.5);
            int unified=groupControlFill(fill);
            check(ColorUtils.calculateContrast(Color.WHITE,unified)>=3.0);
            if (ColorUtils.calculateContrast(Color.WHITE,fill)>=3.0) check(unified==fill);
        }
    }
}
""")
    subprocess.run([javac,"-d",str(tmp_path),str(src)],check=True)
    subprocess.run([java,"-cp",str(tmp_path),"GroupCallSurfaceProbe"],check=True)

def test_nested_swipe_collapse_only_moves_bounded_sheet_not_hangup():
    bottom = (ROOT / "ActionBar/BottomSheet.java").read_text()
    nested = java_block(bottom, "public void onNestedScroll(")
    assert "containerView.setTranslationY(currentTranslation)" in nested
    assert "checkDismiss(0, 0)" in java_block(bottom, "public void onStopNestedScroll(")
    dismiss = java_block(bottom, "private void checkDismiss(")
    assert "dismiss();" in dismiss and 'ObjectAnimator.ofFloat(containerView, "translationY", 0)' in dismiss
    group_dismiss = java_block(CALL, "public void dismiss()")
    assert "super.dismiss();" in group_dismiss
    assert "hangUp" not in group_dismiss and "processOnLeave" not in group_dismiss


def test_recorded_audio_route_bulletin_uses_fixed_header_not_legacy_moving_sheet_anchor():
    # The video shows the actual route toggle, not system notifications.
    on_create = java_block(CALL, "protected void onCreate(Bundle savedInstanceState)")
    assert "lp.gravity = Gravity.TOP;" in on_create
    assert "topBulletinContainer.addOnLayoutChangeListener" in on_create
    anchor = java_block(CALL, "private void updateTopBulletinY()")
    expressive = anchor.split("if (usesOpaqueGroupBackdrop()) {", 1)[1].split("return;", 1)[0]
    assert "containerView.getY() + actionBar.getY() + actionBar.getHeight()" in expressive
    assert "topBulletinContainer.getTop()" in expressive
    assert "getHeight()" not in expressive.replace("actionBar.getHeight()", "")
    assert "scrollOffsetY" not in expressive
    assert "setTop(" not in expressive
    assert "if (usesOpaqueGroupBackdrop()) return true;" in java_block(CALL, "private boolean isBulletinTop()")
    click = java_block(CALL, "speakerButton.setOnClickListener(view ->")
    assert "setAudioOutputValue(newValue)" in click
    assert "BulletinFactory.of(topBulletinContainer, resourcesProvider)" in click
    assert ".show(isBulletinTop());" in click
    assert "speakerButton.setBackgroundColor(soundButtonColor, soundButtonColorChecked);" in CALL
    assert "cameraButton.setBackgroundColor(soundButtonColor, soundButtonColorChecked);" in CALL
    assert "speakerButton.setContrastTintView(" not in CALL
    assert "speakerImageView.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN))" in CALL
