"""Exercise list-animation reset and preview rows with isolated native TextViews.

The preview uses a reduced native ScrollView adapter host instead of importing
Telegram's modified RecyclerListView and all of its app dependencies. Each
row uses the real create/bind code and vendored RecyclerView measure specs.
"""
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
    preview = java_block(page, 'private RecyclerListView createPreview(').replace('@NonNull ', '').replace('            @NonNull\n', '')
    old_preview = replace_once(preview, 'label.setPadding(dp(18), dp(4), dp(18), dp(4));',
                               'label.setPadding(dp(18), 0, dp(18), 0);')
    old_preview = replace_once(old_preview, '                label.setMinHeight(dp(54));\n', '')
    old_preview = replace_once(old_preview, 'new RecyclerView.LayoutParams(-1, -2)', 'new RecyclerView.LayoutParams(-1, dp(54))')
    old_preview = replace_once(old_preview, 'createPreview(Context context)', 'createOldPreview(Context context)')
    preview_add = between(page, 'content.addView(createPreview(context),', '\n')
    preview_add = replace_once(preview_add, 'createPreview(context)', 'preview')
    recycler = source('androidx/recyclerview/widget/RecyclerView.java')
    child_spec = java_block(recycler, 'public static int getChildMeasureSpec(int parentSize, int parentMode, int padding,')
    dp = java_block(source('org/telegram/messenger/AndroidUtilities.java'), 'public static int dp(float value)')
    features = source('app/exteraless/features/BuiltInFeatures.java')
    names = re.findall(r'BuiltInFeatures.setInt\(BuiltInFeatures\.(\w+),', reset)
    assert len(names) == len(set(names)) == 5
    constants = '\n'.join(re.search(r'^\s*public static final String ' + name + r' = "[^"\n]+";', features, re.M).group().strip() for name in names)
    style = source('app/exteraless/settingslist/ExpressiveStyle.java')
    style = style[:style.index('    public static Drawable settingsBadge(')] + '}\n'
    style = style[:style.index('    public ExpressiveStyle(Theme.ResourcesProvider provider)')] + style[style.index('    ExpressiveStyle(int background, int accent)'):]
    style = re.sub(r'^(?:package |import (?:static )?org\.telegram\.).*$', '', style, flags=re.M)
    write('ExpressiveStyle', 'import static ' + PACKAGE + '.AndroidUtilities.dp;\n' + style)
    test = (ROOT / 'tests/android/ScrollResetTest.java').read_text(encoding='utf-8')
    for key, code in [('SETUP', setup), ('RESET', reset), ('OLD_RESET', old), ('DP', dp), ('CONSTANTS', constants),
                      ('PREVIEW_SETUP', setup), ('PREVIEW', preview), ('OLD_PREVIEW', old_preview),
                      ('PREVIEW_ADD', preview_add), ('CHILD_MEASURE_SPEC', child_spec)]:
        test = replace_once(test, '// EXTRACT_' + key + '\n', code + '\n')
    write('ScrollResetTest', test)
    fonts = out / 'assets/fonts'; fonts.mkdir(parents=True)
    for name in ('rmedium.ttf', 'rregular.ttf'):
        shutil.copyfile(JAVA.parent / 'assets/fonts' / name, fonts / name)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as temp:
        run_instrumentation(sys.argv[1], PACKAGE, 'ScrollResetTest', 'scroll reset', generate,
                            [graphics_jar(temp)], timeout=90)
