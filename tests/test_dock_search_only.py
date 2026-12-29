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
    assert 'BuiltInFeatures.searchLeft() && !dockSearchReplacesHeader' in visibility
    assert 'left || dockSearchReplacesHeader ? 0f : factor' in visibility
    assert 'boolean ghost = free && BuiltInFeatures.ghostButton()' in visibility
    assert '!shouldShowIdleSearchField()) return 0' in java_block(DIALOGS, 'private int getIdleSearchFieldHeight(')
    idle = java_block(DIALOGS, 'public void refreshDockSearchVisibility(')
    assert 'searchAnimator != null' in idle and 'actionBar.isActionModeShowed()' in idle
    assert '!onlySelect && !inPreviewMode' in idle and '!mainTabsHiddenByScroll' in idle
    assert 'mainTabsActivityController.hasUsableDockSearch(this)' in idle
    owned = java_block(TABS, 'public boolean hasUsableDockSearch(')
    assert 'activity == dialogsActivity' in owned and 'getCurrentVisibleFragment() == activity' in owned
    assert 'currentAccount == UserConfig.selectedAccount' in owned and 'MainTabsUiHelper.isFloatingDock()' in owned


def test_default_and_backup_registration():
    features = (ROOT / 'app/exteraless/features/BuiltInFeatures.java').read_text()
    assert 'redesignsEnabled() && bool(DOCK_SEARCH_ONLY, false)' in java_block(features, 'public static boolean dockSearchOnly(')
    backup = (ROOT / 'tw/nekomimi/nekogram/helpers/SettingsBackupPolicy.java').read_text()
    assert backup.count('"dialogs_dock_search_only"') == 2
    settings = (ROOT / 'app/exteraless/settings/MateriallessSettingsActivity.java').read_text()
    assert 'toggle("dialogsDockSearchOnly"' in settings
    assert 'stable.put(offset, "dialogsDockSearchOnly")' in settings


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
