import android.app.Instrumentation;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.Layout;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;
import java.util.ArrayList;
import java.util.Locale;

public class SectionAnimationTest extends Instrumentation {
    private int checks, cases;
    private static boolean russian, rtl;

    private static class AndroidUtilities {
        static float density;
        static Typeface medium, regular;
        static Typeface bold() { return medium; }
        static Typeface regular() { return regular; }
        // DENSITY
        // LERP
    }
    private static int dp(float value) { return AndroidUtilities.dp(value); }
    private static String tr(String ru, String en) { return russian ? ru : en; }

    private static class ExpressiveStyle {
        // Synthetic fixed palette; the actual text, shape, ripple and ink helpers follow.
        final int canvas=0xff1a1512, surface=0xff30241f, hero=0xff4b3329;
        final int text=0xffffe6d8, secondary=0xffd0b6aa, primary=0xffffb892;
        // STYLE_HELPERS
    }
    private static class BuiltInFeatures {
        static final String SPRING_NAVIGATION="fixture-spring";
        static int writes;
        static void setBool(String key, boolean value) {
            if (!key.equals(SPRING_NAVIGATION) || !value) throw new AssertionError("Unexpected feature change");
            writes++;
        }
    }
    private static class SectionMotion {
        // MOTION_CONSTANTS
        // OPTIONS
        // PRESET
        static Options selected;
        static int writes;
        static Options current() { return selected; }
        static void save(Options value) { selected=value; writes++; }
    }
    // Slider fixture only supplies the refresh visibility endpoints, not slider rendering.
    private static class AnimationSlider extends View {
        AnimationSlider(Context context) { super(context); }
        void refresh() {}
    }
    private static class Probe {
        final TextView[] presets=new TextView[4];
        final ExpressiveStyle colors=new ExpressiveStyle();
        AnimationSlider duration, distance;
        LinearLayout content;
        View previewPage;
        int plays;

        void build(Context context){
            duration=new AnimationSlider(context);
            distance=new AnimationSlider(context);
            // CONTENT
            content.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
            content.setBackgroundColor(colors.canvas);
            // STAGE_AND_PRESETS
            refresh();
        }
        // BUTTON
        // REFRESH
        // PRESET_ROW
        // The real preset callbacks and refresh run; no live animator or fragment lifecycle.
        void play() { plays++; }
    }

    // Exercise the real collector's flattening rule without constructing the full Telegram scroll view.
    private static final class SectionCollector {
        final ArrayList<View> children=new ArrayList<>();
        final ViewGroup contentView;
        SectionCollector(ViewGroup contentView) { this.contentView=contentView; }
        // GATHER
    }

    private void check(boolean ok,String message) {
        if(!ok) throw new AssertionError(message);
        checks++;
    }

