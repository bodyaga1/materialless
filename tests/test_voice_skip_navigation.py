"""Voice-only previous/next navigation and five-control M3 transport."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
MEDIA = (ROOT / "org/telegram/messenger/MediaController.java").read_text()
AUDIO = (ROOT / "org/telegram/ui/Components/AudioPlayerAlert.java").read_text()
CHAT = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
ROW = (ROOT / "app/exteraless/player/ControlsRow.java").read_text()


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_real_queue_selection_and_native_tail(tmp_path):
    methods = "\n".join(java_block(MEDIA, sig) for sig in (
        'private static boolean sameVoiceScope(', 'static boolean voiceNavigationAllowed(',
        'private void addVoiceNavigation(', 'static int compareVoiceNavigation(', 'private void sortVoiceNavigation(', 'private int voiceNavigationIndex(',
        'MessageObject voiceNavigationTarget(', 'public boolean canSkipVoice(', 'public boolean skipVoice(',
        'MessageObject canonicalVoiceNavigationTarget(', 'boolean playVoiceNavigationTarget(',
    ))
    source = tmp_path / 'VoiceNavigationProbe.java'
    source.write_text('''
import java.util.ArrayList;
import java.util.List;
public class VoiceNavigationProbe {
    static class DialogObject {static boolean isEncryptedDialog(long id){return id==987;}}
    static class Owner {int date;}
    static class MessageObject {
        final int id, currentAccount; final long dialog,topic;
        final Owner messageOwner = new Owner();
        boolean voice=true, once, deleted, doc=true, reset, scheduled;
        MessageObject(int id,int account,long dialog,long topic,int date){this.id=id;currentAccount=account;this.dialog=dialog;this.topic=topic;messageOwner.date=date;}
        int getId(){return id;} long getDialogId(){return dialog;} long getTopicId(){return topic;}
        boolean isVoice(){return voice;} boolean isVoiceOnce(){return once;} boolean isAyuDeleted(){return deleted;} boolean isRoundVideo(){return false;}
        Object getDocument(){return doc?this:null;} void resetPlayingProgress(){reset=true;}
    }
    final ArrayList<MessageObject> voiceNavigation = new ArrayList<>();
    MessageObject playingMessageObject;
    static class VoiceHistoryNavigation {
        MessageObject anchor;
        boolean canSkip(int direction){return false;}
        boolean skip(int direction){return false;}
    }
    VoiceHistoryNavigation voiceHistory;
    void closeVoiceHistory(){voiceHistory=null;}
    boolean isPaused, selectedPaused; List<MessageObject> nativeTail = List.of();
    void replaceNativeVoicePlaylist(ArrayList<MessageObject> tail,boolean unread){assert !unread;nativeTail=List.copyOf(tail);}
    boolean playMessage(MessageObject target, boolean silent,boolean paused){assert !silent;playingMessageObject=target;selectedPaused=paused;return true;}
''' + methods.replace('MediaController::compareVoiceNavigation', 'VoiceNavigationProbe::compareVoiceNavigation') + '''
    public static void main(String[] args) {
        var p=new VoiceNavigationProbe();
        var older=new MessageObject(1,1,77,5,100);
        var current=new MessageObject(3,1,77,5,300);
        var next=new MessageObject(5,1,77,5,500);
        var later=new MessageObject(7,1,77,5,700);
        var crossAccount=new MessageObject(2,2,77,5,200);
        var crossDialog=new MessageObject(4,1,78,5,400);
        var crossTopic=new MessageObject(6,1,77,6,600);
        var once=new MessageObject(8,1,77,5,800);once.once=true;
        var music=new MessageObject(9,1,77,5,900);music.voice=false;
        var deleted=new MessageObject(10,1,77,5,1000);deleted.deleted=true;
        var noDoc=new MessageObject(11,1,77,5,1100);noDoc.doc=false;
        p.playingMessageObject=current;
        for(var item:List.of(later,current,older,next,once,music,deleted,crossAccount,crossDialog,crossTopic,noDoc,current))p.addVoiceNavigation(current,item);
        p.sortVoiceNavigation();
        assert p.voiceNavigation.equals(List.of(older,current,next,later));
        assert p.canSkipVoice(current,-1)&&p.canSkipVoice(current,1);
        assert !p.canSkipVoice(older,1)&&!p.canSkipVoice(current,0);
        p.isPaused=true;assert p.skipVoice(current,-1);
        assert p.selectedPaused&&p.playingMessageObject==older&&!older.reset;
        assert p.nativeTail.equals(List.of(older,current,next,later));
        assert !p.canSkipVoice(older,-1);
        assert p.skipVoice(older,1)&&p.playingMessageObject==current;
        p.isPaused=false;assert p.skipVoice(current,1)&&!p.selectedPaused;
        assert p.nativeTail.equals(List.of(next,later));
        assert p.skipVoice(next,1)&&!p.canSkipVoice(later,1);
        assert !p.skipVoice(later,1)&&p.playingMessageObject==later;
        next.deleted=true;assert p.skipVoice(later,-1)&&p.playingMessageObject==current;
        // Negative secret-chat IDs are ordered by date, newest ID decreases.
        p.voiceNavigation.clear();
        var secret1=new MessageObject(-10,1,987,0,100);var secret2=new MessageObject(-11,1,987,0,100);
        p.addVoiceNavigation(secret1,secret2);p.addVoiceNavigation(secret1,secret1);p.sortVoiceNavigation();
        assert p.voiceNavigation.equals(List.of(secret1,secret2));
    }
}
''')
    subprocess.run(['javac', '-d', str(tmp_path), str(source)], check=True)
    subprocess.run(['java', '-ea', '-cp', str(tmp_path), 'VoiceNavigationProbe'], check=True)


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_actual_five_button_geometry_at_all_phone_widths(tmp_path):
    source = tmp_path / 'VoiceWidths.java'
    source.write_text('public class VoiceWidths {\n' + java_block(ROW, 'static int[] voiceWidths(') + '''
    public static void main(String[] args) {
        for (int density : new int[]{1,2,3,4})
            for (int width=264;width<=800;width++)
                for (int center=64;center<=90;center++) {
                    int[] d=voiceWidths(width*density,center*density,48*density,58*density,2*density,8*density);
                    assert d[0]>=48*density && d[1]>=48*density;
                    assert d[0]+4*d[1]+2*d[2]+2*d[3]<=width*density;
                    assert d[2]>=0 && d[3]>=0;
                }
        int[] narrow=voiceWidths(240,90,48,58,2,8);
        assert narrow[0]==48&&narrow[1]==48&&narrow[2]==0&&narrow[3]==0;
    }
}
''')
    subprocess.run(['javac','-d',str(tmp_path),str(source)],check=True)
    subprocess.run(['java','-ea','-cp',str(tmp_path),'VoiceWidths'],check=True)


def test_actual_sheet_routes_and_paused_load_guard():
    layout = java_block(AUDIO, 'private void configureVoiceLayout(')
    assert 'voiceTransport.shuffle.setOnClickListener(v -> skipVoice(-1))' in layout
    assert 'voiceTransport.repeat.setOnClickListener(v -> skipVoice(1))' in layout
    assert 'voiceTransport.prev.setOnClickListener(v -> seekVoiceBy(-5000))' in layout
    assert 'voiceTransport.next.setOnClickListener(v -> seekVoiceBy(5000))' in layout
    assert 'AccDescrPreviousVoiceMessage' in layout and 'AccDescrNextVoiceMessage' in layout
    skip = java_block(AUDIO, 'private void skipVoice(')
    assert 'playing != lastMessageObject' in skip and 'playing.currentAccount != currentAccount' in skip
    assert 'voiceSeekBar.isDragging()' in skip and 'media.skipVoice(playing, direction)' in skip
    availability = java_block(AUDIO, 'private void updateVoiceNavigation(')
    assert 'media.canSkipVoice(playing, -1)' in availability and 'media.canSkipVoice(playing, 1)' in availability
    assert 'voiceTransport.shuffle.setEnabled(previous)' in availability and 'voiceTransport.repeat.setEnabled(next)' in availability
    mode = java_block(ROW, 'public void setVoiceMode()')
    assert 'R.drawable.msg_voice_previous' in mode and 'R.drawable.msg_voice_next' in mode
    assert 'setMeasuredDimension(width, dp(64))' in java_block(ROW, 'protected void onMeasure(')
    prepare = java_block(MEDIA, 'private boolean playMessage(final MessageObject messageObject, boolean silent, boolean startPaused)')
    assert 'downloadingCurrentMessage = true;\n            isPaused = startPaused;' in prepare
    assert 'if (!startPaused) audioPlayer.play();' in prepare
    assert 'if (!startPaused) startProgressTimer(playingMessageObject);' in prepare
    assert 'if (!startPaused && !messageObject.isOut()' in prepare
    assert 'playMessage(playingMessageObject, false, playingMessageObject.isVoice() && isPaused)' in MEDIA
    assert 'markMessageContentAsRead(messageObject)' in java_block(MEDIA, 'private boolean resumeAudio(')
    chat = java_block(CHAT, 'private void setChatVoiceMessagesPlaylist(')
    assert 'message.getDialogId() == start.getDialogId() && message.getTopicId() == start.getTopicId()' in chat
    assert 'createVoiceMessagesPlaylist(start, unread), unread, navigation' in chat
