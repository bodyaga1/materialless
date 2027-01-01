import java.util.*;

public class NotificationAccountTest {
    static class Bundle extends HashMap<String,Long> {
        void putLong(String key,long value){put(key,value);}
        void putInt(String key,int value){put(key,(long)value);}
    }
    static class BaseFragment {
        int account;
        boolean isFinished;
        ChatActivity opened;
        Object getParentActivity(){return this;}
        int getCurrentAccount(){return account;}
        void presentFragment(ChatActivity chat){opened=chat;}
    }
    static class ChatActivity extends BaseFragment {
        static final int MODE_DEFAULT=0, MODE_SCHEDULED=1, MODE_WELCOME_MESSAGES=9;
        final Bundle args;
        ChatActivity(Bundle args){this.args=args;}
        long getDialogId(){return args.getOrDefault("user_id",-args.getOrDefault("chat_id",0L));}
        long topicId;
        long getTopicId(){return topicId;}
        void setSavedDialog(long value){topicId=value;}
        void setMonoForumThreadMessages(int inbox,int outbox,TLRPC.TL_forumTopic topic){}
        void setCurrentAccount(int value){account=value;}
    }
    static class LaunchActivity {static BaseFragment current;static BaseFragment getLastFragment(){return current;}}
    static class UserConfig {
        static int selectedAccount;
        static final UserConfig[] INSTANCES={new UserConfig(),new UserConfig(),new UserConfig(),new UserConfig()};
        static class AccountSession {final long userId=100;}
        AccountSession session=new AccountSession();
        static UserConfig getInstance(int account){return INSTANCES[account];}
        static boolean isValidAccount(int account){return account>=0&&account<INSTANCES.length;}
        AccountSession getAccountSession(){return session;}
        boolean matchesAccountSession(AccountSession expected){return expected==session;}
        void reauthorize(){session=new AccountSession();}
    }
    static class NotificationCenter {static final int didReceiveNewMessages=1;}
    static class ApplicationLoader {static boolean mainInterfacePaused;}
    static class TLObject {}
    static class TLRPC {
        static class Chat extends TLObject {boolean kicked,left,deactivated,megagroup;String title="Group";}
        static class User extends TLObject {boolean bot;String first_name="User";}
        static class TL_forumTopic {int id,read_inbox_max_id,read_outbox_max_id;String title="Topic 20";Object from_id,topicStartMessage=new Object();}
    }
    static class Owner {int date=100;Object saved_peer_id;}
    static class MessageObject {
        final Owner messageOwner=new Owner();
        long topicId;
        boolean out,unread=true,filtered;
        int id=123;
        boolean isOut(){return out;}
        boolean isUnread(){return unread;}
        int getId(){return id;}
        long getFromChatId(){return 42;}
        long getTopicId(){return topicId;}
    }
    static class MessagesController {
        static int readAccount=-1;static long readTopic;
        int account;
        static MessagesController getInstance(int account){MessagesController controller=new MessagesController();controller.account=account;return controller;}
        TLRPC.User getUser(long id){return new TLRPC.User();}
        TLRPC.Chat getChat(long id){return new TLRPC.Chat();}
        TopicsController getTopicsController(){return new TopicsController();}
        void markDialogAsRead(long id,int first,int last,int date,boolean a,long topic,int c,boolean d,int e){readAccount=account;readTopic=topic;}
    }
    static class TopicsController {
        static boolean loaded;static Runnable pending;
        TLRPC.TL_forumTopic findTopic(long chat,long topic){return topic==20||loaded?new TLRPC.TL_forumTopic():null;}
        void reloadTopics(long chat,ArrayList<TLRPC.TL_forumTopic> topics,Runnable callback){pending=callback;}
    }
    static class MessagesStorage {static class TopicKey {long dialogId,topicId;static TopicKey of(long dialog,long topic){TopicKey key=new TopicKey();key.dialogId=dialog;key.topicId=topic;return key;}}}
    static class ForumUtilities {static void applyTopic(ChatActivity chat,MessagesStorage.TopicKey key){chat.topicId=key.topicId;}}
    static class TextUtils {static boolean isEmpty(CharSequence text){return text==null||text.length()==0;}}
    static class ChatObject {static boolean isChannel(TLRPC.Chat chat){return true;}static boolean isMonoForum(TLRPC.Chat chat){return false;}static boolean canManageMonoForum(int account,TLRPC.Chat chat){return false;}}
    static class BuiltInFeatures {
        static final String CURRENT_ACCOUNT_ONLY="current",SOURCE_CHANNELS="channels",SOURCE_GROUPS="groups",SOURCE_BOTS="bots",SOURCE_PRIVATE="private",NOTIFY_ALL="all",SHOW_TOPICS="topics";
        static boolean showTopics=true,notifyAll=true;
        static boolean inAppEnabled(){return true;}
        static boolean boolDefaultTrue(String key){return SHOW_TOPICS.equals(key)?showTopics:!CURRENT_ACCOUNT_ONLY.equals(key);}
        static boolean bool(String key,boolean value){return notifyAll;}
    }
    int shown,shownAccount=-1;String shownTitle;MessageObject shownMessage;
    void show(BaseFragment fragment,int account,TLObject object,String title,String sender,MessageObject message,long dialog){shown++;shownAccount=account;shownTitle=title;shownMessage=message;}
    void vibrate(){}
    boolean matchesFilters(MessagesController mc,int account,long dialog,MessageObject message){return !message.filtered;}
    void receive(int account,long dialogId,MessageObject message){
        didReceivedNotification(NotificationCenter.didReceiveNewMessages,account,dialogId,new ArrayList<>(List.of(message)),false,ChatActivity.MODE_DEFAULT);
    }
    void tapWithSession(BaseFragment fragment,int account,UserConfig.AccountSession session,long dialogId,MessageObject message,int action) {
        // INVOKE_ACTION
    }
    void tap(BaseFragment fragment,int account,long dialogId,MessageObject message,int action){
        tapWithSession(fragment,account,UserConfig.getInstance(account).getAccountSession(),dialogId,message,action);
    }
    // PRODUCTION_EVENT
    // PRODUCTION_HANDLE
    // PRODUCTION_ACTIONS

