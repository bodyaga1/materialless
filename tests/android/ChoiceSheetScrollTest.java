import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.core.graphics.ColorUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

public class ChoiceSheetScrollTest extends Instrumentation {
    public static class Host extends Activity {}
    private int checks;
    private static boolean russian;
    static class AndroidUtilities {
        static float density=1f;
        static Typeface medium,regular;
        static Typeface bold(){return medium;}
        static Typeface regular(){return regular;}
        static float getPixelsInCM(float cm,boolean x){return 160*density*cm/2.54f;}
        // DENSITY
    }
    static int dp(float x){return AndroidUtilities.dp(x);}
    static class Theme {static class ResourcesProvider{}}
    static class R {static class string {static final int Cancel=1;}}
    static class LocaleController {static String getString(int n){return russian?"Отмена":"Cancel";}}
    static class LayoutHelper {
        static LinearLayout.LayoutParams createLinear(int w,int h,int l,int t,int r,int b){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));
            lp.setMargins(dp(l),dp(t),dp(r),dp(b));return lp;
        }
    }
    static class ExpressiveStyle {
        final int primary=0xffffb892,surface=0xff30241f,text=0xffffe6d8;
        ExpressiveStyle(Theme.ResourcesProvider provider){}
        // STYLE_HELPERS
    }
    static class ViewCompat {static final int SCROLL_AXIS_VERTICAL=View.SCROLL_AXIS_VERTICAL;}
    static class ParentHelper {
        int accepted,stopped;
        void onNestedScrollAccepted(View c,View t,int axes){accepted++;}
        void onStopNestedScroll(View t){stopped++;}
    }

    /** Synthetic vertical host. No real BottomSheet window, no animator or swipe-back machinery. */
    static class ExpressiveActionSheet extends FrameLayout {
        final ExpressiveStyle colors;
        final FrameLayout containerView;
        final View container=this;
        final LinearLayout card;
        final ScrollView scroll;
        final ParentHelper nestedScrollingParentHelper=new ParentHelper();
        View nestedScrollChild;
        boolean dismissed,allowNestedScroll=true,canDismissWithSwipe=true,disableScroll,
                maybeStartTracking,startedTracking,allowCustomAnimation=true,useFastDismiss;
        int startedTrackingX,startedTrackingY,startedTrackingPointerId=-1;
        final int touchSlop;
        float y;
        ExpressiveActionSheet(Context context,Theme.ResourcesProvider provider,CharSequence title){
            super(context);
            colors=new ExpressiveStyle(provider);
            touchSlop=ViewConfiguration.get(context).getScaledTouchSlop();
            containerView=new FrameLayout(context);
            addView(containerView,new FrameLayout.LayoutParams(-1,-1));
            // CONTENT
        }
        void setCustomView(View view){containerView.addView(view,new FrameLayout.LayoutParams(-1,-1));}
        boolean isDismissed(){return dismissed;}
        void dismiss(){dismissed=true;}
        boolean canDismissWithSwipe(){return canDismissWithSwipe;}
        void setCanDismissWithSwipe(boolean value){canDismissWithSwipe=value;}
        boolean canSwipeToBack(MotionEvent ev){return false;}
        boolean onScrollUp(float translationY){return false;}
        void onContainerViewTranslation(){}
        void cancelCurrentAnimation(){}
        // POLICIES
        // ADD_CONTENT
        // INTERCEPT
        // NESTED
        boolean processTouchEvent(MotionEvent ev,boolean intercept){
            if(dismissed)return false;
            if(ev!=null&&ev.getActionMasked()==MotionEvent.ACTION_DOWN){
                startedTrackingX=(int)ev.getX();startedTrackingY=(int)ev.getY();
                startedTrackingPointerId=ev.getPointerId(0);maybeStartTracking=true;startedTracking=false;y=0;
            }else if(canDismissWithSwipe()&&ev!=null&&ev.getActionMasked()==MotionEvent.ACTION_MOVE&&ev.getPointerId(0)==startedTrackingPointerId){
                float dx=Math.abs((int)(ev.getX()-startedTrackingX));
                float dy=(int)ev.getY()-startedTrackingY;
                boolean canScrollUp=onScrollUp(y+dy);
                // CLAIM
            }else if(ev==null||ev.getActionMasked()==MotionEvent.ACTION_UP||ev.getActionMasked()==MotionEvent.ACTION_CANCEL){
                if(startedTracking||y>0)checkDismiss(0,0);
                maybeStartTracking=startedTracking=false;startedTrackingPointerId=-1;
            }
            // RETURN_GATE
        }
        @Override public boolean onTouchEvent(MotionEvent event){return processTouchEvent(event,false);}
        @Override public void requestDisallowInterceptTouchEvent(boolean disallowIntercept){
            if(maybeStartTracking&&!startedTracking)onTouchEvent(null);
            super.requestDisallowInterceptTouchEvent(disallowIntercept);
        }
        void checkDismiss(float velX,float velY){
            // DISMISS_DECISION
            else {containerView.setTranslationY(0);y=0;}
        }
    }
    // CREATE

    private void check(boolean ok,String message){if(!ok)throw new AssertionError(message);checks++;}
    private ExpressiveActionSheet sheet(Context context,int count,List<Integer> choices){
        String[] names=russian?new String[]{"Мягкое","Обычное","Сильное"}:new String[]{"Soft","Normal","Strong"};
        return create(context,new Theme.ResourcesProvider(),russian?"Интенсивность размытия в движении":"Motion blur intensity",
                java.util.Arrays.copyOf(names,count),1,choices::add);
    }
    private void attach(Host host,ExpressiveActionSheet sheet,int height){
        FrameLayout root=new FrameLayout(host);host.setContentView(root);
        root.addView(sheet,new FrameLayout.LayoutParams(dp(320),dp(height)));
        layout(sheet,height);
        check(sheet.isAttachedToWindow(),"fixture sheet not attached");
    }
    private void layout(ExpressiveActionSheet sheet,int height){
        sheet.measure(View.MeasureSpec.makeMeasureSpec(dp(320),View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(dp(height),View.MeasureSpec.EXACTLY));
        sheet.layout(0,0,sheet.getMeasuredWidth(),sheet.getMeasuredHeight());
        check(sheet.scroll.getHeight()==dp(height),"fixture viewport not measured");
    }
    private void event(ExpressiveActionSheet sheet,long down,long time,int action,float y){
        MotionEvent e=MotionEvent.obtain(down,time,action,dp(160),y,0);
        try{sheet.dispatchTouchEvent(e);}finally{e.recycle();}
    }
    private void drag(ExpressiveActionSheet sheet,float startY,int travel){
        long down=SystemClock.uptimeMillis();
        event(sheet,down,down,MotionEvent.ACTION_DOWN,startY);
        for(int i=1;i<=16;i++)event(sheet,down,down+i*40L,MotionEvent.ACTION_MOVE,startY+dp(travel)*i/16f);
        event(sheet,down,down+950,MotionEvent.ACTION_UP,startY+dp(travel));
    }
    /** Return a DOWN coordinate in a real visible option row, leaving room for the whole drag. */
    private float clickableDragY(ExpressiveActionSheet sheet,View row,int travel){
        if(!(row instanceof TextView)||!row.isClickable()||!row.isEnabled()||row.getVisibility()!=View.VISIBLE) return Float.NaN;
        float viewportX=sheet.containerView.getX()+sheet.scroll.getX();
        float viewportY=sheet.containerView.getY()+sheet.scroll.getY();
        float rowX=viewportX+sheet.card.getX()+row.getX()-sheet.scroll.getScrollX();
        float rowY=viewportY+sheet.card.getY()+row.getY()-sheet.scroll.getScrollY();
        float x=dp(160);
        if(x<=rowX||x>=rowX+row.getWidth()||x<=viewportX||x>=viewportX+sheet.scroll.getWidth()) return Float.NaN;
        float lo=Math.max(rowY,viewportY)+dp(2);
        float hi=Math.min(rowY+row.getHeight(),viewportY+sheet.scroll.getHeight()-dp(travel))-dp(2);
        if(hi<lo) return Float.NaN;
        float y=Math.min(lo+dp(10),hi);
        check(y>rowY&&y<rowY+row.getHeight()&&y+dp(travel)<viewportY+sheet.scroll.getHeight(),
                "measured click target or drag path left viewport");
        return y;
    }
    private float visibleClickableDragStart(ExpressiveActionSheet sheet,int travel){
        // Exclude the final Cancel row as well as the nonclickable title.
        for(int i=0;i<sheet.card.getChildCount()-1;i++){
            float y=clickableDragY(sheet,sheet.card.getChildAt(i),travel);
            if(!Float.isNaN(y))return y;
        }
        throw new AssertionError("no visible clickable option with room for "+travel+"dp drag");
    }
    private float putClickableRowInViewport(ExpressiveActionSheet sheet){
        int max=sheet.card.getHeight()-sheet.scroll.getHeight();
        check(max>=dp(56),"not a real overflowing native ScrollView fixture");
        for(int i=0;i<sheet.card.getChildCount()-1;i++){
            View row=sheet.card.getChildAt(i);
            if(!row.isClickable())continue;
            int scrollY=Math.min(max,Math.max(dp(56),row.getTop()-dp(20)));
            sheet.scroll.scrollTo(0,scrollY);
            check(sheet.scroll.getScrollY()==scrollY,"fixture could not place clickable row in view");
            float y=clickableDragY(sheet,row,36);
            if(!Float.isNaN(y))return y;
        }
        throw new AssertionError("no visible clickable option for return drag");
    }
    private void exercise(Host host){
        for(float scale:new float[]{1f,2f})for(boolean ru:new boolean[]{false,true}){
            russian=ru;
            Configuration cfg=new Configuration(host.getResources().getConfiguration());
            cfg.densityDpi=160;cfg.fontScale=scale;cfg.setLocale(ru?Locale.forLanguageTag("ru"):Locale.US);
            Context context=new ContextThemeWrapper(host.createConfigurationContext(cfg),android.R.style.Theme_Material_Light_NoActionBar);
            AndroidUtilities.density=context.getResources().getDisplayMetrics().density;
            AndroidUtilities.medium=Typeface.createFromAsset(context.getAssets(),"fonts/rmedium.ttf");
            AndroidUtilities.regular=Typeface.createFromAsset(context.getAssets(),"fonts/rregular.ttf");
            List<Integer> chosen=new ArrayList<>();
            var p=sheet(context,3,chosen);attach(host,p,220);
            float start=putClickableRowInViewport(p);int before=p.scroll.getScrollY();
            check(p.canDismissWithSwipe(),"changed default before initial touch");
            drag(p,start,36);
            check(!p.dismissed&&p.scroll.getScrollY()<before&&p.scroll.getScrollY()>=0,
                    "clickable-child return drag did not scroll toward earlier choices font="+scale+" ru="+ru);
            check(p.containerView.getTranslationY()==0&&p.nestedScrollingParentHelper.accepted>0&&chosen.isEmpty(),
                    "consumed native drag moved sheet or chose an item");
            // New DOWN after viewport growth returns to direct ownership.
            layout(p,900);
            check(p.card.getHeight()==p.scroll.getHeight(),"font-specific fitting viewport expected");
            int nestedBefore=p.nestedScrollingParentHelper.accepted;
            p.scroll.scrollTo(0,0);
            drag(p,visibleClickableDragStart(p,120),120);
            check(p.dismissed&&p.canDismissWithSwipe()&&p.nestedScrollingParentHelper.accepted==nestedBefore&&chosen.isEmpty(),
                    "fitting chooser failed direct swipe after resize");

            var q=sheet(context,3,chosen);attach(host,q,900);
            check(q.card.getHeight()==q.scroll.getHeight(),"initial fit expected");
            long down=SystemClock.uptimeMillis();
            float resizeDown=visibleClickableDragStart(q,0);
            event(q,down,down,MotionEvent.ACTION_DOWN,resizeDown);
            layout(q,220);
            // Do not change ownership mid-pointer, only next DOWN.
            check(q.canDismissWithSwipe(),"resize changed ownership during an existing DOWN");
            event(q,down,down+50,MotionEvent.ACTION_CANCEL,resizeDown);
            start=putClickableRowInViewport(q);before=q.scroll.getScrollY();
            drag(q,start,36);
            check(!q.dismissed&&!q.canDismissWithSwipe()&&q.scroll.getScrollY()<before,"fit-to-overflow return drag failed");
            q.scroll.scrollTo(0,0);
            drag(q,dp(30),140);
            check(q.dismissed&&chosen.isEmpty(),"overflow at top failed nested unconsumed dismissal");

            var s=sheet(context,2,chosen);attach(host,s,900);
            check(s.card.getHeight()==s.scroll.getHeight(),"short sheet did not fit");
            drag(s,visibleClickableDragStart(s,120),120);
            check(s.dismissed&&s.canDismissWithSwipe()&&chosen.isEmpty(),"short sheet direct swipe lost");

            // Native TextView callback behavior (performClick, not synthesized tap timing).
            var selectedSheet=sheet(context,3,chosen);attach(host,selectedSheet,900);
            View firstOption=selectedSheet.card.getChildAt(1);
            check(!Float.isNaN(clickableDragY(selectedSheet,firstOption,0))&&firstOption.performClick(),
                    "native visible choice click was not handled");
            check(selectedSheet.dismissed&&chosen.equals(List.of(0)),"native choice did not apply once");
            firstOption.performClick();
            check(chosen.equals(List.of(0)),"dismissed native choice applied twice");
            chosen.clear();
            var cancelSheet=sheet(context,3,chosen);attach(host,cancelSheet,900);
            View cancel=cancelSheet.card.getChildAt(cancelSheet.card.getChildCount()-1);
            check(!Float.isNaN(clickableDragY(cancelSheet,cancel,0))&&cancel.performClick()
                    &&cancelSheet.dismissed&&chosen.isEmpty(),"native Cancel selected an action or did not dismiss");
        }
    }

    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        Bundle report=new Bundle();final Throwable[] error={null};Host host=null;
        try{
            host=(Host)startActivitySync(new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            final Host attached=host;
            runOnMainSync(()->{try{exercise(attached);}catch(Throwable e){error[0]=e;}});
        }catch(Throwable e){error[0]=e;}
        finally{if(host!=null){final Host attached=host;runOnMainSync(attached::finish);}}
        report.putString("stream",error[0]==null?checks+" Android choice sheet scroll checks passed\n":android.util.Log.getStackTraceString(error[0]));
        finish(error[0]==null?-1:0,report);
    }
}
