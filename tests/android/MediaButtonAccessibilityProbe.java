import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.MotionEvent;
import android.view.InputDevice;
import android.view.Gravity;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

public class MediaButtonAccessibilityProbe extends Instrumentation {
    public static class Host extends Activity {}
    static class ChatActivityEnterView {
        static class SendButton extends View {
            SendButton(Context c,int r,Object p){super(c);}
            public boolean isOpen(){return false;} public boolean isInScheduleMode(){return false;}
            public boolean isInactive(){return false;} public boolean shouldDrawBackground(){return false;}
            public int getFillColor(){return 0;} protected int getMediaForegroundColor(){return 0;}
        }
    }
    static class BuiltInFeatures {static boolean expressiveSettings(){return true;}}
    static class ExpressiveStyle {static int ink(int color){return color;}}
    static class Theme {static final int key_dialogFloatingButton=1;}
    static class R {static class drawable {static final int send_plane_24=1;} static class string {static final int Send=2;}}
    static class LocaleController {static String formatPluralString(String key,int count){return key+":"+count;} static String getString(int key){return "Send";}}
    static class Layout {int count;Layout(int n){count=n;}int getSelectedItemsCount(){return count;}}
    class Probe {
        final Layout photoLayout=new Layout(2),photoPreviewLayout=new Layout(7),documentLayout=new Layout(3),audioLayout=new Layout(4);
        Layout currentAttachLayout=photoLayout;
        final List<Integer> selectedPhotos=new ArrayList<>(List.of(1,2));
        Object resourcesProvider; boolean sendButtonEnabled=true;
        FrameLayout writeButtonContainer; View writeButton;
        int clicks,longClicks;
        int dp(int value){return value;} int getThemedColor(int key){return key;}
        void build(Context context,int index){
            switch(index){
                case 0: {
                    // ACTUAL_0
                    break;
                }
                case 1: {
                    // ACTUAL_1
                    break;
                }
                case 2: {
                    // ACTUAL_2
                    break;
                }
                default:throw new AssertionError(index);
            }
            // Actual listener ownership is guarded in extract(); no real actions are executed.
            writeButton.setOnClickListener(v->clicks++);
            writeButton.setOnLongClickListener(v->{longClicks++;return true;});
            writeButtonContainer.addView(writeButton,new FrameLayout.LayoutParams(200,100));
        }
        void verify(String expected){
            check(writeButtonContainer.getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_NO&&!writeButtonContainer.isFocusable(),"wrapper is not focus/access owner");
            check(writeButton.getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_YES&&writeButton.isFocusable()&&!writeButton.isFocusableInTouchMode(),"actual button keyboard and accessibility owner, no first touch focus steal");
            AccessibilityNodeInfo p=writeButtonContainer.createAccessibilityNodeInfo(), c=writeButton.createAccessibilityNodeInfo();
            check((p.getActions()&AccessibilityNodeInfo.ACTION_CLICK)==0&&(p.getActions()&AccessibilityNodeInfo.ACTION_LONG_CLICK)==0,"no duplicate wrapper actions");
            check(Button.class.getName().contentEquals(c.getClassName())&&expected.equals(String.valueOf(c.getText())),"role and current count");
            check(c.isVisibleToUser()&&c.isClickable()&&c.isLongClickable()&&(c.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0&&(c.getActions()&AccessibilityNodeInfo.ACTION_LONG_CLICK)!=0,"native actionable visible node");
            p.recycle();c.recycle();
        }
    }
    int checks;
    void check(boolean value,String reason){if(!value)throw new AssertionError(reason);checks++;}
    void awaitUi(BooleanSupplier predicate,String reason){
        long deadline=SystemClock.uptimeMillis()+3000;
        while(SystemClock.uptimeMillis()<deadline){
            boolean[] ready={false};
            runOnMainSync(()->ready[0]=predicate.getAsBoolean());
            if(ready[0]) return;
            SystemClock.sleep(16);
        }
        throw new AssertionError(reason);
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle report=new Bundle();Host host=null;Throwable failure=null;boolean[] initialTouchMode={false}, initialKnown={false};
        try{
            host=(Host)startActivitySync(new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            final Host active=host;
            runOnMainSync(()->{initialTouchMode[0]=active.getWindow().getDecorView().isInTouchMode();initialKnown[0]=true;});
            for(int i=0;i<3;i++){
                final int index=i;final Probe p=new Probe();
                final View[] anchor=new View[1];
                runOnMainSync(()->{p.build(active,index);FrameLayout root=new FrameLayout(active);anchor[0]=new View(active);anchor[0].setFocusableInTouchMode(true);root.addView(anchor[0],new FrameLayout.LayoutParams(100,50,Gravity.TOP));root.addView(p.writeButtonContainer,new FrameLayout.LayoutParams(200,100,Gravity.BOTTOM));active.setContentView(root);});
                waitForIdleSync();setInTouchMode(true);awaitUi(()->p.writeButton.isAttachedToWindow()&&p.writeButton.isLaidOut()&&p.writeButton.getWidth()>0&&p.writeButton.getHeight()>0&&p.writeButton.isShown()&&active.hasWindowFocus()&&p.writeButton.isInTouchMode(),"native layout/focus/touch mode not established");
                runOnMainSync(()->{
                    p.verify("AccDescrSendPhotos:2");
                    if(index==2){p.currentAttachLayout=p.documentLayout;p.verify("AccDescrSendFiles:3");p.currentAttachLayout=p.audioLayout;p.verify("AccDescrSendAudio:4");p.currentAttachLayout=p.photoPreviewLayout;p.verify("AccDescrSendPhotos:7");p.currentAttachLayout=new Layout(1);p.verify("Send");p.currentAttachLayout=null;p.verify("Send");p.currentAttachLayout=p.photoLayout;}
                    else {p.selectedPhotos.add(3);p.verify("AccDescrSendPhotos:3");}
                    check(anchor[0].requestFocus()&&anchor[0].isFocused()&&p.writeButton.isInTouchMode()&&!p.writeButton.isFocused(),"unfocused first touch with another input focused");
                    long t=SystemClock.uptimeMillis();
                    MotionEvent down=MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,p.writeButton.getWidth()/2f,p.writeButton.getHeight()/2f,0);
                    MotionEvent up=MotionEvent.obtain(t,t+20,MotionEvent.ACTION_UP,down.getX(),down.getY(),0);
                    down.setSource(InputDevice.SOURCE_TOUCHSCREEN);up.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                    check(p.writeButton.dispatchTouchEvent(down)&&p.writeButton.dispatchTouchEvent(up),"consumed native tap");down.recycle();up.recycle();
                });
                waitForIdleSync();
                runOnMainSync(()->{
                    check(p.clicks==1&&p.longClicks==0,"first native touch clicks exactly once");
                    check(!p.writeButtonContainer.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null),"wrapper cannot activate");
                    check(p.writeButton.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null)&&p.clicks==2,"one real native ACTION_CLICK");
                    check(p.writeButton.performAccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK,null)&&p.longClicks==1,"one real native ACTION_LONG_CLICK using synthetic true listener");
                });
                setInTouchMode(false);awaitUi(()->!p.writeButton.isInTouchMode()&&active.hasWindowFocus(),"keyboard touch mode exit not established");
                runOnMainSync(()->{
                    check(!p.writeButton.isInTouchMode()&&p.writeButton.requestFocus()&&p.writeButton.isFocused()&&!p.writeButtonContainer.isFocused(),"keyboard focus after exit touch mode");
                    long now=SystemClock.uptimeMillis();
                    active.dispatchKeyEvent(new KeyEvent(now,now,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER,0));
                    active.dispatchKeyEvent(new KeyEvent(now,now,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER,0));
                });
                waitForIdleSync();
                runOnMainSync(()->{
                    check(p.clicks==3&&p.longClicks==1,"one native keyboard activation in addition to tap and ACTION_CLICK");
                    p.writeButtonContainer.setVisibility(View.INVISIBLE);
                });
                waitForIdleSync();
                runOnMainSync(()->{AccessibilityNodeInfo n=p.writeButton.createAccessibilityNodeInfo();check(!p.writeButton.isShown()&&!n.isVisibleToUser(),"hidden parent hides accessible descendant");n.recycle();});
            }
        }catch(Throwable e){failure=e;}
        finally {
            try {if(initialKnown[0])setInTouchMode(initialTouchMode[0]);}catch(Throwable e){if(failure==null)failure=e;}
            try {if(host!=null){final Host active=host;runOnMainSync(active::finish);}}catch(Throwable e){if(failure==null)failure=e;}
        }
        report.putString("stream",failure==null?checks+" Android media button accessibility checks passed":android.util.Log.getStackTraceString(failure));
        finish(failure==null?Activity.RESULT_OK:Activity.RESULT_CANCELED,report);
    }
}
