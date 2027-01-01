"""Exercise actual tab selection and gesture mappings across dock configurations."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"


@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"), reason="JDK required")
@pytest.mark.parametrize("scenario", ["matrix", "read_budget"])
def test_tab_gesture_preserves_mapping_with_one_config_snapshot_per_loop(tmp_path, scenario):
    tabs = (JAVA / "org/telegram/ui/MainTabsActivity.java").read_text(encoding="utf-8")
    stock = (JAVA / "tw/nekomimi/nekogram/helpers/MainTabsHelper.java").read_text(encoding="utf-8")
    methods = "\n".join(java_block(tabs, signature) for signature in (
        "private java.util.List<String> dockPagerKeys()", "private boolean usesDockPager()",
        "private int dockPagePosition(", "private int indexToPosition(int index)",
        "private boolean isFeedTabEnabled()", "private int getPositionChats()",
        "private int getPositionContacts()", "private int getPositionCallsOrSettings()",
        "private int getPositionProfile()", "public void selectTab(int position, boolean animated)",
        "public void setGestureSelectedOverride(float animatedPosition, boolean allow)"))
    for signature in ("private java.util.List<String> dockPageSnapshot()", "private int indexToPosition(int index, "):
        if signature in tabs:
            methods += "\n" + java_block(tabs, signature)
    methods = methods.replace("app.exteraless.appearance.FloatingDockConfig", "FloatingDockConfig")
    fallback = "\n".join(java_block(stock, signature) for signature in (
        "public static boolean isFeedTabShown()", "public static boolean hasContactsOrFeedTab()",
        "public static int getChatsPosition()", "public static int getContactsPosition()",
        "public static int getCallsOrSettingsPosition()", "public static int getProfilePosition()"))
    harness = """
