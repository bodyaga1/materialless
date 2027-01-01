from java_source import java_block
from run_android_settings_toolbar_search import JAVA, ROOT, generate


def test_native_settings_toolbar_search_generation(tmp_path):
    generate(tmp_path)
    code=(tmp_path/'SettingsToolbarSearchNativeTest.java').read_text(encoding='utf-8')
    a=JAVA/'org/telegram/ui/ActionBar'
    bar=(a/'ActionBar.java').read_text(encoding='utf-8')
    menu=(a/'ActionBarMenu.java').read_text(encoding='utf-8')
    item=(a/'ActionBarMenuItem.java').read_text(encoding='utf-8')
    for sig in ('public ActionBarMenu createMenu()', 'private void createBackButtonImage()'):
        assert java_block(bar,sig) in code
    for sig in ('public ActionBarMenuItem addItem(int id, int icon, Theme.ResourcesProvider resourcesProvider)', 'public ActionBarMenuItem addItem(int id, int icon, int backgroundColor, Theme.ResourcesProvider resourcesProvider)', 'public ActionBarMenuItem addItemAt(', 'public void onItemClick(int id)'):
        assert java_block(menu,sig) in code
    assert java_block(item,'public void onInitializeAccessibilityNodeInfo(') in code
    assert java_block(item,'public ActionBarMenuItem(Context context, ActionBarMenu menu, int backgroundColor, int iconColor, boolean text, Theme.ResourcesProvider resourcesProvider)') in code
    assert code.count('.setContentDescription(LocaleController.getString(R.string.Search));')==1
    assert code.count('.setContentDescription(getString(R.string.Search));')==1
    assert 'dp(48), null, resourcesProvider' in code and 'onItemClick((Integer) view.getTag())' in code
    assert 'native localized content description' in code and 'cloud action forbidden in local test' in code
    assert '// EXTRACT_' not in code and all(x not in code for x in ('ApplicationLoader','MessagesController','ConnectionsManager','MediaController','android.permission.INTERNET'))
    runner=(ROOT/'tests/run_android_settings_toolbar_search.py').read_text(encoding='utf-8')
    assert 'android:exported="false"' in runner and 'permissions=()' in runner
