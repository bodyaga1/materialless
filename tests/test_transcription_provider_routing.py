"""Exercise the merged offline/cloud routing decision without media or network access."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"

@pytest.fixture(scope="module")
def router(tmp_path_factory):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    helper = (JAVA/"tw/nekomimi/nekogram/helpers/TranscribeHelper.java").read_text()
    button = (JAVA/"org/telegram/ui/Components/TranscribeButton.java").read_text()
    code = "\n".join(java_block(helper, s) for s in (
        "public static boolean useTranscribeAI(", "public static boolean hasConfiguredProvider(",
        "public static boolean overridesLocalTranscription(", "public static boolean isOnDeviceProvider(",
        "public static void sendRequest(String path, boolean video, boolean deviceOnly,"))
    decision = "\n".join(java_block(button, s) for s in (
        "private static void startProviderTranscription(", "public static boolean useLocal(", "public static boolean isSecret(", "private static boolean useForkOnDevice("))
    decision = decision.replace("org.telegram.ui.Dictation.DictationAsr", "DictationAsr")
    # Both the initial operation and retry must pin the final send to a local provider for a secret dialog.
    assert button.count("startProviderTranscription(messageObject, path, start, minDuration);") == 2
    assert "TranscribeHelper.sendRequest(path, message.isRoundVideo(), isSecret(message)," in button
    src = """
