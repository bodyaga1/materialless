from pathlib import Path
import os
import subprocess
import sys
from media_button_source import CASES, extract

ROOT = Path(__file__).resolve().parents[1]


def test_native_media_button_fixture_generation(tmp_path):
    env = dict(os.environ)
    env.setdefault('ANDROID_HOME', str(tmp_path / 'unused-sdk'))
    env['PYTHONDONTWRITEBYTECODE'] = '1'
    subprocess.run([sys.executable, '-B', '-c',
        'from pathlib import Path; import sys; from run_android_media_button_accessibility import generate; generate(Path(sys.argv[1]))',
        str(tmp_path)], cwd=ROOT / 'tests', env=env, check=True)
    generated = (tmp_path / 'MediaButtonAccessibilityProbe.java').read_text(encoding='utf-8')
    assert '// ACTUAL_' not in generated
    for case in CASES:
        assert extract(case) in generated
    assert 'writeButton.dispatchTouchEvent(down)' in generated
    assert 'writeButton.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK' in generated
    assert 'KeyEvent.KEYCODE_DPAD_CENTER' in generated
    assert 'setInTouchMode(true)' in generated and 'setInTouchMode(false)' in generated
    assert 'photoPreviewLayout' in generated
    runner = (ROOT / 'tests/run_android_media_button_accessibility.py').read_text(encoding='utf-8')
    assert 'android:exported="false"' in runner and 'permissions=' not in runner
