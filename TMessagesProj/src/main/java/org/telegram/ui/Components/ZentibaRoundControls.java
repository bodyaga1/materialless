package org.telegram.ui.Components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import app.exteraless.camera.ZentibaRoundGeometry;
import app.exteraless.camera.ZentibaRoundVisual;

/** Real controls, reference proportions on a 440-unit grid, adapted to Android's safe insets. */
final class ZentibaRoundControls extends FrameLayout {
    interface Glass {Drawable forView(View view,int radius);}
    private final ChatActivityEnterView host;
    private final ZentibaRoundVisual visual;
    private final java.util.function.IntConsumer shapeAction;
    private final ImageView[] opt=new ImageView[3];
    private final ImageView send,pause,bin;
    private final TextView timer,cancel;
    private final ShapeRail shapes;
    private final View timeBar;
    private final int accent,ink;
    private ImageView nativeFlash,nativeFlip;
    private int inset;
    private boolean frozen,returning,transitioning,expanded;
    private long started,transitionStart,selectionStart,selectorDeadline;
    private float open,startOpen;
    private static String tr(String ru,String en){return app.exteraless.appearance.FloatingDockConfig.tr(ru,en);}
    ZentibaRoundControls(Context context,Theme.ResourcesProvider colors,ChatActivityEnterView host,ZentibaRoundVisual visual,java.util.function.IntConsumer shapeAction){
        super(context);this.host=host;this.visual=visual;this.shapeAction=shapeAction;setClipChildren(false);setClipToPadding(false);
        accent=Theme.getColor(Theme.key_chat_messagePanelSend,colors)|0xff000000;ink=Theme.getColor(Theme.key_dialogTextBlack,colors)|0xff000000;
        timeBar=new View(context);addView(timeBar);timer=text();timer.setGravity(Gravity.CENTER_VERTICAL|Gravity.LEFT);addView(timer);
        cancel=text();cancel.setText(tr("Отмена","Cancel"));cancel.setGravity(Gravity.CENTER);cancel.setTextColor(accent);addView(cancel);cancel.setOnClickListener(v->host.cancelRoundRecorderPanel());
        opt[0]=icon(R.drawable.flash_on,tr("Вспышка","Flash"),()->{closeShapes();if(nativeFlash!=null)nativeFlash.performClick();});
        opt[1]=icon(R.drawable.camera_revert1,tr("Переключить камеру","Switch camera"),()->{closeShapes();if(nativeFlip!=null)nativeFlip.performClick();});
        // Existing real view-once action rather than an unsupported second simultaneous camera.
        opt[2]=icon(R.drawable.mini_viewonce,tr("Одноразовый просмотр","View once"),host::toggleRoundRecorderOnce);
        shapes=new ShapeRail(context);addView(shapes);
        bin=icon(R.drawable.msg_delete,tr("Удалить запись","Delete recording"),host::cancelRoundRecorderPanel);bin.setAlpha(0f);bin.setEnabled(false);
        pause=icon(R.drawable.baseline_pause_24,tr("Пауза","Pause"),()->{closeShapes();if(host.isRecordLocked())host.pauseRoundRecorderPanel();else host.lockRoundRecorderPanel();});
        send=icon(R.drawable.send_plane_24,tr("Отправить","Send"),host::sendRoundRecorderPanel);
        send.setColorFilter(org.telegram.messenger.AndroidUtilities.computePerceivedBrightness(accent)>.5f?0xff181820:0xffffffff);
        send.setBackground(background(accent,100));setVisibility(GONE);
    }
    private GradientDrawable background(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(org.telegram.messenger.AndroidUtilities.dp(radius));return d;}
    private TextView text(){TextView t=new TextView(getContext());t.setTextColor(ink);t.setTextSize(15);t.setTypeface(org.telegram.messenger.AndroidUtilities.bold());t.setSingleLine(true);return t;}
    private ImageView icon(int id,String name,Runnable action){
        ImageView v=new ImageView(getContext());v.setImageDrawable(new tw.nekomimi.nekogram.ui.icons.IconsResources(getResources()).getDrawable(id));v.setColorFilter(ink);v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);int pad=org.telegram.messenger.AndroidUtilities.dp(12);v.setPadding(pad,pad,pad,pad);v.setContentDescription(name);v.setOnClickListener(w->action.run());addView(v);app.exteraless.appearance.MaterialMotion.applyPress(v,.93f,1f);return v;
    }
    void bind(ImageView flash,ImageView flip,Glass glass,boolean resume){
        nativeFlash=flash;nativeFlip=flip;frozen=false;transitioning=resume;returning=resume;started=transitionStart=SystemClock.uptimeMillis();expanded=false;open=0;selectionStart=0;selectorDeadline=0;setVisibility(VISIBLE);
        for(ImageView v:opt)v.setBackground(glass.forView(v,31));
        bin.setBackground(glass.forView(bin,24));pause.setBackground(glass.forView(pause,31));shapes.setBackground(glass.forView(shapes,31));timeBar.setBackground(glass.forView(timeBar,24));shapes.setEnabled(true);
    }
    void unbind(){nativeFlash=nativeFlip=null;setVisibility(GONE);frozen=true;transitioning=false;closeShapes();}
    void inset(int value){if(inset!=value){inset=value;requestLayout();}}
    void freeze(){if(!frozen){frozen=true;returning=false;transitioning=true;transitionStart=SystemClock.uptimeMillis();closeShapes();
        for(ImageView v:opt)v.setEnabled(false);send.setEnabled(false);pause.setEnabled(false);cancel.setEnabled(false);shapes.setEnabled(false);invalidate();}}
    void update(){
        boolean locked=host.isRecordLocked();String time="●  "+host.roundRecorderTimerText(host.roundRecorderElapsed());
        if(!time.contentEquals(timer.getText()))timer.setText(time);
        String label=locked?tr("Отмена","Cancel"):tr("← Влево — отмена","← Slide to cancel");
        if(!label.contentEquals(cancel.getText()))cancel.setText(label);cancel.setEnabled(!frozen&&locked&&host.canCancelRoundRecorderPanel());pause.setEnabled(!frozen&&(!locked||host.canPauseRoundRecorderPanel()));
        if(locked!=lastLocked){lastLocked=locked;pause.setImageResource(locked?R.drawable.baseline_pause_24:R.drawable.menu_unlock);pause.setContentDescription(locked?tr("Пауза","Pause"):tr("Зафиксировать запись","Lock recording"));}
        send.setEnabled(!frozen&&locked&&host.canSendRoundRecorderPanel());
        opt[0].setEnabled(!frozen&&nativeFlash!=null&&nativeFlash.isEnabled()&&nativeFlash.getVisibility()==VISIBLE);
        opt[1].setEnabled(!frozen&&nativeFlip!=null&&nativeFlip.isEnabled()&&nativeFlip.getVisibility()==VISIBLE);
        opt[2].setEnabled(!frozen&&locked&&host.canUseRoundRecorderOnce());opt[2].setVisibility(host.canUseRoundRecorderOnce()?VISIBLE:INVISIBLE);opt[2].setColorFilter(host.isVoiceOnce()?accent:ink);
        shapes.setEnabled(!frozen);invalidate();
    }
    private boolean lastLocked=true;
    private void closeShapes(){setExpanded(false);}
    private void setExpanded(boolean value){if(expanded==value)return;expanded=value;startOpen=open;selectionStart=SystemClock.uptimeMillis();selectorDeadline=value?selectionStart+4000:0;invalidate();}
    private float u(){return getWidth()/440f;}
    private void place(View v,float x,float y,float w,float h){float u=u();int ww=Math.max(0,Math.round(w*u)),hh=Math.max(0,Math.round(h*u));int l=Math.round((x-w/2)*u),top=Math.round(y-hh/2f);
        if(v.getMeasuredWidth()!=ww||v.getMeasuredHeight()!=hh)v.measure(MeasureSpec.makeMeasureSpec(ww,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(hh,MeasureSpec.EXACTLY));v.layout(l,top,l+ww,top+hh);}
    @Override protected void onMeasure(int w,int h){setMeasuredDimension(MeasureSpec.getSize(w),MeasureSpec.getSize(h));}
    @Override protected void onLayout(boolean c,int l,int t,int r,int b){layoutAt(SystemClock.uptimeMillis());}
    private void layoutAt(long now){
        if(getWidth()<=0)return;if(expanded&&selectorDeadline>0&&now>selectorDeadline&&!shapes.choosing)setExpanded(false);float u=u(),bottom=getHeight()-inset,row=bottom-170*u,low=bottom-55.3f*u,elapsed=(now-transitionStart)/1000f;
        if(transitioning&&elapsed>.82f)transitioning=false;
        if (!app.exteraless.appearance.MaterialMotion.enabled()) {transitioning=false;selectionStart=0;open=expanded?1:0;}
        float k=transitioning?(float)ZentibaRoundGeometry.drop(elapsed,!returning):(frozen?1:0);
        k=Math.max(0,Math.min(1,k));float y=row+(low-row)*k,r=31-7.25f*k;
        if(selectionStart!=0){double q=ZentibaRoundGeometry.selector((now-selectionStart)/1000.0,expanded);open=expanded?startOpen+(1-startOpen)*(float)q:startOpen*(float)q;if(now-selectionStart>800){open=expanded?1:0;selectionStart=0;}}
        float p=Math.max(0,Math.min(1,open)),room=141.3f*p;
        for(int i=0;i<4;i++){float q=transitioning?(float)ZentibaRoundGeometry.rowCollapse(i,elapsed,!returning):(frozen?1:0);
            float home=(float)ZentibaRoundGeometry.ROW[i]-(i<3?Math.min(room,(float)ZentibaRoundGeometry.ROW[i]-31):room/2);float x=home+(54.5f-home)*q;
            View v=i==3?shapes:opt[i];place(v,x,y,i==3?2*r+room*(1-k):2*r,2*r);
            v.setAlpha((i<3?Math.max(0,1-p*1.6f):1)*Math.max(0,1-k*1.3f));}
        place(timeBar,221+28*k,low,381-57*k,47.4f);place(bin,54.5f,y,47.5f,47.5f);bin.setAlpha(Math.max(0,Math.min(1,(k-.15f)*1.6f)));
        place(timer,104+28*k,low,136,47.4f);timer.setAlpha(Math.max(0,1-k*1.3f));place(cancel,221,low,124,47.4f);cancel.setAlpha(Math.max(0,1-k*1.3f));
        place(pause,381+7*k,row+(bottom-121.5f*u-row)*k,62-14.5f*k,62-14.5f*k);place(send,388-2.3f*k,low,106-62.5f*k,106-67.3f*k);
        if(!frozen){float enter=!app.exteraless.appearance.MaterialMotion.enabled()?1f:(float)ZentibaRoundGeometry.spring(0,0,1,(now-started)/1000.0,.29,.99)[0];setTranslationY((1-enter)*12*u);}
        if(transitioning||selectionStart!=0||now-started<450)postInvalidateOnAnimation();
        else if(expanded&&selectorDeadline>now)postInvalidateDelayed(selectorDeadline-now+16);
    }
    @Override protected void dispatchDraw(Canvas canvas){layoutAt(SystemClock.uptimeMillis());super.dispatchDraw(canvas);}
    boolean hit(float x,float y){
        if(frozen)return false;y-=getTranslationY();
        for(View v:new View[]{opt[0],opt[1],opt[2],shapes,pause,cancel,send})
            if(v.getVisibility()==VISIBLE&&v.getAlpha()>.15f&&v.isEnabled()&&x>=v.getLeft()&&x<v.getRight()&&y>=v.getTop()&&y<v.getBottom())return true;
        return false;
    }
    private final class ShapeRail extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final Path path=new Path();
        private int over=-1;private boolean choosing;
        ShapeRail(Context c){super(c);setClickable(true);setFocusable(true);setContentDescription(tr("Форма видеокружка","Video message shape"));}
        private int index(float x){return Math.max(0,Math.min(3,(int)(x*4/getWidth())));}
        @Override public boolean onTouchEvent(MotionEvent e){
            if(!isEnabled())return false;
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:choosing=expanded;if(!choosing)setExpanded(true);else over=index(e.getX());invalidate();return true;
                case MotionEvent.ACTION_MOVE:if(choosing){int q=index(e.getX());if(q!=over){over=q;performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);invalidate();}}return true;
                case MotionEvent.ACTION_UP:if(choosing&&over>=0){shapeAction.accept(over);setExpanded(false);}over=-1;choosing=false;super.performClick();invalidate();return true;
                case MotionEvent.ACTION_CANCEL:choosing=false;over=-1;invalidate();return true;
            }return true;
        }
        @Override public boolean performClick(){if(!expanded)setExpanded(true);else{shapeAction.accept((visual.selected()+1)%4);setExpanded(false);}return super.performClick();}
        @Override protected void onDraw(Canvas c){
            float width=getWidth(),height=getHeight(),r=height*.24f,q=Math.max(0,Math.min(1,open));
            for(int i=0;i<4;i++){boolean selected=i==visual.selected(),highlight=i==over;float alpha=selected?1:q;if(alpha<.01f)continue;
                float x=width/2+(width*(i+.5f)/4-width/2)*q;visual.outline(path,ZentibaRoundGeometry.coefficients(i),x,height/2,r*(highlight?1.13f:1));
                p.setStyle(selected||highlight?Paint.Style.FILL:Paint.Style.STROKE);p.setStrokeWidth(Math.max(1.5f,height*.035f));p.setColor(selected||highlight?accent:ink);p.setAlpha(Math.round(alpha*255));c.drawPath(path,p);}
        }
    }
}
