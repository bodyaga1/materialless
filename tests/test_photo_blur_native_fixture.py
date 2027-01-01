"""Guard the native first-pinch fixture's exact source generation offline."""
from java_source import java_block
from run_android_photo_blur_pinch import JAVA, ROOT, generate


def test_native_blur_fixture_source(tmp_path):
    generate(tmp_path)
    source = (JAVA / "PhotoFilterBlurControl.java").read_text(encoding="utf-8")
    generated = (tmp_path / "PhotoFilterBlurControl.java").read_text(encoding="utf-8")
    assert source[source.index("public class PhotoFilterBlurControl"):]==generated[generated.index("public class PhotoFilterBlurControl"):]
    for signature in ("public boolean onTouchEvent(", "private void handlePan(", "private void handlePinch(", "private float getDistance("):
        assert java_block(source, signature) in generated
    for name in ("RectOld", "Size"):
        original = (JAVA / (name + ".java")).read_text(encoding="utf-8")
        rendered = (tmp_path / (name + ".java")).read_text(encoding="utf-8")
        assert original[original.index("public class"):]==rendered[rendered.index("public class"):]
    fixture = (tmp_path / "PhotoBlurPinchNativeTest.java").read_text(encoding="utf-8")
    assert fixture == (ROOT / "tests/android/PhotoBlurPinchNativeTest.java").read_text(encoding="utf-8")
    assert "root.dispatchTouchEvent(event)" in fixture and "MotionEvent.obtain(" in fixture
    assert "MotionEvent.PointerProperties[]" in fixture and "ACTION_POINTER_INDEX_SHIFT" in fixture
    assert "root.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY)" in fixture
    assert "configuration.densityDpi=160" in fixture and "blur.setDelegate(" in fixture
    assert "startActivitySync" not in fixture and "import org.telegram" not in generated
    assert {path.name for path in tmp_path.glob("*.java")} == {"PhotoFilterBlurControl.java", "RectOld.java", "Size.java", "PhotoBlurPinchNativeTest.java"}
