import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.animation.TimeInterpolator;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

class AndroidUtilities {
    static float density;
    static Typeface medium;
    static final String TYPEFACE_ROBOTO_MEDIUM="fonts/rmedium.ttf";
    static Typeface getTypeface(String name){return medium;}
    static void vibrateCursor(View v){throw new AssertionError("unexpected haptic in accessibility fixture");}
    // EXTRACT_DP
}
class LayoutHelper {
    static final int MATCH_PARENT=-1,WRAP_CONTENT=-2;
    // EXTRACT_LAYOUT
}
class LocaleController {static boolean isRTL=false;}
class MaterialMotion {static boolean enabled(){return false;}}
class Theme {
    interface ResourcesProvider{}
    static final int key_windowBackgroundWhiteBlueHeader=1,key_windowBackgroundWhiteGrayText=2,key_windowBackgroundWhiteBlueText=3;
    static int getColor(int key){return key==2?0xff777777:0xff336699;}
    static int multAlpha(int color,float f){return (color&0xffffff)|(Math.round(Color.alpha(color)*f)<<24);}
    static Drawable createRoundRectDrawable(int radius,int color){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius);return d;}
}
class AnimatedTextView extends TextView {
    AnimatedTextView(Context c,boolean a,boolean b,boolean d){super(c);}
    void setAnimationProperties(float a,long b,long c,TimeInterpolator d){}
    @Override public void setTextSize(float px){super.setTextSize(TypedValue.COMPLEX_UNIT_PX,px);}
    void setText(CharSequence value,boolean animated){super.setText(value);}
    void cancelAnimation(){}
    class Width {float getCurrentWidth(){return getPaint().measureText(getText().toString());}}
    Width getDrawable(){return new Width();}
}
class ViewCompat {static boolean isAttachedToWindow(View host){return host.isAttachedToWindow();}}
// The two actual AndroidX wrappers used by the production accessibility classes
// map to native API36 objects, not a synthetic node or action implementation.
class AccessibilityNodeInfoCompat {
    final AccessibilityNodeInfo info;
    static final String ACTION_ARGUMENT_PROGRESS_VALUE=AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE;
    AccessibilityNodeInfoCompat(AccessibilityNodeInfo i){info=i;}
    static AccessibilityNodeInfoCompat wrap(AccessibilityNodeInfo i){return new AccessibilityNodeInfoCompat(i);}
    void addAction(AccessibilityActionCompat a){info.addAction(a.action);}
    void setRangeInfo(RangeInfoCompat r){info.setRangeInfo(r.range);}
    static class AccessibilityActionCompat {
        final AccessibilityNodeInfo.AccessibilityAction action;
        static final AccessibilityActionCompat ACTION_SET_PROGRESS=new AccessibilityActionCompat(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
        AccessibilityActionCompat(AccessibilityNodeInfo.AccessibilityAction a){action=a;}
        int getId(){return action.getId();}
    }
    static class RangeInfoCompat {
        final AccessibilityNodeInfo.RangeInfo range;
        static final int RANGE_TYPE_FLOAT=AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT;
        RangeInfoCompat(AccessibilityNodeInfo.RangeInfo r){range=r;}
        static RangeInfoCompat obtain(int type,float min,float max,float current){return new RangeInfoCompat(AccessibilityNodeInfo.RangeInfo.obtain(type,min,max,current));}
    }
}
// Measured native host for the actual production SeekBarView's semantic state;
// no media timestamps, touch renderer or account settings.
class SeekBarView extends FrameLayout {
    private final SeekBarAccessibilityDelegate seekBarAccessibilityDelegate;
    private final int selectorWidth;
    private int thumbX,transitionThumbX,separatorsCount;
    private float progressToSet=-100,minProgress=-1,transitionProgress=1f;
    private boolean pressed,twoSided,reportChanges;
    public SeekBarViewDelegate delegate;
    SeekBarView(Context context,boolean inPercents,Theme.ResourcesProvider provider){
        super(context);selectorWidth=AndroidUtilities.dp(32);
        // EXTRACT_DELEGATE
    }
    int lastValue;
    // EXTRACT_STATE
    @Override protected void onMeasure(int w,int h){super.onMeasure(w,h);
        // EXTRACT_PENDING
    }
}

public class AvatarSliderAccessibilityTest extends Instrumentation {
    public static class Host extends Activity{}
    static class Case {
        final String lang,kind,title,left,right,suffix;
        final int min,max;
        Case(String l,String k,String t,String a,String b,int m,int x,String s){lang=l;kind=k;title=t;left=a;right=b;min=m;max=x;suffix=s;}
        String endpoint(boolean end){String label=end?right:left;return suffix.isEmpty()?label.toUpperCase():label;}
        String intermediate(int value){return suffix.isEmpty()?String.valueOf(value):value+" "+suffix;}
    }
    static final Case[] CASES={
        // EXTRACT_CASES
    };
    static class LocalSlider extends AvatarCornersSeekBar {
        LocalSlider(Context c,OnDrag callback,Case test){super(c,callback,test.min,test.max,test.title,test.left,test.right);}
        @Override public boolean performHapticFeedback(int feedbackConstant){return false;}
    }
    int checks;
    void check(boolean yes,String message){if(!yes)throw new AssertionError(message);checks++;}
    void ui(Runnable task){AtomicReference<Throwable> error=new AtomicReference<>();runOnMainSync(()->{try{task.run();}catch(Throwable e){error.set(e);}});if(error.get()!=null)throw new AssertionError(error.get());}
    void awaitUi(BooleanSupplier predicate,String message){long deadline=SystemClock.uptimeMillis()+3000;while(SystemClock.uptimeMillis()<deadline){AtomicBoolean ready=new AtomicBoolean();ui(()->ready.set(predicate.getAsBoolean()));if(ready.get())return;SystemClock.sleep(16);}throw new AssertionError(message);}
    boolean hasAction(AccessibilityNodeInfo node,AccessibilityNodeInfo.AccessibilityAction action){for(AccessibilityNodeInfo.AccessibilityAction a:node.getActionList())if(a.getId()==action.getId())return true;return false;}
    void verify(LocalSlider slider,Case test,String value,float progress){
        SeekBarView bar=slider.seekBarView;
        AccessibilityNodeInfo node=bar.createAccessibilityNodeInfo();
        try{
            check(bar.getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_YES&&node.isVisibleToUser(),"native visible semantics owner "+test.kind);
            check(android.widget.SeekBar.class.getName().contentEquals(node.getClassName()),"native SeekBar role");
            check(node.getText()!=null&&(test.title+", "+value).contentEquals(node.getText()),"actual label expected="+test.title+", "+value+" got="+node.getText());
            check(hasAction(node,AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS),"native SET_PROGRESS action");
            AccessibilityNodeInfo.RangeInfo range=node.getRangeInfo();
            check(range!=null&&range.getType()==AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT&&range.getMin()==0f&&range.getMax()==1f,"native 0..1 float range");
            float tolerance=1f/Math.max(1,bar.getMeasuredWidth()-AndroidUtilities.dp(32))+.0001f;
            check(Math.abs(range.getCurrent()-progress)<=tolerance,"actual thumb quantized progress "+range.getCurrent()+" expected "+progress);
            if(progress==0f)check(!hasAction(node,AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)&&hasAction(node,AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD),"min scroll actions");
            if(progress==1f)check(hasAction(node,AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)&&!hasAction(node,AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD),"max scroll actions");
        }finally{node.recycle();}
    }
    void action(LocalSlider slider,float progress){Bundle args=new Bundle();args.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE,progress);check(slider.seekBarView.performAccessibilityAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(),args),"native ACTION_SET_PROGRESS handled");}
    void runCase(Host host,Case test){
        Locale language=Locale.forLanguageTag(test.lang);Locale.setDefault(language);
        AtomicReference<LocalSlider> ref=new AtomicReference<>();int[] calls={0},last={-1};
        ui(()->{
            Configuration configuration=new Configuration(host.getResources().getConfiguration());configuration.setLocale(language);
            Context c=host.createConfigurationContext(configuration);
            LocalSlider slider=new LocalSlider(c,v->{calls[0]++;last[0]=v;},test);
            slider.setValueSuffix(test.suffix);slider.setValue(test.min);
            FrameLayout root=new FrameLayout(host);root.addView(slider,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));host.setContentView(root);ref.set(slider);
        });
        waitForIdleSync();LocalSlider slider=ref.get();
        awaitUi(()->slider.isAttachedToWindow()&&slider.isShown()&&slider.seekBarView.getMeasuredWidth()>AndroidUtilities.dp(32)&&host.hasWindowFocus(),"native slider not attached/measured/focused");
        ui(()->{
            LinearLayout header=(LinearLayout)slider.getChildAt(0);
            check(header.getChildAt(0).getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_NO&&header.getChildAt(1).getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_NO,"two decorative headers suppressed");
            FrameLayout endpoints=(FrameLayout)slider.getChildAt(2);
            check(endpoints.getChildAt(0).getImportantForAccessibility()!=View.IMPORTANT_FOR_ACCESSIBILITY_NO&&endpoints.getChildAt(1).getImportantForAccessibility()!=View.IMPORTANT_FOR_ACCESSIBILITY_NO&&test.left.contentEquals(((TextView)endpoints.getChildAt(0)).getText())&&test.right.contentEquals(((TextView)endpoints.getChildAt(1)).getText()),"endpoint labels remain exposed");
            check(calls[0]==0,"initial binding does not write");verify(slider,test,test.endpoint(false),0f);
            action(slider,.5f);int middle=Math.round(test.min+(test.max-test.min)*.5f);
            check(calls[0]==1&&last[0]==middle,"actual action one callback with rounded value");verify(slider,test,test.intermediate(middle),.5f);
            ((AnimatedTextView)header.getChildAt(1)).setText("STALE decorative header",false);
            verify(slider,test,test.intermediate(middle),.5f);
            action(slider,.5f);check(calls[0]==1,"repeat rounded value not written twice");
            action(slider,1f);check(calls[0]==2&&last[0]==test.max,"max action one callback");verify(slider,test,test.endpoint(true),1f);
            slider.setValue(test.min);check(calls[0]==2,"programmatic reset no callback");verify(slider,test,test.endpoint(false),0f);
        });
    }
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        Bundle report=new Bundle();Host host=null;Throwable failure=null;Locale original=Locale.getDefault();
        try{
            host=(Host)startActivitySync(new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));Host active=host;
            ui(()->{AndroidUtilities.density=active.getResources().getDisplayMetrics().density;AndroidUtilities.medium=Typeface.createFromAsset(active.getAssets(),"fonts/rmedium.ttf");});
            for(Case test:CASES)runCase(host,test);
        }catch(Throwable e){failure=e;}
        finally{Locale.setDefault(original);try{if(host!=null){Host h=host;ui(h::finish);}}catch(Throwable e){if(failure==null)failure=e;}}
        report.putString("stream",failure==null?checks+" Android avatar slider accessibility checks passed; cases="+CASES.length+"; actual action/node, reduced rendering host":android.util.Log.getStackTraceString(failure));
        finish(failure==null?-1:0,report);
    }
}
