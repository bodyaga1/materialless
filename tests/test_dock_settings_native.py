from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless'
SETTINGS = (ROOT / 'settings/FloatingDockSettingsActivity.java').read_text()
EDITOR = (ROOT / 'appearance/FloatingDockEditor.java').read_text()
STUDIO = (ROOT / 'appearance/FloatingDockStudio.java').read_text()
CONFIG = (ROOT / 'appearance/FloatingDockConfig.java').read_text()


def test_dock_uses_original_studio_inside_native_navigation():
    main = (ROOT / 'settings/MateriallessSettingsActivity.java').read_text()
    view = (ROOT / 'appearance/FloatingDockView.java').read_text()
    route = main[main.index('link("floatingDockSettings"'):main.index('toggle("materialSettingsListSwitch"')]
    assert 'presentFragment(new app.exteraless.appearance.FloatingDockStudio.StudioActivity("home", null))' in route
    search = java_block(SETTINGS, 'public void addSearchResults(')
    assert 'callback.presentFragment(new app.exteraless.appearance.FloatingDockStudio.StudioActivity(studioPage, rowKey))' in search
    assert 'linkedRow.request' in java_block(SETTINGS, 'public void highlightSetting(')
    edit = java_block(view, 'private void openEditor()')
    assert 'new FloatingDockStudio.StudioActivity("buttons", null)' in edit
    assert 'fragment.presentFragment(settings)' in edit
    assert 'settings.setCurrentAccount(host.getCurrentAccount())' in edit
    assert 'host instanceof PreviewHost' in edit
    host = java_block(STUDIO, 'public static final class StudioActivity')
    assert 'extends BaseFragment' in host and 'actionBar.setAddToContainer(false)' in host
    assert 'mount_fragment' in host and 'container.addView(view' in host
    assert 'fragment_has_back' in host and 'fragment_back' in host and 'dispose_fragment' in host
    assert 'isFinished || root != container' in host
    assert 'new Dialog(' not in host
    native = java_block(SETTINGS, 'public View createView(Context context)')
    assert native.index('listView = new RecyclerListView(context)') < native.index('applyStandaloneSettingsHeader(listView)')
    assert 'listView.setSettingsSections(true)' in native


def test_file_import_and_saved_libraries_move_without_replacing_live_dock():
    file = java_block(STUDIO, 'public static boolean openFile(')
    assert 'new StudioActivity(file, name)' in file and 'fragment.presentFragment(settings)' in file
    transition = java_block(SETTINGS, 'public void onTransitionAnimationEnd(')
    assert 'readConfig(() -> new FileInputStream(file))' in transition
    read = java_block(SETTINGS, 'private void readConfig(')
    assert 'FloatingDockConfig.readDocument(in)' in read and 'applySections(doc.values, doc.name)' in read
    library = java_block(CONFIG, 'public static final class Library')
    assert 'previousKey + ":native_v2"' in library
    assert 'p.contains(key)' in library and 'readEntries(new JSONArray(studio), true)' in library
    assert 'readEntries(loadArray(previousKey), false)' in library
    assert 'FloatingDockConfig.apply(' not in library
    assert 'library.persist(value)' in java_block(CONFIG, 'static void writeStudioState(')
    assert 'native_synced' in java_block(CONFIG, 'static String readStudioState(')


