"""Exercise the actual auto-check choice layout on Android with local test values only."""
import re
import shutil
import sys
import tempfile
from pathlib import Path

from java_source import java_block
from run_android_expressive import graphics_jar
from run_android_formatting import JAVA, ROOT, between, run_instrumentation, source

PACKAGE = 'app.materialless.autochecktest'


def generate(out):
    screen = source('app/exteraless/settings/MateriallessUpdateActivity.java')
    utilities = source('org/telegram/messenger/AndroidUtilities.java')
    updater = source('app/exteraless/updater/GitHubUpdater.java')
    layout = between(screen, '        content = new LinearLayout(context);',
                     '        contentHost.addView(content,')
    card = between(screen, '        autoCard = new LinearLayout(context);', '        betaRow = ')
    attach = next(line for line in screen.splitlines() if 'content.addView(autoCard,' in line)
    refresh = between(screen, '        autoCard.setBackground(round(surface, 24));',
                      '        final boolean betaEnabled = ')
    hours = re.search(r'^\s*public static final int\[\] AUTO_HOURS = \{[^;\n]+\};$', updater, re.M).group().strip()
    helpers = '\n'.join(java_block(screen, signature) for signature in (
        'private static int dp(', 'private static String tr(', 'private static TextView text(',
        'private static LinearLayout.LayoutParams ll(', 'private static GradientDrawable round(',
        'private static int blend(', 'private static int on('))
    test = (ROOT / 'tests/android/AutoCheckChipsTest.java').read_text(encoding='utf-8')
    for marker, code in (
        ('// CONTENT', layout), ('// CARD', card), ('// ATTACH', attach), ('// REFRESH', refresh),
        ('// CHIPS', java_block(screen, 'private static final class AutoCheckChips')),
        ('// HELPERS', helpers), ('// HOURS', hours), ('// DENSITY', java_block(utilities, 'public static int dp(float value)')),
    ):
        if test.count(marker) != 1:
            raise ValueError(f'Expected exactly one {marker} fixture placeholder')
        test = test.replace(marker, code)
    (out / 'AutoCheckChipsTest.java').write_text('package ' + PACKAGE + ';\n' + test, encoding='utf-8')
    assets = out / 'assets/fonts'
    assets.mkdir(parents=True)
    for name in ('rmedium.ttf', 'rregular.ttf'):
        shutil.copyfile(JAVA.parent / 'assets/fonts' / name, assets / name)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as temp:
        run_instrumentation(sys.argv[1], PACKAGE, 'AutoCheckChipsTest', 'autocheck', generate,
                            [graphics_jar(temp)], screenshots=Path(sys.argv[2]), timeout=90)
