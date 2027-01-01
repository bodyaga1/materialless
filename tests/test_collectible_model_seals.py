from pathlib import Path
from PIL import Image, ImageChops
import pytest

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / 'TMessagesProj/src/main'
BADGES = MAIN / 'java/app/exteraless/badges'

@pytest.mark.parametrize('name', ['end_crystal', 'totem', 'skippy', 'golden_apple'])
def test_model_art_and_alpha_atlases(name):
    for suffix in ('', '_back'):
        art = Image.open(MAIN / f'res/drawable-nodpi/materialless_badge_{name}{suffix}.png').convert('RGBA')
        assert art.width == art.height >= 256
        assert art.getpixel((0, 0))[3] == 0
        assert art.getchannel('A').getbbox() is not None
    for mode in ('yaw', 'loop'):
        atlas = Image.open(MAIN / f'assets/seals/{name}_{mode}.webp').convert('RGBA')
        side = atlas.width // 6
        assert atlas.width == side * 6 and atlas.height in (4 * side, 8 * side)
        assert atlas.getpixel((0, 0))[3] == 0
        frames = [atlas.crop((x * side, y * side, (x + 1) * side, (y + 1) * side))
                  for y in range(atlas.height // side) for x in range(6)]
        assert all(im.getchannel('A').getbbox() is not None for im in frames)
        assert any(ImageChops.difference(frames[0].convert('RGB'), im.convert('RGB')).getbbox() for im in frames[1:])

def test_model_frames_are_async_bounded_and_motion_aware():
    frames = (BADGES / 'CollectibleModelFrames.java').read_text()
    view = (BADGES / 'SupporterSealView.java').read_text()
    assert 'LruCache' in frames and 'getAllocationByteCount()' in frames
    assert 'Utilities.globalQueue.postRunnable' in frames and 'options.inSampleSize = miniature ? 2 : 1' in frames
    assert 'MaterialMotion.enabled()' in view and 'collectibleFrames.draw(canvas, yaw, extent, idle, ambientVisible(), ambientElapsed)' in view
    assert 'collectibleFrames != null || idlePending' in view
