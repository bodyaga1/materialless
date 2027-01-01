"""Run exact dock periodic scheduling methods in actual Android Activity windows."""
import sys
from java_source import java_block
from run_android_formatting import ROOT, source, run_instrumentation

PACKAGE = 'app.materialless.dockwindowtest'


def generate(out):
    dock = source('app/exteraless/appearance/FloatingDockView.java')
    required = ('protected void onAttachedToWindow(', 'protected void onDetachedFromWindow(',
                'private void scheduleTick(', 'private void tick(')
    optional = ('protected void onWindowVisibilityChanged(', 'private boolean canScheduleTick(')
    actual = '\n'.join(java_block(dock, sig) for sig in required + tuple(s for s in optional if s in dock))
    utilities = source('org/telegram/messenger/AndroidUtilities.java')
    handler = '\n'.join(java_block(utilities, s) for s in (
        'public static void runOnUIThread(Runnable runnable, long delay)',
        'public static void cancelRunOnUIThread(Runnable runnable)'))
    test = (ROOT / 'tests/android/DockWindowTest.java').read_text(encoding='utf-8')
    for key, code in [('DOCK', actual), ('HANDLER', handler)]:
        marker = '// EXTRACT_' + key
        assert test.count(marker) == 1
        test = test.replace(marker, code)
    (out / 'DockWindowTest.java').write_text('package ' + PACKAGE + ';\n' + test, encoding='utf-8')


if __name__ == '__main__':
    run_instrumentation(sys.argv[1], PACKAGE, 'DockWindowTest', 'dock window', generate, timeout=90,
        components='<activity android:name=".DockWindowTest$Host" android:exported="false" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>'
                   '<activity android:name=".DockWindowTest$Cover" android:exported="false" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>')
