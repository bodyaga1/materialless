"""Runs the production hashtag editor and suggestion logic on the JVM."""

import shutil
import subprocess
from pathlib import Path
from xml.etree import ElementTree

import pytest


ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"
JAVA = MAIN / "java"


@pytest.fixture(scope="module")
def compiled(tmp_path_factory):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    output = tmp_path_factory.mktemp("pinned_composer_hashtags")
    subprocess.run(
        [
            "javac", "-encoding", "UTF-8", "-d", str(output),
            str(JAVA / "app/exteraless/chats/PinnedComposerHashtags.java"),
            str(ROOT / "tests/pinned_hashtags/PinnedComposerHashtagsTest.java"),
        ],
        check=True,
    )
    return output


@pytest.mark.parametrize("scenario", ["editor", "suggestions", "owner"])
def test_pinned_composer_hashtags(compiled, scenario):
    subprocess.run(["java", "-cp", str(compiled), "PinnedComposerHashtagsTest", scenario], check=True)


def test_pins_are_discoverable_and_localized():
    activity = (JAVA / "app/exteraless/settings/OpenExteraChatsActivity.java").read_text(encoding="utf-8")
    assert 'addRow("pinnedHashtags", "OEChatsPinnedHashtags")' in activity
    assert "showPinnedHashtagsEditor();" in activity
    for resources in ["values", "values-ru-rRU"]:
        root = ElementTree.parse(MAIN / "res" / resources / "strings_oe_chats.xml")
        names = {node.attrib["name"] for node in root.findall("string")}
        assert {"OEChatsPinnedHashtags" + suffix for suffix in (
            "", "Info", "Instructions", "Example", "Invalid",
        )} <= names


def test_composer_recents_and_pins_share_the_chat_account():
    adapter = (JAVA / "org/telegram/ui/Adapters/MentionsAdapter.java").read_text(encoding="utf-8")
    container = (JAVA / "org/telegram/ui/Components/MentionsContainerView.java").read_text(encoding="utf-8")
    chat = (JAVA / "org/telegram/ui/ChatActivity.java").read_text(encoding="utf-8")
    assert "ChatActivity.this, themeDelegate, currentAccount)" in chat
    assert "resourcesProvider, isStories(), account);" in container
    assert "private final int currentAccount;" in adapter
    assert "currentAccount = account;" in adapter
    assert "searchAdapterHelper.currentAccount = currentAccount;" in adapter
    assert "getPinnedHashtags(currentAccount)" in adapter
    assert "parentFragment.getCurrentAccount() == currentAccount" in adapter
    assert "currentAccount = UserConfig.selectedAccount;" not in adapter
    assert "searchAdapterHelper.clearRecentHashtags();" in adapter


