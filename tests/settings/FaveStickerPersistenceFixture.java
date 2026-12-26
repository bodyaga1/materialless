import java.util.*;
import java.util.function.*;

/** Synthetic account, queue, DB and sticker data; production persistence methods are appended. */
public final class FaveStickerPersistenceFixture {
    static int checks;
    static void expect(boolean v, String reason) {
        checks++;
        if (!v) throw new AssertionError(reason);
    }
    static ArrayList<TLRPC.Document> documents(long... ids) {
        ArrayList<TLRPC.Document> result = new ArrayList<>();
        for (long id : ids) result.add(new TLRPC.TL_document(id));
        return result;
    }
    static final class Case {
        final MediaDataController media = new MediaDataController();
        final FakeStorage storage = media.storage;
        final SQLiteDatabase db = storage.db;
        final List<Boolean> result = new ArrayList<>();
        Case() {
            AndroidUtilities.ui.clear();
            NativeByteBuffer.created=NativeByteBuffer.reused=0;
            db.durable.put(1L,100L);
            media.recentStickers[MediaDataController.TYPE_FAVE].add(new TLRPC.TL_document(1));
        }
        void start(ArrayList<TLRPC.Document> docs) { media.importFaveStickers(docs,101L,result::add); }
        void start(long... ids) { start(documents(ids)); }
        void storageOnly() {
            storage.queue.drain();
            expect(result.isEmpty(),"storage completion must cross to UI queue");
        }
        void finish(boolean expected) {
            AndroidUtilities.drain();
            expect(result.equals(List.of(expected)),"one completion expected "+expected+", got "+result);
            AndroidUtilities.drain();
            expect(result.size()==1,"completion exactly once");
        }
        void cleanBuffersAndStatements() {
            expect(db.openStatements==0,"prepared statement leaked");
            expect(db.openCursors==0,"cursor leaked");
            expect(NativeByteBuffer.created==NativeByteBuffer.reused,"native buffer not reused");
        }
        void failedUnchanged() {
            finish(false);
            expect(db.durable.keySet().equals(Set.of(1L)),"failed transaction changed durable rows");
            expect(media.recentStickers[MediaDataController.TYPE_FAVE].size()==1,"failed data published to UI");
            expect(media.notifications.calls==0,"failed import sent loaded notification");
            cleanBuffersAndStatements();
        }
    }

    static void success() {
        Case c=new Case();
        c.start(1,2,2,3);
        expect(c.result.isEmpty()&&!c.storage.queue.tasks.isEmpty(),"valid operation deferred");
        expect(c.db.durable.keySet().equals(Set.of(1L)),"no pre-queue writes");
        c.storageOnly();
        expect(c.db.durable.keySet().equals(Set.of(1L,2L,3L)),"only new unique IDs persisted");
        expect(c.db.lastCommitSucceeded,"checked commit finished before success");
        expect(!c.db.inTransaction(),"transaction closed");
        expect(c.media.notifications.calls==0,"UI notification waits for main queue");
        c.finish(true);
        var present=new HashSet<Long>();
        for(var doc:c.media.recentStickers[MediaDataController.TYPE_FAVE]) present.add(doc.id);
        expect(present.equals(Set.of(1L,2L,3L)) && c.media.recentStickers[MediaDataController.TYPE_FAVE].size()==3,
                "UI list deduped after commit");
        expect(c.media.notifications.calls==1,"one post-commit UI notification");
        expect(c.db.insertAttempts==2,"no duplicate inserts");
        c.cleanBuffersAndStatements();
    }

    static void duplicateOnly() {
        Case c=new Case();
        c.start(1,1);
        expect(c.result.isEmpty(),"already present stickers still await DB confirmation");
        c.storageOnly();
        expect(c.db.queryAttempts==1,"duplicate-only verified through actual DB query");
        expect(c.db.insertAttempts==0,"already present stickers not inserted");
        expect(c.db.durable.keySet().equals(Set.of(1L)),"existing row preserved");
        c.finish(true);
        c.cleanBuffersAndStatements();
    }

    static void queuedFailure(String fault) {
        Case c=new Case();
        if (fault.equals("queuefalse")) c.storage.queue.reject=true;
        else c.storage.queue.throwOnSubmit=true;
        c.start(2);
        expect(c.storage.queue.tasks.isEmpty(),"failed queue submission left no work");
        c.failedUnchanged();
    }

