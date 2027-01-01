import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Callable;
import java.util.function.*;

/** Actual ETG UI, local read gate and synthetic provider; parser/codec byte fidelity is separately
 * tested with real Gson and the real bounded reader. This seam records read/decode ownership. */
public class EtgImportLifecycleFixture extends LocalRestoreWorkerFixture {
    static final String OLD = "{\"exteraconfig\":{\"syntheticKnown\":true}}";
    static final String NEW = "{\"exteraconfig\":{\"syntheticKnown\":false}}";
    static final Uri oldUri=new Uri("synthetic.extera",OLD);
    static final Uri newUri=new Uri("new.extera",NEW);
    static final BaseFragment fragment=new BaseFragment(source);
    static SettingsBackupPickerOrigin<BaseFragment> origin;
    static boolean current=true;
    static BooleanSupplier guard=()->{mainOnly("original latest picker guard");return current;};
    static int selects;

    static void select(Uri uri){
        selects++;
        origin=new SettingsBackupPickerOrigin<>(fragment);
        start(uri,origin,guard);
        drain();
    }
    static void start(Uri uri,SettingsBackupPickerOrigin<BaseFragment> ticket,BooleanSupplier stillCurrent){
        EtgBackupUi.confirmImportAsync(ticket,uri,stillCurrent);
    }
    static void noEtgApply(String stage){
        noWrites(stage);
        require(EtgBackup.applies==0&&EtgBackup.applied==null,stage+": no ETG preference writes");
    }
    static void noPreview(String stage){require(AlertUtil.confirm==null,stage+": no count preview before owning completion");}
    static void noProvider(String stage){require(ContentResolver.opens==0&&ContentResolver.reads==0&&ContentResolver.closes==0,stage+": no provider bytes before worker");}
    static void expectClosed(int n){require(ContentResolver.streams==n&&ContentResolver.closes==n,"each obtained provider stream closes off main exactly once");}
    static void doRead(){require(FakeWorker.pending.size()==1,"one pure ETG worker admitted");FakeWorker.runFirst();}
    static void assertPreview(){require(AlertUtil.confirm!=null,"known-key count confirmation is displayed");require(EtgBackup.counts>=1,"prepared known-key count exists before preview");require(AlertUtil.confirmText!=null&&AlertUtil.confirmText.endsWith(":[1]"),"preview preserves exact one-key count");}
    static Runnable consent(){Runnable yes=AlertUtil.confirm;require(yes!=null,"positive known-key consent");AlertUtil.confirm=null;yes.run();drain();return yes;}
    static void applied(String value){require(EtgBackup.applies==1&&value.equals(EtgBackup.applied),"only current preview applies its selected data exactly once");}
    static void successFresh(){
        current=true;fragment.last=true;fragment.paused=false;source.destroyed=false;source.finishing=false;ContentResolver.mode="valid";FakeWorker.reject=false;
        EtgBackup.counts=0;select(newUri);doRead();drain();assertPreview();noEtgApply("fresh preview");
        consent();applied(NEW);
    }
    static void valid() throws Exception {
        select(oldUri);noProvider("selection");require(EtgBackup.counts==0,"count not computed until worker");noPreview("worker not yet dispatched");noEtgApply("selection");
        doRead();expectClosed(1);require(EtgBackup.reads==1&&EtgBackup.parses==1&&EtgBackup.captures==1,"actual worker seam performed read/decode/parse once");
        noPreview("read completed before UI callback");noEtgApply("read completed");
        FakeWorker.replayLast();drain();assertPreview();require(EtgBackup.counts==1&&AlertUtil.confirmShows==1,"duplicate worker receipt cannot duplicate preview/count");noEtgApply("known-key preview before consent");
        require(AlertUtil.confirmText!=null&&AlertUtil.confirmText.contains("1"),"known-key confirmation retains count text");
        Runnable yes=consent();applied(OLD);yes.run();drain();applied(OLD);
        require(ContentResolver.opens==1,"duplicate worker/positive receipts cannot reopen the URI");
    }
    static void decline() throws Exception {
        select(oldUri);doRead();drain();assertPreview();AlertUtil.confirm=null;
        Handler.advance(300_000);noEtgApply("declined known-key preview");expectClosed(1);checkNoRestart();successFresh();expectClosed(2);
    }
    static void cancelBlocked(String stage,boolean timeout) throws Exception {
        ContentResolver.mode=stage;FakeWorker.deliverCanceled=true;select(oldUri);Thread worker=FakeWorker.startFirst();
        require((stage.equals("block-open")?ContentResolver.openEntered:ContentResolver.readEntered).await(5,TimeUnit.SECONDS),"ETG provider is physically blocked off main");
        AlertDialog progress=reading();
        try {
            responsive();noEtgApply("blocked ETG provider");noPreview("blocked ETG provider");
            // Competing JSON/local restore must not overlap a live shared read gate.
            expectBusy();require(FakeWorker.pending.isEmpty(),"busy ETG reader excludes another restore");
            if(timeout){Handler.advance(300_000);require(lastMessage(R.string.LocalConfigRestoreReadTimeout),"read timeout before consent");}
            else {progress.clickButton(R.string.Cancel);drain();require(!hasMessage(R.string.LocalConfigRestoreReadFailed),"explicit pre-apply cancel quiet");}
            require(progress.dismissed&&FakeWorker.cancels>0,"read-only ETG gate settles before blocked provider returns");
            noEtgApply("canceled old ETG");noPreview("canceled old ETG");
            require(ContentResolver.closes==0,"cancel does not close physically blocked stream on UI");
            ContentResolver.mode="valid";select(newUri);require(FakeWorker.pending.size()==1,"fresh ETG reader admitted after safe cancel");
        }finally{ContentResolver.mode="valid";ContentResolver.release.countDown();FakeWorker.join(worker);}
        expectClosed(1);drain();noPreview("late old ETG result under newer owner");noEtgApply("late old ETG result");
        FakeWorker.replayLast();drain();noPreview("duplicate old result");noEtgApply("duplicate old result");
        require(FakeWorker.pending.size()==1,"old callback cannot release current ETG read");
        doRead();drain();assertPreview();consent();applied(NEW);expectClosed(2);
    }
    static void blockedDecode(boolean timeout) throws Exception {
        EtgBackup.blockValidation=true;FakeWorker.deliverCanceled=true;select(oldUri);Thread worker=FakeWorker.startFirst();
        require(EtgBackup.validationEntered.await(5,TimeUnit.SECONDS),"ETG pure validation physically blocked on worker after provider read");
        expectClosed(1);AlertDialog progress=reading();
        try{responsive();noPreview("worker validation blocked");noEtgApply("worker validation blocked");
            if(timeout)Handler.advance(300_000);else{progress.clickButton(R.string.Cancel);drain();}
            require(progress.dismissed&&FakeWorker.cancels>0,"read-only validation can cancel or time out without main writes");
            EtgBackup.blockValidation=false;select(newUri);require(FakeWorker.pending.size()==1,"new pure operation admitted");
        }finally{EtgBackup.validationRelease.countDown();FakeWorker.join(worker);}
        drain();noPreview("late canceled validation");noEtgApply("late canceled validation");
        FakeWorker.replayLast();drain();noPreview("duplicate canceled validation");
        doRead();drain();assertPreview();consent();applied(NEW);expectClosed(2);
    }
    static void saturatedAfterTimeout() throws Exception {
        ContentResolver.mode="block-read";FakeWorker.deliverCanceled=true;select(oldUri);Thread worker=FakeWorker.startFirst();
        require(ContentResolver.readEntered.await(5,TimeUnit.SECONDS),"old pure ETG worker physically running");
        try{Handler.advance(300_000);require(lastMessage(R.string.LocalConfigRestoreReadTimeout),"old logical deadline expired");
            FakeWorker.reject=true;select(newUri);require(lastMessage(R.string.LocalConfigRestoreReadBusy),"physical executor saturation reported after logical release");
            require(ContentResolver.opens==1&&FakeWorker.pending.isEmpty(),"rejected fresh operation cannot open provider");noEtgApply("saturated pure reader");
        }finally{ContentResolver.mode="valid";ContentResolver.release.countDown();FakeWorker.join(worker);}
        drain();noPreview("old provider completion after rejected newer owner");noEtgApply("old provider receipt");successFresh();expectClosed(2);
    }
    static void cancelQueued(boolean queueReceipt) throws Exception {
        select(oldUri);AlertDialog progress=reading();
        if(queueReceipt){doRead();expectClosed(1);}
        progress.clickButton(R.string.Cancel);drain();noPreview("cancel before main receipt");noEtgApply("cancel before main receipt");
        if(!queueReceipt)noProvider("cancel before physical open");
        require(FakeWorker.pending.isEmpty(),"canceled queued ETG work removed");
        successFresh();expectClosed(queueReceipt?2:1);
    }
    static void stale(String stage,String fault) throws Exception {
        if(fault.equals("uid0"))UserConfig.setUid(0,0);
        select(oldUri);
        if(stage.equals("progress")) { /* invalidate before progress/read receipt */ }
        else {doRead();expectClosed(1);}
        if(stage.equals("display"))Handler.runOneDue(); // worker receipt runs, queued consent show has not.
        if(stage.equals("positive")){drain();assertPreview();}
        if(fault.equals("destroy"))source.destroyed=true;
        else if(fault.equals("finish"))source.finishing=true;
        else if(fault.equals("switch"))UserConfig.selectedAccount=1;
        else if(fault.equals("relog")||fault.equals("uid0"))UserConfig.relogin(0);
        else if(fault.equals("mdc"))MediaDataController.generations[0]++;
        else if(fault.equals("hidden"))fragment.last=false;
        else if(fault.equals("paused"))fragment.paused=true;
        else if(fault.equals("superseded"))current=false;
        else throw new AssertionError(fault);
        if(stage.equals("positive"))consent();
        else{Handler.advance(stage.equals("progress")?500:0);drain();require(AlertUtil.confirm==null,"stale ETG origin cannot display confirmation");}
        noEtgApply("stale "+stage+" "+fault);checkNoRestart();
        if(stage.equals("progress")&&!FakeWorker.pending.isEmpty()){doRead();drain();}
        if(FakeWorker.lastDelivery!=null){FakeWorker.replayLast();drain();}
        noEtgApply("late stale receipt");require(AlertUtil.confirm==null,"stale result cannot recreate confirmation");
        successFresh();
    }
    static void captureFailure() throws Exception {
        EtgBackup.failCapture=true;select(oldUri);
        require(FakeWorker.pending.isEmpty()&&lastMessage(R.string.LocalConfigRestoreReadFailed),"capture failure before worker maps safe local read failure");noProvider("failed config validation capture");noPreview("failed capture");noEtgApply("failed capture");
        EtgBackup.failCapture=false;successFresh();expectClosed(1);
    }
    static void rejectedOrInvalid(String reason) throws Exception {
        Uri selected=oldUri;
        if(reason.equals("reject"))FakeWorker.reject=true;
        else if(reason.equals("null"))ContentResolver.mode="null";
        else if(reason.equals("denied"))ContentResolver.mode="deny";
        else if(reason.equals("io"))ContentResolver.mode="io-read";
        else if(reason.equals("invalid"))selected=new Uri("broken.extera","{broken");
        else if(reason.equals("unknown"))selected=new Uri("unknown.extera","{\"exteraconfig\":{\"syntheticUnknown\":true}}");
        else throw new AssertionError(reason);
        select(selected);
        if(!reason.equals("reject"))doRead();
        drain();noEtgApply("invalid or rejected ETG");require(AlertUtil.confirm==null,"no positive consent for unreadable/no-known-key ETG");checkNoRestart();
        if(reason.equals("reject"))require(lastMessage(R.string.LocalConfigRestoreReadBusy),"worker saturation shows busy without provider read");
        if(reason.equals("unknown"))require(BulletinFactory.errors==1,"no-known-key feedback after successful pure read");
        successFresh();
    }
    static void deadline(boolean exact) throws Exception {
        select(oldUri);doRead();SystemClock.elapsedOffset=exact?45_000:44_999;drain();
        if(exact){noPreview("elapsed deadline reached even if UI watchdog delayed");noEtgApply("expired read receipt");require(lastMessage(R.string.LocalConfigRestoreReadTimeout),"ETG elapsed deadline uses no-apply timeout");successFresh();}
        else {assertPreview();noEtgApply("last admissible read millisecond before consent");Handler.advance(300_000);consent();applied(OLD);}
    }
    static void mixedStage() throws Exception {
        origin=new SettingsBackupPickerOrigin<>(fragment);
        SettingsBackupHelper.routeSettingsFromUri(source,oldUri,guard,uri->start(uri,origin,guard));
        drain();require(FakeWorker.pending.size()==1,"metadata-only stage submitted");noProvider("metadata-only stage");
        require(ContentResolver.queries==0,"metadata not queried on main");
        FakeWorker.runFirst();require(ContentResolver.queries==1&&ContentResolver.cursorCloses==1,"metadata cursor closed off main");
        noProvider("metadata completed before owning main route");noPreview("metadata receipt queued");noEtgApply("metadata receipt queued");
        drain();require(FakeWorker.pending.size()==1,"non-JSON route submits new pure ETG read stage");noProvider("non-JSON route must not open/cache provider on metadata continuation");
        FakeWorker.replayLast();drain();require(FakeWorker.pending.size()==1,"duplicate metadata receipt cannot consume newer ETG stage");noProvider("duplicate metadata");
        doRead();drain();assertPreview();noEtgApply("prepared ETG preview");consent();applied(OLD);expectClosed(1);
    }
    static void busyPositive() throws Exception {
        select(oldUri);doRead();drain();assertPreview();
        Runnable oldConsent=AlertUtil.confirm;AlertUtil.confirm=null;
        mode=Mode.PENDING;
        // Independent legacy JSON confirmed API can become active after ETG preview gate released.
        apply();drain();doRead();drain();require(imports==1&&outstanding!=null,"actual JSON/faves apply remains pending");
        oldConsent.run();drain();require(EtgBackup.applies==0,"ETG consent cannot overlap pending JSON/faves writes");
        require(lastMessage(R.string.LocalConfigRestoreBusy),"busy positive reports shared local restore busy");
        settle(SettingsBackupHelper.LocalRestoreResult.SUCCESS);
        oldConsent.run();drain();require(EtgBackup.applies==0,"replayed busy positive is one-shot and cannot mutate after gate frees");
        // New owner can still apply ETG after legitimate fresh consent.
        EtgBackup.counts=0;select(newUri);doRead();drain();assertPreview();consent();applied(NEW);
    }
    static void busyRead() throws Exception {
        mode=Mode.PENDING;apply();drain();doRead();drain();require(imports==1&&outstanding!=null,"JSON/faves already admitted");
        select(oldUri);require(FakeWorker.pending.isEmpty()&&EtgBackup.captures==0,"busy apply excludes ETG admission/read");
        require(lastMessage(R.string.LocalConfigRestoreBusy),"busy ETG selection shows local restore busy");noProvider("busy ETG");
        require(EtgBackup.applies==0,"busy rejected ETG cannot write");settle(SettingsBackupHelper.LocalRestoreResult.SUCCESS);
        EtgBackup.counts=0;select(newUri);doRead();drain();assertPreview();consent();applied(NEW);
    }
    static void staleRestart(String kind) throws Exception {
        select(oldUri);doRead();drain();assertPreview();consent();applied(OLD);
        AlertDialog restart=last();require(lastMessage(R.string.RestartAppToTakeEffect),"successful ETG offers restart");require(restart.positive!=null,"restart positive exists");
        if(kind.equals("newer")){EtgBackup.counts=0;select(newUri);require(FakeWorker.pending.size()==1,"newer ETG read active");}
        else if(kind.equals("relog"))UserConfig.relogin(0);
        else if(kind.equals("switch"))UserConfig.selectedAccount=1;
        else if(kind.equals("destroy"))source.destroyed=true;
        else if(kind.equals("guard"))current=false;
        else if(kind.equals("paused"))fragment.paused=true;
        restart.clickPositive();drain();require(restarts==0,"stale ETG restart must not kill new local operation or wrong session");
        if(kind.equals("newer")){doRead();drain();assertPreview();require(EtgBackup.applies==1,"old restart did not apply newer unconfirmed preview");}
    }
    static void applyFailure() throws Exception {
        select(oldUri);doRead();drain();assertPreview();EtgBackup.onEtgApply=()->{throw new IllegalStateException("synthetic partial failure");};
        Runnable yes=consent();require(EtgBackup.applies==1&&lastMessage(R.string.LocalConfigRestoreFailed),"actual apply exception shows partial-safe generic error");checkNoRestart();
        yes.run();drain();require(EtgBackup.applies==1,"failed actual apply cannot replay same consent");
        EtgBackup.onEtgApply=null;EtgBackup.counts=0;select(newUri);doRead();drain();assertPreview();consent();require(EtgBackup.applies==2&&NEW.equals(EtgBackup.applied),"fresh ETG can apply after shared gate releases failure");
    }
    static void directThreadGuard() throws Exception {
        final SettingsBackupHelper.EtgImportPreview[] preview={null};
        SettingsBackupHelper.prepareEtgImport(source,oldUri,guard,p->{mainOnly("prepared preview callback");preview[0]=p;});
        drain();doRead();drain();require(preview[0]!=null&&preview[0].isCurrent(),"prepared direct API preview current on main");noEtgApply("direct preview");
        final java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();
        Thread wrong=new Thread(()->{try{require(!preview[0].isCurrent()&&!preview[0].canRestart()&&preview[0].apply()==-1,"off-main direct API cannot apply or restart");}catch(Throwable e){failure.set(e);}});
        wrong.start();wrong.join(5000);require(!wrong.isAlive()&&failure.get()==null,"off-main rejection without consuming legitimate main consent");
        noEtgApply("off-main attempt");require(preview[0].isCurrent()&&preview[0].apply()==1&&preview[0].canRestart(),"main apply valid once after rejected off-main call");applied(OLD);
        require(preview[0].apply()==-1&&!preview[0].isCurrent(),"duplicate direct apply rejected");applied(OLD);
    }
    static void zeroApplied() throws Exception {
        select(oldUri);doRead();drain();assertPreview();EtgBackup.appliedCount=0;consent();
        require(EtgBackup.applies==1,"exactly one attempted actual ETG apply");checkNoRestart();
        require(BulletinFactory.success==0,"zero applied must not be announced as successful restore");
    }
    static void freshRestart() throws Exception {
        select(oldUri);doRead();drain();assertPreview();consent();applied(OLD);
        AlertDialog restart=last();require(lastMessage(R.string.RestartAppToTakeEffect),"current ETG successful apply prompts restart");restart.clickPositive();drain();require(restarts==1,"fresh restart action allowed only current gate/session");
    }
    static void asyncFileValid() throws Exception {
        EtgBackup.legacyFileValue=OLD;
        EtgBackupUi.confirmImportAsync(fragment,new File("harmless.extera"));drain();
        noProvider("built-in chat File path");noPreview("chat File read not yet executed");noEtgApply("chat File selection");
        require(EtgBackup.legacyReads==0,"built-in chat no synchronous legacy read");
        doRead();noPreview("chat worker receipt before UI");require(EtgBackup.reads==1&&EtgBackup.parses==1,"chat File parse occurred only on worker");
        drain();assertPreview();noEtgApply("chat File preview before consent");consent();applied(OLD);
    }
    static void asyncFileOtherAccount() {
        // Notification bubble account B stays independent of selected account A.
        require(UserConfig.selectedAccount==0,"main app stays on account A");
        BaseFragment bubble = new BaseFragment(source);
        bubble.fixedAccount = 1;
        EtgBackup.legacyFileValue=OLD;
        EtgBackupUi.confirmImportAsync(bubble,new File("harmless.extera"));drain();
        require(FakeWorker.pending.isEmpty()&&EtgBackup.reads==0,"off-account bubble must not read or retarget");
        noPreview("off-account bubble");noEtgApply("off-account bubble");
        require(BulletinFactory.errors==1&&("str-"+R.string.OEGeneralImportEtgSwitchAccount).equals(BulletinFactory.lastError),
                "off-account bubble explains how to continue instead of silently ignoring the tap");
        require(UserConfig.selectedAccount==0,"the app does not switch accounts without consent");
    }
    static void asyncFileStale(String reason) throws Exception {
        EtgBackup.legacyFileValue=OLD;
        EtgBackupUi.confirmImportAsync(fragment,new File("old.extera"));drain();doRead();drain();assertPreview();
        Runnable old=AlertUtil.confirm;AlertUtil.confirm=null;
        if(reason.equals("relog"))UserConfig.relogin(0);
        else if(reason.equals("hidden"))fragment.last=false;
        else if(reason.equals("superseded")){
            EtgBackup.legacyFileValue=NEW;EtgBackup.counts=0;
            EtgBackupUi.confirmImportAsync(fragment,new File("new.extera"));drain();require(FakeWorker.pending.size()==1,"new File selection supersedes prior consent");
        }
        old.run();drain();noEtgApply("old File consent stale");
        if(reason.equals("superseded")){doRead();drain();assertPreview();consent();applied(NEW);}
        else{fragment.last=true;EtgBackup.legacyFileValue=NEW;EtgBackup.counts=0;EtgBackupUi.confirmImportAsync(fragment,new File("new.extera"));drain();doRead();drain();assertPreview();consent();applied(NEW);}
        noProvider("File import never opens URI provider");require(EtgBackup.legacyReads==0,"chat import never falls back to sync read");
    }
    static void legacyCompatibility() {
        EtgBackup.legacyFileValue=OLD;
        File backing=new File("synthetic.extera");
        require(EtgBackupUi.confirmImport(fragment,backing),"legacy File entry accepts work");
        drain();noPreview("file not yet read");doRead();drain();assertPreview();noEtgApply("legacy preview");
        Runnable stale=AlertUtil.confirm;AlertUtil.confirm=null;
        UserConfig.relogin(0);stale.run();drain();noEtgApply("legacy consent from previous login");
        EtgBackup.legacyFileValue="invalid";
        require(EtgBackupUi.confirmImport(fragment,backing),"File contents unknown until worker returns");
        drain();doRead();drain();noPreview("invalid legacy file");noEtgApply("invalid legacy file");
        EtgBackup.legacyFileValue=OLD;
        require(!EtgBackupUi.handleFileTap(fragment,new File("synthetic.txt"),"synthetic.txt"),"unrelated suffix");
        require(EtgBackupUi.handleFileTap(fragment,new File("SYNTHETIC.EXTERA"),null),"case-insensitive ETG suffix");
        drain();doRead();drain();assertPreview();noEtgApply("legacy tap preview");
        AlertUtil.confirm=null;
        require(EtgBackupUi.handleFileTap(fragment,new File("opaque-filename"),"Backup.Extera"),"document name fallback");
        drain();doRead();drain();assertPreview();consent();applied(OLD);
        require(EtgBackup.legacyReads==0,"legacy caller never uses synchronous parse");
    }
    static void legacyParsed(boolean stale) {
        EtgBackup.legacyFileValue=OLD;
        require(!EtgBackupUi.confirmImport(fragment,new JsonObject("{}")),"unknown object rejected");
        require(EtgBackupUi.confirmImport(fragment,new JsonObject(OLD)),"known object accepted");
        drain();doRead();drain();assertPreview();
        if(stale){UserConfig.relogin(0);consent();noEtgApply("object consent belongs to prior login");}
        else {consent();applied(OLD);}
    }
    public static void main(String[] args) throws Exception {
        String s=args[0];
        switch(s){
            case "valid":valid();break;case "decline":decline();break;case "legacy-compatibility":legacyCompatibility();break;
            case "mixed-stage":mixedStage();break;case "parsed-valid":legacyParsed(false);break;case "parsed-stale":legacyParsed(true);break;case "async-file":asyncFileValid();break;case "file-other-account":asyncFileOtherAccount();break;case "file-relog":asyncFileStale("relog");break;case "file-hidden":asyncFileStale("hidden");break;case "file-superseded":asyncFileStale("superseded");break;case "capture-failure":captureFailure();break;case "apply-failure":applyFailure();break;case "direct-thread-guard":directThreadGuard();break;case "busy-positive":busyPositive();break;case "busy-read":busyRead();break;case "zero-applied":zeroApplied();break;case "fresh-restart":freshRestart();break;
            case "cancel-decode":blockedDecode(false);break;case "timeout-decode":blockedDecode(true);break;case "saturated-after-timeout":saturatedAfterTimeout();break;
            case "cancel-open":cancelBlocked("block-open",false);break;case "cancel-read":cancelBlocked("block-read",false);break;
            case "timeout-open":cancelBlocked("block-open",true);break;case "timeout-read":cancelBlocked("block-read",true);break;
            case "cancel-queued":cancelQueued(false);break;case "cancel-receipt":cancelQueued(true);break;
            case "reject":case "null":case "denied":case "io":case "invalid":case "unknown":rejectedOrInvalid(s);break;
            case "deadline-exact":deadline(true);break;case "deadline-before":deadline(false);break;
            default:if(s.startsWith("restart-"))staleRestart(s.substring(8));else if(s.startsWith("stale-")){String[] parts=s.split("-");stale(parts[1],parts[2]);}else throw new AssertionError(s);
        }
    }
}

