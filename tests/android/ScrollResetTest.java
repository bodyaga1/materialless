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
import android.view.ViewGroup;
import android.view.MotionEvent;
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

// Reduced adapter host: all widgets and scrolling are real Android views;
// only RecyclerView recycling/Telegram plumbing is omitted. The exact
// production create/bind callbacks and RecyclerView child spec are extracted.
class LinearLayoutManager { LinearLayoutManager(Context context) {} }
class RecyclerView extends ScrollView {
    LinearLayout rows;
    LinearLayoutManager manager;
    RecyclerView(Context context) { super(context); }
    void setLayoutManager(LinearLayoutManager value) { manager=value; }
    static class LayoutParams extends LinearLayout.LayoutParams {
        LayoutParams(int width,int height) { super(width,height); }
    }
    static class ViewHolder { final View itemView; ViewHolder(View v) { itemView=v; } }
    abstract static class Adapter<T extends ViewHolder> {
        abstract int getItemCount();
        abstract T onCreateViewHolder(ViewGroup parent,int type);
        abstract void onBindViewHolder(T holder,int position);
    }
    void setAdapter(Adapter<ViewHolder> adapter) {
        rows=new LinearLayout(getContext());
        rows.setOrientation(LinearLayout.VERTICAL);
        for(int i=0;i<adapter.getItemCount();i++) {
            ViewHolder holder=adapter.onCreateViewHolder(rows,0);
            adapter.onBindViewHolder(holder,i);
            rows.addView(holder.itemView,holder.itemView.getLayoutParams());
        }
        addView(rows,new FrameLayout.LayoutParams(-1,-2));
    }
    // EXTRACT_CHILD_MEASURE_SPEC
}
class RecyclerListView extends RecyclerView {
    RecyclerListView(Context context) { super(context); }
    static class Holder extends ViewHolder { Holder(View view) { super(view); } }
}

