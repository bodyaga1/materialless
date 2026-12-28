from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
ENTER = ROOT / "org/telegram/ui/Components/ChatActivityEnterView.java"
EDITOR = ROOT / "org/telegram/ui/iv/RichEditor.java"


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
                  "getChatActivityEnterView() != this", "!canExpandMessageEdit()", "setFieldText(text)"):
        assert check in apply
    for forbidden in ("sendMessage(", "clearRichDraft(", "saveDraft(", "setEditingMessageObject(null"):
        assert forbidden not in apply
    send = java_block(editor, "private void sendMessage(boolean notify")
    assert send.index("if (simpleEditCallback != null)") < send.index("sendConvertedRichAsSimple")
    assert send.index("if (editingMessageObject != null)") < send.index("sendConvertedRichAsSimple")
    assert "simpleEditCallback.run(listView.toSimpleMessage())" in send
    assert "initialText == null || listView.canUndo()" in send
    assert "if (editingMessageObject != null) return false;" in java_block(editor, "private boolean persistDraft()")
    assert "presentFullscreenMessageEdit(editor)" in java_block(enter, "public void openRichEditorWithHtml(")
    style = (ROOT / "org/telegram/ui/iv/RichTextStyle.java").read_text()
    assert "new TL_iv.textMentionName()" in style and "new URLSpanUserMention(Long.toString(mention.user_id)" in style
    plate = (ROOT / "app/exteraless/appearance/InputPlate.java").read_text()
    assert "view.isEditingMessage()" in java_block(plate, "private static void placeTopButton(")
    assert "placeTopButton(view, st, st.rich" in java_block(plate, "private static void placeNoAttach(")
