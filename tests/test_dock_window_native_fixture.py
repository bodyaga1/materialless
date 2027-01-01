"""Guard extraction and local-only standalone native test setup."""
from pathlib import Path
import os
import subprocess
import sys
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'


def test_dock_native_window_fixture_generation(tmp_path):
    env = dict(os.environ)
    env.setdefault('ANDROID_HOME', str(tmp_path / 'unused-sdk'))
    env['PYTHONDONTWRITEBYTECODE'] = '1'
    subprocess.run([sys.executable, '-B', '-c',
        'from pathlib import Path; import sys; from run_android_dock_window import generate; generate(Path(sys.argv[1]))',
        str(tmp_path)], cwd=ROOT / 'tests', env=env, check=True)
    generated = (tmp_path / 'DockWindowTest.java').read_text(encoding='utf-8')
    assert '// EXTRACT_' not in generated
    dock = (JAVA / 'app/exteraless/appearance/FloatingDockView.java').read_text(encoding='utf-8')
    for sig in ('protected void onAttachedToWindow(', 'protected void onDetachedFromWindow(',
                'protected void onWindowVisibilityChanged(', 'private boolean canScheduleTick(',
                'private void scheduleTick(', 'private void tick('):
        assert java_block(dock, sig) in generated
    util = (JAVA / 'org/telegram/messenger/AndroidUtilities.java').read_text(encoding='utf-8')
    for sig in ('public static void runOnUIThread(Runnable runnable, long delay)',
                'public static void cancelRunOnUIThread(Runnable runnable)'):
        assert java_block(util, sig) in generated
    runner = (ROOT / 'tests/run_android_dock_window.py').read_text(encoding='utf-8')
    assert runner.count('android:exported="false"') == 2
    assert 'permissions=' not in runner and 'INTERNET' not in runner
    assert 'new Intent(host,Cover.class)' in generated
    assert 'isAttachedToWindow()&&dock.getWindowVisibility()!=View.VISIBLE' in generated
