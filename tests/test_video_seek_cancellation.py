"""Ordinary PhotoViewer scrubbing lifecycle, using synthetic local callbacks."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram/ui"


@pytest.fixture(scope="module")
def compiled(tmp_path_factory):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    seek = (JAVA / "Components/VideoPlayerSeekBar.java").read_text()
    viewer = (JAVA / "PhotoViewer.java").read_text()
    signatures = ["public interface SeekBarDelegate", "public boolean onTouch(",
                  "public float getProgress()", "public int getThumbX()", "public int getWidth()",
                  "public boolean isDragging()", "public void setProgress(float progress, boolean animated)"]
    if "public boolean cancelDrag()" in seek:
        signatures.append("public boolean cancelDrag()")
    methods = "\n".join(java_block(seek, signature) for signature in signatures)
    loopback_start = seek.index("        float loopBack = animateThumbLoopBackProgress.set(0);")
    loopback_end = seek.index("        // Keep the original chapter", loopback_start)
    loopback_gate = seek[loopback_start:loopback_end]
    handler = java_block(viewer, "public boolean onTouchEvent(MotionEvent event)", "private class VideoPlayerControlFrameLayout")
    preview = "\n".join(java_block(viewer, s) for s in ("private void showVideoSeekPreviewPosition(",
                                                           "private void updateVideoSeekPreviewPosition()"))
    delegate = java_block(viewer, "final VideoPlayerSeekBar.SeekBarDelegate seekBarDelegate = new VideoPlayerSeekBar.SeekBarDelegate()")
    ready = "() -> " + java_block(viewer, "{", "videoPreviewFrame = new VideoSeekPreviewImage(")
    fixture = (ROOT / "tests/updater/VideoSeekCancellationTest.java").read_text()
    code = (fixture.replace("// PRODUCTION_SEEK", methods).replace("// PRODUCTION_LOOPBACK_GATE", loopback_gate).replace("// PRODUCTION_TOUCH", handler)
            .replace("// PRODUCTION_PREVIEW", preview).replace("// PRODUCTION_DELEGATE", delegate + ";")
            .replace("/* PRODUCTION_READY */", ready))
    output = tmp_path_factory.mktemp("video-seek-cancellation")
    source = output / "VideoSeekCancellationTest.java"
    source.write_text(code, encoding="utf-8")
    result = subprocess.run(["javac", "-encoding", "UTF-8", str(source)], capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
    return output


@pytest.mark.parametrize("case", ["ready-cancel", "pending-cancel", "hidden-cancel", "hidden-move", "hidden-up", "hidden-down",
                                 "latest-progress", "rapid-second-cancel", "ready-up", "pending-up", "shared-cancel",
                                 "loopback-cancel", "loopback-up", "shared-loopback-cancel"])
def test_seek_cancellation(compiled, case):
    result = subprocess.run(["java", "-cp", str(compiled), "VideoSeekCancellationTest", case],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
