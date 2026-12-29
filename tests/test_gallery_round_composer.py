"""Gallery video message crop/trim, entry points and native sending pipeline."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'
GEOMETRY = JAVA / 'app/exteraless/media/GalleryRoundGeometry.java'


@pytest.mark.skipif(not shutil.which('javac') or not shutil.which('java'), reason='JDK required')
def test_geometry_real_java(tmp_path):
    fixture = tmp_path / 'Probe.java'
    fixture.write_text('''
import app.exteraless.media.GalleryRoundGeometry;
public class Probe {
  static void check(boolean yes) {if(!yes) throw new AssertionError();}
  static void near(float a,float b){if(Math.abs(a-b)>.001f) throw new AssertionError(a+" != "+b);}
  static void assertBounds(GalleryRoundGeometry c) {
    check(c.centerX()-c.side()/2>=-.001 && c.centerX()+c.side()/2<=c.width+.001);
    check(c.centerY()-c.side()/2>=-.001 && c.centerY()+c.side()/2<=c.height+.001);
    near(c.cropPw()*c.width,c.cropPh()*c.height);
    check(c.startUs()>=0 && c.endUs()<=c.durationUs && c.endUs()>c.startUs());
    check(c.endUs()-c.startUs()<=GalleryRoundGeometry.MAX_US);
    check(c.endUs()-c.startUs()>=Math.min(1000000,c.durationUs));
  }
  public static void main(String[] args) {
    for(int[] dims:new int[][]{{1920,1080},{1080,1920},{512,512},{320,240}}) {
      GalleryRoundGeometry c = new GalleryRoundGeometry(dims[0],dims[1],120000000,-1,-1);
      check(c.startUs()==0 && c.endUs()==GalleryRoundGeometry.MAX_US);
      near(c.cropPx(),0); near(c.cropPy(),0);
      assertBounds(c);
      c.magnify(2,.5f,.5f); near(c.zoom(),2); assertBounds(c);
      c.pan(100,-100); assertBounds(c);
      c.magnify(100,.3f,.7f); near(c.zoom(),4); assertBounds(c);
      c.pan(-100,100); assertBounds(c);
      c.magnify(.0001f,.2f,.8f); near(c.zoom(),1); assertBounds(c);
      c.setStart(101000000); assertBounds(c); c.setEnd(1); assertBounds(c);
      c.setEnd(120000000); assertBounds(c);
    }
    for (int rotation:new int[]{0,90,180,270}) {
      GalleryRoundGeometry c=GalleryRoundGeometry.fromVideo(1920,1080,rotation,65000000,0,-1);
      check(c.width==(rotation%180==0?1920:1080)); check(c.height==(rotation%180==0?1080:1920));
      c.magnify(1.7f,.25f,.75f); c.pan(.15f,-.2f); assertBounds(c);
      // Verify the source window represented by TextureRenderer's normalized
      // coordinates and the source rectangle used by the thumbnail.
      near((.5f-c.cropPx())*c.width,c.centerX());
      near((.5f-c.cropPy())*c.height,c.centerY());
      near(c.cropPw()*c.width,c.side());
      near(c.cropPh()*c.height,c.side());
    }
    GalleryRoundGeometry selected = new GalleryRoundGeometry(1920,1080,120000000,25000000,45000000);
    check(selected.startUs()==25000000 && selected.endUs()==45000000);
    GalleryRoundGeometry capped = new GalleryRoundGeometry(1920,1080,120000000,20000000,100000000);
    check(capped.startUs()==20000000 && capped.endUs()==79990000);
    GalleryRoundGeometry shortClip = new GalleryRoundGeometry(300,300,80000,-1,-1);
    check(shortClip.endUs()==80000); assertBounds(shortClip);
  }
}
''')
    subprocess.run(['javac', '-d', str(tmp_path), str(GEOMETRY), str(fixture)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'Probe'], check=True)


def test_native_entry_points_and_sending_route():
    attach = (JAVA / 'org/telegram/ui/Components/ChatAttachAlert.java').read_text()
    viewer = (JAVA / 'org/telegram/ui/PhotoViewer.java').read_text()
    assert 'GalleryRoundComposer.title()' in attach and 'GalleryRoundComposer.title()' in viewer
    can_send = java_block(attach, 'public boolean canSendGalleryRound(')
    for check in ('ChatObject.canSendRoundVideo', 'voice_messages_forbidden', 'getStarsPrice() > 0',
                  'editingMessageObject != null', 'isPollAttach', 'GalleryRoundComposer.eligible'):
        assert check in can_send
    send = java_block(attach, 'public void showGalleryRoundEditor(')
    assert send.index('ensurePaidMessageConfirmation') < send.index('entry.editedInfo = info') < send.index('delegate.didPressedButton')
    assert send.count('stillCurrent.getAsBoolean()') >= 3
    assert 'chat.getTopicId() != topic' in send and 'getClientUserId() != owner' in send
    helper = (JAVA / 'org/telegram/messenger/SendMessagesHelper.java').read_text()
    assert '!item.videoEditedInfo.galleryRound) continue' in helper
    assert 'media.size() == 1 && item.isVideo && item.videoEditedInfo.roundVideo' in helper
    assert 'GalleryRoundComposer.validEditedInfo(item.path, item.videoEditedInfo)' in helper
    assert 'prepareSendingVideo(accountInstance, item.path, item.videoEditedInfo' in helper
    assert 'attributeVideo.round_message = isRound' in helper
    assert 'GalleryRoundThumbnail.crop(thumb, videoEditedInfo)' in helper


def test_native_editor_cleanup_and_real_round_metadata():
    source = (JAVA / 'app/exteraless/media/GalleryRoundComposer.java').read_text()
    assert 'setClipToOutline(true)' in source and 'outline.setOval' in source
    assert 'crop.magnify(' in source and 'crop.pan(' in source
    assert 'player.prepareAsync()' in source and 'new MediaMetadataRetriever()' in source
    assert 'dialog.setOnDismissListener' in source and 'player.release()' in source
    info = java_block(source, 'VideoEditedInfo info()')
    for field in ('info.roundVideo = true', 'info.galleryRound = true', 'info.cropState', 'info.resultWidth = info.resultHeight = GalleryRoundGeometry.SIZE',
                  'info.startTime = crop.startUs()', 'info.endTime = crop.endUs()'):
        assert field in info
    eligible = java_block(source, 'public static boolean eligible(')
    valid = java_block(source, 'public static boolean validEditedInfo(')
    assert 'info.endTime - info.startTime > GalleryRoundGeometry.MAX_US' in valid
    assert 'info.galleryRound' in valid and 'info.roundVideo' in valid
    assert 'photo.ttl == 0' in eligible and '!photo.hasSpoiler' in eligible and 'new File(photo.path).isFile()' in eligible
