import java.util.ArrayList;

class MotionEvent {
    static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3;
    final int action; final float x,y;
    MotionEvent(int action,float x,float y){this.action=action;this.x=x;this.y=y;}
    int getAction(){return action;} int getActionMasked(){return action;}
    float getX(){return x;} float getY(){return y;}
}
class AndroidUtilities {
    static final ArrayList<Runnable> tasks=new ArrayList<>();
    static void runOnUIThread(Runnable task,int delay){tasks.add(task);}
    static int dp(float v){return Math.round(v);}
}
class CubicBezierInterpolator {
    static final CubicBezierInterpolator DEFAULT=new CubicBezierInterpolator(), EASE_OUT_QUINT=DEFAULT;
    float getInterpolation(float f){return f;}
}
class AnimatedFloat {
    float current; boolean forced; int calls;
    float set(float value,boolean force){calls++;forced=force;if(force)current=value;return current;}
    float set(float value){return set(value,false);}
}
class View {
    static final int VISIBLE=0,GONE=8;
    static final String ALPHA="alpha",SCALE_X="sx",SCALE_Y="sy",TRANSLATION_Y="ty";
    float alpha; int invalidations; Object tag;
    int getVisibility(){return GONE;} int getMeasuredWidth(){return 300;}
    void requestDisallowInterceptTouchEvent(boolean disallow){}
    void invalidate(){invalidations++;}
    Object getTag(){return tag;}void setTag(Object tag){this.tag=tag;}
    void setTranslationX(float x){} void setPivotX(float x){}
}
class FrameLayout extends View {
    final View parent=new View();
    View getParent(){return parent;}
    public boolean onTouchEvent(MotionEvent e){return false;}
}
class Animator {}
class AnimatorListenerAdapter {public void onAnimationEnd(Animator a){}}
class ObjectAnimator {
    View view;String property;float value;
    static ObjectAnimator ofFloat(View view,String property,float value){ObjectAnimator a=new ObjectAnimator();a.view=view;a.property=property;a.value=value;return a;}
    void apply(){if(property.equals(View.ALPHA))view.alpha=value;}
}
class AnimatorSet extends Animator {
    ObjectAnimator[] children;AnimatorListenerAdapter listener;
    void playTogether(ObjectAnimator... items){children=items;}
    void setDuration(int millis){}void setInterpolator(Object value){}
    void addListener(AnimatorListenerAdapter listener){this.listener=listener;}
    void start(){for(ObjectAnimator child:children)child.apply();}
    void cancel(){if(listener!=null)listener.onAnimationEnd(this);}
}
class Utilities {static float clamp(float v,float max,float min){return Math.max(min,Math.min(max,v));}}
class C {static final long TIME_UNSET=-1;}
class Timeline {float getLeftProgress(){return 0;}float getRightProgress(){return 1;}}
class WebPreview {boolean isControllable(){return false;}boolean isYouTube(){return false;}boolean hasYoutubeStoryboards(){return false;}}
class Preview extends View {
    boolean ready;int scrubs;
    boolean isReady(){return ready;}
    void setProgress(Object message,float progress,int width){scrubs++;}
    void setProgressForYouTube(WebPreview ignored,float progress,int width){throw new AssertionError("unexpected web preview");}
}
class VideoPlayerSeekBar {
    float progress,transitionProgress,animatedThumbX,dragRestoreProgress,animateThumbProgress=1f;
    int width=300,height=48,thumbWidth=24,thumbX,draggingThumbX,thumbDX,fromThumbX,loopBackWasThumbX;
    boolean pressed,pressedDelayed;
    final AnimatedFloat animateThumbLoopBackProgress=new AnimatedFloat();
    SeekBarDelegate delegate;
    // PRODUCTION_SEEK
    float firstLoopBackDraw(){
        // PRODUCTION_LOOPBACK_GATE
        return loopBack;
    }
}
public class VideoSeekCancellationTest {
    static int dp(float value){return AndroidUtilities.dp(value);}
    final VideoPlayerSeekBar videoPlayerSeekbar=new VideoPlayerSeekBar();
    final View videoPlayerSeekbarView=new View(),videoTimelineViewContainer=new View();
    final Timeline videoTimelineView=new Timeline();
    final VideoPlayerControlFrameLayout videoPlayerControlFrameLayout=new VideoPlayerControlFrameLayout();
    final Preview videoPreviewFrame=new Preview();
    AnimatorSet videoPreviewFrameAnimation;
    boolean needShowOnReady,inPreview;
    final Object videoPlayer=new Object(),currentMessageObject=new Object();
    final WebPreview photoViewerWebView=null;
    int seeks,lastSeek;float seekToProgressPending;
    long getVideoDuration(){return 10000;}
    void seekVideoOrWebTo(int position){seeks++;lastSeek=position;}
    class VideoPlayerControlFrameLayout extends FrameLayout {
        float progress=1f;
        // PRODUCTION_TOUCH
    }
    // PRODUCTION_PREVIEW
    Runnable readyCallback=/* PRODUCTION_READY */;
    VideoSeekCancellationTest() {
        // PRODUCTION_DELEGATE
        videoPlayerSeekbar.delegate=seekBarDelegate;
        videoPlayerSeekbar.setProgress(.25f,false);
    }
    static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);}
    boolean touch(int action,float x){return videoPlayerControlFrameLayout.onTouchEvent(new MotionEvent(action,x+2,24));}
    void drag(boolean ready){
        videoPreviewFrame.ready=ready;
        check(touch(MotionEvent.ACTION_DOWN,81),"down not consumed");
        check(touch(MotionEvent.ACTION_MOVE,220),"move not consumed");
        check(videoPlayerSeekbar.isDragging()&&videoPreviewFrame.scrubs==1,"preview drag inactive");
        check(ready?(videoPreviewFrame.getTag()!=null&&videoPreviewFrame.alpha==1):needShowOnReady,"initial preview state wrong");
    }
    void cancelled(float expected){
        check(!needShowOnReady&&videoPreviewFrame.getTag()==null&&videoPreviewFrame.alpha==0,"cancel left preview visible or requested");
        check(!videoPlayerSeekbar.isDragging()&&!videoPlayerSeekbar.pressedDelayed,"cancel left active or delayed drag");
        check(seeks==0,"cancel unexpectedly sought playback");
        check(Math.abs(videoPlayerSeekbar.getProgress()-expected)<.005f,"cancel committed scrub thumb "+videoPlayerSeekbar.getProgress()+" expected "+expected);
        videoPreviewFrame.ready=true;readyCallback.run();
        check(videoPreviewFrame.getTag()==null&&videoPreviewFrame.alpha==0,"late ready revived a cancelled preview");
    }
    void beginLoopBack(boolean shared){
        videoPlayerSeekbar.setProgress(1f,false);
        if(shared) check(videoPlayerSeekbar.onTouch(MotionEvent.ACTION_DOWN,81,24),"shared down not consumed");
        else check(touch(MotionEvent.ACTION_DOWN,81),"down not consumed");
        videoPlayerSeekbar.setProgress(0f,false);
        check(videoPlayerSeekbar.animateThumbLoopBackProgress.current==1f
            &&videoPlayerSeekbar.animateThumbLoopBackProgress.forced
            &&videoPlayerSeekbar.loopBackWasThumbX>0,"test did not seed stale loop-back at speculative thumb");
        check(videoPlayerSeekbar.firstLoopBackDraw()==0f,"pressed loop-back visible");
    }
    void run(String test){
        switch(test){
            case "ready-cancel": drag(true);check(touch(MotionEvent.ACTION_CANCEL,220),"cancel not consumed");cancelled(.25f);break;
            case "pending-cancel": drag(false);touch(MotionEvent.ACTION_CANCEL,220);cancelled(.25f);break;
            case "hidden-cancel": drag(false);videoPlayerControlFrameLayout.progress=.4f;check(touch(MotionEvent.ACTION_CANCEL,220),"cancel ignored while controls hide");cancelled(.25f);break;
            case "hidden-move": drag(true);videoPlayerControlFrameLayout.progress=.4f;check(touch(MotionEvent.ACTION_MOVE,250),"active drag ignored while controls hide");cancelled(.25f);break;
            case "hidden-up": drag(true);videoPlayerControlFrameLayout.progress=.4f;check(touch(MotionEvent.ACTION_UP,220),"active drag lost while controls hide");cancelled(.25f);break;
            case "hidden-down": videoPlayerControlFrameLayout.progress=.4f;check(!touch(MotionEvent.ACTION_DOWN,81),"hidden control accepted new drag");cancelled(.25f);break;
            case "latest-progress": drag(true);videoPlayerSeekbar.setProgress(.5f,false);videoPlayerSeekbar.width=440;touch(MotionEvent.ACTION_CANCEL,220);cancelled(.5f);break;
            case "rapid-second-cancel":
                drag(true);touch(MotionEvent.ACTION_UP,220);check(seeks==1,"first deliberate seek missing");
                float committed=videoPlayerSeekbar.getProgress();seeks=0;videoPreviewFrame.scrubs=0;
                check(touch(MotionEvent.ACTION_DOWN,videoPlayerSeekbar.getThumbX()),"second down not consumed");
                touch(MotionEvent.ACTION_MOVE,150);touch(MotionEvent.ACTION_CANCEL,150);cancelled(committed);break;
            case "ready-up":case "pending-up":
                drag(test.equals("ready-up"));touch(MotionEvent.ACTION_UP,220);
                check(seeks==1&&lastSeek>7000&&lastSeek<8000&&!videoPlayerSeekbar.isDragging(),"ordinary UP no longer commits seek");
                check(!needShowOnReady&&videoPreviewFrame.getTag()==null&&videoPreviewFrame.alpha==0,"ordinary UP left preview");
                videoPreviewFrame.ready=true;readyCallback.run();check(videoPreviewFrame.getTag()==null,"late ready revived completed drag");break;
            case "loopback-cancel":
                beginLoopBack(false);int calls=videoPlayerSeekbar.animateThumbLoopBackProgress.calls;
                videoPlayerSeekbar.width=440;touch(MotionEvent.ACTION_CANCEL,81);cancelled(0f);
                check(videoPlayerSeekbar.animateThumbLoopBackProgress.calls==calls+1
                    &&videoPlayerSeekbar.animateThumbLoopBackProgress.forced
                    &&videoPlayerSeekbar.animateThumbLoopBackProgress.current==0f
                    &&videoPlayerSeekbar.loopBackWasThumbX==videoPlayerSeekbar.thumbX,
                    "cancel left a speculative loop-back ghost");
                check(videoPlayerSeekbar.firstLoopBackDraw()==0f,"cancel ghost still rendered on first non-wavy frame");
                break;
            case "loopback-up":
                beginLoopBack(false);touch(MotionEvent.ACTION_UP,81);
                check(seeks==1&&videoPlayerSeekbar.firstLoopBackDraw()>0f,"ordinary UP loop-back semantics changed");break;
            case "shared-loopback-cancel":
                beginLoopBack(true);videoPlayerSeekbar.onTouch(MotionEvent.ACTION_CANCEL,81,24);
                check(seeks==0&&videoPlayerSeekbar.firstLoopBackDraw()>0f,"raw shared loop-back semantics changed");break;
            case "shared-cancel":
                // The ordinary viewer's explicit cancellation path must not alter
                // raw shared seekbar callers that still use legacy ACTION_CANCEL.
                videoPlayerSeekbar.onTouch(MotionEvent.ACTION_DOWN,81,24);
                videoPlayerSeekbar.onTouch(MotionEvent.ACTION_MOVE,220,24);
                videoPlayerSeekbar.onTouch(MotionEvent.ACTION_CANCEL,220,24);
                check(seeks==0&&!videoPlayerSeekbar.isDragging()&&videoPlayerSeekbar.pressedDelayed,"shared legacy cancellation changed");
                check(videoPlayerSeekbar.getProgress()>.7f,"shared legacy thumb policy changed");break;
            default:throw new AssertionError(test);
        }
    }
    public static void main(String[] args){new VideoSeekCancellationTest().run(args[0]);}
}
