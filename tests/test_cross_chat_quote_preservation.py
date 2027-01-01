"""Compile the real cross-chat draft-preservation logic with lightweight UI doubles."""

import subprocess
from pathlib import Path

from java_source import java_block

CHAT = Path("TMessagesProj/src/main/java/org/telegram/ui/ChatActivity.java")
DIALOGS = CHAT.with_name("DialogsActivity.java")


def test_only_successful_same_account_navigation_invokes_quote_transfer():
    chat = CHAT.read_text()
    picker = java_block(chat, "protected void selectAnotherChat(boolean forward)")
    save = java_block(chat, "public void saveDraft()")
    select = java_block(chat, "public boolean didSelectDialogs(")
    assert 'args.putBoolean("quote", !forward);' in picker
    assert "fragment.setCurrentAccount(currentAccount);" in picker
    assert "presentFragment(fragment);" in picker
    # Canceling a picker or hiding the destination reply must not arm a source-draft wipe.
    assert "ignoreDraft" not in chat
    assert "onHideFieldPanelRunnable" not in chat
    assert "new CharSequence[]{draftMessage}" in save
    assert "replyMessage.messageOwner" in save
    assert select.index("fragment.getCurrentAccount() != currentAccount") < select.index("dids.size() != 1") < select.index("new ChatActivity(args)")
    assert select.index("crossChatQuoteNeedsTopic(target)") < select.index("hasStoredCrossChatQuoteDraft(target)") < select.index("new ChatActivity(args)")
    unscoped = select[select.index("crossChatQuoteNeedsTopic(target)"):select.index("hasStoredCrossChatQuoteDraft(target)")]
    assert "return false;" in unscoped
    conflict = select[select.index("hasStoredCrossChatQuoteDraft(target)"):select.index("for (int j = 0;")]
    assert "return false;" in conflict
    assert "topicsFragment != null ? topicsFragment : fragment" in conflict
    apply_topic = select.index("ForumUtilities.applyTopic")
    target_gate = select.index("fragment.isQuote && !crossChatQuoteTargetMatchesBeforePresent(chatActivity, topicKey)")
    assert select.index("chatActivity.setCurrentAccount(currentAccount)") < apply_topic
    assert apply_topic < target_gate < select.index("fragment.removeSelfFromStack()", apply_topic)
    assert "return false;" in select[target_gate:select.index("fragment.removeSelfFromStack()", apply_topic)]
    assert target_gate < select.index("if (presentFragment(chatActivity, true))") < select.index("copyCrossChatQuoteTo(chatActivity, topicKey)")
    dialogs = DIALOGS.read_text()
    assert "dialogsFragment.setCurrentAccount(currentAccount);" in dialogs
    assert "topicsFragment.setCurrentAccount(currentAccount);" in dialogs


