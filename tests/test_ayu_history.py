"""Check production AyuGram history queries and deletion ownership."""
import re
import shutil
import sqlite3
import subprocess
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
DAO = JAVA / "com/radolyn/ayugram/database/dao"


@pytest.mark.parametrize("filename,method,table", [
    ("DeletedMessageDao.java", "getMessagesByDialog", "deletedmessage"),
    ("DeletedMessageDao.java", "delete", "deletedmessage"),
    ("EditedMessageDao.java", "delete", "editedmessage"),
    ("EditedMessageDao.java", "deleteByDialogIdAndMessageIds", "editedmessage"),
])
def test_history_dialog_queries_preserve_another_owner(filename, method, table):
    source = (DAO / filename).read_text(encoding="utf-8")
    queries = re.findall(r'@Query\("([^"\n]+)"\)\s+(?:[\w<>?,]+\s+)+(\w+)\(([^;]+)\);', source)
    candidates = [sql for sql, name, params in queries
                  if name == method and (method != "delete" or "msgId" not in params)]
    assert len(candidates) == 1
    connection = sqlite3.connect(":memory:")
    try:
        connection.execute(f"CREATE TABLE {table}(userId INTEGER, dialogId INTEGER, messageId INTEGER)")
        connection.executemany(f"INSERT INTO {table} VALUES (?, ?, ?)", [(1, -77, 123), (2, -77, 123), (1, -88, 123)])
        result = connection.execute(candidates[0], {"userId": 1, "dialogId": -77, "messageIds": 123})
        if method == "getMessagesByDialog":
            assert result.fetchall() == [(1, -77, 123)], "History lookup included another account"
        else:
            assert connection.execute(f"SELECT * FROM {table} ORDER BY userId, dialogId").fetchall() == [(1, -88, 123), (2, -77, 123)], "History deletion removed another account's records"
    finally:
        connection.close()


@pytest.mark.parametrize("table,column", [("editedmessage", "mediaPath"), ("editedmessage", "hqThumbPath"),
                                         ("deletedmessage", "mediaPath"), ("deletedmessage", "hqThumbPath")])
def test_history_media_cleanup_checks_both_tables_and_thumbnails(table, column):
    source = (DAO / "EditedMessageDao.java").read_text(encoding="utf-8")
    query = re.search(r'@Query\("([^"\n]+)"\)\s+boolean isMediaReferenced', source).group(1)
    connection = sqlite3.connect(":memory:")
    try:
        for name in ("editedmessage", "deletedmessage"):
            connection.execute(f"CREATE TABLE {name}(mediaPath TEXT, hqThumbPath TEXT)")
        assert connection.execute(query, {"path": "shared"}).fetchone() == (0,)
        connection.execute(f"INSERT INTO {table} ({column}) VALUES (?)", ("shared",))
        assert connection.execute(query, {"path": "shared"}).fetchone() == (1,)
    finally:
        connection.close()


def test_history_deletion_collects_files_before_removing_records(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    source = (JAVA / "com/radolyn/ayugram/messages/AyuMessagesController.java").read_text(encoding="utf-8")
    methods = source[source.index("    public void delete(long userId"):source.index("    public boolean isAyuDeletedMessageId(")]
    harness = (ROOT / "tests/ayu/HistoryDeleteTest.java").read_text(encoding="utf-8")
    path = tmp_path / "HistoryDeleteTest.java"
    path.write_text(harness.replace("// PRODUCTION_DELETE", methods), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "HistoryDeleteTest"], check=True)


def test_history_minimum_includes_a_single_remaining_message(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    source = (JAVA / "com/radolyn/ayugram/AyuUtils.java").read_text(encoding="utf-8")
    method = source[source.index("    public static int getMinRealId("):source.rfind("}")]
    harness = """import java.util.*;
public class HistoryMinimumTest {
    static class MessageObject {
        final int id;final boolean sent;MessageObject(int id,boolean sent){this.id=id;this.sent=sent;}
        int getId(){return id;}boolean isSent(){return sent;}
    }
    // PRODUCTION_MINIMUM
    public static void main(String[] args){
        ArrayList<MessageObject> messages=new ArrayList<>();messages.add(new MessageObject(17,true));
        if(getMinRealId(messages)!=17)throw new AssertionError("A single remaining message lost the history boundary");
        messages.add(new MessageObject(-1,false));
        if(getMinRealId(messages)!=17)throw new AssertionError("Pending messages hid the first history boundary");
        messages.add(new MessageObject(10,true));
        if(getMinRealId(messages)!=10)throw new AssertionError("Older sent message was skipped");
    }
}"""
    path = tmp_path / "HistoryMinimumTest.java"
    path.write_text(harness.replace("// PRODUCTION_MINIMUM", method), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "HistoryMinimumTest"], check=True)


