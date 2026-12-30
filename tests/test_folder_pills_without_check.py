"""The expressive folder pill uses the same content width as its classic sibling."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
TABS = ROOT / "Components/FilterTabsView.java"


def test_dialog_folder_selection_remains_accessible_and_theme_aware():
    code = TABS.read_text()
    dialogs = (ROOT / "DialogsActivity.java").read_text()
    assert "filterTabsView.setMaterialFolderButtons(true)" in dialogs
    assert "folderCheckPaint" not in code and "folderContentSave" not in code and "checkWidth" not in code
    measure = java_block(code, "public int getWidth(boolean store)")
    assert "materialFolderButtons" not in measure
    draw = java_block(code, "protected void onDraw(@NonNull Canvas canvas)")
    for part in ("folderAccent", "ColorUtils.blendARGB(folderSurface, folderAccent, selected)",
                 "ColorUtils.blendARGB(counterFill, activeInk, selected)", "counterPaint.setColor(counterFill)",
                 "canvas.drawRoundRect(solidFillRect", "textPaint.setColor", "deletePaint"):
        assert part in draw
    access = java_block(code, "public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info)")
    assert "info.setSelected(currentTab != null && selectedTabId != -1 && currentTab.id == selectedTabId)" in access
    assert "AccDescrUnreadCount" in access and "ACTION_LONG_CLICK" in access


@pytest.mark.skipif(not shutil.which("java"), reason="Java required")
def test_actual_width_and_content_centering_without_reserved_check_slot(tmp_path):
    code = TABS.read_text()
    width = java_block(code, "public int getWidth(boolean store)")
    draw = java_block(code, "protected void onDraw(@NonNull Canvas canvas)")
    geometry = draw[draw.index("int tabType = currentTab.titleType();"):draw.index("if (animateTextX)")]
    probe = tmp_path / "FolderPillProbe.java"
    probe.write_text("""import java.util.*;
class FolderPillProbe {
    static double density=1;
    static int dp(float d){return (int)Math.ceil(d*density);}
    static final float TAB_COUNTER_HEIGHT=17.333f;
    static class NekoXConfig {static final int TITLE_TYPE_TEXT=0,TITLE_TYPE_ICON=1,TITLE_TYPE_MIX=2;}
    static class NekoConfig {static Type tabsTitleType=new Type(); static class Type {int value; int Int(){return value;}}}
    static class FolderIconHelper {static int getTotalIconWidth(int t){return t==0?0:dp(t==1?20:26);}}
    static class HintView2 {static float measureCorrectly(String s, Paint p){return p.measureText(s);}}
    static class Paint {float measureText(String s){return dp(s.length()*8);}}
    static Paint textPaint=new Paint(),textCounterPaint=new Paint();
    static boolean isEditing,materialFolderButtons;
    static class Delegate {int count; int getTabCounter(int id){return count;}}
    static Delegate delegate=new Delegate();
    static class Tab {
        String title; int iconWidth, titleWidth, counter,id;boolean isDefault;
        int titleType(){return NekoConfig.tabsTitleType.Int();}
        WIDTH
    }
    static class View {
        Tab currentTab; int measured,tabWidth;
        int getMeasuredWidth(){return measured;}
        float contents(int countWidth,String counterText,float editingStartAnimationProgress) {
            boolean animateCounterRemove=false;
            GEOMETRY
            return textX;
        }
    }
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        for(double scale:new double[]{1,1.25,2,3.5}){
            density=scale;
            for(int type:new int[]{0,1,2})for(int count:new int[]{0,1,12,100000})for(boolean edit:new boolean[]{false,true}){
                NekoConfig.tabsTitleType.value=type;isEditing=edit;
                Tab tab=new Tab();tab.title=type==1?"":"Все чаты";
                delegate.count=count;
                materialFolderButtons=false;int classic=tab.getWidth(true);
                materialFolderButtons=true;int expressive=tab.getWidth(false);
                int cw=count>0?Math.max(dp(TAB_COUNTER_HEIGHT-10),(int)Math.ceil(textCounterPaint.measureText(Integer.toString(count))))+dp(10):0;
                check(classic==expressive);
                // Drawing center is independent of selected state; no per-selection translation.
                View view=new View();view.currentTab=tab;view.measured=expressive+dp(24);
                float leftText=view.contents(cw,count>0?Integer.toString(count):null,0);
                if(!edit || count>0){
                    check(view.tabWidth==classic);
                    check(Math.abs((leftText-tab.iconWidth)-(view.measured-view.tabWidth)/2f)<.001f);
                    check(Math.abs((leftText-tab.iconWidth)-(view.measured-(leftText-tab.iconWidth+view.tabWidth)))<.001f);
                }
            }
        }
    }
}
""".replace("WIDTH", width).replace("GEOMETRY", geometry))
    subprocess.run(["java", str(probe)], check=True, timeout=30)
