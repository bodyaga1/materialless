"""A Material list must not draw legacy divider strokes over card surfaces."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_settings_legacy_dividers_respect_live_card_mode(tmp_path):
    source = (JAVA / "app/exteraless/settingslist/SettingsListTweaks.java").read_text()
    actual = java_block(source, "public static RecyclerView.ItemDecoration dividers()")
    harness = tmp_path / "DividersProbe.java"
    harness.write_text("""
import java.util.ArrayList;
class DividersProbe {
    static class AndroidUtilities { static float density = 2; }
    static class LocaleController { static boolean isRTL; }
    static class Theme { static int key_divider=1; static int getColor(int key){return 0xff777777;} }
    static class MslConfig {
        static boolean enabled=true, dividers=true, fromText=true;
        static boolean enabled(){return enabled;} static boolean dividers(){return dividers;}
        static boolean dividersFromText(){return fromText;}
    }
    static class Paint { void setColor(int x){} void setStrokeWidth(float x){} }
    static class Canvas {
        final ArrayList<float[]> lines = new ArrayList<>();
        void drawLine(float a,float b,float c,float d,Paint p){lines.add(new float[]{a,b,c,d});}
    }
    static class View {
        int left=20,right=400,top,bottom;
        float translation;
        View(int t,int b){top=t;bottom=b;}
        int getLeft(){return left;} int getRight(){return right;}
        int getTop(){return top;} int getBottom(){return bottom;}
        float getTranslationY(){return translation;}
    }
    static class SettingsActivity {
        static class SettingCell extends View {
            SettingCell(int t,int b){super(t,b);}
            float getTextStart(){return 100;} float getTextEnd(){return 280;}
        }
        static class AccountCell extends View { AccountCell(int t,int b){super(t,b);} }
    }
    static class RecyclerView {
        final ArrayList<View> children=new ArrayList<>();
        int getChildCount(){return children.size();}
        View getChildAt(int i){return children.get(i);}
        static class State {}
        static class ItemDecoration {
            public void onDrawOver(Canvas c,RecyclerView r,State s){}
        }
    }
    static class RecyclerListView extends RecyclerView {
        boolean material;
        boolean hasMaterialSettings(){return material;}
    }
    """ + actual + """
    static void expect(boolean b,String message){if(!b)throw new AssertionError(message);}
    static Canvas draw(RecyclerView.ItemDecoration dec,RecyclerListView r){
        Canvas c=new Canvas();
        dec.onDrawOver(c,r,new RecyclerView.State());
        return c;
    }
    public static void main(String[] args){
        RecyclerListView r=new RecyclerListView();
        r.children.add(new SettingsActivity.SettingCell(0,100));
        r.children.add(new SettingsActivity.AccountCell(102,202));
        RecyclerView.ItemDecoration dec=dividers();
        // Existing compact preferences, text anchoring, and gap rules remain unchanged.
        Canvas c=draw(dec,r);
        expect(c.lines.size()==1,"Compact custom divider still works");
        expect(c.lines.get(0)[0]==120 && c.lines.get(0)[1]==100,"LTR text-start line");
        LocaleController.isRTL=true;
        c=draw(dec,r);
        expect(c.lines.size()==1 && c.lines.get(0)[2]==300,"RTL text-start line");
        MslConfig.fromText=false;
        expect(draw(dec,r).lines.get(0)[0]==68,"Full-width preference retained");
        // The SAME decoration must respect the current list mode after a runtime style switch.
        r.material=true;
        for(boolean enabled:new boolean[]{false,true}) for(boolean pref:new boolean[]{false,true}) {
            MslConfig.enabled=enabled; MslConfig.dividers=pref;
            expect(draw(dec,r).lines.isEmpty(),"Material cards must have no overlay divider");
        }
        r.material=false; MslConfig.enabled=true; MslConfig.dividers=true;
        expect(draw(dec,r).lines.size()==1,"Returning to compact restores saved preference");
        MslConfig.dividers=false;
        expect(draw(dec,r).lines.isEmpty(),"User divider switch remains respected in compact mode");
        MslConfig.dividers=true;
        r.children.get(1).top=120;
        expect(draw(dec,r).lines.isEmpty(),"Don't draw divider across separated groups");
        MslConfig.enabled=false;
        expect(draw(dec,r).lines.isEmpty(),"Customization switch still respected");
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(harness)], check=True, timeout=30)
    subprocess.run(["java", "-cp", str(tmp_path), "DividersProbe"], check=True, timeout=30)