    private void layout(Probe p,int screenWidth) {
        p.content.measure(View.MeasureSpec.makeMeasureSpec(dp(screenWidth),View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        p.content.layout(0,0,p.content.getMeasuredWidth(),p.content.getMeasuredHeight());
    }

    private void textFits(TextView v,String name){
        Layout text=v.getLayout();
        int innerWidth=v.getWidth()-v.getCompoundPaddingLeft()-v.getCompoundPaddingRight();
        int innerHeight=v.getHeight()-v.getCompoundPaddingTop()-v.getCompoundPaddingBottom();
        check(text!=null&&text.getLineCount()>0,"missing native layout "+name);
        int last=text.getLineCount()-1;
        check(text.getLineEnd(last)==v.getText().length(),"text omitted "+name);
        check(text.getHeight()<=innerHeight,"vertical clipping "+name+" "+text.getHeight()+">"+innerHeight);
        for(int i=0;i<=last;i++){
            check(text.getEllipsisCount(i)==0,"ellipsis "+name);
            check(text.getLineMax(i)<=innerWidth+1f,"horizontal clipping "+name);
        }
    }

    private void verify(Probe p,int screenWidth,float scale,String description){
        layout(p,screenWidth);
        String name=description+" "+screenWidth+"dp";
        int width=dp(screenWidth)-2*dp(14);
        check(p.content.getChildCount()==5,"control count "+name);
        check(p.content.getWidth()==dp(screenWidth),"content width "+name);
        View stageView=p.content.getChildAt(0);
        check(stageView instanceof FrameLayout&&stageView.getClipToOutline(),"rounded atomic stage "+name);
        FrameLayout stage=(FrameLayout)stageView;
        check(stage.getChildCount()==1&&stage.getChildAt(0) instanceof LinearLayout,"missing intrinsic preview stack "+name);
        LinearLayout stack=(LinearLayout)stage.getChildAt(0);
        check(stack.getOrientation()==LinearLayout.VERTICAL&&stack.getChildCount()==2,"preview stack order "+name);
        TextView header=(TextView)stack.getChildAt(0), foreground=(TextView)stack.getChildAt(1);
        check(foreground==p.previewPage,"preview page replaced "+name);
        check(stage.getWidth()==width&&stage.getHeight()>=dp(144),"stage bounds "+name);
        check(stack.getLeft()==0&&stack.getTop()==0&&stack.getWidth()==stage.getWidth()
                &&stack.getHeight()==stage.getHeight(),"stack no longer fills rounded stage "+name);
        check(header.getLeft()==0&&header.getTop()==0&&header.getWidth()==width&&header.getHeight()>=dp(36),"header bounds "+name);
        check(foreground.getLeft()==dp(14)&&foreground.getRight()==width-dp(14)
                &&foreground.getTop()==header.getBottom()+dp(46)-dp(36)
                &&foreground.getBottom()==stage.getHeight()-dp(14),"panel margins "+name);
        check(foreground.getHeight()>=dp(144)-dp(46)-dp(14),"panel minimum "+name);
        textFits(header,"heading "+name);textFits(foreground,"panel "+name);
        if(scale==1f) check(stage.getHeight()==dp(144)&&foreground.getTop()==dp(46)
                &&foreground.getHeight()==dp(144)-dp(46)-dp(14),"normal preview geometry changed "+name);
        // Actual Options.apply and actual gatherChildren; this is a collector check, not an ancestor drawing test.
        SectionCollector collector=new SectionCollector(p.content);
        for(int style:new int[]{SectionMotion.RISE,SectionMotion.SLIDE,SectionMotion.FADE,SectionMotion.INSTANT})
            for(float phase:new float[]{0f,.25f,.75f,1f}){
                SectionMotion.preset(style).apply(foreground,phase);
                collector.children.clear();
                collector.gatherChildren(p.content,0,0);
                check(collector.children.contains(stage)&&!collector.children.contains(stack)
                        &&!collector.children.contains(header)&&!collector.children.contains(foreground),
                        "moving preview descendant leaked into section surfaces "+name+" style="+style+" phase="+phase);
            }
        SectionMotion.preset(SectionMotion.INSTANT).apply(foreground,1f);

        TextView replay=(TextView)p.content.getChildAt(1);
        textFits(replay,"replay "+name);
        check(replay.getWidth()==width&&replay.getHeight()>=dp(50)&&replay.isClickable(),"replay touch target "+name);
        TextView heading=(TextView)p.content.getChildAt(2);
        textFits(heading,"presets heading "+name);
        for(int r=0;r<2;r++){
            ViewGroup row=(ViewGroup)p.content.getChildAt(3+r);
            TextView a=p.presets[2*r],b=p.presets[2*r+1];
            check(row.getWidth()==width&&row.getChildCount()==2&&row.getChildAt(0)==a&&row.getChildAt(1)==b,
                    "row size/order/identity "+name);
            check(row.getLayoutDirection()==(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR),"row direction "+name);
            int required=dp(48);
            for(TextView v:new TextView[]{a,b}){
                textFits(v,v.getText()+" "+name);
                check(v.getWidth()>=dp(48)&&v.getHeight()>=dp(54)&&v.isClickable(),"preset target "+v.getText()+" "+name);
                check(v.getLeft()>=0&&v.getRight()<=width&&v.getTop()>=0&&v.getBottom()<=row.getHeight(),"preset bounds "+name);
                required=Math.max(required,(int)Math.ceil(Layout.getDesiredWidth(v.getText(),v.getPaint()))
                        +v.getCompoundPaddingLeft()+v.getCompoundPaddingRight());
            }
            int gap=dp(8);
            boolean stacked=width<2*required+gap;
            if(stacked){
                check(a.getLeft()==0&&b.getLeft()==0&&a.getWidth()==width&&b.getWidth()==width
                        &&a.getTop()==0&&b.getTop()==a.getBottom()+gap&&b.getBottom()==row.getHeight(),"stacked gap/order "+name);
            }else{
                check(a.getTop()==0&&b.getTop()==0&&a.getBottom()==row.getHeight()&&b.getBottom()==row.getHeight()
                        &&(rtl?a.getLeft()-b.getRight():b.getLeft()-a.getRight())==gap
                        &&(rtl?a.getRight()==width&&b.getLeft()==0:a.getLeft()==0&&b.getRight()==width)
                        &&Math.abs(a.getWidth()-b.getWidth())<=1,"two-column gap/height/order "+name);
                check(a.getLayout().getLineCount()==1&&b.getLayout().getLineCount()==1,"unexpected wrap "+name);
            }
        }
        int prior=p.plays,writes=SectionMotion.writes,enabled=BuiltInFeatures.writes,selected=SectionMotion.current().style();
        check(replay.performClick()&&p.plays==prior+1&&SectionMotion.writes==writes
                &&BuiltInFeatures.writes==enabled&&SectionMotion.current().style()==selected,"replay callback "+name);
        for(int i=0;i<p.presets.length;i++){
            prior=p.plays;writes=SectionMotion.writes;enabled=BuiltInFeatures.writes;
            check(p.presets[i].performClick()&&p.plays==prior+1&&SectionMotion.writes==writes+1
                    &&BuiltInFeatures.writes==enabled+1&&SectionMotion.current().style()==i,"preset callback "+i+" "+name);
            for(int j=0;j<p.presets.length;j++) check(p.presets[j].isSelected()==(i==j),"wrong selected preset "+j+" "+name);
        }
        cases++;
    }

    private void save(Probe p,String name){
        Bitmap bitmap=Bitmap.createBitmap(p.content.getWidth(),p.content.getHeight(),Bitmap.Config.ARGB_8888);
        try(var output=getTargetContext().openFileOutput(name+".png",0)){
            p.content.draw(new Canvas(bitmap));
            if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,output)) throw new AssertionError("PNG encoding failed");
        }catch(Exception e){throw new AssertionError(e);}
        finally{bitmap.recycle();}
    }

