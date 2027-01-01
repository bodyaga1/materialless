package app.materialless.cropwheelnativetest;

import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class AndroidUtilities {
    static float density=1f;
    static int cursorHaptics,announcements;
    static int dp(float v){return (int)Math.ceil(v*density);}
    static void vibrateCursor(View view){cursorHaptics++;}
    static void makeAccessibilityAnnouncement(String text){announcements++;}
}
final class NekoConfig {
    static final class Setting {boolean Bool(){return true;}}
    static final Setting disableVibration=new Setting();
}
final class R {
    static class drawable {
        static final int msg_photo_flip=android.R.drawable.ic_menu_edit;
        static final int msg_photo_cropfix=android.R.drawable.ic_menu_edit;
        static final int msg_photo_rotate=android.R.drawable.ic_menu_edit;
    }
    static class string {static final int AccDescrMirror=1,AccDescrAspectRatio=2,AccDescrRotate=3;}
}
final class LocaleController {static String getString(int id){return "fixture "+id;}}
final class Theme {
    static final int ACTION_BAR_WHITE_SELECTOR_COLOR=Color.TRANSPARENT,key_chat_editMediaButton=0;
    static Drawable createSelectorDrawable(int color){return new ColorDrawable(color);}
    static int getColor(int key){return Color.WHITE;}
}

public final class CropRotationPointerNativeTest extends Instrumentation {
    int count;
    void check(boolean yes,String label){if(!yes)throw new AssertionError(label);count++;}
    void near(float v,float expected,String label){check(Math.abs(v-expected)<.0001f,label+" actual="+v+" expected="+expected);}
    static float delta(float dx){return (float)(dx/AndroidUtilities.density/Math.PI/1.65f);}

    // A recorder only: verify the real ViewGroup sends the requested pointer order
    // and action to the production handler, not a rewritten single-pointer event.
    static final class Wheel extends CropRotationWheel {
        int action,index,received;
        int[] ids;
        Wheel(Context context){super(context);}
        @Override public boolean onTouchEvent(MotionEvent event){
            action=event.getActionMasked();index=event.getActionIndex();received++;
            ids=new int[event.getPointerCount()];
            for(int i=0;i<ids.length;i++)ids[i]=event.getPointerId(i);
            return super.onTouchEvent(event);
        }
    }

