"""Offscreen Android measurement of the actual transition preview and preset controls.

Run with an installed Android SDK + test emulator:
  python tests/run_android_section_animation.py emulator-5554 /tmp/section-ui
No app/account data; only fixture-local selection, palette, and preview animation phases.
"""
import re
import shutil
import sys
import tempfile
from pathlib import Path

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'
PACKAGE = 'app.materialless.sectionanimationtest'


def generate(out):
    def source(name):
        return (JAVA / name).read_text(encoding='utf-8')

    screen = source('app/exteraless/settings/SectionAnimationSettingsActivity.java')
    style = source('app/exteraless/settingslist/ExpressiveStyle.java')
    motion = source('app/exteraless/appearance/SectionMotion.java')
    utilities = source('org/telegram/messenger/AndroidUtilities.java')
    scroll = source('org/telegram/ui/Components/SectionsScrollView.java')
    layout_start = screen.index('        LinearLayout content = new LinearLayout(context);')
    layout_end = screen.index('        SectionsScrollView scroll = ', layout_start)
    content = screen[layout_start:layout_end].replace('LinearLayout content = ', 'content = ', 1)
    stage_start = screen.index('        FrameLayout stage = new FrameLayout(context);')
    stage_end = screen.index('        duration = new AnimationSlider(', stage_start)
    style_helpers = '\n'.join(java_block(style, signature) for signature in (
        'public static int ink(int bg)', 'public static GradientDrawable shape(',
        'public static Drawable ripple(', 'public static TextView label(',
        'public static LinearLayout.LayoutParams row('))
    constants = re.search(r'^\s*public static final int RISE = [^;\n]+;$', motion, re.M).group().strip()
    fixture = (ROOT / 'tests/android/SectionAnimationTest.java').read_text(encoding='utf-8')
    for marker, code in (
        ('// CONTENT', content),
        ('// STAGE_AND_PRESETS', screen[stage_start:stage_end]),
        ('// PRESET_ROW', java_block(screen, 'private static final class PresetRow')),
        ('// BUTTON', java_block(screen, 'private TextView button(')),
        ('// REFRESH', java_block(screen, 'private void refresh()')),
        ('// STYLE_HELPERS', style_helpers),
        ('// DENSITY', java_block(utilities, 'public static int dp(float value)')),
        ('// LERP', java_block(utilities, 'public static float lerp(float a, float b, float f)')),
        ('// OPTIONS', java_block(motion, 'public record Options(')),
        ('// MOTION_CONSTANTS', constants),
        ('// PRESET', java_block(motion, 'public static Options preset(')),
        ('// GATHER', java_block(scroll, 'private void gatherChildren(')),
    ):
        if len(re.findall(r'^\s*' + re.escape(marker) + r'\s*$', fixture, re.M)) != 1:
            raise ValueError(f'Expected exactly one {marker} fixture placeholder')
        fixture = re.sub(r'^([ \t]*)' + re.escape(marker) + r'[ \t]*$', lambda m: m.group(1) + code, fixture, flags=re.M)
    (out / 'SectionAnimationTest.java').write_text('package ' + PACKAGE + ';\n' + fixture, encoding='utf-8')
    assets = out / 'assets/fonts'
    assets.mkdir(parents=True)
    for name in ('rmedium.ttf', 'rregular.ttf'):
        shutil.copyfile(JAVA.parent / 'assets/fonts' / name, assets / name)


if __name__ == '__main__':
    from run_android_expressive import graphics_jar
    from run_android_formatting import run_instrumentation

    with tempfile.TemporaryDirectory() as temp:
        run_instrumentation(sys.argv[1], PACKAGE, 'SectionAnimationTest', 'section animation', generate,
                            [graphics_jar(temp)], screenshots=Path(sys.argv[2]), timeout=90)
