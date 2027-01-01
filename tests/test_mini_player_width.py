"""Run actual mini-player sizing/binding methods with lightweight layout-param doubles."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless/player'


@pytest.mark.skipif(not shutil.which('javac') or not shutil.which('java'), reason='JDK required')
def test_title_and_essential_controls_fit_small_window(tmp_path):
    source=(JAVA/'PlayerMiniView.java').read_text(encoding='utf-8')
    apply=java_block(source,'public void applyStyle(boolean animated)')
    adaptive='private void fitWidth(int width)' in source
    fit=java_block(source,'private void fitWidth(int width)') if adaptive else ''
    if adaptive:
        measure=java_block(source,'protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec)')
        assert 'fitWidth(' in measure and measure.index('fitWidth(')<measure.index('super.onMeasure(')
    harness='''
public class MiniPlayerWidthProbe {
    static final int VISIBLE=0,GONE=8,HEIGHT_DP=64,COMPACT_HEIGHT_DP=52;
    static float density=1f;
    static int dp(float v){return (int)Math.ceil(v*density);}
    static class FrameLayout {static class LayoutParams{int height;}}
    static class LinearLayout {
        static class LayoutParams {
            int width,height,leftMargin,rightMargin;
            LayoutParams(int w,int h,int l,int r){width=dp(w);height=dp(h);leftMargin=dp(l);rightMargin=dp(r);}
        }
    }
    static class View {
        Object params;
        int visibility=VISIBLE,width,padL,padR;
        View(Object p){params=p;}
        Object getLayoutParams(){return params;}
        void setLayoutParams(Object p){params=p;}
        void setVisibility(int v){visibility=v;}
        int getVisibility(){return visibility;}
        int getWidth(){return width;}
        void setPadding(int l,int t,int r,int b){padL=l;padR=r;}
        int getPaddingLeft(){return padL;}
        int getPaddingRight(){return padR;}
        void invalidateOutline(){}
        void invalidate(){}
        void setRadius(int r){}
        void setTextSize(int unit,int size){}
        void setRingVisible(boolean v){}
        void setListener(int seed,java.util.function.BiConsumer<Object,Integer> listener){}
    }
    static class TypedValue {static final int COMPLEX_UNIT_DIP=1;}
    static class Background {void setCornerRadius(float r){}}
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
    boolean bottomOnly,dockTop;
    float dockProgress,cardRadius;
    int heightDp=HEIGHT_DP,coverRadius,progressStyle,seed;
    View card=new View(new FrameLayout.LayoutParams());
    View cover=new View(new LinearLayout.LayoutParams(44,44,0,0));
    View texts=new View(new LinearLayout.LayoutParams(0,0,12,4));
    View playButton=new View(new LinearLayout.LayoutParams(48,48,0,0));
    View prevButton=new View(new LinearLayout.LayoutParams(44,48,0,0));
    View nextButton=new View(new LinearLayout.LayoutParams(44,48,0,0));
    View closeButton=new View(new LinearLayout.LayoutParams(44,48,0,0));
    View titleView=new View(null);
    Background cardBg=new Background();
    void bindTexts(){} void onSeed(Object m,Integer v){} void refreshColors(boolean a){} void notifyOffset(){}
''' + apply + '\n' + fit + '''
    void resize(int totalDp){
        card.width=dp(totalDp)-2*dp(12);
        '''+('fitWidth(card.width);' if adaptive else 'applyStyle(false);')+'''
    }
    int titleBudget(){
        LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)texts.params;
        int space=card.width-card.padL-card.padR-p.leftMargin-p.rightMargin;
        for(View v:new View[]{cover,playButton,prevButton,nextButton,closeButton})
            if(v.visibility==VISIBLE) space-=((LinearLayout.LayoutParams)v.params).width;
        return space;
    }
    static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);}
    void checkLayout(int width){
        resize(width);
        check(titleBudget()>=dp(80),"unreadable title at "+width+"dp; remaining "+(titleBudget()/density)+"dp");
        check(playButton.visibility==VISIBLE&&closeButton.visibility==VISIBLE,"essential play/close inaccessible");
    }
    public static void main(String[] args){
        for(float d:new float[]{1f,1.25f,2.625f,3.5f})for(boolean compact:new boolean[]{false,true}){
            density=d;PlayerStyle.compact=compact;
            PlayerStyle.coverMode=0;PlayerStyle.previous=true;PlayerStyle.next=true;PlayerStyle.close=true;
            MiniPlayerWidthProbe p=new MiniPlayerWidthProbe();p.applyStyle(false);
            p.checkLayout(420);
            check(p.cover.visibility==VISIBLE&&p.prevButton.visibility==VISIBLE&&p.nextButton.visibility==VISIBLE,"wide window changed user choices");
            p.checkLayout(320);p.checkLayout(280);p.checkLayout(240);
            p.checkLayout(420);
            check(p.cover.visibility==VISIBLE&&p.prevButton.visibility==VISIBLE&&p.nextButton.visibility==VISIBLE,"preferences not restored on widen");
            PlayerStyle.coverMode=2;PlayerStyle.previous=false;PlayerStyle.next=false;PlayerStyle.close=false;
            p.applyStyle(false); p.resize(420);
            check(p.cover.visibility==GONE&&p.prevButton.visibility==GONE&&p.nextButton.visibility==GONE&&p.closeButton.visibility==GONE,"disabled preferences resurrected");
        }
    }
}
'''
    p=tmp_path/'MiniPlayerWidthProbe.java';p.write_text(harness,encoding='utf-8')
    subprocess.run(['javac','-encoding','UTF-8','-d',str(tmp_path),str(p)],check=True)
    subprocess.run(['java','-cp',str(tmp_path),'MiniPlayerWidthProbe'],check=True)
