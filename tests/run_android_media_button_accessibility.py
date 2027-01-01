"""Exercise actual button metadata and native actions on local synthetic views."""
import sys
from media_button_source import ROOT, CASES, extract
from run_android_formatting import run_instrumentation

PACKAGE = 'app.materialless.mediabuttonaccessibilitytest'


def generate(out):
    template = (ROOT / 'tests/android/MediaButtonAccessibilityProbe.java').read_text(encoding='utf-8')
    for i, case in enumerate(CASES):
        marker = f'// ACTUAL_{i}'
        assert template.count(marker) == 1
        template = template.replace(marker, extract(case))
    (out / 'MediaButtonAccessibilityProbe.java').write_text('package ' + PACKAGE + ';\n' + template, encoding='utf-8')


if __name__ == '__main__':
    run_instrumentation(sys.argv[1], PACKAGE, 'MediaButtonAccessibilityProbe', 'media button accessibility', generate, timeout=60,
        components='<activity android:name=".MediaButtonAccessibilityProbe$Host" android:exported="false" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>')
