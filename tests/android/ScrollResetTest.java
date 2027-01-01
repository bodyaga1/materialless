import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Layout;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.view.Gravity;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import static app.materialless.scrollresettest.AndroidUtilities.dp;

class AndroidUtilities {
    static float density;
    static Typeface medium, regular;
    static Typeface bold() { return medium; }
    static Typeface regular() { return regular; }
    // EXTRACT_DP
}
class BuiltInFeatures {
    // EXTRACT_CONSTANTS
    static final LinkedHashMap<String,Integer> values = new LinkedHashMap<>();
    static final ArrayList<String> writes = new ArrayList<>();
    static void setInt(String key,int value) { values.put(key,value); writes.add(key+"="+value); }
}
class AnimationSlider {
    int refreshes;
    void refresh() { refreshes++; }
}

public class ScrollResetTest extends Instrumentation {
    final ArrayList<String> failures = new ArrayList<>();
    int passed, cases, oldLargeClips;
    void check(boolean ok,String tag) { if(ok) passed++; else if(failures.size()<100) failures.add(tag); }
    class Fixture {
        final boolean ru;
        final ExpressiveStyle colors;
        final ArrayList<AnimationSlider> refreshControls = new ArrayList<>();
        FrameLayout root;
        ScrollView scroll;
        LinearLayout content;
        TextView button;
        Fixture(Context context,boolean russian,boolean dark,boolean old) {
            ru=russian; colors=new ExpressiveStyle(dark?0xff19181b:0xfff8f6f7,0xffb36e4d);
            build(context);
            root.setLayoutDirection(context.getResources().getConfiguration().getLayoutDirection());
            // Deliberately synthetic earlier content; only the reset control is under test.
            content.addView(new View(context),new LinearLayout.LayoutParams(-1,dp(196)));
            for(int i=0;i<5;i++) refreshControls.add(new AnimationSlider());
            button=old?oldReset(context):reset(context);
        }
        String tr(String russian,String english) { return ru?russian:english; }
        void build(Context context) {
            // EXTRACT_SETUP
            this.root=root; this.scroll=scroll; this.content=content;
        }
        TextView reset(Context context) {
            // EXTRACT_RESET
            return reset;
        }
        TextView oldReset(Context context) {
            // EXTRACT_OLD_RESET
            return reset;
        }
        void layout(int width,int height) {
            root.measure(View.MeasureSpec.makeMeasureSpec(dp(width),View.MeasureSpec.EXACTLY),
              View.MeasureSpec.makeMeasureSpec(dp(height),View.MeasureSpec.EXACTLY));
            root.layout(0,0,dp(width),dp(height));
        }
    }
    static Rect bounds(View v) { return new Rect(v.getLeft(),v.getTop(),v.getRight(),v.getBottom()); }
    static Bitmap render(View v) {
        Bitmap b=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b)); return b;
    }
    boolean fullText(TextView view) {
        Layout l=view.getLayout();
        if(l==null||l.getLineCount()==0) return false;
        if(l.getLineEnd(l.getLineCount()-1)!=view.getText().length()) return false;
        if(l.getHeight()>view.getHeight()-view.getCompoundPaddingTop()-view.getCompoundPaddingBottom()) return false;
        for(int i=0;i<l.getLineCount();i++) {
            if(l.getEllipsisCount(i)!=0 || l.getLineMax(i)>l.getWidth()+1f) return false;
        }
        return true;
    }
    void callback(Fixture f,String tag) {
        BuiltInFeatures.values.clear(); BuiltInFeatures.writes.clear();
        String[] keys={BuiltInFeatures.SCROLL_APPEAR_SPEED,BuiltInFeatures.SCROLL_APPEAR_DISTANCE,
            BuiltInFeatures.SCROLL_APPEAR_SCALE,BuiltInFeatures.SCROLL_APPEAR_BOUNCE,BuiltInFeatures.SCROLL_BLUR_STRENGTH};
        int[] defaults={100,100,100,50,1};
        for(String key:keys) BuiltInFeatures.values.put(key,-1);
        check(f.button.isClickable() && f.button.performClick(),tag+" native click listener");
        ArrayList<String> expected=new ArrayList<>();
        for(int i=0;i<keys.length;i++) {
            expected.add(keys[i]+"="+defaults[i]);
            check(BuiltInFeatures.values.get(keys[i])==defaults[i],tag+" reset value "+keys[i]);
        }
        check(BuiltInFeatures.writes.equals(expected),tag+" exactly five writes/order");
        for(AnimationSlider slider:f.refreshControls) check(slider.refreshes==1,tag+" refresh once");
    }
    void exercise() {
        Context base=getTargetContext();
        AndroidUtilities.medium=Typeface.createFromAsset(base.getAssets(),"fonts/rmedium.ttf");
        AndroidUtilities.regular=Typeface.createFromAsset(base.getAssets(),"fonts/rregular.ttf");
        for(int density:new int[]{160,320}) for(float scale:new float[]{1f,1.3f,1.75f,2f})
         for(boolean ru:new boolean[]{false,true}) for(boolean dark:new boolean[]{false,true})
         for(boolean rtl:new boolean[]{false,true}) for(int width:new int[]{240,280,320,360}) {
            Configuration config=new Configuration(base.getResources().getConfiguration());
            config.densityDpi=density; config.fontScale=scale;
            config.setLocale(Locale.forLanguageTag(ru?"ru-RU":"en-US"));
            config.setLayoutDirection(Locale.forLanguageTag(rtl?"ar":"en-US"));
            Context c=base.createConfigurationContext(config);
            AndroidUtilities.density=c.getResources().getDisplayMetrics().density;
            String tag=density+"/"+scale+"/"+ru+"/"+dark+"/"+rtl+"/"+width;
            check(Math.abs(c.getResources().getConfiguration().fontScale-scale)<.01f,tag+" font configuration");
            check(c.getResources().getConfiguration().densityDpi==density,tag+" density configuration");
            Fixture f=new Fixture(c,ru,dark,false), old=new Fixture(c,ru,dark,true);
            f.layout(width,220); old.layout(width,220); cases++;
            TextView button=f.button;
            check(button.getLayoutDirection()==(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR),tag+" layout direction");
            check(button.getText().toString().equals(ru?"Сбросить параметры анимации":"Reset animation controls"),tag+" real label");
            check(Math.abs(button.getTextSize()-TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,16,c.getResources().getDisplayMetrics()))<.1f,tag+" native SP size");
            check(button.getHeight()>=dp(52),tag+" 52dp minimum");
            check(button.getLeft()==dp(14) && button.getWidth()==dp(width)-2*dp(14),tag+" actual horizontal padding");
            check(button.getTop()==dp(12)+dp(196)+dp(12),tag+" actual top margin");
            check(fullText(button),tag+" full native text geometry");
            if(scale==1f) {
                check(button.getHeight()==dp(52),tag+" legacy height");
                check(bounds(button).equals(bounds(old.button)),tag+" legacy native bounds");
                Bitmap now=render(button),was=render(old.button);
                check(now.sameAs(was),tag+" legacy reset pixels"); now.recycle(); was.recycle();
            } else if(!fullText(old.button)) oldLargeClips++;
            f.layout(width,140);
            int top=f.content.getTop()+button.getTop(), bottom=f.content.getTop()+button.getBottom();
            int viewport=f.scroll.getHeight();
            f.scroll.scrollTo(0,top);
            int atTop=f.scroll.getScrollY();
            check(atTop>0 && top-atTop>=0 && top-atTop<viewport,tag+" top reachable");
            if(button.getHeight()<=viewport) {
                check(bottom-atTop<=viewport,tag+" whole reset reachable when it fits");
            } else {
                f.scroll.scrollTo(0,bottom-viewport);
                int atBottom=f.scroll.getScrollY();
                check(atBottom>=atTop && bottom-atBottom>0 && bottom-atBottom<=viewport,tag+" tall reset bottom reachable");
            }
            check(fullText(button),tag+" full content after resize");
            callback(f,tag);
        }
    }
    @Override public void onCreate(Bundle args) { start(); }
    @Override public void onStart() {
        runOnMainSync(()->{try { exercise(); } catch(Throwable e) { failures.add(android.util.Log.getStackTraceString(e)); }});
        Bundle report=new Bundle(); report.putString("stream",failures.isEmpty()?passed+" Android scroll reset checks passed; native cases="+cases+"; old large-font clipping observations="+oldLargeClips:failures.toString());
        finish(failures.isEmpty()?-1:0,report);
    }
}
