import java.util.*;

class Pair<A,B> {
    final A first;
    final B second;
    Pair(A a, B b) { first=a; second=b; }
}
class SparseArray<T> extends HashMap<Integer,T> {}
class FileLog {
    static void d(String text) {}
    static void e(Exception error) { throw new AssertionError(error); }
    static void e(Exception error, boolean report) { throw new AssertionError(error); }
}
class AndroidUtilities { static void runOnUIThread(Runnable action) { action.run(); } }
class NotificationCenter {
    static final int fileLoaded=1, fileLoadFailed=2, pushMessagesUpdated=3;
    static NotificationCenter getGlobalInstance() { return new NotificationCenter(); }
    void postNotificationName(int event) {}
}
class TLRPC {
    static class Chat { boolean megagroup, left; }
    static class Dialog { long id=-42; }
}
class MessagesController {
    static final MessagesController[] instances={new MessagesController(),new MessagesController()};
    static MessagesController getInstance(int index) { return instances[index]; }
    ArrayList<TLRPC.Dialog> allDialogs=new ArrayList<>();
    TLRPC.Chat chat=new TLRPC.Chat();
    TLRPC.Chat getChat(long id) { return chat; }
    int getDialogUnreadCount(TLRPC.Dialog d) { return 3; }
}
class UserConfig {
    static int MAX_ACCOUNT_COUNT=2, selectedAccount;
    static UserConfig getInstance(int index) { return new UserConfig(); }
    boolean isClientActivated() { return true; }
}
class SharedConfig { static boolean showNotificationsForAllAccounts=true; }
class PasscodeHelper { static boolean isAccountHidden(int account) { return false; } }
class DialogObject { static boolean isChatDialog(long dialogId) { return dialogId<0; } }
class ChatObject {
    static boolean isChannel(TLRPC.Chat chat) { return false; }
    static boolean isNotInChat(TLRPC.Chat chat) { return chat.left; }
    static boolean isCommunity(TLRPC.Chat chat) { return false; }
}
class NotificationsController extends SystemNotificationTest {
    static final NotificationsController[] instances={new NotificationsController(),new NotificationsController()};
    static NotificationsController getInstance(int index) { return instances[index]; }
}

