"""Exercise launcher selection and shortcut confirmation without changing the host launcher."""
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / 'TMessagesProj/src/main'
ICONS = MAIN / 'java/app/exteraless/appicons'
CONTROLLER = MAIN / 'java/org/telegram/ui/LauncherIconController.java'
ANDROID = '{http://schemas.android.com/apk/res/android}'


def test_launcher_aliases():
    keys = re.findall(r'^\s+[A-Z0-9_]+\("(\w+Icon)"', CONTROLLER.read_text(encoding='utf-8'), re.M)
    aliases = [a for a in ET.parse(MAIN / 'AndroidManifest.xml').findall('application/activity-alias')
               if any(c.get(ANDROID + 'name') == 'android.intent.category.LAUNCHER'
                      for c in a.findall('intent-filter/category'))]
    assert len(keys) == len(set(keys)) == len(aliases) > 1
    assert {'org.telegram.messenger.' + key for key in keys} == {a.get(ANDROID + 'name') for a in aliases}
    assert [a.get(ANDROID + 'name') for a in aliases if a.get(ANDROID + 'enabled', 'true') == 'true'] == [
        'org.telegram.messenger.MaterialessLightIcon']
    for alias in aliases:
        assert alias.get(ANDROID + 'targetActivity') == 'org.telegram.ui.LaunchActivity'
        assert any(m.get(ANDROID + 'resource') == '@xml/shortcuts' for m in alias.findall('meta-data'))


def test_quick_actions():
    package = re.search(r'^APP_PACKAGE=(\S+)', (ROOT / 'gradle.properties').read_text(encoding='utf-8'), re.M)[1]
    activity = (MAIN / 'java/app/exteraless/shortcuts/QuickToggleActivity.java').read_text(encoding='utf-8')
    actions = re.findall(r'String ACTION_\w+ = "([^"]+)"', activity)
    intents = ET.parse(MAIN / 'res/xml/shortcuts.xml').findall('shortcut/intent')
    assert len(intents) == len(actions) >= 2
    assert {i.get(ANDROID + 'action') for i in intents} == set(actions)
    for intent in intents:
        assert intent.get(ANDROID + 'targetPackage') == package
        assert intent.get(ANDROID + 'targetClass') == 'app.exteraless.shortcuts.QuickToggleActivity'


@pytest.fixture(scope='module')
def classes(tmp_path_factory):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    out = tmp_path_factory.mktemp('app-icons')
    custom = (ICONS / 'CustomAppIcon.java').read_text(encoding='utf-8')
    controller = CONTROLLER.read_text(encoding='utf-8')
    manager = (ICONS / 'AppIcons.java').read_text(encoding='utf-8')
    screen = (ICONS / 'AppIconsActivity.java').read_text(encoding='utf-8')
    # Keep the real file handling, shortcut lifecycle, alias selection and event handlers.
    # Resource values and rendering are immaterial to these tests.
    resource_ids = re.findall(r'R\.(\w+)\.(\w+)', controller)
    resources = ''.join('static class ' + group + ' { static int ' + ','.join(sorted({n for g, n in resource_ids if g == group})) + '; }\n'
                        for group in sorted({g for g, _ in resource_ids}))
    controller = controller[controller.index('public class LauncherIconController'):]
    controller = controller.replace('public class LauncherIconController {', 'static class LauncherIconController { static class R {' + resources + '}')
    manager = (manager[manager.index('    private static volatile '):manager.index('    // пока все подписи')]
               + manager[manager.index('    public static LauncherIcon current('):manager.index('    // слои')])
    screen_source = screen
    screen = (screen[screen.index('    private boolean customSelected;'):screen.index('    private int tint;')]
              + screen[screen.index('    public void onActivityResultFragment('):screen.index('    private CharSequence customTitle(')]
              + screen[screen.index('    private void resetCustom('):screen.index('    private int baseColor(')])
    cell_start = screen_source.index('    private class CustomCell extends FrameLayout')
    cell = screen_source[cell_start:]
    cell_fields = re.search(r'^        private long boundImageRevision = -1;', cell, re.M)
    screen += ('\n' + java_block(screen_source, 'private void preview(LauncherIcon icon)')
               + '\n' + java_block(screen_source, 'private void preview(LauncherIcon icon, boolean fadeIcon)')
               + '\n' + java_block(screen_source, 'private void selectSavedCustom()')
               + '\n' + java_block(screen_source, 'private void refreshCells()')
               + '\nclass CustomCell extends View { final ImageView image = new ImageView(); final View plus = new View();\n'
               + (cell_fields[0] + '\n' if cell_fields else '')
               + java_block(cell, 'void bind()')
               + ('\n' + java_block(cell, 'void bindSelection()') if 'void bindSelection()' in cell else '')
               + '\n}\nclass Adapter {\n'
               + java_block(screen_source, 'public void onBindViewHolder(').replace('@NonNull ', '')
               + '\n}\n')
    template = (ROOT / 'tests/android/AppIconTest.java').read_text(encoding='utf-8')
    code = (template.replace('// CUSTOM', custom[custom.index('public final class CustomAppIcon'):].replace('public final class', 'static final class', 1))
            .replace('// CONTROLLER', controller).replace('// MANAGER', manager).replace('// SCREEN', screen))
    for prefix in ('org.telegram.messenger.', 'org.telegram.ui.', 'android.content.', 'android.app.', 'android.os.', 'android.system.'):
        code = re.sub(r'(?<!["\w])' + re.escape(prefix), '', code)
    (out / 'AppIconTest.java').write_text(code, encoding='utf-8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', out, out / 'AppIconTest.java'], check=True)
    return out


@pytest.mark.parametrize('scenario', [
    'write', 'write-false', 'write-throw', 'write-rename', 'decode-failed', 'new-photo',
    'request', 'decline-retry', 'approve', 'late-reset', 'late-unapply', 'late-photo', 'late-retry',
    'unsupported', 'old-android', 'locked', 'missing', 'update', 'rate-limit', 'failed-update',
    'unapply', 'reset', 'failed-disable', 'failed-reset', 'same-stock', 'different-stock', 'stock-fail',
    'stock-closed', 'custom-retry', 'custom-worker', 'save-worker', 'reset-worker', 'double-tap',
    'alias-pre33', 'alias-33', 'alias-fail', 'alias-rollback', 'alias-multiple', 'alias-none',
    'pending-fail', 'pending-repeat', 'queue-rejected', 'pending-success',
    'disable-fail-stock', 'retry-confirmed', 'removed-manually', 'pending-stock', 'recreated',
    'custom-closed', 'reset-fail-ui', 'custom-queue-rejected', 'failed-request', 'startup-fail',
    'preview-stock', 'preview-custom-selection', 'preview-external-replace-reset', 'preview-rebind',
    'preview-failed-mutation', 'preview-prefs-failure', 'preview-concurrent-mutation', 'preview-unreadable', 'preview-absent',
])
def test_app_icons(classes, tmp_path, scenario):
    subprocess.run(['java', '-ea', '-cp', classes, 'icons.AppIconTest', scenario], cwd=tmp_path, check=True, timeout=10)
