import static app.materialless.expressivetest.AndroidUtilities.dp;
import android.content.Context;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import androidx.core.math.MathUtils;
import java.util.ArrayList;

class BackGestures {
    static class NaConfig {
        static final NaConfig INSTANCE=new NaConfig();
        int style; boolean fade;
        NaConfig getBackAnimationStyle(){return this;}
        NaConfig getSpringAnimationCrossfade(){return this;}
        int Int(){return style;} boolean Bool(){return fade;}
        void setConfigInt(int value){style=value;}
    }
    static class AppUtils {static int getSwipeVelocity(){return 1400;}}
    static class MenuDrawable {static int TYPE_DEFAULT;MenuDrawable(int type){} void setRoundCap(){}}
    MenuDrawable menuDrawable;
    void setWillNotDraw(boolean value){}
    final View containerView;
    int startedTrackingY=500;
    float springRouteYRatio;
    boolean newBackTransitions(){return false;}
    // ROUTE_STATE
    // HORIZONTAL_VISUALS
    BackGestures(Context c){
        containerView=new View(c);
        int spec=View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.EXACTLY);
        containerView.measure(spec,spec);
    }
    void select(int which){
        // SELECT_STYLE
    }
    boolean returnToCurrent(MotionEvent ev,float x,float velX,float velY){
        // RELEASE
        return backAnimation;
    }
    float shift(float y){
        MotionEvent ev=MotionEvent.obtain(0,1,MotionEvent.ACTION_MOVE,650,y,0);
        // SHIFT
        ev.recycle();
        return springRouteYRatio;
    }
    VelocityTracker velocityTracker;
    float progress,startProgress;
    boolean isOpen,tracking,startedEdgeSwipe,tapClosePending;
    float target;
    void animateProgress(float t,boolean fast,float velocity){target=t;}
    void recycleVelocityTracker(){}
    // DRAWER
    void endDrawer(int action){
        // END_DRAWER
    }
    final ArrayList<String> failures=new ArrayList<>();
    int checks;
    void check(boolean ok,String label){checks++;if(!ok)failures.add(label);}
    int run(){
        NaConfig.INSTANCE.fade=true;
        for(int style:new int[]{0,1,2,1,3,0}){
            MessagesController.animated=false;
            select(style);
            check(!MessagesController.animated,"changing style enabled global motion");
            captureNavigationStyle();
            check(!routeMotionEnabled&&!useSpringAnimation&&!useActionBarCrossfade,"global motion off");
            MessagesController.animated=true;
            // BEGIN_GESTURE
            check(useSpringAnimation==(style==1),"stale spring after selecting "+style);
            check(useActionBarCrossfade==(style==1),"stale crossfade after selecting "+style);
            check(!useActionBarCrossfade||menuDrawable!=null,"missing menu drawable");
            NaConfig.INSTANCE.style=2;
            check(useSpringAnimation==(style==1),"route changed mid-gesture");
        }
        NaConfig.INSTANCE.style=1;
        BuiltInFeatures.animated=false;
        captureNavigationStyle();check(!useSpringAnimation,"material motion off");
        BuiltInFeatures.enabled=false;
        captureNavigationStyle();check(useSpringAnimation,"classic style follows global motion");
        BuiltInFeatures.enabled=BuiltInFeatures.animated=true;
        LiteMode.saver=true;captureNavigationStyle();check(!useSpringAnimation,"power saver");LiteMode.saver=false;
        check(shift(500)==0,"horizontal swipe drift");
        check(shift(400)==-.2f&&shift(600)==.2f,"vertical follow direction");
        check(shift(-100)==-1&&shift(1200)==1,"vertical limits");
        // The real Android View matrix must match the clipping rect through the
        // live drag and the release/cancel spring, with nonzero layout insets.
        containerView.layout(20,40,1020,1040);
        containerView.setPivotX(500f);
        containerView.setPivotY(500f);
        RectF bounds = new RectF();
        for(float p:new float[]{0f,.12f,.35f,.7f,1f,.7f,.35f,.12f,0f}){
            float scale=1f-.15f*p, shift=60f*p;
            containerView.setScaleX(scale);containerView.setScaleY(scale);
            containerView.setTranslationX(1000f*p);containerView.setTranslationY(shift);
            getSwipeBackBounds(containerView,bounds);
            check(Math.abs(bounds.left-(20+1000*p+500*(1-scale)))<.03f,"scaled seam "+p);
            check(Math.abs(bounds.top-(40+shift+500*(1-scale)))<.03f,"scaled top "+p);
            check(Math.abs(bounds.width()-1000*scale)<.03f&&Math.abs(bounds.height()-1000*scale)<.03f,"scaled extents "+p);
            check(swipeBackEdgeOpacity(p)==(p==0f||p==1f?0f:1f),"inset opacity "+p);
        }
        check(Math.abs(swipeBackEdgeOpacity(.03f)-.25f)<.001f&&Math.abs(swipeBackEdgeOpacity(.97f)-.25f)<.001f,"inset fade endpoints");
        for(int action:new int[]{MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL}){
            MotionEvent ev=MotionEvent.obtain(1,2,action,800,500,0);
            boolean cancelled=action==MotionEvent.ACTION_CANCEL;
            check(returnToCurrent(ev,800,1800,0)==cancelled,"long swipe cancel="+cancelled);
            check(returnToCurrent(ev,50,100,80),"short swipe");
            check(returnToCurrent(ev,50,1900,100)==cancelled,"fast swipe cancel="+cancelled);
            ev.recycle();
            for(boolean open:new boolean[]{true,false}){
                tracking=true;isOpen=open;startProgress=open?1f:0f;progress=open?.1f:.9f;
                endDrawer(action);
                check(target==(open==cancelled?1f:0f)&&!tracking,"drawer open="+open+" cancelled="+cancelled);
            }
        }
        if(!failures.isEmpty())throw new AssertionError(failures.toString());
        return checks;
    }
}
