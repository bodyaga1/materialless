"""Exercise the complete native CropAreaView offscreen with synthetic rects only."""
from pathlib import Path
import re, sys, tempfile
from java_source import java_block
ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'
PACKAGE = 'app.materialless.cropareacornerstest'

def generate(out):
    crop = (JAVA / 'org/telegram/ui/Components/Crop/CropAreaView.java').read_text(encoding='utf-8')
    crop = re.sub(r'^(?:package |import org\.telegram\.|import androidx\.annotation\.Keep;).*$', '', crop, flags=re.M)
    (out / 'CropAreaView.java').write_text('package ' + PACKAGE + ';\n' + crop, encoding='utf-8')
    util = (JAVA / 'org/telegram/messenger/AndroidUtilities.java').read_text(encoding='utf-8')
    dp = java_block(util, 'public static int dp(float value)')
    test = (ROOT / 'tests/android/CropAreaLockedCornersNativeTest.java').read_text(encoding='utf-8')
    assert test.count('// EXTRACT_DP') == 1
    (out / 'CropAreaLockedCornersNativeTest.java').write_text('package ' + PACKAGE + ';\n' + test.replace('// EXTRACT_DP', dp), encoding='utf-8')

if __name__ == '__main__':
    from run_android_formatting import run_instrumentation
    from run_android_expressive import graphics_jar
    with tempfile.TemporaryDirectory() as temp:
        run_instrumentation(sys.argv[1], PACKAGE, 'CropAreaLockedCornersNativeTest', 'crop area locked corners', generate, [graphics_jar(temp)], timeout=90)
