"""Exercise real adjacent voice-history state machine against fake Telegram responses."""
from pathlib import Path
import shutil
import subprocess
import pytest

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
HISTORY = ROOT / "org/telegram/messenger/VoiceHistoryNavigation.java"

@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_real_history_lookup_with_fake_server(tmp_path):
    files = {
        "org/telegram/tgnet/TLRPC.java": """
package org.telegram.tgnet;
import java.util.ArrayList;
public class TLRPC {
 public static class InputPeer { public final long id; public InputPeer(long i){id=i;} }
 public static class TL_inputPeerEmpty extends InputPeer {public TL_inputPeerEmpty(){super(0);}}
 public static class TL_inputMessagesFilterVoice {}
 public static class TL_messages_search {
  public InputPeer peer, saved_peer_id; public String q; public Object filter;
  public int limit,offset_id,add_offset,flags,top_msg_id;
 }
 public static class Message {
  public int id,date; public long dialog_id,topic,random_id; public boolean voice=true,once,round,deleted,scheduled;
  public static Message TLdeserialize(NativeByteBuffer d,int n,boolean b){return d.message;}
  public void readAttachPath(NativeByteBuffer d,long u){}
 }
 public static class messages_Messages {
  public ArrayList<Message> messages=new ArrayList<>();
  public ArrayList<Object> users=new ArrayList<>(),chats=new ArrayList<>();
 }
}
""",
        "org/telegram/tgnet/NativeByteBuffer.java": """
package org.telegram.tgnet;
public class NativeByteBuffer {public TLRPC.Message message; public int readInt32(boolean b){return 0;} public void reuse(){}}
""",
        "org/telegram/tgnet/ConnectionsManager.java": """
package org.telegram.tgnet;
import java.util.*;
public class ConnectionsManager {
 public static final int ConnectionStateWaitingForNetwork=2, ConnectionStateConnected=3;
 public static final ConnectionsManager INSTANCE=new ConnectionsManager();
 public int state=3,seq,account; public Map<Integer,Pending> pending=new LinkedHashMap<>();
 public interface Callback {void done(Object result,Object error);}
 public record Pending(TLRPC.TL_messages_search req, Callback callback) {}
 public static ConnectionsManager getInstance(int a){INSTANCE.account=a;return INSTANCE;}
 public int getConnectionState(){return state;}
 public int sendRequest(TLRPC.TL_messages_search r, Callback c){pending.put(++seq,new Pending(r,c));return seq;}
 public void cancelRequest(int token,boolean notify){pending.remove(token);}
 public int token(int addOffset){return pending.entrySet().stream().filter(e->(e.getValue().req.add_offset<0)==(addOffset<0)).map(Map.Entry::getKey).findFirst().orElseThrow();}
 public void reply(int token,TLRPC.messages_Messages r){var p=pending.remove(token);p.callback.done(r,null);}
 public void fail(int token){var p=pending.remove(token);p.callback.done(null,new Object());}
}
""",
        "org/telegram/SQLite/SQLiteCursor.java": """
package org.telegram.SQLite;
import org.telegram.tgnet.*;
public class SQLiteCursor {
 private final TLRPC.Message[] list;
 private int i=-1;
 public SQLiteCursor(TLRPC.Message... ms){list=ms;}
 public boolean next(){return ++i<list.length;}
 public NativeByteBuffer byteBufferValue(int n){var d=new NativeByteBuffer();d.message=list[i];return d;}
 public int intValue(int n){return list[i].id;}
 public long longValue(int n){return 1;}
 public void dispose(){}
}
""",
        "org/telegram/messenger/Fakes.java": """
package org.telegram.messenger;
import org.telegram.tgnet.*;
import org.telegram.SQLite.*;
import java.util.*;
class AndroidUtilities {
 static final ArrayList<Runnable> delayed=new ArrayList<>();
 static void runOnUIThread(Runnable r){r.run();}
 static void runOnUIThread(Runnable r,long delay){delayed.add(r);}
 static void cancelRunOnUIThread(Runnable r){delayed.remove(r);}
}
class DialogObject {static boolean isEncryptedDialog(long d){return d==999;}}
class UserConfig {
 long clientUserId=77;
 static UserConfig getInstance(int a){return new UserConfig();}
 long getClientUserId(){return clientUserId;}
}
class MessagesController {
 static MessagesController getInstance(int a){return new MessagesController();}
 TLRPC.InputPeer getInputPeer(long d){return new TLRPC.InputPeer(d);}
 void putUsers(ArrayList<Object> list,boolean b){}
 void putChats(ArrayList<Object> list,boolean b){}
 void removeDeletedMessagesFromArray(long id,ArrayList<TLRPC.Message> list){list.removeIf(m->m.deleted);}
}
class FileLog {static void e(Exception e){throw new AssertionError(e);}}
class MediaDataController {static final int MEDIA_AUDIO=2;}
class MessagesStorage {
 static final MessagesStorage INSTANCE=new MessagesStorage(); static String sql;
 static TLRPC.Message[] cache={};
 static MessagesStorage getInstance(int a){return INSTANCE;}
 MessagesStorage getStorageQueue(){return this;}
 void postRunnable(Runnable r){r.run();}
 MessagesStorage getDatabase(){return this;}
 SQLiteCursor queryFinalized(String q){sql=q;return new SQLiteCursor(cache);}
}
class MessageObject {
 final int currentAccount; final TLRPC.Message messageOwner; boolean scheduled;
 MessageObject(int account,TLRPC.Message m,boolean a,boolean b){currentAccount=account;messageOwner=m;scheduled=m.scheduled;}
 int getId(){return messageOwner.id;}
 long getDialogId(){return messageOwner.dialog_id;}
 long getTopicId(){return messageOwner.topic;}
 boolean isVoiceOnce(){return messageOwner.once;}
 boolean isRoundVideo(){return messageOwner.round;}
 static boolean isVoiceMessage(TLRPC.Message m){return m.voice;}
 static long getDialogId(TLRPC.Message m){return m.dialog_id;}
}
class MediaController {
 MessageObject current,selected,known; int selections;
 boolean paused=true;
 static boolean voiceNavigationAllowed(MessageObject a,MessageObject b){
  return a!=null&&b!=null&&a.currentAccount==b.currentAccount&&a.getDialogId()==b.getDialogId()&&a.getTopicId()==b.getTopicId()
    &&b.messageOwner.voice&&!b.messageOwner.deleted&&!b.isVoiceOnce()&&!b.isRoundVideo()&&!b.scheduled;
 }
 static int compareVoiceNavigation(MessageObject a,MessageObject b){
  int c=Integer.compare(a.messageOwner.date,b.messageOwner.date);
  return c!=0?c:(DialogObject.isEncryptedDialog(a.getDialogId())?-1:1)*Integer.compare(a.getId(),b.getId());
 }
 MessageObject getPlayingMessageObject(){return current;}
 MessageObject voiceNavigationTarget(MessageObject m,int d){return known;}
 MessageObject canonicalVoiceNavigationTarget(MessageObject a,MessageObject m){return m;}
 boolean playVoiceNavigationTarget(MessageObject a,MessageObject t){if(a!=current)return false;selected=current=t;selections++;return true;}
}
""",
        "org/telegram/messenger/Probe.java": """
package org.telegram.messenger;
import org.telegram.tgnet.*;
import java.util.*;
public class Probe {
 static final ConnectionsManager net=ConnectionsManager.INSTANCE;
 static final MediaController media=new MediaController();
 static int updates;
 static TLRPC.Message msg(int mid,long did,long topic){var m=new TLRPC.Message();m.id=mid;m.date=mid;m.dialog_id=did;m.topic=topic;return m;}
 static TLRPC.messages_Messages response(TLRPC.Message... list){var r=new TLRPC.messages_Messages();r.messages.addAll(Arrays.asList(list));return r;}
 static VoiceHistoryNavigation begin(int id,long did,long topic){
  media.current=new MessageObject(2,msg(id,did,topic),false,true);
  var v=new VoiceHistoryNavigation(media,media.current,()->updates++);
  v.start();return v;
 }
 static void assertScope(ConnectionsManager.Pending p,long did,int offset,int topic,boolean forward){
  assert p.req().peer.id==did;
  assert p.req().filter instanceof TLRPC.TL_inputMessagesFilterVoice;
  assert p.req().offset_id==offset && p.req().q.isEmpty();
  assert p.req().top_msg_id==topic;
  assert p.req().add_offset==(forward?-p.req().limit:0);
 }
 public static void main(String[] args) {
  // Adjacent old and new messages absent from loaded queue. Server chooses
  // nearest even if response order is shuffled; other chat/topic and once excluded.
  var v=begin(100,-55,5);
  assertScope(net.pending.get(net.token(0)),-55,100,5,false);
  assertScope(net.pending.get(net.token(-1)),-55,100,5,true);
  assert v.canSkip(-1)&&v.canSkip(1);
  media.known=new MessageObject(2,msg(60,-55,5),false,true);
  var once=msg(99,-55,5);once.once=true;
  var round=msg(98,-55,5);round.round=true;
  var scheduled=msg(97,-55,5);scheduled.scheduled=true;
  net.reply(net.token(0),response(msg(80,-55,5),once,round,scheduled,msg(96,-55,9),msg(95,-77,5),msg(94,-55,5)));
  net.reply(net.token(-1),response(msg(130,-55,5),msg(105,-55,5)));
  assert v.skip(-1)&&media.selected.getId()==94;
  v.close();

  // Page consisting only of invalid records is not a false end.
  v=begin(100,-55,5);
  var page=new TLRPC.messages_Messages();
  for(int id=99;id>=68;id--){var m=msg(id,-55,5);m.once=true;page.messages.add(m);}
  net.reply(net.token(0),page);
  assertScope(net.pending.get(net.token(0)),-55,68,5,false);
  assert v.skip(-1);assert v.skip(-1);
  net.reply(net.token(0),response(msg(61,-55,5)));
  assert media.selected.getId()==61 && media.selections==2;
  v.close();

  // Rapid opposite taps: only last intended direction plays, stale callbacks ignored.
  v=begin(100,-55,5);
  assert v.skip(-1);assert v.skip(1);
  net.reply(net.token(0),response(msg(98,-55,5)));
  assert media.current.getId()==100;
  net.reply(net.token(-1),response(msg(110,-55,5)));
  assert media.current.getId()==110 && media.selections==3;
  v.close();

  // End disables that direction; cancelled or replaced anchors cannot play.
  v=begin(100,-55,5);
  net.reply(net.token(-1),response());
  assert !v.canSkip(1);
  int t=net.token(0);var stale=net.pending.get(t);
  assert v.skip(-1);v.close();
  stale.callback().done(response(msg(99,-55,5)),null);
  assert media.current.getId()==100&&media.selections==3;

  // Transient error falls back to local indexed history and retry remains possible.
  media.known=null; MessagesStorage.cache=new TLRPC.Message[]{msg(91,-55,5)};
  v=begin(100,-55,5);
  net.fail(net.token(0));
  assert MessagesStorage.sql.contains("m.uid = -55")&&MessagesStorage.sql.contains("m.topic_id = 5");
  assert MessagesStorage.sql.contains("m.mid > 0")&&v.skip(-1)&&media.current.getId()==91;
  v.close();
  MessagesStorage.cache=new TLRPC.Message[]{};
  v=begin(100,-55,5);net.fail(net.token(0));assert v.canSkip(-1)&&v.skip(-1);
  assert net.pending.get(net.token(0)).req().offset_id==100;v.close();

  // Secret and offline scopes never issue remote searches.
  net.state=ConnectionsManager.ConnectionStateWaitingForNetwork;
  v=begin(100,-55,0);assert net.pending.isEmpty() && v.canSkip(1);
  net.state=ConnectionsManager.ConnectionStateConnected;
  assert v.skip(1);
  net.reply(net.token(-1),response(msg(101,-55,0)));
  assert media.selected.getId()==101;
  v.close();
  net.state=ConnectionsManager.ConnectionStateConnected;
  v=begin(-100,999,0);assert net.pending.isEmpty();
  assert MessagesStorage.sql.contains("LEFT JOIN randoms_v2");v.close();

  // Saved Messages topic must be encoded as the saved peer.
  v=begin(55,77,44);
  var p=net.pending.get(net.token(0)).req();
  assert p.saved_peer_id.id==44 && (p.flags&4)!=0;
  v.close();
 }
}
""",
    }
    for rel, data in files.items():
        dest = tmp_path / rel
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_text(data)
    dst = tmp_path / "org/telegram/messenger/VoiceHistoryNavigation.java"
    shutil.copyfile(HISTORY, dst)
    subprocess.run(["javac", "-d", str(tmp_path), *map(str, tmp_path.rglob("*.java"))], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "org.telegram.messenger.Probe"], check=True)


def test_real_transport_wiring_and_scope():
    source = HISTORY.read_text()
    media = (ROOT / "org/telegram/messenger/MediaController.java").read_text()
    audio = (ROOT / "org/telegram/ui/Components/AudioPlayerAlert.java").read_text()
    assert "new TLRPC.TL_inputMessagesFilterVoice()" in source
    assert "req.add_offset = -PAGE_SIZE" in source
    assert "MessageObject.getDialogId(message) != dialog" in source
    assert "!DialogObject.isEncryptedDialog(anchor.getDialogId())" in source
    assert "m.uid = %d%s AND m.type = %d" in source
    assert "media.prepareVoiceHistory(playing, this::updateVoiceNavigation)" in audio
    assert "MediaController.getInstance().closeVoiceHistory()" in audio
    assert "timer == progressTimer && currentPlayingMessageObject == playingMessageObject" in media
    assert "target = canonicalVoiceNavigationTarget(expected, target)" in media
    assert "return playMessage(target, false, paused)" in media