    static MessageObject message(int id,int date,long topic,boolean out,boolean unread,boolean filtered){
        MessageObject m=new MessageObject();m.id=id;m.messageOwner.date=date;m.topicId=topic;
        m.out=out;m.unread=unread;m.filtered=filtered;return m;
    }

    static void checkBatch(){
        NotificationAccountTest notifications=new NotificationAccountTest();
        Bundle group=new Bundle();group.putLong("chat_id",77);
        ChatActivity visible=new ChatActivity(group);visible.setCurrentAccount(0);visible.topicId=10;
        LaunchActivity.current=visible;
        BuiltInFeatures.notifyAll=false;
        MessageObject outgoing=message(10,100,20,true,true,false);
        MessageObject old=message(11,101,20,false,true,false);
        MessageObject visibleTopic=message(12,104,10,false,true,false);
        MessageObject filtered=message(13,105,20,false,true,true);
        MessageObject read=message(14,106,20,false,false,false);
        MessageObject latest=message(15,102,20,false,true,false);
        ArrayList<MessageObject> batch=new ArrayList<>(List.of(outgoing,latest,visibleTopic,filtered,read,old));
        notifications.didReceivedNotification(NotificationCenter.didReceiveNewMessages,0,-77L,batch,false,ChatActivity.MODE_DEFAULT);
        if(notifications.shown!=1||notifications.shownMessage!=latest)
            throw new AssertionError("Incoming batch lost its latest eligible unread message");
        notifications.didReceivedNotification(NotificationCenter.didReceiveNewMessages,0,-77L,new ArrayList<>(List.of(latest)),true,ChatActivity.MODE_SCHEDULED);
        notifications.didReceivedNotification(NotificationCenter.didReceiveNewMessages,0,-77L,new ArrayList<>(List.of(latest)),false,ChatActivity.MODE_WELCOME_MESSAGES);
        if(notifications.shown!=1)throw new AssertionError("Non-conversation messages triggered a live banner");
        notifications.didReceivedNotification(NotificationCenter.didReceiveNewMessages,0,-77L,new ArrayList<>(List.of(read,filtered,outgoing,visibleTopic)),false,ChatActivity.MODE_DEFAULT);
        if(notifications.shown!=1)throw new AssertionError("Entirely ineligible batch triggered a banner");
        BuiltInFeatures.notifyAll=true;
        notifications.receive(0,-77,read);
        if(notifications.shown!=1)throw new AssertionError("Already-read or filtered-out message triggered banner with All messages enabled");
    }

