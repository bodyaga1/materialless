import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import java.util.ArrayList;
import static app.materialless.accentpresettest.AndroidUtilities.dp;

class AndroidUtilities {
    static float density;
    static Typeface medium, regular;
    static int dp(float value) { return value == 0 ? 0 : (int)Math.ceil(density * value); }
    static Typeface bold() { return medium; }
    static Typeface regular() { return regular; }
}

public class AccentPresetTest extends Instrumentation {
    final ArrayList<String> failures = new ArrayList<>();
    int passed;
    void check(boolean ok, String label) { if (ok) passed++; else failures.add(label); }
    static final String[] VALUES = {"", "#e43f32", "#e43f32 #2ca67d", "#e43f32 #2ca67d #405ede"};
    class Fixture {
        final ExpressiveStyle colors;
        final ScrollView root;
        final LinearLayout form;
        LinearLayout presetButtons;
        final int[] clicks = new int[6];
        Fixture(Context context, boolean rtl, boolean dark, boolean old, int n) {
            colors = new ExpressiveStyle(dark ? 0xff19181b : 0xfff8f6f7, 0xffb36e4d);
            root = new ScrollView(context);
            root.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            form = new LinearLayout(context);
            form.setOrientation(LinearLayout.VERTICAL);
            form.setPadding(dp(16),dp(12),dp(16),dp(16));
            root.addView(form);
            if (old) { // EXTRACT_OLD_SETUP
            } else { // EXTRACT_SETUP
            }
            // Detached fixture explicitly uses the same direction as its real parent hierarchy.
            presetButtons.setLayoutDirection(root.getLayoutDirection());
            for (int i=0;i<n;i++) {
                final int index=i;
                String value=VALUES[(i+n)%VALUES.length];
                if (i==0) value=VALUES[3];
                if (old) oldAddPresetButton(Integer.toString(i+1),value,i==0,()->clicks[index]++);
                else addPresetButton(Integer.toString(i+1),value,i==0,()->clicks[index]++);
            }
            if (n<5) {
                if (old) oldAddPresetButton("+","",false,()->clicks[n]++);
                else addPresetButton("+","",false,()->clicks[n]++);
            }
        }
        String tr(String ru,String en) { return en; }
        // EXTRACT_METHOD
        // EXTRACT_OLD_METHOD
        // EXTRACT_NORMALIZE
        void layout(int width,int height) {
            root.measure(View.MeasureSpec.makeMeasureSpec(dp(width),View.MeasureSpec.EXACTLY),
              View.MeasureSpec.makeMeasureSpec(dp(height),View.MeasureSpec.EXACTLY));
            root.layout(0,0,dp(width),dp(height));
        }
    }
    static Rect bounds(View v) { return new Rect(v.getLeft(),v.getTop(),v.getRight(),v.getBottom()); }
    void parity(View a, View b, String tag) {
        check(bounds(a).equals(bounds(b)),tag+" native 1x bounds "+bounds(a)+" / "+bounds(b));
        if(a instanceof ViewGroup && b instanceof ViewGroup) {
            ViewGroup x=(ViewGroup)a,y=(ViewGroup)b;
            check(x.getChildCount()==y.getChildCount(),tag+" children");
            for(int i=0;i<Math.min(x.getChildCount(),y.getChildCount());i++) parity(x.getChildAt(i),y.getChildAt(i),tag+"/"+i);
        }
    }
    void exercise() {
        Context base=getTargetContext();
        AndroidUtilities.medium=Typeface.createFromAsset(base.getAssets(),"fonts/rmedium.ttf");
        AndroidUtilities.regular=Typeface.createFromAsset(base.getAssets(),"fonts/rregular.ttf");
        for(int density:new int[]{160,320}) for(float scale:new float[]{1f,1.7f,2f})
          for(boolean rtl:new boolean[]{false,true}) for(boolean dark:new boolean[]{false,true})
          for(int width:new int[]{280,320,393}) for(int n=1;n<=5;n++) {
            Configuration config=new Configuration(base.getResources().getConfiguration());
            config.densityDpi=density; config.fontScale=scale;
            config.setLocale(Locale.forLanguageTag(rtl?"ar":"en-US"));
            Context c=base.createConfigurationContext(config);
            AndroidUtilities.density=c.getResources().getDisplayMetrics().density;
            String tag=density+"/"+scale+"/"+rtl+"/"+dark+"/"+width+"/"+n;
            check(Math.abs(c.getResources().getConfiguration().fontScale-scale)<.01f,tag+" font config");
            Fixture f=new Fixture(c,rtl,dark,false,n); f.layout(width,200);
            LinearLayout row=f.presetButtons;
            check(row.getLayoutDirection()==(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR),tag+" layout direction");
            check(row.getChildCount()==n+(n<5?1:0),tag+" inventory");
            if(width==280 && row.getChildCount()==5) check(row.getWidth()>((View)row.getParent()).getWidth(),tag+" narrow strip remains horizontally scrollable");
            Bitmap bitmap=Bitmap.createBitmap(row.getWidth(),row.getHeight(),Bitmap.Config.ARGB_8888);
            row.draw(new Canvas(bitmap));
            for(int i=0;i<row.getChildCount();i++) {
                LinearLayout card=(LinearLayout)row.getChildAt(i);
                check(card.getHeight()>=dp(54),tag+" min card");
                check(Math.abs(card.getTop()+card.getBottom()-row.getHeight())<=1,tag+" center card");
                check(card.isSelected()==(i==0),tag+" selection");
                TextView label=(TextView)card.getChildAt(0);
                check(label.getLayout()!=null && label.getLayout().getLineCount()==1 && label.getLayout().getHeight()<=label.getHeight(),tag+" complete numeral");
                check(label.getTop()>=card.getPaddingTop() && label.getBottom()<=card.getHeight()-card.getPaddingBottom(),tag+" numeral inside card");
                String value=i==n ? "" : i==0 ? VALUES[3] : VALUES[(i+n)%VALUES.length];
                int expected=value.isEmpty()?0:value.split(" ").length;
                check(card.getChildCount()==(expected==0?1:2),tag+" swatch presence");
                if(expected>0 && card.getChildCount()==2) {
                    LinearLayout dots=(LinearLayout)card.getChildAt(1);
                    check(dots.getChildCount()==expected && dots.getHeight()>=dp(9),tag+" complete dot row");
                    check(dots.getTop()>=label.getBottom() && dots.getBottom()<=card.getHeight()-card.getPaddingBottom(),tag+" dot row inside card");
                    for(int j=0;j<dots.getChildCount();j++) {
                        View dot=dots.getChildAt(j);
                        check(dot.getWidth()==dp(9) && dot.getHeight()==dp(9),tag+" swatch size");
                        check(dot.getLeft()>=0 && dot.getRight()<=dots.getWidth() && dot.getTop()>=0 && dot.getBottom()<=dots.getHeight(),tag+" swatch inside row");
                        int x=card.getLeft()+dots.getLeft()+dot.getLeft()+dot.getWidth()/2;
                        int y=card.getTop()+dots.getTop()+dot.getTop()+dot.getHeight()/2;
                        check(x>=0&&x<bitmap.getWidth()&&y>=0&&y<bitmap.getHeight()&&bitmap.getPixel(x,y)==Color.parseColor(value.split(" ")[j]),tag+" actual swatch pixel");
                    }
                }
                check(card.performClick() && f.clicks[i]==1,tag+" callback exactly once");
            }
            bitmap.recycle();
            if(scale==1f) {
                Fixture old=new Fixture(c,rtl,dark,true,n); old.layout(width,200);
                check(row.getHeight()==dp(54),tag+" original row height"); parity(old.presetButtons,row,tag);
            }
            f.layout(width,40);
            f.root.scrollTo(0,10000);
            check(f.root.getScrollY()>0 && row.getHeight()>=dp(54)
                && f.form.getHeight()-f.root.getScrollY()<=f.root.getHeight(),tag+" constrained scroll reachability");
        }
    }
    @Override public void onCreate(Bundle args) { start(); }
    @Override public void onStart() {
        runOnMainSync(()->{try { exercise(); } catch(Throwable e) { failures.add(android.util.Log.getStackTraceString(e)); }});
        Bundle report=new Bundle(); report.putString("stream",failures.isEmpty()?passed+" Android accent presets checks passed":failures.toString());
        finish(failures.isEmpty()?-1:0,report);
    }
}
