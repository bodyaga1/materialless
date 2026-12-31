from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless'
SETTINGS = (ROOT / 'settings/FloatingDockSettingsActivity.java').read_text()
EDITOR = (ROOT / 'appearance/FloatingDockEditor.java').read_text()
STUDIO = (ROOT / 'appearance/FloatingDockStudio.java').read_text()
CONFIG = (ROOT / 'appearance/FloatingDockConfig.java').read_text()


def test_dock_uses_native_settings_header_and_navigation():
    main = (ROOT / 'settings/MateriallessSettingsActivity.java').read_text()
    view = (ROOT / 'appearance/FloatingDockView.java').read_text()
    route = main[main.index('link("floatingDockSettings"'):main.index('toggle("materialSettingsListSwitch"')]
    assert 'presentFragment(new FloatingDockSettingsActivity())' in route
    assert 'FloatingDockStudio' not in route
    search = java_block(SETTINGS, 'public void addSearchResults(')
    assert 'callback.presentFragment(this)' in search and 'linkedRow.request' in search
    assert 'FloatingDockStudio' not in search
    native = java_block(SETTINGS, 'public View createView(Context context)')
    assert native.index('listView = new RecyclerListView(context)') < native.index('applyStandaloneSettingsHeader(listView)')
    assert 'listView.setSettingsSections(true)' in native
    assert 'new FloatingDockEditor.ButtonsActivity()' in java_block(SETTINGS, 'private void buildMain()')
    edit = java_block(view, 'private void openEditor()')
    assert 'fragment.presentFragment(settings)' in edit and 'FloatingDockStudio' not in edit
    assert 'settings.setCurrentAccount(host.getCurrentAccount())' in edit
    assert 'host instanceof PreviewHost' in edit
    buttons = java_block(EDITOR, 'public static final class ButtonsActivity')
    assert 'extends BaseFragment' in buttons and 'applyStandaloneSettingsHeader(editor.scroll)' in buttons
    assert 'setBackButtonImage(R.drawable.ic_ab_back)' in buttons
    assert 'disposeEditor();' in buttons and 'removeCallbacks(editor.refresh)' in buttons
    assert 'Theme_Black_NoTitleBar' not in EDITOR


def test_file_import_and_saved_libraries_move_without_replacing_live_dock():
    file = java_block(STUDIO, 'public static boolean openFile(')
    assert 'new FloatingDockSettingsActivity(file)' in file and 'fragment.presentFragment(settings)' in file
    transition = java_block(SETTINGS, 'public void onTransitionAnimationEnd(')
    assert 'readConfig(() -> new FileInputStream(file))' in transition
    read = java_block(SETTINGS, 'private void readConfig(')
    assert 'FloatingDockConfig.readDocument(in)' in read and 'applySections(doc.values, doc.name)' in read
    library = java_block(CONFIG, 'public static final class Library')
    assert 'previousKey + ":native_v2"' in library
    assert 'p.contains(key)' in library and 'readEntries(new JSONArray(studio), true)' in library
    assert 'readEntries(loadArray(previousKey), false)' in library
    assert 'FloatingDockConfig.apply(' not in library
