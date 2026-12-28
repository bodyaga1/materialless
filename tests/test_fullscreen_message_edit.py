from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
ENTER = ROOT / "org/telegram/ui/Components/ChatActivityEnterView.java"
EDITOR = ROOT / "org/telegram/ui/iv/RichEditor.java"
CHAT = ROOT / "org/telegram/ui/ChatActivity.java"


def test_fullscreen_edit_admission_against_real_java(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    method = java_block(ENTER.read_text(), "private boolean canExpandMessageEdit()")
    path = tmp_path / "EditAdmission.java"
    path.write_text("""
class EditAdmission {
    static class MessageObject {
        int currentAccount=1, id=100;
        long dialog=42;
        boolean sent=true, editing=false, deleted=false, resend=false, editable=true;
        int getId(){return id;} long getDialogId(){return dialog;}
        boolean isSent(){return sent;} boolean isEditing(){return editing;} boolean isAyuDeleted(){return deleted;}
        boolean needResendWhenEdit(){return resend;} boolean canEditMessage(Object chat){return editable;}
    }
    static class Chat {
        boolean isFinished=false, secret=false;
        boolean isSecretChat(){return secret;} Object getCurrentChat(){return null;}
    }
    MessageObject editingMessageObject=new MessageObject();
    Chat parentFragment=new Chat();
    int currentAccount=1; long dialog_id=42; Object setTextFieldRunnable=null;
    boolean destroyed=false, business=false;
    boolean isEditingBusinessLink(){return business;}
    """ + method + """
    static void yes(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args) {
        EditAdmission x;
        x=new EditAdmission(); yes(x.canExpandMessageEdit());
        x=new EditAdmission(); x.destroyed=true; yes(!x.canExpandMessageEdit());
        x=new EditAdmission(); x.parentFragment.secret=true; yes(!x.canExpandMessageEdit());
        x=new EditAdmission(); x.parentFragment.isFinished=true; yes(!x.canExpandMessageEdit());
        x=new EditAdmission(); x.editingMessageObject=null; yes(!x.canExpandMessageEdit());
        x=new EditAdmission(); x.editingMessageObject.currentAccount=2; yes(!x.canExpandMessageEdit());
        x=new EditAdmission(); x.editingMessageObject.dialog=43; yes(!x.canExpandMessageEdit());
        x=new EditAdmission(); x.editingMessageObject.id=-1; yes(!x.canExpandMessageEdit());
        x=new EditAdmission(); x.editingMessageObject.editing=true; yes(!x.canExpandMessageEdit());
        x=new EditAdmission(); x.editingMessageObject.deleted=true; yes(!x.canExpandMessageEdit());
        x=new EditAdmission(); x.editingMessageObject.resend=true; yes(!x.canExpandMessageEdit());
        x=new EditAdmission(); x.editingMessageObject.editable=false; yes(!x.canExpandMessageEdit());
        x=new EditAdmission(); x.setTextFieldRunnable=new Object(); yes(!x.canExpandMessageEdit());
    }
}
""")
    subprocess.run([javac, "-d", str(tmp_path), str(path)], check=True)
    subprocess.run([java, "-cp", str(tmp_path), "EditAdmission"], check=True)


def test_editor_routes_apply_to_exact_existing_session_not_new_message():
    enter = ENTER.read_text()
    editor = EDITOR.read_text()
    entry = java_block(enter, "public void openRichEditor()")
    assert entry.index("if (editingMessageObject != null)") < entry.index("if (richDraftMessage != null)")
    assert "presentFullscreenMessageEdit(editor)" in entry
    apply = java_block(enter, "private void presentFullscreenMessageEdit(")
    for check in ("editor.setCurrentAccount(account)", "editor.setEditingSimple(target", "parentFragment != origin",
                  "currentAccount != account", "dialog_id != dialog", "getDraftThreadId() != topic",
                  "fullscreenEditGeneration != generation", "editingMessageObject != target",
                  "origin.editingMessageObject != target", "getChatActivityEnterView() != this",
                  "!canExpandMessageEdit()", "setFieldText(text)", "if (simple != null)",
                  "Character.codePointCount(simple, 0, simple.length()) > currentLimit",
                  "return editingMessageObject == null", "origin.cancelEditingMessage()",
                  "origin.prepareFullscreenEditPreview(messageEditText.getText(), text)",
                  "messageWebPageSearch = false;", "messageWebPageSearch = search;"):
        assert check in apply
    assert apply.count("doneEditingMessage();") == 1
    assert apply.index("!canExpandMessageEdit() || messageEditText == null) return false;") < apply.index("doneEditingMessage();")
    assert "editor.animateFrom(origin)" not in apply
    for forbidden in ("sendMessage(", "clearRichDraft(", "saveDraft(", "setEditingMessageObject(null"):
        assert forbidden not in apply
    send = java_block(editor, "private void sendMessage(boolean notify")
    assert send.index("if (simpleEditCallback != null)") < send.index("sendConvertedRichAsSimple")
    assert send.index("if (editingMessageObject != null)") < send.index("sendConvertedRichAsSimple")
    assert "if (sent || isFinishing()) return;" in send
    assert "simpleEditCallback.run(simpleEditChanged() ? listView.toSimpleMessage() : null)" in send
    assert "initialText == null || listView.canUndo()" in java_block(editor, "private boolean simpleEditChanged()")
    assert "if (editingMessageObject != null) return false;" in java_block(editor, "private boolean persistDraft()")
    assert "presentFullscreenMessageEdit(editor)" in java_block(enter, "public void openRichEditorWithHtml(")
    style = (ROOT / "org/telegram/ui/iv/RichTextStyle.java").read_text()
    assert "new TL_iv.textMentionName()" in style and "new URLSpanUserMention(Long.toString(mention.user_id)" in style
    plate = (ROOT / "app/exteraless/appearance/InputPlate.java").read_text()
    assert "view.isEditingMessage()" in java_block(plate, "private static void placeTopButton(")
    assert "placeTopButton(view, st, st.rich" in java_block(plate, "private static void placeNoAttach(")


def test_edit_header_x_cancels_edit_but_preview_options_can_remove_link():
    chat = CHAT.read_text()
    click = java_block(chat, "replyCloseImageView.setOnClickListener(v ->")
    assert click.index("if (editingMessageObject != null)") < click.index("fieldPanelShown == 4")
    assert "cancelEditingMessage();\n                return;" in click
    cancel = java_block(chat, "public void cancelEditingMessage()")
    assert "clearLinkPreviewState()" in cancel
    assert "showFieldPanel(false, null, null, null, null, true, 0, null, true, 0, true)" in cancel
    assert "editResetMediaManual()" not in cancel
    preview = (ROOT / "org/telegram/ui/Components/MessagePreviewView.java").read_text()
    assert "deleteLink.setOnClickListener(v -> removeLink())" in preview
    assert "openForwardingPreview(MessagePreviewView.TAB_LINK)" in chat
    preview_commit = java_block(chat, "public void prepareFullscreenEditPreview(")
    assert "if (wasPresent && !staysPresent)" in preview_commit
    assert "messagePreviewParams.updateLink(currentAccount, null, newText" in preview_commit
    assert "editingMessageObject.messageOwner" not in preview_commit


def test_measured_text_rechecks_expand_and_delayed_hide_is_state_guarded():
    enter = ENTER.read_text()
    measure = java_block(enter, "protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {\n                super.onMeasure(widthMeasureSpec, heightMeasureSpec);\n                final boolean longText")
    assert "getLineCount() > 2" in measure
    assert measure.index("showRichButton(longText);") > measure.index("showAiButton(longText);\n                }")
    show = java_block(enter, "private void showRichButton(boolean show_)")
    assert "shownRichButton == show && (!show || richButton.getVisibility() == View.VISIBLE)" in show
    assert "if (!shownRichButton)" in show
    cancel = java_block(EDITOR.read_text(), "private void cancelSimpleEdit()")
    assert "simpleEditCancelCallback.run()" in cancel
    assert "if (simpleEditChanged())" in cancel and "R.string.DiscardChanges" in cancel


def test_fullscreen_picker_uses_same_local_premium_policy_and_account():
    editor = EDITOR.read_text()
    enter = ENTER.read_text()
    picker = (ROOT / "org/telegram/ui/Components/EmojiView.java").read_text()
    create = java_block(editor, "private void createEmojiView()")
    policy = "emojiView.allowLocalPremiumEmojis(LinkedCustomEmoji.canSend(currentAccount));"
    assert policy in java_block(enter, "protected void createEmojiView()")
    assert create.count(policy) == 2  # both initial creation and reopening
    assert create.index(policy, create.index("emojiView = new EmojiView")) < create.index("emojiView.setDelegate(")
    assert "getResourceProvider(), false, false, currentAccount)" in create
    assert "setCurrentAccount(chatActivity.getCurrentAccount())" in java_block(editor, "public RichEditor setChatActivity(")
    assert "return currentAccount;" in java_block(picker, "protected int getEmojiAccount()")
    assert "currentAccount = account;" in picker
    custom = java_block(create, "public void onCustomEmojiSelected(")
    assert "new AnimatedEmojiSpan(document" in custom and "span.fromEmojiKeyboard = !isRecent" in custom
    assert "spannable.setSpan(span" in custom and "et.getText().insert(i, spannable)" in custom
    assert policy in java_block(editor, "public void didReceivedNotification(")
    # The local picker policy must not grant rich articles or actual Telegram Premium.
    assert "!MessagesController.getInstance(currentAccount).richEditorAllowed()" in java_block(editor, "private boolean isSendLocked()")
    send = (ROOT / "org/telegram/messenger/SendMessagesHelper.java").read_text()
    assert "LinkedCustomEmoji.replaceForSend(currentAccount, messageObject.getDialogId(), entities)" in send
    assert "LinkedCustomEmoji.replaceForSend(currentAccount, peer, richMessage)" in send
    assert "LinkedCustomEmoji.replaceForSend(currentAccount, sendMessageParams.peer, sendMessageParams.entities)" in send


def test_local_premium_picker_reopens_with_current_policy(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    policy = (ROOT / "app/exteraless/chats/LinkedCustomEmoji.java").read_text()
    picker = (ROOT / "org/telegram/ui/Components/EmojiView.java").read_text()
    path = tmp_path / "EditorEmojiPolicy.java"
    path.write_text("""
class EditorEmojiPolicy {
    static boolean local;
    static class NekoConfig {
        static class Flag { boolean Bool(){return local;} }
        static Flag localPremium = new Flag();
    }
    static class UserConfig {
        int account;
        static UserConfig getInstance(int a){UserConfig u=new UserConfig();u.account=a;return u;}
        boolean isPremium(){return account==1;}
    }
    """ + java_block(policy, "public static boolean canSend(") + """
    boolean localPremiumEmojis, allowEmojisForNonPremium;
    class Adapter { int refreshes; void notifyDataSetChanged(boolean update, boolean animated){if(!update)throw new AssertionError();refreshes++;} }
    Adapter emojiAdapter = new Adapter();
    boolean isAttachedToWindow(){return true;}
    """ + java_block(picker, "public void allowLocalPremiumEmojis(") + "\n" + java_block(picker, "public void allowEmojisForNonPremium(") + """
    static void yes(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args) {
        EditorEmojiPolicy v=new EditorEmojiPolicy();
        v.allowLocalPremiumEmojis(canSend(0));
        yes(!v.localPremiumEmojis && !v.allowEmojisForNonPremium && v.emojiAdapter.refreshes==0);
        local=true;
        v.allowLocalPremiumEmojis(canSend(0));
        yes(v.localPremiumEmojis && v.allowEmojisForNonPremium && v.emojiAdapter.refreshes==1);
        v.allowLocalPremiumEmojis(canSend(0));
        yes(v.emojiAdapter.refreshes==1);
        local=false;
        v.allowLocalPremiumEmojis(canSend(0));
        yes(!v.localPremiumEmojis && !v.allowEmojisForNonPremium && v.emojiAdapter.refreshes==2);
        local=true;
        v.allowLocalPremiumEmojis(canSend(1));
        yes(!v.localPremiumEmojis && !v.allowEmojisForNonPremium && UserConfig.getInstance(1).isPremium());
    }
}
""")
    subprocess.run([javac, "-d", str(tmp_path), str(path)], check=True)
    subprocess.run([java, "-cp", str(tmp_path), "EditorEmojiPolicy"], check=True)
