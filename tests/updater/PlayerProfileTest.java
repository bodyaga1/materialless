import java.util.*;
import java.util.function.BiConsumer;

public class PlayerProfileTest {
    static class TLObject {static int FLAG_21=1<<21;}
    static class TLRPC {
        static class Document {long id,access_hash;byte[] file_reference;}
        static class TL_inputDocument extends Document {}
        static class TL_account_saveMusic {boolean unsave;TL_inputDocument id;}
        static class TL_error {int code; String text="FILE_REFERENCE_EXPIRED";}
        static class UserFull {int flags2;Document saved_music;}
    }
    static class MessageObject {
        final int currentAccount;
        final TLRPC.Document doc;
        MessageObject(int account,long id){
            currentAccount=account;
            doc=id==0?null:new TLRPC.Document();
            if(doc!=null)doc.id=id;
        }
        int getId(){return 10;}
        TLRPC.Document getDocument(){return doc;}
    }
    static class ConnectionsManager {
        static final List<BiConsumer<Object,TLRPC.TL_error>> requests=new ArrayList<>();
        static ConnectionsManager getInstance(int a){return new ConnectionsManager();}
        void sendRequest(TLRPC.TL_account_saveMusic req,BiConsumer<Object,TLRPC.TL_error> cb){requests.add(cb);}
    }
    static class UserConfig {
        static UserConfig[] users={new UserConfig(),new UserConfig()};
        long id=8000000001L;
        static UserConfig getInstance(int account){return users[account];}
        long getClientUserId(){return id;}
    }
    static class MessagesController {
        static int updates;
        static MessagesController getInstance(int a){return new MessagesController();}
        MessagesController getSavedMusicIds(){return this;}
        void update(long id,boolean save){updates++;}
        TLRPC.UserFull getUserFull(long id){return null;}
    }
    static class MessagesStorage {
        static MessagesStorage getInstance(int a){return new MessagesStorage();}
        void updateUserInfo(TLRPC.UserFull u,boolean b){}
    }
    static class NotificationCenter {
        static int profileMusicUpdated;
        static NotificationCenter getInstance(int a){return new NotificationCenter();}
        void postNotificationName(int id,long uid){}
    }
    static class FileRefController {static boolean isFileRefError(String text){return true;}}
    static class AndroidUtilities {static void runOnUIThread(Runnable task){task.run();}}
    static MessageObject refreshed;
    static void refetch(MessageObject mo, MessageCallback callback){callback.onMessage(refreshed);}
    // METHODS

    public static void main(String[] args){
        List<String> errors=new ArrayList<>();
        List<TLRPC.TL_error> results=new ArrayList<>();
        var requests=ConnectionsManager.requests;
        MessageObject a=new MessageObject(0,55),b=new MessageObject(1,55);
        saveToProfile(a,true,results::add);
        if(isProfileSavePending(b))errors.add("save blocked second account");
        saveToProfile(a,true,results::add);
        saveToProfile(b,true,results::add);
        if(requests.size()!=2)errors.add("wrong concurrent count "+requests.size());
        while(!requests.isEmpty())requests.remove(0).accept(null,null);
        for(long replacement:new long[]{0,91}){
            MessageObject track=new MessageObject(0,100+replacement);
            refreshed=new MessageObject(0,replacement);
            results.clear();
            saveToProfile(track,true,results::add);
            requests.remove(0).accept(null,new TLRPC.TL_error());
            if(!requests.isEmpty())errors.add("retried another document");
            if(results.size()!=1||results.get(0)==null||isProfileSavePending(track))errors.add("save stuck "+replacement);
            requests.clear();
        }
        results.clear();refreshed=new MessageObject(0,55);
        saveToProfile(a,true,results::add);
        requests.remove(0).accept(null,new TLRPC.TL_error());
        if(requests.size()!=1||!isProfileSavePending(a))errors.add("legitimate refresh lost");
        requests.remove(0).accept(null,null);
        if(results.size()!=1||results.get(0)!=null||isProfileSavePending(a))errors.add("refresh not committed");
        results.clear();int writes=MessagesController.updates;
        saveToProfile(a,true,results::add);
        UserConfig.users[0].id++;
        if(isProfileSavePending(a))errors.add("old operation blocks new owner");
        requests.remove(0).accept(null,null);
        if(MessagesController.updates!=writes||!results.isEmpty())errors.add("applied to replaced owner");
        if(!errors.isEmpty())throw new AssertionError(errors);
    }
}
