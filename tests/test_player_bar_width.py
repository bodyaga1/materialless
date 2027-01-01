"""Exercise the actual contextual player header's responsive margins and control visibility."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

JAVA=Path(__file__).resolve().parents[1]/'TMessagesProj/src/main/java/app/exteraless/player'


@pytest.mark.skipif(not shutil.which('javac') or not shutil.which('java'),reason='JDK required')
def test_context_player_fit_title_and_essential_controls(tmp_path):
    source=(JAVA/'PlayerBarView.java').read_text(encoding='utf-8')
    apply=java_block(source,'public void applyStyle(boolean animated)')
    adaptive='private void fitWidth(int width)' in source
    fit=java_block(source,'private void fitWidth(int width)') if adaptive else ''
    plate='\n'.join(java_block(source, marker) for marker in ('public void setJoinedTopPanel(', 'public int getTopPanelColor(', 'private void updatePlate('))
    if adaptive:
        measure=java_block(source,'protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec)')
        assert 'MeasureSpec.getSize(widthMeasureSpec)' in measure
        assert measure.index('fitWidth(')<measure.index('super.onMeasure(')
    code=r'''
public class PlayerBarWidthProbe {
    static final int VISIBLE=0,GONE=8,HEIGHT_DP=52;
    static float density=1f;
    static int dp(float v){return (int)Math.ceil(v*density);}
    static class FrameLayout {static class LayoutParams{int width,height,leftMargin,rightMargin;LayoutParams(int w,int h,int l,int r){width=dp(w);height=dp(h);leftMargin=dp(l);rightMargin=dp(r);}}}
    static class LinearLayout {static class LayoutParams{int width,height;LayoutParams(int w,int h){width=dp(w);height=dp(h);}}}
    static class View {
        final Object params;int visibility=VISIBLE;
        View(Object p){params=p;}
        Object getLayoutParams(){return params;}
        void setLayoutParams(Object p){}
        void setVisibility(int v){visibility=v;}
        int getVisibility(){return visibility;}
        void setRadius(int r){}
        void setTextSize(int unit,int size){}
        void setRingVisible(boolean v){}
        void setListener(int seed,java.util.function.BiConsumer<Object,Integer> listener){}
    }
    static class TypedValue {static final int COMPLEX_UNIT_DIP=1;}
    static class Background {int alpha=255,color;void setAlpha(int a){alpha=a;}void setCornerRadius(float r){}void setColor(int c){color=c;}void invalidateSelf(){}}
    static class Colors {int primaryContainer;}
    static class PlayerStyle {
        static final int MINI_SHAPE_PILL=1,MINI_SHAPE_SQUARE=2,MINI_COVER_HIDDEN=2,MINI_COVER_ROUND=1,MINI_PROGRESS_RING=0;
        static int coverMode,shape;
        static boolean compact,previous=true,next=true,close=true;
        static boolean miniCompact(){return compact;}
        static int miniCover(){return coverMode;}
        static int miniShape(){return shape;}
        static boolean miniPrevious(){return previous;}
        static boolean miniNext(){return next;}
        static boolean miniClose(){return close;}
        static int miniProgress(){return 0;}
        static boolean miniThemeColors(){return true;}
    }
    float cardRadius;int seed,progressStyle,width;
    boolean joinedTopPanel,clipToOutline=true;Runnable plateInvalidator;int plateNotifications;
    Background background;
    void setBackground(Background bg){background=bg;}
    void setClipToOutline(boolean clip){clipToOutline=clip;}
    View cover=new View(new FrameLayout.LayoutParams(36,36,12,0));
    View texts=new View(new FrameLayout.LayoutParams(0,0,60,170));
    View prevButton=new View(new LinearLayout.LayoutParams(40,40));
    View playButton=new View(new LinearLayout.LayoutParams(40,40));
    View nextButton=new View(new LinearLayout.LayoutParams(40,40));
    View closeButton=new View(new LinearLayout.LayoutParams(40,40));
    View titleView=new View(null);
    Background barBg=new Background();Colors colors=new Colors();
    void invalidateOutline(){}void invalidate(){}void bindTexts(){}void onSeed(Object m,Integer v){}void refreshColors(boolean a){}
    int getWidth(){return width;}
'''+apply+'\n'+fit+'\n'+plate+r'''
    void resize(int totalDp){width=dp(totalDp);'''+('fitWidth(width);' if adaptive else 'applyStyle(false);')+r'''}
    static void check(boolean yes,String msg){if(!yes)throw new AssertionError(msg);}
    void checkLayout(int width){
        resize(width);
        FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)texts.params;
        int budget=this.width-p.leftMargin-p.rightMargin;
        check(budget>=dp(80),"unreadable title at "+width+"dp; remaining "+(budget/density)+"dp");
        int buttonSpace=dp(6)+dp(4);
        for(View v:new View[]{playButton,prevButton,nextButton,closeButton})
            if(v.visibility==VISIBLE)buttonSpace+=((LinearLayout.LayoutParams)v.params).width;
        check(p.rightMargin>=buttonSpace-1,"text overlaps controls");
        check(playButton.visibility==VISIBLE&&closeButton.visibility==VISIBLE,"essential play/close inaccessible");
    }
    public static void main(String[] args){
        for(float d:new float[]{1f,1.25f,2.625f,3.5f})for(boolean compact:new boolean[]{false,true}){
            density=d;PlayerStyle.compact=compact;PlayerStyle.coverMode=0;PlayerStyle.previous=true;PlayerStyle.next=true;PlayerStyle.close=true;
            PlayerBarWidthProbe bar=new PlayerBarWidthProbe();bar.applyStyle(false);
            bar.plateInvalidator=()->bar.plateNotifications++;
            bar.setJoinedTopPanel(true);
            check(bar.background==null&&!bar.clipToOutline,"joined bar still paints/clips its own plate");
            bar.colors.primaryContainer=0xff1a3344;bar.applyStyle(false);
            check(bar.background==null&&bar.getTopPanelColor()==0xff1a3344&&bar.plateNotifications>0,"palette/style refresh lost join");
            bar.setJoinedTopPanel(false);
            check(bar.background==bar.barBg&&bar.clipToOutline,"standalone appearance not restored");
            bar.checkLayout(420);check(bar.cover.visibility==VISIBLE&&bar.prevButton.visibility==VISIBLE&&bar.nextButton.visibility==VISIBLE,"wide window changed choices");
            bar.checkLayout(320);bar.checkLayout(280);bar.checkLayout(240);
            bar.checkLayout(420);check(bar.cover.visibility==VISIBLE&&bar.prevButton.visibility==VISIBLE&&bar.nextButton.visibility==VISIBLE,"wide window did not restore choices");
            PlayerStyle.coverMode=2;PlayerStyle.previous=false;PlayerStyle.next=false;PlayerStyle.close=false;
            bar.applyStyle(false);bar.resize(420);
            check(bar.cover.visibility==GONE&&bar.prevButton.visibility==GONE&&bar.nextButton.visibility==GONE&&bar.closeButton.visibility==GONE,"disabled choices resurrected");
        }
    }
}
'''
    p=tmp_path/'PlayerBarWidthProbe.java';p.write_text(code,encoding='utf-8')
    subprocess.run(['javac','-encoding','UTF-8','-d',str(tmp_path),str(p)],check=True)
    subprocess.run(['java','-cp',str(tmp_path),'PlayerBarWidthProbe'],check=True)
