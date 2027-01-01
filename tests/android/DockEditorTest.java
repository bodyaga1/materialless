import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.function.*;
import static app.materialless.docktest.AndroidUtilities.dp;

class AndroidUtilities {
    static Activity findActivity(Context c){ return c instanceof Activity?(Activity)c:null; }
    static final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
    static void runOnUIThread(Runnable task){handler.post(task);}
    static void runOnUIThread(Runnable task,long delay){handler.postDelayed(task,delay);}
    static void cancelRunOnUIThread(Runnable task){handler.removeCallbacks(task);}
    static float density;
    static int dp(float n){return (int)Math.ceil(n*density);}
    static Typeface bold(){return Typeface.DEFAULT_BOLD;}
}
class ApplicationLoader {static Context applicationContext; static String getApplicationId(){return "app.materialless.docktest";}}
class LaunchActivity extends Activity {
    static LaunchActivity instance;
    static BaseFragment getLastFragment(){return null;}
    boolean presentFragment(BaseFragment f){throw new AssertionError("host navigation");}
}
class DialogsActivity {}
class BaseFragment {
    public boolean isFinished;
    protected boolean inTransitionAnimation;
    protected View fragmentView;
    protected ActionBar actionBar = new ActionBar();
    public Activity getParentActivity(){return null;}
    public int getCurrentAccount(){return 0;}
    public void setCurrentAccount(int a){}
    public Theme.ResourcesProvider getResourceProvider(){return null;}
    public boolean presentFragment(BaseFragment f){throw new AssertionError("host navigation");}
    public boolean isPaused(){return false;}
    public boolean isLastFragment(){return true;}
    protected boolean isFinishing(){return false;}
    public void onPause(){} public void onResume(){} public void clearViews(){}
    public void onTransitionAnimationEnd(boolean open,boolean backward){} public void onFragmentDestroy(){}
    public void onActivityResultFragment(int a,int b,Intent c){}
    public void startActivityForResult(Intent i,int n){throw new AssertionError("host activity result");}
    public void finishFragment(){throw new AssertionError("host navigation");}
    public boolean isSupportEdgeToEdge(){return false;}
    protected RecyclerListView getListViewForSimpleGlass(){return null;}
    protected int getSettingsHeaderGap(){return 0;}
    public View createView(Context c){return null;}
    protected boolean applyStandaloneSettingsHeader(ViewGroup v){return false;}
    protected int getThemedColor(int key){return Theme.getColor(key);}
    public Dialog showDialog(Dialog d){throw new AssertionError("unexpected dialog owner");}
    public Dialog showDialog(Dialog d, DialogInterface.OnDismissListener l){throw new AssertionError("unexpected dialog owner");}
}
class LocaleController {
    static final LocaleController locale=new LocaleController();
    Locale currentLocale=new Locale("ru");
    static LocaleController getInstance(){return locale;}
    static String getString(String key){return key.equals("IconPickerFinish")?"Готово":key;}
    static String formatPluralString(String key,int n){return n+" иконок";}
}
class NekoConfig {
    static SharedPreferences getPreferences(){return ApplicationLoader.applicationContext.getSharedPreferences("dock",0);}
}
class MaterialMotion {static final long PRESS=100; static boolean enabled(){return false;}}
class MainTabsUiHelper {static boolean isFloatingDock(){return true;}}
class FileLog {static void e(Object... args){throw new AssertionError(Arrays.toString(args));}}
class IconPickerController {static void finishEditing(){}}
class IconPacksConfig {static String currentEditingPackId(){return "test";}}
class IconPack {String getName(){return "Иконки для чатов";}}
class IconPackStorage {static IconPack findPackById(String id){return new IconPack();}}
class IconObserver {static void setSuspended(boolean b){}static Set<Integer> getUsedIcons(){return Collections.emptySet();}}
class ReplaceIconBottomSheet {ReplaceIconBottomSheet(Context c,String id,int res,Runnable f){}void show(){}}
class ScaleStateListAnimator {static void apply(View v){}static void apply(View v,float a,float b){}}
class CubicBezierInterpolator {
    static final android.view.animation.Interpolator EASE_OUT_QUINT=x->x,EASE_OUT_BACK=x->x;
}
class LayoutHelper {
    static final int WRAP_CONTENT=-2,MATCH_PARENT=-1;
    static FrameLayout.LayoutParams createFrame(int w,int h){return createFrame(w,h,0);}
    static FrameLayout.LayoutParams createFrame(int w,int h,int gravity){return createFrame(w,h,gravity,0,0,0,0);}
    static FrameLayout.LayoutParams createFrame(int w,int h,int gravity,float l,float t,float r,float b){
        var p=new FrameLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h),gravity);p.setMargins(dp(l),dp(t),dp(r),dp(b));return p;
    }
}
class GridLayoutManager {GridLayoutManager(Context c,int n){}}
class RecyclerView extends FrameLayout {
    RecyclerView(Context c){super(c);}
    static final int NO_POSITION=-1;
    static class ViewHolder {View itemView;ViewHolder(View v){itemView=v;} int getItemViewType(){return 0;}}
    static class LayoutParams extends ViewGroup.MarginLayoutParams {LayoutParams(int w,int h){super(w,h);}}
}
class RecyclerListView extends RecyclerView {
    RecyclerListView(Context c){super(c);}
    static class Holder extends ViewHolder {Holder(View v){super(v);}}
    abstract static class SelectionAdapter {
        abstract boolean isEnabled(ViewHolder v);
        abstract ViewHolder onCreateViewHolder(ViewGroup p,int type);
        abstract void onBindViewHolder(ViewHolder h,int p);
        abstract int getItemCount();
        int getItemViewType(int i){return 0;}
        void notifyDataSetChanged(){}
    }
    void setLayoutManager(GridLayoutManager g){}void setLayoutManager(LinearLayoutManager g){}
    void setSettingsGroupTypes(int... a){} static boolean materialSettingsEnabled(){return false;}
    void setSettingsSections(boolean b){} boolean hasMaterialSettings(){return false;}
    void setAdapter(SelectionAdapter a){}
    interface Listener{void tap(View v,int p);}void setOnItemClickListener(Listener l){}
}
class NaConfig {static int pack;static final NaConfig INSTANCE=new NaConfig();NaConfig getIconReplacements(){return this;}int Int(){return pack;}}
class SolarIcons {static class Companion {static int getConversion(int id){return id==R.drawable.msg_reset?R.drawable.msg_edit:id;}}}
class IconPackManager {
    static final IconPackManager manager=new IconPackManager();
    static IconPackManager getInstance(){return manager;}
    static Drawable lastIcon;
    static int target;
    static boolean isBlacklisted(String s){return false;}
    String getResourceName(int id){return "test";}
    Drawable getDrawable(IconsResources r,int id,int dpi,Resources.Theme theme){
        if(id!=target)return null;
        Drawable stock=r.getOriginalDrawableForDensity(id,dpi,theme);
        Bitmap b=Bitmap.createBitmap(stock.getIntrinsicWidth(),stock.getIntrinsicHeight(),Bitmap.Config.ARGB_8888);
        b.setDensity(r.getDisplayMetrics().densityDpi);
        return lastIcon=new BitmapDrawable(r,b);
    }
}
class Theme {
    interface ResourcesProvider {}
    static boolean dark;
    static final int key_text_RedBold=2,key_windowBackgroundWhiteGrayText2=5,key_windowBackgroundGrayShadow=3;
    static Drawable getThemedDrawable(Context c,int id,int key){return c.getDrawable(id);}
    static boolean isCurrentThemeDark(){return dark;}
    static final int key_dialogBackground=1,key_dialogTextBlack=2,key_dialogTextGray2=5,key_dialogTextHint=5,key_listSelector=3,
        key_featuredStickers_buttonText=1,key_featuredStickers_addButton=4,key_featuredStickers_addButtonPressed=4;
    static int getColor(int key){return getColor(key,null);}
    static Drawable createSelectorDrawable(int color){return new ColorDrawable(Color.TRANSPARENT);}
    static Drawable createSimpleSelectorRoundRectDrawable(int r,int c,int pressed){return FloatingDockStyle.pill(c,r);}
    static Drawable createSimpleSelectorCircleDrawable(int s,int c,int pressed){return FloatingDockStyle.pill(c,s/2);}
    static final int key_windowBackgroundWhite=1,key_windowBackgroundWhiteBlackText=2,key_windowBackgroundGray=3,
        key_windowBackgroundWhiteBlueText=4,key_glass_tabSelectedText=4,key_glass_tabUnselected=5,key_glass_tabSelected=4,
        key_chats_unreadCounter=4,key_chats_unreadCounterText=2;
    static int getColor(int key, ResourcesProvider rp){
        return switch(key){
            case 1 -> dark?0xff241e1b:0xfffffbff;
            case 2 -> dark?0xffffeee2:0xff1b1a24;
            case 3 -> dark?0xff14110f:0xffeeedf6;
            case 5 -> dark?0xffd2c5bd:0xff555466;
            default -> dark?0xffffab7a:0xff5551ad;
        };
    }
}
// Host-only adapters are never a real Telegram session. Navigation/account paths
// fail if the isolated settings dialog or demo accidentally tries to invoke them.
class TapFeedback {static void perform(View v){}}
class UserConfig {
    static final int MAX_ACCOUNT_COUNT=4,MAX_ACCOUNT_DEFAULT_COUNT=3;
    static boolean hasPremiumOnAccounts(){throw new AssertionError("real account read");}
    static int getActivatedAccountsCount(){throw new AssertionError("real account read");}
    static UserConfig getInstance(int a){throw new AssertionError("real account read");}
    boolean isClientActivated(){throw new AssertionError("real account read");}
    TLRPC.User getCurrentUser(){throw new AssertionError("real account read");}
}
class TLRPC {static class User {}}
class SettingsActivity extends BaseFragment {}
class LoginActivity extends BaseFragment {LoginActivity(int i){}}
class PlayerColors {
    int primary,onSurface,surfaceContainer,outlineVariant,secondaryContainer,onSecondaryContainer,surfaceHigh;
    static PlayerColors fromTheme(Theme.ResourcesProvider p){throw new AssertionError("profile color host");}
}
class BackupImageView extends View {
    BackupImageView(Context c){super(c);}
    static class ImageReceiver {void setCurrentAccount(int a){throw new AssertionError("real account read");}}
    ImageReceiver getImageReceiver(){throw new AssertionError("real account read");}
    void setForUserOrChat(TLRPC.User u,AvatarDrawable d){throw new AssertionError("real account read");}
}
class AvatarDrawable {void setInfo(int a,TLRPC.User u){throw new AssertionError("real account read");}}
class ExpressiveSettings {static void cookie(Path p,float x,float y,float r,int n,float f){throw new AssertionError("profile avatar shape");}}
class ChatHeaderUiHelper {
    static int getHeaderStyle(){return 0;}
    static int getHeaderButtonFillColor(Theme.ResourcesProvider p,int s){return Theme.getColor(Theme.key_windowBackgroundWhite,p);}
    static int getHeaderButtonIconColor(Theme.ResourcesProvider p,int s){return Theme.getColor(Theme.key_windowBackgroundWhiteBlackText,p);}
    static int getHeaderPositiveFillColor(Theme.ResourcesProvider p,int s){return Theme.getColor(Theme.key_windowBackgroundWhiteBlueText,p);}
    static int getHeaderPositiveIconColor(Theme.ResourcesProvider p,int s){return Theme.getColor(Theme.key_windowBackgroundWhite,p);}
}
class SettingsRowScroll {
    static class Route {
        Route(BaseFragment f,Supplier<RecyclerListView> l,BooleanSupplier b,BooleanSupplier n){}
        void request(IntSupplier row,Runnable unknown){throw new AssertionError("host settings navigation");}
        void cancel(){} void resume(){}
    }
}
class SettingsHelper{interface Callback{void presentFragment(BaseFragment f);}}
class SettingsSearchResult {SettingsSearchResult(int i,String t,String a,String b,int res,Runnable r){}}
class LinearLayoutManager {static final int VERTICAL=1; LinearLayoutManager(Context c,int o,boolean r){}}
class ActionBar {
    static abstract class ActionBarMenuOnItemClick {public abstract void onItemClick(int id);}
    void setBackButtonImage(int r){}void setAllowOverlayTitle(boolean a){}void setTitle(CharSequence s){}
    void setActionBarMenuOnItemClick(ActionBarMenuOnItemClick l){}
    Menu createMenu(){return new Menu();}
    static class Menu { View addItem(int id,int icon,Theme.ResourcesProvider rp){return new View(ApplicationLoader.applicationContext);} }
}
class SectionsScrollView extends ScrollView {
    SectionsScrollView(Context c,LinearLayout content,Theme.ResourcesProvider rp){super(c);}
    void setDrawBackground(boolean enabled){} void setDrawSectionSurfaces(boolean enabled){} void setDrawSectionCorners(boolean enabled){}
}
class Utilities {static class Queue {void postRunnable(Runnable r){throw new AssertionError("host global queue");}} static Queue globalQueue;}
class HeaderCell extends View {HeaderCell(Context c){super(c);} void setText(CharSequence t){}}
class TextCheckCell extends View {
    TextCheckCell(Context c){super(c);}void setWrapTitle(boolean b){}void setTextAndCheck(String t,boolean b,boolean d){}
    void setTextAndValueAndCheck(String t,String v,boolean b,boolean w,boolean d){}
}
class TextSettingsCell extends View {
    TextSettingsCell(Context c){super(c);}void setTextColor(int c){}void setText(String t,boolean d){}void setTextAndValue(String t,String v,boolean d){}
}
class TextInfoPrivacyCell extends View {TextInfoPrivacyCell(Context c){super(c);}void setText(CharSequence t){}}
public class DockEditorTest extends Instrumentation {
    public static class Host extends Activity {}
    private Host activity;
    private AlertDialog dialog;
    private final class TestSettings extends FloatingDockSettingsActivity {
        @Override public Activity getParentActivity(){return activity;}
        @Override public Dialog showDialog(Dialog value){
            dialog=(AlertDialog)value;
            dialog.show();
            return value;
        }
        @Override public Dialog showDialog(Dialog value,DialogInterface.OnDismissListener listener){
            value.setOnDismissListener(listener);
            return showDialog(value);
        }
    }

