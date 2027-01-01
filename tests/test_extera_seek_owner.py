"""A touch drag may only seek the track whose progress it started on."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

PLAYER = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/com/exteragram/messenger/player'

@pytest.fixture(scope='module')
def compiled(tmp_path_factory):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    out = tmp_path_factory.mktemp('extera-seek-owner')
    wavy = (PLAYER / 'ui/WavySeekBar.java').read_text(encoding='utf-8')
    sheet = (PLAYER / 'MusicPlayerSheet.java').read_text(encoding='utf-8')
    methods = '\n'.join(java_block(wavy, sig) for sig in (
        'public interface Delegate', 'public boolean onTouchEvent(',
        'private void finishDrag(', 'void cancelDrag()',
        'public void setLoading(', 'private float progressAt(',
        'public float getProgress()', 'protected void onDetachedFromWindow()',
        'public boolean performAccessibilityAction(',
        'public void onInitializeAccessibilityNodeInfo(',
    ))
    bind = java_block(sheet, 'private void bindMessage(') + '\n' + java_block(sheet, 'private void checkIfMusicDownloaded(')
    delegate = java_block(sheet, 'new WavySeekBar.Delegate() {')
    java = out / 'SeekOwnerProbe.java'
    java.write_text(r'''
class SeekOwnerProbe {
 static void check(boolean yes,String why){if(!yes)throw new AssertionError(why);}
 static class MotionEvent {
  static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3;
  int action; float x; MotionEvent(int a,float p){action=a;x=2+100*p;}
  int getActionMasked(){return action;} float getX(){return x;} float getY(){return 48;}
 }
 static class Bundle {}
 static class SeekBar {}
 static class AccessibilityEvent {static final int TYPE_VIEW_SELECTED=4;}
 static class AccessibilityNodeInfo {
  static final int ACTION_SCROLL_FORWARD=4096,ACTION_SCROLL_BACKWARD=8192;
  static class RangeInfo {static final int RANGE_TYPE_PERCENT=1;static RangeInfo obtain(int t,float a,float b,float p){return new RangeInfo();}}
  static class AccessibilityAction {static final AccessibilityAction ACTION_SCROLL_FORWARD=new AccessibilityAction(),ACTION_SCROLL_BACKWARD=new AccessibilityAction();}
  void setClassName(String s){} void setRangeInfo(RangeInfo v){} void setText(CharSequence s){} void addAction(AccessibilityAction a){}
 }
 static class Parent {boolean blocked;void requestDisallowInterceptTouchEvent(boolean b){blocked=b;}}
 static class View {
  static final int INVISIBLE=4,VISIBLE=0;boolean enabled=true;Parent parent=new Parent();
  boolean isEnabled(){return enabled;} Parent getParent(){return parent;}
  boolean onTouchEvent(MotionEvent e){return false;} protected void onDetachedFromWindow(){}
  boolean performAccessibilityAction(int a,Bundle b){return false;}
  void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i){}
  void invalidate(){} void sendAccessibilityEvent(int e){}
 }
 static class Spring {void cancel(){}}
 static class Material3Tokens {static void animate(Spring s,float a,float b){}}
 static class Utilities {static float clamp01(float p){return Math.max(0,Math.min(p,1));}}
 static float dpf2(float v){return v;}
 static class WavySeekBar extends View {
  static final float TOUCH_HALF_HEIGHT_DP=24,ACCESSIBILITY_STEP=.05f;
  Delegate delegate; boolean loading,dragging,externalDragging,movedWhileDragging;
  float dragProgress,progress,bubble,downX,handleWidth,amplitude,loadingProgress; int touchSlop=8;long lastFrameTime;
  Spring bubbleSpring=new Spring(),handleSpring=new Spring(),amplitudeSpring=new Spring();
  float getCenterY(){return 48;} float getLineStart(){return 2;} float getLineEnd(){return 102;}
  float targetHandleWidth(){return 4;} float targetAmplitude(){return 3;}
  void cancelJump(){} void animateDragState(){} void setPlaying(boolean p,float s,boolean a){}
  boolean isDragging(){return dragging;} void setProgress(float p){progress=p;} void setProgress(float p,boolean a){progress=p;}
  // WAVY_METHODS
 }
 static class MessageObject {
  int eventId,currentAccount=1; float audioProgress;int audioProgressSec;boolean music=true,local=true;
  MessageObject(float p){audioProgress=p;audioProgressSec=(int)(p*100);}
  boolean isMusic(){return music;} int getId(){return 1;} long getDialogId(){return 1;}
  String getFileName(){return "track";} Object getDocument(){return this;}
  String getMusicTitle(){return "song";} String getMusicAuthor(){return "artist";} int getDuration(){return 100;}
 }
 static class MediaController {
  static final MediaController instance=new MediaController();static MediaController getInstance(){return instance;}
  MessageObject current,target;float fraction;int seeks;
  MessageObject getPlayingMessageObject(){return current;} boolean isMessagePaused(){return false;} float getPlaybackSpeed(boolean b){return 1;}
  void seekToProgress(MessageObject m,float p){target=m;fraction=p;seeks++;m.audioProgress=p;}
 }
 static class File {boolean local;File(boolean l){local=l;}boolean exists(){return local;}}
 static class PlayerActions {static boolean isNoForwards(int a,MessageObject m){return false;}static File getLocalFile(MessageObject m){return new File(m.local);}}
 static class PlayerCovers {static void preloadNeighbors(int a){} static Object getPlayingAudioInfo(MessageObject m){return null;}}
 static class SharedConfig {static boolean streamMedia=false;}
 static class DialogObject {static boolean isEncryptedDialog(long d){return false;}}
 static class FileLoader {static String getAttachFileName(Object d){return "track";}}
 static class DownloadController {static DownloadController getInstance(int a){return new DownloadController();}void addLoadingFileObserver(String f,Object a){}void removeLoadingFileObserver(Object a){}}
 static class ImageLoader {static ImageLoader getInstance(){return new ImageLoader();}Float getFileProgress(String n){return 0f;}}
 static class CastSync {static boolean isActive(){return false;}}
 static class AndroidUtilities {static String formatShortDuration(int t){return Integer.toString(t);}}
 static class LocaleController {static String formatPluralString(String k,int t){return Integer.toString(t);}}
 static class R {static class string {static final int AccDescrPlayerDuration=1;}}
 static String formatString(int key,Object... values){return "duration";}
 static class Widget {
  void setVisibility(int v){}void setLoading(boolean l){}void setPlayEnabled(boolean p){}void setPlaying(boolean p,boolean a){}
  void setCover(MessageObject m,boolean a,int d){}void setText(String s,boolean a){}void updateCells(){}void setCasting(boolean b,boolean a){}void onSeek(){}
 }
 static class Sheet {
  final WavySeekBar seekBar=new WavySeekBar();final int currentAccount=1;static final int MODE_LYRICS=1;
  int rewindingState,pendingDirection,lastTime,lastDuration,mode;boolean noforwards,currentAudioFinishedLoading,dismissed;String currentFile;
  MessageObject lastMessageObject; Widget moreButton=new Widget(),controlsView=new Widget(),coverView=new Widget(),titleView=new Widget(),artistView=new Widget(),queueView=new Widget(),moreIcon=new Widget(),lyricsView=new Widget();
  void updateProgress(MessageObject m){if(!seekBar.isDragging())seekBar.setProgress(m.audioProgress);}
  void onRewindHold(int a,boolean b){}void updateRhythm(){}void setImmersive(boolean b,boolean a){}void updateCoverColors(boolean a){}void loadLyrics(boolean b){}void updateProfileState(boolean b){}void updateHeader(){}
  boolean isDismissed(){return dismissed;}void dismiss(){dismissed=true;}
  Sheet(){seekBar.delegate=/* DELEGATE */;}
  // SHEET_METHODS
 }
 static void event(Sheet s,int action,float p){s.seekBar.onTouchEvent(new MotionEvent(action,p));}
 static void down(Sheet s){event(s,MotionEvent.ACTION_DOWN,.25f);event(s,MotionEvent.ACTION_MOVE,.75f);check(s.seekBar.dragging,"fixture not dragging");}
 static void up(Sheet s){event(s,MotionEvent.ACTION_UP,.75f);}
 static void scroll(Sheet s){s.seekBar.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD,null);}
 static void checkSeek(MediaController m,MessageObject track,int count,float progress){check(m.seeks==count,"unexpected seek count: "+m.seeks);check(m.target==track,"wrong track sought");check(Math.abs(m.fraction-progress)<.0001f,"wrong fraction: "+m.fraction);}
 public static void main(String[] args){
  MediaController m=MediaController.instance;MessageObject a=new MessageObject(.1f),b=new MessageObject(.2f);m.current=a;Sheet s=new Sheet();s.bindMessage(false,false);
  switch(args[0]){
   case "rebind":down(s);m.current=b;s.bindMessage(false,true);up(s);check(m.seeks==0,"stale A drag sought new B");check(!s.seekBar.dragging&&!s.seekBar.parent.blocked,"rebind left drag/intercept active");down(s);up(s);checkSeek(m,b,1,.75f);break;
   case "before-rebind":down(s);m.current=b;up(s);check(m.seeks==0,"release before notification sought B");s.bindMessage(false,true);scroll(s);checkSeek(m,b,1,.25f);break;
   case "same-track":down(s);s.bindMessage(false,true);check(s.seekBar.dragging,"same track rebind canceled drag");up(s);checkSeek(m,a,1,.75f);down(s);up(s);checkSeek(m,a,2,.75f);break;
   case "detach":down(s);s.seekBar.onDetachedFromWindow();up(s);check(m.seeks==0,"detach committed drag");check(!s.seekBar.dragging&&!s.seekBar.parent.blocked,"detach retained intercept");break;
   case "loading":down(s);s.seekBar.setLoading(true,.3f);up(s);check(m.seeks==0,"loading committed drag");check(!s.seekBar.dragging&&!s.seekBar.parent.blocked,"loading retained intercept");s.seekBar.setLoading(false,0);down(s);up(s);checkSeek(m,a,1,.75f);break;
   case "stale-cancel":down(s);m.current=b;event(s,MotionEvent.ACTION_CANCEL,.75f);check(m.seeks==0,"canceled A drag sought B");break;
   case "same-track-cancel":down(s);event(s,MotionEvent.ACTION_CANCEL,.75f);checkSeek(m,a,1,.75f);check(!s.seekBar.dragging&&!s.seekBar.parent.blocked,"same-track cancel retained intercept");break;
   case "accessibility":scroll(s);checkSeek(m,a,1,.15f);down(s);scroll(s);check(m.seeks==1,"accessibility committed active touch drag");up(s);checkSeek(m,a,2,.75f);scroll(s);checkSeek(m,a,3,.8f);break;
   case "stale-accessibility":m.current=b;scroll(s);check(m.seeks==0,"stale view accessibility sought B");s.bindMessage(false,true);scroll(s);checkSeek(m,b,1,.25f);break;
   case "dismissed":down(s);s.dismissed=true;up(s);check(m.seeks==0,"dismissed sheet sought track");break;
   default:throw new AssertionError();
  }
 }
}
'''.replace('// WAVY_METHODS', methods).replace('// SHEET_METHODS', bind).replace('/* DELEGATE */', delegate), encoding='utf-8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(out), str(java)], check=True)
    return out

@pytest.mark.parametrize('scenario', ['rebind', 'before-rebind', 'same-track', 'detach', 'loading', 'stale-cancel', 'same-track-cancel', 'accessibility', 'stale-accessibility', 'dismissed'])
def test_seek_track_ownership(compiled, scenario):
    subprocess.run(['java', '-cp', str(compiled), 'SeekOwnerProbe', scenario], check=True)
