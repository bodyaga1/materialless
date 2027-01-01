"""Exercise the real forward selection and destination resolution, without Telegram RPCs."""
from pathlib import Path
import subprocess
import shutil
import pytest
from java_source import java_block

JAVA = Path('TMessagesProj/src/main/java')
CHAT = JAVA / 'org/telegram/ui/ChatActivity.java'
PREVIEW = JAVA / 'org/telegram/messenger/MessagePreviewParams.java'


def run_java(tmp_path, name, source, *files):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    harness = tmp_path / (name.rsplit('.', 1)[-1] + '.java')
    harness.write_text(source)
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp_path), str(harness), *map(str, files)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), name], check=True)


def test_exact_forward_preview_selection(tmp_path):
    run_java(tmp_path, 'org.telegram.messenger.ForwardSelectionTest', '''
package org.telegram.messenger;
public class ForwardSelectionTest {
  static void check(boolean b) { if (!b) throw new AssertionError(); }
  public static void main(String[] args) {
    var a = new ForwardPreviewSelection.Key(0, -100, 25);
    var b = new ForwardPreviewSelection.Key(0, -200, 25);
    var c = new ForwardPreviewSelection.Key(1, -100, 25);
    var d = new ForwardPreviewSelection.Key(0, -100, 26);
    var sel = new ForwardPreviewSelection();
    sel.add(a, null); sel.add(b, null); sel.add(c, null);
    check(sel.count() == 3 && sel.toggle(b) && !sel.isSelected(b) && sel.isSelected(a) && sel.isSelected(c));
    var next = new ForwardPreviewSelection();
    next.add(b, sel); next.add(a, sel); next.add(d, sel);
    check(next.count() == 2 && !next.isSelected(b) && next.isSelected(d));
    check(next.toggle(d)); check(!next.toggle(a));
    var changed = new ForwardPreviewSelection(); changed.add(b, next); changed.ensureNotEmpty();
    check(changed.count() == 1 && changed.isSelected(b));
  }
}''', JAVA / 'org/telegram/messenger/ForwardPreviewSelection.java')


def test_destination_uses_selected_exact_peer_and_topic(tmp_path):
    code = CHAT.read_text()
    methods = '\n'.join(java_block(code, signature) for signature in (
        'private static final class ForwardDestination', 'private ForwardDestination resolveForwardDestination(',
        'private boolean isForwardSession(', 'private void sendForwardComment('))
    run_java(tmp_path, 'ForwardDestinationTest', '''
import java.util.*;
class ForwardDestinationTest {
    static class TLRPC {
        static class Peer { long id; Peer(long id) { this.id=id; }}
        static class Chat { boolean forum, mono, manage; }
        static class User { boolean bot; }
        static class TL_messageActionTopicCreate { String title; }
        static class Message { int id; String message; Peer peer_id, from_id; TL_messageActionTopicCreate action; }
        static class TL_message extends Message {}
        static class TL_forumTopic { int id; String title; boolean closed; Peer from_id; Message topicStartMessage; }
        static class TL_forumTopicDeleted extends TL_forumTopic {}
    }
    static class DialogObject { static boolean isChatDialog(long id){return id < 0;} static boolean isUserDialog(long id){return id > 0;} static long getPeerDialogId(TLRPC.Peer p){return p==null?0:p.id;} }
    static class ChatObject {
        static boolean isForum(TLRPC.Chat c){return c != null && c.forum;}
        static boolean isMonoForum(TLRPC.Chat c){return c != null && c.mono;}
        static boolean canManageMonoForum(int a, TLRPC.Chat c){return c != null && c.manage;}
        static boolean canManageTopic(int a, TLRPC.Chat c, TLRPC.TL_forumTopic t){return c != null && c.manage;}
    }
    static class UserObject { static boolean isBotForum(TLRPC.User u){return u != null && u.bot;} }
    static class MessagesStorage { static class TopicKey { long dialogId, topicId; TopicKey(long d,long t){dialogId=d;topicId=t;} }}
    static class MessageObject {
        TLRPC.Message root; boolean isTopicMainMessage; TLRPC.TL_forumTopic replyToForumTopic;
        MessageObject(int account,TLRPC.Message m,boolean a,boolean b){root=m;}
        static long getDialogId(TLRPC.Message m){return (m.from_id!=null ? m.from_id : m.peer_id).id;}
    }
    static class UserConfig {
       static class AccountSession {}
       AccountSession session = new AccountSession();
       boolean matchesAccountSession(AccountSession expected){return expected==session;}
    }
    static class Controller {
        TLRPC.Chat chat = new TLRPC.Chat(); TLRPC.User user = new TLRPC.User(); TLRPC.TL_forumTopic topic;
        TLRPC.Chat getChat(long id){return chat;}
        TLRPC.User getUser(long id){return user;}
        Controller getTopicsController(){return this;}
        TLRPC.TL_forumTopic findTopic(long did,long id){return topic;}
        TLRPC.Peer getPeer(long id){return new TLRPC.Peer(id);}
    }
    static class TextUtils { static boolean isEmpty(CharSequence c){return c==null||c.length()==0;} }
    static class SendMessagesHelper {
        static class SendMessageParams {
            long peer, monoForumPeer, payStars; int repeat; MessageObject reply, top;
            static SendMessageParams of(String text,long peer,MessageObject reply,MessageObject top,Object web,boolean search,Object entities,Object markup,Object params,boolean notify,int date,int repeat,Object animation,boolean update){
                SendMessageParams result=new SendMessageParams();result.peer=peer;result.reply=reply;result.top=top;result.repeat=repeat;return result;
            }
        }
        SendMessageParams sent; void sendMessage(SendMessageParams p){sent=p;}
    }
    boolean isFinished; int currentAccount=1; UserConfig config=new UserConfig(); Controller controller=new Controller(); SendMessagesHelper sender=new SendMessagesHelper();
    UserConfig getUserConfig(){return config;} Controller getMessagesController(){return controller;} SendMessagesHelper getSendMessagesHelper(){return sender;}
    static void check(boolean b){if(!b)throw new AssertionError();}
    ''' + methods + '''
    public static void main(String[] args){
       var t=new ForwardDestinationTest(); var conf=t.config.session;
       check(t.isForwardSession(1,conf)); t.config.session=new UserConfig.AccountSession(); check(!t.isForwardSession(1,conf));
       t.controller.chat.forum=true; var forum=new TLRPC.TL_forumTopic(); forum.id=42; t.controller.topic=forum;
       var key=new MessagesStorage.TopicKey(-100,42); var dest=t.resolveForwardDestination(key);
       check(dest != null && dest.topicStart.root.id==42 && dest.topicStart.root.peer_id.id == -100 && dest.topicStart.isTopicMainMessage);
       t.sendForwardComment("hello",dest,true,123,60,7);
       check(t.sender.sent.peer==-100 && t.sender.sent.reply==dest.topicStart && t.sender.sent.top==dest.topicStart && t.sender.sent.repeat==60 && t.sender.sent.payStars==7);
       forum.topicStartMessage=new TLRPC.Message(); forum.topicStartMessage.id=42; forum.topicStartMessage.peer_id=new TLRPC.Peer(-200);
       check(t.resolveForwardDestination(key)==null);
       forum.topicStartMessage=null; forum.closed=true; check(t.resolveForwardDestination(key)==null); forum.closed=false;
       forum.id=1; check(t.resolveForwardDestination(new MessagesStorage.TopicKey(-100,1)).topicStart.root.id==1);
       t.controller.chat.forum=false; t.controller.user.bot=true; forum.id=42; check(t.resolveForwardDestination(new MessagesStorage.TopicKey(50,42)).topicStart.root.peer_id.id==50);
       forum.topicStartMessage=new TLRPC.Message(); forum.topicStartMessage.id=42; forum.topicStartMessage.peer_id=new TLRPC.Peer(99); forum.topicStartMessage.from_id=new TLRPC.Peer(50);
       check(t.resolveForwardDestination(new MessagesStorage.TopicKey(50,42)) != null); forum.topicStartMessage=null;
       t.controller.chat.mono=true;t.controller.chat.manage=true; forum.from_id=new TLRPC.Peer(0x100000001L);
       check(t.resolveForwardDestination(new MessagesStorage.TopicKey(-100,1))==null); // hash/peer mismatch
       var mono=t.resolveForwardDestination(new MessagesStorage.TopicKey(-100,0x100000001L));check(mono.monoForumPeer==0x100000001L && mono.topicStart==null);
       check(t.resolveForwardDestination(new MessagesStorage.TopicKey(-100,0))==null);
       t.controller.chat.mono=false; check(t.resolveForwardDestination(new MessagesStorage.TopicKey(-100,0)).topicStart==null);
    }
}''')