    <T> List<T> views(View root,Class<T> type){
        List<T> matches=new ArrayList<>();
        if(type.isInstance(root))matches.add(type.cast(root));
        if(root instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)matches.addAll(views(group.getChildAt(i),type));
        return matches;
    }
    void dialogs(Host host){
        activity=host;
        TestSettings settings=new TestSettings();
        Map<String,Object> draft=Map.of("order","chats,calls","bar_color","#29765C");
        runOnMainSync(()->{
            Theme.dark=false;
            FloatingDockConfig.resetAll();
            settings.editIcons("chats");
            var icons=views(dialog.getWindow().getDecorView(),RadioButton.class);
            check(icons.size()==8,"icon choices");
            icons.get(3).performClick();icons.get(6).performClick();
            check(icons.get(4).getCompoundDrawablesRelative()[2]!=null,"selected fallback missing");
            dialog.cancel();
            check(FloatingDockConfig.num("icon_normal_chats")==0&&FloatingDockConfig.num("icon_active_chats")==0,"cancelled icons saved");
            settings.editIcons("chats");
            icons=views(dialog.getWindow().getDecorView(),RadioButton.class);
            icons.get(3).performClick();icons.get(6).performClick();
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        });
        waitForIdleSync();
        runOnMainSync(()->{
            check(FloatingDockConfig.num("icon_normal_chats")==3&&FloatingDockConfig.num("icon_active_chats")==2,"icons not saved");
            FloatingDockConfig.step(false);
            check(FloatingDockConfig.num("icon_normal_chats")==0&&FloatingDockConfig.num("icon_active_chats")==0,"icons need two undo steps");
            check(settings.applySections(draft,"Набор"),"import dialog did not open");
        });
        waitForIdleSync();
        runOnMainSync(()->{
            View root=dialog.getWindow().getDecorView();
            var groups=views(root,CheckBox.class);
            check(groups.size()==2,"absent groups visible");
            check(views(root,FloatingDockView.class).size()==1,"missing sample");
            groups.get(0).performClick();groups.get(1).performClick();
            check(!dialog.getButton(DialogInterface.BUTTON_POSITIVE).isEnabled(),"empty selection accepted");
            for(TextView action:views(root,TextView.class))if(action.getText().equals("Только сохранить"))action.performClick();
            var saved=new FloatingDockConfig.Library(false);
            check(saved.get("Набор")!=null&&FloatingDockConfig.str("bar_color").isEmpty(),"save-only changed live dock or lost config");
            saved.delete("Набор");
        });
    }
    int passed;
    String error;
    List<String> failures=new ArrayList<>();
    void check(boolean ok,String name){if(ok)passed++;else failures.add(name);}
    void layout(View root,int w,int h){
        root.measure(View.MeasureSpec.makeMeasureSpec(dp(w),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(dp(h),View.MeasureSpec.EXACTLY));
        root.layout(0,0,root.getMeasuredWidth(),root.getMeasuredHeight());
    }
    void save(View root,String name)throws Exception{
        Bitmap bitmap=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(bitmap));
        try(OutputStream out=getTargetContext().openFileOutput(name+".png",0)){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}
        bitmap.recycle();
    }
    void presets(){
        FloatingDockConfig.set("icon_active_chats",3);
        FloatingDockConfig.set("search_border_width",2);
        check(FloatingDockConfig.APPEARANCE_PRESETS.length==18,"missing catalog entries");
        for (int i=1;i<=18;i++) {
            FloatingDockConfig.applyAppearancePreset(i);
            String data=FloatingDockConfig.exportJson();
            var parsed=FloatingDockConfig.parseJson(data);
            check(parsed.equals(FloatingDockConfig.parseJson(data.replace("floatingdock","floating_dock"))),"legacy import "+i);
            check(parsed.entrySet().containsAll(FloatingDockConfig.APPEARANCE_PRESETS[i-1].values.entrySet()),"lost values "+i);
            check(FloatingDockConfig.num("icon_active_chats")==3 && FloatingDockConfig.num("search_border_width")==2,"style erased customization");
            check(FloatingDockConfig.num("style_preset")==i,"wrong active style "+i);
        }
        FloatingDockConfig.resetAll();
        for(int placement=0;placement<=2;placement++)for(var preset:FloatingDockConfig.PRESETS){
            FloatingDockConfig.set("search_placement",placement);
            List<String> preview=FloatingDockConfig.saveButtons(preset.keys);
            String scenario=preset.en+" placement="+placement;
            check(preview.equals(preset.keys)&&preview.equals(FloatingDockConfig.enabledKeys()),"preset changed on reopen "+scenario);
            if(placement==2&&!preset.keys.contains("search"))check(FloatingDockConfig.num("search_placement")==2,"hidden search restored");
            var saved=FloatingDockConfig.parseJson(FloatingDockConfig.exportJson());
            FloatingDockConfig.resetAll();FloatingDockConfig.apply(saved);
            check(FloatingDockConfig.enabledKeys().equals(preview),"restore "+scenario);
        }
        FloatingDockConfig.set("label_chats","1234567890123456789012345678901🌿");
        String label=FloatingDockConfig.label("chats");
        check(!Character.isHighSurrogate(label.charAt(label.length()-1)),"split emoji");
    }
    void interchange() throws Exception {
        String config=FloatingDockConfig.exportJson();
        try {
            check(FloatingDockConfig.parseJson("\ufeff```json\n"+config+"\n```").equals(FloatingDockConfig.snapshot(false)),"message round trip");
        } catch(IllegalArgumentException invalid) { check(false,"rejected a message with fenced JSON"); }
        for (String broken : new String[]{config.replace("\"schema\": 1", "\"schema\": 1.9"),
                config.replace("floatingdock\"", "floatingdock\", \"note\":\""+"я".repeat(8100)+"\"")}) {
            try { FloatingDockConfig.parseJson(broken); check(false,"accepted invalid schema or oversize config"); }
            catch(IllegalArgumentException expected) { check(true,"invalid import rejected"); }
        }
        check(Integer.valueOf(18).equals(FloatingDockConfig.clean(Collections.singletonMap("search_icon_dp",5)).get("search_icon_dp")),"tiny search icon");
        File cache=getTargetContext().getCacheDir();
        Map<String,Object> original=FloatingDockConfig.snapshot(false);
        File first=FloatingDockConfig.shareFile(cache, original, "Тёплый вечер");
        File second=FloatingDockConfig.shareFile(cache, original, null);
        check(first.getName().endsWith(".fdock")&&!first.equals(second)&&first.isFile(),"lost previous share");
        try(InputStream in=new FileInputStream(first)){
            var doc=FloatingDockConfig.readDocument(in);
            check("Тёплый вечер".equals(doc.name)&&original.equals(doc.values),"file round trip");
        } finally { first.delete(); second.delete(); }
        var oversize=new ByteArrayInputStream(new byte[512000]);
        try{FloatingDockConfig.readDocument(oversize);check(false,"accepted oversize file");}
        catch(IOException expected){check(oversize.available()==512000-16001,"unbounded read");}
        for(String sample:new String[]{/* CONFIG EXAMPLES */}){
            var document=FloatingDockConfig.parseDocument(sample);
            check(!document.name.isEmpty()&&document.values.equals(FloatingDockConfig.parseJson(FloatingDockConfig.exportJson(document.values))),"config sample "+document.name);
        }
    }
    void history(){
        FloatingDockConfig.resetAll();
        var base=FloatingDockConfig.snapshot(false);
        int[] updates={0};Runnable onUpdate=()->updates[0]++;
        FloatingDockConfig.addChangeListener(onUpdate);
        FloatingDockConfig.applyAppearancePreset(16);
        var northern=FloatingDockConfig.snapshot(false);
        check(updates[0]==1&&!base.equals(northern),"preset must be one change");
        FloatingDockConfig.step(false);
        check(base.equals(FloatingDockConfig.snapshot(false)),"incomplete undo");
        FloatingDockConfig.apply(base);
        check(FloatingDockConfig.historySize(true)==1&&updates[0]==2,"no-op cleared redo");
        FloatingDockConfig.step(true);
        check(northern.equals(FloatingDockConfig.snapshot(false)),"incomplete redo");
        FloatingDockConfig.step(false);
        FloatingDockConfig.set("label_chats","Заметки");
        check(FloatingDockConfig.historySize(true)==0,"old redo branch");
        FloatingDockConfig.set("search_placement",0);
        FloatingDockConfig.applyAppearancePreset(16);
        FloatingDockConfig.set("search_size",57);
        check(FloatingDockConfig.num("style_preset")==16,"search cleared preset");
        var prefs=NekoConfig.getPreferences();
        prefs.edit().remove("OEFD_styles:native_v2").putString("OEFD_studio:_dock_styles_v1",
                "[{\"id\":\"0123456789abcdef\",\"name\":\"Мой старый стиль\",\"settings\":{\"bar_color\":\"#123456\"}}]").apply();
        var migrated = new FloatingDockConfig.Library(true);
        check("#123456".equals(migrated.get("Мой старый стиль").get("bar_color")), "Studio style wasn't migrated");
        migrated.delete("Мой старый стиль");
        check(new FloatingDockConfig.Library(true).get("Мой старый стиль")==null, "deleted migrated style returned");
        check(prefs.contains("OEFD_studio:_dock_styles_v1"), "old library was destroyed");
        var styles=new FloatingDockConfig.Library(true);
        String a=styles.add("Мята",null), b=styles.add("Мята",a);
        check("Мята (2)".equals(b)&&styles.get(a).equals(styles.get(b)),"duplicate style");
        styles.rename(b,"Мох");
        styles=new FloatingDockConfig.Library(true);
        check(styles.get(b)==null && styles.get("Мох").equals(styles.get(a)),"style reload");
        check(!styles.get(a).containsKey("order")&&!styles.get(a).containsKey("label_chats")&&!styles.get(a).containsKey("search_size"),"style contains layout");
        var profiles=new FloatingDockConfig.Library(false);
        String p=profiles.add("День",null);
        FloatingDockConfig.resetAll();
        check(new FloatingDockConfig.Library(false).get(p).equals(profiles.get(p)),"reset cleared profiles");
        FloatingDockConfig.apply(styles.get(a));
        check(FloatingDockConfig.str("label_chats").isEmpty()&&FloatingDockConfig.num("search_placement")==1,"style changed buttons");
        FloatingDockConfig.apply(FloatingDockConfig.selectSections(profiles.get(p),FloatingDockConfig.BUTTONS_GROUP));
        check("Заметки".equals(FloatingDockConfig.label("chats"))&&!FloatingDockConfig.enabledKeys().contains("search"),"partial button import changed search");
        FloatingDockConfig.apply(FloatingDockConfig.selectSections(profiles.get(p),FloatingDockConfig.SEARCH));
        check(FloatingDockConfig.enabledKeys().contains("search")&&FloatingDockConfig.num("search_size")==57,"search section missing");
        FloatingDockConfig.set("icon_size",31);
        check(FloatingDockConfig.num("style_preset")==0,"custom size still marked as preset");
        for(int i=0;i<25;i++)FloatingDockConfig.saveColor("bar_color",String.format(Locale.ROOT,"#%06X",i));
        check(FloatingDockConfig.historySize(false)==20,"undo limit");
        var colors=FloatingDockConfig.recentColors();
        check(colors.size()==12&&"#000018".equals(colors.get(0)),"recent colors");
        for(int i=0;i<20;i++)FloatingDockConfig.step(false);
        check(FloatingDockConfig.str("bar_color").equals("#000004")&&FloatingDockConfig.historySize(false)==0,"bounded undo");
        check(!FloatingDockConfig.exportJson().contains("Мята")&&!FloatingDockConfig.exportJson().contains("День"),"exported libraries");
        styles.delete(a);styles.delete("Мох");profiles.delete(p);
        check(new FloatingDockConfig.Library(true).names().isEmpty(),"deleted style came back");
        FloatingDockConfig.removeChangeListener(onUpdate);
    }
    void icons(Host host){
        Context ctx=new ContextWrapper(host){
            final IconsResources resources=new IconsResources(host.getResources());
            @Override public Resources getResources(){return resources;}
        };
        IconPackManager.target=R.drawable.menu_chats;
        Drawable icon=FloatingDockIcons.stockIcon(ctx,"chats",Color.BLACK,false);
        check(icon!=null&&icon==IconPackManager.lastIcon,"same-size replacement ignored");
        FloatingDockConfig.set("icon_source",1);
        check(FloatingDockIcons.stockIcon(ctx,"chats",Color.BLACK,true)==null,"material override");
        for(int start:new int[]{0,1}){
            var resources=new IconsResources(host.getResources());
            for(int selected:new int[]{start,1-start,start}){
                NaConfig.pack=selected;
                Bitmap actual=((BitmapDrawable)resources.getDrawable(R.drawable.msg_reset)).getBitmap();
                Bitmap expected=((BitmapDrawable)host.getDrawable(selected==1?R.drawable.msg_edit:R.drawable.msg_reset)).getBitmap();
                check(actual.sameAs(expected),"stale base icon "+start+" -> "+selected);
            }
        }
        NaConfig.pack=0;
    }
    void picker(Host host){
        FrameLayout content=new FrameLayout(host);host.setContentView(content);
        var picker=new IconPickerView(host);content.addView(picker);picker.showFab();layout(picker,411,780);
        View panel=picker.getChildAt(0),fab=picker.getChildAt(1);
        check(fab.getAlpha()==1&&fab.getScaleX()==1,"picker initially invisible without motion");
        float x=fab.getX(),y=fab.getY();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_CANCEL}){
            MotionEvent e=MotionEvent.obtain(1,2,action,action==MotionEvent.ACTION_DOWN?dp(16):-dp(110),dp(10),0);
            fab.dispatchTouchEvent(e);e.recycle();
        }
        check(x==fab.getX()&&y==fab.getY()&&panel.getVisibility()==View.GONE,"cancel moved the editor");
        layout(picker,290,245);
        check(fab.getX()>=0&&fab.getY()>=0&&fab.getX()+fab.getWidth()<=picker.getWidth()&&fab.getY()+fab.getHeight()<=picker.getHeight(),"button outside resized window");
        check(fab.performClick()&&picker.onBackPressed(false)&&panel.getVisibility()==View.VISIBLE,"accessible open");
        picker.showIconList(true);layout(picker,290,245);
        check(panel.getTop()>=0&&panel.getBottom()<=picker.getHeight(),"editor title cut off in landscape");
        check(picker.onBackPressed(true)&&panel.getVisibility()==View.GONE&&!picker.onBackPressed(false),"back did not close immediately");
        int[] ended={0};picker.dismiss(()->ended[0]++);check(ended[0]==1,"delayed dismiss with motion off");
        content.removeView(picker);
    }
    void drafts(Host host)throws Exception{
        FloatingDockConfig.resetAll();
        var before=FloatingDockConfig.snapshot(false);
        int[] events={0}; Runnable changed=()->events[0]++;
        FloatingDockConfig.addChangeListener(changed);
        FrameLayout parent=new FrameLayout(host);host.setContentView(parent);
        Map<String,Object> values=FloatingDockConfig.clean(Map.of("order","calls,chats", "bar_color","#29765C", "height_dp",78,
            "label_calls","Семья","search_placement",2,"animation_ms",125));
        var library=new FloatingDockConfig.Library(false);
        String name=library.importDocument("Вечер",values);
        check(new FloatingDockConfig.Library(false).get(name).equals(FloatingDockConfig.merged(values)),"saved partial import lost keys");
        for (int mask=0;mask<=15;mask++) {
            var changes=FloatingDockConfig.selectSections(values,mask);
            var view=FloatingDockView.thumbnail(host,null,changes);
            parent.addView(view);layout(parent,320,120);
            check(view.build(),"sample failed "+mask);layout(parent,320,120);
            check(view.keys.get(0).equals((mask&2)!=0?"calls":"chats"),"preview changed order "+mask);
            check(view.getHeight()==dp((mask&1)!=0?78:66),"preview changed height "+mask);
            check((view.search==null)==((mask&4)!=0),"preview changed search "+mask);
            check(view.thumbnail.get("animation_ms").equals((mask&8)!=0?125:320),"preview changed motion "+mask);
            if(mask==15)save(parent,"merged-configuration");
            parent.removeView(view);
            check(events[0]==0 && before.equals(FloatingDockConfig.snapshot(false)),"preview or library wrote live values");
        }
        FloatingDockConfig.apply(FloatingDockConfig.selectSections(values,3));
        check(events[0]==1 && FloatingDockConfig.num("search_placement")==1 && FloatingDockConfig.num("animation_ms")==320,"partial commit");
        FloatingDockConfig.step(false);
        check(before.equals(FloatingDockConfig.snapshot(false)),"partial undo");
        check(new FloatingDockConfig.Library(false).get(name).get("animation_ms").equals(125),"partial commit changed library");
        library.delete(name);
        FloatingDockConfig.removeChangeListener(changed);
    }
    void preview(Host host)throws Exception{
        FrameLayout parent=new FrameLayout(host);
        host.setContentView(parent);
        TextView feedback=new TextView(host);
        for(int style:new int[]{1,7,11,16,17,18}){
            FloatingDockConfig.applyAppearancePreset(style);
            FloatingDockConfig.saveButtons(Arrays.asList("chats","contacts","profile","settings"));
            var before=FloatingDockConfig.snapshot(false);
            var view=FloatingDockView.preview(feedback,null);
            parent.addView(view);
            layout(parent,320,150);
            check(view.build(),"failed to build sample "+style);
            layout(parent,320,150);
            view.syncIndicator();
            check(view.getWidth()<=dp(320)&&view.getHeight()>=dp(48),"sample bounds "+style);
            for(var slot:view.slots)check(slot.slot.getWidth()>=dp(48),"compressed tap target");
            for(var slot:view.slots){
                Rect icon=new Rect(0,0,slot.img.getWidth(),slot.img.getHeight());
                view.scroller.offsetDescendantRectToMyCoords(slot.img,icon);
                check(icon.left>=0&&icon.right<=view.scroller.getWidth(),"icon outside dock "+style+" "+icon+" in "+view.scroller.getWidth());
            }
            check(view.slots.get(1).slot.performClick()&&feedback.getText().equals(FloatingDockConfig.label("contacts")),"sample selection");
            view.togglePreviewSearch();
            check(view.searchTarget==0,"sample search did not hide");
            view.togglePreviewSearch();
            check(view.searchTarget==1,"sample search did not return");
            if(style==16){
                check(view.slots.get(0).slot.performLongClick()&&view.popup!=null&&view.popup.isShowing(),"sample menu missing");
            }
            save(parent,"preview-"+style);
            parent.removeView(view);
            check(view.popup==null&&before.equals(FloatingDockConfig.snapshot(false)),"sample changed settings or leaked menu");
        }
    }
    void nativeStyles(Host host)throws Exception{
        FloatingDockConfig.resetAll();
        FloatingDockConfig.saveButtons(Arrays.asList("chats","contacts","profile","settings"));
        var before=FloatingDockConfig.snapshot(false);
        var prefsBefore=new LinkedHashMap<>(NekoConfig.getPreferences().getAll());
        int[] events={0};Runnable changed=()->events[0]++;
        FloatingDockConfig.addChangeListener(changed);
        FrameLayout parent=new FrameLayout(host);host.setContentView(parent);
        try {
            check(NativeDockPresets.ALL.size()==10,"missing native styles");
            for(var preset:NativeDockPresets.ALL)for(int width:new int[]{320,411}){
                Theme.dark=width==320;
                String scenario=preset.id+"-"+width;
                NativeDockPreview wrapper=new NativeDockPreview(host,null);
                wrapper.setDraft(preset.values);
                parent.addView(wrapper);layout(parent,width,250);
                var docks=views(wrapper,FloatingDockView.class);
                check(docks.size()==1,"missing native renderer "+scenario);
                FloatingDockView sample=docks.get(0);
                check(sample.build(),"native style build "+scenario);layout(parent,width,250);
                check(sample.thumbnail.entrySet().containsAll(preset.values.entrySet()),"draft style lost values "+scenario);
                View container=(View)sample.getParent();
                check(sample.getWidth()>0&&sample.getHeight()>=dp(48)&&sample.getLeft()>=0&&sample.getTop()>=0
                        &&sample.getRight()<=container.getWidth()&&sample.getBottom()<=container.getHeight(),"native style bounds "+scenario);
                check(sample.slots.size()==4&&sample.scroller.getWidth()>0,"native style missing tabs "+scenario);
                for(var slot:sample.slots){
                    check(slot.slot.getWidth()>=dp(48),"native style touch target "+scenario);
                    // A dense preset can scroll on a compact display. Each icon must be
                    // reachable in full, even if not all fit in the viewport at once.
                    int[] viewport=new int[2], icon=new int[2];
                    sample.scroller.getLocationOnScreen(viewport);
                    slot.img.getLocationOnScreen(icon);
                    int left=icon[0]-viewport[0];
                    sample.scroller.scrollTo(Math.max(0,sample.scroller.getScrollX()+left
                            +(slot.img.getWidth()-sample.scroller.getWidth())/2),0);
                    sample.scroller.getLocationOnScreen(viewport);
                    slot.img.getLocationOnScreen(icon);
                    left=icon[0]-viewport[0];
                    check(slot.img.getWidth()>0&&left>=0&&left+slot.img.getWidth()<=sample.scroller.getWidth(),"native style unreachable icon "+scenario);
                }
                sample.scroller.scrollTo(0,0);
                save(parent,"native-style-"+scenario);
                parent.removeView(wrapper);
                check(events[0]==0&&before.equals(FloatingDockConfig.snapshot(false))
                        &&prefsBefore.equals(NekoConfig.getPreferences().getAll()),"preview applied unconfirmed style "+scenario);
            }
        } finally {
            FloatingDockConfig.removeChangeListener(changed);
            Theme.dark=false;
        }
    }
    // Real MotionEvent coordinates: obtain in screen space, then translate to
    // the same local coordinates a handle normally receives from dispatch.
    boolean handleTouch(View handle,long down,long time,int action,float rawX,float rawY,float offsetX,float offsetY){
        MotionEvent event=MotionEvent.obtain(down,time,action,rawX,rawY,0);
        try {
            event.offsetLocation(-offsetX,-offsetY);
            check(Math.abs(event.getRawX()-rawX)<.5f&&Math.abs(event.getRawY()-rawY)<.5f
                    &&Math.abs(event.getX()-(rawX-offsetX))<.5f&&Math.abs(event.getY()-(rawY-offsetY))<.5f,
                    "native handle raw/local offset");
            return handle.dispatchTouchEvent(event);
        } finally { event.recycle(); }
    }
    boolean handleBatchedMove(View handle,long down,float rawX,float rawY,float firstX,float firstY,float offsetX,float offsetY){
        MotionEvent event=MotionEvent.obtain(down,down+10,MotionEvent.ACTION_MOVE,firstX,firstY,0);
        try {
            event.addBatch(down+20,rawX,rawY,1f,1f,0);
            event.offsetLocation(-offsetX,-offsetY);
            check(event.getHistorySize()==1&&Math.abs(event.getRawX()-rawX)<.5f&&Math.abs(event.getRawY()-rawY)<.5f
                    &&Math.abs(event.getHistoricalX(0)+offsetX-firstX)<.5f
                    &&Math.abs(event.getHistoricalY(0)+offsetY-firstY)<.5f,
                    "native handle batched raw/local history");
            return handle.dispatchTouchEvent(event);
        } finally { event.recycle(); }
    }
    void handleGestures(FloatingDockEditor editor,String key){
        View handle=editor.rows.get(0).getChildAt(2);
        check(handle.getWidth()>0&&handle.getHeight()>0,"native handle has layout "+key);
        // Keep the actual listener and position-picker construction, but never
        // show the dialog or choose an item. Every new gesture is read-only.
        int[] opened={0},changed={0};
        editor.owner=new BaseFragment(){
            @Override public Dialog showDialog(Dialog value){
                check(value instanceof AlertDialog,"native handle real picker "+key);
                opened[0]++;
                return value;
            }
        };
        Runnable listener=()->changed[0]++;
        Map<String,Object> before=FloatingDockConfig.snapshot(false);
        Map<String,?> prefsBefore=new HashMap<>(NekoConfig.getPreferences().getAll());
        List<String> order=new ArrayList<>(editor.sel);
        FloatingDockConfig.addChangeListener(listener);
        try {
            // Nonzero two-axis translation proves that getHistoricalX/Y are
            // local, rather than silently treating them as raw screen points.
            float ox=dp(213),oy=dp(347),x=ox+handle.getWidth()/2f,y=oy+handle.getHeight()/2f;
            float slop=ViewConfiguration.get(handle.getContext()).getScaledTouchSlop();
            float wiggle=slop/4f,far=Math.max(dp(100),slop*4f);
            long down=android.os.SystemClock.uptimeMillis();
            check(handle.performClick()&&opened[0]==1,"native handle direct click "+key);
            opened[0]=0;
            check(handleTouch(handle,down,down,MotionEvent.ACTION_DOWN,x,y,ox,oy),"native handle tap down consumed "+key);
            check(handleTouch(handle,down,down+10,MotionEvent.ACTION_UP,x,y,ox,oy)&&opened[0]==1,"native handle tap opens once "+key);
            opened[0]=0;down+=100;
            handleTouch(handle,down,down,MotionEvent.ACTION_DOWN,x,y,ox,oy);
            handleTouch(handle,down,down+10,MotionEvent.ACTION_MOVE,x-far,y,ox,oy);
            handleTouch(handle,down,down+20,MotionEvent.ACTION_UP,x-far,y,ox,oy);
            check(opened[0]==0,"native handle horizontal drag is not a tap "+key);
            opened[0]=0;down+=100;
            handleTouch(handle,down,down,MotionEvent.ACTION_DOWN,x,y,ox,oy);
            handleTouch(handle,down,down+10,MotionEvent.ACTION_MOVE,x,y+editor.rowH*2f,ox,oy);
            handleTouch(handle,down,down+20,MotionEvent.ACTION_MOVE,x,y,ox,oy);
            handleTouch(handle,down,down+30,MotionEvent.ACTION_UP,x,y,ox,oy);
            check(opened[0]==0,"native handle return is not a tap "+key);
            opened[0]=0;down+=100;
            handleTouch(handle,down,down,MotionEvent.ACTION_DOWN,x,y,ox,oy);
            handleTouch(handle,down,down+10,MotionEvent.ACTION_MOVE,x,y+editor.rowH,ox,oy);
            handleTouch(handle,down,down+20,MotionEvent.ACTION_CANCEL,x,y+editor.rowH,ox,oy);
            check(opened[0]==0&&editor.dragIndex==-1,"native handle CANCEL is not a tap "+key);
            opened[0]=0;down+=100;
            handleTouch(handle,down,down,MotionEvent.ACTION_DOWN,x,y,ox,oy);
            handleTouch(handle,down,down+10,MotionEvent.ACTION_UP,x-far,y,ox,oy);
            check(opened[0]==0,"native handle far UP is not a tap "+key);
            opened[0]=0;down+=100;
            handleTouch(handle,down,down,MotionEvent.ACTION_DOWN,x,y,ox,oy);
            check(handleBatchedMove(handle,down,x+wiggle,y+wiggle,x-far,y,ox,oy),"native handle batched MOVE consumed "+key);
            handleTouch(handle,down,down+30,MotionEvent.ACTION_UP,x+wiggle,y+wiggle,ox,oy);
            check(opened[0]==0,"native handle batched return is not a tap "+key);
            opened[0]=0;down+=100;
            handleTouch(handle,down,down,MotionEvent.ACTION_DOWN,x,y,ox,oy);
            handleBatchedMove(handle,down,x+wiggle,y+wiggle,x-wiggle,y-wiggle,ox,oy);
            handleTouch(handle,down,down+30,MotionEvent.ACTION_UP,x+wiggle,y+wiggle,ox,oy);
            check(opened[0]==1,"native handle within-slop history still taps "+key);
            check(changed[0]==0&&order.equals(editor.sel)&&before.equals(FloatingDockConfig.snapshot(false))
                    &&prefsBefore.equals(NekoConfig.getPreferences().getAll()),"native handle gesture changed config "+key);
        } finally {
            FloatingDockConfig.removeChangeListener(listener);
            editor.scroll.removeCallbacks(editor.refresh);
            editor.owner=null;
        }
    }
    void screen(Host host,int width,int height,float fontScale,boolean dark)throws Exception{
        Theme.dark=dark;
        Configuration config=new Configuration(host.getResources().getConfiguration());
        config.fontScale=fontScale;config.screenWidthDp=width;config.screenHeightDp=height;
        Context ctx=new ContextThemeWrapper(host.createConfigurationContext(config),android.R.style.Theme_Material_Light_NoActionBar);
        FloatingDockConfig.resetAll();FloatingDockConfig.set("icon_source",1);
        var editor=new FloatingDockEditor(ctx,null);editor.loadColors();
        editor.sel=new ArrayList<>(FloatingDockConfig.enabledKeys());
        View root=editor.buildUi();editor.render();layout(root,width,height);
        String key=width+(dark?"-dark":"-light");save(root,"editor-"+key);
        check(editor.rows.size()==editor.sel.size(),"row count");
        ViewGroup grid=(ViewGroup)editor.cardMain.getChildAt(1);
        check(grid.getChildAt(0).isSelected(),"selected tab not exposed");
        ViewGroup cell=(ViewGroup)grid.getChildAt(1);
        TextView name=(TextView)cell.getChildAt(1);
        check(name.getLayout()!=null&&name.getLayout().getLineWidth(0)<=name.getWidth()+1,"clipped chip "+key);
        handleGestures(editor,key);
        int n=editor.rows.size();String first=editor.sel.get(0);
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_CANCEL}){
            MotionEvent event=MotionEvent.obtain(1,2,action,0,action==MotionEvent.ACTION_DOWN?0:dp(125),0);
            editor.onHandle(editor.rows.get(0).getChildAt(2),0,event);event.recycle();
        }
        check(first.equals(editor.sel.get(0))&&editor.sel.size()==n,"cancel changed order");
        editor.move(0,n-1);
        check(first.equals(FloatingDockConfig.enabledKeys().get(n-1)),"tap reorder not persisted");
        editor.render();layout(root,width,height);
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP}){
            MotionEvent event=MotionEvent.obtain(1,2,action,0,action==MotionEvent.ACTION_DOWN?dp(700):0,0);
            editor.onHandle(editor.rows.get(n-1).getChildAt(2),n-1,event);event.recycle();
        }
        check(first.equals(FloatingDockConfig.enabledKeys().get(0)),"drag reorder not persisted");
        editor.shapeDialog=new Dialog(host);
        View shapes=editor.buildShapes(width);editor.refreshShapes();layout(shapes,width,height);save(shapes,"shapes-"+key);
        check(editor.shapeCells.size()==FloatingDockIcons.SEARCH_SHAPES.length,"shape count");
        for(int i=0;i<editor.shapeCells.size();i++){
            editor.shapeCells.get(i).performClick();
            check(editor.shapeCells.get(i).isSelected()&&i==FloatingDockConfig.num("search_shape"),"shape "+i);
        }
        View section=editor.shapeCells.get(0);boolean scrollable=false;
        while(section.getParent() instanceof View parent){
            if(parent instanceof ScrollView&&parent.getHeight()>dp(80))scrollable=true;
            section=parent;
        }
        check(scrollable,"shape picker inaccessible "+key);
    }
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        Host host=(Host)startActivitySync(new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        runOnMainSync(()->{try{
            ApplicationLoader.applicationContext=getTargetContext();AndroidUtilities.density=host.getResources().getDisplayMetrics().density;
            presets();interchange();history();icons(host);picker(host);screen(host,320,660,1.6f,true);screen(host,411,800,1f,false);screen(host,480,270,1.5f,true);
            drafts(host);preview(host);nativeStyles(host);
            if(!failures.isEmpty())throw new AssertionError(failures.toString());
        }catch(Throwable t){error=android.util.Log.getStackTraceString(t);}});
        try {
            if(error==null)dialogs(host);
            if(!failures.isEmpty())throw new AssertionError(failures.toString());
        }catch(Throwable t){error=android.util.Log.getStackTraceString(t);}
        finally{runOnMainSync(()->{if(dialog!=null)dialog.dismiss();host.finish();});}
        Bundle result=new Bundle();result.putString("stream",error==null?passed+" Android dock checks passed\n":error);finish(error==null?-1:0,result);
    }
}
