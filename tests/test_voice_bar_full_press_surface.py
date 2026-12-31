"""The actual mini-player row press must cover the visible rounded plate, not just its controls."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
SRC = (ROOT / 'org/telegram/ui/Components/FragmentContextView.java').read_text()
HEADER = (ROOT / 'app/exteraless/appearance/ChatHeaderUiHelper.java').read_text()


def test_dialog_voice_press_geometry_and_existing_click_routes(tmp_path):
    layout = java_block(SRC, 'private void updateStyleLayout()')
    measure = java_block(SRC, 'protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec)', after='private void updateStyle(@Style int style, boolean force)')
    controls = java_block(SRC, 'protected void onLayout(boolean changed, int left, int top, int right, int bottom)')
    draw = java_block(SRC, 'protected void dispatchDraw(@NonNull Canvas canvas)', after='private final Paint progressPaint')
    assert 'frameLayout.addView(selector, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT))' in SRC
    # The stock row selector already responds to the actual parent's pressed state; its clipping and focus remain intact.
    style = java_block(SRC, 'private void updateStyle(@Style int style, boolean force)')
    assert 'selector.setBackground(Theme.getSelectorDrawable(false))' in style
    row_click = java_block(SRC, 'setOnClickListener(v ->', after='groupCallMessagesContainer = new FrameLayout(getContext())')
    assert 'messageObject.isMusic() || messageObject.isVoice()' in row_click
    assert 'app.exteraless.player.Md3Player.create(activity, resourcesProvider).show()' in row_click
    assert 'MediaController.getInstance().playMessage' in java_block(SRC, 'playButton.setOnClickListener(v ->')
    assert 'playbackSpeedButton.setOnClickListener(' in SRC and 'closeButton.setOnClickListener(' in SRC
    assert draw.index('canvas.clipPath(voicePlateClip)') < draw.index('super.dispatchDraw(canvas)')
    assert 'canvas.restoreToCount(voiceSave)' in draw
    if not shutil.which('java') or not shutil.which('javac'):
        pytest.skip('JDK required')
    # Execute the production layout and measure methods. MATCH_PARENT must use the exact
    # row's dp2 height rather than independently rounding a requested 48dp (or clipping 36dp).
    methods = '\n'.join((layout, measure, controls, java_block(HEADER, 'public static int getTopPanelRowHeightDp()'), java_block(SRC, 'public int getStyleHeight()')))
    methods = methods.replace('app.exteraless.appearance.ChatHeaderUiHelper.getTopPanelRowHeightDp()', 'getTopPanelRowHeightDp()').replace('app.exteraless.player.PlayerBarView.HEIGHT_DP', '58')
    code = '''class VoicePressParent {
        int height; protected void onMeasure(int w,int h){height=h;}
        protected void onLayout(boolean changed,int l,int t,int r,int b){}
    }
    class VoicePressProbe extends VoicePressParent {
        static float density=1f;
        static int dp(float d){return (int)Math.ceil(density*d);}
        static class AndroidUtilities {static int dp2(float d){return (int)Math.floor(density*d);}}
        static class Gravity {static final int LEFT=3,TOP=48,CENTER_VERTICAL=16;}
        static class TypedValue {static final int COMPLEX_UNIT_DIP=2;}
        static class MeasureSpec {static final int EXACTLY=1;static int makeMeasureSpec(int size,int mode){return size;}}
        static class LayoutParams {int width,height,gravity,leftMargin,rightMargin;LayoutParams(int w,int h,int g){width=w;height=h;gravity=g;}}
        static class LayoutHelper {static final int MATCH_PARENT=-1;static LayoutParams createFrame(int w,int h,int g){return new LayoutParams(w<0?w:dp(w),h<0?h:dp(h),g);}}
        static class View {LayoutParams lp=new LayoutParams(0,0,0);float y;void setLayoutParams(LayoutParams p){lp=p;}Object getLayoutParams(){return lp;}void setTranslationY(float y){this.y=y;}}
        static class TextView extends View {float fontSize;void setTextSize(int unit,float size){fontSize=size;}}
        static class Title extends View {TextView text=new TextView();TextView getTextView(){return text;}TextView getNextTextView(){return null;}}
        View frameLayout=new View(),playButton=new View(),playbackSpeedButton=new View(),silentButton=new View(),closeButton=new View();
        Title titleTextView=new Title();
        boolean chatVoicePill,md3Music,isSideMenued;
        static final int STYLE_AUDIO_PLAYER=1,STYLE_INACTIVE_GROUP_CALL=2,STYLE_OTHER=3;
        int currentStyle=STYLE_AUDIO_PLAYER;
        boolean hasChatVoicePill(){return chatVoicePill;}
        void updateAudioSurfaceBackground(){}
        int getMeasuredHeight(){return height;}
        '''+methods+'''
        static void check(boolean b){if(!b)throw new AssertionError();}
        void run(boolean pill,int style,boolean music){
            chatVoicePill=pill;currentStyle=style;md3Music=music;
            updateStyleLayout();onMeasure(dp(360),0);onLayout(true,0,0,dp(360),height);
            check(frameLayout.lp.gravity==(Gravity.TOP|Gravity.LEFT));
            int frameHeight=frameLayout.lp.height<0?height:frameLayout.lp.height;
            if(pill){
                check(height==AndroidUtilities.dp2(48));
                check(frameLayout.lp.height==LayoutHelper.MATCH_PARENT&&frameHeight==height);
                // Every y in the actual pill body is inside the stateful selector; the old 36dp strip missed both edges.
                for(int y=dp(1);y<height-dp(1);y++)check(y<frameHeight);
                float offset=(height-dp(36))/2f;
                check(playButton.y==offset&&playbackSpeedButton.y==offset&&closeButton.y==offset&&silentButton.y==offset);
                check(titleTextView.y==offset);
            }else{
                check(frameHeight==dp(getStyleHeight()));
                check(playButton.y==0&&playbackSpeedButton.y==0&&closeButton.y==0&&silentButton.y==0);
            }
        }
        public static void main(String[] args){
            VoicePressProbe v=new VoicePressProbe();
            for(float d:new float[]{.75f,1f,1.125f,1.3f,1.5f,2f,2.625f,3.75f,4f}){
                density=d; v.run(true,STYLE_AUDIO_PLAYER,false);v.run(false,STYLE_AUDIO_PLAYER,false);v.run(false,STYLE_AUDIO_PLAYER,true);v.run(false,STYLE_INACTIVE_GROUP_CALL,false);v.run(false,STYLE_OTHER,false);
            }
        }
    }'''
    path=tmp_path/'VoicePressProbe.java';path.write_text(code)
    subprocess.run(['javac', str(path)],check=True,timeout=30)
    subprocess.run(['java', '-cp', str(tmp_path), 'VoicePressProbe'],check=True,timeout=30)
