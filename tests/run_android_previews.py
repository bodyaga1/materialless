"""Run the shape controls, widget placeholder, resize callbacks and sticker reset on Android."""
import re
import shutil
import sys
import tempfile
from pathlib import Path

from java_source import java_block
from run_android_expressive import graphics_jar
from run_android_formatting import JAVA, ROOT, between, run_instrumentation, source

PACKAGE = 'app.materialless.previewtest'


def generate(out):
    def write(name, code):
        code = re.sub(r'^(package |import (org.telegram|app.exteraless|androidx.annotation|androidx.core.view|androidx.core.content)\.).*$', '', code, flags=re.M)
        code = code.replace('org.telegram.messenger.', PACKAGE + '.').replace('app.exteraless.appearance.', '')
        code = code.replace('org.telegram.ui.Components.RecyclerListView.', 'RecyclerListView.')
        code = code.replace('ViewCompat.LAYOUT_DIRECTION_', 'View.LAYOUT_DIRECTION_').replace('@NonNull ', '')
        code = re.sub(r'(?<!android\.)R\.string\.(\w+)', r'"\1"', code)
        (out / (name + '.java')).write_text('package ' + PACKAGE + ';\n' + code, encoding='utf-8')

    components = 'org/telegram/ui/Components/'
    for name in ('LayoutHelper', 'CubicBezierInterpolator', 'ScaleStateListAnimator', 'HideViewAfterAnimation', 'AnimatedFloat', 'Easings'):
        write(name, source(components + name + '.java'))
    for name in ('appearance/FabShapeCell', 'appearance/ShapePreview', 'appearance/PreviewBackgroundDrawable', 'appearance/PreviewColors',
                 'chats/StickerShapeCell', 'chats/WidgetPlaceholder'):
        write(name.split('/')[-1], source('app/exteraless/' + name + '.java'))

    # Retain measurement, drawing, gesture handling and delegate calls. No media timestamps in settings.
    seek = source(components + 'SeekBarView.java')
    code = (between(seek, 'import static ', 'public class SeekBarView') + 'class SeekBarView extends FrameLayout {\n' +
            between(seek, '    public static final int SLIDER_STYLE_DEFAULT', '    private final SeekBarAccessibilityDelegate') +
            between(seek, '    private Paint innerPaint1;', '    private final Theme.ResourcesProvider') +
            java_block(seek, 'public interface SeekBarViewDelegate') + '''
            private final View textViewSwitcher;
            private int lastTimestampLabelWidth;
            SeekBarView(Context context) {
                super(context); setWillNotDraw(false); textViewSwitcher = new View(context);
                selectorWidth = dp(32); thumbSize = dp(24); currentRadius = dp(6);
                innerPaint1 = new Paint(1); outerPaint1 = new Paint(1);
                outerPaint1.setColor(Theme.getColor(Theme.key_player_progress));
            }
            private int getThemedColor(int key) { return Theme.getColor(key); }
            private int getTimestampLabelWidth() { return 0; }
            private void drawTimestampLabel(Canvas canvas) {}
            ''' + java_block(seek, 'public void setSeparatorsCount(') + '\n' +
            between(seek, '    @Override\n    public boolean onInterceptTouchEvent', '    public void clearTimestamps()') +
            java_block(seek, 'private void drawProgressBar(') + '\n}')
    write('SeekBarView', re.sub(r'^import xyz.*$', '', code, flags=re.M))
    page = source('app/exteraless/settings/OpenExteraChatsActivity.java')
    wide = source('app/exteraless/chats/WideChannelPostsPreviewCell.java')
    utilities = source('org/telegram/messenger/AndroidUtilities.java')
    test = (ROOT / 'tests/android/PreviewTest.java').read_text(encoding='utf-8')
    test = test.replace('// VISIBILITY', between(utilities, '    public static void updateViewVisibilityAnimated(', '    public static void updateViewShow('))
    test = test.replace('// SIZE_RESET', between(page, '    private void resetStickerSize()', '    // ---- Сворачиваемые группы'))
    test = test.replace('// SIZE_CELL', java_block(page, 'private class StickerSizeCell'))
    test = test.replace('// RESIZE_FIELDS', between(wide, '    private Runnable onResized;', '    public WideChannelPostsPreviewCell('))
    test = test.replace('// RESIZE', java_block(wide, 'public void setOnResized(') + '\n' +
                        between(wide, '    private void dispatchResized()', '    private static void applyBoundsProgress(') +
                        java_block(wide, 'protected void onDetachedFromWindow()'))
    recycler = source(components + 'RecyclerListView.java')
    test = test.replace('// MATERIAL_SETTINGS_ROW', java_block(recycler, 'public static boolean isMaterialSettingsRow(') + '\n' +
                        java_block(recycler, 'public boolean hasMaterialSettings()'))
    write('PreviewTest', test)
    dest = out / 'res/drawable'
    dest.mkdir(parents=True)
    icon = 'filled_fab_compose_32.xml'
    shutil.copyfile(JAVA.parent / 'res/drawable' / icon, dest / icon)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as temp:
        run_instrumentation(sys.argv[1], PACKAGE, 'PreviewTest', 'preview', generate, [graphics_jar(temp)],
                            components='<activity android:name=".PreviewTest$Host" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>',
                            screenshots=Path(sys.argv[2]))
