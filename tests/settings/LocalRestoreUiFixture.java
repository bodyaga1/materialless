import java.io.*;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.concurrent.Callable;
import java.util.concurrent.RejectedExecutionException;

/** Fake Activity/dialog lifecycle and callback transport; production UI members are injected by Python. */
public class LocalRestoreUiFixture {
    enum Mode { SUCCESS, EMPTY, PENDING, THROW }
    static Mode mode;
    static boolean invalidFile, readFailure;
    static int imports, restarts;
    static Consumer<SettingsBackupHelper.LocalRestoreResult> outstanding;
    static void reset(Mode next) {
        mode=next; invalidFile=readFailure=false; imports=0; restarts=0; outstanding=null;
        AndroidUtilities.reset(); CloudPayloadWorker.reset();
        UserConfig.selectedAccount=0; UserConfig.ids=new long[]{101,202}; UserConfig.sessions=new UserConfig.AccountSession[]{new UserConfig.AccountSession(101),new UserConfig.AccountSession(202)}; MediaDataController.generations=new long[]{0,0};
        ApplicationLoader.mainInterfacePaused=false; AlertDialog.failShow=AlertDialog.failDismiss=false; AlertDialog.shown.clear(); AlertDialog.postedDismissals.clear(); AlertUtil.confirm=null; Toast.messages.clear();
    }
    static Activity act=new Activity(); static File file=new File("synthetic.json");
    static void confirm() { Runnable confirmation=AlertUtil.confirm; if(confirmation==null) throw new AssertionError("missing confirmation"); AlertUtil.confirm=null; confirmation.run(); }
    static void startApply() { SettingsBackupHelper.importSettingsConfirmed(act,file); }
    static void apply() { startApply(); AndroidUtilities.advance(0); }
    static void settle(SettingsBackupHelper.LocalRestoreResult result) { Consumer<SettingsBackupHelper.LocalRestoreResult> callback=outstanding; outstanding=null; if(callback==null) throw new AssertionError("not pending"); callback.accept(result); }
    static void require(boolean value,String label) { if(!value) throw new AssertionError(label); }
    static void checkLast(int resource) { require(last().message.equals("str-"+resource),"expected message "+resource+" got "+last().message); }
    static AlertDialog last() { require(!AlertDialog.shown.isEmpty(),"no dialog"); return AlertDialog.shown.get(AlertDialog.shown.size()-1); }
    static int countMessage(int resource) { int n=0; for(AlertDialog dialog:AlertDialog.shown) if(dialog.message.equals("str-"+resource))n++; return n; }
    static void fullSuccess() {
        reset(Mode.SUCCESS); UserConfig.ids[0]=0; apply();
        require(imports==1,"UID 0 device settings supported"); require(AlertDialog.shown.size()==1,"prefs-only result immediate, no progress flash");
        checkLast(R.string.RestartAppToTakeEffect); last().click(); require(restarts==1,"current restart works");
        apply(); MediaDataController.generations[0]++; last().click(); require(restarts==1,"same UID session cleanup invalidates restart, even UID zero");
    }
    static void noCompatibleAndInvalid() {
        reset(Mode.EMPTY); apply(); checkLast(R.string.CloudConfigNoSupportedSettings); last().click(); require(restarts==0,"empty cannot restart");
        reset(Mode.SUCCESS); invalidFile=true; apply(); checkLast(R.string.LocalConfigRestoreInvalidFile); require(imports==0,"invalid parse not imported");
        invalidFile=false; apply(); checkLast(R.string.RestartAppToTakeEffect); require(imports==1,"invalid file releases UI gate");
    }
    static void pendingBusyHidden() {
        reset(Mode.PENDING); apply(); checkLast(R.string.LocalConfigRestorePending); AlertDialog progress=last();
        require(countMessage(R.string.RestartAppToTakeEffect)==0,"pending cannot show restart");
        SettingsBackupHelper.importSettings(act,file); checkLast(R.string.LocalConfigRestoreBusy); require(imports==1,"busy entry cannot launch another restore");
        progress.click(); require(progress.dismissed,"Hide closes progress without cancellation");
        apply(); checkLast(R.string.LocalConfigRestoreBusy); require(imports==1,"hidden still gated");
        settle(SettingsBackupHelper.LocalRestoreResult.SUCCESS);
        // Real Dialog delivers its ordinary onDismiss listener asynchronously. A
        // queued storage completion may arrive before that message is dispatched.
        for (Runnable pending : AlertDialog.postedDismissals) pending.run();
        require(Toast.messages.contains("str-"+R.string.LocalConfigRestoreCompleted),"hidden completion gives nonmodal feedback");
        require(countMessage(R.string.RestartAppToTakeEffect)==0,"hidden completion does not expose restart button");
        mode=Mode.SUCCESS; apply(); checkLast(R.string.RestartAppToTakeEffect); require(imports==2,"terminal callback releases gate");
    }
    static void failedStickers() {
        reset(Mode.PENDING); apply(); AlertDialog progress=last(); settle(SettingsBackupHelper.LocalRestoreResult.STICKERS_FAILED);
        require(progress.dismissed,"progress released on sticker failure"); checkLast(R.string.LocalConfigRestoreStickersFailed); last().click(); require(restarts==0,"sticker failure cannot restart");
        apply(); settle(SettingsBackupHelper.LocalRestoreResult.SETTINGS_RESTORED_STICKERS_FAILED); checkLast(R.string.LocalConfigRestorePartiallyCompleted); last().click(); require(restarts==0,"mixed partial restore cannot restart");
        mode=Mode.THROW; apply(); checkLast(R.string.LocalConfigRestoreFailed); last().click(); require(restarts==0,"synchronous exception warns about partial changes");
    }
    static void staleConfirmation() {
        reset(Mode.SUCCESS); SettingsBackupHelper.importSettings(act,file); AndroidUtilities.advance(0); UserConfig.selectedAccount=1; confirm(); require(imports==0,"slot switch invalidates confirmation");
        UserConfig.selectedAccount=0; SettingsBackupHelper.importSettings(act,file); AndroidUtilities.advance(0); UserConfig.ids[0]=303; confirm(); require(imports==0,"same slot replacement invalidates confirmation");
        SettingsBackupHelper.importSettings(act,file); AndroidUtilities.advance(0); MediaDataController.generations[0]++; confirm(); require(imports==0,"same UID session cleanup invalidates confirmation");
        SettingsBackupHelper.importSettings(act,file); AndroidUtilities.advance(0); act.destroyed=true; confirm(); require(imports==0,"destroyed source cannot import"); act.destroyed=false;
        SettingsBackupHelper.importSettings(act,file); act.destroyed=true; AndroidUtilities.advance(0);
        require(AlertUtil.confirm==null&&imports==0,"destroyed original owner must not show delayed File confirmation");act.destroyed=false;
    }
    static void staleResult() {
        reset(Mode.PENDING); apply(); AlertDialog progress=last(); UserConfig.selectedAccount=1; settle(SettingsBackupHelper.LocalRestoreResult.SUCCESS);
        require(progress.dismissed,"stale account progress dismissed"); require(countMessage(R.string.RestartAppToTakeEffect)==0,"stale result no restart");
        apply(); MediaDataController.generations[1]++; settle(SettingsBackupHelper.LocalRestoreResult.SUCCESS); require(countMessage(R.string.RestartAppToTakeEffect)==0,"same UID session cleanup suppresses stale result");
        apply(); act.destroyed=true; settle(SettingsBackupHelper.LocalRestoreResult.SUCCESS); require(countMessage(R.string.RestartAppToTakeEffect)==0,"dead activity no restart"); act.destroyed=false;
        apply(); ApplicationLoader.mainInterfacePaused=true; settle(SettingsBackupHelper.LocalRestoreResult.SUCCESS); require(countMessage(R.string.RestartAppToTakeEffect)==0,"background source no restart");
        ApplicationLoader.mainInterfacePaused=false; mode=Mode.SUCCESS; apply(); checkLast(R.string.RestartAppToTakeEffect); require(imports==5,"stale results still release gate");
    }
    static void oldRestartAndDuplicate() {
        reset(Mode.SUCCESS); apply(); AlertDialog first=last(); mode=Mode.PENDING; apply(); Consumer<SettingsBackupHelper.LocalRestoreResult> previous=outstanding;
        first.click(); require(restarts==0,"old restart cannot kill pending import"); settle(SettingsBackupHelper.LocalRestoreResult.SUCCESS); AlertDialog next=last(); checkLast(R.string.RestartAppToTakeEffect);
        first.click(); require(restarts==0,"old restart cannot fire after newer completion");
        mode=Mode.PENDING; apply(); previous.accept(SettingsBackupHelper.LocalRestoreResult.SUCCESS); require(countMessage(R.string.RestartAppToTakeEffect)==2,"duplicate old result ignored");
        next.click(); require(restarts==0,"second old restart also blocked"); settle(SettingsBackupHelper.LocalRestoreResult.SUCCESS); last().click(); require(restarts==1,"fresh restart works after all writes settled");
    }
    static void vanishedWindow() {
        reset(Mode.PENDING); apply(); AlertDialog.failDismiss=true; AlertDialog.failShow=true;
        settle(SettingsBackupHelper.LocalRestoreResult.SUCCESS);
        require(restarts==0,"vanished window cannot reboot or propagate exception");
        AlertDialog.failDismiss=AlertDialog.failShow=false; mode=Mode.SUCCESS; apply(); checkLast(R.string.RestartAppToTakeEffect); require(imports==2,"terminal display exception releases gate");
        reset(Mode.PENDING); AlertDialog.failShow=true; apply();
        AlertDialog.failShow=false; apply(); checkLast(R.string.LocalConfigRestoreBusy); require(imports==1,"progress presentation failure cannot release pending gate");
        settle(SettingsBackupHelper.LocalRestoreResult.STICKERS_FAILED); require(Toast.messages.contains("str-"+R.string.LocalConfigRestoreStickersFailed),"hidden failed progress still reports honest terminal failure");
    }
    static void readThenSaveProgress() {
        reset(Mode.PENDING); CloudPayloadWorker.defer=true; startApply();
        require(imports==0&&AlertDialog.shown.isEmpty(),"reading pending before any changes or spinner flash");
        AndroidUtilities.advance(150);checkLast(R.string.LocalConfigRestoreReading);AlertDialog reading=last();
        require(reading.positiveLabel.equals("str-"+R.string.Cancel),"prewrite dialog honestly offers Cancel");
        CloudPayloadWorker.runFirst();require(imports==0,"worker receipt waits for main application");AndroidUtilities.advance(0);
        require(reading.dismissed&&imports==1&&CloudPayloadWorker.cancels==0,"programmatic read dismissal cannot cancel completed read or apply twice");
        checkLast(R.string.LocalConfigRestorePending);AlertDialog saving=last();
        require(saving!=reading&&saving.positiveLabel.equals("str-"+R.string.Hide),"write phase uses existing non-canceling Hide progress");
        CloudPayloadWorker.replayLast();AndroidUtilities.advance(0);require(imports==1,"duplicate read result cannot repeat main preferences while favorites pending");
        reading.click();require(!saving.dismissed,"stale reading button cannot cancel postwrite work");
        saving.click();settle(SettingsBackupHelper.LocalRestoreResult.SUCCESS);
        require(Toast.messages.contains("str-"+R.string.LocalConfigRestoreCompleted)&&restarts==0,"saving Hide still yields nonmodal truthful completion");
    }
    static void cancelReadAndTimeout() {
        reset(Mode.SUCCESS); CloudPayloadWorker.defer=true;startApply();AndroidUtilities.advance(150);checkLast(R.string.LocalConfigRestoreReading);
        last().click();require(imports==0&&CloudPayloadWorker.cancels==1,"Cancel retires pure read and changes nothing");
        CloudPayloadWorker.forceLate=true;CloudPayloadWorker.runFirst();AndroidUtilities.advance(0);
        require(imports==0&&countMessage(R.string.RestartAppToTakeEffect)==0,"late result after Cancel is ignored");
        CloudPayloadWorker.defer=false;apply();checkLast(R.string.RestartAppToTakeEffect);require(imports==1,"cancel releases gate for retry");
        reset(Mode.SUCCESS); CloudPayloadWorker.defer=true;startApply();AndroidUtilities.advance(150);last().dismiss();
        require(CloudPayloadWorker.cancels==1&&imports==0,"back/dismiss during read genuinely cancels");
        CloudPayloadWorker.forceLate=true;CloudPayloadWorker.runFirst();AndroidUtilities.advance(0);require(imports==0,"late back-canceled read ignored");
        reset(Mode.SUCCESS);CloudPayloadWorker.defer=true;startApply();AndroidUtilities.advance(45_000);checkLast(R.string.LocalConfigRestoreReadTimeout);
        require(imports==0&&CloudPayloadWorker.cancels==1&&restarts==0,"pure timeout makes no changes and cancels worker receipt");
        CloudPayloadWorker.forceLate=true;CloudPayloadWorker.runFirst();AndroidUtilities.advance(0);require(imports==0,"late timed-out worker never applies");
        CloudPayloadWorker.defer=false;apply();checkLast(R.string.RestartAppToTakeEffect);require(imports==1,"timeout releases gate for retry");
        reset(Mode.SUCCESS);CloudPayloadWorker.reject=true;apply();checkLast(R.string.LocalConfigRestoreReadBusy);require(imports==0,"worker busy has prewrite result");
        CloudPayloadWorker.reject=false;readFailure=true;apply();checkLast(R.string.LocalConfigRestoreReadFailed);require(imports==0&&restarts==0,"unexpected worker error is sanitized/no changes");
        readFailure=false;apply();checkLast(R.string.RestartAppToTakeEffect);require(imports==1,"read failure releases gate for retry");
    }
    static void staleReadingOwner() {
        reset(Mode.SUCCESS);CloudPayloadWorker.defer=true;startApply();UserConfig.relogin(0);CloudPayloadWorker.runFirst();AndroidUtilities.advance(0);
        require(imports==0&&AlertDialog.shown.isEmpty(),"old same-UID worker receipt cannot write new login");
        CloudPayloadWorker.defer=false;apply();checkLast(R.string.RestartAppToTakeEffect);require(imports==1,"fresh session can import");
        reset(Mode.SUCCESS);CloudPayloadWorker.defer=true;UserConfig.ids[0]=0;startApply();UserConfig.relogin(0);CloudPayloadWorker.runFirst();AndroidUtilities.advance(0);
        require(imports==0,"old UID0 session token also cannot authorize new prewrite phase");
        CloudPayloadWorker.defer=false;apply();checkLast(R.string.RestartAppToTakeEffect);require(imports==1,"valid UID0 remains supported");
        reset(Mode.SUCCESS);CloudPayloadWorker.defer=true;startApply();act.destroyed=true;CloudPayloadWorker.runFirst();AndroidUtilities.advance(0);
        require(imports==0&&AlertDialog.shown.isEmpty(),"destroyed source before result applies no settings or stale dialog");act.destroyed=false;
        CloudPayloadWorker.defer=false;apply();checkLast(R.string.RestartAppToTakeEffect);require(imports==1,"destroyed owner releases gate");
        reset(Mode.SUCCESS);CloudPayloadWorker.defer=true;startApply();MediaDataController.generations[0]++;CloudPayloadWorker.runFirst();AndroidUtilities.advance(0);
        require(imports==0,"media cleanup generation remains part of reading owner identity");
    }
    public static void main(String[] args) { fullSuccess(); noCompatibleAndInvalid(); pendingBusyHidden(); failedStickers(); staleConfirmation(); staleResult(); oldRestartAndDuplicate(); vanishedWindow(); readThenSaveProgress(); cancelReadAndTimeout(); staleReadingOwner(); System.out.println("Actual UI restore wrapper: queued read and previous lifecycle scenarios passed"); }
}
class SettingsBackupHelper {
    //PRODUCTION_RESULT
    static void importLocalSettings(JsonObject json,Consumer<LocalRestoreResult> callback) throws JSONException {
        LocalRestoreUiFixture.imports++;
        switch(LocalRestoreUiFixture.mode) {
            case SUCCESS: callback.accept(LocalRestoreResult.SUCCESS);break;
            case EMPTY: callback.accept(LocalRestoreResult.NO_COMPATIBLE);break;
            case PENDING: LocalRestoreUiFixture.outstanding=callback;break;
            case THROW: throw new JSONException("synthetic commit error");
        }
    }
    static String getString(int resource){return "str-"+resource;}
    static int dp(int value){return value*3;}
//PRODUCTION
}
class Context { ContentResolver getContentResolver(){return new ContentResolver();} }
class ContentResolver {}
class Uri {}
class Activity extends Context { boolean destroyed,finishing; boolean isFinishing(){return finishing;} boolean isDestroyed(){return destroyed;} }
class Intent { Intent(Context context, Class<?> activity){} }
class LaunchActivity {}
class ApplicationLoader { static boolean mainInterfacePaused; static final Context applicationContext=new Context(); }
class UserConfig { static int selectedAccount; static long[] ids; static AccountSession[] sessions; final int account; UserConfig(int a){account=a;} static UserConfig getInstance(int a){return new UserConfig(a);} long getClientUserId(){return ids[account];}static final class AccountSession{final long userId;AccountSession(long uid){userId=uid;}}AccountSession getAccountSession(){if(sessions[account].userId!=ids[account])sessions[account]=new AccountSession(ids[account]);return sessions[account];}boolean matchesAccountSession(AccountSession expected){return expected!=null&&expected.userId>0&&expected==getAccountSession();}static void relogin(int a){sessions[a]=new AccountSession(ids[a]);} }
class MediaDataController { static long[] generations; final int account; MediaDataController(int account){this.account=account;} static MediaDataController getInstance(int a){return new MediaDataController(a);} long getFaveStickerImportGeneration(){return generations[account];} }
class AndroidUtilities { static void executeOnUIThread(Runnable r){r.run();}static Activity findActivity(Context context){return context instanceof Activity?(Activity)context:null;}
    record Job(Runnable run,long at,long sequence){} static long now,sequence; static PriorityQueue<Job> tasks=new PriorityQueue<>(Comparator.comparingLong(Job::at).thenComparingLong(Job::sequence));
    static void reset(){now=sequence=0;tasks.clear();}static void runOnUIThread(Runnable r){runOnUIThread(r,0);}static void runOnUIThread(Runnable r,long delay){tasks.add(new Job(r,now+Math.max(0,delay),sequence++));}static void cancelRunOnUIThread(Runnable r){tasks.removeIf(j->j.run()==r);}
    static void advance(long millis){long end=now+millis;int limit=0;while(!tasks.isEmpty()&&tasks.peek().at()<=end){if(++limit>1000)throw new AssertionError("UI scheduling loop");Job job=tasks.remove();now=job.at();job.run().run();}now=end;}
}
class Looper {static final Looper main=new Looper();static Looper myLooper(){return main;}static Looper getMainLooper(){return main;}}
class SystemClock {static long elapsedRealtime(){return AndroidUtilities.now;}static long uptimeMillis(){return AndroidUtilities.now;}}
class CloudPayloadWorker {static boolean defer,reject,forceLate;static int cancels;static Queue<Task<?>> pending=new ArrayDeque<>();static Runnable lastReceipt;
    CloudPayloadWorker(String name){}static void reset(){defer=reject=forceLate=false;cancels=0;pending.clear();lastReceipt=null;}
    <T> Runnable submit(Callable<T> work,BiConsumer<T,Throwable> callback){if(reject)throw new RejectedExecutionException();Task<T> task=new Task<>(work,callback);if(defer)pending.add(task);else task.run();return ()->{if(!task.canceled){task.canceled=true;cancels++;}};}
    static void runFirst(){Task<?> task=pending.remove();task.run();}static void replayLast(){if(lastReceipt==null)throw new AssertionError("no worker receipt");lastReceipt.run();}
    static final class Task<T>{final Callable<T> work;final BiConsumer<T,Throwable> callback;boolean canceled;Task(Callable<T> w,BiConsumer<T,Throwable> c){work=w;callback=c;}void run(){if(canceled&&!forceLate)return;T value=null;Throwable failure=null;try{value=work.call();}catch(Throwable e){failure=e;}final T result=value;final Throwable error=failure;lastReceipt=()->callback.accept(result,error);lastReceipt.run();}}
}
class LocalSettingsBackupReader {static JsonObject read(File file)throws IOException{if(LocalRestoreUiFixture.invalidFile)throw new IOException("synthetic invalid file");if(LocalRestoreUiFixture.readFailure)throw new IllegalStateException("synthetic private file data");return new JsonObject();}
    static JsonObject read(ContentResolver resolver,Uri uri)throws IOException{throw new AssertionError("URI route covered by LocalRestoreUriFixture");}
    static boolean isJsonUri(ContentResolver resolver,Uri uri){throw new AssertionError("URI metadata covered by LocalRestoreUriFixture");}
}
class EtgBackup {
    // These are compile-only for the older JSON-only scenarios. The separate
    // EtgImportLifecycleFixture supplies its own controlled ETG core.
    static ImportValidation captureImportValidation(){throw new AssertionError("unexpected ETG capture in JSON-only fixture");}
    static JsonObject readBackupForImport(File file)throws IOException{throw new AssertionError("unexpected ETG File read");}
    static JsonObject readBackupForImport(ContentResolver resolver,Uri uri)throws IOException{throw new AssertionError("unexpected ETG URI read");}
    static int applyPreparedImport(PreparedImport plan){throw new AssertionError("unexpected ETG apply");}
    static final class ImportValidation {PreparedImport prepare(JsonObject root){throw new AssertionError("unexpected ETG prepare");}}
    static final class PreparedImport {int countKnownKeys(){throw new AssertionError("unexpected ETG count");}}
}
class JsonParseException extends RuntimeException{JsonParseException(String message){super(message);}}
class FileLog {static void e(Throwable t){}}
class JSONException extends Exception { JSONException(String s){super(s);} }
class JsonObject { JsonObject deepCopy(){return new JsonObject();} }
class GsonUtil {static JsonObject toJsonObject(String s){return LocalRestoreUiFixture.invalidFile?null:new JsonObject();}}
class FileUtil {static String readUtf8String(File f){return "synthetic";}}
class AppRestartHelper {static void triggerRebirth(Context ctx,Intent i){LocalRestoreUiFixture.restarts++;}}
class AlertUtil { static Runnable confirm; static void showConfirm(Context ctx,String title,int icon,String button,boolean red,Runnable r){confirm=r;}
    static void showConfirmIf(Context ctx,String title,int icon,String button,boolean red,BooleanSupplier guard,Runnable listener){
        AndroidUtilities.runOnUIThread(()->{if(!guard.getAsBoolean())return;if(!guard.getAsBoolean())return;confirm=()->{if(guard.getAsBoolean())listener.run();};});
    }
}
class RadialProgressView {RadialProgressView(Context context){} void setSize(int size){if(size!=96)throw new AssertionError("spinner drawable must use dp(32)");} }
class Toast { static int LENGTH_LONG; static List<String> messages=new ArrayList<>(); String message; Toast(String m){message=m;} static Toast makeText(Context c,String m,int l){return new Toast(m);} void show(){messages.add(message);} }
class AlertDialog {
    static List<AlertDialog> shown=new ArrayList<>(); static List<Runnable> postedDismissals=new ArrayList<>(); static boolean failShow,failDismiss;
    interface OnButtonClickListener {void onClick(Object dialog,int which);}
    interface OnDismissListener {void onDismiss(Object dialog);}
    String title,message,positiveLabel; boolean dismissed,showing; OnButtonClickListener positive; OnDismissListener onDismiss,preDismiss;
    AlertDialog(Context c,int p){}
    void setTitle(String s){title=s;} void setMessage(String s){message=s;} void setPositiveButton(String s,OnButtonClickListener l){positiveLabel=s;positive=l;}
    void show(){if(failShow)throw new IllegalStateException("synthetic window token gone");showing=true;shown.add(this);} boolean isShowing(){return showing;}
    void setCanceledOnTouchOutside(boolean b){}
    void dismiss(){if(failDismiss)throw new IllegalStateException("synthetic window token gone");if(!dismissed){dismissed=true;showing=false;if(preDismiss!=null)preDismiss.onDismiss(this);if(onDismiss!=null)postedDismissals.add(()->onDismiss.onDismiss(this));}}
    void click(){if(positive!=null)positive.onClick(this,0);dismiss();}
    static class Builder {
        final AlertDialog a; Builder(Context c){a=new AlertDialog(c,0);} Builder setTitle(String t){a.title=t;return this;} Builder setMessage(String m){a.message=m;return this;}
        Builder setView(RadialProgressView v,int h){if(h!=48)throw new AssertionError("dialog height uses dp units without pre-scaling");return this;} Builder setPositiveButton(String s,OnButtonClickListener l){a.positiveLabel=s;a.positive=l;return this;} Builder setOnDismissListener(OnDismissListener l){a.onDismiss=l;return this;} Builder setOnPreDismissListener(OnDismissListener l){a.preDismiss=l;return this;}
        AlertDialog create(){return a;} AlertDialog show(){a.show();return a;}
    }
}
class R { static class string { //RESOURCES
} static class drawable { static final int msg_photo_settings_solar=1; } }
