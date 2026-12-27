"""Check the real player router and core compatibility with the native engine."""
from pathlib import Path
import shutil
import subprocess
import xml.etree.ElementTree as ET
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main"
JAVA = ROOT / "java"
PLAYER = JAVA / "com/exteragram/messenger/player"
ROUTER = JAVA / "app/exteraless/player/Md3Player.java"

def test_player_selection_and_neighbor_order(tmp_path):
    source = ROUTER.read_text()
    music = (PLAYER / "MusicPlayerSheet.java").read_text()
    create = java_block(source, "public static BottomSheet create(")
    handles = java_block(source, "private static boolean handles(")
    neighbor = java_block(music, "private MessageObject getNeighborMessage(")
    assert "useExteraMusicPlayer()" in create
    assert "new MusicPlayerSheet(context, resourcesProvider)" in create
    assert "new PlayerSheet(context, resourcesProvider)" in create
    assert "new AudioPlayerAlert(context, resourcesProvider)" in create
    java = shutil.which("java")
    if not java:
        pytest.skip("JDK required")
    p = tmp_path / "ExteraRoute.java"
    p.write_text('''import java.util.ArrayList;
    class ExteraRoute {
        static class Context {}
        static class Theme { static class ResourcesProvider {} }
        static class BottomSheet {}
        static class MusicPlayerSheet extends BottomSheet {
            static MusicPlayerSheet instance;
            MusicPlayerSheet(Context c,Theme.ResourcesProvider p){}
            void dismiss(){instance=null;}
        }
        static class PlayerSheet extends BottomSheet {
            static PlayerSheet instance;
            PlayerSheet(Context c,Theme.ResourcesProvider p){}
            void dismissImmediately(){instance=null;}
        }
        static class AudioPlayerAlert extends BottomSheet {
            AudioPlayerAlert(Context c,Theme.ResourcesProvider p){}
        }
        static class AppearanceConfig {static boolean extera;static boolean useExteraMusicPlayer(){return extera;}}
        static boolean enabled=true;
        static boolean enabled(){return enabled;}
        static class MessageObject {boolean music;MessageObject(boolean m){music=m;}boolean isMusic(){return music;}}
        static class SharedConfig {static boolean shuffleMusic;}
        static class MediaController {
            static MediaController instance=new MediaController();
            static MediaController getInstance(){return instance;}
            MessageObject current;ArrayList<MessageObject> list=new ArrayList<>();
            int index=0;boolean reverse=false;
            MessageObject getPlayingMessageObject(){return current;}
            ArrayList<MessageObject> getPlaylist(){return list;}
            int getPlayingMessageObjectNum(){return index;}
            boolean isPlaylistOrderReversed(){return reverse;}
        }
    ''' + handles + create + neighbor + '''
        static void check(boolean b){if(!b)throw new AssertionError();}
        public static void main(String[] args) {
            var c=new Context();var r=new Theme.ResourcesProvider();var m=MediaController.instance;
            check(create(c,r) instanceof AudioPlayerAlert);
            m.current=new MessageObject(true);
            check(create(c,r) instanceof PlayerSheet);
            AppearanceConfig.extera=true;check(create(c,r) instanceof MusicPlayerSheet);
            enabled=false;check(create(c,r) instanceof AudioPlayerAlert);
            enabled=true;m.current=new MessageObject(false);check(create(c,r) instanceof AudioPlayerAlert);
            m.list.add(new MessageObject(true));m.list.add(new MessageObject(true));m.list.add(new MessageObject(true));
            var p=new ExteraRoute();check(p.getNeighborMessage(1)==m.list.get(2));
            check(p.getNeighborMessage(-1)==m.list.get(1));
            m.reverse=true;check(p.getNeighborMessage(1)==m.list.get(1));
            SharedConfig.shuffleMusic=true;check(p.getNeighborMessage(1)==null);
        }
    }''')
    subprocess.run([java,str(p)],check=True,timeout=30)

def test_music_player_native_components_privacy_and_resources():
    music = (PLAYER/"MusicPlayerSheet.java").read_text()
    actions = (PLAYER/"PlayerActions.java").read_text()
    queue = (PLAYER/"ui/PlayerQueueView.java").read_text()
    video = (JAVA/"org/telegram/ui/Components/VideoPlayer.java").read_text()
    media = (JAVA/"org/telegram/messenger/MediaController.java").read_bytes().decode("utf-8")
    assert "new PlayerCoverView(context)" in music
    assert "new PlayerControlsView(" in music and "new WavySeekBar(" in music
    assert "new PlayerQueueView(context, currentAccount)" in music and "new LyricsView(" in music
    assert "OnlineLyrics.loadCached" in music and "if (ExteraPlayerConfig.getLyricsOnline()) OnlineLyrics.fetch" in music
    assert "trackNoForwards = PlayerActions.isNoForwards(currentAccount, messageObject)" in music
    for sig in ("public void forward(", "public void forwardTo(", "public void share(", "public void saveToMusic("):
        assert "isNoForwards(currentAccount, messageObject)" in java_block(actions,sig)
    assert "NotificationCenter.musicListLoaded, savedMusicList" in queue
    assert "currentPlaylistNum = newIndex" in java_block(media,"else if (id == NotificationCenter.musicListLoaded)")
    assert "if (exteraMusicRhythm)" in video and "tap.createProcessor()" in video
    assert "messageObject.isMusic() && com.exteragram.messenger.player.ExteraPlayerConfig.styleSelected()" in media
    assert "buffer.duplicate()" in (PLAYER/"rhythm/RhythmTap.java").read_text()
    for locale in ("values","values-ru-rRU"):
        keys={x.get("name") for x in ET.parse(ROOT/"res"/locale/"extera_player_import.xml").getroot()}
        assert {"PlayerQueue","PlayerCollapse","PlayerRhythmBackground","PlayerSpeedPitch","LyricsOfferTitle"} <= keys
    assert not (PLAYER/"motion").exists()

def test_pitch_choice_preserves_materialless_and_classic_defaults(tmp_path):
    source = (PLAYER / "ExteraPlayerConfig.java").read_text()
    assert 'getBoolean("exteraMusicPitch", false)' in source
    methods = java_block(source, "public static boolean styleSelected()")
    methods += java_block(source, "public static boolean pitchForCurrentStyle()")
    methods = methods.replace("app.exteraless.appearance.AppearanceConfig.", "AppearanceConfig.")
    java = shutil.which("java")
    if not java:
        pytest.skip("JDK required")
    p = tmp_path / "PitchChoice.java"
    p.write_text("""class PitchChoice {
        static class AppearanceConfig {
            static boolean md3, extera;
            static boolean md3Player(){return md3;}
            static boolean useExteraMusicPlayer(){return extera;}
        }
        static boolean pitch;
        static boolean getPlayerSpeedPitch(){return pitch;}
    """ + methods + """
        static void check(boolean b){if(!b)throw new AssertionError();}
        public static void main(String[] args) {
            for (int i=0;i<8;i++){
                AppearanceConfig.md3=(i&1)!=0;
                AppearanceConfig.extera=(i&2)!=0;
                pitch=(i&4)!=0;
                check(pitchForCurrentStyle()==(i==7));
            }
        }
    }""")
    subprocess.run([java,str(p)],check=True,timeout=30)
