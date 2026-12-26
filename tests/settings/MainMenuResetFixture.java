import java.util.*;

/** Production editor reset methods and real layout storage, with only synthetic config/visibility. */
public class MainMenuResetFixture {
    static void require(boolean value,String label) { if (!value) throw new AssertionError(label); }
    static void reset(boolean bottomHidden) {
        AppearanceConfig.mainMenuLayout.value="";
        AppearanceConfig.mainMenuLayout.writes=0;
        MainTabsLayout.hidden=bottomHidden;
        AndroidUtilities.updates=0;
    }
    static void defaultAndExplicitDefault(boolean bottomHidden) {
        reset(bottomHidden);
        Editor editor=new Editor();
        editor.refresh(false);
        require(!MainMenuLayout.isCustomized()&&editor.resetItem.visibility==View.GONE,"fresh raw empty default hides reset");
        require(AppearanceConfig.mainMenuLayout.writes==0,"reading default and drawing button never persists layout");
        List<Integer> visible=MainMenuLayout.getLayout();
        List<Integer> hidden=new ArrayList<>(MainMenuLayout.getHiddenItems());
        Collections.reverse(hidden);
        MainMenuLayout.save(visible,hidden);
        require(MainMenuLayout.isCustomized()&&MainMenuLayout.getLayout().equals(MainMenuLayout.getDefaultLayout()),"saved hidden order has identical visible default but actual customized state");
        editor.refresh(true);
        require(editor.resetItem.visibility==View.VISIBLE&&AndroidUtilities.lastAnimated,"hidden-only/default-visible customization offers reset");
        int updates=AndroidUtilities.updates;
        editor.refresh(true);
        require(AndroidUtilities.updates==updates,"stable visible reset does not reanimate unnecessarily");
        editor.stableDividerIds.add(-2000); editor.nextDividerId=-2001;
        editor.reset();
        require(!MainMenuLayout.isCustomized()&&AppearanceConfig.mainMenuLayout.String().isEmpty(),"reset truly restores raw default/legacy overflow path");
        require(MainMenuLayout.getLayout().equals(MainMenuLayout.getDefaultLayout()),"reset restores correct current bottom-bar default");
        require(editor.resetItem.visibility==View.GONE&&editor.stableDividerIds.isEmpty()&&editor.nextDividerId==-2000,"reset hides affordance and clears editor divider identities");
    }
    static void explicitSameOrderAndVisibleChange() {
        reset(false);Editor editor=new Editor();editor.refresh(false);
        // Even explicitly saving the exact visible AND hidden defaults changes
        // DialogsActivity from its legacy hardcoded menu to the configured path.
        MainMenuLayout.save(MainMenuLayout.getLayout(),MainMenuLayout.getHiddenItems());
        require(MainMenuLayout.getLayout().equals(MainMenuLayout.getDefaultLayout()),"visible list remains exact default");
        editor.refresh(true);require(editor.resetItem.visibility==View.VISIBLE,"exact default-looking explicit save remains resettable");
        editor.reset();
        ArrayList<Integer> visible=MainMenuLayout.getLayoutMutable();
        visible.add(1,MainMenuItem.DIVIDER.getId());visible.add(1,MainMenuItem.DIVIDER.getId());
        MainMenuLayout.save(visible,MainMenuLayout.getHiddenItems());editor.refresh(true);
        require(editor.resetItem.visibility==View.VISIBLE&&Collections.frequency(MainMenuLayout.getLayout(),-1)==2,"customized visible repeated dividers still show reset");
        editor.reset();require(editor.resetItem.visibility==View.GONE&&Collections.frequency(MainMenuLayout.getLayout(),-1)==0,"reset removes explicit repeated dividers");
    }
    public static void main(String[] args) {
        defaultAndExplicitDefault(false);defaultAndExplicitDefault(true);explicitSameOrderAndVisibleChange();
        System.out.println("Actual main menu editor reset: raw default, explicit default/hidden reorder, both bottom modes and dividers passed");
    }
}
class Editor {
    static final int DIVIDER_ID_BASE=-2000;
    final ArrayList<Integer> stableDividerIds=new ArrayList<>();int nextDividerId=DIVIDER_ID_BASE;
    ActionBarMenuItem resetItem=new ActionBarMenuItem();
    void refresh(boolean animated){updateResetButtonVisibility(animated);} void reset(){resetMenuLayout();}
    void update(){updateResetButtonVisibility(true);}
    //PRODUCTION_EDITOR
}
//PRODUCTION_LAYOUT
//PRODUCTION_ITEM
class AppearanceConfig {
    static final ConfigItem mainMenuLayout=new ConfigItem();static void ensureLoaded(){}
}
class ConfigItem {
    String value="";int writes;String String(){return value;}void setConfigString(String value){this.value=value;writes++;}
}
class MainTabsLayout {static boolean hidden;static boolean isBottomNavigationHidden(){return hidden;}}
class View {static final int VISIBLE=0,GONE=8;}
class ActionBarMenuItem {int visibility=View.VISIBLE;int getVisibility(){return visibility;}}
class AndroidUtilities {
    static int updates;static boolean lastAnimated;
    static void updateViewVisibilityAnimated(ActionBarMenuItem item,boolean visible,float scale,boolean animated){
        updates++;lastAnimated=animated;item.visibility=visible?View.VISIBLE:View.GONE;
    }
}