import java.util.*;
import java.util.function.BiConsumer;
class SpeechRoute {
    static class TranscribeHelper {
        static final int TRANSCRIBE_AUTO=0, TRANSCRIBE_WORKERSAI=2, TRANSCRIBE_GEMINI=3,
          TRANSCRIBE_OPENAI=4, TRANSCRIBE_VOSK=5, TRANSCRIBE_SYSTEM=6;
        static String route;static BiConsumer<String,Exception> pending;
        static void requestVosk(String p,BiConsumer<String,Exception> cb){route="vosk";pending=cb;}
        static void requestSystemStt(String p,BiConsumer<String,Exception> cb){route="system";}
        static void requestWorkersAi(String p,boolean v,BiConsumer<String,Exception> cb){route="workers";}
        static void requestGeminiAi(String p,boolean v,BiConsumer<String,Exception> cb){route="gemini";}
        static void requestOpenAiCompatible(String p,boolean v,BiConsumer<String,Exception> cb){route="openai";}
        // HELPER
    }
    static class Setting {
        int n;String s="";
        int Int(){return n;}String String(){return s;}
    }
    static class NaConfig {
        static final NaConfig INSTANCE=new NaConfig(); final Setting provider=new Setting(), gemini=new Setting(), empty=new Setting();
        Setting getTranscribeProvider(){return provider;}Setting getTranscribeProviderGeminiApiKey(){return gemini;}
        Setting getLlmProviderGeminiKey(){return empty;}Setting getTranscribeProviderOpenAiApiBase(){return empty;}
        Setting getTranscribeProviderOpenAiModel(){return empty;}Setting getTranscribeProviderOpenAiApiKey(){return empty;}
        Setting getTranscribeProviderCfAccountID(){return empty;}Setting getTranscribeProviderCfApiToken(){return empty;}
    }
    static class TextUtils{static boolean isEmpty(String s){return s==null||s.isEmpty();}}
    static class UserConfig{static final UserConfig user=new UserConfig(); boolean premium;
        static class AccountSession {}
        AccountSession session=new AccountSession(); AccountSession getAccountSession(){return session;}
        boolean matchesAccountSession(AccountSession expected){return expected==session;}
        static UserConfig getInstance(int a){return user;} boolean isPremium(){return premium;}}
    static class DialogObject {static boolean isEncryptedDialog(long id){return id==17;}}
    static class MessageObject {
        static class Owner {long voiceTranscriptionId;boolean voiceTranscriptionOpen,voiceTranscriptionFinal;}
        Owner messageOwner=new Owner();int currentAccount;long dialog=17;long getDialogId(){return dialog;}int getId(){return 9;}
        boolean isVoice(){return true;}boolean isRoundVideo(){return false;}double getDuration(){return 10;}
    }
    static class DictationAsr {
        static boolean available;
        static boolean isLocalTranscription(int a){return true;}
        static boolean isLocalTranscriptionAvailable(int a){return available;}
        static boolean fitsLocalTranscription(double d){return true;}
    }
    static HashMap<Integer,MessageObject> transcribeOperationsByDialogPosition;
    static HashMap<Long,MessageObject> transcribeOperationsById;
    static final Set<Integer> cloudAbandoned=new HashSet<>();
    static int reqInfoHash(MessageObject m){return Objects.hash(m.currentAccount,m.getDialogId(),m.getId());}
    static void openVideoTranscription(MessageObject m){}
    static boolean finished;static void finishTranscription(MessageObject m,long id,String text){finished=true;}
    static class Utilities {static final Random random=new Random(123);}
    static class SystemClock {static long elapsedRealtime(){return 1;}}
    static class AndroidUtilities {
        static final ArrayList<Runnable> ui=new ArrayList<>(),delayed=new ArrayList<>();
        static void runOnUIThread(Runnable r){ui.add(r);}static void runOnUIThread(Runnable r,long ms){delayed.add(r);}
    }
    static class NotificationCenter {
        static int updateTranscriptionLock,voiceTranscriptionUpdate;static NotificationCenter getInstance(int a){return new NotificationCenter();}
        void postNotificationName(Object... args){}
    }
    static class AndroidUtil {static void showErrorDialog(Exception e){throw new AssertionError(e);}}
    static class MessagesStorage {static long dialog;static MessagesStorage getInstance(int account){return new MessagesStorage();}
        void updateMessageVoiceTranscription(long d,int id,String text,MessageObject.Owner owner){dialog=d;}}
    // DECISION
    public static void main(String[] args) {
        var cfg=NaConfig.INSTANCE;var m=new MessageObject();
        switch(args[0]){
        case "old-session-callback": case "secret-storage":
            cfg.provider.n=5;startProviderTranscription(m,"fake",0,10);
            TranscribeHelper.pending.accept("fixture",null);
            assert MessagesStorage.dialog==0 && !m.messageOwner.voiceTranscriptionFinal;
            if(args[0].equals("old-session-callback"))UserConfig.user.session=new UserConfig.AccountSession();
            AndroidUtilities.ui.remove(0).run();
            if(args[0].equals("old-session-callback")){
                assert !m.messageOwner.voiceTranscriptionFinal && MessagesStorage.dialog==0 && AndroidUtilities.delayed.isEmpty();
            }else{
                assert MessagesStorage.dialog==17 && m.messageOwner.voiceTranscriptionFinal;
                UserConfig.user.session=new UserConfig.AccountSession();AndroidUtilities.delayed.remove(0).run();assert !finished;
            }break;
        case "secret-system":
        case "secret-cloud":
            cfg.provider.n=args[0].endsWith("system")?6:3;
            assert !useForkOnDevice(m) && !useLocal(m);
            DictationAsr.available=true;assert useLocal(m) && !useForkOnDevice(m);
            break;
        case "secret-provider-change":
            cfg.provider.n=5;assert useForkOnDevice(m)&&useLocal(m);
            cfg.provider.n=3;TranscribeHelper.sendRequest("sample",false,true,null);assert "vosk".equals(TranscribeHelper.route);break;
        case "regular-provider":
            m.dialog=12;cfg.provider.n=3;DictationAsr.available=true;assert !useLocal(m);
            TranscribeHelper.sendRequest("sample",false,false,null);assert "gemini".equals(TranscribeHelper.route);break;
        case "auto":
            m.dialog=12;DictationAsr.available=true;cfg.provider.n=0;assert useLocal(m);
            cfg.gemini.s="fake";assert !useLocal(m);UserConfig.user.premium=true;assert useLocal(m);break;
        default:throw new AssertionError();}
    }
}"""
    out=tmp_path_factory.mktemp("speech-routing"); path=out/"SpeechRoute.java"
    path.write_text(src.replace("// HELPER",code).replace("// DECISION",decision))
    subprocess.run(["javac","-d",str(out),str(path)],check=True)
    return out

@pytest.mark.parametrize("case", ["secret-system", "secret-cloud", "secret-provider-change", "regular-provider", "auto", "old-session-callback", "secret-storage"])
def test_transcription_route(router, case):
    subprocess.run(["java","-ea","-cp",str(router),"SpeechRoute",case],check=True)
