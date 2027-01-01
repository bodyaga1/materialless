"""Drive the real News translator across closed fragments and reused Android account slots."""
import shutil
import subprocess
from pathlib import Path
import pytest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "TMessagesProj/src/main/java"

@pytest.fixture(scope="module")
def news_session(tmp_path_factory):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    out = tmp_path_factory.mktemp("news-session")
    real = (SRC / "org/telegram/ui/NewsTranslator.java").read_text()
    real = "\n".join(l for l in real.splitlines() if not l.startswith(("package ", "import org.telegram.", "import android.")))
    (out / "NewsTranslator.java").write_text(real)
    (out / "NewsSession.java").write_text('''
import java.util.*;
import java.io.*;

class TextUtils {
    static boolean isEmpty(String s) {return s==null||s.isEmpty();}
    static boolean equals(String a,String b){return Objects.equals(a,b);}
}
class FileLog {static void d(String s){} static void e(Exception e){throw new AssertionError(e);}}
class UserConfig {
    static final int MAX_ACCOUNT_COUNT=4;
    static final UserConfig test=new UserConfig();
    static class AccountSession {final long userId;AccountSession(long id){userId=id;}}
    AccountSession session=new AccountSession(100);
    AccountSession getAccountSession(){return session;}boolean matchesAccountSession(AccountSession expected){return expected==session&&session.userId>0;}
    static UserConfig getInstance(int a){return test;}

    boolean isPremium(){return true;}
}
class ApplicationLoader {static File getFilesDirFixed(){return new File(".");}}
class Utilities {
    interface Callback<T>{void run(T x);}
    static class Queue {
        final ArrayList<Runnable> waiting=new ArrayList<>();
        void postRunnable(Runnable r){waiting.add(r);}
        void run(){while(!waiting.isEmpty())waiting.remove(0).run();}
    }
    static final Queue globalQueue=new Queue();
}
class AndroidUtilities {
    static final Utilities.Queue delayed=new Utilities.Queue();
    static void runOnUIThread(Runnable r){r.run();}
    static void runOnUIThread(Runnable r,int ms){delayed.postRunnable(r);}
    static void cancelRunOnUIThread(Runnable r){delayed.waiting.remove(r);}
}
class NewsSettings {
    static boolean enabled=true;
    static boolean isTranslateEnabled(int a){return enabled;}
    static String getTranslateTarget(int a){return "de";}
    static HashSet<String> getSkippedLanguages(int a){return new HashSet<>();}
}
class TranslateController {static String currentLanguage(){return "de";}}
class LanguageDetector {
    static final List<Runnable> detections=new ArrayList<>();
    static void detectLanguage(String t,Utilities.Callback<String> yes,Utilities.Callback<Exception> no){detections.add(()->yes.run("en"));}
}
class MessageObject {static long getDialogId(TLRPC.Message m){return -23;}}
class MessagesController {
    static MessagesController getInstance(int a){return new MessagesController();}
    Object getInputPeer(long id){return id;}
}
class TL_feed {
    static class TL_inputFeedPost {Object peer; int msg_id;}
    static class TL_feed_translatePosts {String to_lang; List<TL_inputFeedPost> posts=new ArrayList<>();}
}
class TLRPC {
    static class Message {int id=7,edit_date;String message="hello",originalLanguage,translatedToLanguage; TL_textWithEntities translatedText;}
    static class TL_textWithEntities {
        String text; static TL_textWithEntities TLdeserialize(SerializedData d,int i,boolean b){return null;}
        void serializeToStream(SerializedData d){}
    }
    static class TL_messages_translateResult {ArrayList<TL_textWithEntities> result=new ArrayList<>();}
    static class TL_error {String text;}
}
class SerializedData {
    SerializedData(){} SerializedData(File f){} int readInt32(boolean b){return 0;} String readString(boolean b){return "";}
    void writeInt32(int i){}void writeString(String s){}byte[] toByteArray(){return new byte[8];}void cleanup(){}
}
class ConnectionsManager {
    interface Reply{void run(Object res,TLRPC.TL_error err);}
    static final ConnectionsManager fake=new ConnectionsManager();
    static ConnectionsManager getInstance(int a){return fake;}
    final List<Reply> calls=new ArrayList<>();final List<Integer> canceled=new ArrayList<>();
    int sendRequest(Object q,Reply cb){calls.add(cb);return calls.size();}
    void cancelRequest(int id,boolean yes){canceled.add(id);}
}
class NewsSession {
    public static void main(String[] args) {
        var seen=new ArrayList<TLRPC.Message>();
        var tr=new NewsTranslator(0,seen::add);
        var m=new TLRPC.Message();
        tr.check(m);Utilities.globalQueue.run();
        assert LanguageDetector.detections.size()==1;
        switch(args[0]){
        case "closed-detection":
            tr.close();LanguageDetector.detections.get(0).run();AndroidUtilities.delayed.run();
            assert seen.isEmpty() && ConnectionsManager.fake.calls.isEmpty(); return;
        case "closed-network": case "reused-slot": case "same-user-reauth": case "owner-file":case "disabled-before-flush": break;
        default:throw new AssertionError(args[0]);}
        LanguageDetector.detections.get(0).run();
        assert seen.size()==1;
        if(args[0].equals("disabled-before-flush")){
            NewsSettings.enabled=false; AndroidUtilities.delayed.run();
            assert ConnectionsManager.fake.calls.isEmpty();return;
        }
        AndroidUtilities.delayed.run();assert ConnectionsManager.fake.calls.size()==1;
        TLRPC.TL_messages_translateResult res=new TLRPC.TL_messages_translateResult();
        var result=new TLRPC.TL_textWithEntities();result.text="Hallo";res.result.add(result);
        var old=new File("news_translations_0_100.dat");
        if(args[0].equals("owner-file")){
            ConnectionsManager.fake.calls.get(0).run(res,null);
            assert m.translatedText==result;AndroidUtilities.delayed.run();Utilities.globalQueue.run();
            assert old.isFile();
            NewsTranslator.onAppDidLogout(0);UserConfig.test.session=new UserConfig.AccountSession(200);Utilities.globalQueue.run();assert !old.exists();
        }else{
            if(args[0].equals("closed-network")){tr.close();assert ConnectionsManager.fake.canceled.equals(List.of(1));}
            else if(args[0].equals("same-user-reauth")){UserConfig.test.session=new UserConfig.AccountSession(100);}
            else {NewsTranslator.onAppDidLogout(0);UserConfig.test.session=new UserConfig.AccountSession(200);}
            ConnectionsManager.fake.calls.get(0).run(res,null);assert seen.size()==1 && m.translatedText==null;
        }
        var fresh=new NewsTranslator(0,seen::add);Utilities.globalQueue.run();
        assert fresh.state(new TLRPC.Message())==NewsTranslator.STATE_NONE;fresh.close();
    }
}
''')
    subprocess.run(["javac", "-d", str(out), str(out / 'NewsTranslator.java'), str(out / 'NewsSession.java')],check=True)
    return out

@pytest.mark.parametrize("event", ["closed-detection", "closed-network", "reused-slot", "same-user-reauth", "owner-file", "disabled-before-flush"])
def test_news_translation_session(news_session,tmp_path,event):
    subprocess.run(["java","-ea","-cp",str(news_session),"NewsSession",event],cwd=tmp_path,check=True)
