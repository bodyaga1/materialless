"""Exercise the update screen's real frequency-chip construction and adaptive layout on a host JDK.

The lightweight View model exercises production measure/layout control flow, not Android rendering.
"""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
SCREEN = ROOT / "TMessagesProj/src/main/java/app/exteraless/settings/MateriallessUpdateActivity.java"


def test_auto_check_choices_reflow_without_truncating_or_reordering(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    source = SCREEN.read_text(encoding="utf-8")
    begin = source.index(" chipRow = new ")
    begin = source.rfind("\n", 0, begin)
    end = source.index("        betaRow = ", begin)
    initializer = source[begin:end]
    adaptive = java_block(source, "private static final class AutoCheckChips") if "class AutoCheckChips" in source else ""
    fixture = r'''
import java.util.ArrayList;
import java.util.Arrays;

public class AutoCheckLayoutProbe {
    final TextView[] chips = new TextView[GitHubUpdater.AUTO_HOURS.length];
    LinearLayout autoCard = new LinearLayout(new Context());
    int refreshes;
    static boolean ru;
    static float fontScale;
    static int density = 1;
    static int requests;
    void refresh() { refreshes++; }
    void build(Context context) {
        // INITIALIZER
    }
    // ADAPTIVE
    // TEXT
    // LP
    static int dp(float value) { return Math.round(value * density); }
    static String tr(String russian, String english) { return ru ? russian : english; }
    static class Context {}
    static class LocaleController { static boolean isRTL; }
    static class GitHubUpdater {
        static final int[] AUTO_HOURS = {0, 1, 6, 12, 24};
        static int value;
        static void setAutoHours(int hours) { value = hours; }
    }
    static class MaterialMotion { static void pressCard(View v, boolean value) {} }
    static class TypedValue { static final int COMPLEX_UNIT_SP = 2; }
    static class AndroidUtilities {
        static Object bold() { return null; }
        static Object regular() { return null; }
    }
    static class Gravity { static final int CENTER=1, START=2, CENTER_VERTICAL=4; }
    static class TextUtils { enum TruncateAt { END } }
    static class View {
        static final int LAYOUT_DIRECTION_LTR=0, LAYOUT_DIRECTION_RTL=1;
        static final class MeasureSpec {
            static final int EXACTLY=1<<30, AT_MOST=2<<30, UNSPECIFIED=0;
            static int makeMeasureSpec(int size,int mode) { return Math.max(0,size)|mode; }
            static int getMode(int spec) { return spec & (3<<30); }
            static int getSize(int spec) { return spec & ~(3<<30); }
        }
        int measuredWidth, measuredHeight, left, top, right, bottom;
        int minHeight, padL, padT, padR, padB, direction;
        ViewGroup.LayoutParams lp;
        interface OnClickListener { void onClick(View v); }
        OnClickListener listener;
        void setOnClickListener(OnClickListener l) { listener=l; }
        void setContentDescription(CharSequence text) {}
        void setGravity(int v) {}
        void setLayoutDirection(int v) { direction=v; }
        int getLayoutDirection() { return direction; }
        void setPadding(int l,int t,int r,int b) { padL=l;padT=t;padR=r;padB=b; }
        int getPaddingLeft(){return padL;} int getPaddingRight(){return padR;}
        int getPaddingTop(){return padT;} int getPaddingBottom(){return padB;}
        void requestLayout(){requests++;}
        int getMeasuredWidth(){return measuredWidth;}
        int getMeasuredHeight(){return measuredHeight;}
        int getWidth(){return right-left;}
        int getHeight(){return bottom-top;}
        void setMeasuredDimension(int w,int h){measuredWidth=w;measuredHeight=h;}
        static int resolveSize(int size,int spec) {
            return MeasureSpec.getMode(spec)==MeasureSpec.EXACTLY ? MeasureSpec.getSize(spec)
                   : MeasureSpec.getMode(spec)==MeasureSpec.AT_MOST ? Math.min(size,MeasureSpec.getSize(spec)) : size;
        }
        final void measure(int w,int h){onMeasure(w,h);}
        protected void onMeasure(int w,int h){setMeasuredDimension(resolveSize(0,w),resolveSize(0,h));}
        final void layout(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;onLayout(true,l,t,r,b);}
        protected void onLayout(boolean changed,int l,int t,int r,int b){}
    }
    static class ViewGroup extends View {
        static class LayoutParams {
            static final int MATCH_PARENT=-1, WRAP_CONTENT=-2;
            int width,height,leftMargin,rightMargin,topMargin,bottomMargin;
            float weight;
            LayoutParams(int w,int h){width=w;height=h;}
            LayoutParams(int w,int h,float weight){this(w,h);this.weight=weight;}
            void setMargins(int l,int t,int r,int b){leftMargin=l;topMargin=t;rightMargin=r;bottomMargin=b;}
            void setMarginStart(int v){leftMargin=v;}
            void setMarginEnd(int v){rightMargin=v;}
        }
        ArrayList<View> children=new ArrayList<>();
        void addView(View child,LayoutParams params){children.add(child);child.lp=params;}
        int getChildCount(){return children.size();}
        View getChildAt(int i){return children.get(i);}
    }
    static class FrameLayout extends ViewGroup {
        FrameLayout(Context context){}
    }
    static class LinearLayout extends ViewGroup {
        static final int HORIZONTAL=0, VERTICAL=1;
        LinearLayout(Context context){}
        void setOrientation(int direction){}
        @Override protected void onMeasure(int w,int h) {
            // Legacy single row: equal weighted widths after margins, wrap height.
            int width=MeasureSpec.getSize(w), space=width, height=0;
            for(View child:children) space-=child.lp.leftMargin+child.lp.rightMargin;
            int n=children.size();
            for(int i=0;i<n;i++) {
                View child=children.get(i);
                child.measure(MeasureSpec.makeMeasureSpec(space/n+(i<space%n?1:0),MeasureSpec.EXACTLY),0);
                height=Math.max(height,child.getMeasuredHeight());
            }
            setMeasuredDimension(width,height);
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
            int x=0;
            for(View child:children){x+=child.lp.leftMargin;child.layout(x,0,x+child.getMeasuredWidth(),child.getMeasuredHeight());x+=child.getMeasuredWidth()+child.lp.rightMargin;}
        }
    }
    static class TextPaint {}
    static class Layout {
        static float getDesiredWidth(CharSequence text, TextPaint paint) {
            // Default bundled medium face advances at 15px, measured with FreeType for the largest labels.
            // Size is scaled by the test's synthetic density/font scale; actual device typography is not emulated.
            float natural=switch(text.toString()) {
                case "Сутки" -> 41.45f;
                case "Выкл" -> 38.47f;
                case "12 ч" -> 29.0f;
                case "Day" -> 25.13f;
                case "Off" -> 21.0f;
                default -> 30f;
            };
            return natural*fontScale*density;
        }
    }
    static class TextView extends View {
        final TextPaint paint=new TextPaint();
        String label="";
        int maxLines=Integer.MAX_VALUE;
        TextUtils.TruncateAt ellipsize;
        TextView(Context context){}
        void setTextSize(int unit,float size){}
        void setTypeface(Object face){}
        void setMaxLines(int lines){maxLines=lines;}
        void setEllipsize(TextUtils.TruncateAt value){ellipsize=value;}
        void setMinHeight(int min){minHeight=min;}
        void setText(CharSequence text){label=text.toString();}
        CharSequence getText(){return label;}
        TextPaint getPaint(){return paint;}
        int getCompoundPaddingLeft(){return padL;}
        int getCompoundPaddingRight(){return padR;}
        @Override protected void onMeasure(int widthSpec,int heightSpec) {
            int width=MeasureSpec.getSize(widthSpec);
            int natural=(int)Math.ceil(Layout.getDesiredWidth(label,paint));
            int lines=Math.max(1,(int)Math.ceil(natural/(double)Math.max(1,width-padL-padR)));
            int height = Math.max(minHeight,dp((float)Math.ceil(18*fontScale))*Math.min(lines,maxLines)+padT+padB);
            setMeasuredDimension(width,resolveSize(height,heightSpec));
        }
    }
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    void verify(int screenWidth,float scale,boolean rtl,boolean requireWide) {
        fontScale=scale;
        LocaleController.isRTL=rtl;
        ViewGroup row=(ViewGroup)autoCard.getChildAt(0);
        row.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
        int width=dp(screenWidth-64);
        int oldRequests=requests;
        row.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.UNSPECIFIED);
        row.layout(0,0,width,row.getMeasuredHeight());
        check(row.getChildCount()==chips.length,"lost choices");
        String name=screenWidth+"dp, fontScale="+scale+", density="+density+", rtl="+rtl;
        int rowCount=0, previousTop=-1, previousEdge=0;
        ArrayList<Integer> counts=new ArrayList<>();
        for(int i=0;i<chips.length;i++) {
            TextView chip=chips[i];
            check(row.getChildAt(i)==chip,"child identity/order changed");
            check(chip.getMeasuredWidth()>=dp(48)&&chip.getMeasuredHeight()>=dp(48),"inaccessible hit box at "+name+": "+chip.label+" "+chip.getMeasuredWidth()+"x"+chip.getMeasuredHeight());
            check(chip.left>=0 && chip.right<=width && chip.top>=0 && chip.bottom<=row.getMeasuredHeight(),"clipping at "+name);
            if(previousTop!=chip.top) {
                check(i==0 || chip.top >= chips[i-1].bottom+dp(6),"rows overlap at "+name);
                rowCount++; counts.add(1); previousTop=chip.top;
                check(rtl?chip.right==width:chip.left==0,"row not aligned to logical start "+name);
            } else {
                check(rtl?previousEdge-chip.right==dp(6):chip.left-previousEdge==dp(6),"gap/order broken at "+name);
                counts.set(counts.size()-1,counts.get(counts.size()-1)+1);
                check(chip.bottom==chips[i-1].bottom,"unequal row heights at "+name);
            }
            previousEdge=rtl?chip.left:chip.right;
            if (i==chips.length-1||chips[i+1].top!=chip.top) {
                check(rtl?chip.left==0:chip.right==width,"unused end of row at "+name);
            }
            float required=Layout.getDesiredWidth(chip.getText(),chip.getPaint())+chip.padL+chip.padR;
            if(width>=Math.ceil(required)) {
                check(chip.getMeasuredWidth()>=Math.ceil(required),"label needlessly wraps at "+name+": "+chip.label);
            } else {
                check(chip.maxLines==Integer.MAX_VALUE&&chip.ellipsize==null,"narrow fallback truncates labels "+name);
            }
        }
        int min=counts.stream().mapToInt(Integer::intValue).min().orElse(0),max=counts.stream().mapToInt(Integer::intValue).max().orElse(0);
        check(max-min<=1,"unbalanced rows "+counts+" at "+name);
        check(!requireWide||rowCount==1,"wide layout changed at "+name);
        check(requests==oldRequests,"layout hook requested another layout");
        for(int i=0;i<chips.length;i++) {
            int prior=refreshes; chips[i].listener.onClick(chips[i]);
            check(GitHubUpdater.value==GitHubUpdater.AUTO_HOURS[i]&&refreshes==prior+1,"action lost at "+name);
        }
    }
    public static void main(String[] args) {
        for(int d:new int[]{1,2,3}) for(boolean russian:new boolean[]{true,false}) {
            density=d; ru=russian; fontScale=1f;
            AutoCheckLayoutProbe probe=new AutoCheckLayoutProbe(); probe.build(new Context());
            for(boolean rtl:new boolean[]{false,true}) for(float scale:new float[]{1f,1.3f,1.6f,2f}) {
                for(int width:new int[]{280,320,360,411,540,129,411}) {
                    probe.verify(width,scale,rtl,scale==1f && width>=360);
                }
            }
        }
        System.out.println("336 remeasure cases passed (real construction, layout control flow; simulated font metrics)");
    }
}
'''
    code = (fixture.replace("// INITIALIZER", initializer)
            .replace("// ADAPTIVE", adaptive)
            .replace("// TEXT", java_block(source, "private static TextView text("))
            .replace("// LP", java_block(source, "private static LinearLayout.LayoutParams ll(")))
    probe = tmp_path / "AutoCheckLayoutProbe.java"
    probe.write_text(code, encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "AutoCheckLayoutProbe"], check=True)
