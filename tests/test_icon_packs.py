"""Check icon-pack edits and sharing against real files and archives in temporary directories."""
import os
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
ICONS = ROOT / 'TMessagesProj/src/main/java/app/exteraless/icons'


@pytest.fixture(scope='module')
def icon_classes(tmp_path_factory):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    cache = Path(os.environ.get('GRADLE_USER_HOME', Path.home() / '.gradle'))
    jars = sorted((cache / 'caches/modules-2/files-2.1/org.json/json').glob('*/*/json-*.jar'))
    if not jars:
        pytest.skip('JSON-java from the project Gradle cache required')
    out = tmp_path_factory.mktemp('icon-packs')
    stubs = {
        'android/system/Os.java': '''package android.system;
import java.io.IOException;
import java.nio.file.*;
public class Os {
    public static boolean rejectRename;
    public static int moves, failAt;
    public static void rename(String from, String to) throws IOException {
        if (rejectRename || ++moves == failAt) throw new IOException("simulated write failure");
        Files.move(Path.of(from), Path.of(to), StandardCopyOption.REPLACE_EXISTING);
    }
}''',
        'android/os/Process.java': 'package android.os; public class Process { public static final int THREAD_PRIORITY_BACKGROUND=10; }',
        'org/telegram/messenger/DispatchQueue.java': """package org.telegram.messenger;
import java.util.ArrayDeque;
public class DispatchQueue extends ArrayDeque<Runnable> {
    public DispatchQueue(String name, boolean start, int priority) {
        if (!"iconPackPrewarmQueue".equals(name) || !start || priority != android.os.Process.THREAD_PRIORITY_BACKGROUND)
            throw new AssertionError("incorrect icon prewarm queue");
    }
    public void postRunnable(Runnable runnable) { add(runnable); }
    public void drain() {
        int limit=32;
        while (!isEmpty()) { if (--limit <= 0) throw new AssertionError("queue did not settle"); remove().run(); }
    }
}""",
        'androidx/annotation/NonNull.java': 'package androidx.annotation; public @interface NonNull {}',
        'android/text/TextUtils.java': '''package android.text;
public class TextUtils { public static boolean isEmpty(CharSequence s) { return s == null || s.length() == 0; }}''',
        'org/telegram/messenger/ApplicationLoader.java': '''package org.telegram.messenger;
import java.io.File;
public class ApplicationLoader {
    public static final ApplicationLoader applicationContext = new ApplicationLoader();
    public File getFilesDir() { return new File("files"); }
    public File getCacheDir() { return new File("cache"); }
}''',
        'org/telegram/messenger/FileLog.java': '''package org.telegram.messenger;
public class FileLog { public static void e(Object... args) {} }''',
    }
    for name, contents in stubs.items():
        path = out / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(contents, encoding='utf-8')
    errors = (ICONS / 'IconPackStorageError.java').read_text(encoding='utf-8')
    (out / 'IconPackStorageError.java').write_text('package app.exteraless.icons;\n' +
        errors[errors.index('public enum'):errors.index('    public String getLocalizedMessage')] + '}', encoding='utf-8')
    manager = (ICONS / 'IconPackManager.java').read_text(encoding='utf-8')
    cache_logic = manager[manager.index('    private volatile boolean initialized;'):manager.index('    private IconPackManager()')]
    cache_logic += manager[manager.index('    public void ensureInitialized('):manager.index('    public List<IconPack> getActivePacks(')]
    cache_logic += manager[manager.index('    private Drawable getUserPackDrawable('):manager.index('    /** Предпросмотр иконки')]
    cache_logic += java_block(manager, 'private static long cacheKey(') + '\n' + java_block(manager, 'public void invalidateIconCaches(')
    cache_logic += manager[manager.index('    // ---- Прогрев кэша'):manager.index('    // ---- Иконка уведомлений')]
    template = (ROOT / 'tests/android/IconReloadTest.java').read_text(encoding='utf-8')
    (out / 'IconReloadTest.java').write_text(template.replace('// CACHE', cache_logic.replace('@Nullable ', '')), encoding='utf-8')
    controller = (ICONS / 'picker/IconPickerController.java').read_text(encoding='utf-8')
    owner = (ROOT / 'TMessagesProj/src/main/java/org/telegram/ui/LaunchActivity.java').read_text(encoding='utf-8')
    destroy = next(line.strip() for line in owner.splitlines() if 'IconPickerController.onDestroy(' in line)
    template = (ROOT / 'tests/android/IconPickerTest.java').read_text(encoding='utf-8')
    controller = 'static ' + controller[controller.index('public class IconPickerController'):].replace('@Nullable', '')
    (out / 'IconPickerTest.java').write_text(template.replace('// CONTROLLER', controller).replace(
        '// DESTROY', destroy.replace('app.exteraless.icons.picker.', '').replace('(this)', '(a)')), encoding='utf-8')
    sheet = (ICONS / 'picker/ReplaceIconBottomSheet.java').read_text(encoding='utf-8')
    paste = java_block(sheet, 'private Drawable currentDrawable(') + '\n'
    paste += sheet[sheet.index('    private void pasteFromClipboard('):sheet.index('    private void resetIcon(')]
    template = (ROOT / 'tests/android/IconPasteTest.java').read_text(encoding='utf-8')
    (out / 'IconPasteTest.java').write_text(template.replace('// SHEET', paste), encoding='utf-8')
    edits = manager[manager.index('    public boolean saveCustomIcon('):manager.index('    public void invalidateIconCaches(')]
    edits += java_block(manager, 'private static String extensionOf(') + '\n' + java_block(manager, 'private static void copy(')
    sheet = (ICONS / 'ui/NewIconPackBottomSheet.java').read_text(encoding='utf-8')
    edits += '\n' + java_block(sheet, 'private void save(')
    edits += '\n' + manager[manager.index('    public void deletePack('):manager.index('    public interface InstallCallback')]
    activity = (ICONS / 'IconPacksActivity.java').read_text(encoding='utf-8')
    removal = java_block(activity, 'private void showDeleteDialog(')
    removal = removal[removal.index('builder.setPositiveButton'):removal.index('builder.setNegativeButton')]
    edits += '\n    private void delete(IconPack pack) {\n' + removal + '    }'
    test = (ROOT / 'tests/android/IconPackFileTest.java').read_text(encoding='utf-8')
    (out / 'IconPackFileTest.java').write_text(test.replace('// EDITS', edits), encoding='utf-8')
    editor = (ICONS / 'IconPacksEditorActivity.java').read_text(encoding='utf-8')
    lifecycle = editor[editor.index('    private static final ArrayList<IconEntry> cachedIcons'):editor.index('    private final String packId;')]
    lifecycle += java_block(editor, 'private static class IconEntry') + '\n' + java_block(editor, 'private void loadIconsAsync(')
    if 'public void onFragmentDestroy()' in editor:
        lifecycle += '\n' + java_block(editor, 'public void onFragmentDestroy()')
    template = (ROOT / 'tests/android/IconEditorTest.java').read_text(encoding='utf-8')
    (out / 'IconEditorTest.java').write_text(template.replace('// EDITOR', lifecycle), encoding='utf-8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-cp', jars[-1], '-d', out, *out.rglob('*.java'),
                    ICONS / 'IconPack.java', ICONS / 'IconPackStorage.java'], check=True)
    return os.pathsep.join((str(out), str(jars[-1])))