def test_deleted_dialog_restore_tracks_the_owner_of_a_reused_account_slot(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    source = (JAVA / "com/radolyn/ayugram/messages/AyuDeletedDialogs.java").read_text(encoding="utf-8")
    state = source[source.index("    private static final "):source.index("    private AyuDeletedDialogs()")]
    restore = source[source.index("    public static void onDialogEmptied("):source.index("    private static TLRPC.Message loadLastMessage(")]
    start = source.index("    private static boolean apply(")
    guard = source[source.index("{", start) + 1:source.index("        final MessagesController controller", start)]
    harness = (ROOT / "tests/ayu/DeletedDialogsLifecycleTest.java").read_text(encoding="utf-8")
    path = tmp_path / "DeletedDialogsLifecycleTest.java"
    path.write_text(harness.replace("// PRODUCTION_STATE", state).replace("// PRODUCTION_RESTORE", restore)
                    .replace("// PRODUCTION_APPLY_GUARD", guard), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "DeletedDialogsLifecycleTest"], check=True)


def test_deletion_permissions_are_scoped_to_the_account_owner(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    stubs = {
        "org/telegram/messenger/UserConfig.java": """package org.telegram.messenger;public class UserConfig {
public static int selectedAccount;public static final int MAX_ACCOUNT_COUNT=2;public static final long[] users={100,200};int account;
public static UserConfig getInstance(int account){UserConfig config=new UserConfig();config.account=account;return config;}
public long getClientUserId(){return users[account];}}""",
        "tw/nekomimi/nekogram/NekoConfig.java": """package tw.nekomimi.nekogram;public class NekoConfig {
public static final Config sendReadMessagePackets=new Config();public static class Config {public boolean Bool(){return false;}}}""",
        "android/util/LongSparseArray.java": """package android.util;public class LongSparseArray<T> {
final java.util.Map<Long,T> data=new java.util.HashMap<>();public T get(long key){return data.get(key);}
public void put(long key,T value){data.put(key,value);}public void remove(long key){data.remove(key);}}""",
    }
    files = []
    for name, content in stubs.items():
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
        files.append(path)
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), *(str(path) for path in files),
                    str(JAVA / "com/radolyn/ayugram/utils/AyuState.java"),
                    str(JAVA / "com/radolyn/ayugram/utils/AyuStateVariable.java"),
                    str(ROOT / "tests/ayu/DeletionPermissionTest.java")], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "DeletionPermissionTest"], check=True)


def test_queued_history_uses_the_captured_login_for_the_entire_io_job(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    from java_source import java_block
    pref=(JAVA/"com/radolyn/ayugram/messages/AyuSavePreferences.java").read_text()
    user=(JAVA/"org/telegram/messenger/UserConfig.java").read_text()
    history=(JAVA/"com/radolyn/ayugram/messages/AyuMessagesController.java").read_text()
    prefs=pref[pref.index("    private final TLRPC.Message message;"):pref.index("    public AyuSavePreferences(TLRPC.Message msg, int accountId) {")]
    prefs+="\n".join(java_block(pref,key) for key in ("public int getAccountId()", "public long getUserId()", "public boolean isCurrentOwner()", "public long getDialogId()", "public long getTopicId()", "public int getMessageId()", "public TLRPC.Message getMessage()"))
    owner="\n".join(java_block(user,key) for key in ("public static final class AccountSession", "public AccountSession getAccountSession()", "public boolean matchesAccountSession("))
    methods="\n".join(java_block(history,key) for key in ("private void onMessagesDeletedInner(", "private void onMessageDeletedInner(", "private void insertDeletedMessage("))
    harness=(ROOT/"tests/ayu/HistoryQueuedOwnerTest.java").read_text()
    path=tmp_path/"HistoryQueuedOwnerTest.java"
    path.write_text(harness.replace("// OWNER_METHODS",owner).replace("// SNAPSHOT",prefs).replace("// HISTORY_METHODS",methods))
    subprocess.run(["javac","-encoding","UTF-8","-d",str(tmp_path),str(path)],check=True)
    for scenario in ("stale", "after-read", "after-map", "fresh"):
        subprocess.run(["java","-cp",str(tmp_path),"HistoryQueuedOwnerTest",scenario],check=True)