@pytest.mark.skipif(not shutil.which("java"), reason="Java required")
def test_hashtag_callbacks_retire_after_owner_change_destroy_or_reset(tmp_path):
    from java_source import java_block

    adapter = (JAVA / "org/telegram/ui/Adapters/MentionsAdapter.java").read_text(encoding="utf-8")
    assert "ownerUserId = UserConfig.getInstance(account).getClientUserId();" in adapter
    assert "PinnedComposerHashtags.preferenceKey(ownerUserId)" in adapter
    methods = "\n".join(java_block(adapter, signature) for signature in (
        "private boolean hasCurrentOwner()",
        "public void onSetHashtags(",
        "public void clear(boolean safe)",
        "public void clearRecentHashtags()",
        "public void addHashtagsFromMessage(",
    ))
    destroy = java_block(adapter, "public void onDestroy()").split("if (locationProvider", 1)[0] + "}"
    search = java_block(adapter, "public void searchUsernameOrHashtag(").split("final String text =", 1)[0]
    search = search.replace("{", "{\n        searchesEntered++;", 1) + "searchesRun++;\n}"
    code = """
import java.util.*;

class MentionOwnerTest {
    static class UserConfig {
        static UserConfig[] accounts = {new UserConfig(100), new UserConfig(200)};
        long owner;
        UserConfig(long owner) { this.owner = owner; }
        static UserConfig getInstance(int a) { return accounts[a]; }
        long getClientUserId() { return owner; }
    }
    static class MessageObject {}
    static class SearchAdapterHelper {
        static class HashtagObject {}
        int clears, writes, unloads;
        void unloadRecentHashtags() { unloads++; }
        void clearRecentHashtags() { clears++; }
        void addHashtagsFromMessage(CharSequence message) { writes++; }
    }
    static class Delegate { void needChangePanelVisibility(boolean visible) {} }
    final int currentAccount = 1;
    final long ownerUserId = UserConfig.getInstance(currentAccount).getClientUserId();
    boolean destroyed;
    String lastText = "#a", hintHashtag;
    int lastPosition, channelReqId, contextQueryReqid, contextUsernameReqid, lastReqId;
    int searchesEntered, searchesRun;
    boolean lastUsernameOnly, lastForSearch;
    ArrayList<MessageObject> messages = new ArrayList<>();
    Object foundContextBot, searchResultBotContextSwitch, searchResultBotWebViewSwitch;
    ArrayList<Object> stickers, searchResultBotContext, searchResultUsernames,
            searchResultHashtags = new ArrayList<>(), searchResultCommands, quickReplies, searchResultSuggestions;
    Delegate delegate = new Delegate();
    SearchAdapterHelper searchAdapterHelper = new SearchAdapterHelper();
    void notifyDataSetChanged() {}

    METHODS
    DESTROY
    SEARCH

    void callback() { onSetHashtags(new ArrayList<>(), new HashMap<>()); }
    static void same(int expect, int actual) {
        if (expect != actual) throw new AssertionError("Expected " + expect + " got " + actual);
    }

    public static void main(String[] args) {
        MentionOwnerTest active = new MentionOwnerTest();
        active.callback(); // normal database reply resumes the pending search
        same(1, active.searchesEntered);
        same(1, active.searchesRun);
        active.addHashtagsFromMessage("#a");
        same(1, active.searchAdapterHelper.writes);

        active.clear(false); // explicit reset retires the pending callback
        active.callback();
        same(1, active.searchesEntered);
        active.lastText = "#a";
        active.clearRecentHashtags();
        active.callback();
        same(1, active.searchAdapterHelper.clears);
        same(1, active.searchesEntered);

        active.lastText = "#a";
        UserConfig.getInstance(1).owner = 300; // same slot now signed in to another account
        active.callback();
        same(1, active.searchesEntered);
        active.searchUsernameOrHashtag("#b", 2, new ArrayList<>(), false, false);
        same(1, active.searchesRun);
        active.clearRecentHashtags();
        active.addHashtagsFromMessage("#b");
        same(1, active.searchAdapterHelper.clears);
        same(1, active.searchAdapterHelper.writes);

        MentionOwnerTest replacement = new MentionOwnerTest();
        replacement.callback();
        same(1, replacement.searchesRun);
        replacement.onDestroy();
        same(1, replacement.searchAdapterHelper.unloads);
        replacement.lastText = "#queued"; // even a delayed write can't revive this adapter
        replacement.callback();
        same(1, replacement.searchesEntered);
        replacement.searchUsernameOrHashtag("#queued", 7, new ArrayList<>(), false, false);
        same(1, replacement.searchesRun);
        replacement.clearRecentHashtags();
        replacement.addHashtagsFromMessage("#queued");
        same(0, replacement.searchAdapterHelper.clears);
        same(0, replacement.searchAdapterHelper.writes);

        UserConfig.getInstance(1).owner = 0;
        MentionOwnerTest anonymous = new MentionOwnerTest();
        anonymous.callback();
        anonymous.searchUsernameOrHashtag("#x", 2, new ArrayList<>(), false, false);
        anonymous.clearRecentHashtags();
        anonymous.addHashtagsFromMessage("#x");
        same(0, anonymous.searchesRun);
        same(0, anonymous.searchAdapterHelper.clears);
        same(0, anonymous.searchAdapterHelper.writes);
    }
}
""".replace("METHODS", methods).replace("DESTROY", destroy).replace("SEARCH", search)
    harness = tmp_path / "MentionOwnerTest.java"
    harness.write_text(code, encoding="utf-8")
    subprocess.run(["java", str(harness)], check=True, timeout=30)