    static void dbFailure(String fault) {
        Case c=new Case();
        switch (fault) {
            case "nodb" -> c.storage.returnNull=true;
            case "beginbusy" -> c.db.beginFailure="busy";
            case "beginthrow" -> c.db.beginFailure="throw";
            case "querythrow" -> c.db.queryFailure=true;
            case "cursorthrow" -> c.db.cursorFailure=true;
            case "preparethrow" -> c.db.prepareInsertFailure=true;
            case "insertbusy" -> {c.db.insertFailure="busy";c.db.failInsertAt=2;}
            case "insertthrow" -> {c.db.insertFailure="throw";c.db.failInsertAt=2;}
            case "commitbusy" -> c.db.commitFailure="busy";
            case "committhrow" -> c.db.commitFailure="throw";
            case "rollbackbusy" -> {c.db.insertFailure="busy";c.db.failInsertAt=2;c.db.rollbackFailure="busy";}
            case "rollbackthrow" -> {c.db.insertFailure="throw";c.db.failInsertAt=2;c.db.rollbackFailure="throw";}
            case "serialize" -> { }
            default -> throw new AssertionError(fault);
        }
        var docs=documents(2,3);
        if (fault.equals("serialize")) docs.get(1).throwOnSerialize=true;
        c.start(docs);
        c.storageOnly();
        c.failedUnchanged();
        if (Set.of("insertbusy","insertthrow","commitbusy","committhrow","serialize").contains(fault)) {
            expect(c.db.rollbackAttempts==1,"checked rollback attempted after own begin");
            expect(!c.db.inTransaction(),"successful rollback ended transaction");
        }
        if (fault.startsWith("rollback")) {
            expect(c.db.rollbackAttempts==1,"failed rollback was attempted only once");
            expect(!c.db.lastCommitSucceeded,"rollback failure was not mistaken for success");
        }
        if (fault.startsWith("begin")) {
            expect(c.db.insertAttempts==0 && c.db.rollbackAttempts==0,"failed begin must not insert/rollback someone else's transaction");
        }
    }

    static void stale(String when) {
        Case c=new Case();
        if (when.equals("initial")) c.media.user.id=202;
        if (when.equals("during")) c.db.afterInsert=()->c.media.user.id=202;
        c.start(2);
        if(when.equals("queued")) c.media.user.id=202;
        c.storageOnly();
        if(when.equals("beforeui")) {
            expect(c.db.durable.containsKey(2L)&&c.db.lastCommitSucceeded,"old account commit was durable first");
            c.media.user.id=202;
            c.finish(false);
            expect(c.media.notifications.calls==0 && c.media.recentStickers[MediaDataController.TYPE_FAVE].size()==1,
                    "changed UID prevents old saved data appearing in new account UI");
            c.cleanBuffersAndStatements();
        } else {
            c.failedUnchanged();
            if (when.equals("initial")||when.equals("queued"))
                expect(c.db.insertAttempts==0,"wrong target UID never sent DB writes");
        }
    }

    static void unrelatedTransaction() {
        Case c=new Case();
        c.db.pending=new LinkedHashMap<>(c.db.durable);
        c.db.pending.put(99L,99L);
        c.start(2); c.storageOnly(); c.failedUnchanged();
        expect(c.db.pending!=null&&c.db.pending.containsKey(99L),"unrelated open transaction preserved");
        expect(c.db.commitAttempts==0&&c.db.rollbackAttempts==0,"never commit/roll back someone else's transaction");
    }

    static void cleanupGeneration(boolean beforeUi) {
        Case c=new Case();
        c.start(2);
        if (!beforeUi) c.media.invalidateGeneration();
        c.storageOnly();
        if (beforeUi) {
            expect(c.db.durable.containsKey(2L)&&c.db.lastCommitSucceeded,"old generation commit completed first");
            c.media.invalidateGeneration();
            c.finish(false);
            expect(c.media.notifications.calls==0 && c.media.recentStickers[MediaDataController.TYPE_FAVE].size()==1,
                    "cleanup invalidation prevents stale UI update even with same UID");
            c.cleanBuffersAndStatements();
        } else {
            c.failedUnchanged();
            expect(c.db.insertAttempts==0,"cleanup invalidated queued work");
        }
    }

    static void pinnedGeneration(boolean invalidateBeforeAdmission) {
        Case c=new Case();
        long captured=c.media.getFaveStickerImportGeneration();
        expect(c.media.isFaveStickerImportCurrent(101L,captured),"captured initial UID/generation");
        if(invalidateBeforeAdmission) {
            c.media.invalidateGeneration();
            expect(!c.media.isFaveStickerImportCurrent(101L,captured),"same UID with cleanup is stale");
        }
        c.media.importFaveStickers(documents(2),101L,captured,c.result::add);
        c.storageOnly();
        if(invalidateBeforeAdmission) {
            c.failedUnchanged();
            expect(c.db.beginAttempts==0&&c.db.insertAttempts==0,"captured stale generation not admitted");
            c.result.clear();
            c.start(2); // compatibility overload snapshots the now-current generation
            c.storageOnly(); c.finish(true);
            expect(c.db.durable.containsKey(2L),"fresh generation not poisoned by stale rejected call");
        } else {
            expect(c.db.lastCommitSucceeded&&c.db.durable.containsKey(2L),"explicit valid generation commits");
            c.finish(true); c.cleanBuffersAndStatements();
        }
    }

