import java.util.*;

public class DeletedDialogsLifecycleTest {
    static class Config {boolean value=true;boolean Bool(){return value;}}
    static class NaConfig {
        static final NaConfig INSTANCE=new NaConfig();final Config enabled=new Config(),privateChats=new Config();
        Config getEnableSaveDeletedMessages(){return enabled;}Config getSaveDeletedInPrivateChats(){return privateChats;}
    }
    static class UserConfig {
        static final long[] users={100,200};static final int MAX_ACCOUNT_COUNT=2;
        static class AccountSession {final long userId;AccountSession(long uid){userId=uid;}}
        static final AccountSession[] sessions = new AccountSession[2];
        AccountSession getAccountSession(){
            if(sessions[account]==null || sessions[account].userId!=users[account])sessions[account]=new AccountSession(users[account]);
            return sessions[account];
        }
        boolean matchesAccountSession(AccountSession expected){return expected!=null && expected.userId>0 && expected==getAccountSession();}
        final int account;UserConfig(int account){this.account=account;}
        static UserConfig getInstance(int account){return new UserConfig(account);}long getClientUserId(){return users[account];}
    }
    static class Queue {final List<Runnable> tasks=new ArrayList<>();void postRunnable(Runnable task){tasks.add(task);}void drain(){while(!tasks.isEmpty())tasks.remove(0).run();}}
    static class Utilities {static final Queue globalQueue=new Queue();}
    static class AyuMessagesController {static Queue getIoQueue(){return Utilities.globalQueue;}}
    static class AndroidUtilities {static final Queue ui=new Queue();static void runOnUIThread(Runnable task){ui.postRunnable(task);}}
    static class FileLog {static void e(Exception error){throw new AssertionError(error);}}
    static class TLRPC {static class Message{int id,date;}static class User{}static class Dialog{int folder_id;}}
    static class DialogObject {static boolean isUserDialog(long id){return id>0;}}
    static class DeletedDialog {long userId=100,dialogId=42; int folderId,topMessage,lastMessageDate,entityCreateDate;}
    static class DeletedDialogDao {int calls,inserts,deletes;void insert(DeletedDialog d){inserts++;}void delete(long uid,long did){deletes++;}List<DeletedDialog> getAll(long user){calls++;DeletedDialog dialog=new DeletedDialog();dialog.userId=user;return Arrays.asList(dialog);}}
    static class AyuData {static final DeletedDialogDao dao=new DeletedDialogDao();static boolean available=true;static DeletedDialogDao getDeletedDialogDao(){return available?dao:null;}}
    static class MessagesStorage {static MessagesStorage getInstance(int account){return new MessagesStorage();}Queue getStorageQueue(){return AndroidUtilities.ui;}void getUsersInternal(ArrayList<Long> ids,ArrayList<TLRPC.User> users){}}
    static class MessagesController {final Map<Long,TLRPC.Dialog> dialogs_dict=new HashMap<>();static MessagesController getInstance(int account){return new MessagesController();}void putUsers(ArrayList<TLRPC.User> users,boolean cache){}TLRPC.User getUser(long id){return new TLRPC.User();}void sortDialogs(Object params){}}
    static class NotificationCenter {static final int dialogsNeedReload=1;static NotificationCenter getInstance(int account){return new NotificationCenter();}void postNotificationName(int id){}}
    // PRODUCTION_STATE
    static int applied;
    static TLRPC.Message loadLastMessage(int account,long user,long dialog){return new TLRPC.Message();}
    static boolean isEnabledFor(int account,long dialog){return NaConfig.INSTANCE.enabled.Bool()&&NaConfig.INSTANCE.privateChats.Bool();}
    static boolean apply(int account,DeletedDialog deletedDialog,TLRPC.Message message){
        // PRODUCTION_APPLY_GUARD
        applied++;return true;
    }
    // PRODUCTION_RESTORE
    public static void main(String[] args){
        NaConfig.INSTANCE.enabled.value=false;restore(0);NaConfig.INSTANCE.enabled.value=true;restore(0);
        if(Utilities.globalQueue.tasks.size()!=1)throw new AssertionError("Enabling saved dialogs did not retry restoration");
        Utilities.globalQueue.drain();AndroidUtilities.ui.drain();
        if(applied!=1)throw new AssertionError("Initial owner did not restore saved dialogs");
        UserConfig.users[0]=300;restore(0);
        if(Utilities.globalQueue.tasks.size()!=1)throw new AssertionError("A reused account slot did not restore its new owner's dialogs");
        Utilities.globalQueue.drain();UserConfig.users[0]=400;AndroidUtilities.ui.drain();
        if(applied!=1)throw new AssertionError("Deferred restoration applied the previous owner's saved dialog");
        UserConfig.users[1]=0;restore(1);UserConfig.users[1]=500;restore(1);
        if(Utilities.globalQueue.tasks.size()!=1)throw new AssertionError("Restoration before login blocked the later owner");
        Utilities.globalQueue.drain();AndroidUtilities.ui.drain();
        if(applied!=2)throw new AssertionError("Logged-in owner failed to restore saved dialogs");
        UserConfig.users[0]=600;AyuData.available=false;restore(0);Utilities.globalQueue.drain();AndroidUtilities.ui.drain();
        AyuData.available=true;restore(0);Utilities.globalQueue.drain();AndroidUtilities.ui.drain();
        if(applied!=3)throw new AssertionError("Unavailable database permanently blocked restoration");
        UserConfig.users[0]=700;restore(0);Utilities.globalQueue.drain();NaConfig.INSTANCE.enabled.value=false;AndroidUtilities.ui.drain();
        NaConfig.INSTANCE.enabled.value=true;restore(0);Utilities.globalQueue.drain();AndroidUtilities.ui.drain();
        if(applied!=4)throw new AssertionError("Disabling a pending restore blocked the next attempt");
        UserConfig.users[0]=800;restore(0);Utilities.globalQueue.drain();
        UserConfig.sessions[0]=null; // Same UID re-authorizes before old storage/UI delivery.
        restore(0);Utilities.globalQueue.drain();AndroidUtilities.ui.drain();
        if(applied!=5)throw new AssertionError("Previous same-UID authorization revived obsolete history or blocked the new login");
        resetRestored();restore(0);Utilities.globalQueue.drain();
        resetRestored();restore(0);Utilities.globalQueue.drain();AndroidUtilities.ui.drain();
        if(applied!=6)throw new AssertionError("Database reset let a stale restore apply alongside its replacement");
        onDialogEmptied(0,42);forget(0,42);UserConfig.sessions[0]=null;
        Utilities.globalQueue.drain();AndroidUtilities.ui.drain();
        if(applied!=6 || AyuData.dao.inserts!=0 || AyuData.dao.deletes!=0)throw new AssertionError("Reauthorization wrote stale deleted-dialog records");
        onDialogEmptied(0,42);Utilities.globalQueue.drain();resetRestored();AndroidUtilities.ui.drain();
        if(applied!=6 || AyuData.dao.inserts!=1)throw new AssertionError("Pre-wipe callback repopulated a cleaned dialog");
        onDialogEmptied(0,42);forget(0,42);Utilities.globalQueue.drain();AndroidUtilities.ui.drain();
        if(applied!=7 || AyuData.dao.inserts!=2 || AyuData.dao.deletes!=1)throw new AssertionError("Ordinary save/forget no longer worked");
        System.out.println("Deleted dialog restoration lifecycle: all checks passed");
    }
}
