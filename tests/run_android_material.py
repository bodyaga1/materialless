"""Draw the actual transfer icons, hat, emoji viewport and settings insets on Android."""
import re
import shutil
import sys
from pathlib import Path

from run_android_formatting import JAVA, ROOT, between, run_instrumentation, source

PACKAGE = 'app.materialless.materialtest'


def generate(out):
    def write(name, code):
        code = re.sub(r'^(package |import (org.telegram|app.exteraless|androidx)\.).*$', '', code, flags=re.M)
        code = code.replace('app.exteraless.appearance.', '').replace('org.telegram.utils.glass.', '')
        (out / (name + '.java')).write_text('package ' + PACKAGE + ';\n' + code, encoding='utf-8')

    ui = 'org/telegram/ui/'
    for path in ('app/exteraless/appearance/NewYearHat', 'app/exteraless/appearance/SectionCardRecyclerView',
                 'app/exteraless/appearance/AltSeekbar', 'app/exteraless/appearance/AvatarCornersSeekBar',
                 'app/exteraless/appearance/M3CircularProgress', ui + 'Components/BlurredRecyclerView',
                 ui + 'Components/MediaActionDrawable'):
        code = source(path + '.java')
        if path.endswith(('AltSeekbar', 'AvatarCornersSeekBar')):
            code = 'import static ' + PACKAGE + '.AndroidUtilities.dp;\n' + re.sub(r'^import static org.telegram.*$', '', code, flags=re.M)
        if path.endswith('M3CircularProgress'):
            code = code.replace('import com.google.android.material.progressindicator.MateriallessCircularIndicator;', '')
        write(path.split('/')[-1], code)
    write('MateriallessCircularIndicator', (ROOT / 'tests/android/TransferIndicatorBridgeStub.java').read_text(encoding='utf-8'))

    strip = source(ui + 'Components/EmojiTabsStrip.java')
    strip = strip.replace('import tw.nekomimi.nekogram.NekoConfig;', 'import android.util.LongSparseArray;')
    strip = strip.replace('@NonNull ', '').replace('@Nullable ', '')
    strip = re.sub(r'R\.(?:drawable|raw)\.\w+', 'R.drawable.ayu_ghost', strip)
    write('EmojiTabsStrip', re.sub(r'R\.string\.\w+', 'R.string.Search', strip))
    write('EmojiAdapters', (ROOT / 'tests/android/EmojiAdapters.java').read_text(encoding='utf-8'))
    seek = source(ui + 'Components/SeekBarView.java').replace('org.telegram.messenger.LocaleController.', 'LocaleController.')
    preview = source('app/exteraless/appearance/ChatListPreviewCell.java')
    controls = (ROOT / 'tests/android/MaterialControls.java').read_text(encoding='utf-8')
    controls = controls.replace('// PRODUCTION_TOUCH',
        between(seek, '    public interface SeekBarViewDelegate', '    public SeekBarView(') +
        between(seek, '    public boolean onTouchEvent(MotionEvent event)', '    private int getInnerTrackColor()') +
        between(seek, '    private int minThumbX()', '    public void setLineWidth(') +
        between(seek, '    int lastValue;', '    public void setBufferedProgress(') +
        between(seek, '    protected void onMeasure(', '    @Override\n    protected void onLayout('))
    controls = controls.replace('// PRODUCTION_PREVIEW', between(preview, '    public void updateCentered(', '    @Override\n    public void invalidate()'))
    write('MaterialControls', controls)
    settings = source('tw/nekomimi/nekogram/settings/BaseNekoSettingsActivity.java')
    screen = source('app/exteraless/settings/MateriallessSettingsActivity.java')
    glass = source('org/telegram/utils/glass/BaseFragmentSimpleGlass.java')
    bar = source(ui + 'ActionBar/ActionBar.java')
    text = source(ui + 'ActionBar/SimpleTextView.java')
    dialogs = source(ui + 'DialogsActivity.java')
    chat = source(ui + 'ChatActivity.java')
    container = source(ui + 'Components/chat/ChatInputViewsContainer.java')
    launch = source(ui + 'LaunchActivity.java')
    floating = source(ui + 'Components/FragmentFloatingButton.java')
    methods = {
        'INSETS': between(settings, '    public void onInsets(int left', '    protected int getSettingsSideInset()'),
        'MEASURE': between(settings, '        protected void onMeasure(int widthSpec', '        @Override\n        protected void drawList('),
        'SIDE': between(screen, 'protected int getSettingsSideInset()', '    @Override\n    public void onResume()'),
        'GLASS': glass[glass.index('    public static int getOverscan('):glass.rindex('}')],
        'PLATE': between(bar, '    private int titleEndInset', '    public void setSearchFactor('),
        'TITLE': between(text, '    public float[] getLastTwoLettersSpan()', '\n    }') + '\n    }',
        'CORNER': between(dialogs, '    private void checkUi_itemSearchVisibility()', '    private boolean isSupportSearch()'),
        'VISIBILITY': between(floating, '    public static void setAnimatedVisibility(', '\n    }').replace('@Nullable ', '') + '\n    }',
        'OVERLAY': between(chat, '            float overlay = bottomViewsVisibilityController.getVisibility(BOTTOM_OVERLAY_CHAT_CONTAINER)',
                           '            chatInputViewsContainer.setInputBubbleAlpha('),
        'ACTIONS': between(container, '    public void setActionPlateVisibility(float overlay', '    /** [DICTATION]'),
        'PICKER': between(launch, '    private static final int PICK_ICON_IMAGE', '    @Override\n    protected void onActivityResult('),
    }
    test = (ROOT / 'tests/android/MaterialTest.java').read_text(encoding='utf-8')
    for key, method in methods.items():
        test = test.replace('// PRODUCTION_' + key, method)
    write('MaterialTest', test)
    values = out / 'res/values'
    values.mkdir(exist_ok=True, parents=True)
    (values / 'strings.xml').write_text('<resources><string name="Search">Search</string>'
                                       '<string name="GhostMode">Ghost mode</string></resources>', encoding='utf-8')
    for name in ('ml_title_hat', 'outline_header_search', 'ayu_ghost'):
        file = next((JAVA.parent / 'res').glob('drawable*/' + name + '.*'))
        dest = out / 'res' / file.parent.name
        dest.mkdir(exist_ok=True, parents=True)
        shutil.copyfile(file, dest / file.name)


if __name__ == '__main__':
    run_instrumentation(sys.argv[1], PACKAGE, 'MaterialTest', 'material', generate, screenshots=Path(sys.argv[2]))
