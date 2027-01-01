"""Native retained font-settings layout; only app/font IO/navigation are replaced."""
import re
import shutil
import sys
import tempfile
from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'
PACKAGE = 'app.materialless.fontsresponsivetest'


def source(relative):
    return (JAVA / relative).read_text(encoding='utf-8')


def between(text, start, end):
    return text[text.index(start):text.index(end, text.index(start))]


def generate(out):
    def write(name, code):
        (out / (name + '.java')).write_text('package ' + PACKAGE + ';\n' + code, encoding='utf-8')
    page = source('app/exteraless/settings/MaterialFontsActivity.java')
    fields = between(page, 'private static final int SYSTEM =', '    @Override public boolean isSupportEdgeToEdge()')
    create = between(page, 'colors = new ExpressiveStyle(getResourceProvider());', '\n    }\n\n    private static int categoryForFamily(')
    methods = '\n\n'.join(java_block(page, signature) for signature in (
        'private static int categoryForFamily(', 'private void showCategory(', 'private void section(',
        'private void addChoice(', 'private TextView button(', 'private void select(',
        'private int weightFor(', 'private Typeface faceFor(', 'private Typeface titleFaceFor(',
        'private void updatePreview(', 'private void setLoading(', 'private final class ResponsiveFontLayout',
        'public void onInsets('))
    fonts = source('app/exteraless/appearance/InterfaceFonts.java')
    family = (between(fonts, 'public static final int DEFAULT =', '    public static final int MAX_BYTES')
        + re.search(r'public static final int REGULAR =[^\n]+;', fonts).group() + '\n'
        + between(fonts, 'public enum BundledFont {', '        private Typeface face(String path, int weight)') + '    }\n'
        + java_block(fonts, 'public static boolean isLocalFamily('))
    dp = java_block(source('org/telegram/messenger/AndroidUtilities.java'), 'public static int dp(float value)')
    scroll = source('org/telegram/ui/Components/SectionsScrollView.java')
    padding = between(scroll, 'contentView.setPadding(dp(12), dp(enableTopPadding', '\n')
    style = source('app/exteraless/settingslist/ExpressiveStyle.java')
    style = style[:style.index('    private static final int[] SETTINGS_HUES')] + '}\n'
    style = re.sub(r'^(?:package |import (?:static )?org\.telegram\.).*$', '', style, flags=re.M)
    write('ExpressiveStyle', 'import static ' + PACKAGE + '.AndroidUtilities.dp;\n' + style)
    test = (ROOT / 'tests/android/FontsResponsiveTest.java').read_text(encoding='utf-8')
    for key, code in [('FIELDS',fields),('CREATE',create),('METHODS',methods),('FAMILY',family),('DP',dp),('SCROLL_PADDING',padding)]:
        marker='// EXTRACT_'+key
        assert test.count(marker)==1, marker
        test=test.replace(marker,code)
    write('FontsResponsiveTest',test)
    assets = out / 'assets/fonts'; assets.mkdir(parents=True)
    for name in ('rmedium.ttf','rregular.ttf'):
        shutil.copyfile(JAVA.parent / 'assets/fonts' / name, assets / name)


if __name__ == '__main__':
    from run_android_formatting import run_instrumentation
    from run_android_expressive import graphics_jar
    with tempfile.TemporaryDirectory() as temp:
        run_instrumentation(sys.argv[1], PACKAGE, 'FontsResponsiveTest', 'fonts responsive', generate,
            [graphics_jar(temp)], components='<activity android:name=".FontsResponsiveTest$Host" android:exported="false" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>',
            permissions=(), timeout=90)
