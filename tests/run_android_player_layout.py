"""Verify the isolated compact PlayerLayout viewport prototype on native Android Views.

Only geometry, actual local controls, and synthetic text are instantiated. This
is not the full player, a media test, or production-ready interaction verification.
"""
import re
import shutil
import sys
import tempfile
import io
import zipfile
from pathlib import Path

from java_source import java_block
from run_android_expressive import graphics_jar
from run_android_formatting import GRADLE, JAVA, ROOT, between, run_instrumentation, source

PACKAGE = 'app.materialless.playerlayouttest'
PLAYER = 'app/exteraless/player/'


def generate(out):
    def write(name, code):
        code = re.sub(r'^(?:package |import (?:org.telegram|app.exteraless|androidx.annotation|androidx.core.view)\.).*$', '', code, flags=re.M)
        code = code.replace('org.telegram.messenger.', PACKAGE + '.')
        code = code.replace('app.exteraless.appearance.MaterialMotion.', 'MaterialMotion.')
        code = code.replace('ViewCompat.LAYOUT_DIRECTION_', 'View.LAYOUT_DIRECTION_')
        code = code.replace('@NonNull ', '').replace('@Nullable ', '')
        (out / (name + '.java')).write_text('package ' + PACKAGE + ';\n' + code, encoding='utf-8')

    for name in ('ControlsRow', 'MorphButton', 'PlayerIcon', 'Spring', 'WavySeekBar'):
        write(name, source(PLAYER + name + '.java'))
    write('LayoutHelper', source('org/telegram/ui/Components/LayoutHelper.java'))
    sheet = source(PLAYER + 'PlayerSheet.java')
    bottom = source('org/telegram/ui/ActionBar/BottomSheet.java')
    style = source(PLAYER + 'PlayerStyle.java')
    utilities = source('org/telegram/messenger/AndroidUtilities.java')
    config = (ROOT / 'TMessagesProj/src/main/kotlin/app/exteraless/appearance/AppearanceConfig.kt').read_text(encoding='utf-8')

    # Keep the actual read-side style logic, with an in-memory stand-in for the
    # user's settings. No real configuration, account, media, or network code.
    style_methods = '\n'.join(java_block(style, signature) for signature in (
        'private static ConfigItem item(', 'public static int coverStyle(',
        'public static float coverSize(', 'public static int coverRadiusDp(', 'public static boolean coverSwipe(',
        'public static boolean titleCentered(', 'public static int titleSize(',
        'public static boolean titleAbove(', 'public static int[] order(',
        'public static boolean showActions(', 'public static boolean actionsIsland(',
        'public static boolean showModes(', 'public static boolean showLike(',
        'public static boolean showSource(', 'public static boolean wavy(',
        'public static float controlsScale('))
    style_constants = between(style, '    public static final int COVER_CARD', '    private PlayerStyle()')
    write('PlayerStyle', 'import android.text.TextUtils;\nimport java.util.ArrayList;\nimport java.util.List;\n'
          + 'public final class PlayerStyle {\n' + style_constants + style_methods + '\n}\n')
    fields = sorted(set(re.findall(r'AppearanceConfig\.(player\w+)', style_methods)))
    local_config = []
    for field in fields:
        default = re.search(r'\bval ' + field + r' = addConfig\("[^"]+", ConfigItem\.configType(?:Bool|Int|String), (true|false|-?\d+|"[^"]*")\)', config)
        if not default:
            raise ValueError(f'Cannot extract real default: {field}')
        local_config.append(f'    static final ConfigItem {field} = new ConfigItem({default.group(1)});')

    # Extract the real layout fields, constructor, order, and all geometry
    # methods. The ONLY geometry substitutions are the two fixture insets.
    player = java_block(sheet, 'private class PlayerLayout extends ViewGroup')
    geometry = between(player, '        private final Rect coverRect', '        private float tapX;')
    geometry += '\n' + java_block(player, 'PlayerLayout(Context context)')
    geometry += '\n@Override\n' + java_block(player, 'protected int getChildDrawingOrder(')
    geometry += '\n' + player[player.index('        private int gapBefore('):player.rfind('\n    }')]
    for name in ('Left', 'Right'):
        old = f'PlayerSheet.super.get{name}Inset()'
        if geometry.count(old) != 1:
            raise ValueError(f'Unexpected player inset reference: {old}')
        geometry = geometry.replace(old, f'get{name}Inset()')
    geometry = 'private class PlayerLayout extends ViewGroup {\n' + geometry + '\n}'

    # Preserve real View construction, text sizing, margins, and weights for
    # the header/title/timestamps/actions. UI event handlers are not carried
    # into the isolated APK. Artwork and hidden lyrics are placeholders only.
    rows = (between(sheet, '        header = new FrameLayout(context);', '        cover = new CoverImage(')
            + between(sheet, '        titleRow = new LinearLayout(context);', '        lyricsPanel = new LinearLayout(context);')
            + between(sheet, '        timeRow = new LinearLayout(context);', '        controls = new ControlsRow(context);')
            + between(sheet, '        group = new LinearLayout(context);', '        bubble = new TextView(context);')
            + between(sheet, '        bubble = new TextView(context);', '        applyStyle(false);'))
    rows = re.sub(r'^\s*\w+\.setOnClickListener\([^\n]*\);$', '', rows, flags=re.M)
    rows = re.sub(r'getString\(R\.string\.(\w+)\)', r'localText("\1")', rows)
    style_layout = between(sheet, '        int titleSize = PlayerStyle.titleSize();', '        PlayerColors target = colors;')
    # Use the actual preview branch for the synthetic player (no stored track).
    preview_branch = between(style_layout, '        if (previewMode) {', '        headerCenter.setVisibility(')
    style_layout = style_layout.replace(preview_branch, between(preview_branch, '            likeButton.setVisibility(', '\n        } else {') + '\n')
    action_layout = java_block(sheet, 'private void applyActionsStyle()')
    action_layout = action_layout.replace('        updateSpeed();\n        bindActionColors(colors);', '        // Local test labels/colors are already set; no playback/controller call.')
    action_layout = re.sub(r'getString\(R\.string\.(\w+)\)', r'localText("\1")', action_layout)
    action_layout += '\n' + java_block(sheet, 'private void setActionParams(') + '\n' + java_block(sheet, 'private float lyricsRadius(')
    icons = '\n'.join(re.search(r'^    private final PlayerIcon ' + name + r' = [^;]+;', sheet, re.M).group()
                      for name in ('collapseIcon', 'moreIcon', 'heartIcon'))
    # Restore original child insertion order where synthetic cover/lyrics and
    # actual SeekBar/ControlsRow replace only the non-layout callbacks.
    rows = rows.replace('        layout.addView(header);', '''        layout.addView(header);
        layout.addView(cover);
        layout.addView(coverScrim);''')
    rows = rows.replace('        layout.addView(titleRow);', '''        layout.addView(titleRow);
        layout.addView(lyricsPanel);
        layout.addView(seekBar);''')
    rows = rows.replace('        layout.addView(timeRow);', '''        layout.addView(timeRow);
        layout.addView(controls);''')
    test = (Path(__file__).parent / 'android/PlayerLayoutTest.java').read_text(encoding='utf-8')
    for marker, code in (
        ('// DENSITY', java_block(utilities, 'public static int dp(float value)') + '\n' + java_block(utilities, 'public static float dpf2(float value)')),
        ('// CONFIG', '\n'.join(local_config)), ('// ICONS', icons), ('// ROWS', rows),
        ('// APPLY_STYLE', style_layout), ('// ACTION_STYLE', action_layout), ('// PLAYER_LAYOUT', geometry), ('// PLAYER_VIEWPORT', java_block(sheet, 'private class PlayerViewport extends ViewGroup')),
        ('// COVER_GESTURE', java_block(sheet, 'private boolean onCoverTouch(') + '\n' + java_block(sheet, 'private void setCoverDrag(')),
        ('// BOTTOMSHEET_GATE', '\n'.join(java_block(bottom, signature) for signature in (
            'protected boolean isNestedScrollAllowed(', 'protected boolean tracksNestedTranslationOwnership(',
            'protected boolean isolatesNestedScrollSessions('))),
        ('// PLAYER_GATE', '\n'.join(java_block(sheet, signature) for signature in (
            'protected boolean isNestedScrollAllowed(', 'protected boolean tracksNestedTranslationOwnership(',
            'protected boolean isolatesNestedScrollSessions('))),
        ('// BOTTOMSHEET_NESTED', '\n'.join(java_block(bottom, signature) for signature in (
            'public boolean onStartNestedScroll(', 'public void onNestedScrollAccepted(',
            'public void onStopNestedScroll(', 'public void onNestedScroll(',
            'public void onNestedPreScroll(', 'public boolean onNestedFling(',
            'public boolean onNestedPreFling(', 'public int getNestedScrollAxes(',
            'private boolean isNestedSessionAllowed(', 'private void clearNestedSession(',
            'public void suppressOwnedNestedSession(',
            'private boolean canOwnNestedTranslation(', 'private void noteOwnedNestedTranslation(',
            'public void settleOwnedNestedTranslation(')).replace(
            'ViewCompat.SCROLL_AXIS_VERTICAL', 'View.SCROLL_AXIS_VERTICAL')),
    ):
        if test.count(marker) != 1:
            raise ValueError(f'Expected one {marker} fixture placeholder')
        test = test.replace(marker, code)
    write('PlayerLayoutTest', test)
    # Preserve the bundled title/button typeface used by the production UI.
    assets = out / 'assets/fonts'
    assets.mkdir(parents=True)
    shutil.copyfile(JAVA.parent / 'assets/fonts/rmedium.ttf', assets / 'rmedium.ttf')


def graphics_and_nested_jar(temp):
    jar = graphics_jar(temp)
    core = next((GRADLE / 'caches/modules-2/files-2.1/androidx.core/core/1.19.0').glob('*/*.aar'))
    helper = 'androidx/core/view/NestedScrollingParentHelper.class'
    with zipfile.ZipFile(core) as aar, zipfile.ZipFile(io.BytesIO(aar.read('classes.jar'))) as src, zipfile.ZipFile(jar, 'a') as dest:
        dest.writestr(helper, src.read(helper))
    return jar


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as temp:
        run_instrumentation(sys.argv[1], PACKAGE, 'PlayerLayoutTest', 'player viewport reachability prototype', generate,
                            [graphics_and_nested_jar(temp)], screenshots=Path(sys.argv[2]), timeout=90,
                            components='<activity android:name=".PlayerLayoutTest$Host" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>')