    final class Scenario {
        final FrameLayout root;
        final Wheel wheel;
        final List<String> order=new ArrayList<>();
        final List<Float> changes=new ArrayList<>();
        final List<Float> ends=new ArrayList<>();
        final float y;
        long downTime;
        Scenario(int dpi){
            Configuration configuration=new Configuration(getTargetContext().getResources().getConfiguration());
            configuration.densityDpi=dpi;
            Context context=getTargetContext().createConfigurationContext(configuration);
            AndroidUtilities.density=context.getResources().getDisplayMetrics().density;
            near(AndroidUtilities.density,dpi/160f,"native density configuration");
            AndroidUtilities.cursorHaptics=AndroidUtilities.announcements=0;
            int width=AndroidUtilities.dp(400),height=AndroidUtilities.dp(64);
            y=height/2f;
            root=new FrameLayout(context);wheel=new Wheel(context);
            wheel.setListener(new CropRotationWheel.RotationWheelListener(){
                public void onStart(){order.add("start");}
                public void onChange(float rotation){near(wheel.getRotation(),rotation,"delegate sees native rotation");order.add("change");changes.add(rotation);}
                public void onEnd(float rotation){near(wheel.getRotation(),rotation,"native terminal value");order.add("end");ends.add(rotation);}
                public void aspectRatioPressed(){throw new AssertionError("center gesture activated aspect button");}
                public boolean mirror(){throw new AssertionError("center gesture activated mirror button");}
                public boolean rotate90Pressed(){throw new AssertionError("center gesture activated rotate button");}
            });
            root.addView(wheel,new FrameLayout.LayoutParams(-1,-1));
            root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
            root.layout(0,0,width,height);
            check(wheel.getWidth()==width&&wheel.getHeight()==height,"native wheel not laid out");
            check(wheel.getChildCount()==3&&wheel.getChildAt(1).getVisibility()==View.GONE,"native wheel controls missing");
            check(wheel.getChildAt(0).getLeft()==0&&wheel.getChildAt(0).getRight()==AndroidUtilities.dp(70),"native left control bounds");
            check(wheel.getChildAt(2).getLeft()==width-AndroidUtilities.dp(70)&&wheel.getChildAt(2).getRight()==width,"native right control bounds");
        }
        boolean event(int action,int index,int[] ids,float... xs){
            long now=SystemClock.uptimeMillis();if(action==MotionEvent.ACTION_DOWN)downTime=now;
            MotionEvent.PointerProperties[] properties=new MotionEvent.PointerProperties[ids.length];
            MotionEvent.PointerCoords[] coords=new MotionEvent.PointerCoords[ids.length];
            for(int i=0;i<ids.length;i++){
                properties[i]=new MotionEvent.PointerProperties();properties[i].id=ids[i];properties[i].toolType=MotionEvent.TOOL_TYPE_FINGER;
                coords[i]=new MotionEvent.PointerCoords();coords[i].x=xs[i];coords[i].y=y;coords[i].pressure=1f;coords[i].size=1f;
            }
            int encoded=action|(index<<MotionEvent.ACTION_POINTER_INDEX_SHIFT);
            MotionEvent touch=MotionEvent.obtain(downTime,now,encoded,ids.length,properties,coords,0,0,1f,1f,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
            try{return root.dispatchTouchEvent(touch);}finally{touch.recycle();}
        }
        void send(int action,int index,int[] ids,float... xs){
            int prior=wheel.received;
            check(event(action,index,ids,xs),"native center touch not consumed");
            check(wheel.received==prior+1&&wheel.action==action&&wheel.index==index&&Arrays.equals(wheel.ids,ids),
                "native ViewGroup did not deliver exact requested action/index/IDs");
        }
        void one(int action,int id,float x){send(action,0,new int[]{id},x);}
        void down(float x){one(MotionEvent.ACTION_DOWN,7,x);}
        void move(float x){one(MotionEvent.ACTION_MOVE,7,x);}
        void up(float x){one(MotionEvent.ACTION_UP,7,x);}
        void add(){send(MotionEvent.ACTION_POINTER_DOWN,1,new int[]{7,13},120,260);}
        void noChange(){
            near(wheel.getRotation(),0f,"stationary native pointer changed rotation");
            check(changes.isEmpty()&&AndroidUtilities.cursorHaptics==0,"stationary native callback/haptic");
        }
        void finished(int expected){
            check(changes.size()==expected&&ends.size()==1,"native change/end count "+order);
            check(AndroidUtilities.announcements==1,"native terminal announcement count");
            check(order.size()==expected+2&&order.get(0).equals("start")&&order.get(order.size()-1).equals("end"),"native callback order "+order);
            for(int i=1;i<order.size()-1;i++)check(order.get(i).equals("change"),"native extra start/end");
        }
        void dispose(){root.removeAllViews();}
    }

    interface TestCase {void run(Scenario s);}
    void scenario(int dpi,TestCase test){Scenario s=new Scenario(dpi);try{test.run(s);}finally{s.dispose();}}

