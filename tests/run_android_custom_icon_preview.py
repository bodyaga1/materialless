"""Native custom-icon cell decode/rebind test using only generated local PNGs."""
from pathlib import Path
import re
import sys
from java_source import java_block
ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'
PACKAGE = 'app.materialless.customiconpreviewtest'


def generate(out):
    icons = JAVA / 'app/exteraless/appicons'
    screen = (icons / 'AppIconsActivity.java').read_text(encoding='utf-8')
    custom = (icons / 'CustomAppIcon.java').read_text(encoding='utf-8')
    stock = (icons / 'AppIconCell.java').read_text(encoding='utf-8')
    layout = (JAVA / 'org/telegram/ui/Components/LayoutHelper.java').read_text(encoding='utf-8')
    util = (JAVA / 'org/telegram/messenger/AndroidUtilities.java').read_text(encoding='utf-8')
    fields = '\n'.join(re.search(pattern, custom, re.M).group().strip() for pattern in (
        r'^\s*private static final String FILE = [^;]+;',
        r'^\s*private static final int SIZE = [^;]+;',
        r'^\s*private static volatile long imageRevision;'))
    file_api = '\n'.join(java_block(custom, sig) for sig in ('private static File file(', 'static long imageRevision(',
                        'public static Bitmap load(', 'public static boolean exists('))
    cell = java_block(screen, 'private class CustomCell extends FrameLayout')
    preview = java_block(screen, 'private void preview(LauncherIcon icon, boolean fadeIcon)')
    dispatch = re.search(r'else if \(child instanceof CustomCell\) \{\s*(\(\(CustomCell\) child\)\.bindSelection\(\);)', preview).group(1)
    stock_draw = re.search(r'^\s*static final int SIZE_DP = [^;]+;', stock, re.M).group().strip() + '\n' + java_block(stock, 'static void drawSelection(')
    layout_api = '\n'.join(java_block(layout, sig) for sig in ('private static int getSize(float size)',
        'public static FrameLayout.LayoutParams createFrame(int width, int height, int gravity)',
        'public static FrameLayout.LayoutParams createFrame(int width, float height)'))
    fixture = (ROOT / 'tests/android/CustomIconPreviewNativeTest.java').read_text(encoding='utf-8')
    for key,code in [('FIELDS',fields),('FILE_API',file_api),('CELL',cell),('DISPATCH',dispatch),('DRAW',stock_draw),('LAYOUT',layout_api),('DP',java_block(util,'public static int dp(float value)'))]:
        marker='// EXTRACT_'+key; assert fixture.count(marker)==1, marker
        fixture=fixture.replace(marker,code)
    (out / 'CustomIconPreviewNativeTest.java').write_text('package '+PACKAGE+';\n'+fixture, encoding='utf-8')

if __name__ == '__main__':
    from run_android_formatting import run_instrumentation
    run_instrumentation(sys.argv[1],PACKAGE,'CustomIconPreviewNativeTest','custom icon preview',generate,timeout=90,
        components='<activity android:name=".CustomIconPreviewNativeTest$Host" android:exported="false" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>',permissions=())
