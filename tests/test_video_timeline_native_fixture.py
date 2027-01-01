"""Verify native fixture source extraction without Android SDK or media files."""
from java_source import java_block
from run_android_video_timeline_geometry import SOURCE, generate


def test_native_timeline_geometry_source(tmp_path):
    generate(tmp_path)
    source = SOURCE.read_text(encoding="utf-8")
    fixture = (tmp_path / "VideoTimelineGeometryNativeTest.java").read_text(encoding="utf-8")
    signatures = ["public boolean onTouchEvent(MotionEvent event)", "private void drawProgress(Canvas canvas",
                  "public interface VideoTimelineViewDelegate"]
    signatures.extend(signature for signature in ("private float timelineStartX()", "private float timelineWidth()") if signature in source)
    for signature in signatures:
        assert java_block(source, signature) in fixture
    start = source.index("        final float px = dpf2(12);", source.index("protected void onDraw(Canvas canvas)"))
    end = source.index("        final float top =", start)
    assert source[start:end] in fixture
    assert "root.dispatchTouchEvent(event)" in fixture and "MotionEvent.obtain(" in fixture
    assert "root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY)" in fixture
    assert "root.draw(canvas)" in fixture and "Bitmap.createBitmap(" in fixture
    assert "createConfigurationContext(configuration)" in fixture and "configuration.densityDpi=densityDpi" in fixture
    assert "new MediaMetadataRetriever" not in fixture and "setVideoPath(" not in fixture
    assert "import org.telegram" not in fixture and "import androidx" not in fixture
    assert "s.resize(s.timeline.narrowFixtureWidth())" in fixture
    assert "Math.floor(dpf2(12)*2+dp(20))+1" in fixture
    assert "track>0f&&track<=1.0001f" in fixture and "near(s.pixel(1)-s.pixel(0),track" in fixture
    assert "startActivitySync" not in fixture
