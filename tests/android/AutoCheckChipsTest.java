import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Layout;
import android.text.TextUtils;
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

public class AutoCheckChipsTest extends Instrumentation {
    private int checks, cases;
    private static class AndroidUtilities {
        static float density;
        static Typeface medium, regular;
        static Typeface bold() { return medium; }
        static Typeface regular() { return regular; }
        // DENSITY
    }
    private static class LocaleController {
        static boolean isRTL, russian;
    }
    private static class FloatingDockConfig {
        static String tr(String ru, String en) { return LocaleController.russian ? ru : en; }
    }
    private static class MaterialMotion {
        // Reduced-motion layout fixture: preserve production pressCard's no-motion result.
        static void pressCard(View view, boolean passive) {
            view.setStateListAnimator(null);
            view.setScaleX(1f);
            view.setScaleY(1f);
        }
    }
    private static class GitHubUpdater {
        // HOURS
        static int value, writes;
        static int autoHours() { return value; }
        static void setAutoHours(int hours) { value=hours; writes++; }
    }
    private static class Probe {
        LinearLayout content, autoCard;
        TextView autoTitle, autoSub;
        final TextView[] chips=new TextView[GitHubUpdater.AUTO_HOURS.length];
        ViewGroup row;
        int refreshes;

        void build(Context context) {
            // CONTENT
            content.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            content.setBackgroundColor(0xfff0f3f9);
            // CARD
            row=chipRow;
            // ATTACH
            refresh();
        }
        void refresh() {
            refreshes++;
            // Synthetic theme palette; actual local auto-card refresh below.
            final boolean dark=false;
            final int surface=0xfffafbff, primary=0xff345a98, text=0xff162033, textVar=0xff46556b;
            // REFRESH
        }
        // HELPERS
        // CHIPS
    }
    private void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }
    private static int dp(float value) { return AndroidUtilities.dp(value); }

    private void layout(Probe p,int screenWidth) {
        p.content.measure(View.MeasureSpec.makeMeasureSpec(dp(screenWidth),View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        p.content.layout(0,0,p.content.getMeasuredWidth(),p.content.getMeasuredHeight());
    }
    private void verify(Probe p,int screenWidth,String description) {
        layout(p,screenWidth);
        ViewGroup row=p.row;
        TextView[] chips=p.chips;
        int width=row.getWidth(), height=row.getHeight(), gap=dp(6);
        boolean rtl=LocaleController.isRTL;
        int available=p.content.getWidth()-p.content.getPaddingLeft()-p.content.getPaddingRight()
                -p.autoCard.getPaddingLeft()-p.autoCard.getPaddingRight();
        String name=description+" "+screenWidth+"dp";
        check(width==available,"card width mismatch "+name);
        check(row.getChildCount()==chips.length,"lost choices "+name);
        check(row.getLayoutDirection()==(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR),"row direction "+name);
        int priorTop=-1, priorEdge=0, maxRequired=dp(48);
        ArrayList<Integer> counts=new ArrayList<>();
        for(int i=0;i<chips.length;i++) {
            TextView chip=chips[i];
            String label=name+" "+chip.getText();
            check(row.getChildAt(i)==chip,"child replaced/reordered "+label);
            check(chip.getWidth()>=dp(48)&&chip.getHeight()>=dp(48),"touch target "+label+" "+chip.getWidth()+"x"+chip.getHeight());
            check(chip.getLeft()>=0&&chip.getRight()<=width&&chip.getTop()>=0&&chip.getBottom()<=height,"clipped "+label);
            check(chip.isClickable()&&chip.getContentDescription()!=null&&chip.getContentDescription().length()>0,"click label "+label);
            check(chip.isSelected()==(GitHubUpdater.AUTO_HOURS[i]==GitHubUpdater.value),"selection lost "+label);
            if(priorTop!=chip.getTop()) {
                check(i==0||chip.getTop()==chips[i-1].getBottom()+gap,"row gap "+label);
                check(rtl?chip.getRight()==width:chip.getLeft()==0,"logical row start "+label);
                counts.add(1);
                priorTop=chip.getTop();
            } else {
                check((rtl?priorEdge-chip.getRight():chip.getLeft()-priorEdge)==gap,"cell gap/order "+label);
                check(chip.getBottom()==chips[i-1].getBottom(),"unequal height "+label);
                counts.set(counts.size()-1,counts.get(counts.size()-1)+1);
            }
            priorEdge=rtl?chip.getLeft():chip.getRight();
            if(i==chips.length-1||chips[i+1].getTop()!=chip.getTop()) {
                check(rtl?chip.getLeft()==0:chip.getRight()==width,"logical row end "+label);
            }
            Layout text=chip.getLayout();
            int innerWidth=chip.getWidth()-chip.getCompoundPaddingLeft()-chip.getCompoundPaddingRight();
            check(text!=null&&text.getLineCount()>0,"missing native text layout "+label);
            int last=text.getLineCount()-1;
            check(text.getLineEnd(last)==chip.getText().length(),"text omitted "+label);
            check(text.getHeight()<=chip.getHeight()-chip.getCompoundPaddingTop()-chip.getCompoundPaddingBottom(),"vertical text clipping "+label);
            for(int line=0;line<=last;line++) {
                check(text.getEllipsisCount(line)==0,"ellipsis "+label);
                check(text.getLineMax(line)<=innerWidth+1f,"horizontal text clipping "+label);
            }
            float required=Layout.getDesiredWidth(chip.getText(),chip.getPaint())+chip.getCompoundPaddingLeft()+chip.getCompoundPaddingRight();
            maxRequired=Math.max(maxRequired,(int)Math.ceil(required));
            if(width>=Math.ceil(required)) check(text.getLineCount()==1,"unnecessary wrapping "+label);
        }
        int min=counts.stream().mapToInt(Integer::intValue).min().orElse(0);
        int max=counts.stream().mapToInt(Integer::intValue).max().orElse(0);
        check(max-min<=1,"unbalanced rows "+counts+" "+name);
        boolean fitsOneRow=width>=chips.length*maxRequired+(chips.length-1)*gap;
        check((counts.size()==1)==fitsOneRow,"one-row fit changed "+name);
        for(int i=0;i<chips.length;i++) {
            int before=p.refreshes, writes=GitHubUpdater.writes;
            check(chips[i].performClick(),"click unhandled "+name);
            check(GitHubUpdater.value==GitHubUpdater.AUTO_HOURS[i]&&GitHubUpdater.writes==writes+1&&p.refreshes==before+1,
                    "frequency callback changed "+name);
            for(int j=0;j<chips.length;j++) check(chips[j].isSelected()==(i==j)&&row.getChildAt(j)==chips[j],
                    "callback replaced child or selected wrong choice "+name);
        }
        cases++;
    }
    private void save(Probe p,String name) {
        Bitmap bitmap=Bitmap.createBitmap(p.content.getWidth(),p.content.getHeight(),Bitmap.Config.ARGB_8888);
        try(var out=getTargetContext().openFileOutput(name+".png",0)) {
            p.content.draw(new Canvas(bitmap));
            if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out)) throw new AssertionError("PNG encoding failed");
        } catch(Exception error) { throw new AssertionError(error); }
        finally { bitmap.recycle(); }
    }
    private void exercise() {
        for(int dpi:new int[]{160,320,480}) for(float scale:new float[]{1f,1.3f,1.6f,2f})
            for(boolean russian:new boolean[]{false,true}) for(boolean rtl:new boolean[]{false,true}) {
                Configuration cfg=new Configuration(getTargetContext().getResources().getConfiguration());
                cfg.densityDpi=dpi;
                cfg.fontScale=scale;
                cfg.setLocale(russian?Locale.forLanguageTag("ru"):Locale.US);
                cfg.setLayoutDirection(rtl?Locale.forLanguageTag("ar"):Locale.US);
                Context context=new ContextThemeWrapper(getTargetContext().createConfigurationContext(cfg),
                        android.R.style.Theme_Material_Light_NoActionBar);
                check(context.getResources().getDisplayMetrics().densityDpi==dpi,"fixture density not applied");
                check(Math.abs(context.getResources().getConfiguration().fontScale-scale)<.001f,"fixture font scale not applied");
                AndroidUtilities.density=context.getResources().getDisplayMetrics().density;
                AndroidUtilities.medium=Typeface.createFromAsset(context.getAssets(),"fonts/rmedium.ttf");
                AndroidUtilities.regular=Typeface.createFromAsset(context.getAssets(),"fonts/rregular.ttf");
                LocaleController.russian=russian;
                LocaleController.isRTL=rtl;
                GitHubUpdater.value=6;
                GitHubUpdater.writes=0;
                Probe p=new Probe();
                p.build(context);
                String desc="dpi="+dpi+" font="+scale+" ru="+russian+" rtl="+rtl;
                for(int width:new int[]{280,320,411,280}) {
                    verify(p,width,desc);
                    if(dpi==160&&scale==2f&&russian&&!rtl&&width==280) {
                        layout(p,width);
                        save(p,"autocheck-280-ru-large");
                    }
                    if(dpi==160&&scale==1.6f&&!russian&&rtl&&width==320) {
                        layout(p,width);
                        save(p,"autocheck-320-en-rtl-large");
                    }
                }
            }
    }
    @Override public void onCreate(Bundle args) { start(); }
    @Override public void onStart() {
        Bundle report=new Bundle();
        final Throwable[] error={null};
        runOnMainSync(()->{try {exercise();} catch(Throwable e) {error[0]=e;}});
        report.putString("stream",error[0]==null?checks+" Android autocheck checks passed ("+cases+" real measure/layout cases)\n"
                :android.util.Log.getStackTraceString(error[0]));
        finish(error[0]==null?-1:0,report);
    }
}