public class SystemNotificationTest {
    static class Queue {
        void postRunnable(Runnable action) { action.run(); }
        void postRunnable(Runnable action,long delay) {}
        void cancelRunnable(Runnable action) {}
    }
    static class Manager {
        Set<Integer> cancelled=new HashSet<>();
        void cancel(String tag,int id) {}
        void cancel(int id) { cancelled.add(id); }
    }
    static class WakeLock { boolean isHeld() { return false; } void release() {} }
    private final Queue notificationsQueue=new Queue();
    private final Manager notificationManager=new Manager();
    private final WakeLock notificationDelayWakelock=new WakeLock();
    private final ArrayList<MessageObject> popupMessages=new ArrayList<>(), popupReplyMessages=new ArrayList<>(),
        pushMessages=new ArrayList<>(), delayedPushMessages=new ArrayList<>();
    private final LongSparseArray<SparseArray<MessageObject>> pushMessagesDict=new LongSparseArray<>();
    private final LongSparseArray<Integer> wearNotificationsIds=new LongSparseArray<>(), oldIdsWear=new LongSparseArray<>();
    private final Set<Long> openedInBubbleDialogs=new HashSet<>();
    final LongSparseArray<Integer> pushDialogs=new LongSparseArray<>();
    private final Set<String> fcmRandomMessagesDict=new HashSet<>(), lastWearNotifiedMessageId=new HashSet<>(),
        pendingVoiceLoads=new HashSet<>(), pendingAvatarLoads=new HashSet<>(), smartNotificationsDialogs=new HashSet<>(),
        pushDialogsOverrideMention=new HashSet<>();
    private final ArrayList<StoryNotification> storyPushMessages=new ArrayList<>();
    private final LongSparseArray<StoryNotification> storyPushMessagesDict=new LongSparseArray<>();
    private int currentAccount, notificationId=1, lastBadgeCount, personalCount, refreshes;
    int total_unread_count;
    boolean showBadgeNumber=true, showBadgeMuted=true, showBadgeMessages;
    private long openedDialogId, openedTopicId;
    private boolean channelGroupsCreated, notifyCheck;
    private final Runnable notificationDelayRunnable=()->{};
    private final Map<Long,Set<Integer>> stored=new HashMap<>();
    private void showOrUpdateNotification(boolean sound) { refreshes++; }
    private SystemNotificationTest getMessagesStorage() { return this; }
    private void deleteStoryPushMessage(long id) { stored.remove(id); }
    private void putStoryPushMessage(StoryNotification item) { stored.put(item.dialogId,Set.copyOf(item.dateByIds.keySet())); }
    private SystemNotificationTest getAccountInstance() { return this; }
    private Object getNotificationsSettings() { return null; }
    private int getNotifyOverride(Object prefs,long did,long topic) { return -1; }
    private MessagesController getMessagesController() { return MessagesController.getInstance(currentAccount); }
    private static NotificationsController getInstance(int index) { return NotificationsController.getInstance(index); }
    private boolean isGlobalNotificationsEnabled(int type) { return type==TYPE_REACTIONS_STORIES; }
    // KEYS
    // TYPES
    // TYPE
    // CLEANUP
    // DISMISS
    // LOAD
    // STORIES
    // IGNORE
    // EXPIRY
    // DIALOG_KEY
    // BADGES
    private int add(long author,boolean story) {
        long dialogId=author;
        DialogKey dialogKey=new DialogKey(story?0:dialogId,0,story);
        // IDS
        // SAVE_ID
        return internalId;
    }
    private String renderedSignature(boolean story,String rendered,String conversationName) {
        DialogKey dialogKey=new DialogKey(story?0:42,0,story);
        int internalId=13,maxId=7;
        String channelId="channel",name="Chat";
        ArrayList<MessageObject> messageObjects=new ArrayList<>(List.of(new MessageObject(maxId,42)));
        if(story&&storyPushMessages.isEmpty())story(42,1,100,Long.MAX_VALUE);
        boolean waitingForPasscode=false,useSummaryNotification=false;
        Object avatarBitmap=null;java.io.File avatarFile=null;
        StringBuilder text=new StringBuilder(rendered);
        SparseArray<String> signatures=new SparseArray<>();
        // SIGNATURE
        return signatures.get(internalId);
    }
    private boolean reaction(MessageObject lastMessageObject, boolean summary) {
        long dialogId=9,dialog_id=9,override_dialog_id=9,topicId=0;
        boolean isChannel=false;
        Object preferences=null;
        if (summary) {
            // SUMMARY_FLAGS
            return value;
        }
        // FLAGS
        return value;
    }
    private void story(long dialog,int id,long date,long expiry) {
        StoryNotification s=storyPushMessagesDict.get(dialog);
        if(s==null) {
            s=new StoryNotification(dialog,"Example",id,date,expiry);
            storyPushMessages.add(s); storyPushMessagesDict.put(dialog,s);
        } else s.dateByIds.put(id,new Pair<>(date,expiry));
        putStoryPushMessage(s);
    }
    private void countStories() {
        int storiesCount=0;
        boolean hidden=false;
        // CHECK_STORIES
        }
        assert hidden && storiesCount==5 : "hidden="+hidden+" stories="+storiesCount;
    }
    void run(String scenario) {
        switch(scenario) {
            case "signature" -> {
                assert !NotificationsHelper.shouldSkipNotify(0,12,"a");
                assert !NotificationsHelper.shouldSkipNotify(0,12,"a") : "unposted notification blocked a retry";
                NotificationsHelper.markPosted(0,12,"a");
                assert NotificationsHelper.shouldSkipNotify(0,12,"a");
                assert !NotificationsHelper.shouldSkipNotify(1,12,"a");
                assert !NotificationsHelper.shouldSkipNotify(0,12,"b");
                NotificationsHelper.markPosted(0,12,null);
                assert !NotificationsHelper.shouldSkipNotify(0,12,"a");
            }
            case "rendered-signature" -> {
                String original=renderedSignature(false,"New message","Chat");
                NotificationsHelper.markPosted(0,13,original);
                assert NotificationsHelper.shouldSkipNotify(0,13,renderedSignature(false,"New message","Chat"))
                        : "Unchanged repost should still be skipped";
                String loaded=renderedSignature(false,"Complete message text","Chat");
                assert !NotificationsHelper.shouldSkipNotify(0,13,loaded)
                        : "Changed rendered text with the same message id was suppressed";
                assert !loaded.contains("Complete message text") : "Signature cache stores raw message content";
                assert !renderedSignature(false,"Aa","Chat").equals(renderedSignature(false,"BB","Chat"))
                        : "Known String.hashCode collision hides replacement content";
                assert !renderedSignature(false,"Same text","Chat (2)").equals(renderedSignature(false,"Same text","Chat (3)"))
                        : "Changed displayed unread count was suppressed";
                String before=renderedSignature(true,"2 new stories","Chat");
                NotificationsHelper.markPosted(0,13,before);
                assert !NotificationsHelper.shouldSkipNotify(0,13,renderedSignature(true,"New story","Chat"))
                        : "Reading an older story left the stale count";
            }
            case "topic-keys", "dialog-keys" -> {
                long topic=scenario.equals("dialog-keys")?0:2;
                String first=getSharedPrefKey(-10000,topic);
                String second=getSharedPrefKey(-14096,topic+1);
                assert !first.equals(second) && second.equals(getSharedPrefKey(-14096,topic+1,true)) : first+" == "+second;
            }
            case "reaction-child", "reaction-summary" -> {
                MessageObject msg=new MessageObject(7,9); msg.isStoryReactionPush=true;
                boolean summary=scenario.endsWith("summary");
                assert reaction(msg,summary) : "story reactions use chat preference";
                msg.isStoryReactionPush=false; msg.isReactionPush=true;
                assert !reaction(msg,summary);
            }
            case "voice-retry" -> {
                pendingVoiceLoads.add("clip"); pendingAvatarLoads.add("avatar");
                didReceivedNotification(NotificationCenter.fileLoadFailed,0,"clip");
                assert pendingVoiceLoads.isEmpty() && pendingAvatarLoads.size()==1 : "voice retry blocked";
                pendingVoiceLoads.add("clip");
                didReceivedNotification(NotificationCenter.fileLoaded,0,"clip");
                didReceivedNotification(NotificationCenter.fileLoaded,0,"clip");
                assert refreshes==1;
            }
            case "logout" -> {
                wearNotificationsIds.put(-300,41); wearNotificationsIds.put(400,42);
                NotificationsHelper.saveWearNotificationIds(0,wearNotificationsIds);
                openedInBubbleDialogs.add(400L); story(8,1,30,Long.MAX_VALUE);
                pendingVoiceLoads.add("clip"); pendingAvatarLoads.add("avatar"); cleanup();
                assert notificationManager.cancelled.equals(Set.of(1,41,42)) : notificationManager.cancelled;
                NotificationsHelper.loadWearNotificationIds(0,wearNotificationsIds);
                assert wearNotificationsIds.size()==0 && storyPushMessages.isEmpty() && storyPushMessagesDict.size()==0;
                assert pendingVoiceLoads.isEmpty() && pendingAvatarLoads.isEmpty();
            }
            case "story-key" -> {
                int story=add(18,true),message=add(18,false);
                assert story!=message && wearNotificationsIds.size()==2 : "story and chat replaced each other";
            }
            case "story-reuse" -> {
                int story=add(18,true);
                NotificationsHelper.saveWearNotificationIds(0,wearNotificationsIds);
                NotificationsHelper.loadWearNotificationIds(0,oldIdsWear); wearNotificationsIds.clear();
                assert story==add(32,true) && oldIdsWear.size()==0 : "active story scheduled for cancellation";
            }
            case "story-read", "story-delete" -> {
                story(8,1,30,Long.MAX_VALUE); story(8,2,40,Long.MAX_VALUE);
                if(scenario.equals("story-read")) processReadStories(8,1); else processDeleteStory(8,1);
                assert Set.of(2).equals(stored.get(8L)) : stored;
                assert refreshes==1 && storyPushMessagesDict.get(8).date==40 : "stale date or missing refresh";
            }
            case "story-read-live", "story-delete-live" -> {
                for(long did:new long[]{8,9}) {
                    MessageObject msg=new MessageObject(3,did); msg.isLiveStoryPush=true;
                    pushMessages.add(msg); delayedPushMessages.add(msg);
                }
                if(scenario.equals("story-read-live")) processReadStories(8,3); else processDeleteStory(8,3);
                assert pushMessages.size()==1 && pushMessages.get(0).getDialogId()==9 : "other peer cleared";
                assert delayedPushMessages.equals(pushMessages);
            }
            case "story-ignore" -> {
                story(8,1,30,Long.MAX_VALUE); story(9,1,40,Long.MAX_VALUE); processIgnoreStories(8);
                assert storyPushMessages.size()==1 && storyPushMessagesDict.get(9)!=null && stored.keySet().equals(Set.of(9L));
            }
            case "story-expiry" -> {
                story(8,1,30,1); story(9,1,40,1); story(9,2,50,Long.MAX_VALUE); checkStoryPushes();
                assert storyPushMessagesDict.get(8)==null && storyPushMessages.size()==1 : "expired story retained";
                assert storyPushMessages.get(0).date==50;
            }
            case "story-count" -> {
                for(int i=1;i<=5;i++) story(i,1,30,Long.MAX_VALUE);
                storyPushMessages.get(4).hidden=true; countStories();
            }
            case "badge-messages", "badge-dialogs" -> {
                MessagesController.getInstance(0).chat.left=true;
                MessagesController.getInstance(1).allDialogs.add(new TLRPC.Dialog());
                getInstance(1).showBadgeMessages=scenario.endsWith("messages");
                assert getTotalAllUnreadCount()==(getInstance(1).showBadgeMessages?3:1) : "wrong account's chat";
            }
            case "restart" -> {
                wearNotificationsIds.put(-12345678910L,123); wearNotificationsIds.put(9,-735);
                NotificationsHelper.saveWearNotificationIds(0,wearNotificationsIds);
                NotificationsHelper.loadWearNotificationIds(1,oldIdsWear); assert oldIdsWear.size()==0;
                NotificationsHelper.loadWearNotificationIds(0,oldIdsWear);
                assert oldIdsWear.get(-12345678910L)==123 && oldIdsWear.get(9)==-735;
            }
            default -> throw new AssertionError(scenario);
        }
    }
    public static void main(String[] args) { new SystemNotificationTest().run(args[0]); }
}
