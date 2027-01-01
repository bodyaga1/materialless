import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import static app.materialless.settingssearcha11ytest.AndroidUtilities.dp;

class AndroidUtilities {
    static float density; static Typeface bold(){return Typeface.DEFAULT_BOLD;}
    // EXTRACT_DP
}
class LayoutHelper {
    static final int MATCH_PARENT=-1,WRAP_CONTENT=-2;
    // EXTRACT_LAYOUT
}
class R {
    static class drawable{static final int outline_header_search=10,cloud_sync=11;}
    static class string{static final int Search=20,AccDescrGoBack=21;}
}
class LocaleController {
    static boolean russian;
    static final String EN_SEARCH=/* EXTRACT_SEARCH */,EN_BACK=/* EXTRACT_BACK */;
    static String getString(int id){if(id==R.string.Search)return russian?"Поиск":EN_SEARCH;if(id==R.string.AccDescrGoBack)return russian?"Назад":EN_BACK;throw new AssertionError(id);}
}
class Theme {
    interface ResourcesProvider{}
    static Drawable createSelectorDrawable(int color){return createSelectorDrawable(color,1);}
    static Drawable createSelectorDrawable(int color,int type){return new RippleDrawable(ColorStateList.valueOf(0x22444444),null,new ColorDrawable(Color.WHITE));}
}
abstract class RLottieDrawable extends Drawable{}
class RLottieImageView extends ImageView {
    int resourceId;
    RLottieImageView(Context c){super(c);}
    @Override public void setImageResource(int id){resourceId=id;setImageDrawable(new ColorDrawable(0xff336699));}
    void setAnimation(RLottieDrawable d){throw new AssertionError("unexpected lottie path");}
}
class UnreadImageView extends ImageView {UnreadImageView(Context c){super(c);}}
class ActionBarMenuItem extends FrameLayout {
    private final Theme.ResourcesProvider resourcesProvider;
    private ActionBarMenu parentMenu;
    protected RLottieImageView iconView;
    protected TextView textView;
    private OnClickListener onClickListener;
    private Object popupLayout;
    private ArrayList<Object> lazyList;
    private boolean isSearchField;
    private FrameLayout searchContainer;
    Theme.ResourcesProvider fixtureProvider(){return resourcesProvider;}
    void toggleSubMenu(){throw new AssertionError("submenu not part of local toolbar test");}
    boolean toggleSearch(boolean openKeyboard){throw new AssertionError("embedded search field not part of test");}
    // EXTRACT_ITEM
}
class ActionBarMenu extends LinearLayout {
    protected ActionBar parentActionBar;
    protected boolean isActionMode;
    private boolean isCenteredTitle=false;
    private ArrayList<Integer> ids;
    // EXTRACT_MENU
}
class ActionBar extends FrameLayout {
    ActionBarMenu menu;
    ActionBarMenuOnItemClick actionBarMenuOnItemClick;
    int itemsActionModeBackgroundColor=0xffdddddd,itemsBackgroundColor=0xffeeeeee,itemsActionModeColor=0xff224466,itemsColor=0xff224466;
    UnreadImageView backButtonImageView;
    boolean actionModeVisible,isSearchFieldVisible;
    ActionBar(Context c){super(c);}
    void closeSearchField(){throw new AssertionError("embedded search field not part of test");}
    void onSearchFieldVisibilityChanged(boolean visible){throw new AssertionError("embedded search field not part of test");}
    void installBack(){createBackButtonImage();}
    // EXTRACT_BAR
}