public class ScrollResetTest extends Instrumentation {
    final ArrayList<String> failures = new ArrayList<>();
    int passed, cases, oldLargeClips, previewCases, oldPreviewClips;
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
    class PreviewFixture {
        final boolean ru;
        final ExpressiveStyle colors;
        FrameLayout root;
        ScrollView scroll;
        LinearLayout content;
        RecyclerListView preview;
        PreviewFixture(Context context,boolean russian,boolean old) {
            ru=russian; colors=new ExpressiveStyle(0xfff8f6f7,0xffb36e4d);
            build(context,old);
            root.setLayoutDirection(context.getResources().getConfiguration().getLayoutDirection());
        }
        String tr(String russian,String english) { return ru?russian:english; }
        void build(Context context,boolean old) {
            // EXTRACT_PREVIEW_SETUP
            this.root=root; this.scroll=scroll; this.content=content;
            RecyclerListView preview=old?createOldPreview(context):createPreview(context);
            // EXTRACT_PREVIEW_ADD
            this.preview=preview;
        }
        // EXTRACT_PREVIEW
        // EXTRACT_OLD_PREVIEW
        void layout(int width) {
            root.measure(View.MeasureSpec.makeMeasureSpec(dp(width),View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(dp(260),View.MeasureSpec.EXACTLY));
            root.layout(0,0,dp(width),dp(260));
        }
    }
    boolean previewTextFits(TextView row) {
        Layout l=row.getLayout();
        return fullText(row) && l.getLineBottom(l.getLineCount()-1)
                <= row.getHeight()-row.getCompoundPaddingTop()-row.getCompoundPaddingBottom();
    }
    void exercisePreview() {
        Context base=getTargetContext();
        String[][] labels={
            {"Saved Messages","Friends","Discussions","Music","Photos","New messages","Profile","Settings","Archive","Contacts","Channels","Groups"},
            {"Избранное","Друзья","Обсуждения","Музыка","Фотографии","Новые сообщения","Профиль","Настройки","Архив","Контакты","Каналы","Группы"}
        };
        for(float scale:new float[]{1f,1.3f,1.6f,2f}) for(boolean ru:new boolean[]{false,true})
         for(boolean rtl:new boolean[]{false,true}) for(int width:new int[]{280,320,360}) {
            Configuration config=new Configuration(base.getResources().getConfiguration());
            config.densityDpi=160; config.fontScale=scale;
            config.setLocale(Locale.forLanguageTag(ru?"ru-RU":"en-US"));
            config.setLayoutDirection(Locale.forLanguageTag(rtl?"ar":"en-US"));
            Context c=base.createConfigurationContext(config);
            AndroidUtilities.density=c.getResources().getDisplayMetrics().density;
            String tag="preview/"+scale+"/"+ru+"/"+rtl+"/"+width;
            check(Math.abs(c.getResources().getConfiguration().fontScale-scale)<.01f,tag+" native fontScale");
            PreviewFixture f=new PreviewFixture(c,ru,false), old=new PreviewFixture(c,ru,true);
            f.layout(width);old.layout(width);previewCases++;
            RecyclerListView preview=f.preview;
            check(preview.manager!=null && preview.getHeight()==dp(196),tag+" fixed native scroll viewport");
            check(preview.getWidth()==dp(width)-2*dp(14),tag+" production horizontal insets");
            check(preview.rows.getChildCount()==12 && preview.canScrollVertically(1),tag+" all preview rows and scroll range");
            for(int i=0;i<12;i++) {
                TextView row=(TextView)preview.rows.getChildAt(i), was=(TextView)old.preview.rows.getChildAt(i);
                String t=tag+"/"+i;
                check(row.getText().toString().equals(labels[ru?1:0][i]),t+" exact source bind label");
                check(row.getLayoutDirection()==(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR),t+" native layout direction");
                check(Math.abs(row.getTextSize()-TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,17,c.getResources().getDisplayMetrics()))<.1f,t+" native SP conversion");
                check(row.getWidth()==preview.getWidth()-2*dp(6) && row.getPaddingLeft()==dp(18)&&row.getPaddingRight()==dp(18),t+" native horizontal geometry");
                RecyclerView.LayoutParams lp=(RecyclerView.LayoutParams)row.getLayoutParams();
                check(lp.topMargin==dp(3)&&lp.bottomMargin==dp(3),t+" margins retained");
                check((row.getGravity()&Gravity.VERTICAL_GRAVITY_MASK)==Gravity.CENTER_VERTICAL && row.getCompoundPaddingTop()==row.getCompoundPaddingBottom(),t+" symmetric vertical center");
                check(row.getHeight()>=dp(54)&&previewTextFits(row),t+" native full text fits row");
                // Confirm the reduced native ScrollView wrapper produces the same
                // dimensions as the extracted production RecyclerView specs.
                int mw=row.getMeasuredWidth(), mh=row.getMeasuredHeight();
                int ws=RecyclerView.getChildMeasureSpec(preview.getWidth(),View.MeasureSpec.EXACTLY,
                        preview.getPaddingLeft()+preview.getPaddingRight()+lp.leftMargin+lp.rightMargin,lp.width,false);
                int hs=RecyclerView.getChildMeasureSpec(preview.getHeight(),View.MeasureSpec.EXACTLY,
                        preview.getPaddingTop()+preview.getPaddingBottom()+lp.topMargin+lp.bottomMargin,lp.height,true);
                check(View.MeasureSpec.getMode(hs)==View.MeasureSpec.UNSPECIFIED,t+" production vertical scroll spec");
                row.measure(ws,hs);
                check(row.getMeasuredWidth()==mw&&row.getMeasuredHeight()==mh,t+" production RecyclerView child measure agrees with displayed row");
                if(scale==1f) {
                    check(row.getHeight()==dp(54)&&bounds(row).equals(bounds(was)),t+" stock 54dp bounds");
                    Bitmap now=render(row), before=render(was);
                    check(now.sameAs(before),t+" stock native row pixels and text center");
                    now.recycle();before.recycle();
                } else if(!previewTextFits(was)) oldPreviewClips++;
                preview.scrollTo(0,row.getTop());
                int top=preview.rows.getTop()+row.getTop()-preview.getScrollY();
                int bottom=top+row.getHeight();
                if(row.getHeight()<=preview.getHeight()-preview.getPaddingTop()-preview.getPaddingBottom())
                    check(top>=preview.getPaddingTop()&&bottom<=preview.getHeight()-preview.getPaddingBottom(),t+" native scroll reveals whole row");
            }
        }
        check(oldPreviewClips>0,"old fixed 54dp preview must exhibit actual native clipping in compact large-font matrix");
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
        runOnMainSync(()->{try { exercise(); exercisePreview(); } catch(Throwable e) { failures.add(android.util.Log.getStackTraceString(e)); }});
        Bundle report=new Bundle(); report.putString("stream",failures.isEmpty()?passed+" Android scroll reset checks passed; native cases="+cases+"; old large-font clipping observations="+oldLargeClips+"; preview cases="+previewCases+"; old native preview clipping observations="+oldPreviewClips:failures.toString());
        finish(failures.isEmpty()?-1:0,report);
    }
}
