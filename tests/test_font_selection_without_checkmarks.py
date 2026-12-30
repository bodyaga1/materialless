"""Font preview rows retain their native labels/face and color-only selected state."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
FONT = ROOT / "TMessagesProj/src/main/java/app/exteraless/settings/MaterialFontsActivity.java"


@pytest.mark.skipif(not shutil.which("java"), reason="JDK required")
def test_real_font_selection_updates_color_and_accessibility_not_label(tmp_path):
    source = FONT.read_text()
    add = java_block(source, "private void addChoice(")
    assert "label(context, name, 17" in add
    assert "choice.setOnClickListener(v -> select(family, true))" in add
    assert "choice.setPaddingRelative(dp(20), dp(12), dp(20), dp(12))" in add
    assert "✓" not in source
    select = java_block(source, "private void select(")
    probe = tmp_path / "FontsSelectionProbe.java"
    probe.write_text('''
class FontsSelectionProbe {
    static class InterfaceFonts {
        static final int DEFAULT=0, CUSTOM=5, LAST_FAMILY=7;
        static boolean isLocalFamily(int n){return n>=CUSTOM;}
    }
    static class View {static final int GONE=8,VISIBLE=0; int visibility; void setVisibility(int n){visibility=n;}}
    static class Typeface {int id;Typeface(int id){this.id=id;}}
    static class TextView extends View {
        String text; boolean selected; int fill; Typeface face;
        TextView(String s){text=s;}
        void setSelected(boolean b){selected=b;}
        void setTypeface(Typeface f){face=f;}
        void setBackground(int c){fill=c;}
    }
    static class ExpressiveStyle {
        int hero=321,surface=123,text=400;
        static int ripple(int c,int text){return c;}
        static int shape(int c,int r,int r2){return c;}
    }
    static class MaterialMotion {
        static boolean enabled(){return false;}
        static void changed(TextView v,int x){}
    }
    static class Scroll {void smoothScrollTo(int a,int b){} void scrollTo(int a,int b){}}
    static class SeekBar {int progress;void setProgress(int n){progress=n;}}
    String[] names={"Default","Roboto","Condensed","Serif","System","My font 1","My font 2","My font 3"};
    TextView[] choices=new TextView[8];
    View[] customRows=new View[]{new View(),new View(),new View()},deleteButtons=new View[]{new View(),new View(),new View()};
    TextView headline=new TextView("Aa"),sample=new TextView("Example");
    ExpressiveStyle colors=new ExpressiveStyle(); Scroll scroll=new Scroll(); SeekBar weightSlider=new SeekBar();
    int selection=-1,previewSlot=5,previewUpdates;
    FontsSelectionProbe(){for(int i=0;i<choices.length;i++)choices[i]=new TextView(names[i]);}
    Typeface faceFor(int i){return i==7?null:new Typeface(i);}
    int weightFor(int i){return i%3;}
    void updatePreview(){previewUpdates++;}
''' + select + '''
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        FontsSelectionProbe p=new FontsSelectionProbe();
        for(int selected:new int[]{0,3,1,6,5,0}){
            p.select(selected,true);
            check(p.selection==selected);
            check(p.weightSlider.progress==selected%3);
            for(int i=0;i<p.choices.length;i++){
                TextView row=p.choices[i];
                check(row.text.equals(p.names[i]));
                if(i==7)continue; // unavailable custom slot remains hidden
                check(row.selected==(i==selected));
                check(row.fill==(row.selected?p.colors.hero:p.colors.surface));
                check(row.face.id==i);
            }
            check(p.customRows[2].visibility==View.GONE);
            check(p.deleteButtons[0].visibility==View.GONE);
        }
        check(p.previewUpdates==6);
    }
}
''')
    subprocess.run(["java", str(probe)], check=True)
