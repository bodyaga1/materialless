import android.app.Instrumentation;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.os.*;
import android.view.View;
import java.util.ArrayList;

interface IBlur3Capture { void capture(Canvas canvas, RectF position); }
class GlassFadeBlurredDrawable {
    // DOWNSAMPLED
}
class Theme {
    static final Paint DEBUG_GREEN_STROKE = new Paint(), DEBUG_RED_STROKE = new Paint();
    static int key_windowBackgroundWhiteBlackText,key_actionBarDefault;
    interface ResourcesProvider {}
    static int getColor(int key, ResourcesProvider provider) {return Color.BLACK;}
}
class BuiltInFeatures {static boolean original; static boolean originalTelegramHeaders(){return original;}}
class ActionBar extends View {
    ActionBar(android.content.Context context){super(context);}
    void setExtraHeight(int v){} void alwaysApplyColorFilterToBackButton(){}
    void setCastShadows(boolean value){} void setSeparateGlassButtons(boolean value){} void setTitleColor(int color){}
}
class ChatHeaderUiHelper { static float getPlateBottomExtra(ActionBar bar){return 6f;} }
class SimpleActionBar extends View {
    SimpleActionBar(android.content.Context context){super(context);}
    void setSolidButtons(boolean value){} void setSettingsTitlePlate(boolean value){} void setTitleColor(int color){}
}
class BlurredBackgroundDrawableViewFactory {}
class PlateStyle {
    static BlurredBackgroundDrawableViewFactory factory(BlurredBackgroundDrawableViewFactory frosted,BlurredBackgroundDrawableViewFactory liquid){return frosted;}
    static ColorDrawable header(View view,Object source,Theme.ResourcesProvider provider){
        return new ColorDrawable(source == null ? Color.WHITE : Color.BLUE);
    }
}
class BitwiseUtils {static boolean hasFlag(int flags,int flag){return (flags & flag)!=0;}}
class GlassEngine {
    // FLAGS
    static GlassEngine current;
    static GlassEngine getCurrentGlassSettings(){return current;}
    boolean isBlurEnabled=true, hasInvalidatedDrawables;
    final GlassPositionsArray positions=new GlassPositionsArray(), output=new GlassPositionsArray();
    GlassPositionsArray getAllVisibleDrawablesWithDisplayListPositionsMerged(){output.set(positions); return output;}
    int getScrollOffsetX(){return 0;} int getScrollOffsetY(){return 0;} boolean hasScrollEdges(){return false;}
    boolean checkDrawablePositionsIfNeeded(){return false;}
    interface Listener {void onGlassInvalidated(int flags);}
    Listener glassInvalidationListener;
    int onDrawUpdateFlags, otherGenerationId, lastOtherGenerationId, lastScrollEdgesGenerationId,
        scrollEdgesGenerationId, lastScrollGenerationId, scrollGenerationId;
    static class DownscaleScrollableNoiseSuppressor {boolean hasLostDisplayLists;}
    static class ViewPositionState {
        boolean visible,invalidated; View view; ViewPositionState drawable;
        boolean shouldHaveDisplayList(){return false;} void buildDisplayList(){} void invalidateSelf(){}
    }
    final ArrayList<ViewPositionState> viewPositionStates=new ArrayList<>();
    final ArrayList<DownscaleScrollableNoiseSuppressor> downscaleScrollableNoiseSuppressors=new ArrayList<>();
    // POST_DRAW
    void frame(int flags){onDrawUpdateFlags=flags; onPostDraw();}
}
class BaseFragmentSimpleGlass {
    final GlassEngine glassEngine;
    final GlassCaptureSourceCanvas glassCaptureSourceCanvas = new GlassCaptureSourceCanvas();
    BlurredBackgroundDrawableViewFactory frostedFactory=new BlurredBackgroundDrawableViewFactory(),factory=new BlurredBackgroundDrawableViewFactory();
    View contentView,clipView;
    boolean captureIgnoresBlurSetting;
    // PENDING
    IBlur3Capture capture;
    Runnable onCaptured;
    BaseFragmentSimpleGlass(GlassEngine engine){glassEngine=engine; engine.glassInvalidationListener=this::invalidate;}
    ColorDrawable createActionBarFadeDrawable(View header){return new ColorDrawable(Color.GRAY);}
    // HEADER
    // INVALIDATE
}
public class GlassLifecycleTest extends Instrumentation {
    public static float dpf2(float dp){return dp*2;}
    int passed, captures, notifications;
    String error;
    void check(boolean ok,String message){if(!ok)throw new AssertionError(message); passed++;}
    void exercise(){
        GlassCaptureSourceCanvas direct=new GlassCaptureSourceCanvas();
        direct.invalidate();
        GlassPositionsArray regions=new GlassPositionsArray();
        regions.add(0,0,100,100); regions.add(100,200,200,300);
        direct.setPositions(regions);
        direct.invalidate();
        View root=new View(getTargetContext()); root.layout(0,0,360,640);
        direct.setRootView(root);
        direct.invalidate();
        int[] drawn={0};
        direct.setCapture((canvas,rect)->{drawn[0]++; direct.setRootView(null);});
        direct.invalidate();
        check(drawn[0]==1,"capture continued after root removal");
        direct.setRootView(root); direct.setCapture((canvas,rect)->drawn[0]++);
        direct.invalidate();
        check(drawn[0]==3,"valid frame did not recover");
        direct.setCapture(null);
        direct.invalidate();
        check(drawn[0]==3,"old delegate after release");
        GlassEngine engine=GlassEngine.current=new GlassEngine();
        BaseFragmentSimpleGlass screen=new BaseFragmentSimpleGlass(engine);
        screen.onCaptured=()->notifications++;
        ActionBar header=new ActionBar(getTargetContext());
        screen.applyMaterialHeader(header,null);
        // About has a separate action bar, without a list behind it. Even an empty positions array used to crash.
        engine.frame(GlassEngine.FLAG_INVALIDATED_POSITIONS);
        check(notifications==0,"empty screen reported a capture");
        check(((ColorDrawable)header.getBackground()).getColor()==Color.WHITE,"external header requested an unbound capture");
        engine.positions.add(0,0,360,122);
        screen.clipView=new View(getTargetContext()); screen.clipView.layout(0,0,360,640);
        engine.frame(GlassEngine.FLAG_INVALIDATED_POSITIONS);
        screen.contentView=new View(getTargetContext());
        screen.contentView.layout(0,0,360,640);
        engine.frame(GlassEngine.FLAG_INVALIDATED_POSITIONS);
        check(notifications==0,"missing capture delegate");
        screen.capture=(canvas,rect)->{
            check(canvas.isHardwareAccelerated() && !rect.isEmpty(),"capture was not recorded");
            canvas.drawColor(Color.GREEN); captures++;
        };
        screen.applyMaterialHeader(header,null);
        check(((ColorDrawable)header.getBackground()).getColor()==Color.BLUE,"bound header lost its glass");
        BuiltInFeatures.original=true;screen.applyMaterialHeader(header,null);
        check(((ColorDrawable)header.getBackground()).getColor()==Color.GRAY,"original mode did not restore native fade");
        BuiltInFeatures.original=false;screen.applyMaterialHeader(header,null);
        engine.frame(GlassEngine.FLAG_INVALIDATED_OTHER);
        check(captures==1 && notifications==1,"late binding lost the first region");
        engine.isBlurEnabled=false;
        engine.frame(GlassEngine.FLAG_INVALIDATED_SCROLL);
        check(captures==1 && notifications==1,"blur off");
        screen.captureIgnoresBlurSetting=true;
        engine.frame(GlassEngine.FLAG_INVALIDATED_SCROLL);
        check(captures==2 && notifications==2,"photo overlay exception");
        screen.contentView=null;
        engine.frame(GlassEngine.FLAG_INVALIDATED_SCROLL_EDGES);
        check(captures==2 && notifications==2,"stale post draw");
        screen.contentView=new View(getTargetContext());
        engine.frame(GlassEngine.FLAG_INVALIDATED_POSITIONS);
        check(captures==2 && notifications==2,"unmeasured root");
        screen.contentView.layout(0,0,360,660);
        engine.positions.add(0,480,360,600);
        engine.frame(GlassEngine.FLAG_INVALIDATED_POSITIONS);
        check(captures==4 && notifications==3,"recreated root with two regions");
        engine.positions.clear(); engine.frame(GlassEngine.FLAG_INVALIDATED_POSITIONS);
        check(captures==4 && notifications==4,"last visible region removed");
    }
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        runOnMainSync(()->{try{exercise();}catch(Throwable failure){error=android.util.Log.getStackTraceString(failure);}});
        Bundle result=new Bundle();
        result.putString("stream",error==null?passed+" Android glass checks passed\n":error);
        finish(error==null?-1:0,result);
    }
}
