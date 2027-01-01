import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.List;

final class AndroidUtilities {
    static float density;
    static int statusBarHeight;
    // EXTRACT_DP
}
class BubbleActivity extends android.app.Activity {} // instanceof check only
@interface Keep {} // compile-only substitute for AndroidX shrinker metadata

public final class CropAreaLockedCornersNativeTest extends Instrumentation {
    int checks,cases,quantized,repeat;
    void check(boolean yes,String message){if(!yes)throw new AssertionError(message);checks++;}
    void near(float v,float expected,String message){check(Math.abs(v-expected)<.01f,message+" actual="+v+" expected="+expected);}
    int dp(float v){return AndroidUtilities.dp(v);}
    final class Scenario {
        final FrameLayout root;
        final CropAreaView area;
        final ArrayList<String> order=new ArrayList<>();
        final String label;
        long downTime;
        Scenario(int dpi,boolean video,String label){
            this.label=label+" dpi="+dpi+" video="+video;
            Configuration configuration=new Configuration(getTargetContext().getResources().getConfiguration());
            configuration.densityDpi=dpi;
            Context c=getTargetContext().createConfigurationContext(configuration);
            AndroidUtilities.density=c.getResources().getDisplayMetrics().density;
            near(AndroidUtilities.density,dpi/160f,this.label+" native configured density");
            AndroidUtilities.statusBarHeight=dp(24);
            root=new FrameLayout(c);area=new CropAreaView(c);area.setIsVideo(video);
            area.setTopPadding(dp(12));area.setBottomPadding(dp(64));
            root.addView(area,new FrameLayout.LayoutParams(-1,-1));
            root.measure(View.MeasureSpec.makeMeasureSpec(dp(800),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(dp(800),View.MeasureSpec.EXACTLY));
            root.layout(0,0,dp(800),dp(800));
            check(area.getWidth()==dp(800)&&area.getHeight()==dp(800)&&root.getX()==0&&root.getY()==0&&area.getX()==0&&area.getY()==0,this.label+" native local viewport");
            area.setListener(new CropAreaView.AreaViewListener(){
                public void onAreaChangeBegan(){check(area.isDragging(),Scenario.this.label+" begin state");order.add("begin");}
                public void onAreaChange(){check(area.isDragging(),Scenario.this.label+" move state");order.add("change");}
                public void onAreaChangeEnded(){check(!area.isDragging(),Scenario.this.label+" end state");order.add("end");}
            });
        }
        RectF init(float ratio,float width){RectF r=new RectF(dp(200),dp(200),dp(200)+width,dp(200)+width/ratio);area.setLockedAspectRatio(ratio);area.setActualRect(r);return r;}
        RectF rect(){RectF r=new RectF();area.getCropRect(r);return r;}
        void expect(RectF expected,String tag){RectF actual=rect();near(actual.left,expected.left,label+" "+tag+" left");near(actual.top,expected.top,label+" "+tag+" top");near(actual.right,expected.right,label+" "+tag+" right");near(actual.bottom,expected.bottom,label+" "+tag+" bottom");}
        boolean event(int action,float x,float y,boolean direct){
            long now=SystemClock.uptimeMillis();if(action==MotionEvent.ACTION_DOWN)downTime=now;
            MotionEvent.PointerProperties pp=new MotionEvent.PointerProperties();pp.id=0;pp.toolType=MotionEvent.TOOL_TYPE_FINGER;
            MotionEvent.PointerCoords pc=new MotionEvent.PointerCoords();pc.x=x;pc.y=y;pc.pressure=1;pc.size=1;
            MotionEvent event=MotionEvent.obtain(downTime,now,action,1,new MotionEvent.PointerProperties[]{pp},new MotionEvent.PointerCoords[]{pc},0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
            try{return direct?area.onTouchEvent(event):root.dispatchTouchEvent(event);}finally{event.recycle();}
        }
        void one(int action,float x,float y){check(event(action,x,y,false),label+" native gesture rejected action="+action+" x="+x+" y="+y);}
        void gesture(float x,float y,float endX,float endY){one(MotionEvent.ACTION_DOWN,x,y);one(MotionEvent.ACTION_MOVE,endX,endY);one(MotionEvent.ACTION_UP,endX,endY);check(order.equals(List.of("begin","change","end"))&&!area.isDragging(),label+" callback order "+order);}
        void dispose(){root.removeAllViews();}
    }
    boolean left(int c){return c==0||c==2;} boolean top(int c){return c==0||c==1;}
    RectF expected(RectF initial,int corner,float width,float ratio){float x=left(corner)?initial.right:initial.left,y=top(corner)?initial.bottom:initial.top,h=width/ratio;
        return new RectF(left(corner)?x-width:x,top(corner)?y-h:y,left(corner)?x:x+width,top(corner)?y:y+h);}
    void geometry(Scenario s,RectF initial,int corner,float ratio,float width,float minimum,String tag){
        s.expect(expected(initial,corner,width,ratio),tag);RectF r=s.rect();near(s.area.getAspectRatio(),ratio,s.label+" ratio");
        near(left(corner)?r.right:r.left,left(corner)?initial.right:initial.left,s.label+" opposing X");
        near(top(corner)?r.bottom:r.top,top(corner)?initial.bottom:initial.top,s.label+" opposing Y");
        check(r.left>=dp(16)-.01f&&r.top>=dp(52)-.01f&&r.right<=dp(784)+.01f&&r.bottom<=dp(720)+.01f,s.label+" viewport "+r);
        check(r.width()>=minimum-.01f&&r.height()>=minimum-.01f,s.label+" minimum "+r);
    }
    final float[] ratios={2f,.5f,1f,16f/9f,9f/16f};
    final int[] widths={240,120,180,256,144};
    void locked(int dpi,boolean video,int shape,int corner,String motion){
        Scenario s=new Scenario(dpi,video,"locked-"+shape+"-"+corner+"-"+motion);cases++;
        try{
            float ratio=ratios[shape],width=dp(widths[shape]),minimum=dp(video?64:32);
            RectF initial=s.init(ratio,width);boolean l=left(corner),t=top(corner);int sx=l?-1:1,sy=t?-1:1;
            float x=(int)(l?initial.left:initial.right)+.25f,y=(int)(t?initial.top:initial.bottom)+.25f,endX=x,endY=y,wanted=width;
            float maxWidth=Math.min(l?initial.right-dp(16):dp(784)-initial.left,(t?initial.bottom-dp(52):dp(720)-initial.top)*ratio);
            float minWidth=Math.max(minimum,minimum*ratio);
            switch(motion){
                case "still":break;
                case "subpixel":endX=x+.49f;endY=y+.49f;check((int)endX==(int)x&&(int)endY==(int)y,s.label+" nonzero fractional movement shares integer cell");quantized++;break;
                case "quantized":x=(int)x+(sx>0?.90f:.10f);endX=x+sx*.2f;check((int)endX-(int)x==sx,s.label+" subpixel motion crosses one native int cell");wanted=width+1;quantized++;break;
                case "horizontal":endX=x+sx*dp(20);wanted=width+dp(20);break;
                case "vertical":endY=y+sy*dp(20);wanted=width+dp(20)*ratio;break;
                case "inward":endX=x-sx*dp(20);wanted=width-dp(20);break;
                case "diagonal":endX=x-sx*dp(7);endY=y+sy*dp(23);wanted=width+dp(23)*ratio;break;
                case "tie":endX=x-sx*dp(20);endY=y+sy*dp(20);wanted=width+dp(20)*ratio;break;
                case "boundary":endX=x+sx*dp(1000);wanted=maxWidth;break;
                case "verticalbound":endY=y+sy*dp(1000);wanted=maxWidth;break;
                case "minimum":endX=x-sx*dp(1000);wanted=minWidth;break;
                case "verticalmin":endY=y-sy*dp(1000);wanted=minWidth;break;
                default:throw new AssertionError(motion);
            }
            wanted=Math.max(minWidth,Math.min(maxWidth,wanted));
            if(motion.equals("boundary")){
                s.one(MotionEvent.ACTION_DOWN,x,y);s.one(MotionEvent.ACTION_MOVE,endX,endY);geometry(s,initial,corner,ratio,maxWidth,minimum,"first clamp");
                // Move back by exactly 20dp from the pointer beyond the edge. Must shrink immediately, then re-clamp.
                s.one(MotionEvent.ACTION_MOVE,endX-sx*dp(20),endY);geometry(s,initial,corner,ratio,Math.max(minWidth,maxWidth-dp(20)),minimum,"reverse after clamp");
                s.one(MotionEvent.ACTION_MOVE,endX,endY);geometry(s,initial,corner,ratio,maxWidth,minimum,"repeat clamp");
                s.one(MotionEvent.ACTION_UP,endX,endY);check(s.order.equals(List.of("begin","change","change","change","end"))&&!s.area.isDragging(),s.label+" repeated callbacks");repeat++;
            }else{s.gesture(x,y,endX,endY);}
            geometry(s,initial,corner,ratio,wanted,minimum,"final");
        }finally{s.dispose();}
    }
    void contrast(int dpi){
        for(int corner=0;corner<4;corner++){
            Scenario s=new Scenario(dpi,false,"unlocked-"+corner);cases++;try{
                RectF r=new RectF(dp(200),dp(200),dp(440),dp(320));s.area.setLockedAspectRatio(0);s.area.setActualRect(r);
                boolean l=left(corner),t=top(corner);float x=l?r.left:r.right,y=t?r.top:r.bottom;
                s.gesture(x,y,x+dp(13),y+dp(7));s.expect(new RectF(l?dp(213):dp(200),t?dp(207):dp(200),l?dp(440):dp(453),t?dp(320):dp(327)),"legacy unlocked");
            }finally{s.dispose();}
        }
        for(int edge=0;edge<4;edge++){
            Scenario s=new Scenario(dpi,false,"side-"+edge);cases++;try{s.init(2,dp(240));
                switch(edge){
                    case 0:s.gesture(dp(320),dp(200),dp(320),dp(180));s.expect(new RectF(dp(200),dp(180),dp(480),dp(320)),"legacy locked top");break;
                    case 1:s.gesture(dp(200),dp(260),dp(180),dp(260));s.expect(new RectF(dp(180),dp(200),dp(440),dp(330)),"legacy locked left");break;
                    case 2:s.gesture(dp(440),dp(260),dp(460),dp(260));s.expect(new RectF(dp(200),dp(200),dp(460),dp(330)),"legacy locked right");break;
                    default:s.gesture(dp(320),dp(320),dp(320),dp(340));s.expect(new RectF(dp(200),dp(200),dp(480),dp(340)),"legacy locked bottom");break;
                }
            }finally{s.dispose();}
        }
        Scenario s=new Scenario(dpi,false,"cancel and reentry");cases++;try{
            RectF orig=s.init(2,dp(240));s.one(MotionEvent.ACTION_DOWN,orig.left,orig.top);s.one(MotionEvent.ACTION_MOVE,orig.left-dp(20),orig.top);s.one(MotionEvent.ACTION_CANCEL,orig.left-dp(20),orig.top);RectF r=s.rect();
            check(!s.event(MotionEvent.ACTION_MOVE,r.left-dp(20),r.top,true),"stale native MOVE rejected after CANCEL");s.expect(r,"cancel stale");
            s.one(MotionEvent.ACTION_DOWN,r.right,r.bottom);s.one(MotionEvent.ACTION_MOVE,r.right+dp(20),r.bottom);s.one(MotionEvent.ACTION_UP,r.right+dp(20),r.bottom);
            check(s.order.equals(List.of("begin","change","end","begin","change","end"))&&!s.area.isDragging(),"cancel/reentry callback order");
            geometry(s,r,3,2,r.width()+dp(20),dp(32),"fresh reentry");
        }finally{s.dispose();}
        s=new Scenario(dpi,false,"nonhit and non-freeform");cases++;try{
            RectF r=s.init(2,dp(240));check(!s.event(MotionEvent.ACTION_DOWN,r.centerX(),r.centerY(),false)&&s.order.isEmpty()&&!s.area.isDragging(),"center nonhandle not consumed");s.expect(r,"nonhit unchanged");
            s.area.setFreeform(false);check(!s.event(MotionEvent.ACTION_DOWN,r.left,r.top,false)&&s.order.isEmpty()&&!s.area.isDragging(),"non-freeform handle not consumed");s.expect(r,"non-freeform unchanged");
        }finally{s.dispose();}
        s=new Scenario(dpi,false,"infeasible legacy fallback");cases++;try{
            s.area.setLockedAspectRatio(1);s.area.setActualRect(new RectF(dp(20),dp(100),dp(36),dp(116)));
            s.gesture(dp(20),dp(100),dp(20),dp(100));s.expect(new RectF(dp(20),dp(100),dp(52),dp(132)),"legacy infeasible fallback, not claimed fixed");
        }finally{s.dispose();}
    }
    void run(){String[] motions={"still","subpixel","quantized","horizontal","vertical","inward","diagonal","tie","boundary","verticalbound","minimum","verticalmin"};
        for(int dpi:new int[]{160,320}){for(boolean video:new boolean[]{false,true})for(int shape=0;shape<ratios.length;shape++)for(int corner=0;corner<4;corner++)for(String motion:motions)locked(dpi,video,shape,corner,motion);contrast(dpi);}
        check(cases==982&&quantized==160&&repeat==80,"complete native matrix "+cases+"/"+quantized+"/"+repeat);
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle result=new Bundle();Throwable[] failure={null};runOnMainSync(()->{try{run();}catch(Throwable e){failure[0]=e;}});
        result.putString("stream",failure[0]==null?checks+" Android crop area locked corners checks passed; cases="+cases+" quantized="+quantized+" repeated clamp="+repeat:android.util.Log.getStackTraceString(failure[0]));finish(failure[0]==null?-1:0,result);
    }
}
