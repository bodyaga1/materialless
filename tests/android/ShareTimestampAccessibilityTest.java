import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

class AndroidUtilities {
    static float density;
    // EXTRACT_UTIL
}
class LayoutHelper {
    static final int MATCH_PARENT=-1,WRAP_CONTENT=-2;
    // EXTRACT_LAYOUT
}
class Theme {
    interface ResourcesProvider {}
    static final int key_listSelector=1,key_radioBackgroundChecked=2,key_checkboxDisabled=3,key_checkboxCheck=4,key_dialogTextBlack=5;
    static Drawable createRadSelectorDrawable(int color,int top,int bottom){return new RippleDrawable(ColorStateList.valueOf(0x22444444),null,new ColorDrawable(Color.WHITE));}
}
class ThemeBind {
    static Object of(int key){return key;}
    static void selectorBackground(View view,Drawable drawable,Object content,Object ripple,Theme.ResourcesProvider provider){view.setBackground(drawable);}
    static void textColor(TextView view,int key,Theme.ResourcesProvider provider){view.setTextColor(0xff171717);}
}
class R {static class string {static final int VideoShareAddTimestamp=1;}}
class LocaleController {
    static final String LABEL=/* EXTRACT_LABEL */;
    static String formatString(int key,String value){if(key!=R.string.VideoShareAddTimestamp)throw new AssertionError(key);return String.format(Locale.US,LABEL,value);}
}
// Check state changes are real extracted methods; visual check animation is a local seam only.
class CheckBoxBase {
    final View parent;
    boolean attachedToWindow,isChecked;
    String checkedText;
    CheckBoxBase(View view,int size,Theme.ResourcesProvider p){parent=view;}
    void invalidate(){parent.invalidate();}
    void setColor(int a,int b,int c){} void setDrawUnchecked(boolean value){} void setBackgroundType(int type){}
    void cancelCheckAnimator(){} void setProgress(float value){invalidate();} void animateToCheckedState(boolean value){setProgress(value?1f:0f);}
    // EXTRACT_BASE_STATE
}
class CheckBox2 extends View {
    private CheckBoxBase checkBoxBase;
    // EXTRACT_CHECKBOX
}

