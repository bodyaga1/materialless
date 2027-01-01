"""Exercise the actual keypad handlers and phone formatter against mutable focus."""
import shutil
import subprocess
from pathlib import Path

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
UI = ROOT / "TMessagesProj/src/main/java/org/telegram/ui"

HARNESS = r'''
public class LoginPhoneKeypadTest {
    interface ViewParent { ViewParent getParent(); }
    static class View implements ViewParent {
        ViewParent parent;
        View focus;
        boolean shown = true, enabled = true, focusable = true;
        public ViewParent getParent() { return parent; }
        View findFocus() { return focus; }
        boolean isShown() { return shown; }
        boolean isEnabled() { return enabled; }
        void setFocusable(boolean b) { focusable = b; }
    }
    static class KeyEvent {
        final int action;
        static final int ACTION_DOWN = 0, ACTION_UP = 1, KEYCODE_DEL = 67;
        KeyEvent(int action, int code) { this.action = action; }
    }
    static class EditText extends View {
        int start, end, downs, ups;
        Editable number = new Editable(this);
        EditText(String value) { number.value.replace(0, 0, value); start = end = value.length(); }
        int length() { return number.length(); }
        Editable getText() { return number; }
        int getSelectionStart() { return start; }
        int getSelectionEnd() { return end; }
        void setText(CharSequence text) { number.replace(0, number.length(), text.toString()); }
        void setSelection(int value) { start = end = value; }
        boolean dispatchKeyEvent(KeyEvent event) {
            if (event.action == KeyEvent.ACTION_DOWN) downs++; else ups++;
            return true;
        }
        boolean onKeyDown(int keyCode, KeyEvent event) { return false; }
        void beforeEdit(String value, int from, int count, int after) {}
        void afterEdit(Editable text) {}
    }
    static class Editable implements CharSequence {
        final EditText owner;
        final StringBuilder value = new StringBuilder();
        Editable(EditText owner) { this.owner = owner; }
        public String toString() { return value.toString(); }
        public int length() { return value.length(); }
        public char charAt(int where) { return value.charAt(where); }
        public CharSequence subSequence(int from, int to) { return value.subSequence(from, to); }
        Editable replace(int from, int to, CharSequence inserted) {
            String str = inserted.toString();
            owner.beforeEdit(toString(), from, to - from, str.length());
            value.replace(from, to, str);
            owner.start = movedCursor(owner.start, from, to, str.length());
            owner.end = movedCursor(owner.end, from, to, str.length());
            owner.afterEdit(this);
            return this;
        }
        private int movedCursor(int cursor, int from, int to, int count) {
            if (cursor < from) return cursor;
            if (cursor <= to) return from + count;
            return cursor + count - (to - from);
        }
    }
    static class EditTextBoldCursor extends EditText {
        boolean suppressed;
        Runnable whenSuppressed;
        EditTextBoldCursor(String value) { super(value); }
        void setTextWatchersSuppressed(boolean value, boolean notify) {
            suppressed = value;
            if (value && whenSuppressed != null) whenSuppressed.run();
        }
    }
    static class AnimatedPhoneNumberEditText extends EditTextBoldCursor {
        final AnimatedPhoneNumberEditText phoneField = this;
        final boolean formatted;
        Runnable emptyBack;
        private int characterAction = -1;
        private int actionPosition;
        private boolean ignoreOnPhoneChange;
        AnimatedPhoneNumberEditText(String value, boolean formatted) { super(value); this.formatted = formatted; }
        String getHintText() { return formatted ? "000 000 0000" : null; }
        boolean onKeyDown(int code, KeyEvent event) {
            if (length() == 0 && emptyBack != null) { emptyBack.run(); return true; }
            return false;
        }
        void beforeEdit(String value, int from, int count, int after) {
            if (!suppressed) beforeTextChanged(value, from, count, after);
        }
        void afterEdit(Editable text) { if (!suppressed) afterTextChanged(text); }
        void onTextChange() {}
        void invalidateCountryHint() {}
        // FORMATTER
    }
    static class NekoConfig {
        static final NekoConfig disableVibration = new NekoConfig();
        boolean Bool() { return true; }
    }
    static class HapticFeedbackConstants { static final int KEYBOARD_TAP = 1, FLAG_IGNORE_GLOBAL_SETTING = 2; }
    static class SoundEffectConstants { static final int CLICK = 1; }
    boolean performHapticFeedback(int type, int flags) { return true; }
    void playSoundEffect(int type) {}
    void postDelayed(Runnable runnable, int delay) {}
    boolean runningLongClick, dispatchBackWhenEmpty;
    View[] views = { new View(), new View() };
    View viewToFindFocus;
    EditText editText;
    // KEYBOARD
    void click(String num) {
        // CLICK
    }
    void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    void number(EditText target, String expected) {
        check(expected.equals(target.getText().toString()), "expected " + expected + ", got " + target.getText());
    }
    void run() {
        View oldPage = new View(), phonePage = new View(), container = new View();
        container.parent = phonePage;
        EditTextBoldCursor oldCode = new EditTextBoldCursor("3");
        oldCode.parent = oldPage;
        AnimatedPhoneNumberEditText phone = new AnimatedPhoneNumberEditText("938", true);
        phone.parent = container;
        phonePage.focus = phone;
        setEditText(oldCode);
        setDispatchBackWhenEmpty(true);
        setViewToFindFocus(phonePage);
        check(!views[0].focusable, "key stole edit focus");
        click("4"); // stale live previous-page field must not get input
        number(phone, "938 4");
        number(oldCode, "3");
        check(phone.getSelectionStart() == 5, "cursor did not follow formatted insertion");
        onBackButton.run();
        number(phone, "938");
        phone.setSelection(1);
        click("5");
        number(phone, "953 8");
        check(phone.getSelectionStart() == 2, "mid-string insertion lost cursor");
        phone.setSelection(4); // delete across format separator
        onBackButton.run();
        number(phone, "958");
        check(phone.getSelectionStart() == 2, "separator deletion lost cursor");
        phone.start = 2; phone.end = 0; // reversed selection must replace selected digits
        click("7");
        number(phone, "78");
        phone.start = 0; phone.end = phone.length();
        onBackButton.run();
        number(phone, "");
        AnimatedPhoneNumberEditText country = new AnimatedPhoneNumberEditText("7", false);
        country.parent = container;
        setDispatchBackWhenEmpty(true);
        phone.emptyBack = () -> {
            phonePage.focus = country;
            setEditText(country);
            editPhoneNumber(country, "");
        };
        onBackButton.run();
        number(country, "");
        click("7");
        number(country, "7");
        // No focus during a transition: an exiting field, even when still drawn,
        // must not receive edits from a newly shown step.
        phonePage.focus = null;
        setEditText(oldCode);
        click("1");
        number(oldCode, "3");
        check(editText == null, "old field retained after transition");
        // Native code/PIN field gets the original paired delete events, and the
        // cursor-advance binding cannot leave a previous field's watchers muted.
        setViewToFindFocus(oldPage);
        oldPage.focus = oldCode;
        setEditText(oldCode);
        onBackButton.run();
        check(oldCode.downs == 1 && oldCode.ups == 1, "OTP delete event pair lost");
        oldCode.whenSuppressed = () -> setEditText(country);
        click("2");
        number(oldCode, "32");
        check(!oldCode.suppressed && !country.suppressed, "watchers muted after focus shift");
    }
    public static void main(String[] args) { new LoginPhoneKeypadTest().run(); }
}
'''


