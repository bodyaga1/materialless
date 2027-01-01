"""Run the production ghost interceptor with queued callbacks and two owners."""
import shutil
import subprocess
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"


@pytest.fixture(scope="module")
def ghost_classes(tmp_path_factory):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    destination = tmp_path_factory.mktemp("ayu-ghost")
    requests = [
        "TL_messages_setTyping", "TL_messages_readHistory", "TL_messages_readDiscussion",
        "TL_messages_readMessageContents", "TL_channels_readMessageContents", "TL_channels_readHistory",
        "TL_messages_getMessagesViews", "TL_messages_sendMessage", "TL_messages_sendMedia",
        "TL_messages_sendMultiMedia", "TL_messages_forwardMessages", "TL_messages_sendInlineBotResult",
        "TL_messages_sendScheduledMessages", "TL_messages_editMessage", "TL_messages_sendEncrypted",
        "TL_messages_sendEncryptedFile", "TL_messages_sendEncryptedMultiMedia", "TL_messages_sendEncryptedService",
    ]
    stubs = {
        "org/telegram/messenger/UserConfig.java": """package org.telegram.messenger;
public class UserConfig {
    public static int selectedAccount;
    public static final int MAX_ACCOUNT_COUNT=2;
    public static final long[] users={100,200};
    private int account;
    public static UserConfig getInstance(int account){UserConfig c=new UserConfig();c.account=account;return c;}
    public long getClientUserId(){return users[account];}
}""",
        "org/telegram/messenger/Utilities.java": """package org.telegram.messenger;
public class Utilities {
    public static final Queue globalQueue=new Queue(),stageQueue=new Queue();
    public static class Queue {
        final java.util.ArrayDeque<Runnable> pending=new java.util.ArrayDeque<>();
        public void postRunnable(Runnable action){pending.add(action);}
        public void postRunnable(Runnable action,long delay){pending.add(action);}
        public void drain(){while(!pending.isEmpty())pending.remove().run();}
    }
}""",
        "org/telegram/messenger/FileLog.java": """package org.telegram.messenger;
public class FileLog {public static void d(String s){} public static void e(Exception e){throw new AssertionError(e);}}""",
        "org/telegram/messenger/DialogObject.java": """package org.telegram.messenger;
public class DialogObject {public static int getEncryptedChatId(long id){return (int)(id>>>32);}}""",
        "org/telegram/messenger/MessagesController.java": """package org.telegram.messenger;
import org.telegram.tgnet.TLRPC;
public class MessagesController {
    static final MessagesController[] instances={new MessagesController(),new MessagesController()};
    public int differences;
    public static MessagesController getInstance(int account){return instances[account];}
    public void processNewDifferenceParams(int a,int b,int c,int d){differences++;}
    public TLRPC.EncryptedChat getEncryptedChat(int id){return null;}
    public TLRPC.InputPeer getInputPeer(TLRPC.InputPeer peer){return peer;}
    public static TLRPC.InputChannel getInputChannel(TLRPC.InputPeer peer){return new TLRPC.InputChannel();}
}""",
        "org/telegram/messenger/MessagesStorage.java": """package org.telegram.messenger;
public class MessagesStorage {
    static final MessagesStorage[] instances={new MessagesStorage(),new MessagesStorage()};
    public final Utilities.Queue queue=new Utilities.Queue();
    public int lookups;
    public static MessagesStorage getInstance(int account){return instances[account];}
    public Utilities.Queue getStorageQueue(){return queue;}
    public void getDialogMaxMessageId(long dialog,java.util.function.Consumer<Integer> callback){lookups++;callback.accept(77);}
}""",
        "org/telegram/messenger/MessageObject.java": """package org.telegram.messenger;
import org.telegram.tgnet.TLRPC;
public class MessageObject {
    public int currentAccount;
    public TLRPC.Message messageOwner=new TLRPC.Message();
    public int getId(){return 77;}public long getDialogId(){return 42;}
    public boolean isVoice(){return false;}public boolean isRoundVideo(){return false;}
}""",
        "org/telegram/tgnet/TLObject.java": "package org.telegram.tgnet;public class TLObject {}",
        "org/telegram/tgnet/RequestDelegate.java": """package org.telegram.tgnet;
public interface RequestDelegate {void run(TLObject response,TLRPC.TL_error error);}""",
        "org/telegram/tgnet/ConnectionsManager.java": """package org.telegram.tgnet;
public class ConnectionsManager {
    static final ConnectionsManager[] instances={new ConnectionsManager(),new ConnectionsManager()};
    public final java.util.ArrayList<TLObject> requests=new java.util.ArrayList<>();
    public final java.util.ArrayList<RequestDelegate> callbacks=new java.util.ArrayList<>();
    public static ConnectionsManager getInstance(int account){return instances[account];}
    public int sendRequest(TLObject request,RequestDelegate callback){requests.add(request);callbacks.add(callback);return 1;}
    public int getCurrentTime(){return 1000;}
}""",
        "org/telegram/tgnet/TLRPC.java": """package org.telegram.tgnet;
public class TLRPC {
    public static class InputPeer {public long chat_id,channel_id,user_id;}
    public static class TL_inputPeerChannel extends InputPeer {}
    public static class InputChannel {public long channel_id;}
    public static class TL_inputEncryptedChat {public int chat_id;public long access_hash;}
    public static class EncryptedChat {public int id;public long access_hash;}
    public static class Message {public int date;public InputPeer peer_id=new InputPeer();}
    public static class TL_error {}
    public static class TL_messages_affectedMessages extends TLObject {public int pts,pts_count;}
    public static class Request extends TLObject {
        public InputPeer peer,to_peer;
        public InputChannel channel;
        public int max_id,max_date,schedule_date;
        public boolean increment;
        public java.util.ArrayList<Integer> id=new java.util.ArrayList<>();
    }
    public static class TL_messages_readEncryptedHistory extends TLObject {public TL_inputEncryptedChat peer;public int max_date;}
    public static class TL_messages_setEncryptedTyping extends TLObject {public TL_inputEncryptedChat peer;}
""" + "\n".join(f"    public static class {name} extends Request {{}}" for name in requests) + "\n}",
        "org/telegram/tgnet/tl/TL_account.java": """package org.telegram.tgnet.tl;
public class TL_account {public static class updateStatus extends org.telegram.tgnet.TLObject {public boolean offline;}}""",
        "org/telegram/tgnet/tl/TL_stories.java": """package org.telegram.tgnet.tl;
public class TL_stories {
    public static class TL_stories_readStories extends org.telegram.tgnet.TLRPC.Request {}
    public static class TL_stories_incrementStoryViews extends org.telegram.tgnet.TLRPC.Request {}
    public static class StoryItem {public long dialogId;}
    public static class PeerStories {}
}""",
        "org/telegram/ui/ActionBar/AlertDialog.java": """package org.telegram.ui.ActionBar;
public class AlertDialog {
    public static Builder last;
    public interface Choice {void choose(Object dialog,int which);}
    public interface Dismiss {void dismiss(Object dialog);}
    public static class Builder {
        Choice choice; Dismiss dismiss;
        public Builder(Object context){}
        public Builder setTitle(String title){return this;}
        public Builder setItems(CharSequence[] labels,Choice callback){choice=callback;return this;}
        public Builder setNegativeButton(String label,Choice callback){return this;}
        public Builder setOnDismissListener(Dismiss callback){dismiss=callback;return this;}
        public void show(){last=this;}
        public void choose(int index){try{choice.choose(this,index);}finally{dismiss.dismiss(this);}}
        public void cancel(){dismiss.dismiss(this);}
    }
}""",
        "app/exteraless/features/BuiltInFeatures.java": """package app.exteraless.features;
public class BuiltInFeatures {
    public static boolean material;
    public static boolean expressiveSettings(){return material;}
}""",
        "app/exteraless/settingslist/ExpressiveActionSheet.java": """package app.exteraless.settingslist;
import java.util.ArrayList;
public class ExpressiveActionSheet {
    public static ExpressiveActionSheet last;
    public interface Hide {void hidden(Object dialog);}
    ArrayList<Runnable> actions=new ArrayList<>();
    Hide hide;
    boolean dismissed;
    public ExpressiveActionSheet(Object context,Object provider,CharSequence title){}
    public void addCenteredChoice(CharSequence title,boolean primary,boolean textOnly,Runnable action){actions.add(action);}
    public void setOnHideListener(Hide listener){hide=listener;}
    public void show(){last=this;}
    public void choose(int index){if(dismissed)return; try{Runnable action=actions.get(index);if(action!=null)action.run();}finally{cancel();}}
    public void cancel(){if(dismissed)return;dismissed=true;hide.hidden(this);}
}""",
        "org/telegram/messenger/LocaleController.java": """package org.telegram.messenger;
public class LocaleController {public static String getString(int id){return "text";}}""",
        "org/telegram/messenger/R.java": """package org.telegram.messenger;
public class R {public static class string {
    public static int AskBeforeOpeningStoryTitle=1,AskBeforeOpeningStoryGhost=2,AskBeforeOpeningStoryNormal=3,Cancel=4;
}}""",
        "xyz/nextalone/nagram/NaConfig.java": """package xyz.nextalone.nagram;
public class NaConfig {
    public static final NaConfig INSTANCE=new NaConfig();
    private final tw.nekomimi.nekogram.NekoConfig.Config ghostSchedule=new tw.nekomimi.nekogram.NekoConfig.Config();
    public tw.nekomimi.nekogram.NekoConfig.Config getGhostScheduledSend(){return ghostSchedule;}
    public tw.nekomimi.nekogram.NekoConfig.Config getAskBeforeOpeningStory(){
        tw.nekomimi.nekogram.NekoConfig.Config c=new tw.nekomimi.nekogram.NekoConfig.Config();c.value=true;return c;
    }
}""",
        "tw/nekomimi/nekogram/NekoConfig.java": """package tw.nekomimi.nekogram;
public class NekoConfig {
    public static final Config sendReadMessagePackets=new Config(),sendUploadProgress=new Config(),
        sendReadStoriesPackets=new Config(),sendOnlinePackets=new Config(),markReadAfterSend=new Config(),
        sendOfflinePacketAfterOnline=new Config();
    public static class Config {public boolean value;public boolean Bool(){return value;}}
}""",
        "com/radolyn/ayugram/utils/AyuGhostPreferences.java": """package com.radolyn.ayugram.utils;
public class AyuGhostPreferences {
    public static boolean readExcluded;
    public static boolean getGhostModeReadExclusion(int account, Long id){return readExcluded;}
    public static boolean getGhostModeTypingExclusion(int account, Long id){return false;}
}""",
        "android/util/LongSparseArray.java": """package android.util;
public class LongSparseArray<T> {
    final java.util.Map<Long,T> data=new java.util.HashMap<>();
    public T get(long key){return data.get(key);}public void put(long key,T value){data.put(key,value);}
    public void remove(long key){data.remove(key);}
}""",
    }
    files = []
    for name, content in stubs.items():
        path = destination / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
        files.append(path)
    viewer = (JAVA / "org/telegram/ui/Stories/StoryViewer.java").read_text(encoding="utf-8")
    fields = viewer[viewer.index("    private boolean storyAskPassed;"):viewer.index("    public StoriesViewPager storiesViewPager;")]
    opening = viewer[viewer.index("        if (!isContextSafe(context)) {", viewer.index("    public void open(int account, Context context, TL_stories.StoryItem storyItem, ArrayList<Long>")):]
    opening = opening[:opening.index("        if (openCloseAnimator != null) {")]
    methods = viewer[viewer.index("    private boolean shouldAskBeforeOpening("):viewer.index("    public void close(boolean backAnimation)")]
    harness = (ROOT / "tests/ayu/StoryGhostSessionTest.java").read_text(encoding="utf-8")
    story_test = destination / "StoryGhostSessionTest.java"
    story_test.write_text(harness.replace("// PRODUCTION_FIELDS", fields)
                         .replace("// PRODUCTION_OPEN", opening)
                         .replace("// PRODUCTION_METHODS", methods), encoding="utf-8")
    production = JAVA / "com/radolyn/ayugram/utils"
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(destination),
                    *(str(path) for path in files),
                    *(str(production / name) for name in ("AyuState.java", "AyuStateVariable.java", "AyuGhostUtils.java")),
                    str(ROOT / "tests/ayu/GhostAccountTest.java"), str(story_test)], check=True)
    return destination


@pytest.mark.parametrize("scenario", ["schedule", "read-flag", "selection-flag", "manual-read", "manual-read-owner",
                                      "message-read", "message-read-owner",
                                      "read-after-send", "read-after-send-owner", "offline", "offline-owner"])
def test_ghost_actions_keep_the_original_account_and_owner(ghost_classes, scenario):
    subprocess.run(["java", "-cp", str(ghost_classes), "GhostAccountTest", scenario], check=True)


@pytest.mark.parametrize("scenario", [
    "active", "accounts", "two-viewers", "close-twice", "normal", "cancel",
    "failed-open", "exception", "owner-change", "prompt-owner", "prompt-context",
    "logged-out", "legacy", "read-exclusion", "prompt-fragment", "normal-owner", "parallel-prompts", "cancel-then-choice",
])
@pytest.mark.parametrize("material", [False, True])
def test_story_ghost_sessions_belong_to_the_viewer_account_and_owner(ghost_classes, scenario, material):
    subprocess.run(["java", "-cp", str(ghost_classes), "StoryGhostSessionTest", scenario, str(material).lower()], check=True)
