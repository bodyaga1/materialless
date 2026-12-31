"""Font specimen cards retain labels and accessible, color-only selected state."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
FONT = ROOT / "TMessagesProj/src/main/java/app/exteraless/settings/MaterialFontsActivity.java"


def test_font_route_owns_opaque_header_with_no_previous_settings_overlay():
    source = FONT.read_text()
    entry = (FONT.parent / "MateriallessSettingsActivity.java").read_text()
    assert "presentFragment(new MaterialFontsActivity())" in entry
    create = java_block(source, "public View createView(Context context)")
    assert "frame.setBackgroundColor(colors.canvas | 0xff000000)" in create
    assert "frame.addView(screen, MATCH_PARENT, MATCH_PARENT)" in create
    assert create.index("applyStandaloneSettingsHeader();") < create.index("actionBar.setAddToContainer(false)")
    assert create.index("AndroidUtilities.removeFromParent(actionBar)") < create.index("screen.addView(actionBar, MATCH_PARENT, WRAP_CONTENT)")
    assert create.index("screen.addView(actionBar, MATCH_PARENT, WRAP_CONTENT)") < create.index("screen.addView(previewBlock, MATCH_PARENT, WRAP_CONTENT)")
    assert "applyStandaloneSettingsHeader(scroll)" not in create
    assert "actionBar.createMenu()" not in create  # no inherited settings search button
    assert "return false;" in java_block(source, "public boolean isActionBarCrossfadeEnabled()")
    assert "colors.canvas | 0xff000000" in java_block(source, "public int getSwipeBackStatusBarColor()")
    insets = java_block(source, "public void onInsets(")
    assert "screen.setPadding(left, 0, right, 0)" in insets  # native bar already measures the status inset
    assert "dp(6) + bottom" in insets  # footer handles navigation inset, not the header


@pytest.mark.skipif(not shutil.which("java"), reason="JDK required")
def test_real_font_selection_updates_color_and_accessibility_not_label(tmp_path):
    source = FONT.read_text()
    add = java_block(source, "private void addChoice(")
    assert 'label(context, name, 19' in add
    assert 'Привет, как дела? · 0123' in add
    assert 'label(context, "Аа"' not in add
    assert "card.setOnClickListener(v -> select(family, true))" in add
    assert "card.setContentDescription(name)" in add
    assert "card.setPaddingRelative(dp(16), dp(10), dp(16), dp(10))" in add
    assert "config.fontScale" in source and "config.screenHeightDp / fontScale >= 560" in source
    assert "screen.addView(previewBlock, MATCH_PARENT, WRAP_CONTENT)" in source
    assert "column.addView(previewBlock, MATCH_PARENT, WRAP_CONTENT)" in source
    assert "applyStandaloneSettingsHeader();" in source
    assert "scroll.scrollTo(0, 0)" not in java_block(source, "private void select(")
    assert 'pendingWeights[selection] = weight' in source
    assert 'InterfaceFonts.sample(selection, i, false, selectedPreview)' in source
    assert "showCategory(MY_FONTS, true)" in source
    assert "✓" not in source
    select = java_block(source, "private void select(")
    update = java_block(source, "private void updatePreview(")
    category = java_block(source, "private static int categoryForFamily(")
    show = java_block(source, "private void showCategory(")
    titleface = java_block(source, "private Typeface titleFaceFor(")
    probe = tmp_path / "FontsSelectionProbe.java"
    probe.write_text('''
class FontsSelectionProbe {
    static class InterfaceFonts {
        static final int DEFAULT=0, SYSTEM=4, CUSTOM=5, LAST_CUSTOM=7, LAST_FAMILY=9, SEMIBOLD=1,BOLD=2;
        static class Preview {}
        static Typeface sample(int family,int weight,boolean bold,Preview preview){
            return new Typeface(family,weight,bold,preview);
        }
        static boolean isLocalFamily(int n){return n>=CUSTOM && n<=LAST_CUSTOM;}
    }
    static class View {static final int GONE=8,VISIBLE=0; int visibility; void setVisibility(int n){visibility=n;}}
    static class Typeface {
        int id,weight; boolean bold; InterfaceFonts.Preview preview;
        Typeface(int id){this(id,0,false,null);}
        Typeface(int id,int weight,boolean bold,InterfaceFonts.Preview preview){this.id=id;this.weight=weight;this.bold=bold;this.preview=preview;}
    }
    static class LinearLayout extends View {
        boolean selected; int fill;
        void setSelected(boolean b){selected=b;}
        void setBackground(int c){fill=c;}
    }
    static class TextView extends View {
        String text; int ink,fill; boolean selected; Typeface face;
        TextView(String s){text=s;}
        void setTypeface(Typeface f){face=f;}
        void setTextColor(int c){ink=c;}
        void setText(String s){text=s;} String getText(){return text;}
        void setSelected(boolean b){selected=b;} void setBackground(int fill){this.fill=fill;}
    }
    static class ExpressiveStyle {
        int primary=321,surface=123,text=400,secondary=401;
        static int ink(int bg){return 999;}
        static int ripple(int c,int text){return c;}
        static int shape(int c,int r,int r2){return c;}
        static int button(int c,int r,int stroke){return c;}
    }
    static class MaterialMotion {
        static boolean enabled(){return false;}
        static void changed(TextView v,int x){}
    }
    String[] names={"Default","Roboto","Condensed","Serif","System","My font 1","My font 2","My font 3","Inter","Rubik"};
    TextView[] choices=new TextView[10], specimens=new TextView[10];
    LinearLayout[] choiceCards=new LinearLayout[10];
    View[] customRows=new View[]{new View(),new View(),new View()},deleteButtons=new View[]{new View(),new View(),new View()};
    TextView headline=new TextView("Aa"),sample=new TextView("Example"),fontTitle=new TextView("");
    TextView[] weights={new TextView("Regular"),new TextView("Semibold"),new TextView("Bold")};
    InterfaceFonts.Preview preview=new InterfaceFonts.Preview();
    String tr(String ru,String en){return en;}
    ExpressiveStyle colors=new ExpressiveStyle();
    static final int SYSTEM=0,LIBRARY=1,MY_FONTS=2;
    TextView[] tabs={new TextView("System"),new TextView("Library"),new TextView("My fonts")};
    TextView[] counts={new TextView(""),new TextView(""),new TextView("")};
    LinearLayout[] categories={new LinearLayout(),new LinearLayout(),new LinearLayout()};
    static class Scroll {int resets;void scrollTo(int x,int y){resets++;}}
    Scroll scroll=new Scroll();
    int selection=-1,previewSlot=5,category=-1;
    FontsSelectionProbe(){for(int i=0;i<choices.length;i++){choices[i]=new TextView(names[i]);specimens[i]=new TextView("Привет, как дела? · 0123");choiceCards[i]=new LinearLayout();}}
    Typeface faceFor(int i){return i==7?null:new Typeface(i);}
    int weightFor(int i){return i%3;}
''' + select + update + category + show + titleface + '''
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        FontsSelectionProbe p=new FontsSelectionProbe();
        for(int selected:new int[]{0,3,1,8,9,6,5,0}){
            int tab=p.categoryForFamily(selected);
            p.showCategory(tab,true);
            for (int i=0;i<3;i++){
                check(p.tabs[i].selected==(i==tab));
                check(p.categories[i].visibility==(i==tab?View.VISIBLE:View.GONE));
            }
            p.select(selected,true);
            check(p.selection==selected && p.category==tab);
            p.showCategory((tab+1)%3,false);
            check(p.selection==selected); // browsing never changes the draft
            check(p.fontTitle.text.equals(p.names[selected]) && p.fontTitle.face.bold);
            check(p.headline.face.id==selected && p.headline.face.bold);
            check(p.sample.face.id==selected && !p.sample.face.bold && p.sample.face.weight==selected%3);
            check(p.sample.face.preview==(selected==p.previewSlot?p.preview:null));
            for(int w=0;w<3;w++){
                check(p.weights[w].selected==(w==selected%3));
                check(p.weights[w].face.weight==w && p.weights[w].face.id==selected);
                check(p.weights[w].fill==(w==selected%3?p.colors.primary:p.colors.surface));
            }
            for(int i=0;i<p.choices.length;i++){
                TextView row=p.choices[i];
                check(row.text.equals(p.names[i]));
                if(i==7)continue; // unavailable custom slot remains hidden
                LinearLayout card=p.choiceCards[i];
                check(card.selected==(i==selected));
                check(card.fill==(card.selected?p.colors.primary:p.colors.surface));
                check(row.ink==(card.selected?999:p.colors.text));
                check(row.face.id==i && p.specimens[i].face.id==i);
                check(p.specimens[i].text.equals("Привет, как дела? · 0123"));
                check(p.specimens[i].ink==(card.selected?999:p.colors.secondary));
                check(row.face.bold);
            }
            check(p.customRows[2].visibility==View.GONE && p.counts[MY_FONTS].text.equals("2/3"));
            check(p.deleteButtons[0].visibility==View.GONE);
        }
        check(p.scroll.resets==8);
    }
}
''')
    subprocess.run(["java", str(probe)], check=True)
