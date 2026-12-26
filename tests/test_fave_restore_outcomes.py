"""Exercise the actual favorite-sticker admission and completion code on a JVM."""
import re
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"

@pytest.fixture(scope="module")
def restore_jvm(tmp_path_factory):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    out = tmp_path_factory.mktemp("fave-restore")
    source = (JAVA / "app/exteraless/utils/FaveStickersBackup.java").read_text(encoding="utf-8")
    serialized = (JAVA / "org/telegram/tgnet/SerializedData.java").read_text(encoding="utf-8")
    serialized = re.sub(r"^(package |import org.telegram|\s*@Override).*$", "", serialized, flags=re.M)
    serialized = serialized.replace("public class SerializedData extends AbstractSerializedData", "class SerializedData")
    members = "\n".join(java_block(source, signature) for signature in (
        "public static void restore(JsonElement element)",
        "public static int restore(JsonElement element, Consumer<Boolean> completion)",
        "private static boolean saveUnlimitedFavorites(",
        "private static final class RestoreBatch",
        "private static final class RestoreCompletion",
        "private static String encode(",
        "private static ArrayList<TLRPC.Document> decode(",
    ))
    fixture = r'''
class NativeByteBuffer {}
class BuildVars { static boolean LOGS_ENABLED; }
class FileLog { static void e(Object... args) {} }
class Base64 {
    static int NO_WRAP;
    static String encodeToString(byte[] value, int flags){return java.util.Base64.getEncoder().encodeToString(value);}
    static byte[] decode(String value, int flags){return java.util.Base64.getDecoder().decode(value);}
}
class TLRPC {
    static class Document {
        long id;
        int getObjectSize(){return 12;}
        void serializeToStream(SerializedData data){data.writeInt32(10);data.writeInt64(id);}
        static Document TLdeserialize(SerializedData data, int type, boolean strict){
            if (type!=10 || data.remaining()<8) throw new IllegalArgumentException();
            return new TL_document(data.readInt64(strict));
        }
    }
    static class TL_document extends Document { TL_document(long value){id=value;} }
}
class JsonElement {
    boolean isJsonObject(){return this instanceof JsonObject;}
    JsonObject getAsJsonObject(){return (JsonObject)this;}
    boolean isJsonPrimitive(){return this instanceof JsonPrimitive;}
    JsonPrimitive getAsJsonPrimitive(){return (JsonPrimitive)this;}
    String getAsString(){return String.valueOf(getAsJsonPrimitive().value);}
}
class JsonPrimitive extends JsonElement {
    Object value;
    JsonPrimitive(Object value){this.value=value;}
    boolean isString(){return value instanceof String;}
}
class JsonObject extends JsonElement {
    HashMap<String,JsonElement> data=new HashMap<>();
    JsonElement get(String key){return data.get(key);}
    JsonObject put(long id, Object val){data.put(""+id,new JsonPrimitive(val));return this;}
}
class UserConfig {
    static final int MAX_ACCOUNT_COUNT=4;
    static UserConfig[] accounts={new UserConfig(101),new UserConfig(202),new UserConfig(0),new UserConfig(404)};
    long id;
    UserConfig(long id){this.id=id;}
    static UserConfig getInstance(int index){return accounts[index];}
    long getClientUserId(){return id;}
}
class AndroidUtilities {
    static ArrayDeque<Runnable> tasks=new ArrayDeque<>();
    static void runOnUIThread(Runnable task){tasks.add(task);}
    static void pump(){while(!tasks.isEmpty())tasks.remove().run();}
}
class ConfigItem {
    boolean value;
    String getKey(){return "UnlimitedFavoredStickers";}
    void changed(Object value){this.value=(Boolean)value;}
}
class Preferences {
    int writes;
    boolean persisted, succeed=true, failWithException;
    Runnable afterSave;
    Preferences edit(){return this;}
    Preferences putBoolean(String key,boolean val){
        assert key.equals("UnlimitedFavoredStickers") && val;
        writes++;
        return this;
    }
    boolean commit(){
        if(failWithException)throw new IllegalStateException("synthetic commit failure");
        if(!succeed)return false;
        persisted=true;
        if(afterSave!=null)afterSave.run();
        return true;
    }
}
class NekoConfig {
    static final Object sync=new Object();
    static final ConfigItem unlimitedFavedStickers=new ConfigItem();
    static final Preferences prefs=new Preferences();
    static Preferences getPreferences(){return prefs;}
}
class MediaDataController {
    static final ArrayList<MediaDataController> submissions=new ArrayList<>();
    static final MediaDataController[] instances={
        new MediaDataController(0),new MediaDataController(1),
        new MediaDataController(2),new MediaDataController(3)
    };
    final int slot;
    long expected, generation;
    ArrayList<TLRPC.Document> documents;
    Consumer<Boolean> callback;
    boolean reject, immediate;
    MediaDataController(int slot){this.slot=slot;}
    static MediaDataController getInstance(int slot){return instances[slot];}
    long getFaveStickerImportGeneration(){return generation;}
    boolean isFaveStickerImportCurrent(long uid,long expectedGeneration){
        return uid!=0 && generation==expectedGeneration && UserConfig.getInstance(slot).getClientUserId()==uid;
    }
    void importFaveStickers(ArrayList<TLRPC.Document> docs,long uid,long expectedGeneration,Consumer<Boolean> cb){
        assert NekoConfig.prefs.persisted && NekoConfig.unlimitedFavedStickers.value:
            "favorites must be enabled before storage dispatch";
        assert isFaveStickerImportCurrent(uid,expectedGeneration):"wrong account or generation dispatch";
        if(reject)throw new IllegalStateException("synthetic queue rejection");
        this.expected=uid;this.documents=docs;this.callback=cb;submissions.add(this);
        if(immediate)cb.accept(true);
    }
}
public class FaveRestore {
    // ACTUAL MEMBERS
    static String payload(long... ids){
        ArrayList<TLRPC.Document> docs=new ArrayList<>();
        for(long id:ids)docs.add(new TLRPC.TL_document(id));
        return encode(docs);
    }
    static ArrayList<Boolean> outcomes=new ArrayList<>();
    static void noBatch(JsonElement value){
        assert restore(value,outcomes::add)==0;
        AndroidUtilities.pump();
        assert outcomes.isEmpty() && MediaDataController.submissions.isEmpty() && NekoConfig.prefs.writes==0;
    }
    static void invalid(){
        noBatch(null);noBatch(new JsonPrimitive(true));noBatch(new JsonObject());
        noBatch(new JsonObject().put(909,payload(1)));
        noBatch(new JsonObject().put(0,payload(1)));
        noBatch(new JsonObject().put(101,1234567));
        noBatch(new JsonObject().put(101,true));
        noBatch(new JsonObject().put(101,"not base64"));
        noBatch(new JsonObject().put(101,"AAAAAA==")); // empty document list
        String valid=payload(27,28);
        byte[] raw=Base64.decode(valid,0);
        noBatch(new JsonObject().put(101,Base64.encodeToString(Arrays.copyOf(raw,raw.length-1),0)));
    }
    static void valid(){
        NekoConfig.unlimitedFavedStickers.value=true; // old cached preference, newly imported persisted false
        JsonObject cfg=new JsonObject().put(202,payload(1,1,2)).put(101,false).put(808,payload(3));
        assert restore(cfg,outcomes::add)==1;
        assert NekoConfig.prefs.writes==1 && NekoConfig.prefs.persisted;
        assert MediaDataController.submissions.size()==1 && outcomes.isEmpty();
        MediaDataController job=MediaDataController.submissions.get(0);
        assert job.slot==1 && job.expected==202 && job.documents.size()==3;
        assert job.documents.get(0).id==job.documents.get(1).id:"valid duplicate preserved";
        job.callback.accept(true);job.callback.accept(false); // duplicate transport result ignored
        assert outcomes.isEmpty();
        AndroidUtilities.pump();assert outcomes.equals(List.of(true));
    }
    static void multi(){
        JsonObject cfg=new JsonObject().put(101,payload(5)).put(202,payload(6)).put(404,"invalid");
        assert restore(cfg,outcomes::add)==2;
        assert NekoConfig.prefs.writes==1;
        MediaDataController.instances[1].callback.accept(false);
        MediaDataController.instances[1].callback.accept(false);
        AndroidUtilities.pump();assert outcomes.isEmpty();
        MediaDataController.instances[0].callback.accept(true);
        AndroidUtilities.pump();assert outcomes.equals(List.of(false));
    }
    static void prefFailure(boolean exception){
        if(exception)NekoConfig.prefs.failWithException=true;else NekoConfig.prefs.succeed=false;
        assert restore(new JsonObject().put(101,payload(5)),outcomes::add)==1;
        assert outcomes.isEmpty() && MediaDataController.submissions.isEmpty();
        AndroidUtilities.pump();assert outcomes.equals(List.of(false));
        assert !NekoConfig.unlimitedFavedStickers.value;
    }
    static void slotChangedBeforeQueue(){
        NekoConfig.prefs.afterSave=()->UserConfig.accounts[0].id=777;
        assert restore(new JsonObject().put(101,payload(5)),outcomes::add)==1;
        assert MediaDataController.submissions.isEmpty();
        AndroidUtilities.pump();assert outcomes.equals(List.of(false));
    }
    static void slotChangedBeforeUi(){
        assert restore(new JsonObject().put(101,payload(5)),outcomes::add)==1;
        MediaDataController.instances[0].callback.accept(true);
        UserConfig.accounts[0].id=777;
        AndroidUtilities.pump();assert outcomes.equals(List.of(false));
    }
    static void slotChangedAfterFirstSettled(){
        assert restore(new JsonObject().put(101,payload(5)).put(202,payload(6)),outcomes::add)==2;
        MediaDataController.instances[0].callback.accept(true);
        AndroidUtilities.pump();assert outcomes.isEmpty();
        UserConfig.accounts[0].id=777;
        MediaDataController.instances[1].callback.accept(true);
        AndroidUtilities.pump();assert outcomes.equals(List.of(false));
    }
    static void generationChangedBeforeQueue(){
        NekoConfig.prefs.afterSave=()->MediaDataController.instances[0].generation++;
        assert restore(new JsonObject().put(101,payload(5)),outcomes::add)==1;
        assert MediaDataController.submissions.isEmpty();
        AndroidUtilities.pump();assert outcomes.equals(List.of(false));
    }
    static void generationChangedBeforeUi(){
        assert restore(new JsonObject().put(101,payload(5)),outcomes::add)==1;
        MediaDataController.instances[0].callback.accept(true);
        MediaDataController.instances[0].generation++;
        AndroidUtilities.pump();assert outcomes.equals(List.of(false));
    }
    static void generationChangedAfterFirstSettled(){
        assert restore(new JsonObject().put(101,payload(5)).put(202,payload(6)),outcomes::add)==2;
        MediaDataController.instances[0].callback.accept(true);
        AndroidUtilities.pump();assert outcomes.isEmpty();
        // The same UID has logged out and back in: storage plus cache generation changed.
        assert UserConfig.accounts[0].id==101;
        MediaDataController.instances[0].generation++;
        MediaDataController.instances[1].callback.accept(true);
        AndroidUtilities.pump();assert outcomes.equals(List.of(false));
    }
    static void queueReject(){
        MediaDataController.instances[1].reject=true;
        assert restore(new JsonObject().put(101,payload(5)).put(202,payload(7)),outcomes::add)==2;
        AndroidUtilities.pump();assert outcomes.isEmpty();
        MediaDataController.instances[0].callback.accept(true);
        AndroidUtilities.pump();assert outcomes.equals(List.of(false));
    }
    static void immediate(){
        MediaDataController.instances[0].immediate=true;
        MediaDataController.instances[1].immediate=true;
        assert restore(new JsonObject().put(101,payload(5)).put(202,payload(9)),outcomes::add)==2;
        assert outcomes.isEmpty();
        AndroidUtilities.pump();assert outcomes.equals(List.of(true));
    }
    static void legacy(){
        restore(new JsonObject().put(101,payload(5)));
        assert MediaDataController.submissions.size()==1;
        MediaDataController.instances[0].callback.accept(true);
        AndroidUtilities.pump();
    }
    public static void main(String[] args){
        switch(args[0]){
            case "invalid": invalid();break;
            case "valid": valid();break;
            case "multi": multi();break;
            case "pref-false": prefFailure(false);break;
            case "pref-exception": prefFailure(true);break;
            case "uid-before-queue": slotChangedBeforeQueue();break;
            case "uid-before-ui": slotChangedBeforeUi();break;
            case "uid-after-settled": slotChangedAfterFirstSettled();break;
            case "generation-before-queue": generationChangedBeforeQueue();break;
            case "generation-before-ui": generationChangedBeforeUi();break;
            case "generation-after-settled": generationChangedAfterFirstSettled();break;
            case "queue-reject": queueReject();break;
            case "immediate": immediate();break;
            case "legacy": legacy();break;
            default: throw new AssertionError(args[0]);
        }
    }
}
'''
    harness = out / "FaveRestore.java"
    harness.write_text(
        "import java.util.*;\nimport java.util.function.Consumer;\nimport java.util.concurrent.atomic.AtomicBoolean;\n"
        + serialized + fixture.replace("// ACTUAL MEMBERS", members),
        encoding="utf-8",
    )
    subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), str(harness)], check=True)
    return java, out


@pytest.mark.parametrize("scenario", [
    "invalid", "valid", "multi", "pref-false", "pref-exception", "uid-before-queue",
    "uid-before-ui", "uid-after-settled", "generation-before-queue", "generation-before-ui",
    "generation-after-settled", "queue-reject", "immediate", "legacy",
])
def test_fave_restore(restore_jvm, scenario):
    java, out = restore_jvm
    subprocess.run([java, "-ea", "-cp", str(out), "FaveRestore", scenario], check=True)
