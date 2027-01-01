import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import java.util.concurrent.atomic.AtomicInteger;

public class InputPlateIdleTest extends Instrumentation {
    public static class Host extends Activity {
        final AtomicInteger interruptions=new AtomicInteger();
        @Override public void onWindowFocusChanged(boolean focused){
            super.onWindowFocusChanged(focused);
            if(!focused)interruptions.incrementAndGet();
        }
    }

    static final class AndroidUtilities {
        static float density;
        // EXTRACT_DP
    }

    // Synthetic color and field lookup only; no app/runtime singleton.
    static final class Theme {
        static final int key_chat_messagePanelSend=1;
        static int getColor(int key){return 0xffb36e4d;}
    }
    static Object field(ChatActivityEnterView view,String name){
        if(!name.equals("sendButton"))throw new AssertionError("unexpected field lookup "+name);
        return view.sendButton;
    }

    static final class State {
        FrameLayout sc,avc;
        boolean scaleReset;
        int sendSize=-1;
    }
    // Synthetic local View hierarchy, matching only the right-circle branch of
    // InputPlate's dependency types. No Telegram classes are instantiated.
    static final class ChatActivityEnterView extends FrameLayout {
        final State state=new State();
        final SendButton sendButton;
        final AtomicInteger voiceDraws=new AtomicInteger();
        final AtomicInteger composerDraws=new AtomicInteger();
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        ChatActivityEnterView(Context c){
            super(c);setBackgroundColor(0xfff1ece8);setClipChildren(false);
            state.sc=new FrameLayout(c);state.sc.setClipChildren(false);state.sc.setClipToPadding(false);
            addView(state.sc,new LayoutParams(AndroidUtilities.dp(100),AndroidUtilities.dp(DEFAULT_HEIGHT),Gravity.BOTTOM|Gravity.RIGHT));
            state.avc=new FrameLayout(c){
                @Override protected void dispatchDraw(Canvas canvas){
                    voiceDraws.incrementAndGet();
                    paint.setColor(Theme.getColor(Theme.key_chat_messagePanelSend));
                    float r=DIAM*scale(ChatActivityEnterView.this.getWidth())/2f;
                    canvas.drawCircle(getMeasuredWidth()-AndroidUtilities.dp(22),getMeasuredHeight()-AndroidUtilities.dp(22),r,paint);
                    super.dispatchDraw(canvas);
                }
            };
            state.sc.addView(state.avc,new LayoutParams(AndroidUtilities.dp(DEFAULT_HEIGHT),AndroidUtilities.dp(DEFAULT_HEIGHT),Gravity.BOTTOM|Gravity.RIGHT));
            // A static stand-in child keeps the actual native dispatchDraw path
            // representative of the container's ordinary icon drawing.
            View icon=new View(c);icon.setBackgroundColor(0xff402015);
            state.avc.addView(icon,new LayoutParams(AndroidUtilities.dp(8),AndroidUtilities.dp(14),Gravity.CENTER));
            sendButton=new SendButton(c);
            // Voice idle: the send control is retained but not visible. The real
            // setters are still called by placeRight and must settle before A.
            sendButton.setVisibility(INVISIBLE);sendButton.setScaleX(.1f);sendButton.setScaleY(.1f);sendButton.setAlpha(0f);
            state.sc.addView(sendButton,new LayoutParams(AndroidUtilities.dp(100),AndroidUtilities.dp(DEFAULT_HEIGHT),Gravity.BOTTOM|Gravity.RIGHT));
        }
        @Override protected void dispatchDraw(Canvas canvas){composerDraws.incrementAndGet();super.dispatchDraw(canvas);}
        static final class SendButton extends View {
            private int circleWidth=-1,circleHeight=-1,plateSize,plateIconColor;
            private float circlePadX,circlePadY;
            SendButton(Context c){super(c);}
            // EXTRACT_SEND
        }
    }
    // EXTRACT_CONSTANTS
    // EXTRACT_GEOMETRY