    public static void main(String[] args) {
        String mode=args[0];
        switch(mode) {
            case "success" -> success();
            case "generation-valid" -> pinnedGeneration(false);
            case "generation-stale" -> pinnedGeneration(true);
            case "unrelated" -> unrelatedTransaction();
            case "cleanupqueued" -> cleanupGeneration(false);
            case "cleanupui" -> cleanupGeneration(true);
            case "duplicate" -> duplicateOnly();
            case "queuefalse","queuethrow" -> queuedFailure(mode);
            case "initial","queued","during","beforeui" -> stale(mode);
            default -> dbFailure(mode);
        }
        System.out.println("Favorite persistence "+mode+": "+checks+" checks passed");
    }
}

class UserConfig {
    long id=101;
    boolean active=true;
    long getClientUserId(){return id;}
    boolean isClientActivated(){return active&&id>0;}
}
class TLRPC {
    static class Document {
        long id;
        int dc_id=1;
        boolean throwOnSerialize;
        int getObjectSize(){return 12;}
        void serializeToStream(NativeByteBuffer b) {
            if(throwOnSerialize) throw new IllegalStateException("synthetic serialization failure");
            b.documentId=id;
        }
    }
    static class TL_document extends Document {
        TL_document(long value){id=value;}
    }
}
class NativeByteBuffer {
    static int created,reused;
    long documentId;
    boolean closed;
    NativeByteBuffer(int size){created++;}
    void reuse(){if(closed)throw new AssertionError("double reuse");closed=true;reused++;}
}
class FileLog {static void e(Object... args){}}
class AndroidUtilities {
    static final Deque<Runnable> ui = new ArrayDeque<>();
    static void runOnUIThread(Runnable task){ui.add(task);}
    static void drain(){int n=0;while(!ui.isEmpty()){if(++n>1000)throw new AssertionError("UI loop");ui.remove().run();}}
}
class FakeQueue {
    final Deque<Runnable> tasks=new ArrayDeque<>();
    boolean reject,throwOnSubmit;
    boolean postRunnable(Runnable task) {
        if(throwOnSubmit)throw new IllegalStateException("synthetic queue rejection");
        if(reject)return false;
        tasks.add(task);return true;
    }
    void drain(){int n=0;while(!tasks.isEmpty()){if(++n>1000)throw new AssertionError("storage loop");tasks.remove().run();}}
}
class FakeStorage {
    final FakeQueue queue=new FakeQueue();
    final SQLiteDatabase db=new SQLiteDatabase();
    boolean returnNull;
    FakeQueue getStorageQueue(){return queue;}
    SQLiteDatabase getDatabase(){return returnNull?null:db;}
}
class NotificationCenter {
    static final int recentDocumentsDidLoad=1;
    int calls;
    void postNotificationName(int code,Object... args){calls++;}
}
class SQLiteException extends Exception {
    SQLiteException(String message){super(message);}
}
class SQLiteDatabase {
    final LinkedHashMap<Long,Long> durable=new LinkedHashMap<>();
    LinkedHashMap<Long,Long> pending;
    int openStatements,openCursors,queryAttempts,beginAttempts,insertAttempts,commitAttempts,rollbackAttempts;
    boolean queryFailure,cursorFailure,prepareInsertFailure,lastCommitSucceeded;
    int failInsertAt=1;
    String beginFailure="",insertFailure="",commitFailure="",rollbackFailure="";
    Runnable afterInsert;
    boolean inTransaction(){return pending!=null;}
    SQLiteCursor queryFinalized(String query,Object... args) throws SQLiteException {
        queryAttempts++;
        if(queryFailure)throw new SQLiteException("query error");
        if(!query.contains("web_recent_v3")||!query.contains("type = 5"))throw new AssertionError("unexpected SQL: "+query);
        return new SQLiteCursor(this,pending!=null?pending:durable);
    }
    SQLitePreparedStatement executeFast(String sql) throws SQLiteException {
        String q=sql.trim().toUpperCase(Locale.ROOT);
        if(q.startsWith("REPLACE INTO")&&prepareInsertFailure)throw new SQLiteException("prepare error");
        return new SQLitePreparedStatement(this,q);
    }
    int begin() throws SQLiteException {
        beginAttempts++;
        int outcome=fault(beginFailure);
        if(outcome!=1)return outcome;
        if(pending!=null)throw new SQLiteException("already in transaction");
        pending=new LinkedHashMap<>(durable);return 1;
    }
    int commit() throws SQLiteException {
        commitAttempts++;
        int outcome=fault(commitFailure);
        if(outcome!=1)return outcome;
        if(pending==null)throw new SQLiteException("no transaction");
        durable.clear();durable.putAll(pending);pending=null;lastCommitSucceeded=true;return 1;
    }
    int rollback() throws SQLiteException {
        rollbackAttempts++;
        int outcome=fault(rollbackFailure);
        if(outcome!=1)return outcome;
        if(pending==null)throw new SQLiteException("no transaction");
        pending=null;return 1;
    }
    int insert(long id,long date) throws SQLiteException {
        insertAttempts++;
        if(insertAttempts==failInsertAt){
            int outcome=fault(insertFailure);
            if(outcome!=1)return outcome;
        }
        if(pending==null)throw new SQLiteException("write outside checked transaction");
        pending.put(id,date);
        if(afterInsert!=null)afterInsert.run();
        return 1;
    }
    static int fault(String f) throws SQLiteException {
        if("busy".equals(f))return -1; // matches native step() mapping for SQLITE_BUSY
        if("throw".equals(f))throw new SQLiteException("synthetic checked SQLite failure");
        return 1; // SQLITE_DONE
    }
    // Existing unchecked native wrappers discard the sqlite3_exec result;
    // baseline source may call them, but candidate persistence must not.
    void beginTransaction() throws SQLiteException {begin();}
    void commitTransaction() {try{commit();}catch(SQLiteException ignored){}}
}
class SQLiteCursor {
    final SQLiteDatabase db;
    final Iterator<Map.Entry<Long,Long>> rows;
    Map.Entry<Long,Long> current;
    boolean disposed;
    SQLiteCursor(SQLiteDatabase db,Map<Long,Long> values){
        this.db=db;rows=new ArrayList<>(values.entrySet()).iterator();db.openCursors++;
    }
    boolean next() throws SQLiteException {
        if(db.cursorFailure)throw new SQLiteException("cursor error");
        if(!rows.hasNext())return false;
        current=rows.next();return true;
    }
    String stringValue(int col){return String.valueOf(current.getKey());}
    int intValue(int col){return current.getValue().intValue();}
    long longValue(int col){return current.getValue();}
    void dispose(){if(disposed)throw new AssertionError("double cursor dispose");disposed=true;db.openCursors--;}
}
class SQLitePreparedStatement {
    final SQLiteDatabase db;
    final String command;
    String id;
    long date;
    boolean disposed;
    SQLitePreparedStatement(SQLiteDatabase db,String command){this.db=db;this.command=command;db.openStatements++;}
    void requery(){}
    void bindString(int col,String value){if(col==1)id=value;}
    void bindInteger(int col,int value){if(col==9)date=value;}
    void bindLong(int col,long value){if(col==9)date=value;}
    void bindByteBuffer(int col,NativeByteBuffer value){}
    int step() throws SQLiteException {
        if(command.startsWith("BEGIN"))return db.begin();
        if(command.startsWith("COMMIT"))return db.commit();
        if(command.startsWith("ROLLBACK"))return db.rollback();
        if(command.startsWith("REPLACE INTO"))return db.insert(Long.parseLong(id),date);
        throw new AssertionError("unexpected SQL "+command);
    }
    SQLitePreparedStatement stepThis() throws SQLiteException {step();return this;}
    void dispose(){if(disposed)throw new AssertionError("double statement dispose");disposed=true;db.openStatements--;}
}
class MediaDataController {
    static final int TYPE_FAVE=0;
    final int currentAccount=0;
    final UserConfig user=new UserConfig();
    final FakeStorage storage=new FakeStorage();
    final NotificationCenter notifications=new NotificationCenter();
    final ArrayList<TLRPC.Document>[] recentStickers=new ArrayList[]{new ArrayList<TLRPC.Document>()};
    UserConfig getUserConfig(){return user;}
    FakeStorage getMessagesStorage(){return storage;}
    NotificationCenter getNotificationCenter(){return notifications;}
    // EXACT IMPORT GENERATION
    void invalidateGeneration(){ /* EXACT CLEANUP INVALIDATION */ }
    // EXACT PRODUCTION PERSISTENCE
}