    void run(){
        scenario(160,s->{s.down(120);s.add();s.send(MotionEvent.ACTION_POINTER_UP,0,new int[]{7,13},120,260);
            s.one(MotionEvent.ACTION_MOVE,13,260);s.noChange();
            s.one(MotionEvent.ACTION_MOVE,13,250);near(s.wheel.getRotation(),delta(10),"native handoff movement");
            s.one(MotionEvent.ACTION_UP,13,250);s.finished(1);});
        scenario(160,s->{s.down(120);s.add();s.send(MotionEvent.ACTION_POINTER_UP,1,new int[]{13,7},260,120);
            s.one(MotionEvent.ACTION_MOVE,13,260);s.noChange();
            s.one(MotionEvent.ACTION_MOVE,13,270);near(s.wheel.getRotation(),delta(-10),"native reordered lift movement");
            s.one(MotionEvent.ACTION_UP,13,270);s.finished(1);});
        scenario(160,s->{s.down(120);s.add();s.send(MotionEvent.ACTION_MOVE,0,new int[]{13,7},260,120);s.noChange();
            s.send(MotionEvent.ACTION_MOVE,0,new int[]{13,7},280,110);near(s.wheel.getRotation(),delta(10),"native reordered active movement");
            s.send(MotionEvent.ACTION_POINTER_UP,0,new int[]{13,7},280,110);
            s.move(100);near(s.wheel.getRotation(),delta(20),"native passive lift rebase");s.up(100);s.finished(2);});
        scenario(160,s->{s.down(120);s.add();s.send(MotionEvent.ACTION_MOVE,0,new int[]{7,13},120,270);s.noChange();
            s.send(MotionEvent.ACTION_POINTER_UP,1,new int[]{7,13},120,270);
            s.move(110);near(s.wheel.getRotation(),delta(10),"native secondary lift");s.up(110);s.finished(1);});
        scenario(160,s->{s.down(120);s.add();s.send(MotionEvent.ACTION_POINTER_DOWN,2,new int[]{7,13,19},120,260,300);
            s.send(MotionEvent.ACTION_POINTER_UP,0,new int[]{7,13,19},120,260,300);
            s.send(MotionEvent.ACTION_MOVE,0,new int[]{19,13},300,260);s.noChange();
            s.send(MotionEvent.ACTION_POINTER_UP,1,new int[]{19,13},300,260);
            s.one(MotionEvent.ACTION_MOVE,19,300);s.noChange();
            s.one(MotionEvent.ACTION_MOVE,19,290);near(s.wheel.getRotation(),delta(10),"native successive handoff");
            s.one(MotionEvent.ACTION_UP,19,290);s.finished(1);});
        scenario(160,s->{s.down(120);s.add();s.send(MotionEvent.ACTION_CANCEL,0,new int[]{7,13},120,260);s.finished(0);
            s.event(MotionEvent.ACTION_MOVE,0,new int[]{7},250);s.noChange();
            s.one(MotionEvent.ACTION_DOWN,19,260);s.one(MotionEvent.ACTION_MOVE,19,250);s.one(MotionEvent.ACTION_UP,19,250);
            near(s.wheel.getRotation(),delta(10),"native fresh gesture after cancel");
            check(s.order.equals(List.of("start","end","start","change","end"))&&AndroidUtilities.announcements==2,"native cancel/reentry order");});
        scenario(320,s->{s.down(360);s.move(340);near(s.wheel.getRotation(),delta(20),"native density-scaled motion");
            s.move(360);near(s.wheel.getRotation(),0,"native return");s.up(360);s.finished(2);});
        scenario(160,s->{s.down(200);s.move(100);near(s.wheel.getRotation(),delta(100),"native initial motion");
            s.move(-200);near(s.wheel.getRotation(),45,"native upper clamp");s.move(-300);near(s.wheel.getRotation(),45,"native repeated clamp");
            s.move(400);near(s.wheel.getRotation(),-45,"native lower clamp");s.up(400);s.finished(3);});
        scenario(160,s->{s.wheel.setRotation(.06f,false);s.down(200);s.move(200.2f);
            near(s.wheel.getRotation(),0,"native near-zero snap");s.up(200.2f);s.finished(1);});
    }
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        Bundle result=new Bundle();final Throwable[] failure={null};
        runOnMainSync(()->{try{run();}catch(Throwable error){failure[0]=error;}});
        result.putString("stream",failure[0]==null?count+" Android crop rotation pointer checks passed":android.util.Log.getStackTraceString(failure[0]));
        finish(failure[0]==null?-1:0,result);
    }
}
