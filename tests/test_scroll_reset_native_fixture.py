import os
import subprocess
import sys
from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'


def test_native_scroll_reset_extraction(tmp_path):
    env = dict(os.environ)
    env.setdefault('ANDROID_HOME', str(tmp_path / 'unused-sdk'))
    env['PYTHONDONTWRITEBYTECODE'] = '1'
    subprocess.run([sys.executable, '-B', '-c',
        'from pathlib import Path; import sys; from run_android_scroll_reset import generate; generate(Path(sys.argv[1]))',
        str(tmp_path)], cwd=ROOT / 'tests', env=env, check=True)
    generated = (tmp_path / 'ScrollResetTest.java').read_text(encoding='utf-8')
    style = (tmp_path / 'ExpressiveStyle.java').read_text(encoding='utf-8')
    assert '// EXTRACT_' not in generated
    page = (JAVA / 'app/exteraless/settings/ScrollAnimationSettingsActivity.java').read_text(encoding='utf-8')
    start = page.index('TextView reset = ExpressiveStyle.label(')
    reset = page[start:page.index('        return fragmentView = root;',start)]
    assert generated.count(reset) == 1
    old = reset.replace('        reset.setMinHeight(dp(52));\n','').replace('new LinearLayout.LayoutParams(-1, -2)','new LinearLayout.LayoutParams(-1, dp(52))')
    assert generated.count(old) == 1
    utilities = (JAVA / 'org/telegram/messenger/AndroidUtilities.java').read_text(encoding='utf-8')
    assert java_block(utilities,'public static int dp(float value)') in generated
    production_style = (JAVA / 'app/exteraless/settingslist/ExpressiveStyle.java').read_text(encoding='utf-8')
    for signature in ('public static TextView label(', 'public static GradientDrawable shape(', 'public static Drawable button(', 'public static Drawable ripple(', 'public static int ink('):
        assert java_block(production_style, signature) in style
    for name in ('rmedium.ttf','rregular.ttf'):
        assert (tmp_path / 'assets/fonts' / name).read_bytes() == (JAVA.parent / 'assets/fonts' / name).read_bytes()
    assert 'new ScrollView(context)' in generated
    assert 'scroll.setFillViewport(true);' in generated
    assert 'scroll.setClipToPadding(false);' in generated
    assert 'content.setPadding(dp(14), dp(12), dp(14), dp(20));' in generated
