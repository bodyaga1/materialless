"""Round video previews must not disappear before the visible texture has a frame."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
CONTROLLER = (ROOT / 'org/telegram/messenger/MediaController.java').read_text()
PIP = (ROOT / 'org/telegram/utils/pip/PipTextureView.java').read_text()


def test_pip_listener_and_player_generation():
    getter = java_block(PIP, 'public @Nullable SurfaceTextureListener getSurfaceTextureListener()')
    assert 'return externalListener;' in getter
    setter = java_block(PIP, 'public void setSurfaceTextureListener(')
    assert 'externalListener = listener;' in setter
    callback = java_block(CONTROLLER, 'public void onRenderedFirstFrame()', after='if (messageObject.isRoundVideo() || isVideo)')
    assert 'tag != playerNum || messageObject.isRoundVideo() && roundPip != null' in callback
    visible = java_block(CONTROLLER, 'public void setCurrentVideoVisible(')
    assert visible.index('currentAspectRatioFrameLayout.setDrawingReady(false)') < visible.index('videoPlayer.setTextureView(currentTextureView)')
    assert 'if (returningRound && frame != null)' in visible
    assert 'isDrawingWasReady = false' in visible


def test_round_frame_readiness(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source = '''
public class RoundFrameReady {
    static class SurfaceTexture {
        long timestamp;
        long getTimestamp() { return timestamp; }
    }
    static class TextureView {
        boolean available;
        SurfaceTexture texture;
        boolean isAvailable() { return available; }
        SurfaceTexture getSurfaceTexture() { return texture; }
    }
    static class FrameLayout {
        boolean ready, attached;
        Object parent;
        boolean isDrawingReady() { return ready; }
        boolean isAttachedToWindow() { return attached; }
        Object getParent() { return parent; }
    }
    static class Message {
        boolean round = true;
        boolean isRoundVideo() { return round; }
    }
    TextureView currentTextureView = new TextureView();
    FrameLayout currentAspectRatioFrameLayout = new FrameLayout();
    FrameLayout currentTextureViewContainer = new FrameLayout();
    Message playingMessageObject = new Message();
    Object roundPip, roundFrameView;
    ''' + java_block(CONTROLLER, 'public boolean isVideoDrawingReady()') + '''
    public static void main(String[] args) {
        RoundFrameReady s = new RoundFrameReady();
        s.currentAspectRatioFrameLayout.parent = s.currentTextureViewContainer;
        s.currentTextureViewContainer.attached = true;
        s.currentAspectRatioFrameLayout.ready = true;
        assert !s.isVideoDrawingReady(); // decoder ready, no real texture
        s.currentTextureView.available = true;
        s.currentTextureView.texture = new SurfaceTexture();
        assert !s.isVideoDrawingReady(); // empty buffer
        s.currentTextureView.texture.timestamp = 123;
        assert s.isVideoDrawingReady();
        s.roundPip = new Object();
        assert !s.isVideoDrawingReady(); // frame belongs to the floating player
        s.roundPip = null;
        s.currentTextureView.texture.timestamp = 0;
        s.roundFrameView = new Object();
        assert s.isVideoDrawingReady(); // paused PiP handoff has a real cached frame
        s.currentTextureViewContainer.attached = false;
        assert !s.isVideoDrawingReady();
        s.currentTextureViewContainer.attached = true;
        s.currentAspectRatioFrameLayout.parent = null;
        assert !s.isVideoDrawingReady();
        s.playingMessageObject.round = false;
        assert s.isVideoDrawingReady(); // ordinary inline video semantics unchanged
        s.currentAspectRatioFrameLayout.ready = false;
        assert !s.isVideoDrawingReady();
    }
}
'''
    path = tmp_path / 'RoundFrameReady.java'
    path.write_text(source)
    subprocess.run(['javac', str(path)], check=True)
    subprocess.run(['java', '-ea', '-cp', str(tmp_path), 'RoundFrameReady'], check=True)
