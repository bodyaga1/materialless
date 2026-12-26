"""Preserve search between peer selections without changing call or admin flows."""

import subprocess
from pathlib import Path

from java_source import java_block

SOURCE = Path("TMessagesProj/src/main/java/org/telegram/ui/GroupCreateActivity.java")


def selection_listener(source):
    begin = source.index("listView.setOnItemClickListener((view, position) -> {")
    end = source.index("listView.setOnScrollListener(", begin)
    return source[begin:end]


def test_search_retention_is_only_after_normal_selection():
    source = SOURCE.read_text()
    click = selection_listener(source)
    finish = click.rindex("updateHint();")
    assert click.index("spansContainer.removeSpan(selectedSpan)") < finish
    assert click.index("spansContainer.addSpan(span)") < finish
    assert click.index("CallLogActivity.createCallLink") < click.index("else if (view instanceof GroupCreateUserCell)")
    bot_admin = click[click.index("if (channelId != 0)"):click.index("getMessagesController().putUser(user")]
    assert "delegate2.needAddBot(user)" in bot_admin
    assert "searchField.editText.setText(null)" in bot_admin
    assert "return;" in bot_admin
    refresh = java_block(source, "private void checkVisibleRows()")
    assert "listView.getChildCount()" in refresh
    assert "cell.setChecked(selectedContacts.indexOfKey(id) >= 0, true);" in refresh


def test_peer_selection_runtime_keeps_query_and_updates_filtered_checks(tmp_path):
    click = selection_listener(SOURCE.read_text())
    block = click[click.rindex("                updateHint();"):click.rindex("            }\n        });")]
    java = """
class PeerSearchTest {
    static class EditText {
        String text = "";
        boolean keyboard;
        int clears;
        int length() { return text.length(); }
        void setText(String value) { text = value == null ? "" : value; clears++; }
    }
    static class SearchField { final EditText editText = new EditText(); }
    static class AndroidUtilities {
        static void showKeyboard(EditText editText) { editText.keyboard = true; }
    }

    boolean searching, searchWas, isCall, selected;
    final SearchField searchField = new SearchField();
    int hints, visibleChecks;
    boolean firstVisibleChecked, duplicateVisibleChecked;
    void updateHint() { hints++; }
    void checkVisibleRows() {
        visibleChecks++;
        firstVisibleChecked = duplicateVisibleChecked = selected;
    }

    void selectOrDeselect() {
        selected = !selected;
        ACTUAL_SELECTION_TAIL
    }

    static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
    public static void main(String[] args) {
        PeerSearchTest ordinary = new PeerSearchTest();
        ordinary.searching = ordinary.searchWas = true;
        ordinary.searchField.editText.text = "mi";
        ordinary.selectOrDeselect();
        check(ordinary.searchField.editText.text.equals("mi") &&
              ordinary.searchField.editText.clears == 0, "selection lost query");
        check(ordinary.searchField.editText.keyboard, "selection failed to keep keyboard");
        check(ordinary.firstVisibleChecked && ordinary.duplicateVisibleChecked, "filtered selection checks stale");
        ordinary.selectOrDeselect();
        check(!ordinary.firstVisibleChecked && !ordinary.duplicateVisibleChecked, "filtered deselection checks stale");
        check(ordinary.searchField.editText.text.equals("mi") && ordinary.hints == 2, "repeat selection lost query/hint");
        ordinary.searchField.editText.keyboard = false;
        ordinary.selectOrDeselect();
        check(ordinary.searchField.editText.keyboard, "selecting after scrolling failed to restore IME");

        PeerSearchTest unfiltered = new PeerSearchTest();
        unfiltered.selectOrDeselect();
        check(unfiltered.visibleChecks == 1 && unfiltered.firstVisibleChecked &&
              !unfiltered.searchField.editText.keyboard, "ordinary unfiltered selection changed");

        PeerSearchTest call = new PeerSearchTest();
        call.isCall = call.searching = call.searchWas = true;
        call.searchField.editText.text = "mi";
        call.selectOrDeselect();
        check(call.searchField.editText.text.isEmpty() && call.searchField.editText.clears == 1
              && call.searchField.editText.keyboard && call.visibleChecks == 0, "call path changed");
        call.searching = call.searchWas = false;
        call.selectOrDeselect();
        check(call.visibleChecks == 1 && call.hints == 2, "unfiltered call checks changed");
    }
}
""".replace("ACTUAL_SELECTION_TAIL", block)
    path = tmp_path / "PeerSearchTest.java"
    path.write_text(java)
    subprocess.run(["javac", str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "PeerSearchTest"], check=True)
