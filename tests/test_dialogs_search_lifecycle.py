"""Late search-header animator frames must not touch a cleared DialogsActivity."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
DIALOGS = (ROOT / 'org/telegram/ui/DialogsActivity.java').read_text()
BASE = (ROOT / 'org/telegram/ui/ActionBar/BaseFragment.java').read_text()


def test_header_callbacks_guard_before_touching_views():
    assert 'actionBar = null;' in java_block(BASE, 'public void clearViews(')
    for method in (
        'public void onFactorChanged(',
        'public void onFactorChangeFinished(',
        'private void checkUi_menuItems(',
        'private void checkUi_itemSearchVisibility(',
        'private void setSearchAnimationProgress(',
    ):
        body = java_block(DIALOGS, method).split('{', 1)[1]
        assert re.match(r'\s*if \(isFinished \|\| actionBar == null\) \{\s*return;\s*\}', body), method


def test_all_header_animators_cancel_on_destroy():
    fields = re.findall(r'private final BoolAnimator (\w+) =', DIALOGS)
    assert len(fields) == 10
    destroy = java_block(DIALOGS, 'public void onFragmentDestroy(')
    for field in fields:
        assert field + '.cancel();' in destroy
    assert destroy.index('searchAnimator = null;') < destroy.index('pendingSearchAnimator.cancel();')
    assert 'notificationsLocker.unlock();' in destroy


def test_late_frames_and_recreation_with_actual_dispatcher(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    callback = java_block(DIALOGS, 'public void onFactorChanged(')
    constants = '\n'.join(re.findall(r'private static final int ANIMATOR_ID_\w+ = \d+;', DIALOGS))
    invoked = set(re.findall(r'\b(checkUi_\w+)\(\);', callback))
    methods = '\n'.join('void ' + name + '(){touch();}' for name in sorted(invoked))
    fixture = '''
class DialogSearchLifecycle {
    static class FactorAnimator {}
    static class View { void invalidate() {} }
    Object actionBar = new Object();
    View fragmentView = new View();
    boolean isFinished;
    int touches;
    void touch() {
        if (isFinished || actionBar == null) throw new AssertionError("late UI callback");
        touches++;
    }
''' + constants + '\n' + methods + '\n' + callback + '''
    void frames() {
        for(int id=1; id<=10; id++){
            for(int frame=0; frame<=20; frame++)
                onFactorChanged(id, frame/20f, frame/20f, null);
        }
    }
    public static void main(String[] args) {
        DialogSearchLifecycle d = new DialogSearchLifecycle();
        // Search-button animation starts on a live header.
        d.onFactorChanged(ANIMATOR_ID_SEARCH_BUTTON_VISIBLE, .3f, .3f, null);
        if(d.touches != 1) throw new AssertionError("live animation disabled");
        d.actionBar = null;
        d.fragmentView = null;
        d.frames();
        if(d.touches != 1) throw new AssertionError("cleared view touched");
        // A reusable fragment can render again without permanently disabling animation.
        d.actionBar = new Object();
        d.fragmentView = new View();
        d.frames();
        int after = d.touches;
        if(after <= 1) throw new AssertionError("recreated view not updated");
        // Destroy precedes ActionBar clearance.
        d.isFinished = true;
        d.frames();
        d.actionBar = null;
        d.frames();
        if(d.touches != after) throw new AssertionError("destroyed view touched");
    }
}
'''
    path = tmp_path / 'DialogSearchLifecycle.java'
    path.write_text(fixture)
    subprocess.run(['javac', str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'DialogSearchLifecycle'], check=True)
