from java_source import java_block
from run_android_photo_curves_idle_fixed import ROOT, JAVA, HOST, generate


def test_native_curve_idle_fixed_source(tmp_path):
    generate(tmp_path)
    source=(JAVA/'PhotoFilterCurvesControl.java').read_text(encoding='utf-8')
    generated=(tmp_path/'PhotoFilterCurvesControl.java').read_text(encoding='utf-8')
    assert source[source.index('public class PhotoFilterCurvesControl'):]==generated[generated.index('public class PhotoFilterCurvesControl'):]
    model=(JAVA/'PhotoFilterView.java').read_text(encoding='utf-8')
    copied=(tmp_path/'PhotoFilterView.java').read_text(encoding='utf-8')
    for start in ('    public static class CurvesValue {','    public static class CurvesToolValue {'):
        assert model[model.index(start):model.index('        public void serializeToStream(',model.index(start))] in copied
    fixture=(tmp_path/'PhotoCurvesIdleFixedTest.java').read_text(encoding='utf-8')
    start=model.index('frameLayout1.setOnClickListener(v -> {\n                int num = (Integer) v.getTag();')
    end=model.index('            });',start)+len('            });')
    assert model[start:end] in fixture and java_block(model,'public void switchMode()') in fixture
    assert 'android:exported="false"' in HOST and 'android:hardwareAccelerated="true"' in HOST
    for token in ('super.onDraw(canvas)','super.invalidate()','probe.isAttachedToWindow()','probe.isHardwareAccelerated()',
                  'host.hasWindowFocus()','start.equals(end)','a.end.equals(b.start)','s.draw<=2','s.inDraw==0','s.draw==s.points',
                  'value.equals(probe.lastGeometry)','probe.requests==requests+1','probe.requests==requests','controller.channels[type].performClick()',
                  'controller.mode(2)','host.root.dispatchTouchEvent(touch)','Arrays.equals(current,oldCache[0])','host.root.removeView(probe)',
                  'pairs==3&&geometryDraws==4','start();'):
        assert token in fixture
    sample=java_block(fixture,'Sample sample(')
    assert 'SystemClock.sleep(700)' in sample and 'await(' not in sample and 'while(' not in sample
    for forbidden in ('suppressInDraw','EXTRACT_','new PhotoFilterView(','eglThread','BitmapFactory','getSharedPreferences','http://','https://'):
        assert forbidden not in fixture
    assert {p.name for p in tmp_path.glob('*.java')}=={'PhotoFilterCurvesControl.java','RectOld.java','PhotoFilterView.java','PhotoCurvesIdleFixedTest.java'}
