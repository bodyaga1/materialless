"""Settings links can arrive before the destination view exists or while the stack is animating."""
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
    methods = (java_block(screen, 'public static MateriallessSettingsActivity forRow(')
               + java_block(screen, 'public void scrollToRow('))
    template = Path(__file__).with_name('updater').joinpath('SettingsLinkLifecycleTest.java').read_text(encoding='utf-8')
    path = out / 'SettingsLinkLifecycleTest.java'
    path.write_text(template.replace('// BASE', navigation).replace('// NAVIGATION', methods), encoding='utf-8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', out, path], check=True)
    return out


@pytest.mark.parametrize('scenario', ['case', 'resolve', 'early', 'rejected', 'destroy', 'recreate', 'removed', 'moved', 'unknown', 'group', 'transition', 'latest'])
def test_settings_row_lifecycle(settings_classes, scenario):
    subprocess.run(['java', '-cp', settings_classes, 'SettingsLinkLifecycleTest', scenario], check=True)
