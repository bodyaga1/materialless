"""Exercise production feed loading state without a network or Telegram login."""
import shutil
import subprocess
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"


def test_backfill_rejects_results_from_canceled_rounds(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    stubs = {
        "org/telegram/messenger/AndroidUtilities.java": """package org.telegram.messenger;
public class AndroidUtilities {public static final java.util.ArrayList<Runnable> tasks=new java.util.ArrayList<>();
public static long lastDelay;
public static void runOnUIThread(Runnable task,long delay){tasks.add(task);lastDelay=delay;}
public static void cancelRunOnUIThread(Runnable task){tasks.remove(task);}}""",
        "org/telegram/messenger/MessagesController.java": """package org.telegram.messenger;
public class MessagesController {public static int lastGuid;
public static MessagesController getInstance(int account){return new MessagesController();}
public void loadMessages(long dialog,long a,boolean b,int count,int max,int c,boolean d,int e,int guid,
int f,int g,int h,long i,int j,int index,boolean k){lastGuid=guid;}}""",
        "org/telegram/tgnet/ConnectionsManager.java": """package org.telegram.tgnet;
public class ConnectionsManager {static int next;public static int generateClassGuid(){return ++next;}
public static ConnectionsManager getInstance(int account){return new ConnectionsManager();}public void cancelRequestsForGuid(int guid){}}""",
        "org/telegram/tgnet/TLRPC.java": """package org.telegram.tgnet;
public class TLRPC {public static class InputPeer {public long channel_id,chat_id;}
public static class TL_messages_getHistory {public InputPeer peer;}}""",
    }
    files = []
    for name, source in stubs.items():
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(source, encoding="utf-8")
        files.append(path)
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path),
                    *(str(path) for path in files),
                    str(JAVA / "app/exteraless/feed/FeedBackfillCoordinator.java"),
                    str(ROOT / "tests/feed/BackfillRoundTest.java")], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "app.exteraless.feed.BackfillRoundTest"], check=True)


def test_request_destination_stays_ambiguous_after_mixed_channels(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    stubs = {
        "org/telegram/tgnet/TLObject.java": "package org.telegram.tgnet;public class TLObject {}",
        "org/telegram/tgnet/TLRPC.java": """package org.telegram.tgnet;public class TLRPC {
public static class InputPeer {public long dialog;public InputPeer(long id){dialog=id;}}
public static class InputChannel {public long channel_id;}
public static class TL_inputInvoiceMessage {}
public static class Request extends TLObject {public InputPeer peer=new InputPeer(-99);public java.util.ArrayList<Integer> id=new java.util.ArrayList<>();}
public static class ScalarRequest extends TLObject {public InputPeer peer=new InputPeer(-99);public int msg_id=100,top_msg_id=200,reply_msg_id=300;}}""",
        "org/telegram/messenger/DialogObject.java": """package org.telegram.messenger;public class DialogObject {
public static long getPeerDialogId(org.telegram.tgnet.TLRPC.InputPeer peer){return peer.dialog;}}""",
        "org/telegram/messenger/MessagesController.java": """package org.telegram.messenger;public class MessagesController {
public static MessagesController getInstance(int account){return new MessagesController();}
public org.telegram.tgnet.TLRPC.InputPeer getInputPeer(long dialog){return new org.telegram.tgnet.TLRPC.InputPeer(dialog);}
public org.telegram.tgnet.TLRPC.InputChannel getInputChannel(long channel){return null;}}""",
        "app/exteraless/feed/FeedMessageIdentityMap.java": "package app.exteraless.feed;class FeedMessageIdentityMap {static boolean isPossiblyGenerated(int id){return id>=100 && id<=900;}}",
        "app/exteraless/feed/FeedController.java": """package app.exteraless.feed;public class FeedController {
public static FeedController peekInstance(int account){return new FeedController();}public boolean hasNoSyntheticIds(){return false;}
public long resolveRealDialogId(int id){return id==100||id==300?-10:id==200?-20:0;}
public int resolveRealMessageId(long dialog,int id){return id/100;}}""",
    }
    files = []
    for name, source in stubs.items():
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(source, encoding="utf-8")
        files.append(path)
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path),
                    *(str(path) for path in files),
                    str(JAVA / "app/exteraless/feed/FeedRequestNormalizer.java"),
                    str(ROOT / "tests/feed/RequestDialogTest.java")], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "RequestDialogTest"], check=True)


