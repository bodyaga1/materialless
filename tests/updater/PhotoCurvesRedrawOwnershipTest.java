import java.util.ArrayList;
import java.util.Arrays;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

@interface SuppressLint {String[] value();}
class Context {}
class RectOld {float x,y,width,height;}
class AndroidUtilities {static int dp(float v){return (int)Math.ceil(v);}}
class MotionEvent {
    static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3,ACTION_POINTER_DOWN=5,ACTION_POINTER_UP=6;
    final int action;final float x,y;
    MotionEvent(int action,float x,float y){this.action=action;this.x=x;this.y=y;}
    int getActionMasked(){return action;}int getPointerCount(){return 1;}float getX(){return x;}float getY(){return y;}
}
class Paint {
    static final int ANTI_ALIAS_FLAG=1;
    enum Style {STROKE}
    int color;
    Paint(int flags){}
    void setColor(int value){color=value;}
    void setStrokeWidth(float value){}
    void setStyle(Style value){}
}
class TextPaint extends Paint {
    TextPaint(int flags){super(flags);}
    void setTextSize(float value){}
    float measureText(String value){return value.length();}
}
class Path {
    final ArrayList<Float> points=new ArrayList<>();
    void reset(){points.clear();}
    void moveTo(float x,float y){lineTo(x,y);}
    void lineTo(float x,float y){points.add(x);points.add(y);}
}
class Canvas {
    final ArrayList<float[]> lines=new ArrayList<>();
    final ArrayList<String> labels=new ArrayList<>();
    ArrayList<Float> path;
    int pathColor;
    void drawLine(float x,float y,float x2,float y2,Paint p){lines.add(new float[]{x,y,x2,y2});}
    void drawText(String value,float x,float y,TextPaint paint){labels.add(value);}
    void drawPath(Path p,Paint paint){path=new ArrayList<>(p.points);pathColor=paint.color;}
}
class View {
    static final int VISIBLE=0,INVISIBLE=4;
    int visibility=VISIBLE,invalidates,draws;
    boolean dirty;
    Object tag;
    View(Context c){}
    void setWillNotDraw(boolean value){}
    void invalidate(){invalidates++;dirty=true;}
    void setVisibility(int value){if(visibility!=value){visibility=value;invalidate();}}
    Object getTag(){return tag;}
    protected void onDraw(Canvas canvas){}
    public boolean onTouchEvent(MotionEvent event){return false;}
    Canvas frame(){
        if(visibility!=VISIBLE||!dirty)return null;
        dirty=false;draws++;Canvas canvas=new Canvas();onDraw(canvas);return canvas;
    }
}
class Radio extends View {
    boolean checked;
    Radio(){super(new Context());}
    void setChecked(boolean value,boolean animated){checked=value;}
}
class PhotoFilterView extends View {
    // PRODUCTION_MODEL
    final CurvesToolValue curvesToolValue;
    final PhotoFilterCurvesControl curvesControl;
    final View blurControl=new View(new Context()),blurLayout=new View(new Context()),curveLayout=new View(new Context()),recyclerListView=new View(new Context());
    final Radio[] curveRadioButton={new Radio(),new Radio(),new Radio(),new Radio()};
    int selectedTool,blurType;
    PhotoFilterView(CurvesToolValue model){
        super(new Context());curvesToolValue=model;
        curvesControl=new PhotoFilterCurvesControl(new Context(),curvesToolValue);
        curvesControl.setVisibility(INVISIBLE);
    }
    void updateSelectedBlurType(){}
    // PRODUCTION_SWITCH_MODE
    void selectChannel(View v){
        // PRODUCTION_CHANNEL_CLICK
    }
}
public class PhotoCurvesRedrawOwnershipTest {
    final PhotoFilterView filter;
    final PhotoFilterCurvesControl control;
    final PhotoFilterView.CurvesToolValue model;
    PhotoCurvesRedrawOwnershipTest(boolean saved){
        model=new PhotoFilterView.CurvesToolValue();
        if(saved)model.luminanceCurve.midtonesLevel=73;
        filter=new PhotoFilterView(model);control=filter.curvesControl;
        control.setActualArea(20,20,500,400);
        filter.selectedTool=2;filter.switchMode();
    }
    static void check(boolean yes,String label){if(!yes)throw new AssertionError(label);}
    static void near(float v,float expected,String label){check(Math.abs(v-expected)<.0001f,label+" actual="+v+" expected="+expected);}
    Canvas draw(){Canvas c=control.frame();check(c!=null,"required draw not scheduled");check(c.path!=null&&c.path.size()>10&&c.lines.size()==5&&c.labels.size()==5,"actual draw output incomplete");return c;}
    void drainForOwnershipProbe(){draw();control.dirty=false;} // Isolate setter ownership even on the self-invalidating baseline.
    void channel(int i){View button=new View(new Context());button.tag=i;filter.selectChannel(button);}
    void touch(int action,float x,float y){check(control.onTouchEvent(new MotionEvent(action,x,y)),"touch rejected");}
    void gesture(){touch(MotionEvent.ACTION_DOWN,270,200);touch(MotionEvent.ACTION_MOVE,270,120);touch(MotionEvent.ACTION_UP,270,120);}
    PhotoFilterView.CurvesValue channelModel(int i){return switch(i){case 0->model.luminanceCurve;case 1->model.redCurve;case 2->model.greenCurve;case 3->model.blueCurve;default->throw new AssertionError();};}
    void run(String name){
        switch(name){
            case "idle-draw": {
                draw();float[] cached=model.luminanceCurve.cachedDataPoints;int draws=control.draws,invalidates=control.invalidates;
                for(int i=0;i<8;i++)check(control.frame()==null,"onDraw created an idle redraw");
                check(control.draws==draws&&control.invalidates==invalidates&&model.luminanceCurve.cachedDataPoints==cached,"idle draw/cache churn");break;
            }
            case "changed-geometry": {
                drainForOwnershipProbe();float[] cached=model.luminanceCurve.cachedDataPoints;
                for(float[] area:new float[][]{{24,20,500,400},{24,22,500,400},{24,22,480,400},{24,22,480,360}}){
                    int before=control.invalidates;control.setActualArea(area[0],area[1],area[2],area[3]);
                    check(control.invalidates==before+1,"changed area did not request exactly one draw");
                    Canvas c=draw();float[] grid=c.lines.get(0);
                    near(grid[0],area[0]+area[2]/5f,"updated grid x");near(grid[1],area[1],"updated grid top");near(grid[3],area[1]+area[3],"updated grid bottom");
                    check(model.luminanceCurve.cachedDataPoints!=cached,"real interpolation not refreshed");cached=model.luminanceCurve.cachedDataPoints;
                    control.dirty=false;
                }break;
            }
            case "same-geometry": {
                drainForOwnershipProbe();int before=control.invalidates;
                for(int i=0;i<5;i++)control.setActualArea(20,20,500,400);
                check(control.invalidates==before&&control.frame()==null,"identical measure enqueued redraw");break;
            }
            case "visible-reset": {
                drainForOwnershipProbe();channel(1);check(draw().pathColor==0xffed3d4c,"red channel");control.dirty=false;
                int before=control.invalidates;filter.switchMode();
                check(model.activeType==0&&control.invalidates==before+1,"visible mode reset did not schedule luminance redraw");
                check(draw().pathColor==0xffffffff&&filter.curveRadioButton[0].checked&&!filter.curveRadioButton[1].checked,"luminance mode reset content");break;
            }
            case "same-visible-mode": {
                drainForOwnershipProbe();int before=control.invalidates;filter.switchMode();
                check(control.invalidates==before&&control.frame()==null,"same luma mode caused redundant draw");break;
            }
            case "hide-geometry-show": {
                drainForOwnershipProbe();channel(2);draw();control.dirty=false;
                filter.selectedTool=0;filter.switchMode();
                check(control.visibility==View.INVISIBLE&&control.frame()==null,"hidden curve drew");
                control.setActualArea(28,32,460,380);
                filter.selectedTool=2;filter.switchMode();
                Canvas c=draw();check(c.pathColor==0xffffffff&&model.activeType==0,"mode re-entry luma");near(c.lines.get(0)[0],120,"hidden area refreshed on show");break;
            }
            case "channel-click": {
                drainForOwnershipProbe();
                int[] colors={0xffffffff,0xffed3d4c,0xff10ee9d,0xff3377fb};
                for(int i=0;i<4;i++){int before=control.invalidates;channel(i);check(control.invalidates==before+1,"radio click invalidation");
                    float[] previous=channelModel(i).cachedDataPoints;Canvas c=draw();check(c.pathColor==colors[i],"wrong channel color");
                    check(channelModel(i).cachedDataPoints!=previous&&filter.curveRadioButton[i].checked,"selected curve interpolation/radio not refreshed");control.dirty=false;}
                break;
            }
            case "gesture-order": {
                drainForOwnershipProbe();float[] previous=model.luminanceCurve.cachedDataPoints;int[] callbacks={0};
                control.setDelegate(()->{callbacks[0]++;check(control.dirty,"gesture delegate before invalidation");near(model.luminanceCurve.midtonesLevel,60,"gesture delegate sees new model");
                    check(model.luminanceCurve.cachedDataPoints==previous,"gesture order moved interpolation before delegate");});
                int before=control.invalidates;gesture();check(callbacks[0]==1&&control.invalidates==before+1,"gesture scheduling/callback count changed");
                Canvas c=draw();check(c.labels.get(2).equals("0.60")&&model.luminanceCurve.cachedDataPoints!=previous,"draw did not refresh model/label");break;
            }
            case "gesture-idle": {
                drainForOwnershipProbe();gesture();draw();float[] cached=model.luminanceCurve.cachedDataPoints;
                check(control.frame()==null&&model.luminanceCurve.cachedDataPoints==cached,"gesture resumed perpetual redraw");break;
            }
            case "saved-model": {
                Canvas first=draw();check(first.labels.get(2).equals("0.73")&&model.luminanceCurve.cachedDataPoints!=null,"saved state not drawn on first show");break;
            }
            case "explicit-frame-real-interpolation": {
                drainForOwnershipProbe();float[] previous=model.luminanceCurve.cachedDataPoints;
                control.invalidate();Canvas first=draw();float[] updated=model.luminanceCurve.cachedDataPoints;
                check(updated!=previous&&Arrays.equals(updated,previous),"actual requested draw no longer interpolates real values");
                control.invalidate();Canvas second=draw();
                check(model.luminanceCurve.cachedDataPoints!=updated&&first.path.equals(second.path),"requested frame changed geometry or cached interpolation");break;
            }
            case "fill-buffer-after-draw": {
                drainForOwnershipProbe();gesture();draw();float[] cached=model.luminanceCurve.cachedDataPoints;
                model.fillBuffer();check(model.luminanceCurve.cachedDataPoints==cached,"derived buffer changed draw cache ownership");
                for(int i=0;i<cached.length;i++)check(model.curveBuffer.get(i*4+3)==(byte)(cached[i]*255),"derived buffer inconsistent with real draw data");
                break;
            }
            default:throw new AssertionError(name);
        }
    }
    public static void main(String[] args){new PhotoCurvesRedrawOwnershipTest(args[0].equals("saved-model")).run(args[0]);}
}
