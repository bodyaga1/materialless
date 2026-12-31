import java.util.*;
import java.util.concurrent.Callable;

/** Real queued history selection + inserts, with synthetic DB and account switching at I/O boundaries. */
public class HistoryQueuedOwnerTest {
    static final int DELETED_BATCH_SIZE=3, EXISTING_IDS_CHUNK_SIZE=500;
    static final List<Long> stored=new ArrayList<>();
    static int maps,checks;
    static Runnable afterLookup,afterMapping;
    static class UserConfig {
        static final UserConfig[] users={new UserConfig(7),new UserConfig(8)};
        static UserConfig getInstance(int a){return users[a];}
        final Object sync=new Object();
        static class User {long id; User(long id){this.id=id;}}
        User currentUser; AccountSession accountSession;
        UserConfig(long uid){login(uid);}
        void login(long uid){currentUser=new User(uid);accountSession=new AccountSession(uid);}
        // OWNER_METHODS
    }
    static class TLRPC { static class Message { Object reactions; } }
    static class AyuSavePreferences {
        // SNAPSHOT
        long getFromUserId(){return 0;}
        static boolean saveDeletedMessageFor(int account,long dialog,long sender){checks++;return true;}
    }
    static class DeletedMessage { long uid; DeletedMessage(long uid){this.uid=uid;} }
    static class FileLog {static void e(String tag,Exception e){throw new AssertionError(e);}}
    static class Dao {
        List<Integer> getExistingMessageIds(long uid,long dialog,List<Integer> ids){
            if(afterLookup!=null){Runnable r=afterLookup;afterLookup=null;r.run();}return List.of();
        }
        boolean exists(long uid,long dialog,long topic,int id){getExistingMessageIds(uid,dialog,List.of(id));return false;}
        long insert(DeletedMessage msg){stored.add(msg.uid);return 1;}
    }
    final Dao deletedMessageDao=new Dao();
    <T>T withDaoRetry(String name,Callable<T> read){try{return read.call();}catch(Exception e){throw new AssertionError(e);}}
    DeletedMessage buildDeletedMessage(AyuSavePreferences prefs){
        maps++;if(afterMapping!=null){Runnable r=afterMapping;afterMapping=null;r.run();}
        return new DeletedMessage(prefs.getUserId());
    }
    void insertDeletedMessages(List<AyuSavePreferences> prefs,List<DeletedMessage> messages){
        for(int i=0;i<messages.size();i++)insertDeletedMessage(prefs.get(i),messages.get(i));
    }
    void processDeletedReactions(long uid,Object reactions){throw new AssertionError("no synthetic reactions");}
    void cacheDeletedId(long userId,long dialogId,int id,boolean yes){}
    // HISTORY_METHODS
    public static void main(String[] args) {
        HistoryQueuedOwnerTest work=new HistoryQueuedOwnerTest();
        var old=new AyuSavePreferences(new TLRPC.Message(),0,-42,0,1,1);
        var other=new AyuSavePreferences(new TLRPC.Message(),1,-42,0,1,1);
        Runnable relog=()->UserConfig.getInstance(0).login(7); // same UID, new login
        switch(args[0]){
            case "stale" -> {relog.run();work.onMessageDeletedInner(old);work.onMessagesDeletedInner(List.of(old,other));
                if(checks!=1||maps!=1||!stored.equals(List.of(8L)))throw new AssertionError("old work queried or wrote against a reused slot");}
            case "after-read" -> {afterLookup=relog;work.onMessagesDeletedInner(List.of(old,other));
                if(maps!=1||!stored.equals(List.of(8L)))throw new AssertionError("stale read reached file mapping");}
            case "after-map" -> {afterMapping=relog;work.onMessageDeletedInner(old);if(!stored.isEmpty())throw new AssertionError("stale mapped attachment inserted");}
            case "fresh" -> {work.onMessagesDeletedInner(List.of(old,other));if(!stored.equals(List.of(7L,8L)))throw new AssertionError("valid owners lost");}
            default -> throw new AssertionError(args[0]);
        }
    }
}
