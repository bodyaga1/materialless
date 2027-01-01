"""Attached native ScrollView gestures in a synthetic choice-sheet host.

Uses the actual choice factory, adaptive DOWN policy and BottomSheet vertical
interception/nested-scroll methods. Not the full Telegram dialog or native animations.
Run with the repo's Android SDK/emulator runner:
  python tests/run_android_choice_sheet_scroll.py emulator-5554
"""
import re
import shutil
import sys
import tempfile
from pathlib import Path

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'
PACKAGE = 'app.materialless.choicescrolltest'


def generate(out):
    def source(name):
        return (JAVA / name).read_text(encoding='utf-8')

    choice = source('app/exteraless/settingslist/ExpressiveChoiceSheet.java')
    sheet = source('app/exteraless/settingslist/ExpressiveActionSheet.java')
    style = source('app/exteraless/settingslist/ExpressiveStyle.java')
    bottom = source('org/telegram/ui/ActionBar/BottomSheet.java')
    utilities = source('org/telegram/messenger/AndroidUtilities.java')
    content_start = sheet.index('        card = new LinearLayout(context);')
    content_end = sheet.index('        setCustomView(scroll);', content_start) + len('        setCustomView(scroll);')
    adaptive_fields = re.search(r'private boolean adaptiveContentScrolling, overflowPriority, defaultNestedScrolling;', sheet).group()
    policies = adaptive_fields + '\n' + '\n'.join(java_block(sheet, name) for name in (
        'public void prioritizeContentScrolling(', 'void prioritizeContentScrollingWhenOverflowing()',
        'private void updateAdaptiveContentScrolling()', 'public boolean dispatchTouchEvent(MotionEvent event)'))
    nested = '\n'.join(java_block(bottom, method).replace('@NonNull ', '') for method in (
        'public boolean onStartNestedScroll(', 'public void onNestedScrollAccepted(',
        'public void onNestedScroll(@NonNull View target', 'public void onNestedPreScroll(',
        'public void onStopNestedScroll('))
    claim_start = bottom.index('if (!disableScroll && maybeStartTracking && !startedTracking && (dy > 0')
    claim_end = bottom.index('} else if (ev == null', claim_start)
    claim = bottom[claim_start:claim_end].rstrip()
    gate = next(line.strip() for line in bottom.splitlines() if 'return (!intercept && maybeStartTracking)' in line)
    dismiss = java_block(bottom, 'private void checkDismiss(')
    decision = dismiss[dismiss.index('float translationY'):dismiss.index('} else {')] + '}'
    mix = next(line.strip() for line in style.splitlines() if 'public static int mix(int from, int to, float t)' in line)
    style_helpers = '\n'.join(java_block(style, name) for name in (
        'public static int ink(int bg)', 'public static GradientDrawable shape(',
        'public static Drawable ripple(', 'public static TextView label(')) + '\n' + mix
    test = (ROOT / 'tests/android/ChoiceSheetScrollTest.java').read_text(encoding='utf-8')
    for marker, code in (
        ('// CREATE', java_block(choice, 'public static ExpressiveActionSheet create(')),
        ('// CONTENT', sheet[content_start:content_end]), ('// POLICIES', policies),
        ('// ADD_CONTENT', java_block(sheet, 'public void addContentView(')),
        ('// INTERCEPT', java_block(bottom, 'public boolean onInterceptTouchEvent(MotionEvent event)')),
        ('// CLAIM', claim), ('// RETURN_GATE', gate), ('// NESTED', nested), ('// DISMISS_DECISION', decision),
        ('// STYLE_HELPERS', style_helpers),
        ('// DENSITY', java_block(utilities, 'public static int dp(float value)')),
    ):
        if len(re.findall(r'^\s*' + re.escape(marker) + r'\s*$', test, re.M)) != 1:
            raise ValueError(f'Expected exactly one {marker} fixture placeholder')
        test = re.sub(r'^([ \t]*)' + re.escape(marker) + r'[ \t]*$', lambda m: m.group(1) + code, test, flags=re.M)
    (out / 'ChoiceSheetScrollTest.java').write_text('package ' + PACKAGE + ';\n' + test, encoding='utf-8')
    assets = out / 'assets/fonts'
    assets.mkdir(parents=True)
    for name in ('rmedium.ttf', 'rregular.ttf'):
        shutil.copyfile(JAVA.parent / 'assets/fonts' / name, assets / name)


if __name__ == '__main__':
    from run_android_expressive import graphics_jar
    from run_android_formatting import run_instrumentation

    with tempfile.TemporaryDirectory() as temp:
        run_instrumentation(sys.argv[1], PACKAGE, 'ChoiceSheetScrollTest', 'choice sheet scroll', generate,
                            [graphics_jar(temp)], timeout=90,
                            components='<activity android:name=".ChoiceSheetScrollTest$Host" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>')
