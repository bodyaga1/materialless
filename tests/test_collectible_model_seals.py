from pathlib import Path
from PIL import Image, ImageChops, ImageStat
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
    assert 'Utilities.globalQueue.postRunnable' in frames and 'options.inSampleSize = sample ? 2 : 1' in frames
    assert 'MaterialMotion.enabled()' in view and 'collectibleFrames.draw(canvas, yaw, extent, idle, ambientVisible(), ambientElapsed)' in view
    assert 'collectibleFrames != null || idlePending' in view


@pytest.mark.parametrize('name,count', [('end_crystal',96),('totem',72),('skippy',96),('golden_apple',72)])
def test_detail_native_animation_and_yaw_pages(name,count):
    asset = MAIN / 'assets/seals'
    anim = Image.open(asset / f'{name}_detail.webp')
    assert anim.n_frames == count and anim.size == (320,320)
    assert anim.info.get('loop') == 0
    frames=[]
    duration=0
    for i in range(count):
        anim.seek(i)
        frame=anim.convert('RGBA')
        assert frame.getpixel((0,0))[3] == 0
        assert frame.getchannel('A').getbbox() is not None
        assert anim.info['duration'] in (41,42)
        duration+=anim.info['duration']
        frames.append(frame.copy())
    assert duration == count*125//3
    # Loops must close without a larger silhouette jump than any normal step.
    def delta(a,b):
        return sum(ImageStat.Stat(ImageChops.difference(a,b)).mean)/4
    deltas=[delta(frames[i],frames[i-1]) for i in range(1,count)]
    seam=delta(frames[0],frames[-1])
    assert seam < max(deltas)*1.5+0.1
    for page in range(4):
        atlas=Image.open(asset / f'{name}_detail_yaw_{page}.webp').convert('RGBA')
        assert atlas.size == (1280,960)
        for j in range(12):
            cell=atlas.crop(((j%4)*320,(j//4)*320,(j%4+1)*320,(j//4+1)*320))
            assert cell.getpixel((0,0))[3] == 0
            assert cell.getchannel('A').getbbox() is not None

def test_native_detail_is_lifecycle_bounded_and_no_ghost_blend():
    renderer=(BADGES / 'CollectibleModelFrames.java').read_text()
    view=(BADGES / 'SupporterSealView.java').read_text()
    assert 'ImageDecoder.decodeDrawable' in renderer and 'AnimatedImageDrawable.REPEAT_INFINITE' in renderer
    assert 'detailYaw(0)' in renderer and 'DETAIL_COUNT = 48' in renderer
    assert 'setCallback(null)' in renderer and 'animation.stop()' in renderer
    assert 'collectibleFrames.release()' in view and 'collectibleFrames.pause()' in view
    assert 'PorterDuff.Mode.ADD' not in renderer and 'saveLayer' not in renderer
    assert 'Math.max(-48f, Math.min(48f, dyaw * .45f))' in view
