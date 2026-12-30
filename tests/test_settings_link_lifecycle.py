"""Settings links can arrive before the destination view exists or while the stack is animating."""
import re
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block


JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'


@pytest.fixture(scope='module')
def settings_classes(tmp_path_factory):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    out = tmp_path_factory.mktemp('settings-links')
    base = (JAVA / 'tw/nekomimi/nekogram/settings/BaseNekoSettingsActivity.java').read_text(encoding='utf-8')
    screen = (JAVA / 'app/exteraless/settings/MateriallessSettingsActivity.java').read_text(encoding='utf-8')
    start = base.index('    private String pendingRowKey;')
    navigation = base[start:base.index('    protected void updateRows()', start)]
    # Include the real case-insensitive expand loop; only the UI group flag and row population are mocked.
    navigation += base[base.index('    protected static final class CollapsibleGroup'):
                       base.index('    private final HashMap<Integer, String> searchRows')]
    methods = (java_block(screen, 'public static MateriallessSettingsActivity forRow(')
               + java_block(screen, 'public void scrollToRow('))
    chats = (JAVA / 'app/exteraless/settings/OpenExteraChatsActivity.java').read_text(encoding='utf-8')
    hiding_rows = java_block(chats, 'private void updateHidingRows(')
    row_fields = 'int ' + ', '.join(sorted(set(re.findall(r'\b\w+Row\b', hiding_rows)))) + ';'
    hiding = row_fields + hiding_rows + java_block(chats, 'protected List<CollapsibleGroup> collapsibleGroups(')
    add_rows = java_block(base, 'protected int addRow()') + java_block(base, 'protected int addRow(String... keys)')
    template = Path(__file__).with_name('updater').joinpath('SettingsLinkLifecycleTest.java').read_text(encoding='utf-8')
    path = out / 'SettingsLinkLifecycleTest.java'
    path.write_text(template.replace('// BASE', navigation).replace('// NAVIGATION', methods)
                    .replace('// ADD_ROWS', add_rows).replace('// HIDING_ROWS', hiding), encoding='utf-8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', out, path], check=True)
    return out


@pytest.mark.parametrize('scenario', ['case', 'resolve', 'early', 'rejected', 'destroy', 'recreate', 'removed', 'moved', 'unknown', 'group', 'groupCase', 'hidingAliases', 'transition', 'account', 'pause', 'latest'])
def test_settings_row_lifecycle(settings_classes, scenario):
    subprocess.run(['java', '-cp', settings_classes, 'SettingsLinkLifecycleTest', scenario], check=True)
