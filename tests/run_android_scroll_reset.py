"""Exercise the exact list-animation reset control in isolated Android native views."""
import re
import shutil
import sys
import tempfile
from java_source import java_block
from run_android_formatting import ROOT, JAVA, between, source, run_instrumentation
from run_android_expressive import graphics_jar

PACKAGE = 'app.materialless.scrollresettest'


def replace_once(text, old, new):
    assert text.count(old) == 1, old
    return text.replace(old, new)


def generate(out):
    def write(name, code):
        (out / (name + '.java')).write_text('package ' + PACKAGE + ';\n' + code, encoding='utf-8')
    page = source('app/exteraless/settings/ScrollAnimationSettingsActivity.java')
    setup = between(page, 'FrameLayout root = new FrameLayout(context);', '        TextView heading =')
    setup = replace_once(setup, 'scroll = new SectionsScrollView(context, content, getResourceProvider());', 'ScrollView scroll = new ScrollView(context);')
    setup = replace_once(setup, '        scroll.setDrawBackground(false);\n', '')
    setup = replace_once(setup, '        scroll.setDrawSectionCorners(false);\n', '')
    reset = between(page, 'TextView reset = ExpressiveStyle.label(', '        return fragmentView = root;')
    old = replace_once(reset, '        reset.setMinHeight(dp(52));\n', '')
    old = replace_once(old, 'new LinearLayout.LayoutParams(-1, -2)', 'new LinearLayout.LayoutParams(-1, dp(52))')
    dp = java_block(source('org/telegram/messenger/AndroidUtilities.java'), 'public static int dp(float value)')
    features = source('app/exteraless/features/BuiltInFeatures.java')
    names = re.findall(r'BuiltInFeatures.setInt\(BuiltInFeatures\.(\w+),', reset)
    assert len(names) == len(set(names)) == 5
    constants = '\n'.join(re.search(r'^\s*public static final String ' + name + r' = "[^"\n]+";', features, re.M).group().strip() for name in names)
    style = source('app/exteraless/settingslist/ExpressiveStyle.java')
    style = style[:style.index('    private static final int[] SETTINGS_HUES')] + '}\n'
    style = style[:style.index('    public ExpressiveStyle(Theme.ResourcesProvider provider)')] + style[style.index('    ExpressiveStyle(int background, int accent)'):]
    style = re.sub(r'^(?:package |import (?:static )?org\.telegram\.).*$', '', style, flags=re.M)
    write('ExpressiveStyle', 'import static ' + PACKAGE + '.AndroidUtilities.dp;\n' + style)
    test = (ROOT / 'tests/android/ScrollResetTest.java').read_text(encoding='utf-8')
    for key, code in [('SETUP', setup), ('RESET', reset), ('OLD_RESET', old), ('DP', dp), ('CONSTANTS', constants)]:
        test = replace_once(test, '// EXTRACT_' + key, code)
    write('ScrollResetTest', test)
    fonts = out / 'assets/fonts'; fonts.mkdir(parents=True)
    for name in ('rmedium.ttf', 'rregular.ttf'):
        shutil.copyfile(JAVA.parent / 'assets/fonts' / name, fonts / name)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as temp:
        run_instrumentation(sys.argv[1], PACKAGE, 'ScrollResetTest', 'scroll reset', generate,
                            [graphics_jar(temp)], timeout=90)