def test_library_round_trip_from_native_beta_to_studio(tmp_path):
    """Real Java library code with a memory preference store; no device/credentials."""
    import os
    import shutil
    import subprocess
    import pytest
    jar = os.environ.get('MATERIALLESS_ORG_JSON_JAR')
    if not jar or not Path(jar).is_file() or not shutil.which('javac'):
        pytest.skip('org.json jar and JDK required')
    def write(path, source):
        file = tmp_path / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(source)
        return file
    sources = [ROOT / 'appearance/FloatingDockConfig.java', ROOT / 'appearance/FloatingDockCatalog.java']
    import re
    icons = sorted(set(re.findall(r'FloatingDockIcons\.(ICON_[A-Z_]+)', CONFIG)))
    sources.append(write('app/exteraless/appearance/FloatingDockIcons.java', 'package app.exteraless.appearance; public class FloatingDockIcons {' + ''.join('static final String '+icon+'="";' for icon in icons) + 'static final Object[] SEARCH_SHAPES=new Object[20];}'))
    sources.append(write('app/exteraless/appearance/MainTabsUiHelper.java', 'package app.exteraless.appearance; public class MainTabsUiHelper {static boolean isFloatingDock(){return true;}}'))
    sources.append(write('android/content/SharedPreferences.java', '''package android.content;
public interface SharedPreferences {
    String getString(String k,String d); boolean getBoolean(String k,boolean d); int getInt(String k,int d);
    boolean contains(String k); Editor edit();
    interface Editor {Editor putString(String k,String v); Editor putBoolean(String k,boolean v); Editor putInt(String k,int v); Editor remove(String k); void apply();}
}'''))
    sources.append(write('org/telegram/messenger/ApplicationLoader.java', 'package org.telegram.messenger; public class ApplicationLoader {public static Object applicationContext=new Object();}'))
    sources.append(write('org/telegram/messenger/LocaleController.java', 'package org.telegram.messenger; public class LocaleController {public java.util.Locale currentLocale=java.util.Locale.ENGLISH; public static LocaleController getInstance(){return new LocaleController();}}'))
    sources.append(write('tw/nekomimi/nekogram/NekoConfig.java', '''package tw.nekomimi.nekogram;
import android.content.SharedPreferences; import java.util.*;
public class NekoConfig {
    public static final Map<String,Object> values=new HashMap<>();
    public static SharedPreferences getPreferences(){return new SharedPreferences(){
      public boolean contains(String k){return values.containsKey(k);} public String getString(String k,String d){return (String)values.getOrDefault(k,d);}
      public boolean getBoolean(String k,boolean d){return (Boolean)values.getOrDefault(k,d);} public int getInt(String k,int d){return (Integer)values.getOrDefault(k,d);}
      public Editor edit(){return new Editor(){public Editor putString(String k,String v){values.put(k,v);return this;}
        public Editor putBoolean(String k,boolean v){values.put(k,v);return this;} public Editor putInt(String k,int v){values.put(k,v);return this;}
        public Editor remove(String k){values.remove(k);return this;} public void apply(){}};}
    };}
}'''))
    sources.append(write('app/exteraless/appearance/LibraryProbe.java', '''package app.exteraless.appearance;
import org.json.*; import tw.nekomimi.nekogram.NekoConfig; import java.util.*;
public class LibraryProbe {
 static void check(boolean value){if(!value)throw new AssertionError();}
 public static void main(String[] args) throws Exception {
   String key="_dock_styles_v1";
   String old="[{\\"id\\":\\"0123456789abcdef\\",\\"name\\":\\"Old\\",\\"settings\\":{\\"bar_color\\":\\"#123456\\"}}]";
   NekoConfig.values.put("OEFD_studio:"+key,old);
   var nativeLib=new FloatingDockConfig.Library(true);
   check(nativeLib.names().equals(List.of("Old")));
   nativeLib.delete("Old");
   nativeLib.add("Beta",null);
   String restored=FloatingDockConfig.readStudioState(key);
   JSONArray list=new JSONArray(restored);
   check(list.length()==1 && list.getJSONObject(0).getString("name").equals("Beta"));
   check(restored.equals(FloatingDockConfig.readStudioState(key)));
   FloatingDockConfig.writeStudioState(key,old);
   check(new FloatingDockConfig.Library(true).names().equals(List.of("Old")));
   check(FloatingDockConfig.readStudioState(key).equals(old));
   new FloatingDockConfig.Library(true).delete("Old");
   check(new JSONArray(FloatingDockConfig.readStudioState(key)).length()==0);
   FloatingDockConfig.writeStudioState(key,old);
   check(new FloatingDockConfig.Library(true).get("Old").get("bar_color").equals("#123456"));
   check(FloatingDockConfig.str("bar_color").equals(FloatingDockConfig.defaultValue("bar_color")));
 }
}'''))
    subprocess.run(['javac','-cp',jar,'-d',str(tmp_path),*map(str,sources)],check=True)
    subprocess.run(['java','-cp',f'{tmp_path}{os.pathsep}{jar}','app.exteraless.appearance.LibraryProbe'],check=True)