def test_phone_keypad_edit_and_focus(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    keyboard = (UI / "Components/CustomPhoneKeyboardView.java").read_text()
    login = (UI / "LoginActivity.java").read_text()
    methods = "\n".join(java_block(keyboard, signature) for signature in (
        "public void setViewToFindFocus(View viewToFindFocus)",
        "public void setEditText(EditText editText)",
        "public void setDispatchBackWhenEmpty(boolean dispatchBackWhenEmpty)",
        "public void checkFindEditText()",
        "private static void editPhoneNumber(EditText target, String digit)",
    ))
    delete = keyboard[keyboard.index("private final Runnable onBackButton ="):keyboard.index("private boolean postedLongClick;")]
    click = keyboard[keyboard.index("views[i].setOnClickListener(v -> {"):].split("});", 1)[0].split("-> {", 1)[1]
    formatter = "\n".join(java_block(login, signature, "phoneField.addTextChangedListener(new TextWatcher()") for signature in (
        "public void beforeTextChanged(CharSequence s, int start, int count, int after)",
        "public void afterTextChanged(Editable s)",
    ))
    src = tmp_path / "LoginPhoneKeypadTest.java"
    src.write_text(HARNESS.replace("// KEYBOARD", methods + "\n" + delete).replace("// CLICK", click).replace("// FORMATTER", formatter))
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), str(src)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "LoginPhoneKeypadTest"], check=True)
