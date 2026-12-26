"""Compile Nagram Kotlin helpers and execute their account-sensitive call sites."""
import os
import subprocess
from pathlib import Path

import pytest

from kotlin_harness import cached_jar, kotlin_toolchain

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"


@pytest.fixture(scope="module")
def nagram_classes(tmp_path_factory):
    cache, dependencies, stdlib = kotlin_toolchain()
    gson = cached_jar(cache, "com.google.code.gson", "gson")
    if not gson:
        pytest.skip("Gson from the project Gradle cache required")
    output = tmp_path_factory.mktemp("nagram-accounts")
    stubs = {
        "android/content/SharedPreferences.java": """package android.content;
public class SharedPreferences {
    public final java.util.Map<String,String> values=new java.util.HashMap<>();
    public String getString(String key,String fallback){return values.getOrDefault(key,fallback);}
    public boolean contains(String key){return values.containsKey(key);}
    public Editor edit(){return new Editor();}
    public class Editor {
        public Editor putString(String key,String value){values.put(key,value);return this;}
        public void apply(){}
    }
}""",
        "android/text/TextUtils.java": """package android.text;
public class TextUtils {public static boolean isEmpty(CharSequence s){return s==null||s.length()==0;}}""",
        "org/telegram/messenger/UserConfig.java": """package org.telegram.messenger;
public class UserConfig {
    public static int selectedAccount;
    public static final int MAX_ACCOUNT_COUNT=2;
    static final UserConfig[] instances={new UserConfig(100),new UserConfig(200)};
    public long owner;
    UserConfig(long owner){this.owner=owner;}
    public static UserConfig getInstance(int account){return instances[account];}
    public long getClientUserId(){return owner;}
    public boolean isClientActivated(){return owner!=0;}
    public boolean isPremiumOrLocal(){return true;}
}""",
        "org/telegram/messenger/AndroidUtilities.java": """package org.telegram.messenger;
public class AndroidUtilities {
    public static final java.util.ArrayDeque<Runnable> ui=new java.util.ArrayDeque<>(),delayed=new java.util.ArrayDeque<>();
    public static void runOnUIThread(Runnable action){ui.add(action);}
    public static void runOnUIThread(Runnable action,long delay){delayed.add(action);}
    public static void drainUI(){while(!ui.isEmpty())ui.remove().run();}
    public static void drainDelayed(){while(!delayed.isEmpty())delayed.remove().run();}
}""",
        "org/telegram/messenger/NotificationCenter.java": """package org.telegram.messenger;
public class NotificationCenter {
    public static final int customStickerCreated=1;
    static final NotificationCenter[] instances={new NotificationCenter(),new NotificationCenter()};
    public int events;
    public static NotificationCenter getInstance(int account){return instances[account];}
    public void postNotificationNameOnUIThread(int id,Object...args){events++;}
}""",
        "org/telegram/messenger/MediaDataController.java": """package org.telegram.messenger;
import org.telegram.tgnet.TLRPC;
public class MediaDataController {
    static final MediaDataController[] instances={new MediaDataController(),new MediaDataController()};
    public int toggles;
    public static MediaDataController getInstance(int account){return instances[account];}
    public static TLRPC.TL_inputStickerSetItem getInputStickerSetItem(TLRPC.Document d,String emoji){return new TLRPC.TL_inputStickerSetItem();}
    public void toggleStickerSet(Object c,TLRPC.TL_messages_stickerSet set,int type,Object fragment,boolean a,boolean b){toggles++;}
}""",
        "org/telegram/messenger/MessageObject.java": """package org.telegram.messenger;
public class MessageObject {public static String findAnimatedEmojiEmoticon(Object doc,String fallback,int account){return fallback;}}""",
        "org/telegram/tgnet/TLObject.java": "package org.telegram.tgnet;public class TLObject {}",
        "org/telegram/tgnet/RequestDelegate.java": """package org.telegram.tgnet;
public interface RequestDelegate {void run(TLObject response,TLRPC.TL_error error);}""",
        "org/telegram/tgnet/TLRPC.java": """package org.telegram.tgnet;
public class TLRPC {
    public static class User {public long id;public User(long id){this.id=id;}}
    public static class Document {}
    public static class TL_inputStickerSetItem {}
    public static class TL_inputUserSelf {}
    public static class TL_error {}
    public static class TL_messages_stickerSet extends TLObject {public java.util.ArrayList<Document> documents=new java.util.ArrayList<>();}
    public static class TL_stickers_createStickerSet extends TLObject {
        public TL_inputUserSelf user_id;public String title,short_name;
        public java.util.ArrayList<TL_inputStickerSetItem> stickers=new java.util.ArrayList<>();
    }
    public static class EmojiStatus {}
    public static class TL_emojiStatusEmpty extends EmojiStatus {}
    public static class TL_emojiStatus extends EmojiStatus {public long document_id;public int flags,until;}
    public static class TL_emojiStatusCollectible extends EmojiStatus {public long document_id;public int flags,until;}
}""",
        "org/telegram/tgnet/ConnectionsManager.java": """package org.telegram.tgnet;
public class ConnectionsManager {
    static final ConnectionsManager[] instances={new ConnectionsManager(),new ConnectionsManager()};
    public final java.util.ArrayList<TLObject> requests=new java.util.ArrayList<>();
    public RequestDelegate callback;
    public static ConnectionsManager getInstance(int account){return instances[account];}
    public int sendRequest(TLObject request,RequestDelegate callback){requests.add(request);this.callback=callback;return 1;}
}""",
        "org/telegram/ui/Components/BulletinFactory.java": """package org.telegram.ui.Components;
public class BulletinFactory {public static int errors;public static void showError(Object error){errors++;}}""",
        "app/exteraless/premium/SharedLocalPremium.java": """package app.exteraless.premium;
public class SharedLocalPremium {
    public static final int[] changes = new int[2];
    public static void appearanceChanged(int account){changes[account]++;}
}""",
        "tw/nekomimi/nekogram/NekoConfig.java": """package tw.nekomimi.nekogram;
public class NekoConfig {public static final Config localPremium=new Config();
    public static class Config {public boolean enabled=true;public boolean Bool(){return enabled;}}
}""",
        "xyz/nextalone/nagram/NaConfig.java": """package xyz.nextalone.nagram;
public class NaConfig {
    static final android.content.SharedPreferences preferences=new android.content.SharedPreferences();
    public static final Config useLocalQuoteColorData=new Config(),useLocalEmojiStatusData=new Config();
    public static android.content.SharedPreferences getPreferences(){return preferences;}
    public static class Config {public String value="";public String String(){return value;}}
}""",
    }
    java_files = []
    for name, content in stubs.items():
        path = output / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
        java_files.append(path)
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(output), *(str(p) for p in java_files)], check=True)
    extension = output / "Preferences.kt"
    extension.write_text("""package androidx.core.content
fun android.content.SharedPreferences.edit(action: android.content.SharedPreferences.Editor.() -> Unit) {
    val editor = edit(); editor.action(); editor.apply()
}
""", encoding="utf-8")
    compile_classpath = os.pathsep.join(map(str, [output, stdlib, gson]))
    helpers = MAIN / "kotlin/xyz/nextalone/nagram/helper"
    subprocess.run(["java", "-cp", os.pathsep.join(map(str, dependencies)),
                    "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect",
                    "-classpath", compile_classpath, "-d", str(output), str(extension),
                    *(str(helpers / name) for name in ("StickerSetHelper.kt", "LocalPeerColorHelper.kt", "LocalPremiumStatusHelper.kt"))], check=True)
    color = (MAIN / "java/org/telegram/ui/PeerColorActivity.java").read_text(encoding="utf-8")
    status = (MAIN / "java/org/telegram/messenger/MessagesController.java").read_text(encoding="utf-8")
    sticker = (MAIN / "java/org/telegram/ui/Components/StickersAlert.java").read_text(encoding="utf-8")
    color_start = color.index("    private void apply() {")
    color_call = color[color_start:color.index("            final TLRPC.User me =", color_start)]
    color_call = color_call.replace("private void apply()", "void applyColor()") + "        }\n    }\n"
    color_owner = next((line.strip() for line in color.splitlines() if "localColorOwnerId = getUserConfig()" in line), "")
    status_call = next(line.strip() for line in status.splitlines() if "LocalPremiumStatusHelper.apply(" in line)
    sticker_call = sticker.split("} else if (id == menu_copy_sticker_set) {", 1)[1].split("} else if (id == menu_user_profile)", 1)[0]
    harness = (ROOT / "tests/nagram/NagramAccountTest.java").read_text(encoding="utf-8")
    path = output / "NagramAccountTest.java"
    path.write_text(harness.replace("// COLOR_CALL", color_call).replace("// INIT_COLOR_OWNER", color_owner).replace("// STATUS_CALL", status_call)
                   .replace("// STICKER_CALL", sticker_call), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-cp", compile_classpath, "-d", str(output), str(path)], check=True)
    return compile_classpath


@pytest.mark.parametrize("scenario", [
    "sticker-active", "sticker-switched", "sticker-owner-response", "sticker-owner-ui",
    "sticker-owner-delayed", "sticker-logout", "sticker-error", "sticker-error-owner",
    "prompt-switched", "prompt-owner-title", "prompt-owner-submit", "color-switched",
    "status-switched", "status-clear-legacy", "status-empty-legacy", "status-legacy-migration",
    "color-legacy-api", "status-legacy-api", "local-disabled", "local-logout",
    "status-expired", "status-empty-persisted", "status-collectible",
    "status-stored-disabled", "status-stored-expired", "status-stored-after-toggle",
    "color-owner", "color-finished",
])
def test_nagram_helpers_keep_the_source_account_and_owner(nagram_classes, scenario):
    subprocess.run(["java", "-cp", nagram_classes, "NagramAccountTest", scenario], check=True)
