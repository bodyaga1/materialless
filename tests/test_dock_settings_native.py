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
    assert 'new FloatingDockSettingsActivity(page, rowKey)' in search
    assert 'target.setCurrentAccount(fragment.getCurrentAccount())' in search
    assert 'callback.presentFragment(target)' in search and 'target.linkedRow.request' in search
    assert 'callback.presentFragment(this)' not in search
    resume = java_block(SETTINGS, 'public void onResume()')
    assert 'pendingRowKey = null' in resume and 'key.equals(rows.get(i).key)' in resume
    assert 'linkedRow.request' in resume and 'linkedRow.resume()' in resume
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
    assert 'present(activity, FloatingDockSettingsActivity.forImport(file, name))' in file
    present = java_block(STUDIO, 'private static boolean present(')
    assert 'target.setCurrentAccount(fragment.getCurrentAccount())' in present
    assert 'fragment.presentFragment(target)' in present
    transition = java_block(SETTINGS, 'public void onTransitionAnimationEnd(')
    assert 'openPendingImport()' in transition
    pending = java_block(SETTINGS, 'private void openPendingImport(')
    assert 'new FileInputStream(file)' in pending and 'receiveImport(generation, doc, fallbackName)' in pending
    read = java_block(SETTINGS, 'private void readConfig(')
    assert 'FloatingDockConfig.readDocument(in)' in read and 'receiveImport(generation, doc, "")' in read
    receive = java_block(SETTINGS, 'private void receiveImport(')
    assert 'currentFileOperation(generation)' in receive and 'showPendingImport()' in receive
    staged = java_block(SETTINGS, 'private void showPendingImport(')
    assert 'isPaused() || inTransitionAnimation' in staged
    assert 'applySections(pendingDocument.values, pendingDocumentName)' in staged
    # Parsing / presenting import may only stage a confirmation, not write settings.
    for block in (file, pending, read, receive, staged):
        assert 'FloatingDockConfig.apply(' not in block
    library = java_block(CONFIG, 'public static final class Library')
    assert 'NativeDockStudioState.profiles()' in library and 'NativeDockStudioState.styles()' in library
    assert 'ids.put(display, entry.id)' in library
    assert 'NativeDockStudioState.applyStyle(id)' in library and 'NativeDockStudioState.applyProfile(id)' in library
    migration = java_block(CONFIG, 'static String readStudioState(')
    assert migration.index('String stored = p.getString(storage, null)') < migration.index('String v2 = nativeV2Key(key)')
    assert 'studioLibrary(NativeDockStudioState.STYLES.equals(key), v2)' in migration
    assert 'FloatingDockConfig.apply(' not in library