public class SettingsToolbarSearchNativeTest extends Instrumentation {
    public static class Host extends Activity{}
    static final int MENU_SEARCH=2,MENU_CLOUD=1;
    static class SettingsActivity {static SettingsActivity forSearch(){return new SettingsActivity();}}
    static class OpenExteraCloudActivity {OpenExteraCloudActivity(){throw new AssertionError("cloud action forbidden in local test");}}
    final class Probe {
        final ActionBar actionBar;
        final Theme.ResourcesProvider provider=new Theme.ResourcesProvider(){};
        int searchCalls,backCalls;String route;
        Probe(Context c,boolean material){actionBar=new ActionBar(c);actionBar.installBack();if(material)material();else extera();}
        Theme.ResourcesProvider getResourceProvider(){return provider;}
        String getString(int id){return LocaleController.getString(id);}
        void presentFragment(Object value){if(!(value instanceof SettingsActivity))throw new AssertionError("unexpected fragment");route="fragment";searchCalls++;}
        void showSettingsSearchDialog(){route="dialog";searchCalls++;}
        void finishFragment(){backCalls++;}
        void material(){
            // EXTRACT_MATERIAL
        }
        void extera(){
            // EXTRACT_EXTERA
        }
        ActionBarMenuItem find(int id){for(int i=0;i<actionBar.menu.getChildCount();i++){View v=actionBar.menu.getChildAt(i);if(v.getTag() instanceof Integer&&((Integer)v.getTag())==id)return (ActionBarMenuItem)v;}return null;}
    }
    int checks;
    void check(boolean yes,String message){if(!yes)throw new AssertionError(message);checks++;}
    void ui(Runnable task){AtomicReference<Throwable> error=new AtomicReference<>();runOnMainSync(()->{try{task.run();}catch(Throwable e){error.set(e);}});if(error.get()!=null)throw new AssertionError(error.get());}
    void awaitUi(BooleanSupplier predicate,String message){long deadline=SystemClock.uptimeMillis()+3000;while(SystemClock.uptimeMillis()<deadline){AtomicBoolean ready=new AtomicBoolean();ui(()->ready.set(predicate.getAsBoolean()));if(ready.get())return;SystemClock.sleep(16);}throw new AssertionError(message);}
    void runCase(Host active,boolean material,boolean russian){
        AtomicReference<Probe> ref=new AtomicReference<>();
        ui(()->{LocaleController.russian=russian;Probe p=new Probe(active,material);FrameLayout root=new FrameLayout(active);root.addView(p.actionBar,new FrameLayout.LayoutParams(-1,dp(54),Gravity.TOP));active.setContentView(root);ref.set(p);});
        waitForIdleSync();Probe p=ref.get();
        awaitUi(()->p.find(MENU_SEARCH)!=null&&p.find(MENU_SEARCH).isAttachedToWindow()&&p.find(MENU_SEARCH).isShown()&&p.find(MENU_SEARCH).getWidth()==dp(48)&&active.hasWindowFocus(),"native toolbar not attached/visible/focused");
        ui(()->{
            ActionBarMenuItem search=p.find(MENU_SEARCH);
            check(p.actionBar.menu.getChildCount()==(material?1:2),"same toolbar action count");
            check(search!=null&&search.iconView.resourceId==R.drawable.outline_header_search&&search.fixtureProvider()==p.provider,"actual menu creation identity/icon/provider");
            check(p.searchCalls==0&&p.backCalls==0,"construction dispatches nothing");
            if(!material){ActionBarMenuItem cloud=p.find(MENU_CLOUD);check(cloud!=null&&cloud.iconView.resourceId==R.drawable.cloud_sync&&cloud.fixtureProvider()==p.provider&&cloud.getContentDescription()==null,"cloud untouched/not activated");}
            check(search.isImportantForAccessibility()&&search.iconView.getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_NO&&!search.iconView.isClickable(),"real owner not icon child");
            AccessibilityNodeInfo node=search.createAccessibilityNodeInfo();
            try{
                check(ImageButton.class.getName().contentEquals(node.getClassName()),"actual native ImageButton role");
                String expected=LocaleController.getString(R.string.Search);
                check(node.getContentDescription()!=null&&expected.contentEquals(node.getContentDescription()),"native localized content description expected="+expected+" got="+node.getContentDescription());
                check(node.isVisibleToUser()&&node.isClickable()&&(node.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0,"native visible search ACTION_CLICK");
            }finally{node.recycle();}
            check(search.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null),"actual native action accepted");
            check(p.searchCalls==1&&p.backCalls==0&&(material?"fragment":"dialog").equals(p.route),"actual toolbar callback exactly once");
            check(LocaleController.getString(R.string.AccDescrGoBack).contentEquals(p.actionBar.backButtonImageView.getContentDescription()),"back label unaffected");
            check(p.actionBar.backButtonImageView.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null),"native back action accepted");
            check(p.backCalls==1&&p.searchCalls==1,"back callback unchanged/no duplicate search");
        });
    }
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        Bundle report=new Bundle();Host host=null;Throwable failure=null;
        try{host=(Host)startActivitySync(new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));Host active=host;ui(()->AndroidUtilities.density=active.getResources().getDisplayMetrics().density);for(boolean material:new boolean[]{true,false})for(boolean russian:new boolean[]{false,true})runCase(host,material,russian);}
        catch(Throwable e){failure=e;}
        finally{try{if(host!=null){Host h=host;ui(h::finish);}}catch(Throwable e){if(failure==null)failure=e;}}
        report.putString("stream",failure==null?checks+" Android settings toolbar search checks passed; English resource / simulated RU; native ACTION_CLICK, reduced toolbar renderer":android.util.Log.getStackTraceString(failure));
        finish(failure==null?-1:0,report);
    }
}