    private static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);}
    private static final long SETTLE_MS=350,SAMPLE_MS=700;
    private static final int ACTIVE_MIN=15;
    private final AtomicInteger preDraws=new AtomicInteger(),keeperCalls=new AtomicInteger();
    private final AtomicInteger geometryChanges=new AtomicInteger();
    private FrameLayout root;
    private ChatActivityEnterView composer;
    private ViewTreeObserver.OnPreDrawListener listener;
    private boolean keeperEnabled;
    private int composerWidth,composerHeight,slotWidth,slotHeight;
    private float scale,cy,tx,ty,padX,padY;
    private int sendSize,plateColor;

    private void prepare(Host host){
        check(composer.isAttachedToWindow()&&composer.isHardwareAccelerated(),"no real hardware ViewRoot");
        check(composer.isShown()&&composer.getWindowVisibility()==View.VISIBLE&&host.hasWindowFocus(),"host not visible/focused");
        composerWidth=composer.getWidth();composerHeight=composer.getHeight();
        slotWidth=composer.state.sc.getWidth();slotHeight=composer.state.sc.getHeight();
        check(composerWidth>=AndroidUtilities.dp(240)&&composerHeight==AndroidUtilities.dp(64)
                &&slotWidth==AndroidUtilities.dp(100)&&slotHeight==AndroidUtilities.dp(DEFAULT_HEIGHT)
                &&composer.state.avc.getWidth()==AndroidUtilities.dp(DEFAULT_HEIGHT)&&composer.state.avc.getHeight()==AndroidUtilities.dp(DEFAULT_HEIGHT)
                &&composer.sendButton.getMeasuredWidth()==AndroidUtilities.dp(100)&&composer.sendButton.getMeasuredHeight()==AndroidUtilities.dp(DEFAULT_HEIGHT)
                &&!composer.state.sc.getClipChildren()&&!composer.state.sc.getClipToPadding(),"unexpected synthetic geometry");
        scale=scale(composerWidth);
        // Deliberately nonzero vertical correction; warm up the real geometry and
        // SendButton setters before A/B/C so no actual changes contaminate B.
        cy=composerHeight-AndroidUtilities.dp(22)-AndroidUtilities.dp(3);
        placeRight(composer,composer.state,scale,cy);
        tx=composer.state.sc.getTranslationX();ty=composer.state.sc.getTranslationY();
        sendSize=composer.state.sendSize;plateColor=composer.sendButton.plateIconColor;
        padX=composer.sendButton.circlePadX;padY=composer.sendButton.circlePadY;
        check(sendSize==Math.round(DIAM*scale)&&composer.sendButton.plateSize==sendSize
                &&composer.sendButton.circleWidth==sendSize&&composer.sendButton.circleHeight==sendSize
                &&plateColor==onAccentColor(Theme.getColor(Theme.key_chat_messagePanelSend)),"send circle did not initialize");
        listener=()->{
            preDraws.incrementAndGet();
            if(keeperEnabled){
                keeperCalls.incrementAndGet();
                placeRight(composer,composer.state,scale,cy);
                if(composer.getWidth()!=composerWidth||composer.getHeight()!=composerHeight
                        || composer.state.sc.getWidth()!=slotWidth||composer.state.sc.getHeight()!=slotHeight
                        || composer.state.sc.getTranslationX()!=tx||composer.state.sc.getTranslationY()!=ty
                        || composer.state.sendSize!=sendSize||composer.sendButton.plateSize!=sendSize
                        || composer.sendButton.plateIconColor!=plateColor
                        || composer.state.sc.getScaleX()!=1f||composer.state.sc.getScaleY()!=1f
                        || composer.sendButton.circlePadX!=padX||composer.sendButton.circlePadY!=padY)geometryChanges.incrementAndGet();
            }
            return true;
        };
        root.getViewTreeObserver().addOnPreDrawListener(listener);
    }
    private void ui(Runnable action){
        Throwable[] error={null};
        runOnMainSync(()->{try{action.run();}catch(Throwable e){error[0]=e;}});
        if(error[0]!=null)throw new AssertionError("UI phase failed",error[0]);
    }
    private void phase(Host host,boolean enabled){
        ui(()->{
            if(!composer.isAttachedToWindow()||!composer.isShown()||composer.getWindowVisibility()!=View.VISIBLE||!host.hasWindowFocus())host.interruptions.incrementAndGet();
            keeperEnabled=enabled;
            // Exactly one initial wakeup across each phase. No animation, posting
            // a per-frame callback, polling UI, or repeated instrumentation input.
            composer.state.avc.invalidate();
        });
        SystemClock.sleep(SETTLE_MS);
    }
    private static final class Sample {
        final int pre,voice,composer,keeper;
        Sample(int p,int v,int c,int k){pre=p;voice=v;composer=c;keeper=k;}
        Sample delta(Sample a){return new Sample(pre-a.pre,voice-a.voice,composer-a.composer,keeper-a.keeper);}
        @Override public String toString(){return "preDraw="+pre+", voiceDraw="+voice+", composerDraw="+composer+", keeper="+keeper;}
    }
    private Sample counts(){return new Sample(preDraws.get(),composer.voiceDraws.get(),composer.composerDraws.get(),keeperCalls.get());}
    private Sample sample(){Sample from=counts();SystemClock.sleep(SAMPLE_MS);return counts().delta(from);}
    private static boolean active(int count,int baseline){return count>=ACTIVE_MIN && count>=5*(baseline+1);}

    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        Bundle report=new Bundle();Host host=null;Throwable failure=null;
        try{
            host=(Host)startActivitySync(new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Host activity=host;
            ui(()->{
                AndroidUtilities.density=activity.getResources().getDisplayMetrics().density;
                root=new FrameLayout(activity){
                    @Override protected void onWindowVisibilityChanged(int visibility){
                        super.onWindowVisibilityChanged(visibility);
                        if(visibility!=VISIBLE)activity.interruptions.incrementAndGet();
                    }
                    @Override protected void onDetachedFromWindow(){
                        activity.interruptions.incrementAndGet();
                        super.onDetachedFromWindow();
                    }
                };root.setBackgroundColor(Color.WHITE);
                composer=new ChatActivityEnterView(activity);
                int width=Math.min(AndroidUtilities.dp(360),activity.getResources().getDisplayMetrics().widthPixels-AndroidUtilities.dp(16));
                root.addView(composer,new FrameLayout.LayoutParams(width,AndroidUtilities.dp(64),Gravity.CENTER));
                activity.setContentView(root);
            });
            SystemClock.sleep(500);waitForIdleSync();
            ui(()->prepare(activity));
            int beforeInterruptions=activity.interruptions.get();
            phase(activity,false);Sample a=sample();
            phase(activity,true);Sample b1=sample(),b2=sample();
            phase(activity,false);Sample c=sample();
            // Counts and callback state are read from the instrumentation thread;
            // the sample sleeps do not enqueue callbacks on the main/UI thread.
            ui(()->{if(!composer.isAttachedToWindow()||!composer.isShown()||composer.getWindowVisibility()!=View.VISIBLE||!activity.hasWindowFocus())activity.interruptions.incrementAndGet();});
            int interrupted=activity.interruptions.get()-beforeInterruptions;
            int preBase=Math.max(a.pre,c.pre),voiceBase=Math.max(a.voice,c.voice);
            boolean quiet=preBase<=4&&voiceBase<=4;
            boolean loop=active(b1.pre,preBase)&&active(b2.pre,preBase)&&active(b1.voice,voiceBase)&&active(b2.voice,voiceBase);
            // A/B/C baseline includes the kick in settle, not the sample. B must
            // have executed the extracted keeper at least once even if the native
            // system does not schedule another traversal for its invalidation.
            check(a.keeper==0&&c.keeper==0,"keeper phase not isolated");
            if(interrupted==0){
                check(keeperCalls.get()>0,"exact keeper was not invoked");
                check(geometryChanges.get()==0,"changing geometry/paint invalidated the steady-state comparison");
            }
            String result=interrupted>0?"INCONCLUSIVE_WINDOW_OR_FOCUS":!quiet?"INCONCLUSIVE_BASELINE_ACTIVE":loop?"PERSISTENT_REDRAW_LOOP_OBSERVED":
                    active(b1.pre,preBase)&&active(b2.pre,preBase)?"PERSISTENT_TRAVERSALS_ONLY":"NO_PERSISTENT_LOOP_OBSERVED";
            report.putString("stream","Actual right-container ViewRoot A/B/C; synthetic no-account host; each sample "+SAMPLE_MS+" ms\n"
                    +"A keeper off: "+a+"\nB1 exact keeper: "+b1+"\nB2 exact keeper: "+b2+"\nC keeper off: "+c+"\n"
                    +"window/focus/attachment interruptions="+interrupted+"; geometry changes="+geometryChanges.get()+"\n"
                    +"classification="+result+"\nAndroid input plate idle reproduction checks passed\n");
        }catch(Throwable e){failure=e;report.putString("stream",android.util.Log.getStackTraceString(e));}
        finally{
            if(host!=null){Host activity=host;ui(()->{
                keeperEnabled=false;
                if(root!=null&&listener!=null&&root.getViewTreeObserver().isAlive())root.getViewTreeObserver().removeOnPreDrawListener(listener);
                activity.finish();
            });}
        }
        finish(failure==null?-1:0,report);
    }
}
