"""Execute real SearchAdapterHelper hashtag transitions with explicit storage/UI queues."""
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
HELPER = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Adapters/SearchAdapterHelper.java"


@pytest.mark.skipif(not shutil.which("java"), reason="Java required")
def test_queued_hashtag_reads_cannot_restore_cleared_or_superseded_history(tmp_path):
    source = HELPER.read_text(encoding="utf-8")
    fields = "\n".join(line for line in source.splitlines() if line.strip().startswith((
        "private ArrayList<HashtagObject> hashtags;",
        "private HashMap<String, HashtagObject> hashtagsByText;",
        "private boolean hashtagsLoadedFromDb",
        "private long hashtagsLoadGeneration",
        "private boolean hashtagsLoadPending",
    )))
    methods = "\n".join(java_block(source, method) for method in (
        "private void invalidateRecentHashtagLoad()",
        "public void unloadRecentHashtags()",
        "public boolean loadRecentHashtags()",
        "private void finishRecentHashtagLoad(",
        "public ArrayList<HashtagObject> getHashtags()",
        "public void clearRecentHashtags()",
        "public void setHashtags(",
    ))
    program = """
import java.util.*;

class RecentHashtagsRace {
    static class UserConfig {
        static UserConfig[] accounts = {new UserConfig(100), new UserConfig(200)};
        long owner;
        UserConfig(long owner) { this.owner = owner; }
        static UserConfig getInstance(int a) { return accounts[a]; }
        long getClientUserId() { return owner; }
    }
    static class Queue {
        final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        void postRunnable(Runnable r) { tasks.add(r); }
        void runOne() { tasks.removeFirst().run(); }
        void drain() { while (!tasks.isEmpty()) runOne(); }
    }
    static class AndroidUtilities {
        static final Queue ui = new Queue();
        static void runOnUIThread(Runnable r) { ui.postRunnable(r); }
    }
    static class FileLog {
        static int errors;
        static void e(Exception e) { errors++; }
    }
    static class SQLiteCursor {
        final Iterator<Map.Entry<String, Integer>> rows;
        Map.Entry<String, Integer> current;
        SQLiteCursor(Map<String, Integer> snapshot) { rows = snapshot.entrySet().iterator(); }
        boolean next() { if (!rows.hasNext()) return false; current = rows.next(); return true; }
        String stringValue(int col) { return current.getKey(); }
        int intValue(int col) { return current.getValue(); }
        void dispose() {}
    }
    static class Database {
        final LinkedHashMap<String, Integer> rows = new LinkedHashMap<>();
        boolean failRead;
        SQLiteCursor queryFinalized(String query) {
            if (failRead) throw new IllegalStateException("read failure");
            return new SQLiteCursor(new LinkedHashMap<>(rows));
        }
        Statement executeFast(String query) { return new Statement(this); }
    }
    static class Statement {
        final Database db;
        Statement(Database db) { this.db = db; }
        Statement stepThis() { db.rows.clear(); return this; }
        void dispose() {}
    }
    static class MessagesStorage {
        static MessagesStorage[] accounts = {new MessagesStorage(), new MessagesStorage()};
        static MessagesStorage getInstance(int a) { return accounts[a]; }
        final Queue storageQueue = new Queue();
        final Database database = new Database();
        Queue getStorageQueue() { return storageQueue; }
        Database getDatabase() { return database; }
    }
    static class HashtagObject { String hashtag; int date; }
    class Delegate {
        int callbacks;
        void onSetHashtags(ArrayList<HashtagObject> arrayList, HashMap<String, HashtagObject> hashMap) { callbacks++; }
    }
    int currentAccount = 1;
    Delegate delegate = new Delegate();

    FIELDS
    METHODS

    static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static List<String> names(RecentHashtagsRace helper) {
        return helper.getHashtags().stream().map(tag -> tag.hashtag).toList();
    }
    static void seed(Database db, String tag) { db.rows.clear(); db.rows.put(tag, 1); }

    public static void main(String[] args) {
        MessagesStorage storage = MessagesStorage.getInstance(1);
        Database db = storage.database;
        Queue disk = storage.storageQueue, ui = AndroidUtilities.ui;
        seed(db, "#old");
        RecentHashtagsRace clear = new RecentHashtagsRace();
        require(!clear.loadRecentHashtags() && !clear.loadRecentHashtags(), "pending requests must remain asynchronous");
        require(disk.tasks.size() == 1, "duplicate reads not coalesced");
        disk.runOne(); // old snapshot has been read, but its result is still queued on UI
        require(ui.tasks.size() == 1, "old result missing");
        clear.clearRecentHashtags();
        disk.runOne(); // DELETE completes before the old UI result is delivered
        ui.runOne();
        require(clear.loadRecentHashtags() && names(clear).isEmpty()
                && db.rows.isEmpty() && clear.delegate.callbacks == 0,
                "a superseded read restored cleared recents");
        require(disk.tasks.isEmpty(), "clear unnecessarily loaded stale database history");

        RecentHashtagsRace reset = new RecentHashtagsRace();
        seed(db, "#first");
        require(!reset.loadRecentHashtags(), "first read not queued");
        disk.runOne();
        reset.unloadRecentHashtags();
        seed(db, "#second");
        require(!reset.loadRecentHashtags(), "reload after reset not queued");
        disk.runOne();
        ui.runOne(); // older result must not clear the newer pending request
        require(!reset.loadRecentHashtags() && disk.tasks.isEmpty(), "old callback displaced pending reload");
        ui.runOne();
        require(reset.loadRecentHashtags() && names(reset).equals(List.of("#second"))
                && reset.delegate.callbacks == 1, "new read did not supersede stale result");

        RecentHashtagsRace explicit = new RecentHashtagsRace();
        seed(db, "#old");
        explicit.loadRecentHashtags();
        disk.runOne();
        HashtagObject current = new HashtagObject(); current.hashtag = "#explicit";
        explicit.setHashtags(new ArrayList<>(List.of(current)), new HashMap<>(Map.of(current.hashtag, current)));
        ui.runOne();
        require(names(explicit).equals(List.of("#explicit")) && explicit.delegate.callbacks == 1,
                "old read overwrote explicitly supplied newer history");

        RecentHashtagsRace owner = new RecentHashtagsRace();
        seed(db, "#oldOwner");
        owner.loadRecentHashtags();
        disk.runOne();
        UserConfig.getInstance(1).owner = 300;
        seed(db, "#newOwner");
        ui.runOne();
        require(owner.delegate.callbacks == 0, "queued old-owner read was delivered");
        owner.loadRecentHashtags(); disk.runOne(); ui.runOne();
        require(names(owner).equals(List.of("#newOwner")), "new owner reload failed");
        owner.clearRecentHashtags(); // queues deletion under owner 300
        UserConfig.getInstance(1).owner = 400;
        seed(db, "#replacement");
        disk.runOne();
        require(db.rows.containsKey("#replacement"), "queued clear deleted replacement-owner history");

        RecentHashtagsRace beforeRead = new RecentHashtagsRace();
        beforeRead.loadRecentHashtags();
        UserConfig.getInstance(1).owner = 500;
        disk.runOne(); ui.runOne();
        require(beforeRead.delegate.callbacks == 0, "old owner read replacement-owner database");
        RecentHashtagsRace failure = new RecentHashtagsRace();
        db.failRead = true;
        failure.loadRecentHashtags(); disk.runOne(); ui.runOne();
        require(FileLog.errors == 1 && failure.delegate.callbacks == 0, "failed query delivered history");
        db.failRead = false;
        failure.loadRecentHashtags(); disk.runOne(); ui.runOne();
        require(failure.delegate.callbacks == 1, "failed query blocked retry forever");
    }
}
""".replace("FIELDS", fields).replace("METHODS", methods)
    harness = tmp_path / "RecentHashtagsRace.java"
    harness.write_text(program, encoding="utf-8")
    subprocess.run(["java", str(harness)], check=True, timeout=30)
