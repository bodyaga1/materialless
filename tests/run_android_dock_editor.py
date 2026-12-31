"""Run the native dock editor, settings dialogs, stored state and preview on Android.

The fixture flattens Telegram host packages; Android widgets/graphics and AndroidX
palette and animation implementations remain real. The two editor dialog entrypoints
are made package-visible in generated test source so the fixture can call them.
"""
import json
import os
import re
import shutil
import sys
import tempfile
import zipfile
from pathlib import Path

from run_android_formatting import GRADLE, JAVA, ROOT, run_instrumentation, source

PACKAGE = 'app.materialless.docktest'


def dependencies(out):
    """Use the app's AndroidX compile inputs from Gradle or an explicit local bundle."""
    override = os.environ.get('MATERIALLESS_DOCK_ANDROIDX_DIR')
    if override:
        root = Path(override)
        jars = [root / f'{name}.jar' for name in ('core', 'dynamicanimation', 'collection', 'annotation', 'kotlin-stdlib')]
        if any(not jar.is_file() for jar in jars):
            raise FileNotFoundError('Expected core, dynamicanimation, collection, annotation and kotlin-stdlib JARs in ' + str(root))
        return jars
    cache = GRADLE / 'caches/modules-2/files-2.1'
    jars = []
    for group, artifact, version in (('androidx.core', 'core', '1.19.0'),
                                     ('androidx.dynamicanimation', 'dynamicanimation', '1.0.0')):
        aar = next((cache / group / artifact / version).glob(f'*/{artifact}-{version}.aar'), None)
        if not aar:
            raise FileNotFoundError(f'AndroidX dependency {group}:{artifact}:{version} missing; prepare the Gradle cache first')
        dest = out / (artifact + '.jar')
        with zipfile.ZipFile(aar) as archive:
            dest.write_bytes(archive.read('classes.jar'))
        jars.append(dest)
    for group, alternatives in (('androidx.collection', ('collection-jvm', 'collection')),
                                ('androidx.annotation', ('annotation-jvm', 'annotation')),
                                ('org.jetbrains.kotlin', ('kotlin-stdlib',))):
        for artifact in alternatives:
            candidates = [p for p in (cache / group / artifact).glob(f'*/*/{artifact}-*.jar')
                          if p.name == f'{artifact}-{p.parent.parent.name}.jar']
            if candidates:
                jars.append(sorted(candidates)[-1])
                break
        else:
            raise FileNotFoundError(f'{group} JVM dependency missing; prepare the Gradle cache first')
    return jars


def generate(out):
    def write(name, code):
        code = code.replace('import org.telegram.ui.ActionBar.AlertDialog;', 'import android.app.AlertDialog;')
        code = re.sub(r'^(package |import (org.telegram|app.exteraless|tw.nekomimi|xyz.nextalone|androidx.annotation|androidx.recyclerview)\.).*$', '', code, flags=re.M)
        code = code.replace('org.telegram.messenger.AndroidUtilities', PACKAGE + '.AndroidUtilities')
        code = code.replace('org.telegram.messenger.LocaleController', PACKAGE + '.LocaleController')
        code = code.replace('org.telegram.messenger.FileLog', 'FileLog')
        code = code.replace('org.telegram.ui.LaunchActivity', 'LaunchActivity')
        code = code.replace('tw.nekomimi.nekogram.helpers.SettingsSearchResult', 'SettingsSearchResult')
        code = code.replace('tw.nekomimi.nekogram.helpers.SettingsHelper', 'SettingsHelper')
        code = code.replace('app.exteraless.settings.utils.SettingsRowScroll', 'SettingsRowScroll')
        code = re.sub(r'(?<!android\.)R\.string\.(\w+)', r'"\1"', code)
        code = code.replace('@Nullable', '').replace('@NonNull', '').replace('@Keep', '')
        (out / (name + '.java')).write_text('package ' + PACKAGE + ';\n' + code, encoding='utf-8')

    for name in ('FloatingDockEditor', 'FloatingDockStyle', 'FloatingDockConfig', 'NativeDockStudioState',
                 'NativeDockPresets', 'NativeDockPreview', 'FloatingDockStudio', 'FloatingDockIcons',
                 'FloatingDockCatalog', 'FloatingDockView'):
        code = source('app/exteraless/appearance/' + name + '.java')
        code = code.replace('import app.exteraless.appearance.FloatingDockConfig.AppearancePreset;', 'import ' + PACKAGE + '.FloatingDockConfig.AppearancePreset;')
        if name == 'FloatingDockView':
            # Keep the live preview, including layout and menus. Navigating away from it is an error.
            code = code[:code.index('    private void runAction(')] + '''
    private void runAction(String key){throw new AssertionError("opened "+key);}
    private void openEditor(){throw new AssertionError("opened editor");}
    private List<Entry> accountEntries(){throw new AssertionError("read accounts");}
    private List<Entry> folderEntries(TextView label){throw new AssertionError("read folders");}
''' + code[code.index('    private void dismissPopup()'):code.index('    private List<Entry> accountEntries()')] + code[code.index('    private Entry entry('):]
        if name == 'FloatingDockEditor':
            # The extracted instrumentation host substitutes Telegram's native dialog.
            code = code.replace('new AlertDialog.Builder(ctx, rp)', 'new android.app.AlertDialog.Builder(ctx)')
        if name in ('FloatingDockEditor', 'FloatingDockView'):
            code = code.replace('    private ', '    ')
        write(name, code)
    settings = source('app/exteraless/settings/FloatingDockSettingsActivity.java')
    # The real implementation is compiled in full. Only bridge the fixture's
    # Android AlertDialog instead of the Telegram chrome, and expose its two tested actions.
    settings = settings.replace('private void editIcons(', 'void editIcons(').replace('private boolean applySections(', 'boolean applySections(')
    settings = settings.replace('new AlertDialog.Builder(ctx, getResourceProvider())', 'new AlertDialog.Builder(ctx)')
    settings = settings.replace('new AlertDialog.Builder(getParentActivity(), getResourceProvider())', 'new AlertDialog.Builder(getParentActivity())')
    write('FloatingDockSettingsActivity', settings)
    write('IconsResources', source('tw/nekomimi/nekogram/ui/icons/IconsResources.java'))
    write('IconPickerView', source('app/exteraless/icons/picker/IconPickerView.java'))
    samples = []
    if len(sys.argv) > 3:
        samples = [json.dumps(p.read_text('utf-8'), ensure_ascii=False) for p in sorted(Path(sys.argv[3]).glob('*.fdock'))]
        if not samples:
            raise ValueError('No .fdock files found')
    code = (ROOT / 'tests/android/DockEditorTest.java').read_text(encoding='utf-8')
    write('DockEditorTest', code.replace('/* CONFIG EXAMPLES */', ','.join(samples)))
    dest = out / 'res/drawable-xhdpi'
    dest.mkdir(parents=True)
    for name in ('ic_ab_back', 'msg_reset', 'msg_discussion', 'menu_chats', 'msg_edit', 'msg_close',
                 'msg_photoeditor', 'msg_addbot', 'msg_home', 'greydivider_bottom'):
        file = next((JAVA.parent / 'res/drawable-xhdpi').glob(name + '.*'))
        shutil.copyfile(file, dest / file.name)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as temp:
        run_instrumentation(sys.argv[1], PACKAGE, 'DockEditorTest', 'dock', generate, dependencies(Path(temp)),
                            screenshots=Path(sys.argv[2]),
                            components='<activity android:name=".DockEditorTest$Host" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>')