@pytest.mark.parametrize('scenario', [
    'shared-reset', 'shared-replace', 'shared-overwrite', 'source-is-target', 'reset-last',
    'replace', 'failed-edit', 'large-metadata', 'empty-name', 'two-shares', 'same-name',
    'nested', 'same-folder-name', 'bad-reinstall', 'replace-pack', 'roundtrip',
    'failed-staging', 'failed-install', 'failed-reset', 'stale-export',
    'legacy-icons', 'legacy-modern-first', 'legacy-modern-last', 'legacy-reset',
    'rename-after-edit', 'rename-after-delete', 'delete-active', 'delete-inactive', 'delete-closed',
])
def test_icon_pack_files(icon_classes, tmp_path, scenario):
    subprocess.run(['java', '-ea', '-cp', icon_classes, 'app.exteraless.icons.IconPackFileTest', scenario],
                   cwd=tmp_path, check=True, timeout=12)


@pytest.mark.parametrize('scenario', ['shared', 'closed', 'reopen', 'failure', 'late', 'cached'])
def test_icon_pack_editor(icon_classes, scenario):
    subprocess.run(['java', '-ea', '-cp', icon_classes, 'IconEditorTest', scenario], check=True, timeout=10)


@pytest.mark.parametrize('scenario', ['prewarm', 'decode', 'miss', 'disable', 'repeated', 'settings', 'metadata'])
def test_reload_during_decode(icon_classes, scenario):
    subprocess.run(['java', '-ea', '-cp', icon_classes, 'IconReloadTest', scenario], check=True, timeout=10)


@pytest.mark.parametrize('scenario', ['recreate', 'destroy', 'late-update', 'late-show', 'failed-show', 'finish'])
def test_picker_owner(icon_classes, scenario):
    subprocess.run(['java', '-ea', '-cp', icon_classes, 'IconPickerTest', scenario], check=True, timeout=10)


@pytest.mark.parametrize('scenario', ['preview', 'double', 'svg', 'worker', 'broken', 'oversize', 'null', 'empty'])
def test_picker_paste(icon_classes, tmp_path, scenario):
    subprocess.run(['java', '-ea', '-cp', icon_classes, 'IconPasteTest', scenario], cwd=tmp_path, check=True, timeout=10)


def test_plugins_search_uses_pack_aware_header_resource():
    java = ROOT / "TMessagesProj/src/main/java"
    plugins = (java / "app/exteraless/plugins/ui/PluginsActivity.java").read_text()
    create = java_block(plugins, "public View createView(Context context)")
    assert "addItem(MENU_SEARCH, R.drawable.outline_header_search)" in create
    assert "R.drawable.ic_ab_search_solar" not in create
    assert ".setIsSearchField(true)" in create
    pack = (ICONS / "IconPack.java").read_text()
    assert 'case "ic_ab_search": return "outline_header_search"' in pack
    base = (ICONS / "BaseIconPacks.java").read_text()
    assert "map.put(R.drawable.outline_header_search,     R.drawable.ic_ab_search_remix)" in base
    assert "map.put(R.drawable.outline_header_search,     R.drawable.ic_ab_search_solar)" in base
