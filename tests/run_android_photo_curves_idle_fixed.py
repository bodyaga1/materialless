"""Strict actual production curve idle regression after the redraw fix (no suppression arm)."""
import sys
from java_source import java_block
from run_android_photo_curves_draw_cadence import ROOT, JAVA, PACKAGE, generate as generate_diagnostics
HOST = ('<activity android:name=".PhotoCurvesIdleFixedTest$Host" android:exported="false" '
        'android:hardwareAccelerated="true" android:theme="@android:style/Theme.Material.NoActionBar"/>')


def generate(out):
    # Reuse the exact full production control and model extraction; omit the previous
    # diagnostic A/B Instrumentation from this independent fix-only APK.
    generate_diagnostics(out)
    (out / 'PhotoCurvesDrawCadenceTest.java').unlink()
    model = (JAVA / 'PhotoFilterView.java').read_text(encoding='utf-8')
    start = model.index('frameLayout1.setOnClickListener(v -> {\n                int num = (Integer) v.getTag();')
    end = model.index('            });', start) + len('            });')
    click = model[start:end]
    mode = java_block(model, 'public void switchMode()')
    test = (ROOT / 'tests/android/PhotoCurvesIdleFixedTest.java').read_text(encoding='utf-8')
    for key, block in [('CHANNEL_CLICK', click), ('SWITCH_MODE', mode)]:
        marker = '// EXTRACT_' + key
        assert test.count(marker) == 1, marker
        test = test.replace(marker, block)
    (out / 'PhotoCurvesIdleFixedTest.java').write_text('package ' + PACKAGE + ';\n' + test, encoding='utf-8')


if __name__ == '__main__':
    from run_android_formatting import run_instrumentation
    run_instrumentation(sys.argv[1], PACKAGE, 'PhotoCurvesIdleFixedTest', 'photo curves idle fixed',
                        generate, components=HOST, timeout=90)