    private void exercise(){
        for(int dpi:new int[]{160,240,320,420,480})for(float scale:new float[]{1f,2f})
            for(boolean ru:new boolean[]{false,true})for(boolean direction:new boolean[]{false,true}){
                Configuration cfg=new Configuration(getTargetContext().getResources().getConfiguration());
                cfg.densityDpi=dpi;cfg.fontScale=scale;
                cfg.setLocale(ru?Locale.forLanguageTag("ru"):Locale.US);
                cfg.setLayoutDirection(direction?Locale.forLanguageTag("ar"):Locale.US);
                Context context=new ContextThemeWrapper(getTargetContext().createConfigurationContext(cfg),
                        android.R.style.Theme_Material_Light_NoActionBar);
                check(context.getResources().getDisplayMetrics().densityDpi==dpi,"fixture density not applied");
                check(Math.abs(context.getResources().getConfiguration().fontScale-scale)<.001f,"fixture font scale not applied");
                AndroidUtilities.density=context.getResources().getDisplayMetrics().density;
                AndroidUtilities.medium=Typeface.createFromAsset(context.getAssets(),"fonts/rmedium.ttf");
                AndroidUtilities.regular=Typeface.createFromAsset(context.getAssets(),"fonts/rregular.ttf");
                russian=ru;rtl=direction;
                SectionMotion.selected=SectionMotion.preset(SectionMotion.RISE);
                SectionMotion.writes=BuiltInFeatures.writes=0;
                Probe p=new Probe();p.build(context);
                String desc="dpi="+dpi+" font="+scale+" ru="+ru+" rtl="+direction;
                for(int width:new int[]{280,360,411,280}){
                    verify(p,width,scale,desc);
                    if(dpi==160&&scale==2f&&width==280&&ru&&!direction){
                        p.presets[0].performClick();layout(p,width);save(p,"section-280-ru-large");
                    }
                    if(dpi==420&&scale==1f&&width==411&&!ru&&direction){
                        p.presets[1].performClick();layout(p,width);save(p,"section-411-en-rtl-normal");
                    }
                }
            }
    }

    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        Bundle report=new Bundle();final Throwable[] error={null};
        runOnMainSync(()->{try{exercise();}catch(Throwable e){error[0]=e;}});
        report.putString("stream",error[0]==null?checks+" Android section animation checks passed ("+cases+" offscreen measure/layout cases)\n"
                :android.util.Log.getStackTraceString(error[0]));
        finish(error[0]==null?-1:0,report);
    }
}
