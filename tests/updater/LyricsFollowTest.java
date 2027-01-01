import java.util.*;
import java.util.regex.*;

class LyricsHost { protected void onDetachedFromWindow() {} }

public class LyricsFollowTest extends LyricsHost {
    static class TextUtils { static boolean isEmpty(String s) { return s == null || s.isEmpty(); } }
    static class SystemClock { static long now=100; static long elapsedRealtime(){return now;} }
    static class MaterialMotion { static boolean motion; static boolean enabled(){return motion;} }
    static class DisplayMetrics { int densityDpi=160; }
    static class LinearSmoothScroller {
        LinearSmoothScroller(Object context) {}
        int target;
        void setTargetPosition(int value){target=value;}
        public int calculateDtToFit(int a,int b,int c,int d,int e){return 0;}
        protected float calculateSpeedPerPixel(DisplayMetrics metrics){return 0;}
        protected int calculateTimeForDeceleration(int dx){return dx;}
    }
    static class MediaController {
        static final MediaController controller = new MediaController();
        static MediaController getInstance(){return controller;}
        boolean paused;
        boolean isMessagePaused(){return paused;}
    }
    static class View { int redraws; void invalidate(){redraws++;} void setVisibility(int v){} }
    static class LineView extends View { void setRole(int n,boolean animate){} }
    static class RecyclerView extends View {
        static final int SCROLL_STATE_IDLE=0, SCROLL_STATE_DRAGGING=1, SCROLL_STATE_SETTLING=2;
        int getHeight(){return 512;}
        final LineView activeLine = new LineView(), otherLine = new LineView();
        int getChildCount(){return 2;}
        View getChildAt(int i){return i == 0 ? otherLine : activeLine;}
        int getChildAdapterPosition(View child){return child == activeLine ? 1 : 0;}
        void stopScroll(){}
    }
    static final int VISIBLE=0,GONE=8,STATE_LYRICS=0;
    final RecyclerView list = new RecyclerView();
    final View empty = new View();
    final LyricsFollowTest layoutManager=this, adapter=this;
    final List<Runnable> pending=new ArrayList<>();
    int top=-1, smooth, seeks, checks;
    Object getContext(){return this;}
    void postDelayed(Runnable r,long delay){pending.add(r);}
    void removeCallbacks(Runnable r){pending.removeIf(item->item==r);}
    void notifyDataSetChanged(){}
    void updateBlur(){}
    void applyPadding(){}
    int roleFor(int position){return 0;}
    View findViewByPosition(int i){return i == 1 ? list.activeLine : list.otherLine;}
    int getItemCount(){return lyrics.lines.size();}
    void scrollToPositionWithOffset(int index,int offset){top=index;seeks++;}
    void startSmoothScroll(LinearSmoothScroller scroller){smooth++;top=scroller.target;seeks++;}
    // LYRICS
    // METHODS
    void check(boolean value,String label){if(!value)throw new AssertionError(label);checks++;}
    void drag(){onScrollStateChanged(list,1);}
    void idle(){onScrollStateChanged(list,0);}
    void exercise(){
        Lyrics song=Lyrics.parse("[00:00]a\n[00:01]b\n[00:02]c\n[00:03]d",Lyrics.SOURCE_FILE);
        setLyrics(song,1000);
        check(top==1,"first visible lyric");
        MaterialMotion.motion=true;
        MediaController.controller.paused=true;
        setPosition(1300);
        check(list.activeLine.redraws==1 && list.otherLine.redraws==0,"only active lyric redraws between lines");
        MediaController.controller.paused=false;
        MaterialMotion.motion=false;
        setPosition(2400);
        check(top==2 && smooth==0,"animation disabled");
        MaterialMotion.motion=true;
        setPosition(3100);
        check(top==3 && smooth==1,"smooth playback");
        drag();
        onScrollStateChanged(list,2);
        SystemClock.now+=5000;
        setPosition(100);
        check(top==3 && pending.isEmpty(),"interrupted long fling");
        idle();idle();
        check(pending.size()==1,"duplicate resume");
        Runnable stale=pending.get(0);
        drag();
        stale.run();
        check(pending.isEmpty() && top==3,"interrupted second drag");
        idle();pending.remove(0).run();
        check(top==0 && smooth==2,"resume on active lyric");
        drag();idle();
        setLyrics(song,2400);
        int previous=seeks;
        stale.run();
        check(pending.isEmpty() && top==2 && seeks==previous,"old track resumed");
        setLyrics(Lyrics.parse("one\ntwo",Lyrics.SOURCE_FILE),2400);
        check(top==0,"plain text kept old position");
        drag();idle();
        check(pending.isEmpty(),"plain text followed playback");
        setLyrics(song,0);drag();idle();
        onDetachedFromWindow();
        stale.run();
        check(pending.isEmpty() && !userDragging && userScrollAt==0,"detached follow");
        System.out.println(checks+" lyric scroll checks passed");
    }
    public static void main(String[] args){new LyricsFollowTest().exercise();}
}
