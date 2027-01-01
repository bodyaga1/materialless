package app.materialless.typingtest;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Layout;
import android.text.style.ForegroundColorSpan;
import android.widget.EditText;
import java.io.OutputStream;
import java.util.ArrayList;

class Clock { static long now; }
class MaterialMotion {static boolean motion = true; static boolean enabled() { return motion; }}
class ChatsConfig {
    static class Setting {
        boolean enabled = true;
        boolean Bool() { return enabled; }
        int Int() { return this == textAnimSpeed ? 300 : 0; }
    }
    static final Setting textAnimation = new Setting(), textAnimSpeed = new Setting(), textAnimBlur = new Setting(),
        textAnimSlide = new Setting(), textAnimCursor = new Setting(), textAnimDelete = new Setting(),
        textAnimParticleStyle = new Setting(), textAnimSendBurst = new Setting(), textAnimHaptic = new Setting();
    static void ensureLoaded() { textAnimHaptic.enabled = false; }
}
class EditTextBoldCursor extends EditText {
    boolean allowed = true;
    int nextFrame, delayed;
    EditTextBoldCursor(Context c) {super(c);}
    int getCursorColor() {return 0xff174aa7;}
    boolean isAllowDrawCursor() {return allowed;}
    void setAllowDrawCursor(boolean value) {allowed = value;}
    @Override public void postInvalidateOnAnimation() {nextFrame++;}
    @Override public void postInvalidateDelayed(long ms) {delayed++;}
    void counters() {nextFrame = delayed = 0;}
    int masks() {return getText().getSpans(0,length(),ForegroundColorSpan.class).length;}
}
public class TypingTest extends Instrumentation {
    public static class Host extends Activity {}
    int count;
    String movingProbe="", readinessProbe="", initialReadinessProbe="";
    int readinessPolls;
    long readinessWaitMs;
    boolean focusRequested;
    private static final long READY_TIMEOUT_MS=5000, READY_POLL_MS=25;
    final ArrayList<String> failures = new ArrayList<>();
    final Bitmap bitmap = Bitmap.createBitmap(820,280,Bitmap.Config.ARGB_8888);
    final int[] pixels = new int[bitmap.getWidth()*bitmap.getHeight()];
    final Canvas canvas = new Canvas(bitmap);
    EditTextBoldCursor field;
    CursorRenderer cursor;
    Settings settings;
    void check(boolean ok,String label) {if(ok)count++;else failures.add(label);}
    void text(String s) {
        field.setText(s);field.setSelection(s.length());layoutField();
    }
    void layoutField() {
        field.measure(android.view.View.MeasureSpec.makeMeasureSpec(820,1073741824),android.view.View.MeasureSpec.makeMeasureSpec(280,1073741824));
        field.layout(0,0,820,280);
    }
    int draw(AnimationState state,long time) {
        Clock.now = time;bitmap.eraseColor(0);field.counters();
        cursor.drawCursor(field,canvas,state);
        bitmap.getPixels(pixels,0,bitmap.getWidth(),0,0,bitmap.getWidth(),bitmap.getHeight());
        int alpha = 0;
        for(int pixel:pixels) alpha=Math.max(alpha,Color.alpha(pixel));
        return alpha;
    }
    float move(int step) {
        AnimationState state=new AnimationState();field.setSelection(0);draw(state,1000);
        field.setSelection(field.length());
        for(int t=step;t<=80;t+=step)draw(state,1000+t);
        return state.cursorX;
    }
    void typingFrame() {
        field.measure(android.view.View.MeasureSpec.makeMeasureSpec(820,1073741824),android.view.View.MeasureSpec.makeMeasureSpec(280,1073741824));
        field.layout(0,0,820,280);
        TextAnimationCore.onDrawBefore(field,canvas);
        try {field.draw(canvas);} finally {TextAnimationCore.onDrawAfter(field,canvas);}
    }
    boolean exactMask(AnimationState state,int start,int end) {
        if(state.hiddenSpans==null)return false;
        Object span=state.hiddenSpans.get(start);
        return span instanceof ForegroundColorSpan&&((ForegroundColorSpan)span).getForegroundColor()==0
            &&field.getText().getSpanStart(span)==start&&field.getText().getSpanEnd(span)==end;
    }
    void graphemeEdit(TextAnimationCore core,String label,String initial,int editStart,int editEnd,String replacement,
                      int initialClusterEnd,int rightBefore,int rightAfter,int initialCount) {
        TextAnimationCore.onDrawSkipped(field);
        try {
            text("");typingFrame();
            field.append(initial);typingFrame();
            AnimationState state=core.states.get(field);
            CharAnimData left=state.charStartTimes.get(0),right=state.charStartTimes.get(rightBefore);
            Object oldMask=state.hiddenSpans==null?null:state.hiddenSpans.get(1);
            check(left!=null&&right!=null&&state.charStartTimes.size()==initialCount&&field.masks()==initialCount
                &&exactMask(state,0,1)&&exactMask(state,1,initialClusterEnd)&&exactMask(state,rightBefore,rightBefore+1),label+": initial active native ranges");
            long leftTime=left==null?-1:left.startTime,rightTime=right==null?-1:right.startTime;
            field.getText().replace(editStart,editEnd,replacement);field.setSelection(field.length());typingFrame();
            check(core.states.get(field)==state&&state.charStartTimes.size()==2&&field.masks()==2,label+": stale animation or mask survived edit");
            check(left!=null&&state.charStartTimes.get(0)==left&&left.startTime==leftTime
                &&right!=null&&state.charStartTimes.get(rightAfter)==right&&right.startTime==rightTime,label+": unaffected animations restarted or vanished");
            check(exactMask(state,0,1)&&exactMask(state,rightAfter,rightAfter+1),label+": surviving mask offsets incorrect");
            check(oldMask!=null&&field.getText().getSpanStart(oldMask)==-1,label+": obsolete native span retained");
            boolean clusterMasked=false;
            for(ForegroundColorSpan span:field.getText().getSpans(0,field.length(),ForegroundColorSpan.class)){
                int start=field.getText().getSpanStart(span),end=field.getText().getSpanEnd(span);
                if(span.getForegroundColor()==0&&start<rightAfter&&end>1)clusterMasked=true;
            }
            check(!clusterMasked,label+": modified cluster partly transparent");
        } finally {TextAnimationCore.onDrawSkipped(field);}
    }
    void graphemeEdits(TextAnimationCore core) {
        // Synchronous edits on the instrumentation main runnable keep expiry callbacks
        // queued until after every assertion; the native text watcher still sees each edit.
        graphemeEdit(core,"accent deletion","Xa\u0301Y",2,3,"",3,3,2,3);
        graphemeEdit(core,"separator deletion","Xa \u0301Y",2,3,"",2,4,3,4);
        graphemeEdit(core,"variation selector","XaY",2,2,"\ufe0f",2,2,3,3);
    }
    void prepare(Host host) {
        field=new EditTextBoldCursor(host);
        // The fixture uses synthetic native Editable changes, not an IME. Keep
        // the real Window/View focus predicates while avoiding keyboard layout churn.
        field.setShowSoftInputOnFocus(false);
        host.setContentView(field);focusRequested=field.requestFocus();
        field.setGravity(android.view.Gravity.TOP|android.view.Gravity.START);
        field.setPadding(32,24,32,24);field.setTextSize(19);field.setTextColor(0xff192239);field.setBackground(null);
        text("Пишу сообщение");
        TextAnimationCore core=TextAnimationCore.get();settings=core.settings;cursor=core.cursor;
    }
    boolean cursorReady() {
        if(field==null||settings==null||!settings.cursorEnabled||!field.isAttachedToWindow()
                ||!field.isFocused()||!field.hasWindowFocus()||!field.isShown()
                ||!field.allowed||!field.isCursorVisible()) return false;
        Layout layout=field.getLayout();
        int start=field.getSelectionStart(),end=field.getSelectionEnd();
        return layout!=null&&start>=0&&end>=0&&Math.max(start,end)<=layout.getText().length();
    }
    String cursorFlags(Host host,AnimationState state) {
        if(field==null) return "field=null, hostWindowFocus="+host.hasWindowFocus();
        Layout layout=field.getLayout();
        return "focusRequested="+focusRequested+", attached="+field.isAttachedToWindow()
                +", focused="+field.isFocused()+", windowFocus="+field.hasWindowFocus()
                +", hostWindowFocus="+host.hasWindowFocus()+", shown="+field.isShown()
                +", windowVisibility="+field.getWindowVisibility()+", cursorVisible="+field.isCursorVisible()
                +", allowed="+field.allowed+", cursorEnabled="+(settings!=null&&settings.cursorEnabled)
                +", layout="+(layout==null?"null":layout.getWidth()+"x"+layout.getHeight()+"/"+layout.getText().length())
                +", selection="+field.getSelectionStart()+".."+field.getSelectionEnd()+"/"+field.length()
                +", view="+field.getWidth()+"x"+field.getHeight()
                +(state==null?"":", suppressed="+state.cursorDrawSuppressed+", originalAllow="+state.originalAllowDrawCursor
                +", hasOriginalVisible="+state.hasOriginalCursorVisible+", originalVisible="+state.originalCursorVisible
                +", cursorRect="+state.cursorRect);
    }
    void requireRect(Host host,AnimationState state,String label) {
        if(state.cursorRect==null) throw new AssertionError(label+": "+cursorFlags(host,state));
    }
    void run(Host host) throws Exception {
        TextAnimationCore core=TextAnimationCore.get();
        AnimationState state=new AnimationState();
        check(draw(state,1000)>220,"cursor missing: "+cursorFlags(host,state));
        check(field.nextFrame==0&&field.delayed==1,"idle scheduled display frame "+field.nextFrame+"/"+field.delayed);
        check(draw(state,1500)<8,"idle blink never faded");
        check(draw(state,2000)>220,"blink failed to return");
        settings.cursorBlinkEnabled=false;
        check(draw(state,2500)>220&&field.nextFrame==0&&field.delayed==0,"steady cursor keeps redrawing");
        settings.cursorBlinkEnabled=true;
        float x16=move(16),x8=move(8);
        check(Math.abs(x16-x8)<1f,"different positions at 80ms "+x16+" vs "+x8);
        float target=field.getPaddingLeft()+field.getLayout().getPrimaryHorizontal(field.length());
        check(x16>field.getPaddingLeft()&&x16<target,"no smooth movement");
        state=new AnimationState();field.setSelection(0);draw(state,3000);field.setSelection(field.length());
        int movingAlpha=draw(state,3016), legacyAlpha=0;
        for(int y=0;y<bitmap.getHeight();y+=2) for(int x=0;x<bitmap.getWidth();x+=2)
            legacyAlpha=Math.max(legacyAlpha,Color.alpha(pixels[y*bitmap.getWidth()+x]));
        movingProbe="; moving cursor actual alpha="+movingAlpha+", stride2 alpha="+legacyAlpha+", nextFrame="+field.nextFrame+", rect="+state.cursorRect+", flags="+cursorFlags(host,state);
        check(movingAlpha>220,"moving cursor not opaque: alpha="+movingAlpha+", rect="+state.cursorRect);
        check(field.nextFrame==1,"moving cursor not scheduled: nextFrame="+field.nextFrame+", rect="+state.cursorRect);
        for(int t=32;t<=768;t+=16)draw(state,3000+t);
        check(Math.abs(state.cursorX-target)<.51f&&field.nextFrame==0,"cursor never settled");
        field.setSelection(0,3);check(draw(state,3800)==0,"cursor over selection");
        field.setSelection(field.length());field.setAllowDrawCursor(false);
        state=new AnimationState();cursor.hideSystemCursor(field,state);
        check(draw(state,4000)==0,"host-hidden cursor painted");cursor.restoreSystemCursor(field,state);
        check(!field.allowed,"host cursor visibility changed");field.setAllowDrawCursor(true);
        settings.liquidCursorEnabled=true;state=new AnimationState();
        check(draw(state,4100)>220,"liquid cursor missing");
        cursor.triggerBackspaceCursorPulse(field,state);draw(state,4400);
        check(state.backspacePulseStartTime==0,"pulse retained after finish");settings.liquidCursorEnabled=false;
        text("Первая строка\nВторая");field.setSelection(1);state=new AnimationState();draw(state,5000);
        requireRect(host,state,"initial wrapped cursor has no rect");
        float previousY=state.cursorRect.centerY();field.setSelection(field.length());draw(state,5016);
        requireRect(host,state,"moving wrapped cursor has no rect");
        check(state.cursorRect.centerY()>previousY&&state.cursorRect.centerY()<field.getTotalPaddingTop()+field.getLayout().getLineTop(1)+field.getLineHeight()/2f,"jumped to next line");
        for(int t=32;t<=592;t+=16)draw(state,5000+t);
        requireRect(host,state,"settled wrapped cursor has no rect");
        check(Math.abs(state.cursorRect.centerY()-field.getTotalPaddingTop()-(field.getLayout().getLineTop(1)+field.getLayout().getLineBottom(1))*.5f)<.51f,"wrong line after wrap");
        bitmap.eraseColor(0xffedf2fc);field.setCursorVisible(false);field.draw(canvas);field.setCursorVisible(true);
        cursor.drawCursor(field,canvas,new AnimationState());
        try(OutputStream output=getTargetContext().openFileOutput("wrapped.png",0)){bitmap.compress(Bitmap.CompressFormat.PNG,100,output);}
        text("مرحبا");state=new AnimationState();draw(state,5700);
        requireRect(host,state,"RTL cursor has no rect");
        check(state.cursorRect.right<=field.getPaddingLeft()+field.getLayout().getPrimaryHorizontal(field.length())+.5f,"RTL overlaps last letter");
        field.setSelection(0,field.length());settings.selectionCursorEffect=1;
        check(draw(state,5750)>220&&field.nextFrame==1,"selection handles missing");
        check(draw(state,6150)>220&&field.nextFrame==0,"selection keeps drawing");settings.selectionCursorEffect=0;
        text("Пишу сообщение");state=new AnimationState();Clock.now=6000;
        bitmap.eraseColor(0xffedf2fc);field.setCursorVisible(false);field.draw(canvas);field.setCursorVisible(true);
        cursor.drawCursor(field,canvas,state);
        requireRect(host,state,"final cursor has no rect");
        check(state.cursorRect.left>=target-.5f&&state.cursorRect.width()<=2.01f*field.getResources().getDisplayMetrics().density,"cursor covers last letter");
        try(OutputStream output=getTargetContext().openFileOutput("cursor.png",0)){bitmap.compress(Bitmap.CompressFormat.PNG,100,output);}
        graphemeEdits(core);
        text("");TextAnimationCore.onDrawBefore(field,canvas);TextAnimationCore.onDrawAfter(field,canvas);
        field.append("test");TextAnimationCore.onDrawBefore(field,canvas);TextAnimationCore.onDrawAfter(field,canvas);
        check(field.masks()>0&&!field.allowed,"typing animation not active");
        TextAnimationCore.onDrawSkipped(field);
        check(field.allowed&&field.masks()==0,"skipped typing frame left text invisible");
        TextAnimationCore.onDrawBefore(field,canvas);TextAnimationCore.onDrawAfter(field,canvas);
        check(field.masks()==0,"restored draft replayed as new input");
        field.append("!");TextAnimationCore.onDrawBefore(field,canvas);TextAnimationCore.onDrawAfter(field,canvas);
        check(field.masks()==1,"animation did not restart with the next character");
        MaterialMotion.motion=false;TextAnimationCore.onDrawBefore(field,canvas);TextAnimationCore.onDrawAfter(field,canvas);
        check(field.allowed&&field.masks()==0&&!core.states.containsKey(field),"reduced motion retained masks and cursor");
        MaterialMotion.motion=true;ChatsConfig.textAnimation.enabled=false;TextAnimationCore.onDrawBefore(field,canvas);
        check(field.allowed&&field.masks()==0&&!core.states.containsKey(field),"disabled animations left state");
        ChatsConfig.textAnimation.enabled=true;
        field.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
        TextAnimationCore.onDrawBefore(field,canvas);TextAnimationCore.onDrawAfter(field,canvas);
        check(field.allowed&&field.masks()==0&&!core.states.containsKey(field),"transformed field retained input");
    }
    public void onCreate(Bundle args){start();}
    void awaitReadyAndRun(Host host) {
        long started=SystemClock.uptimeMillis(),deadline=started+READY_TIMEOUT_MS;
        boolean[] ran={false};
        // Poll on the instrumentation thread so window focus/attach/traversal
        // callbacks can actually run on the main looper. Once ready, all cursor
        // and grapheme assertions still execute in one synchronous main task.
        do {
            runOnMainSync(()->{
                readinessProbe=cursorFlags(host,null);
                if(readinessPolls++==0) initialReadinessProbe=readinessProbe;
                if(!cursorReady()) return;
                ran[0]=true;
                try {
                    // A host traversal/focus change may have relaid out the field
                    // or moved its selection. Restore the original collapsed end
                    // selection and offscreen bitmap geometry once, now focused.
                    field.setSelection(field.length());
                    layoutField();
                    readinessProbe=cursorFlags(host,null);
                    readinessWaitMs=SystemClock.uptimeMillis()-started;
                    if(!cursorReady()||field.getSelectionStart()!=field.length()
                            ||field.getSelectionEnd()!=field.length())
                        throw new AssertionError("typing cursor not ready after fixture layout: "+readinessProbe);
                    run(host);
                } catch(Throwable t) { failures.add(android.util.Log.getStackTraceString(t)); }
            });
            if(ran[0]) return;
            SystemClock.sleep(READY_POLL_MS);
        } while(SystemClock.uptimeMillis()<deadline);
        readinessWaitMs=SystemClock.uptimeMillis()-started;
        failures.add("typing cursor preconditions unavailable after "+READY_TIMEOUT_MS+"ms: "+readinessProbe);
    }
    public void onStart(){
        // Ensure the fixture output directory exists even if preflight fails;
        // the runner can then report the instrumentation failure without a
        // secondary missing-files-directory error.
        getTargetContext().getFilesDir();
        Host host=(Host)startActivitySync(new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            runOnMainSync(()->{try{prepare(host);}catch(Throwable t){failures.add(android.util.Log.getStackTraceString(t));}});
            if(failures.isEmpty()) awaitReadyAndRun(host);
        } finally { runOnMainSync(host::finish); }
        Bundle result=new Bundle();result.putString("stream",(failures.isEmpty()?count+" Android typing checks passed":failures.toString())+"; cursor preflight: first={"+initialReadinessProbe+"}, polls="+readinessPolls
                +", waitedMs="+readinessWaitMs+", final={"+readinessProbe+"}"+movingProbe);
        finish(failures.isEmpty()?-1:0,result);
    }
}
