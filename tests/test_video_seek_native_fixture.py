"""Guard the offline standalone Android fixture's production method extraction."""
from pathlib import Path

from java_source import java_block
from run_android_video_seek_cancellation import JAVA, ROOT, generate


def test_native_video_seek_fixture_source(tmp_path):
    generate(tmp_path)
    viewer = (JAVA / "PhotoViewer.java").read_text(encoding="utf-8")
    seek = (JAVA / "Components/VideoPlayerSeekBar.java").read_text(encoding="utf-8")
    animated = (JAVA / "Components/AnimatedFloat.java").read_text(encoding="utf-8")
    generated_seek = (tmp_path / "VideoPlayerSeekBar.java").read_text(encoding="utf-8")
    generated_viewer = (tmp_path / "VideoSeekCancellationNativeTest.java").read_text(encoding="utf-8")
    generated_float = (tmp_path / "AnimatedFloat.java").read_text(encoding="utf-8")
    for signature in ("public boolean onTouch(", "public boolean cancelDrag()", "public void setProgress(float progress, boolean animated)"):
        # The old source has no cancelDrag; its fixture still compiles and can RED.
        if signature in seek:
            assert java_block(seek, signature) in generated_seek
    assert java_block(viewer, "public boolean onTouchEvent(MotionEvent event)", "private class VideoPlayerControlFrameLayout") in generated_viewer
    assert java_block(viewer, "private void showVideoSeekPreviewPosition(") in generated_viewer
    assert java_block(viewer, "final VideoPlayerSeekBar.SeekBarDelegate seekBarDelegate = new VideoPlayerSeekBar.SeekBarDelegate()") in generated_viewer
    assert java_block(animated, "public float set(float mustBe, boolean force)") in generated_float
    assert java_block(animated, "public float getValue()") in generated_float
    assert java_block(viewer, "{", "videoPreviewFrame = new VideoSeekPreviewImage(") in generated_viewer
    runner = (ROOT / "tests/run_android_video_seek_cancellation.py").read_text(encoding="utf-8")
    assert 'android:exported="false"' in runner
    assert "scenario.root.isShown()" in generated_viewer and "host.hasWindowFocus()" in generated_viewer
    assert "ValueAnimator.areAnimatorsEnabled()" in generated_viewer
    assert generated_viewer.count("ready.videoPreviewFrameAnimation.isStarted()") == 2
    assert "root.dispatchTouchEvent(event)" in generated_viewer
    assert "MotionEvent.obtain(" in generated_viewer
    assert "extends FrameLayout" in generated_viewer
    assert "ghost.getTargetValue()==0f&&!ghost.isInProgress()" in generated_viewer
    assert "readyCallback.run()" in generated_viewer
    assert all("import org.telegram" not in path.read_text(encoding="utf-8") for path in tmp_path.glob("*.java"))
    assert {path.name for path in tmp_path.glob("*.java")} == {"VideoSeekCancellationNativeTest.java", "VideoPlayerSeekBar.java", "AnimatedFloat.java", "CubicBezierInterpolator.java"}
