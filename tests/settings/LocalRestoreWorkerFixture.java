import java.io.*;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.*;

/** Exact production local restore UI adapter, deterministic main loop and synthetic file/worker.
 * No actual Android Activity, user file, Telegram account or DB is accessed. */
public class LocalRestoreWorkerFixture {
    enum Mode { SUCCESS, EMPTY, PENDING, THROW }
    static Mode mode = Mode.PENDING;
    static final Activity source = new Activity();
    static final File file = new File("synthetic.json");
    static int imports, restarts;
    static String appliedPayload;
    static Consumer<SettingsBackupHelper.LocalRestoreResult> outstanding;
    static Runnable onApply;
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    static void mainOnly(String action){require(Looper.myLooper()==Looper.getMainLooper(),action+" must run on main");}
    static void workerOnly(String action){require(Looper.myLooper()!=Looper.getMainLooper(),action+" must run off main");}
    static void apply(){SettingsBackupHelper.importSettingsConfirmed(source,file);}
    static void settle(SettingsBackupHelper.LocalRestoreResult result){var callback=outstanding;outstanding=null;require(callback!=null,"actual apply pending");callback.accept(result);Handler.advance(0);}
    static void drain(){Handler.advance(0);}
    static AlertDialog last(){require(!AlertDialog.shown.isEmpty(),"no dialog");return AlertDialog.shown.get(AlertDialog.shown.size()-1);}
    static boolean hasMessage(int resource){return AlertDialog.shown.stream().anyMatch(a->("str-"+resource).equals(a.message));}
    static boolean lastMessage(int resource){return ("str-"+resource).equals(last().message);}
    static AlertDialog reading(){
        Handler.advance(500);
        require(lastMessage(R.string.LocalConfigRestoreReading),"slow read shows localized reading progress");
        require(last().showing,"reading progress shown");
        return last();
    }
    static void noWrites(String stage){require(imports==0&&outstanding==null,stage+": preferences/stickers not yet touched");}
    static void expectBusy(){SettingsBackupHelper.importSettings(source,file);drain();require(lastMessage(R.string.LocalConfigRestoreBusy),"busy gate refuses competing import");}
    static void responsive(){boolean[] ran={false};new Handler(Looper.getMainLooper()).post(()->ran[0]=true);drain();require(ran[0],"main responds while file read worker held");}
    static void checkNoRestart(){require(restarts==0&&!hasMessage(R.string.RestartAppToTakeEffect),"no false restart prompt");}
    static void runFresh(){FakeWorker.runFirst();drain();}

