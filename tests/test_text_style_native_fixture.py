from pathlib import Path
import os
import subprocess
import sys
ROOT=Path(__file__).resolve().parents[1]
def test_text_style_native_fixture_generation(tmp_path):
    env=dict(os.environ)
    env.setdefault('ANDROID_HOME',str(tmp_path/'unused-sdk'))
    env['PYTHONDONTWRITEBYTECODE']='1'
    subprocess.run([sys.executable,'-B','-c',
        'from pathlib import Path; import sys; from run_android_text_style_accessibility import generate,extracted; generate(Path(sys.argv[1])); s=(Path(sys.argv[1])/"TextStyleAccessibilityProbe.java").read_text(); assert all(x in s for x in extracted().values())',str(tmp_path)],cwd=ROOT/'tests',env=env,check=True)
    src=(tmp_path/'TextStyleAccessibilityProbe.java').read_text(encoding='utf-8')
    assert '// ACTUAL_' not in src
    assert 'Move up' in src and 'Move down' in src and 'Выше' in src and 'Ниже' in src
    assert 'createAccessibilityNodeInfo()' in src and 'performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK' in src
    assert 'parented-window-detached' in src
    assert 'NaConfig' not in src and 'setConfigString' not in src and 'SharedPreferences' not in src
    runner=(ROOT/'tests/run_android_text_style_accessibility.py').read_text(encoding='utf-8')
    assert 'android:exported="false"' in runner and 'permissions=' not in runner
