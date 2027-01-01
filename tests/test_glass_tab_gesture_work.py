"""Exercise the two real gesture callers and actual GlassTabView geometry/update paths."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"


@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"), reason="JDK required")
@pytest.mark.parametrize("scenario", ["state_matrix", "main_tabs", "statistics"])
def test_tab_gesture_updates_only_for_effective_state_changes(tmp_path, scenario):
    tab = (JAVA / "org/telegram/ui/Components/glass/GlassTabView.java").read_text(encoding="utf-8")
    main = (JAVA / "org/telegram/ui/MainTabsActivity.java").read_text(encoding="utf-8")
    stats = (JAVA / "org/telegram/ui/StatisticActivity.java").read_text(encoding="utf-8")
    methods = "\n".join(java_block(tab, signature) for signature in (
        "public void setGestureSelectedOverride(", "private float getSelectedFactor()",
        "private void updateFloatingContent()", "public void setVisualWidth(",
        "private void checkVisualWidth()", "public void onFactorChanged(",
        "public void updateColors()", "public void updateColorsLottie()"))
    methods = methods.replace("android.view.View icon", "View icon")
    caller = "public void setGestureSelectedOverride(float animatedPosition, boolean allow)"
    harness = """
import java.util.*;
class GlassGestureProbe {
    static void expect(boolean b,String why){if(!b)throw new AssertionError(why);}
    static class MathUtils {static float clamp(float x,float min,float max){return Math.max(min,Math.min(max,x));}}
    static class View {
        final static int VISIBLE=0,GONE=8;int visibility=VISIBLE;int invalidations;
        float tx,alpha=1;
        void setTranslationX(float x){tx=x;}void setAlpha(float a){alpha=a;}
        int getVisibility(){return visibility;}void invalidate(){invalidations++;}
    }
    static class TextView extends View {String text="Sample tab";String getText(){return text;}}
    static class Paint {int measures;float measureText(String text){measures++;return text.length()*5f;}}
    static class FactorAnimator {float factor;float getFloatValue(){return factor;}}
    static class Theme {
        static int key_glass_tabUnselected=1,key_glass_tabSelected=2,key_glass_tabSelectedText=3;static int color=10;
        static int getColor(int key,Object resource){return color+key;}
    }
    static class GlassTabView extends View {
        boolean mainTabFloating,mainTabMaterial3,hasGestureSelectedOverride,hasVisualWidth;
        float gestureSelectedOverride,visualWidth,floatingIconShiftX;
        static final int ANIMATOR_ID_IS_SELECTED=0;
        final FactorAnimator isSelectedAnimator=new FactorAnimator();
        TextView textView=new TextView();View imageView=new View(),backupImageView;
        final Paint defaultTextPaint=new Paint();
        int colorDefault,colorSelected,colorSelectedText,layoutWrites,colorUpdates;
        int measuredWidth=160;
        Object resourcesProvider;
        int dp(float d){return (int)Math.ceil(d);}
        int getMeasuredWidth(){return measuredWidth;}
        void requestLayout(){layoutWrites++;}
        void applyColors(){colorUpdates++;}
        TAB_METHODS
        void animator(float f){isSelectedAnimator.factor=f;onFactorChanged(ANIMATOR_ID_IS_SELECTED,f,1,isSelectedAnimator);}
        void checkGeometry(boolean enabled,float raw){
            float f=enabled?raw:isSelectedAnimator.factor;
            expect(hasGestureSelectedOverride==enabled&&getSelectedFactor()==f,"effective override changed");
            expect(gestureSelectedOverride==raw,"raw gesture field lost");
            if(mainTabFloating){
                float w=textView.visibility==VISIBLE?textView.text.length()*5f:0f;
                float offset=hasVisualWidth?(visualWidth-measuredWidth)/2f:0f;
                expect(floatingIconShiftX==-f*(dp(6)+w)/2f,"icon shift changed");
                expect((backupImageView!=null?backupImageView:imageView).tx==offset+floatingIconShiftX,"icon position changed");
                expect(textView.tx==offset+f*(dp(24)+dp(6))/2f&&textView.alpha==f,"label geometry changed");
            }
        }
        void resetCounters(){invalidations=layoutWrites=defaultTextPaint.measures=colorUpdates=0;}
    }
    static class MainTabs {
        final View tabsView=new View();final GlassTabView[] tabs;
        final int[] positions={4,1,3,0,2,5};
        MainTabs(int mode){tabs=makeTabs(6,mode);}
        // Tab positions themselves are covered by the dedicated gesture-snapshot test.
        List<String> dockPageSnapshot(){return List.of("calls","contacts","profile","settings","chats","feed");}
        int indexToPosition(int i,List<String> pages){return positions[i];}
        MAIN_CALLER
    }
    static class Statistics {
        final View tabsView=new View();final GlassTabView[] tabs;
        Statistics(int mode){tabs=makeTabs(3,mode);}
        STATS_CALLER
    }
    static GlassTabView[] makeTabs(int n,int mode){
        GlassTabView[] tabs=new GlassTabView[n];
        for(int i=0;i<n;i++){
            GlassTabView tab=tabs[i]=new GlassTabView();
            tab.mainTabFloating=mode==1;tab.mainTabMaterial3=mode==2;
            if(i%2==0)tab.backupImageView=new View();
            tab.animator(0);tab.resetCounters();
        }
        return tabs;
    }
    static void matrix(){
        for(int mode=0;mode<3;mode++)for(boolean titleVisible:new boolean[]{false,true})for(boolean avatar:new boolean[]{false,true}){
            GlassTabView x=makeTabs(1,mode)[0];x.textView.visibility=titleVisible?View.VISIBLE:View.GONE;
            x.backupImageView=avatar?new View():null;
            x.animator(.4f);x.setVisualWidth(140);x.resetCounters();
            boolean has=false;float previous=0;
            for(int i=0;i<64;i++){
                boolean allow=(i/8)%2==1;float value=(i/2)%4*.25f;
                boolean enabled=allow&&!x.mainTabMaterial3;
                boolean changed=has!=enabled||enabled&&previous!=value;
                int inv=x.invalidations,layout=x.layoutWrites,measure=x.defaultTextPaint.measures;
                x.setGestureSelectedOverride(value,allow);
                x.checkGeometry(enabled,value);
                expect(x.invalidations==inv+(changed?1:0),"same effective gesture invalidated: mode="+mode+" step="+i);
                expect(x.layoutWrites==layout+(changed&&mode==1?1:0),"same effective gesture requested layout");
                expect(x.defaultTextPaint.measures==measure+(changed&&mode==1&&titleVisible?1:0),"same effective gesture measured text");
                has=enabled;previous=value;
            }
            // Cancel/release when raw factor matches the animator still changes ownership.
            x.setGestureSelectedOverride(.4f,true);int old=x.invalidations;
            x.setGestureSelectedOverride(.4f,false);
            expect(x.invalidations==old+(mode==2?0:1),"override release omitted");
            x.animator(.75f);x.checkGeometry(false,.4f);
            // Explicit refresh and layout callbacks must work when gesture state repeats.
            int colorUpdates=x.colorUpdates;int before=x.invalidations;
            Theme.color++;x.updateColors();
            expect(x.colorUpdates==colorUpdates+1&&x.invalidations==before+1,"theme refresh suppressed");
            before=x.invalidations;x.updateColorsLottie();
            expect(x.invalidations==before+1,"explicit equal-color refresh suppressed");
            before=x.invalidations;x.setVisualWidth(160);
            expect(x.invalidations==before+1,"new layout width refresh suppressed");x.checkGeometry(false,.4f);
        }
    }
    static void callerBudget(boolean stats){
        for(int mode=0;mode<3;mode++){
            MainTabs main=new MainTabs(mode);Statistics statistics=new Statistics(mode);
            GlassTabView[] tabs=stats?statistics.tabs:main.tabs;View parent=stats?statistics.tabsView:main.tabsView;
            int n=tabs.length;
            for(int i=0;i<10000;i++){
                float p=i%2==0?.25f:.75f;
                if(stats)statistics.setGestureSelectedOverride(p,true);else main.setGestureSelectedOverride(p,true);
                for(int j=0;j<n;j++)tabs[j].checkGeometry(mode!=2,Math.max(0,1f-Math.abs((stats?j:main.positions[j])-p)));
            }
            int invalid=0,layout=0,measures=0;
            for(GlassTabView tab:tabs){invalid+=tab.invalidations;layout+=tab.layoutWrites;measures+=tab.defaultTextPaint.measures;}
            int expected=mode==2?0:20000+n-2;
            expect(invalid==expected,"child invalidations="+invalid+", expected="+expected);
            expect(layout==(mode==1?expected:0)&&measures==(mode==1?expected:0),"child layout/measure budget violated");
            expect(parent.invalidations==10000,"caller redraw contract changed");
            // Release override once, then manual page animation sends different but ignored raw values.
            if(stats)statistics.setGestureSelectedOverride(0,false);else main.setGestureSelectedOverride(0,false);
            for(GlassTabView tab:tabs){tab.animator(.25f);tab.resetCounters();}
            for(int i=0;i<10000;i++){
                float p=(i%10)/10f;
                if(stats)statistics.setGestureSelectedOverride(p,false);else main.setGestureSelectedOverride(p,false);
                for(int j=0;j<n;j++)tabs[j].checkGeometry(false,Math.max(0,1f-Math.abs((stats?j:main.positions[j])-p)));
            }
            for(GlassTabView tab:tabs)expect(tab.invalidations==0&&tab.layoutWrites==0&&tab.defaultTextPaint.measures==0,"disabled override repeated work");
            expect(parent.invalidations==20001,"manual parent redraw changed");
        }
    }
    public static void main(String[] args){if(args[0].equals("state_matrix"))matrix();else callerBudget(args[0].equals("statistics"));}
}
""".replace("TAB_METHODS", methods).replace("MAIN_CALLER", java_block(main, caller)).replace("STATS_CALLER", java_block(stats, caller))
    java = tmp_path / "GlassGestureProbe.java"
    java.write_text(harness, encoding="utf-8")
    result = subprocess.run(["javac", str(java)], capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
    result = subprocess.run(["java", "-cp", str(tmp_path), "GlassGestureProbe", scenario], capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
