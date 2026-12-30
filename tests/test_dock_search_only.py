"""Dock-only search retains the native search route and fails open."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
DOCK = (ROOT / 'app/exteraless/appearance/FloatingDockView.java').read_text()
DIALOGS = (ROOT / 'org/telegram/ui/DialogsActivity.java').read_text()
TABS = (ROOT / 'org/telegram/ui/MainTabsActivity.java').read_text()


def test_native_search_and_independent_ghost():
    assert 'getMethod("search", String.class, boolean.class)' in java_block(DOCK, 'private void openSearch(')
    search = java_block(DIALOGS, 'public void search(')
    assert 'showSearch(true, false, animated)' in search
    assert 'fragmentSearchFieldWatcher.toggleSearch(true)' in search
    assert 'Math.max(searchFieldVisible, alphaByScrollOffset' in java_block(DIALOGS, 'private void checkUi_searchFieldVisibility(')
    visibility = java_block(DIALOGS, 'private void checkUi_itemSearchVisibility(')
    assert 'BuiltInFeatures.searchLeft() && !dockSearchAvailable' in visibility
    assert 'left || dockSearchAvailable ? 0f : factor' in visibility
    assert 'boolean ghost = free && BuiltInFeatures.ghostButton()' in visibility
    assert '!shouldShowIdleSearchField()) return 0' in java_block(DIALOGS, 'private int getIdleSearchFieldHeight(')
    idle = java_block(DIALOGS, 'public void refreshDockSearchVisibility(')
    assert 'searchAnimator != null' in idle and 'actionBar.isActionModeShowed()' in idle
    geometry = java_block(DIALOGS, 'private boolean shouldReplaceIdleSearchWithDock(')
    assert '!onlySelect && !inPreviewMode' in geometry and '!mainTabsHiddenByScroll' in idle
    assert 'mainTabsActivityController.hasConfiguredDockSearch(this)' in geometry
    assert 'mainTabsActivityController.hasUsableDockSearch(this)' in idle
    owned = java_block(TABS, 'public boolean hasUsableDockSearch(')
    configured = java_block(TABS, 'public boolean hasConfiguredDockSearch(')
    assert 'activity == dialogsActivity' in configured and 'getCurrentVisibleFragment() == activity' in owned
    assert 'currentAccount == UserConfig.selectedAccount' in configured and 'MainTabsUiHelper.isFloatingDock()' in configured
    assert 'getCurrentVisibleFragment()' not in configured and 'dockView' not in configured
    assert 'refreshDockSearchVisibility(chatsSettled)' in TABS
    assert 'dockSearchReplacesHeader = shouldReplaceIdleSearchWithDock();' in DIALOGS


def test_default_and_backup_registration():
    features = (ROOT / 'app/exteraless/features/BuiltInFeatures.java').read_text()
    assert 'redesignsEnabled() && bool(DOCK_SEARCH_ONLY, false)' in java_block(features, 'public static boolean dockSearchOnly(')
    backup = (ROOT / 'tw/nekomimi/nekogram/helpers/SettingsBackupPolicy.java').read_text()
    assert backup.count('"dialogs_dock_search_only"') == 2
    settings = (ROOT / 'app/exteraless/settings/MateriallessSettingsActivity.java').read_text()
    assert 'toggle("dialogsDockSearchOnly"' in settings
    assert 'boolean dockSearchOnlyPresent = remaining.remove("dialogsDockSearchOnly")' in settings
    assert 'if (dockSearchOnlyPresent) stable.put(offset++, "dialogsDockSearchOnly")' in settings


def test_actual_dock_availability(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source = ''.join(java_block(DOCK, method) for method in ('public boolean hasUsableSearch(', 'private static boolean usableSearchView('))
    fixture = '''import java.util.*;
class View {
    static final int VISIBLE=0;
    int visibility=0, width=48, height=48, windowVisibility=0;
    boolean attachedToWindow=true, shown=true, enabled=true, clickable=true;
    float alpha=1;
    boolean isAttachedToWindow(){return attachedToWindow;}
    boolean isShown(){return shown;}
    boolean isEnabled(){return enabled;}
    boolean isClickable(){return clickable;}
    int getWindowVisibility(){return windowVisibility;}
    int getVisibility(){return visibility;}
    int getWidth(){return width;}
    int getHeight(){return height;}
    float getAlpha(){return alpha;}
}
class DockProbe extends View {
    static class FloatingDockConfig {static int placement=0; static int num(String key){return placement;}}
    static class Host {View stock=new View(); View getStockView(){return stock;}}
    static class PreviewHost extends Host {}
    static class Slot {View slot=new View();}
    boolean attached=true, building=false;
    Object thumbnail;
    Host host=new Host();
    View search;
    Boolean searchInteractive=true;
    float searchTarget=1, searchProgress=1;
    List<String> keys=new ArrayList<>();
    List<Slot> slots=new ArrayList<>();
''' + source + '''
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        DockProbe d=new DockProbe();
        check(!d.hasUsableSearch()); d.keys.add("search"); d.slots.add(new Slot());
        check(d.hasUsableSearch()); d.host.stock.shown=false; check(d.hasUsableSearch());
        d.slots.get(0).slot.clickable=false; check(!d.hasUsableSearch());
        d.slots.get(0).slot.clickable=true; d.slots.get(0).slot.alpha=.4f; check(!d.hasUsableSearch());
        d.slots.get(0).slot.alpha=1; d.host.stock.alpha=.4f; check(!d.hasUsableSearch());
        d.host.stock.alpha=1; d.attached=false; check(!d.hasUsableSearch());
        d.attached=true; d.enabled=false; check(!d.hasUsableSearch()); d.enabled=true;
        d.keys.clear(); d.slots.clear(); d.search=new View();
        FloatingDockConfig.placement=1; check(d.hasUsableSearch());
        d.searchInteractive=false; check(!d.hasUsableSearch()); d.searchInteractive=true;
        d.searchProgress=.5f; check(!d.hasUsableSearch()); d.searchProgress=1;
        d.searchTarget=0; check(!d.hasUsableSearch()); d.searchTarget=1;
        d.search.shown=false; check(!d.hasUsableSearch()); d.search.shown=true;
        FloatingDockConfig.placement=2; check(!d.hasUsableSearch()); FloatingDockConfig.placement=1;
        d.thumbnail=new Object(); check(!d.hasUsableSearch()); d.thumbnail=null;
        d.host=new PreviewHost(); check(!d.hasUsableSearch());
    }
}
'''
    path = tmp_path / 'DockProbe.java'
    path.write_text(fixture)
    subprocess.run(['javac', str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'DockProbe'], check=True)


def test_dock_search_geometry_is_independent_of_transition(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source = ''.join(java_block(DIALOGS, method) for method in (
        'private boolean shouldReplaceIdleSearchWithDock(',
        'public void refreshDockSearchVisibility(',
    ))
    fixture = '''class DockGeometry {
    static class BuiltInFeatures {
        static boolean only=true;
        static boolean dockSearchOnly(){return only;}
    }
    static class View {
        int layouts, invalidations;
        void requestLayout(){layouts++;}
        void invalidate(){invalidations++;}
    }
    static class ActionBar {boolean mode; boolean isActionModeShowed(){return mode;}}
    static class Animator {
        boolean value;
        float progress;
        boolean getValue(){return value;}
        float getFloatValue(){return progress;}
    }
    static class Controller {
        boolean configured=true, usable=true;
        boolean hasConfiguredDockSearch(DockGeometry a){return configured;}
        boolean hasUsableDockSearch(DockGeometry a){return usable;}
    }
    static class ViewPage {View listView=new View();}
    static final int DIALOGS_TYPE_DEFAULT=0;
    boolean hasMainTabs=true, onlySelect, inPreviewMode, isFinished, searching,
        mainTabsHiddenByScroll, dockSearchReplacesHeader, dockSearchAvailable, invalidateScrollY;
    int initialDialogsType, folderId, communityId, scrollYOffset=-200;
    float searchAnimationProgress, rightSlidingProgress;
    String searchString;
    Object searchAnimator, actionBarColorAnimator, fragmentSearchField=new Object();
    View fragmentView=new View();
    ActionBar actionBar=new ActionBar();
    Animator animatorSearchVisible=new Animator();
    Controller mainTabsActivityController=new Controller();
    ViewPage[] viewPages={new ViewPage(),new ViewPage()};
    int scrollChanges, fieldUpdates, itemUpdates;
    boolean isSupportSearch(){return true;}
    float getRightSlidingProgress(){return rightSlidingProgress;}
    int getMaxScrollYOffset(){return 100;}
    void setScrollY(int y){scrollYOffset=y;scrollChanges++;}
    void checkUi_searchFieldVisibility(){fieldUpdates++;}
    void checkUi_itemSearchVisibility(){itemUpdates++;}
''' + source + '''
    static void check(boolean b){if(!b)throw new AssertionError();}
    void checkGeometry(int n){
        check(scrollChanges==n && fieldUpdates==n && fragmentView.layouts==n);
        for(ViewPage page:viewPages)check(page.listView.layouts==n);
    }
    public static void main(String[] args){
        DockGeometry d=new DockGeometry();
        // Initialize on first view construction, before the tab is visible.
        d.dockSearchReplacesHeader=d.shouldReplaceIdleSearchWithDock();
        d.dockSearchAvailable=d.dockSearchReplacesHeader;
        check(d.dockSearchReplacesHeader && d.dockSearchAvailable);
        d.mainTabsActivityController.usable=false;
        for(int i=0;i<80;i++)d.refreshDockSearchVisibility(false);
        check(d.dockSearchReplacesHeader && d.dockSearchAvailable);
        d.checkGeometry(0);
        // Returning to chats: real dock may still be animating. Only small
        // native icon changes; list layout and scroll positions stay stable.
        d.refreshDockSearchVisibility(true);
        check(d.dockSearchReplacesHeader && !d.dockSearchAvailable);
        d.mainTabsActivityController.usable=true;
        d.refreshDockSearchVisibility(true);
        check(d.dockSearchReplacesHeader && d.dockSearchAvailable);
        for(int i=0;i<80;i++){
            d.mainTabsHiddenByScroll=(i%2==0);
            d.rightSlidingProgress=0f;
            d.refreshDockSearchVisibility(true);
            check(d.dockSearchReplacesHeader);
            check(d.dockSearchAvailable!=d.mainTabsHiddenByScroll);
            d.rightSlidingProgress=(i%2==0)?1f:0f;
            d.refreshDockSearchVisibility(true);
            check(d.dockSearchReplacesHeader);
        }
        d.checkGeometry(0);
        // A genuine configuration change is deferred during native search.
        d.searching=true;
        d.mainTabsActivityController.configured=false;
        d.refreshDockSearchVisibility(true);
        check(d.dockSearchReplacesHeader);
        d.checkGeometry(0);
        d.searching=false;
        d.refreshDockSearchVisibility(true);
        check(!d.dockSearchReplacesHeader && !d.dockSearchAvailable);
        d.checkGeometry(1);
        d.refreshDockSearchVisibility(true); d.checkGeometry(1);
        d.mainTabsActivityController.configured=true;
        d.refreshDockSearchVisibility(true);
        d.checkGeometry(2);
        // Archive, community, picker, preview and preset search retain
        // their ordinary native header instead of inheriting dock-only mode.
        d.folderId=1; check(!d.shouldReplaceIdleSearchWithDock()); d.folderId=0;
        d.communityId=1; check(!d.shouldReplaceIdleSearchWithDock()); d.communityId=0;
        d.onlySelect=true; check(!d.shouldReplaceIdleSearchWithDock()); d.onlySelect=false;
        d.inPreviewMode=true; check(!d.shouldReplaceIdleSearchWithDock()); d.inPreviewMode=false;
        d.searchString="x"; check(!d.shouldReplaceIdleSearchWithDock()); d.searchString=null;
        BuiltInFeatures.only=false;
        check(!d.shouldReplaceIdleSearchWithDock());
    }
}
'''
    path = tmp_path / 'DockGeometry.java'
    path.write_text(fixture)
    subprocess.run(['javac', str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'DockGeometry'], check=True)