    static void blockedRead() throws Exception {
        FakeWorker.defer=true;FakeReader.block=true;apply();drain();
        require(FakeWorker.pending.size()==1,"confirmed import enqueues file/parse work rather than applying synchronously");
        noWrites("before worker admission");
        Thread worker=FakeWorker.startFirst();
        require(FakeReader.entered.await(5,TimeUnit.SECONDS),"actual worker entered synthetic file/parse reader");
        AlertDialog progress;
        try {
            responsive();progress=reading();noWrites("worker blocked in read");
            expectBusy();noWrites("busy competing restore");
            require(progress.hasButton(R.string.Cancel),"reading-only progress offers Cancel before preferences writes");
        }finally{FakeReader.block=false;FakeReader.release.countDown();FakeWorker.join(worker);}
        noWrites("worker completed before owning main continuation");
        drain();require(imports==1&&outstanding!=null,"only owner main continuation begins apply");
        AlertDialog saving=last();
        require(lastMessage(R.string.LocalConfigRestorePending)&&saving.hasButton(R.string.Hide)&&!saving.hasButton(R.string.Cancel),"saving stage replaces pre-apply cancellation with Hide");
        Handler.advance(300_000);
        require(imports==1&&outstanding!=null,"read-time watchdog cannot release pending DB/apply stage");
        expectBusy();saving.clickButton(R.string.Hide);
        expectBusy();settle(SettingsBackupHelper.LocalRestoreResult.SUCCESS);
        require(Toast.messages.contains("str-"+R.string.LocalConfigRestoreCompleted),"hidden saving completion gives nonmodal feedback");
        checkNoRestart();
    }
    static void transitionAndDuplicate() throws Exception {
        FakeWorker.defer=true;apply();drain();
        AlertDialog progress=reading();
        noWrites("reading stage");
        onApply=()->{require(!progress.showing||("str-"+R.string.LocalConfigRestorePending).equals(progress.message)&&!progress.hasButton(R.string.Cancel),"reading cancellation unavailable before actual apply");};
        FakeWorker.runFirst();noWrites("worker completed before owner continuation");
        FakeWorker.replayLast();drain();
        require(imports==1&&outstanding!=null,"duplicate parse callback cannot apply twice");
        AlertDialog saving=last();
        require(saving.showing&&lastMessage(R.string.LocalConfigRestorePending)&&saving.hasButton(R.string.Hide)&&!saving.hasButton(R.string.Cancel),"saving progress not cancellable");
        require(progress==saving||progress.dismissed,"old reading dialog cannot remain visible with a Cancel action");
        // A stale event from an already-dismissed reading dialog cannot cancel admitted writes.
        if(progress!=saving)progress.clickButton(R.string.Cancel);
        drain();require(imports==1&&outstanding!=null,"late read cancel button ignored once apply began");
        Handler.advance(300_000);
        expectBusy();require(imports==1&&outstanding!=null,"apply has no read timeout or cancel release");
        saving.clickButton(R.string.Hide);require(saving.dismissed,"saving can hide but not cancel admitted DB work");
        expectBusy();settle(SettingsBackupHelper.LocalRestoreResult.SUCCESS);
        checkNoRestart();require(Toast.messages.contains("str-"+R.string.LocalConfigRestoreCompleted),"hidden completed saving reported honestly");
    }
    static void timeoutAndLateUnderNewOwner() throws Exception {
        FakeWorker.defer=true;FakeWorker.deliverCanceled=true;FakeReader.block=true;
        apply();drain();Thread worker=FakeWorker.startFirst();
        require(FakeReader.entered.await(5,TimeUnit.SECONDS),"old worker physically blocked");
        AlertDialog progress=reading();
        try {
            Handler.advance(300_000);
            noWrites("read timeout");require(progress.dismissed,"timeout releases read progress");
            require(lastMessage(R.string.LocalConfigRestoreReadTimeout),"timeout has distinct no-change local read message");
            require(FakeWorker.cancels>0,"timeout cancels worker receipt/queued work");
            checkNoRestart();
            apply();drain();require(FakeWorker.pending.size()==1,"fresh restore admitted while old read cooperatively ending");
            noWrites("fresh reader queued");
        }finally{FakeReader.block=false;FakeReader.release.countDown();FakeWorker.join(worker);}
        drain();noWrites("old late worker result under new owner");
        require(FakeWorker.pending.size()==1,"old late result did not settle current read");
        FakeWorker.replayLast();drain();noWrites("duplicate old result ignored under newer read");
        runFresh();require(imports==1&&outstanding!=null,"only fresh reader can begin apply");
        settle(SettingsBackupHelper.LocalRestoreResult.SUCCESS);
        require(lastMessage(R.string.RestartAppToTakeEffect),"fresh completed restore prompts restart normally");
    }
    static void cancelReadAndLateUnderNewOwner(boolean back) throws Exception {
        FakeWorker.defer=true;FakeWorker.deliverCanceled=true;FakeReader.block=true;
        apply();drain();Thread worker=FakeWorker.startFirst();
        require(FakeReader.entered.await(5,TimeUnit.SECONDS),"old worker blocked before cancellation");
        AlertDialog progress=reading();
        try {
            require(progress.hasButton(R.string.Cancel),"reading offers explicit cancellation");
            if(back){require(progress.cancelable,"reading dialog permits back cancellation");progress.dismiss();}else progress.clickButton(R.string.Cancel);
            drain();noWrites("pre-apply cancel");
            require(progress.dismissed&&FakeWorker.cancels>0,"cancel releases reading dialog and receipt");
            checkNoRestart();
            require(!hasMessage(R.string.LocalConfigRestoreInvalidFile)&&!hasMessage(R.string.LocalConfigRestoreReadFailed)&&!hasMessage(R.string.LocalConfigRestoreReadTimeout)&&!hasMessage(R.string.LocalConfigRestoreFailed),"explicit pre-apply cancel/back is silent");
            apply();drain();require(FakeWorker.pending.size()==1,"new read admitted after safe cancel");
        }finally{FakeReader.block=false;FakeReader.release.countDown();FakeWorker.join(worker);}
        drain();noWrites("canceled reader late result under fresh owner");
        FakeWorker.replayLast();drain();noWrites("duplicate canceled result ignored");
        runFresh();require(imports==1&&outstanding!=null,"only fresh reader begins apply");
        settle(SettingsBackupHelper.LocalRestoreResult.SUCCESS);
        require(lastMessage(R.string.RestartAppToTakeEffect),"fresh restore completes normally");
    }
    static void cancelAgainstQueuedReceipt() throws Exception {
        FakeWorker.defer=true;apply();drain();AlertDialog progress=reading();
        FakeWorker.runFirst();noWrites("parsed result queued before UI owner continuation");
        progress.clickButton(R.string.Cancel);drain();noWrites("Cancel wins before queued main apply");checkNoRestart();
        mode=Mode.SUCCESS;apply();drain();runFresh();
        require(imports==1&&lastMessage(R.string.RestartAppToTakeEffect),"fresh restore after safe cancel succeeds");
    }
    static void destroyBeforeProgress() throws Exception {
        FakeWorker.defer=true;FakeWorker.deliverCanceled=true;apply();drain();source.destroyed=true;
        Handler.advance(500);
        require(AlertDialog.shown.isEmpty(),"destroyed source cannot show delayed reading progress");
        FakeWorker.runFirst();drain();noWrites("destroyed source before reader completed");checkNoRestart();
        source.destroyed=false;mode=Mode.SUCCESS;apply();drain();runFresh();
        require(imports==1&&lastMessage(R.string.RestartAppToTakeEffect),"new live source can import after dropped result");
    }
    static void staleBeforeApply(String reason) throws Exception {
        if(reason.equals("uid0"))UserConfig.setUid(0,0);
        FakeWorker.defer=true;apply();drain();
        AlertDialog progress=reading();
        FakeWorker.runFirst();noWrites("prepared read result not yet delivered to main");
        if(reason.equals("destroy"))source.destroyed=true;
        else if(reason.equals("finish"))source.finishing=true;
        else if(reason.equals("switch"))UserConfig.selectedAccount=1;
        else if(reason.equals("relog")||reason.equals("uid0"))UserConfig.relogin(0);
        else if(reason.equals("uidchange"))UserConfig.setUid(0,999);
        else if(reason.equals("stickergeneration"))MediaDataController.generations[0]++;
        else throw new AssertionError(reason);
        drain();noWrites("stale source session result");
        require(progress.dismissed,"stale read releases progress");checkNoRestart();
        FakeWorker.replayLast();drain();noWrites("duplicate stale result");
        source.destroyed=source.finishing=false;
        mode=Mode.SUCCESS;apply();drain();runFresh();
        require(imports==1,"fresh current source can import after stale read releases gate");
        require(lastMessage(R.string.RestartAppToTakeEffect),"fresh success prompt");
    }
    static void monotonicReceiptDeadline(boolean exactlyDeadline) throws Exception {
        FakeWorker.defer=true;mode=Mode.PENDING;
        apply();drain();FakeWorker.runFirst();noWrites("worker result queued before delayed main receipt");
        // Simulate elapsed realtime passing while the UI/uptime watchdog cannot run.
        SystemClock.elapsedOffset=exactlyDeadline?45_000:44_999;
        drain();
        if(exactlyDeadline){
            noWrites("receipt at exact read deadline");
            require(lastMessage(R.string.LocalConfigRestoreReadTimeout),"absolute elapsed deadline wins before delayed watchdog");checkNoRestart();
            FakeWorker.replayLast();drain();noWrites("expired duplicate receipt");
        }else{
            require(imports==1&&outstanding!=null,"receipt one millisecond before deadline accepted");
            Handler.advance(300_000);require(outstanding!=null,"accepted apply unaffected by elapsed read deadline");
            settle(SettingsBackupHelper.LocalRestoreResult.SUCCESS);
            require(lastMessage(R.string.RestartAppToTakeEffect),"accepted result completes normally");
        }
    }
    static void workerRejectedOrInvalid(String reason) throws Exception {
        FakeWorker.defer=true;
        if(reason.equals("reject"))FakeWorker.reject=true;
        if(reason.equals("invalid"))FakeReader.invalid=true;
        if(reason.equals("throw"))FakeReader.fail=true;
        if(reason.equals("io"))FakeReader.ioFailure=true;
        if(reason.equals("parse"))FakeReader.parseFailure=true;
        apply();drain();
        if(!reason.equals("reject"))runFresh();
        noWrites("worker rejected/invalid input");checkNoRestart();
        int expected=reason.equals("reject")?R.string.LocalConfigRestoreReadBusy:
                reason.equals("throw")?R.string.LocalConfigRestoreReadFailed:R.string.LocalConfigRestoreInvalidFile;
        require(lastMessage(expected), "worker rejection, processing failure or invalid file has localized honest result");
        FakeWorker.reject=false;FakeReader.invalid=FakeReader.fail=FakeReader.ioFailure=FakeReader.parseFailure=false;
        mode=Mode.SUCCESS;apply();drain();runFresh();
        require(imports==1&&lastMessage(R.string.RestartAppToTakeEffect),"local read errors release admission");
    }
    static void quickPreferenceOnly() throws Exception {
        FakeWorker.defer=true;mode=Mode.SUCCESS;apply();drain();require(AlertDialog.shown.isEmpty(),"fast preference-only read avoids progress flash");
        runFresh();require(imports==1&&lastMessage(R.string.RestartAppToTakeEffect),"fast success keeps existing restart UI");
        require(AlertDialog.shown.size()==1,"quick success no reading/saving flash");
        Handler.advance(300_000);require(AlertDialog.shown.size()==1,"expired delayed spinner/watchdog cannot reappear");
    }
    public static void main(String[] args) throws Exception {
        switch(args[0]){
            case "blocked":blockedRead();break;
            case "transition":transitionAndDuplicate();break;
            case "timeout-new-owner":timeoutAndLateUnderNewOwner();break;
            case "cancel-new-owner":cancelReadAndLateUnderNewOwner(false);break;
            case "back-new-owner":cancelReadAndLateUnderNewOwner(true);break;
            case "cancel-race":cancelAgainstQueuedReceipt();break;
            case "destroy-before-progress":destroyBeforeProgress();break;
            case "destroy":case "finish":case "switch":case "relog":case "uid0":case "uidchange":case "stickergeneration":staleBeforeApply(args[0]);break;
            case "reject":case "invalid":case "throw":case "io":case "parse":workerRejectedOrInvalid(args[0]);break;
            case "fast":quickPreferenceOnly();break;
            case "deadline-exact":monotonicReceiptDeadline(true);break;
            case "deadline-before":monotonicReceiptDeadline(false);break;
            default:throw new AssertionError(args[0]);
        }
    }
}
class SettingsBackupHelper {
    //PRODUCTION_RESULT
    static void importLocalSettings(JsonObject json,Consumer<LocalRestoreResult> callback) throws JSONException {
        LocalRestoreWorkerFixture.mainOnly("apply settings and enqueue favorite-sticker storage");
        LocalRestoreWorkerFixture.imports++;LocalRestoreWorkerFixture.appliedPayload=json.payload;
        if(LocalRestoreWorkerFixture.onApply!=null)LocalRestoreWorkerFixture.onApply.run();
        switch(LocalRestoreWorkerFixture.mode){
            case SUCCESS:callback.accept(LocalRestoreResult.SUCCESS);break;
            case EMPTY:callback.accept(LocalRestoreResult.NO_COMPATIBLE);break;
            case PENDING:LocalRestoreWorkerFixture.outstanding=callback;break;
            case THROW:throw new JSONException("synthetic commit failure");
        }
    }
    static String getString(int resource){return "str-"+resource;}
    static int dp(int value){return value*3;}
//PRODUCTION
}
class Context {
    Context getApplicationContext(){return ApplicationLoader.applicationContext;}
    ContentResolver getContentResolver(){return ContentResolver.INSTANCE;}
    File getCacheDir(){throw new AssertionError("selected JSON should not need a cache copy");}
}
class Activity extends Context {
    boolean destroyed,finishing;boolean isFinishing(){return finishing;}boolean isDestroyed(){return destroyed;}
    @Override ContentResolver getContentResolver(){LocalRestoreWorkerFixture.mainOnly("Activity resolver capture");return super.getContentResolver();}
}
class Intent { Intent(Context context, Class<?> activity){} }
class LaunchActivity {}
class ApplicationLoader { static boolean mainInterfacePaused; static final Context applicationContext=new Context(); }
class UserConfig {
    static int selectedAccount;
    static final long[] ids={101,202};
    static final AccountSession[] sessions={new AccountSession(101),new AccountSession(202)};
    static final class AccountSession {final long userId;AccountSession(long uid){userId=uid;}}
    static void setUid(int slot,long uid){if(ids[slot]!=uid){ids[slot]=uid;sessions[slot]=new AccountSession(uid);}}
    static void relogin(int slot){long uid=ids[slot];ids[slot]=0;sessions[slot]=new AccountSession(0);ids[slot]=uid;sessions[slot]=new AccountSession(uid);}
    final int account;UserConfig(int a){account=a;}static UserConfig getInstance(int a){return new UserConfig(a);}
    long getClientUserId(){return ids[account];}
    AccountSession getAccountSession(){return sessions[account];}
    boolean matchesAccountSession(AccountSession expected){return expected!=null&&expected.userId>0&&expected==sessions[account];}
}
class MediaDataController {static long[] generations={0,0};final int account;MediaDataController(int account){this.account=account;}static MediaDataController getInstance(int a){return new MediaDataController(a);}long getFaveStickerImportGeneration(){return generations[account];}}
class Looper {
    static final Thread owner=Thread.currentThread();static final Looper main=new Looper();
    static Looper getMainLooper(){return main;}static Looper myLooper(){return Thread.currentThread()==owner?main:null;}
}
class Handler {
    record Job(Runnable run,long at,long sequence){}
    static volatile long now;static long sequence;
    static final PriorityQueue<Job> queue=new PriorityQueue<>(Comparator.comparingLong(Job::at).thenComparingLong(Job::sequence));
    Handler(Looper looper){}
    boolean post(Runnable r){return postDelayed(r,0);}
    boolean postDelayed(Runnable r,long delay){synchronized(Handler.class){queue.add(new Job(r,now+Math.max(0,delay),sequence++));}return true;}
    boolean postAtTime(Runnable r,long when){synchronized(Handler.class){queue.add(new Job(r,when,sequence++));}return true;}
    void removeCallbacks(Runnable r){synchronized(Handler.class){queue.removeIf(job->job.run==r);}}
    static void advance(long millis){LocalRestoreWorkerFixture.mainOnly("main queue");long end=now+millis;int n=0;for(;;){Job job;synchronized(Handler.class){if(queue.isEmpty()||queue.peek().at>end){now=end;return;}job=queue.remove();now=job.at;}if(++n>20000)throw new AssertionError("queue loop");job.run.run();}}
    static void runOneDue(){
        LocalRestoreWorkerFixture.mainOnly("one due main callback");Job job;
        synchronized(Handler.class){LocalRestoreWorkerFixture.require(!queue.isEmpty()&&queue.peek().at<=now,"expected immediate main callback");job=queue.remove();}
        job.run.run();
    }
}
class SystemClock {static long elapsedOffset;static long elapsedRealtime(){return Handler.now+elapsedOffset;}static long uptimeMillis(){return Handler.now;}}
class AndroidUtilities {
    static final Handler handler=new Handler(Looper.getMainLooper());
    static void executeOnUIThread(Runnable r){if(Looper.myLooper()==Looper.getMainLooper())r.run();else handler.post(r);}
    static void runOnUIThread(Runnable r){handler.post(r);}static void runOnUIThread(Runnable r,long delay){handler.postDelayed(r,delay);}
    static void cancelRunOnUIThread(Runnable r){handler.removeCallbacks(r);}
    static Activity findActivity(Context context){return context instanceof Activity?(Activity)context:null;}
    static File getCacheDir(){throw new AssertionError("selected JSON should not need a cache copy");}
}
/** Test-controlled worker seam; every work item executes on a real host thread. */
class FakeWorker {
    static boolean defer=true,reject,deliverCanceled;
    static int cancels;
    static final Deque<Runnable> pending=new ArrayDeque<>();
    static volatile Runnable lastDelivery;
    static final AtomicReference<Throwable> threadFailure=new AtomicReference<>();
    <T> Runnable submit(Callable<T> work,BiConsumer<T,Throwable> completion){
        LocalRestoreWorkerFixture.mainOnly("worker submission");
        if(reject)throw new RejectedExecutionException("synthetic busy");
        AtomicBoolean canceled=new AtomicBoolean();
        Runnable task=()->{if(canceled.get()&&!deliverCanceled)return;T value=null;Throwable failure=null;try{value=work.call();}catch(Throwable error){failure=error;}final T result=value;final Throwable error=failure;Runnable deliver=()->completion.accept(result,error);lastDelivery=deliver;if(!canceled.get()||deliverCanceled)deliver.run();};
        pending.add(task);if(!defer)runFirst();
        return ()->{cancels++;canceled.set(true);if(!deliverCanceled)pending.remove(task);};
    }
    static Thread startFirst(){Runnable task=pending.removeFirst();Thread worker=new Thread(()->{try{task.run();}catch(Throwable t){threadFailure.set(t);}},"synthetic-local-reader");worker.setDaemon(true);worker.start();return worker;}
    static void join(Thread worker){try{worker.join(5000);}catch(InterruptedException e){throw new AssertionError(e);}LocalRestoreWorkerFixture.require(!worker.isAlive(),"synthetic worker did not stop");Throwable failure=threadFailure.getAndSet(null);if(failure!=null)throw new AssertionError(failure);}
    static void runFirst(){join(startFirst());}
    static void replayLast(){Runnable delivery=lastDelivery;LocalRestoreWorkerFixture.require(delivery!=null,"worker returned a result");Thread worker=new Thread(()->{try{delivery.run();}catch(Throwable t){threadFailure.set(t);}},"synthetic-stale-result");worker.setDaemon(true);worker.start();join(worker);}
}
class CloudPayloadWorker extends FakeWorker {CloudPayloadWorker(){}CloudPayloadWorker(String name){}}
class FileLog {static void e(Throwable t){}}
class JSONException extends Exception {JSONException(String s){super(s);}}
class JsonParseException extends RuntimeException {JsonParseException(String s){super(s);}}
class JsonObject {final String payload;JsonObject(String s){payload=s;} JsonObject deepCopy(){return new JsonObject(payload);}}
/** Synthetic reader may wait indefinitely unless explicitly released; no disk files read. */
class FakeReader {
    static volatile boolean block,invalid,fail,ioFailure,parseFailure;
    static final CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
    static String readText(){LocalRestoreWorkerFixture.workerOnly("file I/O");if(block){entered.countDown();boolean interrupted=false;while(true){try{release.await();break;}catch(InterruptedException e){interrupted=true;}}if(interrupted)Thread.currentThread().interrupt();}if(fail)throw new IllegalArgumentException("synthetic invalid file contents");return "{\"synthetic\":\"settings\"}";}
    static JsonObject parse(String s){LocalRestoreWorkerFixture.workerOnly("Gson parse");return invalid?null:new JsonObject(s);}
}
//PRODUCTION_READER
//ETG_CORE_STUB
class GsonUtil {
    static int readerCalls;
    static JsonObject toJsonObject(String s){return FakeReader.parse(s);}
    static JsonObject readJsonObject(Reader reader){
        LocalRestoreWorkerFixture.workerOnly("streaming Gson parse");readerCalls++;
        StringBuilder text=new StringBuilder();
        char[] chars=new char[31];
        try{int n;while((n=reader.read(chars))!=-1)text.append(chars,0,n);}catch(IOException e){throw new JsonParseException("synthetic parser I/O failure");}
        String value=text.toString();
        // Controlled parser results only; the separate parity tests execute the real pinned Gson.
        if(value.equals("null")||value.trim().isEmpty())return null;
        if(value.equals("{broken"))throw new JsonParseException("synthetic malformed document");
        if(value.equals("{unexpected}"))throw new IllegalStateException("synthetic parser infrastructure failure");
        return new JsonObject(value);
    }
}
class Uri {
    final String name,scheme;final byte[] data;
    Uri(String name,String contents){this(name,"content",contents);}
    Uri(String name,String scheme,String contents){this.name=name;this.scheme=scheme;this.data=contents.getBytes(StandardCharsets.UTF_8);}
    String getScheme(){return scheme;}
    String getLastPathSegment(){return name;}
    String getPath(){return name;}
    @Override public String toString(){return scheme+"://synthetic/"+name;}
}
/** Test-controlled content provider, including a noninterruptible open or read. */
class ContentResolver {
    static final ContentResolver INSTANCE=new ContentResolver();
    static volatile int opens,reads,closes,streams,queries,cursors,cursorCloses;
    static volatile String mode="valid";
    static volatile Uri lastUri;
    static final CountDownLatch openEntered=new CountDownLatch(1),readEntered=new CountDownLatch(1),metadataEntered=new CountDownLatch(1),release=new CountDownLatch(1);
    Cursor query(Uri uri,String[] columns,String selection,String[] args,String sort){
        LocalRestoreWorkerFixture.workerOnly("metadata query");queries++;
        if(mode.equals("block-metadata")){metadataEntered.countDown();waitRelease();}
        if(mode.equals("metadata-denied"))throw new SecurityException("synthetic metadata access revoked");
        if(mode.equals("metadata-null"))return null;
        cursors++;return new Cursor(uri==null?null:uri.name);
    }
    InputStream openInputStream(Uri uri) throws FileNotFoundException {
        LocalRestoreWorkerFixture.workerOnly("content provider open");opens++;lastUri=uri;
        LocalRestoreWorkerFixture.require(uri!=null,"never open null selected URI");
        if(mode.equals("deny"))throw new SecurityException("synthetic access revoked");
        if(mode.equals("missing"))throw new FileNotFoundException("synthetic unavailable provider document");
        if(mode.equals("null"))return null;
        if(mode.equals("block-open")){openEntered.countDown();waitRelease();}
        streams++;
        final boolean failRead=mode.equals("io-read"),blockRead=mode.equals("block-read");
        return new InputStream(){
            int position;boolean closed,blocked;
            @Override public int read(byte[] b,int off,int len) throws IOException {
                LocalRestoreWorkerFixture.workerOnly("content provider read");reads++;
                if(closed)throw new IOException("closed stream");
                if(failRead)throw new IOException("synthetic read failure");
                if(blockRead&&!blocked){blocked=true;readEntered.countDown();waitRelease();}
                if(position==uri.data.length)return -1;
                if(len==0)return 0;
                int n=Math.min(Math.min(len,7),uri.data.length-position);
                System.arraycopy(uri.data,position,b,off,n);position+=n;return n;
            }
            @Override public int read() throws IOException{byte[] one=new byte[1];return read(one,0,1)<0?-1:one[0]&255;}
            @Override public void close(){LocalRestoreWorkerFixture.workerOnly("content provider close");closed=true;closes++;}
        };
    }
    void takePersistableUriPermission(Uri uri,int flags){throw new AssertionError("GET_CONTENT permission must not be persisted");}
    private static void waitRelease(){boolean interrupted=false;while(true){try{release.await();break;}catch(InterruptedException e){interrupted=true;}}if(interrupted)Thread.currentThread().interrupt();}
}
class FileUtil {static String readUtf8String(File f){return FakeReader.readText();}}
class OpenableColumns {static final String DISPLAY_NAME="_display_name";}
class Cursor implements AutoCloseable {
    final String name;boolean closed;
    Cursor(String name){this.name=name;}
    boolean moveToFirst(){return name!=null;}
    int getColumnIndex(String column){return 0;}
    int getColumnIndexOrThrow(String column){return 0;}
    String getString(int n){return name;}
    @Override public void close(){LocalRestoreWorkerFixture.workerOnly("metadata cursor close");if(!closed){closed=true;ContentResolver.cursorCloses++;}}
}
class AppRestartHelper {static void triggerRebirth(Context ctx,Intent i){LocalRestoreWorkerFixture.restarts++;}}
class AlertUtil {
    static Runnable confirm;
    static void showConfirm(Context ctx,String title,int icon,String button,boolean red,Runnable r){confirm=r;}
    static void showConfirmIf(Context ctx,String title,int icon,String button,boolean red,BooleanSupplier guard,Runnable listener){
        // Match the real queued display and guarded positive event, not an inline fake dialog.
        AndroidUtilities.runOnUIThread(()->{
            LocalRestoreWorkerFixture.mainOnly("confirmation display guard");
            if(!guard.getAsBoolean())return;
            if(!guard.getAsBoolean())return;
            confirm=()->{LocalRestoreWorkerFixture.mainOnly("confirmation positive guard");if(guard.getAsBoolean())listener.run();};
        });
    }
}
class RadialProgressView {RadialProgressView(Context context){}void setSize(int size){if(size!=96)throw new AssertionError("spinner drawable must use dp(32)");}}
class Toast {static int LENGTH_LONG;static List<String> messages=new ArrayList<>();String message;Toast(String m){message=m;}static Toast makeText(Context c,String m,int l){return new Toast(m);}void show(){LocalRestoreWorkerFixture.mainOnly("Toast");messages.add(message);}}
class AlertDialog {
    static List<AlertDialog> shown=new ArrayList<>();
    interface OnButtonClickListener{void onClick(Object dialog,int which);}interface OnDismissListener{void onDismiss(Object dialog);}
    String title,message,positiveText,negativeText;boolean dismissed,showing,cancelable=true;OnButtonClickListener positive,negative;OnDismissListener onDismiss,preDismiss;
    AlertDialog(Context c,int p){}
    void setTitle(String s){title=s;}void setMessage(String s){LocalRestoreWorkerFixture.mainOnly("dialog message");message=s;}
    void setPositiveButton(String s,OnButtonClickListener l){positiveText=s;positive=l;}void setNegativeButton(String s,OnButtonClickListener l){negativeText=s;negative=l;}
    void show(){LocalRestoreWorkerFixture.mainOnly("show dialog");showing=true;shown.add(this);}boolean isShowing(){return showing;}
    void setCanceledOnTouchOutside(boolean b){}void setCanCancel(boolean b){cancelable=b;}void setCancelable(boolean b){cancelable=b;}
    void dismiss(){LocalRestoreWorkerFixture.mainOnly("dismiss dialog");if(!dismissed){dismissed=true;showing=false;if(preDismiss!=null)preDismiss.onDismiss(this);if(onDismiss!=null)new Handler(Looper.getMainLooper()).post(()->onDismiss.onDismiss(this));}}
    boolean hasButton(int resource){String key="str-"+resource;return key.equals(positiveText)||key.equals(negativeText);}
    void clickButton(int resource){String key="str-"+resource;if(key.equals(positiveText))clickPositive();else if(key.equals(negativeText))clickNegative();else throw new AssertionError("missing visible button "+resource);}
    void clickPositive(){if(positive!=null)positive.onClick(this,0);dismiss();}
    void clickNegative(){if(negative!=null)negative.onClick(this,-1);dismiss();}
    static class Builder {
        final AlertDialog a;Builder(Context c){a=new AlertDialog(c,0);}Builder setTitle(String t){a.title=t;return this;}Builder setMessage(String m){a.message=m;return this;}
        Builder setView(RadialProgressView v,int h){if(h!=48)throw new AssertionError("dialog height uses dp units without pre-scaling");return this;}
        Builder setPositiveButton(String s,OnButtonClickListener l){a.setPositiveButton(s,l);return this;}Builder setNegativeButton(String s,OnButtonClickListener l){a.setNegativeButton(s,l);return this;}
        Builder setOnDismissListener(OnDismissListener l){a.onDismiss=l;return this;}Builder setOnPreDismissListener(OnDismissListener l){a.preDismiss=l;return this;}
        AlertDialog create(){return a;}AlertDialog show(){a.show();return a;}
    }
}
class R {static class string { //RESOURCES
}static class drawable {static final int msg_photo_settings_solar=1;}}
