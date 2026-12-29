"""Dock settings entry remains reachable through the native fragment route."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT=Path(__file__).resolve().parents[1]/'TMessagesProj/src/main/java'
DOCK=(ROOT/'app/exteraless/appearance/FloatingDockView.java').read_text()
TABS=(ROOT/'org/telegram/ui/MainTabsActivity.java').read_text()


def test_settings_dock_paths():
    entry=java_block(DOCK,'private Entry entry(')
    assert 'this::openSettingsScreen' in entry
    assert '!(host instanceof PreviewHost)' in entry
    click=java_block(TABS,'public boolean clickStockTab(String key)')
    assert 'return viewPager.scrollToPosition(position);' in click
    assert 'viewPager.getCurrentPosition() == position' in click


def test_production_settings_fallback(tmp_path):
    if not shutil.which('java') or not shutil.which('javac'):
        pytest.skip('JDK required')
    # Compile the actual methods, replacing the fully qualified logger with a fake.
    methods='\n'.join(java_block(DOCK, x) for x in ('private void performKey(', 'private void openSettingsScreen('))
    methods=methods.replace('org.telegram.messenger.FileLog.e(error)','FileLog.e(error)')
    src=tmp_path/'SettingsDockProbe.java'
    src.write_text('''import java.util.*;
class SettingsDockProbe {
 boolean attached=true, accept=true, fail=false; int requests, actions, dismisses, refreshes;
 Object actionToken=new Object(); Set<String> stockKeys=Set.of("settings","profile");
 static class FileLog {static int failures; static void e(RuntimeException error){failures++;}}
 static class BaseFragment {boolean isFinished; int opens, account; boolean presentFragment(SettingsActivity f){opens++;account=f.account;return true;}}
 static class SettingsActivity {int account;void setCurrentAccount(int a){account=a;}}
 static class Host {String selected="chats"; BaseFragment fragment=new BaseFragment(); int getCurrentAccount(){return 2;} String getSelectedStockKey(){return selected;} BaseFragment getFragment(){return fragment;} }
 static class PreviewHost extends Host {boolean hideSearch; int clicks;void clickStockTab(String k){clicks++;}}
 Host host=new Host(); void dismissPopup(){dismisses++;} void checkSelectionAsync(){refreshes++;}
 boolean requestStockTab(String k){requests++;if(fail)throw new IllegalStateException("test");return accept;}
 void runAction(String k){actions++;}
 '''+methods+'''
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  SettingsDockProbe p=new SettingsDockProbe();
  p.performKey("settings");check(p.requests==1&&p.host.fragment.opens==0);
  p.accept=false;p.performKey("settings");check(p.requests==2&&p.host.fragment.opens==1&&p.host.fragment.account==2);
  p.fail=true;p.performKey("settings");check(p.requests==3&&p.host.fragment.opens==2&&FileLog.failures==1);
  p.host.selected="settings";p.performKey("settings");check(p.host.fragment.opens==2);
  p.fail=false;p.performKey("profile");check(p.requests==5&&p.host.fragment.opens==2);
  p.performKey("archive");check(p.actions==1);
  p.openSettingsScreen();check(p.host.fragment.opens==3);
  p.host.fragment.isFinished=true;p.openSettingsScreen();check(p.host.fragment.opens==3);
  p.attached=false;p.performKey("settings");check(p.requests==5);
  p.attached=true;PreviewHost preview=new PreviewHost();p.host=preview;p.performKey("settings");check(preview.clicks==1&&p.refreshes==1&&preview.fragment.opens==0);
 }
}
''')
    subprocess.run(['javac','-d',str(tmp_path),str(src)],check=True)
    subprocess.run(['java','-cp',str(tmp_path),'SettingsDockProbe'],check=True)


def test_settings_constructor_never_fills_seal_card_before_list_assignment(tmp_path):
    settings=(ROOT/'org/telegram/ui/SettingsActivity.java').read_text()
    recycler=(ROOT/'org/telegram/ui/Components/UniversalRecyclerView.java').read_text()
    adapter=(ROOT/'org/telegram/ui/Components/UniversalAdapter.java').read_text()
    create=java_block(settings,'public View createView(Context context)')
    dispose=java_block(settings,'private void disposeSettingsSearchView()')
    fill=java_block(settings,'private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter)')
    assert 'settingsContentReady = false;' in dispose
    assert create.index('disposeSettingsSearchView()') < create.index('listView = new UniversalRecyclerView') < create.index('setupExpressive(context)') < create.index('settingsContentReady = true;') < create.index('listView.adapter.update(false);')
    assert 'setAdapter(adapter = new UniversalAdapter' in recycler
    assert 'this.fillItems = fillItems;' in adapter and 'update(false);' in adapter
    assert fill.index('if (!settingsContentReady) return;') < fill.index('settingsSealCollection()')
    assert 'listView.getContext()' in java_block(settings,'private app.exteraless.badges.ProfileSealCollectionCard settingsSealCollection()')
    if not shutil.which('java') or not shutil.which('javac'):
        pytest.skip('JDK required')
    # Exercise the production early-return during the same synchronous constructor
    # callback, including an already-cached collection and recreation.
    guard=fill[fill.index('if (!settingsContentReady)'):fill.index('if (searchItem.isSearchFieldVisible2())')]
    src=tmp_path/'SettingsCreateProbe.java'
    src.write_text('''class SettingsCreateProbe {
 boolean settingsContentReady; Object listView; int fills;
 class Adapter {Adapter(){fillItems();}}
 void fillItems(){'''+guard+''' if(listView==null)throw new NullPointerException("cached seal card");fills++;}
 void create(){settingsContentReady=false; listView=null; new Adapter(); listView=new Object(); settingsContentReady=true;fillItems();}
 public static void main(String[] args){SettingsCreateProbe p=new SettingsCreateProbe();p.create();p.create();if(p.fills!=2)throw new AssertionError();}
}''')
    subprocess.run(['javac','-d',str(tmp_path),str(src)],check=True)
    subprocess.run(['java','-cp',str(tmp_path),'SettingsCreateProbe'],check=True)
