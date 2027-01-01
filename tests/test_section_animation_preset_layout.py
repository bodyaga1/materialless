"""Exercise the real transition preview and preset construction and layout in a host View model.

Font advances and line heights use the bundled default font. This is a linear-font-scale
layout control-flow regression, not Android rendering or an Android font-scaling test.
"""
from pathlib import Path
import json
import shutil
import subprocess

import pytest
from PIL import ImageFont
from java_source import java_block

MAIN = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main"
SOURCE = MAIN / "java/app/exteraless/settings/SectionAnimationSettingsActivity.java"
STYLE = MAIN / "java/app/exteraless/settingslist/ExpressiveStyle.java"
FONT = MAIN / "assets/fonts/rmedium.ttf"
SCROLL = MAIN / "java/org/telegram/ui/Components/SectionsScrollView.java"


def test_transition_preset_buttons_reflow_without_hiding_text(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    source = SOURCE.read_text(encoding="utf-8")
    style = STYLE.read_text(encoding="utf-8")
    gather = java_block(SCROLL.read_text(encoding="utf-8"), "private void gatherChildren(")
    start = source.index("        TextView replay = button(")
    end = source.index("        duration = new AnimationSlider(", start)
    construction = source[start:end]
    # Include the declaration type on the line where the stage is created.
    stage_start = source.rfind("\n", 0, source.index(" stage = new ")) + 1
    stage_construction = source[stage_start:start]
    row = java_block(source, "private static final class PresetRow") if "class PresetRow" in source else ""
    labels = ["Повторить переход", "Replay transition", "Пресеты", "Presets", "Мягкий подъём", "Soft rise",
              "Сдвиг", "Slide", "Проявление", "Fade", "Без перехода", "Instant",
              "Настройки", "Settings", "Выбранный раздел", "Selected section"]
    entries = []
    for px in range(14, 121):
        font = ImageFont.truetype(str(FONT), px)
        entries.append(f'lines.put({px}, {sum(font.getmetrics())});')
        for label in labels:
            entries.append(f'widths.put({px} + ":" + {json.dumps(label, ensure_ascii=False)}, {font.getlength(label):.5f}f);')
    # Group initialization to avoid the JVM's per-method code-size ceiling.
    font_data = "\n".join(f"static void fonts{i//100}(){{" + "\n".join(entries[i:i+100])+"}" for i in range(0,len(entries),100))
    font_calls = "".join(f"fonts{i//100}();" for i in range(0,len(entries),100))
    fixture = r'''
import java.util.*;
public class SectionPresetProbe {
    static int requests; static float density=1,scale=1; static boolean russian, rtl;
    static int dp(float v){return (int)Math.ceil(v*density);}
    static String tr(String ru,String en){return russian?ru:en;}
    static final Map<String,Float> widths=new HashMap<>(); static final Map<Integer,Integer> lines=new HashMap<>();
    // FONT_DATA
    static class Context {}
    static class Gravity {static final int START=1,CENTER_VERTICAL=2,CENTER=4,TOP=8;}
    static class TypedValue {static final int COMPLEX_UNIT_SP=2;}
    static class AndroidUtilities {static Object bold(){return null;}static Object regular(){return null;}}
    static class View {
        static final int LAYOUT_DIRECTION_LTR=0,LAYOUT_DIRECTION_RTL=1,VISIBLE=0;
        float tx,ty,alpha=1;boolean clipOutline;
        int getVisibility(){return VISIBLE;}float getX(){return left+tx;}float getY(){return top+ty;}
        static class MeasureSpec {
            static final int EXACTLY=1<<30,AT_MOST=2<<30,UNSPECIFIED=0;
            static int makeMeasureSpec(int size,int mode){return Math.max(0,size)|mode;}
            static int getMode(int spec){return spec & (3<<30);}
            static int getSize(int spec){return spec & ~(3<<30);}
        }
        int mw,mh,left,top,right,bottom,minHeight,padL,padR,padT,padB;
        ViewGroup.LayoutParams lp;
        interface OnClickListener{void onClick(View v);}
        OnClickListener click;
        void setOnClickListener(OnClickListener l){click=l;}
        void setBackground(Object o){}void setClipToOutline(boolean clip){clipOutline=clip;}
        void setMinimumHeight(int h){minHeight=h;}
        void setPadding(int l,int t,int r,int b){padL=l;padT=t;padR=r;padB=b;}
        void setPaddingRelative(int s,int t,int e,int b){setPadding(s,t,e,b);}
        int getPaddingLeft(){return padL;} int getPaddingRight(){return padR;}
        int getPaddingTop(){return padT;} int getPaddingBottom(){return padB;}
        int getLayoutDirection(){return rtl?LAYOUT_DIRECTION_RTL:LAYOUT_DIRECTION_LTR;}
        void requestLayout(){requests++;}
        int getMeasuredWidth(){return mw;}int getMeasuredHeight(){return mh;}
        int getWidth(){return right-left;}int getHeight(){return bottom-top;}
        void setMeasuredDimension(int w,int h){mw=w;mh=h;}
        static int resolveSize(int size,int spec){return MeasureSpec.getMode(spec)==MeasureSpec.EXACTLY?MeasureSpec.getSize(spec):MeasureSpec.getMode(spec)==MeasureSpec.AT_MOST?Math.min(size,MeasureSpec.getSize(spec)):size;}
        final void measure(int w,int h){onMeasure(w,h);}
        protected void onMeasure(int w,int h){setMeasuredDimension(resolveSize(0,w),resolveSize(0,h));}
        final void layout(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;onLayout(true,l,t,r,b);}
        protected void onLayout(boolean c,int l,int t,int r,int b){}
    }
    static class ViewGroup extends View {
        static class LayoutParams {static final int MATCH_PARENT=-1,WRAP_CONTENT=-2;
            int width,height,leftMargin,topMargin,rightMargin,bottomMargin;float weight;
            LayoutParams(int w,int h){width=w;height=h;}
            void setMargins(int l,int t,int r,int b){leftMargin=l;topMargin=t;rightMargin=r;bottomMargin=b;}
        }
        final ArrayList<View> children=new ArrayList<>();
        void addView(View child,LayoutParams params){children.add(child);child.lp=params;}
        void addView(View child,int w,int h){addView(child,new LayoutParams(w,h));}
        int getChildCount(){return children.size();}View getChildAt(int i){return children.get(i);}
    }
    static class FrameLayout extends ViewGroup {
        static class LayoutParams extends ViewGroup.LayoutParams {
            LayoutParams(int w,int h){super(w,h);}LayoutParams(int w,int h,int gravity){super(w,h);}
        }
        FrameLayout(Context c){}
        @Override protected void onMeasure(int ws,int hs){
            int width=MeasureSpec.getSize(ws),height=MeasureSpec.getSize(hs),naturalHeight=0;
            for(View child:children){
                ViewGroup.LayoutParams p=child.lp;
                int cw=width-p.leftMargin-p.rightMargin;
                int ch=p.height>=0?p.height:Math.max(0,height-p.topMargin-p.bottomMargin);
                int childHs=p.height>=0 || p.height==-1 && MeasureSpec.getMode(hs)==MeasureSpec.EXACTLY
                        ? MeasureSpec.makeMeasureSpec(ch,MeasureSpec.EXACTLY)
                        : MeasureSpec.makeMeasureSpec(ch,MeasureSpec.getMode(hs)==MeasureSpec.UNSPECIFIED?MeasureSpec.UNSPECIFIED:MeasureSpec.AT_MOST);
                child.measure(MeasureSpec.makeMeasureSpec(cw,MeasureSpec.EXACTLY),childHs);
                naturalHeight=Math.max(naturalHeight,p.topMargin+child.mh+p.bottomMargin);
            }
            setMeasuredDimension(width,resolveSize(naturalHeight,hs));
        }
        @Override protected void onLayout(boolean c,int l,int t,int r,int b){
            for(View child:children){int x=child.lp.leftMargin,y=child.lp.topMargin;child.layout(x,y,x+child.mw,y+child.mh);}
        }
    }
    static class LinearLayout extends ViewGroup {
        static class LayoutParams extends ViewGroup.LayoutParams {
            LayoutParams(int w,int h){super(w,h);}LayoutParams(int w,int h,float weight){super(w,h);this.weight=weight;}
            void setMarginStart(int value){leftMargin=value;}
        }
        static final int VERTICAL=1; int orientation;
        LinearLayout(Context c){}void setOrientation(int v){orientation=v;}int getOrientation(){return orientation;}
        @Override protected void onMeasure(int wSpec,int hSpec){
            if(orientation==VERTICAL){
                int width=MeasureSpec.getSize(wSpec),height=0;
                for(View child:children){
                    ViewGroup.LayoutParams p=child.lp;int cw=width-p.leftMargin-p.rightMargin;
                    child.measure(MeasureSpec.makeMeasureSpec(cw,MeasureSpec.EXACTLY),p.height>=0?MeasureSpec.makeMeasureSpec(p.height,MeasureSpec.EXACTLY):0);
                    height+=p.topMargin+child.mh+p.bottomMargin;
                }
                setMeasuredDimension(width,resolveSize(Math.max(height,minHeight),hSpec));return;
            }
            // Legacy horizontal row: equally weighted children after the inter-cell margin.
            int width=MeasureSpec.getSize(wSpec),space=width,height=0;
            for(View child:children)space-=child.lp.leftMargin;
            int n=children.size();
            for(int i=0;i<n;i++){
                View child=children.get(i);int w=space/n+(i<space%n?1:0);
                child.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),child.lp.height>=0?MeasureSpec.makeMeasureSpec(child.lp.height,MeasureSpec.EXACTLY):0);
                height=Math.max(height,child.mh);
            }
            setMeasuredDimension(width,height);
        }
        @Override protected void onLayout(boolean c,int l,int t,int r,int b){
            if(orientation==VERTICAL){
                int y=0;
                for(View child:children){int x=child.lp.leftMargin;y+=child.lp.topMargin;child.layout(x,y,x+child.mw,y+child.mh);y+=child.mh+child.lp.bottomMargin;}return;
            }
            int x=rtl?getWidth():0;
            for(View child:children){x+=rtl?-child.lp.leftMargin:child.lp.leftMargin;int start=rtl?x-child.mw:x;child.layout(start,0,start+child.mw,child.mh);x+=rtl?-child.mw:child.mw;}
        }
    }
    static class Paint {float sp;}
    static int px(Paint p){return Math.round(p.sp*scale*density);}
    static class Layout {static float getDesiredWidth(CharSequence text,Paint p){return widths.get(px(p)+":"+text.toString());}}
    static class TextView extends View {
        String text="";final Paint paint=new Paint();
        TextView(Context c){}
        void setText(CharSequence text){this.text=text.toString();}
        CharSequence getText(){return text;} Paint getPaint(){return paint;}
        void setTextSize(int unit,float size){paint.sp=size;}void setTypeface(Object font){}
        void setTextColor(int color){}void setGravity(int v){}void setIncludeFontPadding(boolean b){}
        void setMinHeight(int h){minHeight=h;}
        int getCompoundPaddingLeft(){return padL;} int getCompoundPaddingRight(){return padR;}
        int naturalHeight(int width){
            int inner=Math.max(1,width-padL-padR);
            int lineCount=Math.max(1,(int)Math.ceil(Layout.getDesiredWidth(text,paint)/inner));
            return Math.max(minHeight,lineCount*lines.get(px(paint))+padT+padB);
        }
        @Override protected void onMeasure(int wSpec,int hSpec){int width=MeasureSpec.getSize(wSpec);setMeasuredDimension(width,resolveSize(naturalHeight(width),hSpec));}
    }
    static class ExpressiveStyle {
        int hero,surface,text,primary,secondary;
        static Object shape(int color,int a,int b){return null;}static Object ripple(Object drawable,int color){return null;}
        // LABEL
        // STYLE_ROW
    }
    static class BuiltInFeatures {static final String SPRING_NAVIGATION="motion";static int enabled;static void setBool(String key,boolean b){if(b)enabled++;}}
    static class SectionMotion {static int selected=-1;static int preset(int s){return s;}static void save(int s){selected=s;}}
    final ExpressiveStyle colors=new ExpressiveStyle();final TextView[] presets=new TextView[4];
    final LinearLayout content=new LinearLayout(new Context());int refreshes,plays;View previewPage;
    void refresh(){refreshes++;}void play(){plays++;}
    void build(Context context){
        // INITIALIZER
    }
    void buildStage(Context context){
        // STAGE
    }
    static class SectionsProbe {
        final ArrayList<View> children=new ArrayList<>();
        final ViewGroup contentView;
        SectionsProbe(ViewGroup content){contentView=content;}
        // GATHER
    }
    void verifyStage(int screenWidth,float newScale,boolean isRtl){
        scale=newScale;rtl=isRtl;
        int width=dp(screenWidth)-2*dp(14);
        ViewGroup stage=(ViewGroup)content.getChildAt(0);
        ViewGroup stack=stage.getChildCount()==1?(ViewGroup)stage.getChildAt(0):stage;
        TextView header=(TextView)stack.getChildAt(0),foreground=(TextView)stack.getChildAt(1);
        String name=screenWidth+"dp scale="+scale+" density="+density+" ru="+russian+" rtl="+rtl;
        int writes=requests;
        stage.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),stage.lp.height>=0?View.MeasureSpec.makeMeasureSpec(stage.lp.height,View.MeasureSpec.EXACTLY):0);
        stage.layout(0,0,width,stage.mh);
        check(header.mh>=header.naturalHeight(header.mw),"header clipped "+name+" measured="+header.mh+" required="+header.naturalHeight(header.mw));
        check(foreground.mh>=Math.max(dp(144)-dp(46)-dp(14),foreground.naturalHeight(foreground.mw)),"preview panel clipped "+name);
        check(stage.mh>=dp(144),"preview stage lost minimum");
        check(header.top==0&&header.left==0&&header.right==width,"preview header bounds changed");
        check(header.bottom+dp(46)-dp(36)==foreground.top&&foreground.left==dp(14)&&foreground.right==width-dp(14)&&foreground.bottom+dp(14)==stage.mh,"preview spacing/bounds changed "+name);
        if(scale==1&&screenWidth>=280)check(stage.mh==dp(144)&&foreground.top==dp(46)&&foreground.mh==dp(144)-dp(46)-dp(14),"normal preview geometry changed "+name);
        check(foreground==previewPage,"preview page identity changed");
        check(stage.clipOutline&&stack.left==0&&stack.top==0&&stack.getWidth()==stage.getWidth()&&stack.getHeight()==stage.getHeight(),"preview content no longer matches rounded stage");
        // Real section collection sees the preview as one surface, not moving children.
        content.right=dp(screenWidth);content.bottom=stage.mh+dp(24);
        content.setPadding(dp(14),dp(12),dp(14),dp(12));
        stage.layout(dp(14),dp(12),dp(14)+width,dp(12)+stage.mh);
        SectionsProbe sections=new SectionsProbe(content);
        for(float fraction:new float[]{0,.25f,.75f,1})for(boolean slide:new boolean[]{false,true}){
            foreground.tx=slide?(rtl?-1:1)*dp(64)*(1-fraction):0;
            foreground.ty=slide?0:dp(18)*(1-fraction);
            foreground.alpha=fraction;
            sections.children.clear();sections.gatherChildren(content,0,0);
            check(sections.children.size()==1&&sections.children.get(0)==stage,
                  "preview section surface exposes animated children "+name+" fraction="+fraction+" slide="+slide);
        }
        foreground.tx=foreground.ty=0;foreground.alpha=1;
        check(requests==writes,"preview measure requested recursive relayout");
    }
    // BUTTON
    // PRESET_ROW
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    void verify(int screenWidth,float newScale,boolean isRtl,String mode){
        scale=newScale;rtl=isRtl;
        int width=dp(screenWidth)-2*dp(14),gap=dp(8);
        String name=screenWidth+"dp scale="+scale+" density="+density+" ru="+russian+" rtl="+rtl;
        int writes=requests;
        TextView replay=(TextView)content.getChildAt(0);
        if(!mode.equals("preset")){
            replay.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),replay.lp.height>=0?View.MeasureSpec.makeMeasureSpec(replay.lp.height,View.MeasureSpec.EXACTLY):0);
            check(replay.mh>=dp(50)&&replay.mh>=replay.naturalHeight(width),"replay text clipped "+name+" measured="+replay.mh+" required="+replay.naturalHeight(width));
            int before=plays;replay.click.onClick(replay);check(plays==before+1,"replay callback lost");
        }
        if(!mode.equals("replay"))for(int r=0;r<2;r++){
            ViewGroup group=(ViewGroup)content.getChildAt(r+2);
            TextView a=presets[2*r],b=presets[2*r+1];
            check(group.getChildAt(0)==a&&group.getChildAt(1)==b,"preset order/identity changed");
            group.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),0);
            group.layout(0,0,width,group.mh);
            for(TextView v:List.of(a,b)){
                check(v.mh>=dp(54)&&v.mw>=dp(48),"preset touch target "+name);
                check(v.mh>=v.naturalHeight(v.mw),"preset label clipped "+v.text+" "+name+" measured="+v.mh+" required="+v.naturalHeight(v.mw));
                check(v.left>=0&&v.right<=width&&v.top>=0&&v.bottom<=group.mh,"preset outside bounds "+name);
            }
            int required=dp(48);
            for(TextView v:List.of(a,b))required=Math.max(required,(int)Math.ceil(Layout.getDesiredWidth(v.text,v.paint))+v.padL+v.padR);
            boolean shouldStack=(width-gap)/2<required;
            if(shouldStack){check(a.left==0&&b.left==0&&a.right==width&&b.right==width&&a.bottom+gap==b.top,"presets failed to stack with room "+name);}
            else {check(a.top==b.top&&a.bottom==b.bottom&&(rtl?a.left-b.right:b.left-a.right)==gap,"presets lost equal horizontal height/order "+name);}
            for(int i=0;i<2;i++){
                int p=plays,f=refreshes,e=BuiltInFeatures.enabled;TextView v=presets[2*r+i];v.click.onClick(v);
                check(SectionMotion.selected==2*r+i&&plays==p+1&&refreshes==f+1&&BuiltInFeatures.enabled==e+1,"preset callback lost");
            }
        }
        check(requests==writes,"layout requested recursive relayout");
    }
    public static void main(String[] args){
        // FONT_CALLS
        for(float d:new float[]{1,1.5f,2,2.625f,3})for(boolean ru:new boolean[]{true,false}){
            density=d;russian=ru;scale=2;rtl=false;SectionPresetProbe p=new SectionPresetProbe();
            if(args[0].equals("stage"))p.buildStage(new Context());else p.build(new Context());
            for(boolean direction:new boolean[]{false,true})for(float s:new float[]{2,1.3f,1,1.6f})for(int width:new int[]{280,360,411,540,160,411}){if(args[0].equals("stage"))p.verifyStage(width,s,direction);else p.verify(width,s,direction,args[0]);}
        }
        System.out.println("480 linear-scale remeasure cases passed: actual preset/preview construction/layout; measured bundled font advances, host View model");
    }
}
'''
    code = (fixture.replace("// INITIALIZER", construction)
            .replace("// PRESET_ROW", row).replace("// STAGE", stage_construction).replace("// GATHER", gather)
            .replace("// BUTTON", java_block(source, "private TextView button("))
            .replace("// LABEL", java_block(style, "public static TextView label("))
            .replace("// STYLE_ROW", java_block(style, "public static LinearLayout.LayoutParams row("))
            .replace("// FONT_DATA", font_data).replace("// FONT_CALLS", font_calls))
    probe = tmp_path / "SectionPresetProbe.java"
    probe.write_text(code, encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", str(probe)], check=True)
    for mode in ("stage", "replay", "preset", "all"):
        result = subprocess.run(["java", "-cp", str(tmp_path), "SectionPresetProbe", mode], capture_output=True, text=True)
        assert result.returncode == 0, mode + ": " + result.stderr
