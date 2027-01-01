import android.animation.*;
import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import static app.materialless.previewtest.AndroidUtilities.dp;
import static app.materialless.previewtest.LocaleController.getString;

class AndroidUtilities {
    static float density;
    static final RectF rectTmp = new RectF();
    static int dp(float n) { return (int)Math.ceil(n * density); }
    static float dpf2(float n) { return n * density; }
    static float lerp(float a,float b,float t) { return a + (b-a)*t; }
    static Typeface bold() { return Typeface.DEFAULT_BOLD; }
    static Typeface regular() { return Typeface.DEFAULT; }
    static void vibrateCursor(View v) {}
    static void runOnUIThread(Runnable r,long delay) { r.run(); }
    // VISIBILITY
}
class Theme {
    interface ResourcesProvider {}
    static boolean dark;
    static final Paint dividerPaint = new Paint(1), dialogs_onlineCirclePaint = new Paint(1);
    static final int key_windowBackgroundWhite=1, key_windowBackgroundWhiteBlackText=2, key_windowBackgroundWhiteValueText=3,
        key_chats_actionIcon=4, key_featuredStickers_addButton=5, key_switchTrack=6, key_windowBackgroundWhiteGrayText2=7,
        key_chat_messageTextIn=2, key_chat_messageTextOut=2, key_chat_inTimeText=7, key_chat_outTimeText=7,
        key_chat_outLoader=5, key_chat_inLoader=5, key_chat_outMediaIcon=4, key_chat_inMediaIcon=4,
        key_player_progress=3, key_player_progressBackground=6, key_player_progressCachedBackground=6,
        key_windowBackgroundWhiteGrayText=7, key_windowBackgroundWhiteBlueHeader=3, key_windowBackgroundGray=1;
    static int getColor(int key, ResourcesProvider p) { return getColor(key); }
    static int getColor(int key) {
        return switch(key) {
            case 1 -> dark ? 0xff191b22 : Color.WHITE;
            case 2 -> dark ? 0xffeef0ff : 0xff161922;
            case 3,5 -> dark ? 0xffb4c6ff : 0xff3856a0;
            case 4 -> dark ? 0xff162347 : Color.WHITE;
            case 6 -> dark ? 0xff59647d : 0xffb8bfd1;
            default -> dark ? 0xffc2c6da : 0xff59647d;
        };
    }
    static int multAlpha(int c,float f) { return (c & 0xffffff) | Math.round(Color.alpha(c)*f) << 24; }
    static boolean isCurrentThemeDark() { return dark; }
    static Drawable createRoundRectDrawable(int radius,int color) {
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(radius); return d;
    }
}
class LocaleController {
    static boolean isRTL;
    static String getString(String name) {
        return switch(name) {
            case "Default" -> isRTL ? "الافتراضي" : "По умолчанию";
            case "OEChatsStickerShapeRounded" -> isRTL ? "مستدير" : "Скруглённая";
            case "OEChatsStickerShapeMessage" -> isRTL ? "رسالة" : "Как сообщение";
            case "OEAppearanceAvatarCornersLeft" -> isRTL ? "مربع" : "Квадрат";
            case "OEAppearanceAvatarCornersRight" -> isRTL ? "دائرة" : "Круг";
            case "StickerSize" -> isRTL ? "حجم الملصقات" : "Размер стикеров";
            case "OEStickerSizeSmall" -> isRTL ? "صغير" : "Маленький";
            case "OEStickerSizeLarge" -> isRTL ? "كبير" : "Большой";
            case "OEChatsWidgetPlaceholderTitle" -> "Интерактивный виджет";
            case "OEChatsWidgetPlaceholderTap" -> "Нажмите, чтобы загрузить";
            case "OEChatsWidgetPlaceholderLoading" -> "Загрузка…";
            default -> name;
        };
    }
}
class RecyclerListView extends FrameLayout {
    private final boolean materialSettings;
    RecyclerListView(Context context, boolean materialSettings) {
        super(context); this.materialSettings=materialSettings;
    }
    // MATERIAL_SETTINGS_ROW
}
class ContextCompat {
    static int loads;
    static Drawable getDrawable(Context c,int id) { loads++; return c.getDrawable(id); }
}
class BuiltInFeatures {
    static boolean expressive;
    static boolean expressiveSettings() { return expressive; }
}
class MaterialMotion {
    static boolean motion;
    static final int PRESS=120, EXIT=160, ENTER=240, EMPHASIS=320;
    static boolean enabled() { return motion; }
    static boolean expressive() { return enabled() && BuiltInFeatures.expressiveSettings(); }
}
class Item {
    int value, writes;
    float size;
    int Int() { return value; }
    Float Float() { return size; }
    void setConfigFloat(Float v) { size=v; writes++; }
    void setConfigBool(boolean v) { setConfigInt(v?1:0); }
    void setConfigInt(int v) { value=v; writes++; }
}
class NaConfig {
    static final NaConfig INSTANCE=new NaConfig();
    static final Item style=new Item();
    Item getSliderStyle() { return style; }
}
class NekoConfig { static final Item stickerSize=new Item(); }
class SharedConfig { static int bubbleRadius=16; }
class AppearanceConfig {
    static final Item squareFab=new Item();
    static boolean squareFab() { return squareFab.Int()!=0; }
    static float getAvatarCorners(float size) { return size/2; }
}
class ChatsConfig {
    static final Item stickerShape=new Item();
    static int stickerShape() { return stickerShape.Int(); }
}
class ResizeView extends FrameLayout {
    ResizeView(Context c) { super(c); }
    ValueAnimator animator;
    interface Disposable { void dispose(); }
    Disposable backgroundGradientDisposable;
    // RESIZE_FIELDS
    // RESIZE
    void resize() { dispatchResized(); }
}
class StickerSizePreviewMessagesCell extends View {
    StickerSizePreviewMessagesCell(Context context, Object parent) { super(context); }
    protected float getPreviewSize() { return NekoConfig.stickerSize.Float(); }
}
class OpenExteraChatsActivity {
    static final float STICKER_SIZE_DEFAULT=14f;
    StickerSizeCell stickerSizeCell;
    View resetItem;
    int getThemedColor(int key) { return Theme.getColor(key); }
    // SIZE_RESET
    // SIZE_CELL
    void mount(Context c, ViewGroup root) {
        resetItem=new View(c); root.addView(resetItem,1,1);
        AndroidUtilities.updateViewVisibilityAnimated(resetItem,true,.5f,false);
        stickerSizeCell=new StickerSizeCell(c);
        root.addView(stickerSizeCell,-1,-2);
    }
    void reset() { resetStickerSize(); }
    View preview() { return stickerSizeCell; }
    SeekBarView bar() { return stickerSizeCell.sizeBar; }
    String value() { return stickerSizeCell.headerValue.getText().toString(); }
    TextView valueLabel() { return stickerSizeCell.headerValue; }
    boolean valueFits() {
        TextView label=stickerSizeCell.headerValue;
        TextView title=(TextView)((ViewGroup)label.getParent()).getChildAt(0);
        return label.getLineCount()==1 && label.getLayout().getEllipsisCount(0)==0 && title.getLineCount()<=2 &&
                label.getWidth()<stickerSizeCell.getWidth()/3 &&
                label.getPaint().measureText(value()) <= label.getWidth()-label.getPaddingLeft()-label.getPaddingRight();
    }
    String dimensions() {
        TextView label=stickerSizeCell.headerValue;
        TextView title=(TextView)((ViewGroup)label.getParent()).getChildAt(0);
        return " title="+title.getWidth()+" lines="+title.getLineCount()+" label="+label.getWidth()+" lp="+label.getLayoutParams().width+
                " text="+label.getText()+" textWidth="+label.getPaint().measureText(value())+" padding="+label.getPaddingLeft()+" min="+label.getMinimumWidth();
    }
}
public class PreviewTest extends Instrumentation {
    public static class Host extends Activity {}
    private final Set<String> failures=new LinkedHashSet<>();
    private int passed;
    private Host host;
    private FrameLayout root;
    private OpenExteraChatsActivity page;
    private StickerShapeCell stickers;
    private FabShapeCell fab;
    private int changes;
    private Throwable error;
    private void check(boolean condition,String label) { if(condition) passed++; else failures.add(label); }
    private void ui(Runnable action) {
        runOnMainSync(()->{try {action.run();} catch(Throwable t) {error=t;}});
        if(error!=null) throw new AssertionError(error);
    }
    private static void layout(View v,int width) {
        v.measure(View.MeasureSpec.makeMeasureSpec(dp(width),View.MeasureSpec.EXACTLY),0);
        v.layout(0,0,v.getMeasuredWidth(),v.getMeasuredHeight());
    }
    private Bitmap image(View v) {
        Bitmap bitmap=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(bitmap)); return bitmap;
    }
    private void save(View v,String name) {
        try(var out=getTargetContext().openFileOutput(name+".png",0)) {
            image(v).compress(Bitmap.CompressFormat.PNG,100,out);
        } catch(Exception e) { throw new AssertionError(e); }
    }
    private void widget() {
        int[] taps={0};
        WidgetPlaceholder widget=new WidgetPlaceholder(()->{});
        int w=dp(250), h=dp(140);
        Canvas canvas=new Canvas(Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888));
        for(String scenario:List.of("inside","right","bottom","left","cancel","leave","loading","preview","second finger","orphan")) {
            taps[0]=0;
            widget.draw(canvas,w,h,false,null,false,!scenario.equals("preview"));
            if(!scenario.equals("orphan")) touch(widget,w,h,MotionEvent.ACTION_DOWN,1,1,taps);
            switch(scenario) {
                case "cancel" -> touch(widget,w,h,MotionEvent.ACTION_CANCEL,1,1,taps);
                case "leave" -> touch(widget,w,h,MotionEvent.ACTION_MOVE,-1,1,taps);
                case "loading" -> widget.draw(canvas,w,h,false,null,true,true);
                case "second finger" -> touch(widget,w,h,MotionEvent.ACTION_POINTER_DOWN,1,1,taps);
            }
            touch(widget,w,h,MotionEvent.ACTION_UP,scenario.equals("right")?w:scenario.equals("left")?-1:1,scenario.equals("bottom")?h:1,taps);
            check(taps[0]==(scenario.equals("inside")?1:0),"widget "+scenario+" taps="+taps[0]);
        }
        check(!widget.draw(canvas,w,h,false,null,true,true),"reduced motion needs continuous frames");
        check(!touch(widget,w,h,MotionEvent.ACTION_DOWN,4,4,taps),"starts while loading");
    }
    private boolean touch(WidgetPlaceholder p,int w,int h,int action,int x,int y,int[] taps) {
        MotionEvent e=MotionEvent.obtain(0,1,action,x,y,0);
        try {return p.onTouchEvent(e,w,h,()->taps[0]++);} finally {e.recycle();}
    }
    private void resize() {
        ResizeView v=new ResizeView(host); root.addView(v,120,75);
        int[] calls={0}; v.setOnResized(()->calls[0]++);
        ViewTreeObserver observer=root.getViewTreeObserver();
        for(int i=0;i<12;i++) {layout(v,200+i); v.resize();}
        observer.dispatchOnPreDraw();
        check(calls[0]==1,"resize in one frame="+calls[0]);
        int before=calls[0];
        v.resize(); root.removeView(v); observer.dispatchOnPreDraw();
        check(calls[0]==before,"resize after detach");
        v.resize(); root.addView(v,120,75); observer.dispatchOnPreDraw();
        check(calls[0]==before,"delayed resize after reattach");
        v.resize(); v.setOnResized(null); v.setOnResized(()->calls[0]++); observer.dispatchOnPreDraw();
        check(calls[0]==before,"resize sent to replacement");
        v.resize(); observer.dispatchOnPreDraw(); check(calls[0]==before+1,"lost resize");
        root.removeView(v);
    }
    private void selection(ViewGroup row,int selected) {
        for(int i=0;i<row.getChildCount();i++) {
            View child=row.getChildAt(i);
            AccessibilityNodeInfo node=child.createAccessibilityNodeInfo();
            String name=row.getClass().getSimpleName()+i;
            check(node.isCheckable() && node.isChecked()==(i==selected) && child.isSelected()==(i==selected),"selection "+name);
            check(node.getContentDescription()!=null && node.isFocusable() && node.isClickable(),"label or focus "+name+
                    " attached="+child.isAttachedToWindow()+" description="+node.getContentDescription()+" focusable="+node.isFocusable()+" clickable="+node.isClickable()+" view="+child.isFocusable());
            check(child.getWidth()>=dp(48)&&child.getHeight()>=dp(48),"target "+name);
            if(!MaterialMotion.motion) check(child.getStateListAnimator()==null,"press motion "+name);
        }
    }
    private void materialFabRow() {
        Theme.dark=false; LocaleController.isRTL=false;
        FabShapeCell row=new FabShapeCell(host);
        RecyclerListView standard=new RecyclerListView(host,false);
        RecyclerListView material=new RecyclerListView(host,true);
        FrameLayout wrapper=new FrameLayout(host);
        check(!RecyclerListView.isMaterialSettingsRow(row),"detached FAB row");
        standard.addView(row);
        check(!RecyclerListView.isMaterialSettingsRow(row),"ordinary FAB row");
        standard.removeView(row);
        material.addView(wrapper); wrapper.addView(row);
        check(!RecyclerListView.isMaterialSettingsRow(row),"nested FAB row");
        wrapper.removeView(row); material.removeView(wrapper);
        material.addView(row);
        check(RecyclerListView.isMaterialSettingsRow(row),"direct material FAB row");

        int custom=0xffc7d8e9, normal=Theme.getColor(Theme.key_windowBackgroundWhite);
        row.setBackgroundColor(custom); row.invalidate(); layout(row,292);
        int x=row.getWidth()/2, y=row.getHeight()-1;
        check(((ColorDrawable)row.getBackground()).getColor()==custom,"material FAB row loses background");
        check(image(row).getPixel(x,y)==custom,"material FAB row draws its own divider");
        material.removeView(row); standard.addView(row);
        row.invalidate(); layout(row,292);
        check(((ColorDrawable)row.getBackground()).getColor()==normal,"ordinary FAB background not restored");
        check(image(row).getPixel(x,y)!=normal,"ordinary FAB divider missing");
        row.setNeedDivider(false);
        check(image(row).getPixel(x,y)==normal,"disabled ordinary FAB divider");
        standard.removeView(row);
    }

    private void screen(int width,float scale,boolean rtl,boolean dark,boolean expressive) {
        Theme.dark=dark; LocaleController.isRTL=rtl; BuiltInFeatures.expressive=expressive;
        var end=LayoutHelper.createLinearRelatively(-1,17,Gravity.END,0,4,18,0);
        check(end.weight==0 && end.gravity==(rtl?Gravity.LEFT:Gravity.RIGHT) && end.leftMargin==dp(rtl?18:0)
                && end.rightMargin==dp(rtl?0:18),"relative margins and gravity, weight="+end.weight);
        var fill=LayoutHelper.createLinearRelatively(-1,-1,Gravity.FILL);
        check(fill.weight==0 && fill.gravity==Gravity.FILL,"fill gravity, weight="+fill.weight);
        NaConfig.style.value=expressive?2:0;
        Configuration cfg=new Configuration(host.getResources().getConfiguration());
        cfg.fontScale=scale; cfg.setLocale(Locale.forLanguageTag(rtl?"ar":"ru"));
        Context c=host.createConfigurationContext(cfg);
        LinearLayout panel=new LinearLayout(c); panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        panel.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
        ChatsConfig.stickerShape.value=2; AppearanceConfig.squareFab.value=0;
        var s=new StickerShapeCell(c); var f=new FabShapeCell(c,()->changes++);
        panel.addView(s,-1,-2); panel.addView(f,-1,-2);
        var sizes=new OpenExteraChatsActivity(); sizes.mount(c,panel);
        root.addView(panel,dp(width),-2);
        layout(panel,width);
        check(sizes.valueFits(),"size value did not fit, width="+width+" scale="+scale+sizes.dimensions());
        TextView label=sizes.valueLabel();
        Bitmap number=image(label);
        int ink=0;
        for(int x=0;x<number.getWidth();x++) for(int y=0;y<number.getHeight();y++) {
            if(Color.alpha(number.getPixel(x,y))>180) ink++;
        }
        check(ink>=dp(6),"no digits on first frame, scale="+scale+" layout width="+label.getLayout().getWidth()+
                " line left="+label.getLayout().getLineLeft(0)+" scroll="+label.getScrollX());
        selection(s,2); selection(f,0);
        int loads=ContextCompat.loads;
        save(panel,"preview-"+width+(rtl?"-rtl":"")+(dark?"-dark":"")+(expressive?"-material":"-classic"));
        image(f); image(f);
        check(ContextCompat.loads==loads,"icon reloaded while drawing");
        int old=changes, writes=ChatsConfig.stickerShape.writes;
        s.getChildAt(2).performClick(); f.getChildAt(0).performClick();
        check(changes==old && writes==ChatsConfig.stickerShape.writes,"reselect wrote settings");
        s.getChildAt(1).performClick(); f.getChildAt(1).performClick();
        check(changes==old+1 && ChatsConfig.stickerShape()==1 && AppearanceConfig.squareFab(),"save once");
        selection(s,1); selection(f,1);
        if(scale>=1.8f) check(s.getHeight()>dp(130),"fixed sticker label height");
        root.removeView(panel);
    }
    private void mount() {
        AndroidUtilities.density=host.getResources().getDisplayMetrics().density;
        root=new FrameLayout(host); host.setContentView(root);
        MaterialMotion.motion=false;
        resize(); widget(); materialFabRow(); NekoConfig.stickerSize.size=18;
        screen(292,1f,false,false,false); screen(292,2f,false,true,true);
        screen(330,1.5f,true,true,true); screen(390,1f,false,false,true);
        screen(600,1f,false,true,false);
        Theme.dark=false; LocaleController.isRTL=false; BuiltInFeatures.expressive=true;
        NaConfig.style.value=2;
        page=new OpenExteraChatsActivity(); page.mount(host,root); layout(page.preview(),290);
        NekoConfig.stickerSize.writes=0; page.reset();
        check(NekoConfig.stickerSize.size==14 && page.value().equals("14") && NekoConfig.stickerSize.writes==1,"static reset writes="+NekoConfig.stickerSize.writes+" size="+NekoConfig.stickerSize.size);
        MaterialMotion.motion=true; changes=0;
        stickers=new StickerShapeCell(host); fab=new FabShapeCell(host,()->changes++);
        root.addView(stickers,dp(290),-2); root.addView(fab,dp(290),-2);
        layout(stickers,290); layout(fab,290);
    }
    private void tap(float fraction) {
        SeekBarView v=page.bar();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}) {
            MotionEvent e=MotionEvent.obtain(0,1,action,v.getWidth()*fraction,v.getHeight()/2f,0);
            v.dispatchTouchEvent(e); e.recycle();
        }
    }
    private void exercise() throws Exception {
        var finished=new CountDownLatch(1);
        ui(()->{
            tap(1); check(NekoConfig.stickerSize.size==20,"size endpoint");
            NekoConfig.stickerSize.writes=0; page.reset(); page.reset();
            check(NekoConfig.stickerSize.writes==1 && NekoConfig.stickerSize.size==14,"reset persisted twice or incomplete");
            tap(0); check(NekoConfig.stickerSize.size==4,"reset interrupt");
            for(int i:new int[]{0,2,1,2,0}) stickers.getChildAt(i).performClick();
            for(int i:new int[]{0,1,0,1}) fab.getChildAt(i).performClick();
            root.postDelayed(finished::countDown,600);
        });
        if(!finished.await(4,TimeUnit.SECONDS)) throw new AssertionError("animation timeout");
        ui(()->{
            check(NekoConfig.stickerSize.size==4 && page.value().equals("4") && page.bar().getProgress()==0,"reset overwrote drag, size="+NekoConfig.stickerSize.size+" writes="+NekoConfig.stickerSize.writes);
            check(page.resetItem.getVisibility()==View.VISIBLE && page.resetItem.getTag()!=null,"reset icon hidden during reversal");
            check(NekoConfig.stickerSize.writes==2,"writes after drag="+NekoConfig.stickerSize.writes);
            selection(stickers,0); selection(fab,1);
            View target=stickers.getChildAt(1);
            check(target.requestFocusFromTouch(),"keyboard focus");
            target.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_ENTER));
            target.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_ENTER));
            check(ChatsConfig.stickerShape()==1,"keyboard select");
            root.removeView(stickers); root.removeView(fab);
            ChatsConfig.stickerShape.value=2; AppearanceConfig.squareFab.value=0; MaterialMotion.motion=false;
            root.addView(stickers); root.addView(fab); selection(stickers,2); selection(fab,0);
        });
    }
    @Override public void onCreate(Bundle args) { start(); }
    @Override public void onStart() {
        Bundle result=new Bundle();
        try {
            host=(Host)startActivitySync(new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            ui(this::mount); waitForIdleSync(); exercise();
            if(!failures.isEmpty()) throw new AssertionError(failures.toString());
            result.putString("stream",passed+" Android preview checks passed\n");
        } catch(Throwable t) {error=t; result.putString("stream",android.util.Log.getStackTraceString(t));}
        finally {if(host!=null) runOnMainSync(host::finish);}
        finish(error==null?-1:0,result);
    }
}
