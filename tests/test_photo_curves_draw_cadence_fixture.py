"""Guard real production source and the attached native A/B measurement seam."""
from java_source import java_block
from run_android_photo_curves_draw_cadence import JAVA, ROOT, HOST, generate


def test_native_curve_cadence_source(tmp_path):
    generate(tmp_path)
    source = (JAVA / "PhotoFilterCurvesControl.java").read_text(encoding="utf-8")
    generated = (tmp_path / "PhotoFilterCurvesControl.java").read_text(encoding="utf-8")
    assert source[source.index("public class PhotoFilterCurvesControl"):] == generated[generated.index("public class PhotoFilterCurvesControl"):]
    model = (JAVA / "PhotoFilterView.java").read_text(encoding="utf-8")
    copied = (tmp_path / "PhotoFilterView.java").read_text(encoding="utf-8")
    for start in ("    public static class CurvesValue {", "    public static class CurvesToolValue {"):
        assert model[model.index(start):model.index("        public void serializeToStream(", model.index(start))] in copied
    for signature in ("public float[] interpolateCurve(", "public CurvesToolValue("):
        assert java_block(model, signature) in copied
    fixture = (tmp_path / "PhotoCurvesDrawCadenceTest.java").read_text(encoding="utf-8")
    assert fixture == (ROOT / "tests/android/PhotoCurvesDrawCadenceTest.java").read_text(encoding="utf-8")
    assert 'android:exported="false"' in HOST and 'android:hardwareAccelerated="true"' in HOST
    for token in ("super.onDraw(canvas)", "if(suppressInDraw)return", "super.invalidate()", "startActivitySync(intent)",
                  "probe.isAttachedToWindow()", "probe.isHardwareAccelerated()", "host.hasWindowFocus()",
                  "addOnPreDrawListener", "previous!=value.cachedDataPoints", "PERSISTENT_IN_DRAW_INVALIDATION",
                  "NO_PERSISTENT_LOOP_PROVEN", "INCONCLUSIVE_UNSTABLE_WINDOW", "host.root.dispatchTouchEvent(touch)", "host.root.removeView(probe)",
                  "onWindowFocusChanged(boolean focused)", "onAttachedToWindow()", "onDetachedFromWindow()",
                  "onVisibilityChanged(View changed,int visibility)", "onWindowVisibilityChanged(int visibility)",
                  "start.equals(end)", "pair[0].end.equals(pair[1].start)", "nonHardware==0", "AtomicReference<Throwable>",
                  "catch(Throwable error){failure.set(error);}", "if(error instanceof Error e)throw e",
                  "probe.setVisibility(View.INVISIBLE)", "probe.model.activeType=1;probe.invalidate()"):
        assert token in fixture
    sample = java_block(fixture, "Sample sample(")
    assert "SystemClock.sleep(700)" in sample and "await(" not in sample and "while(" not in sample
    assert {path.name for path in tmp_path.glob("*.java")} == {"PhotoFilterCurvesControl.java", "RectOld.java", "PhotoFilterView.java", "PhotoCurvesDrawCadenceTest.java"}