def test_empty_feed_paging_stops_and_user_can_retry(tmp_path):
    """Run the actual gate, reconciliation, empty-state bind and ChatActivity retry methods."""
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    from java_source import java_block
    feed = JAVA / "app/exteraless/feed"
    controller = (feed / "FeedController.java").read_text(encoding="utf-8")
    integration = (feed / "FeedChatIntegration.java").read_text(encoding="utf-8")
    empty_state = (feed / "ui/FeedEmptyState.java").read_text(encoding="utf-8")
    chat = (JAVA / "org/telegram/ui/ChatActivity.java").read_text(encoding="utf-8")
    limits = "\n".join(line for line in controller.splitlines()
                       if "private static final int MAX_BACKFILL_ROUNDS =" in line or "private static final int MAX_EMPTY_AUTO_PAGES =" in line)
    production = {
        "// CONTROLLER": limits + "\n" + "\n".join(java_block(controller, signature) for signature in (
            "private void recordEmptyOlderPage()", "public boolean isEmptyRetryRequired()", "public boolean retryEmptyFeed(",
            "public boolean loadMore(", "public boolean isLoading()", "public FeedStore getStore()", "public void cancelLoads()")),
        "// INTEGRATION": java_block(integration, "private void updateEmptyFeed("),
        "// EMPTY_STATE": "\n".join(java_block(empty_state, signature) for signature in (
            "public static void bind(", "private static void setButton(")),
        "// CHAT": java_block(chat, "private void requestOlderFeedPage(boolean retry)"),
    }
    source = (ROOT / "tests/feed/EmptyPagingTest.java").read_text(encoding="utf-8")
    for marker, body in production.items():
        source = source.replace(marker, body)
    generated = tmp_path / "EmptyPagingTest.java"
    generated.write_text(source, encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), str(generated)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "EmptyPagingTest"], check=True)

    # Guard the real entry points that can synchronously initiate another load after a feed result.
    page = java_block(controller, "private void applyOlderPage(")
    assert page.index("recordEmptyOlderPage()") < page.index("postFeedResults(")
    initial = java_block(controller, "public boolean loadInitial(")
    assert initial.count("!isEmptyRetryRequired()") == 2  # paused initial load delivers its cached empty result
    assert "isEmptyRetryRequired()" in java_block(chat, "private void checkScrollForLoad(")
    scroll_start = chat.index("messagesSearchListView.setOnScrollListener(")
    scroll_end = chat.index("glassEngine.addScrolledView(messagesSearchListView)", scroll_start)
    assert "isEmptyRetryRequired()" in chat[scroll_start:scroll_end]
    assert "updateEmptyFeed(controller)" in java_block(integration, "public void reconcileWithStore()")
    assert "requestOlderFeedPage(true)" in java_block(chat, "private void updateSearchListEmptyView()")


