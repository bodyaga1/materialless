"""Exercise the actual local store and policy with an isolated fake Android/Tg runtime."""
from pathlib import Path
import tempfile
import subprocess
import shutil
import unittest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
PREMIUM = JAVA / "app/exteraless/premium"


class GroupVisualReactionsTest(unittest.TestCase):
    def test_device_store_and_policy(self):
        if not shutil.which("javac"):
            self.skipTest("JDK unavailable")
        source = (PREMIUM / "LocalPremiumReactions.java").read_text()
        methods = [
            "public static boolean canChoose(int account, MessageObject message)",
            "public static boolean canChoose(int account, MessageObject message, long emoji)",
            "public static boolean shouldHandle(",
            "private static boolean allowsGroupEmoji(",
            "private static String groupKey(",
            "private static String groupIdentity(",
            "public static int toggleGroup(",
        ]
        files = {
            "app/exteraless/premium/GroupVisualReactions.java": (PREMIUM / "GroupVisualReactions.java").read_text(),
            "app/exteraless/premium/LocalPremiumReactions.java": """
package app.exteraless.premium;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import tw.nekomimi.nekogram.NekoConfig;
public class LocalPremiumReactions {
    private static String key(int account, MessageObject m) { return m != null && m.getDialogId() > 0 ? "dm" : null; }
    private static boolean hasTelegramEmoji(TLRPC.TL_messageReactions reactions, long emoji) {
        return reactions != null && reactions.emoji == emoji;
    }
""" + "\n".join(java_block(source, method) for method in methods) + "\n}",
            "org/telegram/tgnet/TLRPC.java": """
package org.telegram.tgnet;
import java.util.ArrayList;
public class TLRPC {
    public static class Message { public int date=222; public boolean noforwards; public TL_messageReactions reactions; }
    public static class TL_message extends Message {}
    public static class TL_messageReactions { public long emoji; }
    public static class Chat { public boolean blocked, kicked, mono, canReact=true; }
    public static class ChatFull { public ChatReactions available_reactions; }
    public static class ChatReactions {}
    public static class TL_chatReactionsAll extends ChatReactions { public boolean allow_custom=true; }
    public static class TL_chatReactionsSome extends ChatReactions { public ArrayList<Reaction> reactions=new ArrayList<>(); }
    public static class TL_chatReactionsNone extends ChatReactions {}
    public static class Reaction {}
    public static class TL_reactionCustomEmoji extends Reaction { public long document_id; }
}
""",
            "org/telegram/messenger/ApplicationLoader.java": """
package org.telegram.messenger;
import java.io.File;
public class ApplicationLoader {
    public static final ApplicationLoader applicationContext=new ApplicationLoader();
    public File getNoBackupFilesDir(){return new File(System.getProperty("user.dir"));}
}
""",
            "android/util/AtomicFile.java": """
package android.util;
import java.io.*;
import java.nio.file.*;
public class AtomicFile {
    private final File file;
    public AtomicFile(File file){this.file=file;}
    public byte[] readFully() throws IOException {return Files.readAllBytes(file.toPath());}
    public FileOutputStream startWrite() throws IOException {return new FileOutputStream(file);}
    public void finishWrite(FileOutputStream s) throws IOException {s.close();}
    public void failWrite(FileOutputStream s) {try{s.close();}catch(IOException ignored){}}
}
""",
            "org/telegram/messenger/UserConfig.java": """
package org.telegram.messenger;
public class UserConfig {
    private static final UserConfig[] items={new UserConfig(),new UserConfig()};
    public static UserConfig getInstance(int a){return items[a];}
    public long owner=1;
    public boolean premium;
    public long getClientUserId(){return owner;}
    public boolean isPremium(){return premium;}
}
""",
            "org/telegram/messenger/MessagesController.java": """
package org.telegram.messenger;
import org.telegram.tgnet.TLRPC;
public class MessagesController {
    private static final MessagesController singleton=new MessagesController();
    public static MessagesController getInstance(int a){return singleton;}
    public final TLRPC.Chat chat=new TLRPC.Chat();
    public final TLRPC.ChatFull full=new TLRPC.ChatFull();
    public boolean frozen, protectedPeer;
    public TLRPC.Chat getChat(long id){return chat;}
    public TLRPC.ChatFull getChatFull(long id){return full;}
    public boolean isFrozen(){return frozen;}
    public boolean isPeerNoForwards(long peer){return protectedPeer;}
}
""",
            "org/telegram/messenger/MessageObject.java": """
package org.telegram.messenger;
import org.telegram.tgnet.TLRPC;
public class MessageObject {
    public TLRPC.Message messageOwner=new TLRPC.TL_message();
    public int currentAccount, id=7;
    public long dialog=-123;
    public boolean scheduled, secretMedia, secret, deleted, forwarded, unavailable;
    public int getId(){return id;}
    public long getDialogId(){return dialog;}
    public boolean isReactionsAvailable(){return !unavailable;}
    public boolean isSecretMedia(){return secretMedia;}
    public boolean isSecret(){return secret;}
    public boolean isAyuDeleted(){return deleted;}
    public boolean isForwardedChannelPost(){return forwarded;}
}
""",
            "org/telegram/messenger/ChatObject.java": """
package org.telegram.messenger;
import org.telegram.tgnet.TLRPC;
public class ChatObject {
    public static final int ACTION_SEND_REACTIONS=26;
    public static boolean isInChat(TLRPC.Chat c){return c!=null&&!c.blocked;}
    public static boolean isKickedFromChat(TLRPC.Chat c){return c.kicked;}
    public static boolean isMonoForum(TLRPC.Chat c){return c.mono;}
    public static boolean canUserDoAction(TLRPC.Chat c,int action){return c.canReact;}
}
""",
            "tw/nekomimi/nekogram/NekoConfig.java": """
package tw.nekomimi.nekogram;
public class NekoConfig {
    public static final NekoConfig localPremium=new NekoConfig();
    public boolean enabled=true;
    public boolean Bool(){return enabled;}
}
""",
            "app/exteraless/premium/Harness.java": """
package app.exteraless.premium;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import tw.nekomimi.nekogram.NekoConfig;
public class Harness {
    static void ok(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) throws Exception {
        MessageObject m=new MessageObject();
        MessagesController c=MessagesController.getInstance(0);
        TLRPC.TL_chatReactionsAll all=new TLRPC.TL_chatReactionsAll();
        c.full.available_reactions=all;
        if(args.length>0){
            ok(GroupVisualReactions.get(1,"-123:7:222")==98765432123456789L);
            ok(GroupVisualReactions.get(2,"-123:7:222")==0);
            ok(LocalPremiumReactions.toggleGroup(0,m,98765432123456789L)==0);
            ok(GroupVisualReactions.get(1,"-123:7:222")==0);
            return;
        }
        ok(LocalPremiumReactions.canChoose(0,m));
        ok(LocalPremiumReactions.shouldHandle(0,m,111));
        ok(LocalPremiumReactions.toggleGroup(0,m,111)==1);
        ok(LocalPremiumReactions.toggleGroup(0,m,111)==0);
        ok(LocalPremiumReactions.toggleGroup(0,m,333)==1);
        ok(LocalPremiumReactions.toggleGroup(0,m,98765432123456789L)==1);
        ok(GroupVisualReactions.get(1,"-123:7:222")==98765432123456789L);
        UserConfig.getInstance(1).owner=2;
        ok(!LocalPremiumReactions.canChoose(1,m)); // message object belongs to first account
        m.currentAccount=1;
        ok(LocalPremiumReactions.canChoose(1,m));
        ok(GroupVisualReactions.get(2,"-123:7:222")==0);
        m.currentAccount=0;
        all.allow_custom=false;
        ok(!LocalPremiumReactions.canChoose(0,m));
        ok(LocalPremiumReactions.toggleGroup(0,m,111)==-1);
        all.allow_custom=true;
        TLRPC.TL_chatReactionsSome some=new TLRPC.TL_chatReactionsSome();
        TLRPC.TL_reactionCustomEmoji item=new TLRPC.TL_reactionCustomEmoji();
        item.document_id=111;some.reactions.add(item);c.full.available_reactions=some;
        ok(LocalPremiumReactions.canChoose(0,m,111));
        ok(!LocalPremiumReactions.canChoose(0,m,112));
        c.full.available_reactions=new TLRPC.TL_chatReactionsNone();
        ok(!LocalPremiumReactions.canChoose(0,m));
        c.full.available_reactions=null;
        ok(!LocalPremiumReactions.canChoose(0,m));
        c.full.available_reactions=all;
        m.secret=true;ok(!LocalPremiumReactions.canChoose(0,m));m.secret=false;
        m.secretMedia=true;ok(!LocalPremiumReactions.canChoose(0,m));m.secretMedia=false;
        m.deleted=true;ok(!LocalPremiumReactions.canChoose(0,m));m.deleted=false;
        m.forwarded=true;ok(!LocalPremiumReactions.canChoose(0,m));m.forwarded=false;
        m.scheduled=true;ok(!LocalPremiumReactions.canChoose(0,m));m.scheduled=false;
        m.unavailable=true;ok(!LocalPremiumReactions.canChoose(0,m));m.unavailable=false;
        m.id=-1;ok(!LocalPremiumReactions.canChoose(0,m));m.id=7;
        c.frozen=true;ok(!LocalPremiumReactions.canChoose(0,m));c.frozen=false;
        c.protectedPeer=true;ok(!LocalPremiumReactions.canChoose(0,m));c.protectedPeer=false;
        m.messageOwner.noforwards=true;ok(!LocalPremiumReactions.canChoose(0,m));m.messageOwner.noforwards=false;
        c.chat.blocked=true;ok(!LocalPremiumReactions.canChoose(0,m));c.chat.blocked=false;
        c.chat.kicked=true;ok(!LocalPremiumReactions.canChoose(0,m));c.chat.kicked=false;
        c.chat.mono=true;ok(!LocalPremiumReactions.canChoose(0,m));c.chat.mono=false;
        c.chat.canReact=false;ok(!LocalPremiumReactions.canChoose(0,m));c.chat.canReact=true;
        NekoConfig.localPremium.enabled=false;ok(!LocalPremiumReactions.canChoose(0,m));NekoConfig.localPremium.enabled=true;
        UserConfig.getInstance(0).premium=true;ok(!LocalPremiumReactions.canChoose(0,m));UserConfig.getInstance(0).premium=false;
        m.messageOwner.reactions=new TLRPC.TL_messageReactions();m.messageOwner.reactions.emoji=111;
        ok(!LocalPremiumReactions.shouldHandle(0,m,111)); // native reaction takes precedence
        m.dialog=123;ok(LocalPremiumReactions.shouldHandle(0,m,111)); // private path unchanged
        ok(LocalPremiumReactions.toggleGroup(0,m,111)==-1);
        for(int i=0;i<513;i++)ok(GroupVisualReactions.toggle(3,"key"+i,111)==1);
        ok(GroupVisualReactions.get(3,"key0")==0);
        ok(GroupVisualReactions.get(3,"key512")==111);
    }
}
""",
        }
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            for name, contents in files.items():
                target = directory / name
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_text(contents)
            subprocess.run(["javac", "-d", tmp] + [str(directory / f) for f in files], cwd=tmp, check=True)
            main = "app.exteraless.premium.Harness"
            subprocess.run(["java", "-cp", tmp, main], cwd=tmp, check=True)
            subprocess.run(["java", "-cp", tmp, main, "restart"], cwd=tmp, check=True)

    def test_routes_do_not_send_group_reaction_to_worker_or_telegram(self):
        source = (PREMIUM / "LocalPremiumReactions.java").read_text()
        ui = (JAVA / "org/telegram/ui/ChatActivity.java").read_text()
        group = java_block(source, "public static int toggleGroup(")
        self.assertIn("GroupVisualReactions.toggle", group)
        self.assertNotIn("SharedLocalPremium", group)
        refresh = java_block(source, "public static void refresh(")
        self.assertLess(refresh.index("!supportsPeer(account, peer)"), refresh.index("SharedLocalPremium.requestReactions"))
        toggle = java_block(ui, "private void toggleLocalPremiumReaction(")
        self.assertLess(toggle.index("LocalPremiumReactions.toggleGroup"), toggle.index("!SharedLocalPremium.hasGiftSession"))
        self.assertLess(toggle.index("return;", toggle.index("updateMessageAnimated")), toggle.index("!SharedLocalPremium.hasGiftSession"))
        self.assertIn("MateriallessGroupReactionLocalOnly", toggle)
        self.assertIn("getNoBackupFilesDir", (PREMIUM / "GroupVisualReactions.java").read_text())
        self.assertIn("!supportsPeer(account, message.getDialogId())", java_block(source, "private static String key("))


if __name__ == "__main__":
    unittest.main()
