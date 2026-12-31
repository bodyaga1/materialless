"""Run the dock editor, its SharedPreferences, icon resources and shape picker on Android."""
import json
import re
import shutil
import sys
from pathlib import Path

from java_source import java_block
from run_android_formatting import JAVA, ROOT, run_instrumentation, source

PACKAGE = 'app.materialless.docktest'


def generate(out):
    def write(name, code):
        code = re.sub(r'^(package |import (org.telegram|app.exteraless|androidx|tw.nekomimi|xyz.nextalone)\.).*$', '', code, flags=re.M)
        code = code.replace('org.telegram.messenger.AndroidUtilities', PACKAGE + '.AndroidUtilities')
        code = code.replace('org.telegram.messenger.LocaleController', PACKAGE + '.LocaleController')
        code = re.sub(r'(?<!android\.)R\.string\.(\w+)', r'"\1"', code)
        code = code.replace('@Nullable', '').replace('@NonNull', '')
        (out / (name + '.java')).write_text('package ' + PACKAGE + ';\n' + code, encoding='utf-8')

    for name in ('FloatingDockEditor', 'FloatingDockStyle', 'FloatingDockConfig', 'FloatingDockIcons', 'FloatingDockCatalog', 'FloatingDockView'):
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
    write('IconsResources', source('tw/nekomimi/nekogram/ui/icons/IconsResources.java'))
    write('IconPickerView', source('app/exteraless/icons/picker/IconPickerView.java'))
    samples = []
    if len(sys.argv) > 3:
        samples = [json.dumps(p.read_text('utf-8'), ensure_ascii=False) for p in sorted(Path(sys.argv[3]).glob('*.fdock'))]
        if not samples:
            raise ValueError('No .fdock files found')
    code = (ROOT / 'tests/android/DockEditorTest.java').read_text(encoding='utf-8')
    settings = source('app/exteraless/settings/FloatingDockSettingsActivity.java')
    for signature in ('private static String tr(', 'private LinearLayout column(', 'private TextView option(',
                      'private static String[] iconChoices(', 'private void editIcons(', 'private void applySections('):
        method = java_block(settings, signature).replace('new AlertDialog.Builder(ctx, getResourceProvider())', 'new AlertDialog.Builder(ctx)')
        code = code.replace('// SETTINGS METHODS', method + '\n    // SETTINGS METHODS')
    write('DockEditorTest', code.replace('/* CONFIG EXAMPLES */', ','.join(samples)))
    dest = out / 'res/drawable-xhdpi'
    dest.mkdir(parents=True)
    for name in ('ic_ab_back', 'msg_reset', 'msg_discussion', 'menu_chats', 'msg_edit', 'msg_close', 'msg_photoeditor'):
        file = next((JAVA.parent / 'res/drawable-xhdpi').glob(name + '.*'))
        shutil.copyfile(file, dest / file.name)


if __name__ == '__main__':
    run_instrumentation(sys.argv[1], PACKAGE, 'DockEditorTest', 'dock', generate, screenshots=Path(sys.argv[2]),
                        components='<activity android:name=".DockEditorTest$Host" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>')
