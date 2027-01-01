"""Guard exact wheel source and native pointer fixture generation."""
from java_source import java_block
from run_android_crop_rotation_pointer import JAVA, ROOT, generate


def test_native_crop_wheel_fixture_source(tmp_path):
    generate(tmp_path)
    source = (JAVA / "Crop/CropRotationWheel.java").read_text(encoding="utf-8")
    generated = (tmp_path / "CropRotationWheel.java").read_text(encoding="utf-8")
    assert source[source.index("public class CropRotationWheel"):] == generated[generated.index("public class CropRotationWheel"):]
    for signature in ("public boolean onTouchEvent(", "protected void onMeasure(", "protected void onDraw(", "public CropRotationWheel("):
        assert java_block(source, signature) in generated
    layout = (JAVA / "LayoutHelper.java").read_text(encoding="utf-8")
    layout_copy = (tmp_path / "LayoutHelper.java").read_text(encoding="utf-8")
    for signature in ("private static int getSize(float size)", "public static FrameLayout.LayoutParams createFrame(int width, int height, int gravity)"):
        assert java_block(layout, signature) in layout_copy
    fixture = (tmp_path / "CropRotationPointerNativeTest.java").read_text(encoding="utf-8")
    assert fixture == (ROOT / "tests/android/CropRotationPointerNativeTest.java").read_text(encoding="utf-8")
    for token in ("super.onTouchEvent(event)", "root.dispatchTouchEvent(touch)", "MotionEvent.obtain(", "MotionEvent.PointerProperties[]",
                  "ACTION_POINTER_INDEX_SHIFT", "Arrays.equals(wheel.ids,ids)", "wheel.index==index",
                  "root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY)",
                  "wheel.getChildAt(0).getRight()==AndroidUtilities.dp(70)", "configuration.densityDpi=dpi",
                  "getPointerId(i)", "boolean Bool(){return true;}", "AndroidUtilities.announcements==1"):
        assert token in fixture
    assert "startActivitySync" not in fixture
    assert "import org.telegram" not in generated and "import tw.nekomimi" not in generated
    assert {path.name for path in tmp_path.glob("*.java")} == {"CropRotationWheel.java", "LayoutHelper.java", "CropRotationPointerNativeTest.java"}
