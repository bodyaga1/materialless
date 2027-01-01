"""Native preset layout using exact app methods and bundled typeface; synthetic palette only."""
import re, shutil, sys, tempfile
from java_source import java_block
from run_android_formatting import ROOT, JAVA, between, source, run_instrumentation
from run_android_expressive import graphics_jar
PACKAGE = 'app.materialless.accentpresettest'


def generate(out):
    def write(name, code):
        (out / (name + '.java')).write_text('package ' + PACKAGE + ';\n' + code, encoding='utf-8')
    page = source('app/exteraless/settings/MaterialAccentActivity.java')
    setup = between(page, 'HorizontalScrollView presetScroll =', '        LinearLayout heading =')
    method = java_block(page, 'private void addPresetButton(')
    def reverse(text, a, b):
        assert text.count(a) == 1, a
        return text.replace(a, b)
    oldsetup = reverse(setup,'        presetButtons.setGravity(Gravity.CENTER_VERTICAL);\n','')
    oldmethod = reverse(method,'button.setMinimumHeight(dp(54));','button.setMinimumHeight(dp(48));')
    oldmethod = reverse(oldmethod,'new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1)','new LinearLayout.LayoutParams(0, dp(54), 1)')
    oldmethod = oldmethod.replace('private void addPresetButton(', 'private void oldAddPresetButton(')
    style = source('app/exteraless/settingslist/ExpressiveStyle.java')
    style = style[:style.index('    private static final int[] SETTINGS_HUES')] + '}\n'
    style = style[:style.index('    public ExpressiveStyle(Theme.ResourcesProvider provider)')] + style[style.index('    ExpressiveStyle(int background, int accent)'):]
    style = re.sub(r'^(?:package |import (?:static )?org\.telegram\.).*$', '', style, flags=re.M)
    write('ExpressiveStyle','import static '+PACKAGE+'.AndroidUtilities.dp;\n'+style)
    test = (ROOT / 'tests/android/AccentPresetTest.java').read_text(encoding='utf-8')
    for key, code in [('SETUP',setup),('OLD_SETUP',oldsetup),('METHOD',method),('OLD_METHOD',oldmethod),('NORMALIZE',java_block(page,'static String normalizeSeed('))]:
        marker = '// EXTRACT_' + key
        assert test.count(marker) == 1
        test = test.replace(marker, code)
    write('AccentPresetTest', test)
    fonts = out / 'assets/fonts'; fonts.mkdir(parents=True)
    for name in ('rmedium.ttf','rregular.ttf'):
        shutil.copyfile(JAVA.parent / 'assets/fonts' / name, fonts / name)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as temp:
        run_instrumentation(sys.argv[1],PACKAGE,'AccentPresetTest','accent presets',generate,[graphics_jar(temp)],timeout=90)
