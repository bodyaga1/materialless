"""Exercise the actual Dock Buttons/Order handle state machine, without an account or UI mock-up."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / 'TMessagesProj/src/main/java/app/exteraless/appearance/FloatingDockEditor.java'


@pytest.fixture(scope='module')
def compiled(tmp_path_factory):
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    source = SOURCE.read_text(encoding='utf-8')
    fields = source[source.index('    private int rowH;'):source.index('    // палитра')]
    method = java_block(source, 'private boolean onHandle(')
    fixture = (ROOT / 'tests/updater/DockHandleTapGestureTest.java').read_text(encoding='utf-8')
    out = tmp_path_factory.mktemp('dock-handle-gesture')
    package = out / 'android/view'
    package.mkdir(parents=True)
    slop = package / 'ViewConfiguration.java'
    slop.write_text('package android.view; public class ViewConfiguration { public static ViewConfiguration get(Object context){return new ViewConfiguration();} public int getScaledTouchSlop(){return 8;}}')
    harness = out / 'DockHandleTapGestureTest.java'
    harness.write_text(fixture.replace('// PRODUCTION_FIELDS', fields).replace('// PRODUCTION_METHOD', method), encoding='utf-8')
    result = subprocess.run([javac, '-encoding', 'UTF-8', '-d', str(out), str(slop), str(harness)],
                            capture_output=True, text=True, timeout=30)
    assert result.returncode == 0, result.stderr
    return java, out


@pytest.mark.parametrize('case', ['tap', 'wiggle', 'horizontal', 'horizontal-return', 'diagonal', 'vertical-return',
                                 'up-displaced', 'up-diagonal', 'cancel', 'reorder', 'reorder-back',
                                 'multi-pointer', 'multi-pointer-handoff', 'stale-terminal', 'rebuild-terminal',
                                 'new-tap-after-drag', 'history-horizontal-return', 'history-raw-offset-return',
                                 'history-raw-offset-within', 'history-diagonal-return', 'history-vertical-return',
                                 'history-final-up', 'history-final-up-within', 'keyboard'])
def test_dock_handle_tap(compiled, case):
    java, out = compiled
    result = subprocess.run([java, '-cp', str(out), 'DockHandleTapGestureTest', case],
                            capture_output=True, text=True, timeout=15)
    assert result.returncode == 0, result.stdout + result.stderr