import java.util.*;
class MainTabsGestureProbe {
    static final int INDEX_CHATS=0,INDEX_CONTACTS=1,INDEX_SETTINGS=2,INDEX_CALLS=3,INDEX_PROFILE=4,INDEX_FEED=5,INDEX_NEWS=6;
    static final String[] DOCK_KEYS={"chats","contacts","settings","calls","profile","feed","feed"};
    static final String[] PAGE_KEYS=Arrays.copyOf(DOCK_KEYS,6);
    static class MainTabsUiHelper { static boolean floating; static boolean isFloatingDock(){return floating;} }
    static class FloatingDockConfig {
        static List<String> keys=List.of(); static int reads;
        static List<String> enabledKeys(){reads++;return new ArrayList<>(keys);}
    }
    static class AppearanceConfig {static boolean feed,news;static boolean showFeedTab(){return feed;}}
    boolean isOfficialNewsTabEnabled(){return AppearanceConfig.feed && AppearanceConfig.news;}
    boolean isLocalFeedTabEnabled(){return AppearanceConfig.feed && !AppearanceConfig.news;}
    static class MainTabsHelper {
        static boolean hiddenContacts,hiddenProfile,callsShown;
        static boolean isContactsTabHidden(){return hiddenContacts;}
        static boolean isProfileTabHidden(){return hiddenProfile;}
        static boolean isCallsTabShown(int account){return callsShown;}
        STOCK_METHODS
    }
    static class GlassTabView {
        boolean selected,animated,allow;float visibility;int selectionCalls,gestureCalls;
        void setSelected(boolean selected,boolean animated){this.selected=selected;this.animated=animated;selectionCalls++;}
        void setGestureSelectedOverride(float visibility,boolean allow){this.visibility=visibility;this.allow=allow;gestureCalls++;}
    }
    static class TabsView {int invalidations;void invalidate(){invalidations++;}}
    static class FloatingDockView {int changes;void onStockChanged(){changes++;}}
    final FloatingDockView dockView=new FloatingDockView();final TabsView tabsView=new TabsView();
    final GlassTabView[] tabs=new GlassTabView[7];int positionChecks,currentAccount;
    MainTabsGestureProbe(){for(int i=0;i<tabs.length;i++)tabs[i]=new GlassTabView();}
    void checkUi_tabsPosition(){positionChecks++;}
    void check(boolean yes,String reason){if(!yes)throw new AssertionError(reason);}
    ACTUAL_METHODS
    // Independent expected mapping; non-page button keys cannot alter page indices.
    int[] expectedPositions(){
        List<String> pages=new ArrayList<>();
        for(String key:FloatingDockConfig.keys)if(Arrays.asList(DOCK_KEYS).contains(key))pages.add(key);
        if(pages.isEmpty())pages.add("chats");
        if(MainTabsUiHelper.floating&&pages.contains("chats")){
            int[] results=Arrays.stream(DOCK_KEYS).mapToInt(pages::indexOf).toArray();
            if(!isLocalFeedTabEnabled())results[INDEX_FEED]=-1;
            if(!isOfficialNewsTabEnabled())results[INDEX_NEWS]=-1;
            return results;
        }
        boolean feed=AppearanceConfig.feed,contact=!MainTabsHelper.hiddenContacts||feed;
        return new int[]{0,!MainTabsHelper.hiddenContacts&&!feed?1:-1,
            contact?2:1,contact?2:1,MainTabsHelper.hiddenProfile?-1:contact?3:2,isLocalFeedTabEnabled()?1:-1,isOfficialNewsTabEnabled()?1:-1};
    }
    void sample(int current,float animatedPosition,boolean allow,boolean animated){
        int[] expected=expectedPositions();
        int callbacks=dockView.changes,layouts=positionChecks,invalidations=tabsView.invalidations;
        selectTab(current, animated);setGestureSelectedOverride(animatedPosition,allow);
        for(int i=0;i<tabs.length;i++){
            check(tabs[i].selected==(expected[i]==current),"wrong selected "+DOCK_KEYS[i]+" ("+FloatingDockConfig.keys+")");
            check(tabs[i].animated==animated,"selection animation flag altered");
            check(tabs[i].allow==allow,"gesture override flag altered");
            check(Float.floatToIntBits(tabs[i].visibility)==Float.floatToIntBits(Math.max(0,1f-Math.abs(expected[i]-animatedPosition))),"wrong gesture factor");
        }
        check(dockView.changes==callbacks+1,"stock change/FAB discovery callback lost");
        check(positionChecks==layouts+1&&tabsView.invalidations==invalidations+1,"position/redraw callback lost");
        for(int i=0;i<tabs.length;i++)check(tabs[i].selectionCalls==positionChecks&&tabs[i].gestureCalls==tabsView.invalidations,"stock tab update omitted");
    }
    void permutations(List<String> pages,boolean[] used,int[] count){
        // Every ordered subset of six navigation keys, plus action-only items.
        List<String> keys=new ArrayList<>(pages);
        keys.add(0,"search");keys.add("story");FloatingDockConfig.keys=keys;
        for(boolean floating:new boolean[]{false,true}){
            MainTabsUiHelper.floating=floating;
            for(int flags=0;flags<32;flags++){
                MainTabsHelper.hiddenContacts=(flags&1)!=0;MainTabsHelper.hiddenProfile=(flags&2)!=0;
                AppearanceConfig.feed=(flags&4)!=0;MainTabsHelper.callsShown=(flags&8)!=0;AppearanceConfig.news=(flags&16)!=0;
                int current=pages.size()-1;
                sample(current, current-.35f, (flags&1)==0,(flags&2)==0);
                count[0]++;
            }
        }
        for(int i=0;i<PAGE_KEYS.length;i++)if(!used[i]){
            used[i]=true;pages.add(PAGE_KEYS[i]);permutations(pages,used,count);pages.remove(pages.size()-1);used[i]=false;
        }
    }
    void matrix(){
        int[] count={0};permutations(new ArrayList<>(),new boolean[6],count);
        check(count[0]==1957*2*32,"missing ordered-subset mappings");
        // Reorder active tabs while preserving per-loop snapshots; never retain an old one.
        MainTabsUiHelper.floating=true;FloatingDockConfig.keys=List.of("profile","chats","calls");
        sample(0,.35f,true,true);FloatingDockConfig.keys=List.of("chats","calls","profile");sample(0,.35f,true,true);
    }
    void readBudget(){
        MainTabsUiHelper.floating=true;FloatingDockConfig.keys=List.of("profile","chats","search","feed","calls","settings","contacts");
        FloatingDockConfig.reads=0;
        for(int n=0;n<10000;n++){
            float p=(n%600)/100f;selectTab(Math.round(p),true);setGestureSelectedOverride(p,true);
        }
        check(FloatingDockConfig.reads==20000,"gesture loops read enabledKeys "+FloatingDockConfig.reads+" times in 10000 frames");
        check(dockView.changes==10000&&positionChecks==10000&&tabsView.invalidations==10000,"gesture skipped existing callbacks");
        FloatingDockConfig.keys=List.of("calls","profile","search");FloatingDockConfig.reads=0;
        sample(1,1.35f,true,true);check(FloatingDockConfig.reads==2,"floating fallback reread configuration");
        MainTabsUiHelper.floating=false;FloatingDockConfig.reads=0;
        sample(1,1.35f,true,true);check(FloatingDockConfig.reads==0,"stock mode read dock configuration");
    }
    public static void main(String[] args){
        MainTabsGestureProbe x=new MainTabsGestureProbe();if(args[0].equals("matrix"))x.matrix();else x.readBudget();
    }
}
""".replace("ACTUAL_METHODS", methods).replace("STOCK_METHODS", fallback)
    java = tmp_path / "MainTabsGestureProbe.java"
    java.write_text(harness, encoding="utf-8")
    result = subprocess.run(["javac", str(java)], capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
    result = subprocess.run(["java", "-cp", str(tmp_path), "MainTabsGestureProbe", scenario], capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