def test_entry_point_blocks_unsafe_relay_and_preserves_preview_targets():
    chat = CHAT.read_text()
    delegate = java_block(chat, 'public boolean didSelectDialogs(')
    assert delegate.index('fragment.getCurrentAccount() != currentAccount') < delegate.index('ensurePaidMessagesMultiConfirmationTopicKeys')
    assert delegate.index('isForwardSession(sourceAccount, sourceSession)') < delegate.index('ensurePaidMessagesMultiConfirmationTopicKeys')
    callback = delegate[delegate.index('ensurePaidMessagesMultiConfirmationTopicKeys'):]
    assert callback.index('isForwardSession(sourceAccount, sourceSession)') < callback.index('sendForwardComment(')
    assert callback.index('resolveForwardDestination(target)') < callback.index('sendForwardComment(')
    assert 'target.topicStart, -1, pay, target.monoForumPeer, null' in callback
    assert 'hideAuthor, hideCaption, notify, scheduleDate, scheduleRepeatPeriod' in callback
    assert 'fmessages.addAll(forwardPickerMessages)' in delegate
    assert 'CrossAccountForwardHelper.forward' not in chat
    dialogs = CHAT.with_name('DialogsActivity.java').read_text()
    selector = java_block(dialogs, 'private boolean openAccountSelector(')
    assert 'OECrossAccountForwardUnavailable' in selector
    assert 'args.putInt("forwardTargetAccount"' not in selector
    relay = Path('TMessagesProj/src/main/kotlin/app/exteraless/chats/CrossAccountForwardHelper.kt').read_text()
    assert all(x not in relay for x in ('sendRequest(', 'sendMessage(', 'deleteMessages(', 'matchRelayed(', 'getHistory'))
    preview = PREVIEW.read_text()
    assert 'willSeeSenders = false;' in java_block(preview, 'public void updateForward(')
    assert 'TLObject.deepCopy(messageObject.messageOwner.fwd_from' in preview
    picker = java_block(chat, 'protected void selectAnotherChat(boolean forward)')
    assert 'getSelectedMessages(previewSelection)' in picker and 'selectedMessagesIds[0].put' not in picker
