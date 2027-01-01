"""Guard the native curve fixture's exact source generation offline."""
from java_source import java_block
from run_android_photo_curves_gesture import JAVA, ROOT, generate


def test_native_curve_fixture_source(tmp_path):
    generate(tmp_path)
    source = (JAVA / "PhotoFilterCurvesControl.java").read_text(encoding="utf-8")
    generated = (tmp_path / "PhotoFilterCurvesControl.java").read_text(encoding="utf-8")
    assert source[source.index("public class PhotoFilterCurvesControl"):] == generated[generated.index("public class PhotoFilterCurvesControl"):]
    for signature in ("public boolean onTouchEvent(", "private void handlePan(", "protected void onDraw("):
        assert java_block(source, signature) in generated
    rect = (JAVA / "RectOld.java").read_text(encoding="utf-8")
    assert rect[rect.index("public class RectOld"):] == "public class RectOld" + (tmp_path / "RectOld.java").read_text(encoding="utf-8").split("public class RectOld", 1)[1]
    model = (JAVA / "PhotoFilterView.java").read_text(encoding="utf-8")
    copied = (tmp_path / "PhotoFilterView.java").read_text(encoding="utf-8")
    for start in ("    public static class CurvesValue {", "    public static class CurvesToolValue {"):
        assert model[model.index(start):model.index("        public void serializeToStream(", model.index(start))] in copied
    for signature in ("public float[] interpolateCurve(", "public CurvesToolValue(", "public void fillBuffer("):
        assert java_block(model, signature) in copied
    for line in model.splitlines():
        if "private final static int curveGranularity =" in line or "private final static int curveDataStep =" in line:
            assert line in copied
    fixture = (tmp_path / "PhotoCurvesGestureNativeTest.java").read_text(encoding="utf-8")
    assert fixture == (ROOT / "tests/android/PhotoCurvesGestureNativeTest.java").read_text(encoding="utf-8")
    assert "root.dispatchTouchEvent(touch)" in fixture and "MotionEvent.obtain(" in fixture
    assert "MotionEvent.PointerProperties[]" in fixture and "ACTION_POINTER_INDEX_SHIFT" in fixture
    assert "root.draw(new Canvas(bitmap))" in fixture and "bitmap.getPixels(" in fixture
    assert "configuration.densityDpi=160" in fixture and "curves.setDelegate(" in fixture
    assert "root.measure(View.MeasureSpec.makeMeasureSpec(540,View.MeasureSpec.EXACTLY)" in fixture
    assert "startActivitySync" not in fixture and "import org.telegram" not in generated
    assert {path.name for path in tmp_path.glob("*.java")} == {"PhotoFilterCurvesControl.java", "RectOld.java", "PhotoFilterView.java", "PhotoCurvesGestureNativeTest.java"}
