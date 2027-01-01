"""Compile the production native dock configuration/state against synthetic Android preferences."""
import os
import re
import shutil
import subprocess
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java/app/exteraless/appearance'
FIXTURE = ROOT / 'tests/dock/NativeDockStudioStateProbe.java'


def json_jar():
    if os.environ.get('DOCK_STATE_JSON_JAR'):
        return Path(os.environ['DOCK_STATE_JSON_JAR'])
    gradle = Path(os.environ.get('GRADLE_USER_HOME', Path.home() / '.gradle'))
    jars = sorted((gradle / 'caches/modules-2/files-2.1/org.json/json').glob('*/*/json-*.jar'))
    return jars[-1] if jars else None


@pytest.fixture(scope='module')
def compiled(tmp_path_factory):
    javac, java = shutil.which('javac'), shutil.which('java')
    jar = json_jar()
    if not javac or not java or not jar or not jar.is_file():
        pytest.skip('JDK and org.json jar required for standalone dock-state harness')
    out = tmp_path_factory.mktemp('native-dock-state')
    stubs = {
        'android/content/SharedPreferences.java': '''package android.content;
public interface SharedPreferences {
    boolean getBoolean(String key, boolean def);
    int getInt(String key, int def);
    String getString(String key, String def);
    Editor edit();
    interface Editor {
        Editor putBoolean(String key, boolean value);
        Editor putInt(String key, int value);
        Editor putString(String key, String value);
        void apply();
    }
}''',
        'org/telegram/messenger/ApplicationLoader.java': '''package org.telegram.messenger;
public class ApplicationLoader { public static Object applicationContext = new Object(); }''',
        'org/telegram/messenger/LocaleController.java': '''package org.telegram.messenger;
public class LocaleController {
    public java.util.Locale currentLocale=java.util.Locale.ENGLISH;
    public static LocaleController getInstance(){return new LocaleController();}
}''',
        'tw/nekomimi/nekogram/NekoConfig.java': '''package tw.nekomimi.nekogram;
public class NekoConfig {
    public static android.content.SharedPreferences prefs;
    public static android.content.SharedPreferences getPreferences(){return prefs;}
}''',
        'app/exteraless/appearance/MainTabsUiHelper.java': '''package app.exteraless.appearance;
public class MainTabsUiHelper {public static boolean isFloatingDock(){return true;}}''',
        # Only the drawable IDs are irrelevant to state behavior; preserve production
        # key and preset declarations from FloatingDockConfig and FloatingDockCatalog.
        'app/exteraless/appearance/FloatingDockIcons.java': 'package app.exteraless.appearance; public class FloatingDockIcons {' +
            '\n'.join('static final String '+k+'="";' for k in sorted(set(re.findall(r'FloatingDockIcons\.(ICON_\w+)', (JAVA/'FloatingDockConfig.java').read_text())))) +
            ' static final Object[] SEARCH_SHAPES=new Object[14]; }',
    }
    paths = []
    for rel, code in stubs.items():
        p = out / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(code, encoding='utf-8')
        paths.append(str(p))
    sources = [JAVA/'FloatingDockConfig.java', JAVA/'FloatingDockCatalog.java',
               JAVA/'NativeDockStudioState.java', JAVA/'NativeDockPresets.java', FIXTURE]
    subprocess.run([javac, '-encoding', 'UTF-8', '-cp', str(jar), '-d', str(out), *paths, *(str(p) for p in sources)], check=True, timeout=60)
    return java, os.pathsep.join([str(out), str(jar)])


@pytest.mark.parametrize('scenario', ['existingStudio', 'nativeMigration', 'nativeV2Migration', 'history', 'checkpoint', 'partial', 'corruption', 'bounded', 'invalidLivePreview', 'partialButtonsPreview', 'partialSearchAndButtons', 'partialProfileButtons'])
def test_native_dock_studio_state(compiled, scenario):
    java, cp = compiled
    subprocess.run([java, '-cp', cp, 'app.exteraless.appearance.NativeDockStudioStateProbe', scenario], check=True, timeout=30)