public class ShareTimestampAccessibilityTest extends Instrumentation {
    public static class Host extends Activity {}
    int checks;
    void check(boolean yes,String message){if(!yes)throw new AssertionError(message);checks++;}
    void ui(Runnable task){AtomicReference<Throwable> error=new AtomicReference<>();runOnMainSync(()->{try{task.run();}catch(Throwable e){error.set(e);}});if(error.get()!=null)throw new AssertionError(error.get());}
    void awaitUi(BooleanSupplier predicate,String message){long deadline=SystemClock.uptimeMillis()+3000;while(SystemClock.uptimeMillis()<deadline){AtomicBoolean ready=new AtomicBoolean();ui(()->ready.set(predicate.getAsBoolean()));if(ready.get())return;SystemClock.sleep(16);}throw new AssertionError(message);}
    final class Probe {
        final int video_timestamp=83;
        Theme.ResourcesProvider resourcesProvider;
        FrameLayout root,timestampFrameLayout;
        LinearLayout timestampLayout;
        CheckBox2 timestampCheckbox;
        TextView timestampTextView;
        View anchor;
        int updates;
        boolean lastChecked;
        int dp(float value){return AndroidUtilities.dp(value);}
        int getThemedColor(int key){return key;}
        void updateLinkTextView(){updates++;lastChecked=timestampCheckbox.isChecked();} // synthetic counter, never makes a link
        void build(Host context){
            // EXTRACT_ROW
            root=new FrameLayout(context);
            anchor=new View(context);anchor.setFocusableInTouchMode(true);
            root.addView(anchor,new FrameLayout.LayoutParams(dp(100),dp(50),Gravity.TOP));
            root.addView(timestampFrameLayout,LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT,44+7+7,Gravity.LEFT|Gravity.BOTTOM));
            context.setContentView(root);
        }
        void verify(boolean expected,int count){
            check(timestampCheckbox.isChecked()==expected&&updates==count&&(count==0||lastChecked==expected),"one state update per action");
            check(timestampLayout.getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_YES&&timestampLayout.isFocusable()&&!timestampLayout.isFocusableInTouchMode(),"row owns keyboard and accessibility without first-touch focus steal");
            check(timestampCheckbox.getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_NO&&timestampTextView.getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_NO,"duplicate checkbox/text nodes suppressed");
            check(!timestampCheckbox.isClickable()&&!timestampTextView.isClickable()&&!timestampFrameLayout.isClickable(),"no duplicate action owners");
            AccessibilityNodeInfo node=timestampLayout.createAccessibilityNodeInfo();
            try{
                check(CheckBox.class.getName().contentEquals(node.getClassName())&&node.isCheckable()&&node.isChecked()==expected,"real native checkbox role/state");
                check(timestampTextView.getText().toString().contains("1:23")&&timestampTextView.getText().toString().contentEquals(node.getText()),"actual current timestamp label exposed by row");
                check(node.isVisibleToUser()&&node.isClickable()&&node.isFocusable()&&(node.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0,"native visible one-action row");
                check(node.getChildCount()==0,"decorative children not separate native nodes");
            }finally{node.recycle();}
            AccessibilityEvent event=AccessibilityEvent.obtain(AccessibilityEvent.TYPE_VIEW_CLICKED);
            try{timestampLayout.onInitializeAccessibilityEvent(event);check(event.isChecked()==expected&&CheckBox.class.getName().contentEquals(event.getClassName()),"native clicked event checked/role");}
            finally{event.recycle();}
        }
        void tap(View child){
            int[] p=new int[2],r=new int[2];child.getLocationOnScreen(p);root.getLocationOnScreen(r);
            float x=p[0]-r[0]+child.getWidth()/2f,y=p[1]-r[1]+child.getHeight()/2f;
            long t=SystemClock.uptimeMillis();MotionEvent down=MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,x,y,0),up=MotionEvent.obtain(t,t+20,MotionEvent.ACTION_UP,x,y,0);
            down.setSource(InputDevice.SOURCE_TOUCHSCREEN);up.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try{check(root.dispatchTouchEvent(down)&&root.dispatchTouchEvent(up),"native root consumed child-area tap");}finally{down.recycle();up.recycle();}
        }
    }
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        Bundle report=new Bundle();Host host=null;Throwable failure=null;boolean[] initial={false},known={false};
        try{
            host=(Host)startActivitySync(new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));Host active=host;Probe p=new Probe();
            ui(()->{initial[0]=active.getWindow().getDecorView().isInTouchMode();known[0]=true;AndroidUtilities.density=active.getResources().getDisplayMetrics().density;p.build(active);});
            waitForIdleSync();setInTouchMode(true);
            awaitUi(()->p.timestampLayout.isAttachedToWindow()&&p.timestampLayout.isLaidOut()&&p.timestampLayout.isShown()&&active.hasWindowFocus()&&p.timestampLayout.isInTouchMode()&&p.timestampCheckbox.getWidth()>0&&p.timestampTextView.getWidth()>0,"native layout/focus/touch mode unavailable");
            ui(()->{p.verify(false,0);check(p.anchor.requestFocus()&&p.anchor.isFocused()&&!p.timestampLayout.isFocused(),"another input focused before first touch");p.tap(p.timestampCheckbox);});
            waitForIdleSync();ui(()->{p.verify(true,1);check(!p.timestampLayout.isFocused(),"touch did not steal keyboard focus");p.tap(p.timestampTextView);});
            waitForIdleSync();ui(()->{p.verify(false,2);check(!p.timestampCheckbox.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null)&&!p.timestampTextView.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null)&&!p.timestampFrameLayout.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null),"decorative/wrapper actions do not activate");check(p.timestampLayout.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null),"real native row ACTION_CLICK");p.verify(true,3);});
            setInTouchMode(false);awaitUi(()->!p.timestampLayout.isInTouchMode()&&active.hasWindowFocus(),"native keyboard mode unavailable");
            ui(()->{check(p.timestampLayout.requestFocus()&&p.timestampLayout.isFocused()&&!p.timestampCheckbox.isFocused()&&!p.timestampTextView.isFocused(),"row keyboard focus");long t=SystemClock.uptimeMillis();active.dispatchKeyEvent(new KeyEvent(t,t,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,0));active.dispatchKeyEvent(new KeyEvent(t,t+20,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER,0));});
            waitForIdleSync();ui(()->{p.verify(false,4);p.timestampFrameLayout.setVisibility(View.INVISIBLE);});
            waitForIdleSync();ui(()->{AccessibilityNodeInfo node=p.timestampLayout.createAccessibilityNodeInfo();try{check(!p.timestampLayout.isShown()&&!node.isVisibleToUser(),"hidden timestamp parent hides row node");}finally{node.recycle();}});
        }catch(Throwable e){failure=e;}
        finally{try{if(known[0])setInTouchMode(initial[0]);}catch(Throwable e){if(failure==null)failure=e;}try{if(host!=null){Host h=host;ui(h::finish);}}catch(Throwable e){if(failure==null)failure=e;}}
        report.putString("stream",failure==null?checks+" Android share timestamp accessibility checks passed":android.util.Log.getStackTraceString(failure));
        finish(failure==null?-1:0,report);
    }
}