def test_quote_draft_preservation_runtime(tmp_path):
    source = CHAT.read_text()
    methods = "\n".join(java_block(source, method) for method in (
        "private boolean hasDraftForCrossChatQuote()",
        "private static boolean hasCrossChatQuoteDraftContent(",
        "private boolean hasStoredCrossChatQuoteDraft(",
        "private boolean crossChatQuoteNeedsTopic(",
        "private boolean crossChatQuoteTargetMatchesBeforePresent(",
        "private void copyCrossChatQuoteTo(",
    ))
    java = """
import java.util.ArrayList;
import java.util.List;

class ChatActivity {
    static class R {
        static class raw { static final int info = 1; }
        static class string { static final int OECrossChatQuoteDraftKept = 2; }
    }
    static String getString(int resource) { return ""; }
    static class BulletinFactory {
        final ChatActivity owner;
        BulletinFactory(ChatActivity owner) { this.owner = owner; }
        static BulletinFactory of(ChatActivity owner) { return new BulletinFactory(owner); }
        BulletinFactory createSimpleBulletin(int resource, String text) { return this; }
        void show() { owner.warned = true; }
    }
    static class TextUtils {
        static boolean isEmpty(CharSequence text) { return text == null || text.length() == 0; }
    }
    record Pair<X,Y>(X first, Y second) {}
    static class TLRPC {
        static class DraftMessage {
            String message;
            Object rich_message, media, suggested_post, ai_style;
            long effect;
            Reply reply_to;
        }
        static class Reply { int reply_to_msg_id = 1; }
        static class Chat { boolean forum, monoForum; }
    }
    static class ChatObject {
        static boolean isForum(TLRPC.Chat chat) { return chat != null && chat.forum; }
        static boolean isMonoForum(TLRPC.Chat chat) { return chat != null && chat.monoForum; }
    }
    static class MessagesController {
        TLRPC.Chat chat;
        boolean botForum, monoManage;
        TLRPC.Chat getChat(long id) { return chat; }
        boolean isForum(long id) { return id > 0 ? botForum : chat != null && chat.forum; }
        boolean isMonoForumWithManageRights(long id) { return id < 0 && monoManage; }
    }
    static class MessagesStorage {
        static class TopicKey {
            long dialogId = 12, topicId;
        }
    }
    static class Controller {
        TLRPC.DraftMessage stored;
        Pair<Long, TLRPC.DraftMessage> forum;
        Object voice;
        long checkedDraftDialog, checkedDraftThread, checkedVoiceTopic;
        TLRPC.DraftMessage getDraft(long dialog, long thread) {
            checkedDraftDialog = dialog; checkedDraftThread = thread; return stored;
        }
        Pair<Long, TLRPC.DraftMessage> getOneThreadDraft(long dialog) { return forum; }
        Object getDraftVoice(long dialog, long topic) { checkedVoiceTopic = topic; return voice; }
    }
    static class Composer {
        CharSequence text;
        boolean rich, audio;
        long effect;
        CharSequence getFieldText() { return text; }
        boolean isRichDraftActive() { return rich; }
        boolean hasAudioToSend() { return audio; }
        long getEffectId() { return effect; }
        void setFieldText(CharSequence text) { this.text = text; }
    }
    record MessageObject(int id, long dialog, boolean sponsored) {
        int getId() { return id; }
        long getDialogId() { return dialog; }
        boolean isSponsored() { return sponsored; }
        long getGroupId() { return 3; }
    }
    Composer chatActivityEnterView = new Composer();
    Controller media = new Controller();
    MessagesController messagesController = new MessagesController();
    boolean forumMode, warned;
    long dialog_id = 12, topic, thread, threadMessageId;
    int currentAccount;
    Object replyingQuoteGroup, messageSuggestionParams, editingMessageObject, replyingQuote;
    MessageObject threadMessageObject, replyingMessageObject, replyingTopMessage;
    boolean isForumInViewAsMessagesMode() { return forumMode; }
    int getCurrentAccount() { return currentAccount; }
    long getDialogId() { return dialog_id; }
    long getTopicId() { return topic; }
    long getDraftThreadId() { return thread; }
    Controller getMediaDataController() { return media; }
    MessagesController getMessagesController() { return messagesController; }
    Object getGroup(long id) { return id; }
    void showFieldPanelForReplyQuote(MessageObject what, Object quote) {
        replyingMessageObject = what; replyingQuote = quote;
    }

    METHODS

    static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
    public static void main(String[] args) {
        ChatActivity source = new ChatActivity();
        source.dialog_id = 3;
        source.replyingMessageObject = new MessageObject(91, 3, false);
        source.replyingQuote = new Object();
        source.chatActivityEnterView.text = new StringBuilder("source text");
        MessagesStorage.TopicKey key = new MessagesStorage.TopicKey();
        ChatActivity empty = new ChatActivity();
        empty.media.stored = new TLRPC.DraftMessage(); // empty marker is not a draft conflict
        source.copyCrossChatQuoteTo(empty, key);
        check(empty.chatActivityEnterView.text == source.chatActivityEnterView.text, "source spans were flattened");
        check(empty.replyingMessageObject == source.replyingMessageObject, "empty destination lost the reply");
        check(empty.replyingQuote == source.replyingQuote, "empty destination lost selected quote");
        check(!empty.warned, "empty destination showed a conflict");

        for (String kind : List.of("text", "rich-preview", "voice-preview", "stored-text",
                "stored-rich", "stored-reply", "stored-media", "stored-suggestion", "stored-voice",
                "stored-effect", "stored-ai", "forum-reply", "compose-reply")) {
            ChatActivity destination = new ChatActivity();
            destination.topic = destination.thread = key.topicId = 35;
            destination.media.stored = new TLRPC.DraftMessage();
            switch (kind) {
                case "text" -> destination.chatActivityEnterView.text = "destination text";
                case "rich-preview" -> destination.chatActivityEnterView.rich = true;
                case "voice-preview" -> destination.chatActivityEnterView.audio = true;
                case "stored-text" -> destination.media.stored.message = "stored text";
                case "stored-rich" -> destination.media.stored.rich_message = new Object();
                case "stored-reply" -> destination.media.stored.reply_to = new TLRPC.Reply();
                case "stored-media" -> destination.media.stored.media = new Object();
                case "stored-suggestion" -> destination.media.stored.suggested_post = new Object();
                case "stored-voice" -> destination.media.voice = new Object();
                case "stored-effect" -> destination.media.stored.effect = 7;
                case "stored-ai" -> destination.media.stored.ai_style = new Object();
                case "forum-reply" -> {
                    destination.forumMode = true;
                    destination.media.forum = new Pair<>(35L, destination.media.stored);
                    destination.media.stored.reply_to = new TLRPC.Reply();
                }
                case "compose-reply" -> destination.replyingMessageObject = new MessageObject(8, 12, false);
            }
            CharSequence oldText = destination.chatActivityEnterView.text;
            MessageObject oldReply = destination.replyingMessageObject;
            source.copyCrossChatQuoteTo(destination, key);
            check(destination.warned, "no conflict notice: " + kind);
            check(destination.chatActivityEnterView.text == oldText, "destination text overwritten: " + kind);
            check(destination.replyingMessageObject == oldReply, "destination reply overwritten: " + kind);
            check(source.chatActivityEnterView.text.toString().equals("source text"), "source draft wiped: " + kind);
            if ("stored-reply".equals(kind)) {
                check(destination.media.checkedDraftDialog == 12 && destination.media.checkedDraftThread == 35 &&
                      destination.media.checkedVoiceTopic == 35, "destination draft checked under wrong key");
            }
        }

        // Storage, not the composer, controls the gate *before* navigation. A missing reply
        // message object cannot cause the original persisted draft to be replaced with null.
        ChatActivity preflight = new ChatActivity();
        preflight.media.stored = new TLRPC.DraftMessage();
        check(!preflight.hasStoredCrossChatQuoteDraft(key), "empty storage blocked a quote");
        key.topicId = 99;
        preflight.media.stored.reply_to = new TLRPC.Reply();
        check(preflight.hasStoredCrossChatQuoteDraft(key), "unresolved stored reply was allowed to open");
        check(preflight.media.checkedDraftDialog == key.dialogId &&
              preflight.media.checkedDraftThread == 99 &&
              preflight.media.checkedVoiceTopic == 99, "stored draft checked at wrong destination");
        preflight.media.stored = null;
        preflight.media.voice = new Object();
        check(preflight.hasStoredCrossChatQuoteDraft(key), "stored voice allowed to open");
        preflight.media.voice = null;
        key.dialogId = -12;
        key.topicId = 0;
        preflight.messagesController.chat = new TLRPC.Chat();
        preflight.messagesController.chat.forum = true;
        TLRPC.DraftMessage threadDraft = new TLRPC.DraftMessage();
        threadDraft.reply_to = new TLRPC.Reply();
        preflight.media.forum = new Pair<>(100L, threadDraft);
        check(preflight.hasStoredCrossChatQuoteDraft(key), "view-as-messages ignored an unresolved thread reply");
        key.topicId = 101;
        check(!preflight.hasStoredCrossChatQuoteDraft(key), "unselected forum topic suppressed a quote");
        key.dialogId = 12;

        // Guard actual binding before the target activity can start/pause. A silently
        // unresolved selected topic must never permit a different scope to open.
        ChatActivity unopened = new ChatActivity();
        key.topicId = 100;
        check(!source.crossChatQuoteTargetMatchesBeforePresent(unopened, key), "missing topic became unscoped chat");
        unopened.threadMessageId = 101;
        check(!source.crossChatQuoteTargetMatchesBeforePresent(unopened, key), "wrong bound topic passed");
        unopened.threadMessageId = 100;
        // Actual mono-forum thread is bound before getTopicId reflects chatMode.
        check(unopened.getTopicId() == 0 && source.crossChatQuoteTargetMatchesBeforePresent(unopened, key),
              "valid bound mono-forum topic was rejected before onFragmentCreate");
        unopened.currentAccount = 1;
        check(!source.crossChatQuoteTargetMatchesBeforePresent(unopened, key), "different destination account passed preflight");
        unopened.topic = 100;
        source.copyCrossChatQuoteTo(unopened, key);
        check(unopened.replyingMessageObject == null, "copy crossed into a different account");

        // A forum selected without an explicit topic may derive the wrong storage key from
        // the quoted source message; block that path before any destination lifecycle starts.
        key.topicId = 0;
        key.dialogId = -12;
        preflight.messagesController.chat.forum = true;
        check(preflight.crossChatQuoteNeedsTopic(key), "unscoped forum allowed");
        key.topicId = 1;
        check(!preflight.crossChatQuoteNeedsTopic(key), "explicit general topic rejected");
        key.topicId = 0;
        preflight.messagesController.chat.forum = false;
        preflight.messagesController.chat.monoForum = true;
        preflight.messagesController.monoManage = true;
        check(preflight.crossChatQuoteNeedsTopic(key), "unscoped managing mono-forum allowed");
        preflight.messagesController.monoManage = false;
        check(!preflight.crossChatQuoteNeedsTopic(key), "subscriber suggestions wrongly require topic");
        key.dialogId = 12;
        preflight.messagesController.botForum = true;
        check(preflight.crossChatQuoteNeedsTopic(key), "unscoped bot forum allowed");
        preflight.messagesController.botForum = false;
        check(!preflight.crossChatQuoteNeedsTopic(key), "ordinary user chat requires topic");
        key.topicId = 101;

        ChatActivity mismatch = new ChatActivity();
        source.copyCrossChatQuoteTo(mismatch, key);
        check(mismatch.replyingMessageObject == null, "quote applied to unresolved topic");
        key.topicId = 0;
        mismatch.dialog_id = 13;
        source.copyCrossChatQuoteTo(mismatch, key);
        check(mismatch.replyingMessageObject == null, "quote applied to wrong chat");
        for (String kind : List.of("rich-source", "voice-source", "editing-source", "reply-only-source")) {
            ChatActivity original = new ChatActivity();
            original.replyingMessageObject = source.replyingMessageObject;
            original.chatActivityEnterView.text = "source text";
            switch (kind) {
                case "rich-source" -> original.chatActivityEnterView.rich = true;
                case "voice-source" -> original.chatActivityEnterView.audio = true;
                case "editing-source" -> original.editingMessageObject = new Object();
                case "reply-only-source" -> original.chatActivityEnterView.text = null;
            }
            ChatActivity target = new ChatActivity();
            original.copyCrossChatQuoteTo(target, key);
            check(target.chatActivityEnterView.text == null, "non-text draft copied as text: " + kind);
            check(target.replyingMessageObject == source.replyingMessageObject, "reply lost: " + kind);
        }

    }
}
""".replace("METHODS", methods)
    path = tmp_path / "ChatActivity.java"
    path.write_text(java)
    subprocess.run(["javac", str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "ChatActivity"], check=True)
