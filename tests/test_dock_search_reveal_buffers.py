"""Exercise the real search reveal, selection geometry and buffer reuse on the JVM."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/appearance/FloatingDockView.java"


@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"), reason="JDK required")
@pytest.mark.parametrize("scenario", ["matrix", "read_budget", "animation_lifecycle", "narrow_viewport"])
def test_search_reveal_reuses_width_and_progress_storage(tmp_path, scenario):
    source = SOURCE.read_text(encoding="utf-8")
    methods = "\n".join(java_block(source, signature) for signature in (
        "private int minimumRowWidth(", "private void setBarWidth(", "private void layoutWeights(",
        "private void syncSearchInteraction(", "private void applySearchProgress(", "private void applyProgress(",
        "private void setSearchVisible(", "private void animateTo("))
    harness = """
import java.util.*;
class DockRevealProbe {
    static final int VISIBLE=0,INVISIBLE=4,IMPORTANT_FOR_ACCESSIBILITY_AUTO=0,IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS=4;
    int density=1;
    int dp(int d){return d*density;}
    static class ViewGroup {
        static class LayoutParams {int width=-100,leftMargin;float weight=-1;}
    }
    static class LinearLayout extends View {static class LayoutParams extends ViewGroup.LayoutParams{}}
    static class View {
        final LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams();
        int minimum,padLeft,padTop,padRight,padBottom,visibility=VISIBLE,importance=IMPORTANT_FOR_ACCESSIBILITY_AUTO;
        int layoutWrites,accessWrites;float alpha=1,tx,ty,scaleX=1,scaleY=1;
        boolean enabled=true,clickable=true,focusable=true;
        LinearLayout.LayoutParams getLayoutParams(){return lp;}
        void setLayoutParams(ViewGroup.LayoutParams p){if(p!=lp)throw new AssertionError("unexpected layout instance");layoutWrites++;}
        void setMinimumWidth(int x){minimum=x;}
        void setPadding(int l,int t,int r,int b){padLeft=l;padTop=t;padRight=r;padBottom=b;}
        void setVisibility(int x){visibility=x;}void setAlpha(float x){alpha=x;}
        void setTranslationX(float x){tx=x;}void setTranslationY(float y){ty=y;}
        void setScaleX(float x){scaleX=x;}float getScaleX(){return scaleX;}void setScaleY(float y){scaleY=y;}
        void setEnabled(boolean v){enabled=v;accessWrites++;}void setClickable(boolean v){clickable=v;accessWrites++;}
        void setFocusable(boolean v){focusable=v;accessWrites++;}void setImportantForAccessibility(int v){importance=v;accessWrites++;}
    }
    static class Slot {View col=new View(),tv=new View(),img=new View(),slot=new View(),labelHolder=new View();int labelFullW,labelW;}
    static class FloatingDockConfig {static int motion;static boolean bool(String key){return true;}static int num(String key){return motion;}}
    static class ValueAnimator {
        interface Update{void run(ValueAnimator value);}
        Update update;float fraction;boolean cancelled;
        static ValueAnimator ofFloat(float a,float b){return new ValueAnimator();}
        void addUpdateListener(Update u){update=u;}void start(){}void cancel(){cancelled=true;}
        Object getAnimatedValue(){return fraction;}void frame(float f){fraction=f;update.run(this);}
    }
    View search,searchHolder,bar,barHost,scroller;final ArrayList<Slot> slots=new ArrayList<>();
    int lpWidth,rowInsets,rowInner,iconPx,labelGap,searchSize,searchGap,gen,sel=0,indicators,scrolls;
    float iconScale=1.18f,iconLift=3f,searchTarget=1,searchProgress=1,stockAlpha=1;
    float[] prog=new float[0],applied=new float[0],selW=new float[0];
    boolean attached=true,enabled=true;int visibility=VISIBLE;Object thumbnail;Boolean searchInteractive;
    ValueAnimator searchAnim,anim;int duration=300;
    int getVisibility(){return visibility;}boolean isEnabled(){return enabled;}
    int durationFor(String key){return duration;}void configureAnimation(ValueAnimator a,String part){}
    void scrollToSelection(){scrolls++;}void syncIndicator(){indicators++;}
    ACTUAL
    static void same(boolean yes,String why){if(!yes)throw new AssertionError(why);}
    static void eq(float a,float b,String why){same(Float.floatToIntBits(a)==Float.floatToIntBits(b),why+" "+a+" != "+b);}
    void rebuild(int count,int width,int labelPreset,int scale,boolean searchExists){
        if(searchAnim!=null)searchAnim.cancel();if(anim!=null)anim.cancel();gen++;
        searchAnim=anim=null;slots.clear();density=scale;
        lpWidth=dp(width);searchSize=dp(52);searchGap=dp(8);iconPx=dp(24);labelGap=dp(6);
        rowInsets=dp(12)+dp(2)*Math.max(0,count-1);rowInner=-1;searchInteractive=null;searchTarget=searchProgress=1f;
        search=searchExists?new View():null;searchHolder=searchExists?new View():null;
        scroller=new View();bar=new LinearLayout();barHost=new View();
        for(int i=0;i<count;i++){
            Slot s=new Slot();s.labelFullW=dp(labelPreset==0?0:labelPreset==1?12+i*7:120+i*15);slots.add(s);
        }
        // Production rebuild discards progress/paint stamps; selW is recomputed below.
        prog=new float[0];applied=new float[0];
        int rowW=Math.max(lpWidth-searchSize-searchGap,minimumRowWidth());rowInner=rowW-rowInsets;
        setBarWidth(rowW);layoutWeights(rowInner,-1);
        if(searchExists)applySearchProgress(searchProgress,true); // can precede initialized selection
        prog=new float[count];if(count>0)prog[0]=1f;applied=new float[0];applyProgress();
    }
    int innerAt(float p){int occupied=Math.round((searchSize+searchGap)*Math.max(0f,Math.min(1f,p)));return Math.max(lpWidth-occupied,minimumRowWidth())-rowInsets;}
    void baselineReveal(float p,boolean force){
        // Emulate pre-refactor fresh arrays on geometry changes only. This keeps the original
        // visual calculations, including invalidating every label stamp, as a parity oracle.
        if(search!=null&&(innerAt(p)!=rowInner||force)){
            selW=new float[0];applied=new float[0];
        }
        applySearchProgress(p,force);
    }
    static void viewEq(View a,View b){
        if(a==null||b==null){same(a==b,"different absent view");return;}
        same(a.lp.width==b.lp.width&&a.lp.leftMargin==b.lp.leftMargin&&a.minimum==b.minimum,"pixel bounds changed");
        eq(a.lp.weight,b.lp.weight,"slot weight");eq(a.alpha,b.alpha,"alpha");eq(a.tx,b.tx,"translationX");eq(a.ty,b.ty,"translationY");
        eq(a.scaleX,b.scaleX,"scaleX");eq(a.scaleY,b.scaleY,"scaleY");
        same(a.padLeft==b.padLeft&&a.padTop==b.padTop&&a.padRight==b.padRight&&a.padBottom==b.padBottom,"padding");
        same(a.visibility==b.visibility&&a.importance==b.importance&&a.enabled==b.enabled&&a.clickable==b.clickable&&a.focusable==b.focusable,"search accessibility/visibility changed");
        same(a.layoutWrites==b.layoutWrites&&a.accessWrites==b.accessWrites,"layout/accessibility write sequence changed");
    }
    void equivalent(DockRevealProbe ref){
        same(rowInner==ref.rowInner&&selW.length==ref.selW.length&&slots.size()==ref.slots.size()&&indicators==ref.indicators,"geometry refresh changed");
        eq(searchProgress,ref.searchProgress,"search progress");
        same(Objects.equals(searchInteractive,ref.searchInteractive),"interactive transition changed");
        viewEq(search,ref.search);viewEq(searchHolder,ref.searchHolder);viewEq(scroller,ref.scroller);viewEq(bar,ref.bar);viewEq(barHost,ref.barHost);
        for(int i=0;i<slots.size();i++){
            Slot a=slots.get(i),b=ref.slots.get(i);eq(selW[i],ref.selW[i],"selected width");
            same(a.labelW==b.labelW&&a.labelFullW==b.labelFullW,"label sizing changed");
            viewEq(a.col,b.col);viewEq(a.tv,b.tv);viewEq(a.img,b.img);viewEq(a.slot,b.slot);viewEq(a.labelHolder,b.labelHolder);
        }
    }
    void matrix(){
        DockRevealProbe ref=new DockRevealProbe();int cases=0;
        for(int density:new int[]{1,2})for(int count:new int[]{0,2,4,7,3,7})for(int width:new int[]{118,240,360,600})
        for(int labels=0;labels<3;labels++)for(int motion=0;motion<3;motion++){
            FloatingDockConfig.motion=motion;rebuild(count,width,labels,density,true);ref.rebuild(count,width,labels,density,true);
            equivalent(ref);
            for(int step=0;step<40;step++){
                float p=step<20?step/19f:1f-(step-20)/19f;
                searchTarget=ref.searchTarget=step<20?1f:0f;
                boolean force=step==0||step==20||step==30;
                // Overlapping tab-selection animation changes progress between reveal ticks.
                if(count>1){float f=(step%11)/10f;prog[0]=ref.prog[0]=1f-f;prog[count-1]=ref.prog[count-1]=f;applyProgress();ref.applyProgress();}
                if(step==4){thumbnail=ref.thumbnail=new Object();}
                if(step==13){thumbnail=ref.thumbnail=null;}
                if(step==18){stockAlpha=ref.stockAlpha=0;}
                if(step==19){stockAlpha=ref.stockAlpha=1;}
                if(step==21){enabled=ref.enabled=false;}
                if(step==22){enabled=ref.enabled=true;}
                applySearchProgress(p,force);ref.baselineReveal(p,force);equivalent(ref);
                cases++;
            }
        }
        same(cases==2*6*4*3*3*40,"matrix incomplete");
        // Turning off separate search takes the existing early return without touching buffers.
        rebuild(3,360,1,1,false);float[] a=applied,w=selW;applySearchProgress(.5f,true);same(a==applied&&w==selW,"absent search mutated geometry");
    }
    void budget(){
        rebuild(4,600,2,1,true);applySearchProgress(.1f,true);
        float[] weights=selW,stamps=applied;int wi=0,ai=0;
        for(int i=0;i<10000;i++){
            float p=i%2==0?.9f:.1f;applySearchProgress(p,false);
            if(selW!=weights)wi++;if(applied!=stamps)ai++;weights=selW;stamps=applied;
        }
        same(wi==0&&ai==0,"10000 changed width frames replaced weights="+wi+" and stamps="+ai);
        // Real rebuilds with changing slot counts must resize, not retain old per-slot widths.
        int[] counts={2,7,0,4};
        for(int n:counts){rebuild(n,600,1,1,true);same(selW.length==n&&applied.length==n,"slot-count buffer mismatch");}
    }
    void lifecycle(){
        FloatingDockConfig.motion=1;rebuild(4,600,2,1,true);
        setSearchVisible(false,false);ValueAnimator hide=searchAnim;hide.frame(.4f);
        same(searchProgress<1f&&!search.enabled&&!search.clickable&&!search.focusable&&search.importance==IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,"hiding search still accessible");
        setSearchVisible(true,false);ValueAnimator show=searchAnim;show.frame(.4f);float saved=searchProgress;
        hide.frame(1f);eq(saved,searchProgress,"cancelled hide updated reveal");
        animateTo(new float[]{0f,1f,0f,0f});ValueAnimator select=anim;select.frame(.6f);show.frame(1f);
        same(search.enabled&&search.focusable&&search.clickable&&search.importance==IMPORTANT_FOR_ACCESSIBILITY_AUTO,"visible search not accessible");
        same(scrolls==1,"reveal completion lost");select.frame(1f);same(scrolls==2,"selection completion lost");
        gen++;show.frame(.2f);eq(1f,searchProgress,"stale generation changed revealed search");
        duration=0;setSearchVisible(false,true);eq(0f,searchProgress,"motion-disabled hide did not settle");
        same(!search.enabled&&searchHolder.visibility==INVISIBLE,"disabled motion hide inaccessible state wrong");
    }
    void narrowViewport(){
        // Real compact build parameters: 118dp dock leaves 58dp with separate search visible.
        // Four tabs and the long label maintain the minimum scrollable row (248dp).
        // The visible viewport, unlike the row, expands when the search button merges.
        for(int density:new int[]{1,2})for(int motion=0;motion<3;motion++){
            FloatingDockConfig.motion=motion;rebuild(4,118,2,density,true);
            Slot selected=slots.get(0);
            same(scroller.lp.width==dp(58)&&rowInner==dp(230),"unexpected initial viewport/row");
            same(selected.labelW==dp(4)&&selected.labelHolder.lp.width==dp(4),"initial label does not fit");
            setSearchVisible(false,false);
            ValueAnimator hide=searchAnim;hide.frame(.2f);
            same(scroller.lp.width==dp(70)&&rowInner==dp(230),"the viewport should grow without increasing the row");
            same(selected.tv.lp.width==dp(32),"the final text width should remain stable");
            same(selected.labelW==dp(16)&&selected.labelHolder.lp.width==dp(16),
                    "selected label stayed at "+selected.labelHolder.lp.width+" instead of "+dp(16)+" as viewport grew to "+scroller.lp.width);
            eq(selW[0],dp(70),"selected slot width after viewport growth");
            int writes=selected.labelHolder.layoutWrites,refreshes=indicators;
            hide.frame(.201f); // same rounded viewport width, no geometry/stamp refresh needed
            same(selected.labelHolder.layoutWrites==writes&&indicators==refreshes,"same pixel width refreshed the label");
            hide.frame(.4f);
            same(selected.labelHolder.lp.width==dp(28),"intermediate label width");
            hide.frame(1f);
            same(scroller.lp.width==dp(118)&&rowInner==dp(230),"unexpected settled viewport/row");
            same(selected.labelHolder.lp.width==dp(32),"hidden search left the label truncated");
            eq(selW[0],dp(86),"settled selected slot width");
            setSearchVisible(true,false);searchAnim.frame(1f);
            same(scroller.lp.width==dp(58)&&selected.labelHolder.lp.width==dp(4),"revealed search did not cap label again");
            same(selected.labelFullW==dp(120),"original label shortened permanently");
        }
    }
    public static void main(String[] args){DockRevealProbe p=new DockRevealProbe();switch(args[0]){case "matrix"->p.matrix();case "read_budget"->p.budget();case "narrow_viewport"->p.narrowViewport();default->p.lifecycle();}}
}
""".replace("ACTUAL", methods)
    java = tmp_path / "DockRevealProbe.java"
    java.write_text(harness, encoding="utf-8")
    result = subprocess.run(["javac", str(java)], capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
    result = subprocess.run(["java", "-cp", str(tmp_path), "DockRevealProbe", scenario], capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