def test_read_settlement_only_marks_visible_posts(tmp_path):
    """Use live settling method with separate channels outside the viewport."""
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    from java_source import java_block
    production = java_block((JAVA / 'app/exteraless/feed/FeedChatIntegration.java').read_text(), 'public void settleUnreadDivider()')
    test = tmp_path / 'VisibleReads.java'
    test.write_text('''
import java.util.*;
class VisibleReads {
    static class MessageObject {
        final long dialog; final int id; final boolean post;
        MessageObject(long dialog, int id, boolean post) {this.dialog=dialog;this.id=id;this.post=post;}
        long getDialogId(){return dialog;} int getRealId(){return id;}
    }
    static class FeedMessageUtils { static boolean isPostRow(MessageObject row){return row!=null&&row.post;} }
    static class FeedController {
        static final FeedController instance=new FeedController(); final List<String> seen=new ArrayList<>();
        static FeedController getInstance(int a){return instance;}
        void onPostSeen(long dialog,int id){seen.add(dialog+":"+id);}
    }
    static class Host {
        int first=0,last=2; boolean ready=true; final ArrayList<MessageObject> rows=new ArrayList<>(Arrays.asList(
            new MessageObject(1,11,true),new MessageObject(2,22,false),new MessageObject(3,33,true),
            new MessageObject(4,44,true), new MessageObject(5,55,true)));
        int getNewestVisibleMessageIndex(){return first;} int getLastVisibleMessageIndex(){return last;}
        boolean isListReady(){return ready;} ArrayList<MessageObject> getMessages(){return rows;}
        boolean canScrollToNewer(){return first>0;}
    }
    final Host host=new Host(); int currentAccount=0; boolean active=true;
    boolean canMarkVisibleAsRead(){return active;} void applyUnreadDivider(boolean b){}
    void requestPendingInitialPosition(){} void updatePagedownCounter(){}
    PRODUCTION
    public static void main(String[] args) {
        VisibleReads t=new VisibleReads(); var seen=FeedController.instance.seen;
        t.settleUnreadDivider(); if(!seen.equals(List.of("1:11","3:33"))) throw new AssertionError(seen);
        seen.clear(); t.host.first=3; t.host.last=4; t.settleUnreadDivider();
        if(!seen.equals(List.of("4:44","5:55"))) throw new AssertionError(seen);
        seen.clear(); t.host.first=-2; t.host.last=100; t.active=false; t.settleUnreadDivider();
        if(!seen.isEmpty()) throw new AssertionError(seen);
        t.active=true; t.host.first=Integer.MIN_VALUE; t.settleUnreadDivider();
        if(!seen.isEmpty()) throw new AssertionError(seen);
    }
}
'''.replace('PRODUCTION', production))
    subprocess.run(['java', str(test)], check=True, timeout=30)


def test_category_hide_and_undo_target_original_category(tmp_path):
    """Exercise membership helper from production, and verify independent feed scope."""
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    from java_source import java_block
    base = JAVA / 'app/exteraless/feed'
    config = (base / 'FeedConfig.java').read_text()
    integration = (base / 'FeedChatIntegration.java').read_text()
    test = tmp_path / 'HideScopes.java'
    test.write_text('''
import java.util.*;
class HideScopes {
    static class Category {
        final int id; final String title; final long emojiId; final Set<Long> channels;
        Category(int i,String t,long e,Set<Long> c){id=i;title=t;emojiId=e;channels=c;}
    }
    final Map<Integer,Category> groups = new HashMap<>();
    Category getCategory(int id){return groups.get(id);}
    Category saveCategory(int id,String title,long emoji,Set<Long> channels){var c=new Category(id,title,emoji,channels);groups.put(id,c);return c;}
    PRODUCTION
    public static void main(String[] args) {
        var c=new HideScopes(); c.saveCategory(2,"A",10,Set.of(1L,2L));c.saveCategory(3,"B",20,Set.of(1L,3L));
        if(!c.setCategoryChannel(2,1L,false)||!c.getCategory(2).channels.equals(Set.of(2L))||!c.getCategory(3).channels.contains(1L))throw new AssertionError();
        if(!c.setCategoryChannel(2,1L,true)||!c.getCategory(2).channels.equals(Set.of(1L,2L)))throw new AssertionError();
        if(c.setCategoryChannel(99,1L,true)||c.setCategoryChannel(2,1L,true))throw new AssertionError();
    }
}
'''.replace('PRODUCTION', java_block(config, 'public synchronized boolean setCategoryChannel(')))
    subprocess.run(['java', str(test)], check=True, timeout=30)
    hide = java_block(integration, 'public void hideChannelWithUndo(')
    undo = java_block(integration, 'private void undoHideChannel(')
    assert 'getSelectedCategoryId()' in hide and 'undoHideChannel(token, categoryId, dialogId, session)' in hide
    assert 'setCategoryChannel(categoryId, dialogId, true)' in undo and 'pendingHideToken != token' in undo and 'matchesAccountSession(session)' in undo
    assert 'isExcluded(dialogId)' in java_block(integration, 'private void refreshHiddenChannel(')
    tracker = (base / 'FeedUnreadTracker.java').read_text()
    assert 'collectUnreadFeedDialogs(true)' in java_block(tracker, 'public int getUnreadCount()')
    assert 'collectUnreadFeedDialogs(false)' in java_block(tracker, 'public void markAllRead()')
