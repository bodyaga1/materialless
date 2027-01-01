import java.util.ArrayList;
import java.util.List;

class RectF {
    float left,top,right,bottom;
    RectF(){}
    RectF(float l,float t,float r,float b){set(l,t,r,b);}
    void set(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}
    void set(RectF r){set(r.left,r.top,r.right,r.bottom);}
    float width(){return right-left;}
    float height(){return bottom-top;}
    boolean contains(float x,float y){return left<right&&top<bottom&&x>=left&&x<right&&y>=top&&y<bottom;}
    @Override public String toString(){return "["+left+","+top+","+right+","+bottom+"]";}
}
class MotionEvent {
    static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3;
    final int action;final float x,y;
    MotionEvent(int action,float x,float y){this.action=action;this.x=x;this.y=y;}
    int getActionMasked(){return action;}float getX(){return x;}float getY(){return y;}
}
class ViewGroup {
    final int width=800,height=800;
    ViewGroup getParent(){return this;}
    float getX(){return 0;}float getY(){return 0;}
    int getWidth(){return width;}int getHeight(){return height;}
    void invalidate(){}
}
class Build {static class VERSION {static int SDK_INT=36;}}
class AndroidUtilities {
    static int statusBarHeight=24;
    static int dp(float v){return (int)Math.ceil(v);}
}
public class CropAreaLockedCornersTest extends ViewGroup {
    // PRODUCTION_FIELDS
    final List<String> order=new ArrayList<>();
    GridType lastGrid;
    boolean statusShown;
    // The test exercises actual geometry and callbacks, not system-bar or grid animations.
    void setGridType(GridType type,boolean animated){lastGrid=type;}
    void updateStatusShow(boolean show){statusShown=show;}
    // PRODUCTION_METHODS
    CropAreaLockedCornersTest(){
        sidePadding=16;minWidth=32;topPadding=12;bottomPadding=64;
        setListener(new AreaViewListener(){
            public void onAreaChangeBegan(){check(statusShown&&lastGrid==GridType.MAJOR,"begin UI state");order.add("begin");}
            public void onAreaChange(){order.add("change");}
            public void onAreaChangeEnded(){check(!statusShown,"end UI state");order.add("end");}
        });
    }
    static void check(boolean yes,String label){if(!yes)throw new AssertionError(label);}
    static void near(float v,float expected,String label){check(Math.abs(v-expected)<.001f,label+" actual="+v+" expected="+expected);}
    RectF rect(){RectF r=new RectF();getCropRect(r);return r;}
    void expectRect(RectF expected,String label){
        RectF r=rect();near(r.left,expected.left,label+" left "+r);near(r.top,expected.top,label+" top "+r);
        near(r.right,expected.right,label+" right "+r);near(r.bottom,expected.bottom,label+" bottom "+r);
    }
    void event(int action,int x,int y){check(onTouchEvent(new MotionEvent(action,x,y)),"gesture rejected "+action);}
    void drag(int x,int y,int dx,int dy){
        event(MotionEvent.ACTION_DOWN,x,y);event(MotionEvent.ACTION_MOVE,x+dx,y+dy);event(MotionEvent.ACTION_UP,x+dx,y+dy);
        check(order.equals(List.of("begin","change","end")),"callback order "+order);
        check(!isDragging,"dragging not reset");
    }
    static boolean left(String corner){return corner.equals("tl")||corner.equals("bl");}
    static boolean top(String corner){return corner.equals("tl")||corner.equals("tr");}
    RectF anchor(RectF initial,String corner,float width,float height){
        float x=left(corner)?initial.right:initial.left,y=top(corner)?initial.bottom:initial.top;
        return new RectF(left(corner)?x-width:x,top(corner)?y-height:y,left(corner)?x:x+width,top(corner)?y:y+height);
    }
    void locked(String mode,String corner,String motion){
        float ratio=switch(mode){case "wide"->2f;case "tall"->.5f;case "fractionwide"->16f/9f;case "fractiontall"->9f/16f;default->1f;};
        float width=switch(mode){case "wide"->240f;case "tall"->120f;case "fractionwide"->256f;case "fractiontall"->144f;default->180f;};
        RectF initial=new RectF(200,200,200+width,200+width/ratio);
        setLockedAspectRatio(ratio);setActualRect(initial);
        boolean l=left(corner),t=top(corner);
        int sx=l?-1:1,sy=t?-1:1;
        int x=(int)(l?initial.left:initial.right),y=(int)(t?initial.top:initial.bottom);
        int dx=0,dy=0;
        float expectedWidth=width;
        switch(motion){
            case "still":break;
            case "horizontal":dx=sx*20;expectedWidth=width+20;break;
            case "vertical":dy=sy*20;expectedWidth=width+20*ratio;break;
            case "inward":dx=-sx*20;expectedWidth=width-20;break;
            case "diagonal":dx=-sx*7;dy=sy*23;expectedWidth=width+23*ratio;break;
            case "boundary":case "verticalbound":
                if(motion.equals("boundary"))dx=sx*1000;else dy=sy*1000;
                // The selected corner's opposite remains fixed. Allowed size is bounded by
                // the horizontal AND vertical distance to the viewport from that anchor.
                float horizontal=l?initial.right-16:784-initial.left;
                float vertical=t?initial.bottom-52:720-initial.top;
                expectedWidth=Math.min(horizontal,vertical*ratio);break;
            case "minimum":case "verticalmin":
                if(motion.equals("minimum"))dx=-sx*1000;else dy=-sy*1000;
                expectedWidth=Math.max(32f,32f*ratio);break;
            default:throw new AssertionError(motion);
        }
        drag(x,y,dx,dy);
        expectRect(anchor(initial,corner,expectedWidth,expectedWidth/ratio),mode+" "+corner+" "+motion);
        RectF r=rect();near(getAspectRatio(),ratio,"locked aspect ratio");
        near(l?r.right:r.left,l?initial.right:initial.left,"horizontal opposing anchor");
        near(t?r.bottom:r.top,t?initial.bottom:initial.top,"vertical opposing anchor");
        check(r.left>=15.999f&&r.top>=51.999f&&r.right<=784.001f&&r.bottom<=720.001f,"crop outside allowed viewport "+r);
        check(r.width()>=31.999f&&r.height()>=31.999f,"crop below minimum "+r);
    }
    void freeform(String corner){
        RectF initial=new RectF(200,200,440,320);setLockedAspectRatio(0);setActualRect(initial);
        boolean l=left(corner),t=top(corner);
        drag((int)(l?initial.left:initial.right),(int)(t?initial.top:initial.bottom),13,7);
        expectRect(new RectF(l?213:200,t?207:200,l?440:453,t?320:327),"unlocked corner");
    }
    void edge(String name){
        RectF initial=new RectF(200,200,440,320);setLockedAspectRatio(2f);setActualRect(initial);
        switch(name){
            case "top":drag(320,200,0,-20);expectRect(new RectF(200,180,480,320),"legacy locked top edge");break;
            case "left":drag(200,260,-20,0);expectRect(new RectF(180,200,440,330),"legacy locked left edge");break;
            case "right":drag(440,260,20,0);expectRect(new RectF(200,200,460,330),"legacy locked right edge");break;
            case "bottom":drag(320,320,0,20);expectRect(new RectF(200,200,480,340),"legacy locked bottom edge");break;
            default:throw new AssertionError(name);
        }
    }
    void run(String name){
        String[] parts=name.split("-");
        if(parts[0].equals("locked")){locked(parts[1],parts[2],parts[3]);return;}
        if(parts[0].equals("freeform")){freeform(parts[1]);return;}
        if(parts[0].equals("edge")){edge(parts[1]);return;}
        switch(name){
            case "cancel-reentry":
                setLockedAspectRatio(2f);setActualRect(new RectF(200,200,440,320));
                event(MotionEvent.ACTION_DOWN,200,200);event(MotionEvent.ACTION_MOVE,180,200);
                event(MotionEvent.ACTION_CANCEL,180,200);RectF r=rect();
                check(!onTouchEvent(new MotionEvent(MotionEvent.ACTION_MOVE,160,200)),"stale cancelled gesture consumed");
                expectRect(r,"cancel stale");event(MotionEvent.ACTION_DOWN,(int)r.right,(int)r.bottom);
                event(MotionEvent.ACTION_MOVE,(int)r.right+20,(int)r.bottom);event(MotionEvent.ACTION_UP,(int)r.right+20,(int)r.bottom);
                check(order.equals(List.of("begin","change","end","begin","change","end")),"cancel/reentry callbacks "+order);break;
            case "bounded-reverse-terminal-reentry": {
                float ratio=16f/9f;RectF initial=new RectF(200,200,456,344);
                setLockedAspectRatio(ratio);setActualRect(initial);
                event(MotionEvent.ACTION_DOWN,200,200);
                event(MotionEvent.ACTION_MOVE,-800,200);
                expectRect(anchor(initial,"tl",440,440/ratio),"first boundary");
                event(MotionEvent.ACTION_MOVE,-900,200);
                expectRect(anchor(initial,"tl",440,440/ratio),"repeated boundary");
                event(MotionEvent.ACTION_MOVE,-890,200);
                expectRect(anchor(initial,"tl",430,430/ratio),"reverse moves immediately from boundary");
                RectF lastMove=rect();
                event(MotionEvent.ACTION_UP,-600,230);
                expectRect(lastMove,"terminal coordinates do not change legacy geometry");
                check(previousX==-890&&previousY==200,"terminal changed legacy movement origin");
                check(!onTouchEvent(new MotionEvent(MotionEvent.ACTION_MOVE,-500,300)),"stale terminal move consumed");
                int x=(int)lastMove.left,y=(int)lastMove.top;
                event(MotionEvent.ACTION_DOWN,x,y);
                check(previousX==x&&previousY==y,"fresh DOWN did not reset origin");
                event(MotionEvent.ACTION_MOVE,x+8,y);event(MotionEvent.ACTION_UP,x+80,y+50);
                expectRect(anchor(initial,"tl",422,422/ratio),"fresh gesture delta independent of old terminal");
                check(order.equals(List.of("begin","change","change","change","end","begin","change","end")),"sequential callback order "+order);
                break;
            }
            case "nonfreeform":
                setLockedAspectRatio(1f);setActualRect(new RectF(200,200,380,380));setFreeform(false);
                check(!onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN,200,200)),"nonfreeform handle consumed");
                check(order.isEmpty(),"nonfreeform callback");
                expectRect(new RectF(200,200,380,380),"nonfreeform unchanged");break;
            case "fallback-infeasible":
                setLockedAspectRatio(1f);setActualRect(new RectF(20,100,36,116));
                drag(20,100,0,0);
                expectRect(new RectF(20,100,52,132),"legacy fallback when anchored minimum is infeasible");break;
            case "nonhit":
                setLockedAspectRatio(2f);setActualRect(new RectF(200,200,440,320));
                check(!onTouchEvent(new MotionEvent(MotionEvent.ACTION_DOWN,320,260)),"nonhandle down consumed");
                check(order.isEmpty(),"nonhandle callback");expectRect(new RectF(200,200,440,320),"nonhandle geometry");break;
            default:throw new AssertionError(name);
        }
    }
    public static void main(String[] args){new CropAreaLockedCornersTest().run(args[0]);}
}