    public static void main(String[] args) {
        tw.nekomimi.nekogram.helpers.PasscodeHelper.hiddenAccount=-1;
        NotificationAccountTest notifications=new NotificationAccountTest();
        Bundle bundle=new Bundle();bundle.putLong("user_id",42);
        ChatActivity visible=new ChatActivity(bundle);visible.setCurrentAccount(0);LaunchActivity.current=visible;
        MessageObject message=new MessageObject();
        notifications.receive(1,42,message);
        if(notifications.shown!=1||notifications.shownAccount!=1)throw new AssertionError("Same dialog on another account lost its notification");
        notifications.receive(0,42,message);
        if(notifications.shown!=1)throw new AssertionError("Visible chat on the same account must stay quiet");
        for(long dialog:new long[]{42,-77}) {
            notifications.tap(visible,2,dialog,message,0);
            ChatActivity opened=visible.opened;
            if(opened==null||opened.getCurrentAccount()!=2)throw new AssertionError("Notification opened the selected account instead of the source account");
            if(opened.getDialogId()!=dialog||opened.args.get("message_id")!=123)throw new AssertionError("Notification lost its target message");
        }
        tw.nekomimi.nekogram.helpers.PasscodeHelper.hiddenAccount=1;
        notifications.receive(1,42,message);
        if(notifications.shown!=1)throw new AssertionError("Hidden account exposed its message in an in-app notification");
        visible.opened=null;
        notifications.tap(visible,1,42,message,0);
        if(visible.opened!=null)throw new AssertionError("Old notification opened a newly hidden account");
        notifications.tap(visible,1,42,message,1);
        if(MessagesController.readAccount!=-1)throw new AssertionError("Old notification read a newly hidden account");
        tw.nekomimi.nekogram.helpers.PasscodeHelper.hiddenAccount=-1;
        Bundle group=new Bundle();group.putLong("chat_id",77);
        ChatActivity topic=new ChatActivity(group);topic.setCurrentAccount(0);topic.topicId=10;LaunchActivity.current=topic;
        message.topicId=20;
        int before=notifications.shown;
        notifications.receive(0,-77,message);
        if(notifications.shown!=before+1)throw new AssertionError("A different topic in the visible group lost its notification");
        if(!"Group · Topic 20".equals(notifications.shownTitle))throw new AssertionError("Enabled topic titles are missing: "+notifications.shownTitle);
        BuiltInFeatures.showTopics=false;
        notifications.receive(0,-77,message);
        if(!"Group".equals(notifications.shownTitle))throw new AssertionError("Disabled topic titles are still displayed");
        topic.topicId=20;before=notifications.shown;
        notifications.receive(0,-77,message);
        if(notifications.shown!=before)throw new AssertionError("The visible topic must stay quiet");
        notifications.tap(topic,2,-77,message,1);
        if(MessagesController.readAccount!=2||MessagesController.readTopic!=20)throw new AssertionError("Mark as read lost the source account or topic");
        notifications.tap(topic,2,-77,message,0);
        if(topic.opened.getTopicId()!=20||topic.opened.getCurrentAccount()!=2)throw new AssertionError("Open lost the source topic or account");
        topic.opened=null;message.topicId=30;
        notifications.tap(topic,2,-77,message,0);
        if(topic.opened!=null||TopicsController.pending==null)throw new AssertionError("Unknown topic opened before its metadata loaded");
        TopicsController.loaded=true;TopicsController.pending.run();
        if(topic.opened==null||topic.opened.getTopicId()!=30)throw new AssertionError("Loaded topic did not open");
        TopicsController.loaded=false;topic.opened=null;
        notifications.tap(topic,2,-77,message,0);
        tw.nekomimi.nekogram.helpers.PasscodeHelper.hiddenAccount=2;
        TopicsController.loaded=true;TopicsController.pending.run();
        if(topic.opened!=null)throw new AssertionError("Deferred topic navigation exposed a newly hidden account");
        tw.nekomimi.nekogram.helpers.PasscodeHelper.hiddenAccount=-1;
        TopicsController.loaded=false;
        notifications.tap(topic,2,-77,message,0);
        topic.isFinished=true;TopicsController.loaded=true;TopicsController.pending.run();
        if(topic.opened!=null)throw new AssertionError("Deferred topic navigation used a destroyed fragment");
        topic.isFinished=false;topic.opened=null;LaunchActivity.current=topic;
        TopicsController.loaded=false;
        notifications.tap(topic,2,-77,message,0);
        LaunchActivity.current=new BaseFragment();
        TopicsController.loaded=true;TopicsController.pending.run();
        if(topic.opened!=null)throw new AssertionError("Deferred topic navigation changed a screen the user had already left");

        LaunchActivity.current=topic;TopicsController.loaded=false;topic.opened=null;
        notifications.tap(topic,2,-77,message,0);
        UserConfig.getInstance(2).reauthorize();
        TopicsController.loaded=true;TopicsController.pending.run();
        if(topic.opened!=null)throw new AssertionError("Deferred topic navigation survived source session replacement");

        UserConfig.AccountSession previous=UserConfig.getInstance(2).getAccountSession();
        UserConfig.getInstance(2).reauthorize();MessagesController.readAccount=-1;
        notifications.tapWithSession(topic,2,previous,-77,message,1);
        notifications.tapWithSession(topic,2,previous,-77,message,0);
        if(MessagesController.readAccount!=-1||topic.opened!=null)
            throw new AssertionError("An old visible banner acted on the replacement account");

        checkBatch();
        System.out.println("Notification account routing and batch selection: all checks passed");
    }
}
