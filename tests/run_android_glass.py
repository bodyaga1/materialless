"""Exercise post-draw capture with Android RenderNodes and controlled fragment bindings."""
import re
import sys

from java_source import java_block
from run_android_formatting import ROOT, run_instrumentation, source


PACKAGE = 'app.materialless.glasscheck'
GLASS = 'org/telegram/utils/glass/'


def generate(out):
    def write(name, code):
        (out / (name + '.java')).write_text('package ' + PACKAGE + ';\n' + code, encoding='utf-8')

    for path in (GLASS + 'GlassCaptureSourceCanvas', GLASS + 'positions/GlassPositionsArray',
                 GLASS + 'source/GlassSource', 'org/telegram/messenger/utils/RenderNodeEffects'):
        code = source(path + '.java')
        code = re.sub(r'^(?:package |import (?:androidx|org.telegram)\.|@RequiresApi).*$', '', code, flags=re.M)
        code = code.replace('@NonNull ', '').replace('@Nullable ', '').replace('@NonNull', '')
        code = code.replace('org.telegram.messenger.AndroidUtilities.dpf2', PACKAGE + '.GlassLifecycleTest.dpf2')
        write(path.split('/')[-1], code)

    base = source(GLASS + 'BaseFragmentSimpleGlass.java')
    engine = source(GLASS + 'GlassEngine.java')
    fade = source(GLASS + 'fade/GlassFadeBlurredDrawable.java')
    test = (ROOT / 'tests/android/GlassLifecycleTest.java').read_text(encoding='utf-8')
    test = test.replace('// DOWNSAMPLED', java_block(fade, 'public interface GlassFadeDownsampledSource').replace('@NonNull ', ''))
    test = test.replace('// POST_DRAW', java_block(engine, 'private void onPostDraw()'))
    test = test.replace('// FLAGS', '\n'.join(re.findall(r'public static final int FLAG_.*?;', engine)))
    test = test.replace('// PENDING', '\n'.join(re.findall(r'private boolean capturePositionsPending.*?;', base)))
    test = test.replace('// INVALIDATE', java_block(base, 'private void invalidate(int flags)'))
    test = test.replace('// HEADER', java_block(base, 'public void applyMaterialHeader(')
                        .replace('app.exteraless.appearance.', '').replace('app.exteraless.features.', ''))
    write('GlassLifecycleTest', test)


if __name__ == '__main__':
    run_instrumentation(sys.argv[1], PACKAGE, 'GlassLifecycleTest', 'glass', generate)
