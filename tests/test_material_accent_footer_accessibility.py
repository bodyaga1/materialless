"""Model the real accent footer layout using the bundled font's measured text."""
from pathlib import Path
import math
import re
import shutil
import subprocess

from PIL import ImageFont
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"
SOURCE = MAIN / "java/app/exteraless/settings/MaterialAccentActivity.java"


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_accent_footer_keeps_full_labels_at_large_font_and_compact_width(tmp_path):
    source = SOURCE.read_text()
    create = java_block(source, "public View createView(")
    rows = re.findall(r'addButton\(form, tr\("([^"]+)", "([^"]+)"\), (R.drawable.\w+|0),', create)
    assert len(rows) == 1 and rows[0][0] == "Цвета обоев", "Wallpaper colors must remain a full-width footer action"
    assert "actionBar.createMenu().addItem(APPLY, R.drawable.ic_ab_done" in create
    assert "id == APPLY && !isFinished && fields[0] != null) apply()" in create
    assert 'setContentDescription(tr("Сохранить акценты темы", "Save theme accents"))' in create
    font_path = MAIN / "assets/fonts/rmedium.ttf"
    cases = []
    for ru, en, icon in rows:
        icon = int(icon != "0")
        for label in (ru, en):
            for width in (320, 360, 393):
                available = width - 32 - 24 - (30 if icon else 0)
                for scale in (1, 1.3, 1.5, 1.7, 2):
                    font = ImageFont.truetype(str(font_path), round(16 * scale))
                    natural = math.ceil(font.getlength(label))
                    lines = 1
                    line = ""
                    for word in label.split():
                        candidate = f"{line} {word}" if line else word
                        if line and font.getlength(candidate) > available:
                            lines += 1
                            line = word
                        else:
                            line = candidate
                        # At these tested widths and fonts all individual words fit;
                        # thus this is a conservative ordinary word-wrap estimate.
                        assert font.getlength(line) <= available
                    line_height = sum(font.getmetrics())
                    for rtl in (False, True):
                        cases.append(f'new Case("{label}",{icon},{width},{scale}f,{natural},{lines},{line_height},{str(rtl).lower()})')
    method = java_block(source, "private void addButton(").replace("android.text.TextUtils.", "TextUtils.")
    harness = r'''
import java.util.*;

class AccentFooterProbe {
    static final int FOOTER_BUTTON_DP=52;
    static int dp(int d){return d;}
    static class Context {float scale;boolean rtl;}
    static class Gravity {static final int CENTER=17;}
    static class TextUtils {enum TruncateAt{END}}
    static class View {
        static final int IMPORTANT_FOR_ACCESSIBILITY_NO=2;
        String description; Runnable action;
        int gravity,minHeight,pl,pt,pr,pb,important;
        void setGravity(int v){gravity=v;}
        void setMinimumHeight(int v){minHeight=v;}
        void setPadding(int l,int t,int r,int b){pl=l;pt=t;pr=r;pb=b;}
        void setBackground(Object ignored){}
        void setContentDescription(CharSequence text){description=text.toString();}
        void setImportantForAccessibility(int v){important=v;}
        void setOnClickListener(java.util.function.Consumer<View> click){action=()->click.accept(this);}
    }
    static class ImageView extends View {
        ImageView(Context c){}
        void setImageDrawable(Object ignored){}
        void setColorFilter(int value){}
    }
    static class TextView extends View {
        final Context context;final String text;final float size;
        boolean singleLine,ellipsized;
        TextView(Context c,String text,float size){context=c;this.text=text;this.size=size;}
        void setSingleLine(boolean b){singleLine=b;}
        void setEllipsize(TextUtils.TruncateAt value){ellipsized=value!=null;}
        float getTextSize(){return size*context.scale;}
    }
    static class LinearLayout extends View {
        record Child(View view,LayoutParams params){}
        static class LayoutParams {
            int width,height,end;
            LayoutParams(int width,int height){this.width=width;this.height=height;}
            void setMarginEnd(int v){end=v;}
        }
        final Context context;final ArrayList<Child> children=new ArrayList<>();
        LinearLayout(Context c){context=c;}
        Context getContext(){return context;}
        void addView(View v,LayoutParams params){children.add(new Child(v,params));}
    }
    static class MaterialAccentPreview {static Object packedIcon(Context c,int icon){return null;}}
    static class ExpressiveStyle {
        static Object button(int color,int radius,int stroke){return null;}
        static int ink(int color){return color;}
        static TextView label(Context c,String label,float size,int ink,boolean bold){return new TextView(c,label,size);}
        static LinearLayout.LayoutParams row(int width,int height,float weight,int top){return new LinearLayout.LayoutParams(width,height);}
    }
    // METHOD
    record Case(String label,int icon,int width,float scale,int natural,int lines,int lineHeight,boolean rtl){}
    void expect(boolean b,String why){if(!b)throw new AssertionError(why);}
    void verify(Case c){
        Context context=new Context();context.scale=c.scale;context.rtl=c.rtl;
        LinearLayout form=new LinearLayout(context);
        int[] actions={0};
        addButton(form,c.label,c.icon,7,()->actions[0]++);
        expect(form.children.size()==1,"unexpected footer content");
        var root=form.children.getFirst();
        LinearLayout button=(LinearLayout)root.view;
        TextView label=(TextView)button.children.getLast().view;
        String scenario=c.label+" width="+c.width+" scale="+c.scale+" RTL="+c.rtl;
        expect(button.gravity==Gravity.CENTER&&label.gravity==Gravity.CENTER,"centering changed: "+scenario);
        expect(root.params.width==-1&&button.pl==12&&button.pr==12&&button.pt==8&&button.pb==8,"button sizing changed");
        expect(button.getContext()==context&&label.context.rtl==c.rtl,"RTL context lost");
        int iconWidth=0;
        if(c.icon!=0){
            var icon=button.children.getFirst();
            expect(icon.params.width==22&&icon.params.height==22&&icon.params.end==8&&icon.view.important==View.IMPORTANT_FOR_ACCESSIBILITY_NO,"icon geometry changed");
            iconWidth=icon.params.width+icon.params.end;
        }
        int available=c.width-32-button.pl-button.pr-iconWidth;
        expect(label.text.equals(c.label)&&button.description.equals(c.label),"text or accessibility title changed");
        if(c.natural>available)expect(!label.singleLine&&!label.ellipsized,
            scenario+": label needs "+c.natural+"dp but only "+available+"dp available; one-line title is truncated");
        int textHeight=c.lines*c.lineHeight;
        int contentHeight=Math.max(c.icon==0?0:22,textHeight)+button.pt+button.pb;
        int oldHeight=Math.max(52,Math.round(label.getTextSize()*1.5f)+16);
        int actualHeight=root.params.height>=0?root.params.height:Math.max(button.minHeight,contentHeight);
        expect(actualHeight>=contentHeight,scenario+": footer height clips a wrapped label");
        expect(actualHeight>=oldHeight,scenario+": minimum height shrank");
        if(c.lines==1&&contentHeight<=oldHeight)expect(actualHeight==oldHeight,scenario+": ordinary appearance changed");
        button.action.run();
        expect(actions[0]==1,"footer callback changed");
    }
    public static void main(String[] args){
        AccentFooterProbe p=new AccentFooterProbe();
        for(Case c:new Case[]{CASES})p.verify(c);
    }
}
'''
    path = tmp_path / "AccentFooterProbe.java"
    path.write_text(harness.replace("// METHOD", method).replace("CASES", ",\n".join(cases)), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "AccentFooterProbe"], check=True)