/** Pure reader + known-count and apply seam; no Android preferences. Reading stream uses the same
 * synthetic physical provider as prior JSON lifecycle tests. Real ETG codec/parser parity separate. */
class EtgBackup {
    static int reads,parses,counts,applies,captures;
    static int appliedCount=1;
    static boolean failCapture,blockValidation;
    static final java.util.concurrent.CountDownLatch validationEntered=new java.util.concurrent.CountDownLatch(1),validationRelease=new java.util.concurrent.CountDownLatch(1);
    static Runnable onEtgApply;
    static String applied;
    static final String EXTENSION=".extera";
    static JsonObject readBackupForImport(ContentResolver resolver,Uri uri) throws IOException {
        EtgImportLifecycleFixture.workerOnly("ETG deobfuscation/read");reads++;
        InputStream input=resolver.openInputStream(uri);
        if(input==null)throw new IOException("synthetic provider returned null");
        try(input){String content=new String(input.readAllBytes(),StandardCharsets.UTF_8);parses++;
            EtgImportLifecycleFixture.workerOnly("ETG parse");
            if(content.equals("{broken"))throw new JsonParseException("synthetic malformed backing document");
            return new JsonObject(content);}
    }
    static JsonObject readBackupForImport(File file)throws IOException{
        EtgImportLifecycleFixture.workerOnly("legacy-origin asynchronous ETG File read");
        reads++;
        if(legacyFileValue==null)throw new AssertionError("URI must not be copied into File");
        parses++;
        return legacyFileValue.equals("invalid")?null:new JsonObject(legacyFileValue);
    }
    static String legacyFileValue;
    static int legacyReads;
    static JsonObject readBackup(File file){
        if(file==null)return null;
        legacyReads++;
        // Synchronous public boolean compatibility path is separate from asynchronous user-facing call sites.
        if(legacyFileValue==null)throw new AssertionError("URI must not use legacy synchronous File parse");
        return legacyFileValue.equals("invalid")?null:new JsonObject(legacyFileValue);
    }
    static int countKnownKeys(JsonObject root){if(legacyFileValue==null)EtgImportLifecycleFixture.workerOnly("known ETG key count");counts++;return root!=null&&root.payload.contains("syntheticKnown")?1:0;}
    static int applyBackup(JsonObject root){EtgImportLifecycleFixture.mainOnly("ETG preference apply");applies++;applied=root.payload;if(onEtgApply!=null)onEtgApply.run();return appliedCount;}
    static ImportValidation captureImportValidation(){EtgImportLifecycleFixture.mainOnly("ETG immutable validation snapshot");captures++;if(failCapture)throw new IllegalStateException("synthetic capture failure");return new ImportValidation();}
    static final class ImportValidation {
        PreparedImport prepare(JsonObject root){EtgImportLifecycleFixture.workerOnly("ETG prepared validation");
            if(blockValidation){validationEntered.countDown();boolean interrupted=false;while(true){try{validationRelease.await();break;}catch(InterruptedException e){interrupted=true;}}if(interrupted)Thread.currentThread().interrupt();}
            return new PreparedImport(root,countKnownKeys(root));}
    }
    static final class PreparedImport {
        final JsonObject root;final int known;
        PreparedImport(JsonObject root,int known){this.root=root;this.known=known;}
        public int countKnownKeys(){return known;}
    }
    static int applyPreparedImport(PreparedImport plan){return applyBackup(plan.root);}
    static String buildBackup(boolean encrypt){throw new AssertionError("export not under test");}
    static String generateBackupName(){throw new AssertionError("export not under test");}
}
class BaseFragment {
    Activity activity;boolean last=true,paused;
    BaseFragment(Activity activity){this.activity=activity;}
    int fixedAccount=-1;
    int getCurrentAccount(){return fixedAccount<0?UserConfig.selectedAccount:fixedAccount;}
    boolean isPaused(){return paused;}
    Activity getParentActivity(){return activity;}
    boolean isLastFragment(){return last;}
    ParentLayout getParentLayout(){return new ParentLayout();}
    void showDialog(AlertDialog dialog){EtgImportLifecycleFixture.mainOnly("restart dialog");dialog.show();}
}
class ParentLayout {void rebuildAllFragmentViews(boolean a,boolean b){EtgImportLifecycleFixture.mainOnly("rebuild views");}}
/** Original picker token doubles separate actual registry tests; identity logic mirrors the synthetic per-slot epoch. */
class SettingsBackupPickerOrigin<F extends BaseFragment> {
    final F owner;final Activity activity;final int account=UserConfig.selectedAccount;
    final UserConfig.AccountSession token=UserConfig.getInstance(account).getAccountSession();
    final long generation=MediaDataController.generations[account];
    SettingsBackupPickerOrigin(F fragment){owner=fragment;activity=fragment.activity;}
    F currentFragment(){EtgImportLifecycleFixture.mainOnly("weak picker origin");return owner.last&&owner.activity==activity&&!activity.destroyed&&!activity.finishing&&owner.getCurrentAccount()==account&&account==UserConfig.selectedAccount&&UserConfig.getInstance(account).getAccountSession()==token&&MediaDataController.generations[account]==generation?owner:null;}
    Activity currentActivity(){F current=currentFragment();return current==null?null:current.activity;}
}
class LocaleController {
    static final LocaleController INSTANCE=new LocaleController();static LocaleController getInstance(){return INSTANCE;}
    static String getString(int resource){return "str-"+resource;}
    static String formatString(int resource,Object... params){return "fmt-"+resource+":"+java.util.Arrays.toString(params);}
    void recreateFormatters(){EtgImportLifecycleFixture.mainOnly("recreate formatters");}
}
class Theme {static void reloadAllResources(Activity activity){EtgImportLifecycleFixture.mainOnly("reload resources");}}
class MessagesController {static int UPDATE_MASK_CHAT=1;}
class NotificationCenter {
    static final int reloadInterface=1,updateInterfaces=2,mainUserInfoChanged=3,dialogFiltersUpdated=4,dialogsNeedReload=5;
    static NotificationCenter getInstance(int account){return new NotificationCenter();}
    void postNotificationName(int code,Object... values){EtgImportLifecycleFixture.mainOnly("notify settings change");}
}
class BulletinFactory {
    static int errors,success;static String lastError,lastSuccess;
    static BulletinFactory of(BaseFragment fragment){return new BulletinFactory();}
    BulletinFactory createErrorBulletin(String text){EtgImportLifecycleFixture.mainOnly("ETG error bulletin");errors++;lastError=text;return this;}
    BulletinFactory createSimpleBulletin(int icon,String text){EtgImportLifecycleFixture.mainOnly("ETG result bulletin");success++;lastSuccess=text;return this;}
    void show(){EtgImportLifecycleFixture.mainOnly("show bulletin");}
}
class ShareUtil {static void shareFile(Activity activity,File file){throw new AssertionError("export not under test");}}

/** Import paths must use the bounded restore worker, never the global export queue. */
class Utilities { static final Queue globalQueue=new Queue(); static class Queue {
    void postRunnable(Runnable r){throw new AssertionError("ETG imports must not use the unguarded export queue");}
}}
