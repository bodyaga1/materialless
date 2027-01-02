"""Header presets, optional backdrop and dialog multi-selection must remain independent."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

UI = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
DIALOGS = (UI / "DialogsActivity.java").read_text()
BAR = (UI / "ActionBar/ActionBar.java").read_text()


def test_dialogs_header_creation_and_selection_matrix(tmp_path):
    if not shutil.which("java"):
        pytest.skip("JDK required")
    create = java_block(DIALOGS, "public View createView(final Context context)")
    # Run the real createView header setup statements with only Android rendering mocked.
    begin = create.index("headerPlateOn = usesMaterialDialogsHeader();")
    end = create.index("searchItem = menu.addItem(", begin)
    bind = create[begin:end]
    backdrop = java_block(create, "if (headerPlateOn && app.exteraless.appearance.HeaderPlate.enabled())")
    backdrop = backdrop.replace("app.exteraless.appearance.", "")
    chooser_methods = "\n".join(java_block(DIALOGS, m) for m in (
        "private boolean usesMaterialDialogsHeader()",
        "private boolean usesMaterialPickerHeader()",
        "private boolean usesSeparateDialogHeaderButtons()",
    )).replace("app.exteraless.features.", "")
    mode = java_block(DIALOGS, "private void createActionMode(String tag)")
    assert "actionMode.drawBlur = !usesSeparateDialogHeaderButtons();" in mode
    probe = tmp_path / "DialogsHeaderRoute.java"
    probe.write_text("""
class DialogsHeaderRoute {
    static final int DIALOGS_TYPE_DEFAULT=0, DIALOGS_TYPE_FORWARD=3;
    boolean onlySelect,inPreviewMode,headerPlateOn; int communityId,initialDialogsType;
    Object context,resourceProvider;
    Object iBlur3FactoryFrostedLiquidGlass=new Object(), iBlur3FactoryLiquidGlass=new Object();
    static class BuiltInFeatures { static boolean redesigns,expressive; static int headerStyle,plateStyle;
        static boolean redesignsEnabled(){return redesigns;} static boolean headerRedesignsEnabled(){return redesigns&&headerStyle!=3;} }
    static class HeaderPlate {
        static boolean enabled; Object factory; boolean edge;
        static boolean enabled(){return enabled;}
        HeaderPlate(Object c,Object f){factory=f;}
        void setEdgeOnly(boolean v){edge=v;}
    }
    static final Object classicFactory = new Object();
    static class PlateStyle {static Object factory(Object frosted,Object liquid){
        return BuiltInFeatures.plateStyle==1?liquid:BuiltInFeatures.plateStyle==2?frosted:classicFactory;
    }}
    static class Frame {Object child;void addView(Object c,Object p){child=c;}}
    Frame contentView=new Frame(); HeaderPlate headerPlate;
    static class LayoutHelper {static final int MATCH_PARENT=-1;static Object createFrame(int a,int b){return null;}}
    static class ActionBarMenu { public boolean drawBlur=true; void setTranslationX(int v){} }
    static class ActionBar {
        boolean glass,separate,center,middle=true,transparent,blurBackdrop=true;
        ActionBarMenu createMenu(){return new ActionBarMenu();}
        void setupGlass(Object f,Object p){glass=true;}
        void setSeparateGlassButtons(boolean v){separate=v;}
        void setCenterTitleAndGlass(boolean v){center=v;}
        void setDrawGlassMiddlePill(boolean v){middle=v;}
        void setTransparentHeaderSurface(boolean v){transparent=v;}
        void setDrawBlurBackdrop(boolean v){blurBackdrop=v;}
    }
    ActionBar actionBar=new ActionBar();
    static class BlurredBackgroundProviderImpl {static Object simpleActionBar(Object p){return null;}}
    static class Glass {Object factoryColor;}
    Glass getBaseSimpleGlass(){return new Glass();}
    static int dp(int d){return d;}
    """ + chooser_methods + """
    void bind(){
    """ + bind + backdrop + """
        actionBar.setDrawBlurBackdrop(!usesSeparateDialogHeaderButtons() && !onlySelect);
    }
    boolean actionBlur(){
        ActionBarMenu actionMode=new ActionBarMenu();
        actionMode.drawBlur = !usesSeparateDialogHeaderButtons();
        return actionMode.drawBlur;
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args) {
        for(boolean redesigns:new boolean[]{false,true})
        for(boolean expressive:new boolean[]{false,true})
        for(boolean backdrop:new boolean[]{false,true})
        for(int preset=0;preset<4;preset++)
        for(int plate=0;plate<3;plate++)
        for(int route=0;route<5;route++){
            BuiltInFeatures.redesigns=redesigns;BuiltInFeatures.expressive=expressive;
            BuiltInFeatures.headerStyle=preset;BuiltInFeatures.plateStyle=plate;
            HeaderPlate.enabled=redesigns&&preset!=3&&backdrop;
            DialogsHeaderRoute d=new DialogsHeaderRoute();
            d.onlySelect=route==1;d.initialDialogsType=route==2?DIALOGS_TYPE_FORWARD:DIALOGS_TYPE_DEFAULT;
            d.inPreviewMode=route==3;d.communityId=route==4?123:0;
            d.bind();
            boolean material=redesigns&&preset!=3&&route<3;
            boolean common=redesigns&&preset!=3&&backdrop&&(route==0||route==2);
            check(d.actionBar.glass==material&&d.actionBar.separate==material);
            check(d.actionBar.transparent==material);
            check(d.actionBar.center==(redesigns&&preset!=3&&(route==1||route==2)));
            check(d.actionBar.blurBackdrop==(!material&&!d.onlySelect));
            check(d.actionBlur()==!material);
            check((d.headerPlate!=null)==common);
            if(common) {
                check(d.headerPlate.edge&&d.contentView.child==d.headerPlate);
                Object expected=plate==1?d.iBlur3FactoryLiquidGlass:plate==2?d.iBlur3FactoryFrostedLiquidGlass:classicFactory;
                check(d.headerPlate.factory==expected);
            }
        }
    }
}
""")
    subprocess.run(["java", str(probe)], check=True, timeout=30)


def test_selection_does_not_replace_pills_with_generic_blur():
    create = java_block(DIALOGS, "public View createView(final Context context)")
    assert "actionBar.setDrawBlurBackdrop(!usesSeparateDialogHeaderButtons() && !onlySelect)" in create
    assert "if (progressToActionMode > 0 && !usesSeparateDialogHeaderButtons())" in DIALOGS
    assert "searchAnimationProgress > 0f || (!usesSeparateDialogHeaderButtons() && !onlySelect)" in DIALOGS
    backdrop = java_block(DIALOGS, "private void updateHeaderPlate()")
    assert "final float fade = 1f - searchAnimationProgress" in backdrop
    assert "progressToActionMode" not in backdrop
    mode = java_block(DIALOGS, "private void createActionMode(String tag)")
    assert "actionMode.drawBlur = !usesSeparateDialogHeaderButtons()" in mode
    assert "canvas.drawRoundRect(0, y - radius" in mode
    assert "ChatHeaderUiHelper.getHeaderButtonFillColor(resourceProvider)" in mode
    shared = java_block(BAR, "public ActionBarMenu createActionMode(boolean needTop, String tag)")
    assert "if (separateGlassButtons && !nativeIosGlassLayout && ActionBar.this.glassMode)" in shared
    assert "actionMode.setSeparateButtons(separateGlassButtons && !nativeIosGlassLayout)" in shared
    assert "drawSolidShape(canvas, cx - radius" in shared
