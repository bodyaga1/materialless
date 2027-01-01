"""Behavioral checks for the actual LiveTransferService state machine, without Android runtime."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
SERVICE = JAVA / "app/exteraless/notifications/LiveTransferService.java"


def class_body(text, signature):
    start = text.index(signature)
    opening = text.index("{", start)
    depth = 1
    end = opening + 1
    while depth:
        depth += (text[end] == "{") - (text[end] == "}")
        end += 1
    return text[start:end]


class LiveUpdatesTest(unittest.TestCase):
    @unittest.skipUnless(shutil.which("javac") and shutil.which("java"), "JDK needed")
    def test_account_operation_progress_and_observer_lifecycle(self):
        service = SERVICE.read_text()
        transfer = class_body(service, "private static final class Transfer")
        session = class_body(service, "private static final class Session")
        java = r'''
import java.util.*;
public class LiveTransferBehavior {
    static Session session;
    static final int STOP_FOREGROUND_REMOVE = 1;
    static class TLRPC { static class Document {} }
    static class MessageObject {}
    static class SystemClock { static long elapsedRealtimeNanos(){return 100;} }
    static class UserConfig {
        static final int MAX_ACCOUNT_COUNT=2;
        static UserConfig[] users={new UserConfig(),new UserConfig()};
        long owner=5;
        static UserConfig getInstance(int a){return users[a];}
        long getClientUserId(){return owner;}
    }
    static class FileLoader {
        static FileLoader[] loaders={new FileLoader(),new FileLoader()};
        Map<String,Object> active=new HashMap<>();
        static FileLoader getInstance(int a){return loaders[a];}
        Object liveTransferOperation(String p,boolean u){return active.get(p+(u?"u":"d"));}
    }
    static class AndroidUtilities {
        static Set<Runnable> tasks=new HashSet<>();
        static void runOnUIThread(Runnable r,long delay){tasks.add(r);}
        static void cancelRunOnUIThread(Runnable r){tasks.remove(r);}
    }
    static class ForegroundDetector {
        interface Listener {void onBecameForeground();void onBecameBackground();}
        static ForegroundDetector singleton=new ForegroundDetector();
        Set<Listener> listeners=new HashSet<>();
        static ForegroundDetector getInstance(){return singleton;}
        void addListener(Listener l){listeners.add(l);}
        void removeListener(Listener l){listeners.remove(l);}
    }
    static class NotificationCenter {
        static final int fileLoadProgressChanged=1,fileUploadProgressChanged=2,fileLoaded=3,fileLoadFailed=4,fileUploaded=5,fileUploadFailed=6;
        interface NotificationCenterDelegate {void didReceivedNotification(int id,int account,Object...args);}
        static NotificationCenter[] centers={new NotificationCenter(),new NotificationCenter()};
        Set<Integer> observers=new HashSet<>();
        static NotificationCenter getInstance(int a){return centers[a];}
        void addObserver(NotificationCenterDelegate d,int event){observers.add(event);}
        void removeObserver(NotificationCenterDelegate d,int event){observers.remove(event);}
    }
    static class FileLog {static void e(Throwable t){}}
    static class LiveUpdates {static boolean enabled(){return true;}}
    static class Context {Object startService(Intent i){return new Object();}}
    static class Intent {Intent(Context c,Class<?> k){}}
    static class ApplicationLoader {static Context applicationContext=new Context();}
    static class LiveTransferService {
        boolean foreground;
        boolean stopped;
        void stopForeground(int mode){foreground=false;}
        void stopSelf(){stopped=true;}
        void publish(Session state){foreground=true;}
    }
''' + transfer + session + r'''
    static void expect(boolean b){if(!b)throw new AssertionError();}
    static Transfer start(int account, boolean upload){
        Object op=new Object();FileLoader.getInstance(account).active.put("same"+(upload?"u":"d"),op);
        Transfer item=new Transfer(account,UserConfig.getInstance(account).owner,"same",new TLRPC.Document(),new MessageObject(),upload,op,100);
        session.add(item);return item;
    }
    public static void main(String[] args){
        session=new Session();Session old=session;long revision=old.revision;
        Transfer a=start(0,false), b=start(1,false), upload=start(0,true);
        expect(old.items.size()==3 && old.revision>revision);
        old.add(a);expect(old.items.size()==3);
        old.didReceivedNotification(1,1,"same",140L,100L);
        expect(a.bytes==0 && b.bytes==100 && upload.bytes==0);
        old.didReceivedNotification(2,0,"same",50L,100L,true);expect(upload.bytes==0);
        old.didReceivedNotification(2,0,"same",50L,100L,false);expect(upload.bytes==50);
        old.didReceivedNotification(1,0,"same",-10L,100L);expect(a.bytes==0);
        revision=old.revision;
        FileLoader.getInstance(0).active.put("samed",new Object());
        old.prune();expect(!a.active() && old.items.size()==2 && old.revision>revision);
        UserConfig.getInstance(1).owner=999;old.prune();expect(old.items.size()==1 && !b.active());
        LiveTransferService svc=new LiveTransferService();old.service=svc;
        FileLoader.getInstance(0).active.remove("sameu");old.didReceivedNotification(5,0,"same");
        expect(session==null && svc.stopped && old.items.isEmpty());
        expect(AndroidUtilities.tasks.isEmpty() && ForegroundDetector.singleton.listeners.isEmpty());
        for(NotificationCenter center:NotificationCenter.centers)expect(center.observers.isEmpty());
        session=new Session();old.refresh();old.finish();expect(session!=null);
        session.finish();expect(session==null);
    }
}
'''
        with tempfile.TemporaryDirectory() as tmp:
            src = Path(tmp) / "LiveTransferBehavior.java"
            src.write_text(java)
            subprocess.run(["javac", str(src)], check=True, capture_output=True, text=True)
            subprocess.run(["java", "-cp", tmp, "LiveTransferBehavior"], check=True, capture_output=True, text=True)

    def test_entry_points_permissions_and_private_action(self):
        manifest = ET.parse(ROOT / "TMessagesProj/src/main/AndroidManifest.xml").getroot()
        ns = "{http://schemas.android.com/apk/res/android}"
        self.assertIn("android.permission.POST_PROMOTED_NOTIFICATIONS", {p.get(ns + "name") for p in manifest.findall("uses-permission")})
        services = {p.get(ns + "name"): p for p in manifest.find("application").findall("service")}
        transfer = services["app.exteraless.notifications.LiveTransferService"]
        self.assertEqual("false", transfer.get(ns + "exported"))
        self.assertEqual("dataSync", transfer.get(ns + "foregroundServiceType"))
        loader = (JAVA / "org/telegram/messenger/FileLoader.java").read_text()
        self.assertIn("putInDownloadsStore", loader[loader.index("private FileLoadOperation loadFileInternal"):loader.index("LiveTransferService.download")])
        self.assertIn("stream == null && cacheType != 10", loader)
        sending = (JAVA / "org/telegram/messenger/SendMessagesHelper.java").read_text()
        self.assertIn("LiveTransferService.upload(currentAccount, obj)", sending[sending.index("void putToUploadingMessages"):])
        live = (JAVA / "app/exteraless/notifications/LiveUpdates.java").read_text()
        self.assertIn("Build.VERSION.SDK_INT < 36", live)
        self.assertIn("BuiltInFeatures.bool(PREF_KEY, false)", live)
        self.assertIn("manager.areNotificationsEnabled()", live)
        self.assertIn("message.isSecretMedia() || message.isEphemeral()", SERVICE.read_text())
        self.assertIn("setAuthenticationRequired(true)", SERVICE.read_text())
        call = (JAVA / "app/exteraless/notifications/LiveCallNotification.java").read_text()
        self.assertIn('intent.getLongExtra("session", -1) != session', call)
        self.assertIn('intent.getIntExtra("account", -1) != account', call)
        self.assertIn("setAuthenticationRequired(true)", call)
        voip = (JAVA / "org/telegram/messenger/voip/VoIPService.java").read_text()
        self.assertIn("liveUpdateBaseNotification = builder.build().clone()", voip)
        self.assertIn("recoverBuilder(this, liveUpdateBaseNotification.clone())", voip)
        location = (JAVA / "org/telegram/messenger/LocationSharingService.java").read_text()
        self.assertIn("setChronometerCountDown(timed)", location)
        self.assertIn("remaining * 1000L", location)
        self.assertIn("setRequestPromotedOngoing(false)", location)
