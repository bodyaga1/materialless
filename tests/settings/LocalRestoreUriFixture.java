import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;

/** Actual restore owner and actual streaming reader with a synthetic ContentResolver.
 * No Android provider, account database or user file is touched. */
public class LocalRestoreUriFixture extends LocalRestoreWorkerFixture {
    static final String OLD = "{\"userconfing\":{\"title\":\"Настройки 🌿\"}}";
    static final String NEW = "{\"mainconfig\":{\"fontSize\":15}}";
    static final Uri oldUri = new Uri("synthetic-settings.json",OLD);
    static final Uri newUri = new Uri("new-settings.json",NEW);
    static boolean routeCurrent=true;
    static int otherRoutes;
    static Uri otherUri;
    static void route(Uri uri){
        SettingsBackupHelper.routeSettingsFromUri(source,uri,
                ()->{mainOnly("picker origin guard");return routeCurrent;},
                resolved->{mainOnly("legacy other-format route");otherRoutes++;otherUri=resolved;});
        drain();
    }
    static void noRoute(String action){require(AlertUtil.confirm==null&&otherRoutes==0,action+": no JSON confirmation or other-format callback");noProvider(action);noWrites(action);}

    static void select(Uri uri){SettingsBackupHelper.importSettingsFromUri(source,uri);drain();}
    static void confirm(){Runnable pending=AlertUtil.confirm;require(pending!=null,"the selected URI needs explicit import confirmation");AlertUtil.confirm=null;pending.run();drain();}
    static void noProvider(String event){require(ContentResolver.opens==0&&ContentResolver.reads==0&&ContentResolver.closes==0,event+": no provider content access allowed");}
    static void noPendingReader(){require(FakeWorker.pending.isEmpty(),"no worker admitted");}
    static void prepare(Uri uri){select(uri);require(AlertUtil.confirm!=null,"confirmation for selected URI");confirm();}
    static void expectClosed(int streams){require(ContentResolver.streams==streams&&ContentResolver.closes==streams,"each opened stream closed on its reader thread");}
    static void requireOnlyFreshApply(String payload){require(imports==1&&payload.equals(appliedPayload),"current owner alone applies expected selected backup");}
    static void freshSuccess(){mode=Mode.SUCCESS;select(newUri);confirm();runFresh();requireOnlyFreshApply(NEW);require(lastMessage(R.string.RestartAppToTakeEffect),"successful fresh URI restore reports normal restart prompt");}

    static void directValid() throws Exception {
        mode=Mode.SUCCESS;select(oldUri);
        require(AlertUtil.confirm!=null,"direct URI selection opens the existing confirmation");
        noProvider("before confirm");noPendingReader();noWrites("before confirm");
        confirm();require(FakeWorker.pending.size()==1,"confirmed selected URI queues pure reader");
        noProvider("after confirmation before worker");noWrites("before worker");
        FakeWorker.runFirst();require(ContentResolver.opens==1&&ContentResolver.reads>0&&ContentResolver.lastUri==oldUri,"worker opens original selected provider URI once");
        expectClosed(1);require(GsonUtil.readerCalls==1,"one streaming reader parse");
        noWrites("parsed/closed URI before main ownership continuation");
        FakeWorker.replayLast();drain();requireOnlyFreshApply(OLD);
        require(lastMessage(R.string.RestartAppToTakeEffect),"ordinary direct URI restore outcome");
        require(ContentResolver.opens==1,"duplicate parsed result cannot reopen provider");
    }
    static void declineOrNull(boolean isNull) {
        select(isNull?null:oldUri);
        if(isNull)require(AlertUtil.confirm==null,"null selected URI cannot present an import confirmation");
        else{require(AlertUtil.confirm!=null,"decline a selected backup confirmation");AlertUtil.confirm=null;}
        Handler.advance(300_000);noPendingReader();noProvider("declined or null selection");
        noWrites("declined or null selection");checkNoRestart();
    }
    static void providerFailure(String kind) throws Exception {
        Uri selected=oldUri;
        int expectedClosed=0;
        int expectedMessage=R.string.LocalConfigRestoreInvalidFile;
        switch(kind){
            case "null-stream":ContentResolver.mode="null";break;
            case "denied":ContentResolver.mode="deny";expectedMessage=R.string.LocalConfigRestoreReadFailed;break;
            case "missing":ContentResolver.mode="missing";break;
            case "io-read":ContentResolver.mode="io-read";expectedClosed=1;break;
            case "invalid":selected=new Uri("invalid.json","{broken");expectedClosed=1;break;
            case "null-root":selected=new Uri("null-root.json","null");expectedClosed=1;break;
            case "parser-failure":selected=new Uri("synthetic.json","{unexpected}");expectedClosed=1;expectedMessage=R.string.LocalConfigRestoreReadFailed;break;
            default:throw new AssertionError(kind);
        }
        prepare(selected);noProvider("failed URI still not opened until worker");
        FakeWorker.runFirst();require(ContentResolver.opens==1,"one attempted provider open");expectClosed(expectedClosed);
        noWrites("failed provider/parser result before main");drain();noWrites("failed provider/parser result");checkNoRestart();
        require(lastMessage(expectedMessage),"failure mapped to localized generic local import outcome, no URI/error detail");
        ContentResolver.mode="valid";freshSuccess();expectClosed(expectedClosed+1);
    }
    static void canceledOrTimedOutWorker(String stage, boolean timeout) throws Exception {
        ContentResolver.mode=stage;FakeWorker.deliverCanceled=true;
        prepare(oldUri);Thread worker=FakeWorker.startFirst();
        require((stage.equals("block-open")?ContentResolver.openEntered:ContentResolver.readEntered).await(5,TimeUnit.SECONDS),"provider physically blocked on worker");
        AlertDialog progress=reading();
        try{
            responsive();noWrites("blocked provider");
            select(newUri);require(lastMessage(R.string.LocalConfigRestoreBusy)&&AlertUtil.confirm==null,"competing URI blocked before provider open");
            require(ContentResolver.opens==1&&ContentResolver.closes==0,"in-flight provider exclusively owned by pure old reader");
            if(timeout){Handler.advance(300_000);require(lastMessage(R.string.LocalConfigRestoreReadTimeout),"read timeout reports no apply");}
            else{progress.clickButton(R.string.Cancel);drain();require(!hasMessage(R.string.LocalConfigRestoreReadFailed)&&!hasMessage(R.string.LocalConfigRestoreInvalidFile),"pre-apply provider cancellation silent");}
            noWrites("canceled/timed-out provider");require(progress.dismissed&&FakeWorker.cancels>0,"read-only gate/receipt canceled");
            require(ContentResolver.closes==0,"main cancellation does not close an actively blocked provider stream on main");
            ContentResolver.mode="valid";
            select(newUri);confirm();require(FakeWorker.pending.size()==1,"fresh URI owner admitted while canceled pure provider operation returns");
        }finally{ContentResolver.mode="valid";ContentResolver.release.countDown();FakeWorker.join(worker);}
        expectClosed(1);drain();noWrites("old provider completion under newer URI owner");
        FakeWorker.replayLast();drain();noWrites("duplicate old result ignored under newer URI owner");
        mode=Mode.SUCCESS;runFresh();requireOnlyFreshApply(NEW);expectClosed(2);require(ContentResolver.opens==2,"each confirmed URI opened at most once");
    }
    static void cancelQueued() throws Exception {
        prepare(oldUri);AlertDialog progress=reading();noProvider("reader queued but not run");
        progress.clickButton(R.string.Cancel);drain();noPendingReader();noProvider("canceled before reader opens provider");noWrites("queued URI canceled");
        freshSuccess();require(ContentResolver.opens==1,"only fresh selected provider was opened");expectClosed(1);
    }
    static void cancelQueuedReceipt() throws Exception {
        prepare(oldUri);AlertDialog progress=reading();FakeWorker.runFirst();expectClosed(1);noWrites("provider read/closed before main apply");
        progress.clickButton(R.string.Cancel);drain();noWrites("Cancel wins before parsed receipt");checkNoRestart();freshSuccess();expectClosed(2);
    }
    static void staleSelection(String fault,boolean receiptAlreadyQueued) throws Exception {
        if(fault.equals("uid0"))UserConfig.setUid(0,0);
        select(oldUri);require(AlertUtil.confirm!=null,"initial confirmation");noProvider("selected but unconfirmed URI");
        if(receiptAlreadyQueued){confirm();FakeWorker.runFirst();expectClosed(1);noWrites("read/closed stale URI awaiting main");}
        switch(fault){
            case "destroy":source.destroyed=true;break;
            case "switch":UserConfig.selectedAccount=1;break;
            case "relog":case "uid0":UserConfig.relogin(0);break;
            default:throw new AssertionError(fault);
        }
        if(!receiptAlreadyQueued){confirm();noPendingReader();noProvider("old confirmation rejected by original session/activity");}
        else{drain();noWrites("stale parsed URI not applied");FakeWorker.replayLast();drain();}
        noWrites("stale selected URI");checkNoRestart();source.destroyed=false;freshSuccess();
        require(ContentResolver.opens==(receiptAlreadyQueued?2:1),"fresh session gets its own selected URI only");expectClosed(receiptAlreadyQueued?2:1);
    }
    static void mixedJson(String metadataMode,boolean revokeOnlyAfterConfirm) throws Exception {
        ContentResolver.mode=metadataMode;
        Uri selected=new Uri("SETTINGS.JSON",OLD);
        route(selected);noRoute("mixed selection before inspecting metadata");
        require(FakeWorker.pending.size()==1&&ContentResolver.queries==0,"metadata inspection submitted off main");
        FakeWorker.runFirst();noRoute("metadata result before owner main continuation");
        require(ContentResolver.queries==1,"one metadata query; no stream open");
        int expectedCursors=metadataMode.equals("valid")?1:0;
        require(ContentResolver.cursors==expectedCursors&&ContentResolver.cursorCloses==expectedCursors,"metadata cursor closed exactly once if opened");
        drain();require(AlertUtil.confirm!=null&&otherRoutes==0,"JSON metadata leads to standard explicit confirmation only");
        noProvider("after metadata route before overwrite confirmation");noPendingReader();
        ContentResolver.mode="valid";confirm();
        if(revokeOnlyAfterConfirm)routeCurrent=false; // explicit confirmation now owns authorized transfer independently of picker fragment
        noProvider("confirmed mixed JSON before reader executes");
        require(FakeWorker.pending.size()==1,"confirmed mixed JSON submits one actual provider reader");
        mode=Mode.SUCCESS;runFresh();requireOnlyFreshApply(OLD);require(ContentResolver.opens==1,"mixed JSON opens provider only after confirmation");expectClosed(1);
    }
    static void mixedOtherFormat() throws Exception {
        Uri other=new Uri("synthetic.etgbackup","synthetic other format, not a JSON read");
        route(other);noRoute("other-format metadata pending");
        FakeWorker.runFirst();noRoute("metadata result pending main");
        drain();require(otherRoutes==1&&otherUri==other&&AlertUtil.confirm==null,"non-JSON routed once to existing main consumer");
        noProvider("non-JSON metadata route does not read bytes");require(ContentResolver.cursorCloses==1,"other-format name cursor closed");
        FakeWorker.replayLast();drain();require(otherRoutes==1,"duplicate metadata receipt cannot re-route other format");
        freshSuccess();require(ContentResolver.opens==1,"fresh known JSON confirms and opens after metadata gate released");
    }
    static void mixedCancelOrTimeout(boolean timeout) throws Exception {
        ContentResolver.mode="block-metadata";FakeWorker.deliverCanceled=true;
        route(oldUri);Thread worker=FakeWorker.startFirst();
        require(ContentResolver.metadataEntered.await(5,TimeUnit.SECONDS),"metadata provider physically blocked off main");
        try{
            responsive();AlertDialog progress=reading();noRoute("metadata blocked");
            if(timeout){Handler.advance(300_000);require(lastMessage(R.string.LocalConfigRestoreReadTimeout),"metadata timeout uses read-only no-apply outcome");}
            else{progress.clickButton(R.string.Cancel);drain();}
            require(progress.dismissed&&FakeWorker.cancels>0,"metadata owner canceled before any provider byte read");
            noRoute("metadata canceled/timed out");
            ContentResolver.mode="valid";select(newUri);confirm();require(FakeWorker.pending.size()==1,"new URI owner admitted while canceled metadata task unwinds");
        }finally{ContentResolver.mode="valid";ContentResolver.release.countDown();FakeWorker.join(worker);}
        drain();noProvider("late metadata under fresh owner");noWrites("late metadata under fresh owner");
        require(otherRoutes==0&&AlertUtil.confirm==null&&FakeWorker.pending.size()==1,"stale classifier cannot route or present another confirmation");
        require(ContentResolver.cursorCloses==1,"late metadata cursor still closed normally");
        mode=Mode.SUCCESS;runFresh();requireOnlyFreshApply(NEW);expectClosed(1);
    }
    static void mixedStale(String reason,boolean afterConfirmationShown) throws Exception {
        route(oldUri);FakeWorker.runFirst();noRoute("metadata decoded before main receipt");
        if(afterConfirmationShown){drain();require(AlertUtil.confirm!=null,"classification shows confirmation before origin changes");}
        if(reason.equals("guard"))routeCurrent=false;
        else if(reason.equals("relog"))UserConfig.relogin(0);
        else if(reason.equals("destroy"))source.destroyed=true;
        else throw new AssertionError(reason);
        if(afterConfirmationShown)confirm();else drain();
        noRoute("stale metadata/confirmation cannot open selected document");noPendingReader();
        require(ContentResolver.cursorCloses==1,"only metadata cursor acquired and closed");
        source.destroyed=false;routeCurrent=true;freshSuccess();expectClosed(1);
    }
    static void mixedGuardAlreadyInvalid() {
        routeCurrent=false;route(oldUri);noRoute("picker origin already stale at entry");noPendingReader();require(ContentResolver.queries==0,"stale picker must not query metadata");
    }
    static void mixedMetadataRejected() {
        FakeWorker.reject=true;route(oldUri);noRoute("metadata worker rejected");require(ContentResolver.queries==0,"rejected metadata job cannot access provider");
        require(lastMessage(R.string.LocalConfigRestoreReadBusy),"worker rejection maps read busy");
        FakeWorker.reject=false;freshSuccess();expectClosed(1);
    }
    static Runnable queuedTimer(long delay){
        return Handler.queue.stream().filter(job->job.at()==Handler.now+delay).map(Handler.Job::run).findFirst()
                .orElseThrow(()->new AssertionError("expected queued read-stage timer "+delay));
    }
    static void staleQueuedDisplay(boolean mixed,String reason) throws Exception {
        if(mixed){
            route(oldUri);FakeWorker.runFirst();
            // Process classification/quiet gate release alone, leaving the real confirmation display queued.
            Handler.runOneDue();require(ContentResolver.cursorCloses==1,"metadata completed before queued confirmation");
        }else{
            SettingsBackupHelper.importSettingsFromUri(source,oldUri);
        }
        require(AlertUtil.confirm==null,"confirmation is posted, not shown inline");noProvider("before delayed confirmation display");
        if(reason.equals("guard"))routeCurrent=false;
        else if(reason.equals("destroy"))source.destroyed=true;
        else if(reason.equals("switch"))UserConfig.selectedAccount=1;
        else if(reason.equals("relog"))UserConfig.relogin(0);
        else throw new AssertionError(reason);
        drain();noRoute("stale pending confirmation must never show or open provider");noPendingReader();
        source.destroyed=false;routeCurrent=true;freshSuccess();expectClosed(1);
    }
    static void guardedKnownSelection(String point) throws Exception {
        if(point.equals("initial"))routeCurrent=false;
        SettingsBackupHelper.importSettingsFromUri(source,oldUri,()->{mainOnly("known-picker origin guard");return routeCurrent;});
        if(point.equals("display"))routeCurrent=false;
        drain();
        if(point.equals("initial")||point.equals("display")){
            noRoute("known URI picker already stale or stale before queued confirmation display");noPendingReader();
        }else{
            require(AlertUtil.confirm!=null,"current known picker can show confirmation");
            if(point.equals("positive"))routeCurrent=false;
            confirm();
            if(point.equals("positive")){
                noRoute("old known URI confirmation cannot admit reader after picker invalidates");noPendingReader();
            }else if(point.equals("confirmed")){
                routeCurrent=false; // an already accepted explicit URI confirmation keeps Activity/session authorization
                mode=Mode.SUCCESS;runFresh();requireOnlyFreshApply(OLD);expectClosed(1);return;
            }else throw new AssertionError(point);
        }
        routeCurrent=true;freshSuccess();expectClosed(1);
    }
    static void mixedStageAba() throws Exception {
        route(oldUri);noRoute("metadata stage initially admitted");
        Runnable oldProgress=queuedTimer(150),oldWatchdog=queuedTimer(45_000);
        FakeWorker.runFirst();Runnable oldReceipt=FakeWorker.lastDelivery;drain();
        require(AlertUtil.confirm!=null&&otherRoutes==0,"first metadata receipt yields JSON confirmation");
        confirm();require(FakeWorker.pending.size()==1,"second read stage has its own queued worker");
        // Metadata and JSON use the same origin; the first result and its timers
        // must never retire or reroute the new read stage. Model already-enqueued
        // callbacks even though the old scheduled timer entries were removed.
        FakeWorker.replayLast();drain();noProvider("old metadata receipt while JSON stage pending");noWrites("old metadata receipt while second owner reading");
        require(AlertUtil.confirm==null&&otherRoutes==0&&FakeWorker.pending.size()==1,"stale metadata callback cannot present second confirmation or release JSON read");
        oldProgress.run();drain();require(!hasMessage(R.string.LocalConfigRestoreReading),"canceled old metadata progress cannot show during new stage before its own delay");
        oldWatchdog.run();drain();require(!hasMessage(R.string.LocalConfigRestoreReadTimeout)&&FakeWorker.pending.size()==1,"stale metadata watchdog cannot cancel JSON read");
        FakeWorker.runFirst();expectClosed(1);noWrites("new JSON parsed before owning continuation");
        Thread oldCallback=new Thread(()->{try{oldReceipt.run();}catch(Throwable error){FakeWorker.threadFailure.set(error);}},"synthetic-late-metadata-receipt");oldCallback.setDaemon(true);oldCallback.start();FakeWorker.join(oldCallback);
        mode=Mode.SUCCESS;drain();requireOnlyFreshApply(OLD);
        require(AlertUtil.confirm==null&&otherRoutes==0&&ContentResolver.opens==1,"old metadata result cannot reroute or duplicate JSON apply");
    }
    static void oneShotConfirmation(boolean mixed) throws Exception {
        if(mixed){route(oldUri);FakeWorker.runFirst();drain();}
        else select(oldUri);
        Runnable positive=AlertUtil.confirm;require(positive!=null,"capture positive confirmation event");
        mode=Mode.SUCCESS;confirm();runFresh();requireOnlyFreshApply(OLD);expectClosed(1);
        positive.run();drain();
        require(FakeWorker.pending.isEmpty()&&imports==1&&ContentResolver.opens==1&&otherRoutes==0,"a duplicate positive callback after fast completion cannot re-admit a read");
        require(lastMessage(R.string.RestartAppToTakeEffect),"original successful receipt remains unchanged");
    }
    static void directFileControl() throws Exception {
        // A synthetic file in the test's isolated working directory is the only
        // disk fixture in these scenarios. URI cases never create a cache file.
        File chosen=new File("synthetic-direct-file.json");Files.writeString(chosen.toPath(),OLD,StandardCharsets.UTF_8);
        try{
            SettingsBackupHelper.importSettings(source,chosen);drain();require(AlertUtil.confirm!=null,"legacy File route still asks confirmation");
            require(GsonUtil.readerCalls==0,"legacy file not parsed before confirm");noPendingReader();noProvider("legacy File route");
            confirm();require(FakeWorker.pending.size()==1,"legacy File uses same pure reader lane");noWrites("legacy file queued");
            mode=Mode.SUCCESS;runFresh();requireOnlyFreshApply(OLD);noProvider("legacy File read uses file not URI provider");
            require(chosen.isFile()&&Files.readString(chosen.toPath(),StandardCharsets.UTF_8).equals(OLD),"chosen original file preserved unchanged");
        }finally{Files.deleteIfExists(chosen.toPath());}
    }
    public static void main(String[] args) throws Exception {
        switch(args[0]){
            case "valid":directValid();break;
            case "decline":declineOrNull(false);break;
            case "null-uri":declineOrNull(true);break;
            case "null-stream":case "denied":case "missing":case "io-read":case "invalid":case "null-root":case "parser-failure":providerFailure(args[0]);break;
            case "cancel-open":canceledOrTimedOutWorker("block-open",false);break;
            case "cancel-read":canceledOrTimedOutWorker("block-read",false);break;
            case "timeout-read":canceledOrTimedOutWorker("block-read",true);break;
            case "cancel-queued":cancelQueued();break;
            case "cancel-receipt":cancelQueuedReceipt();break;
            case "stale-confirm-destroy":staleSelection("destroy",false);break;
            case "stale-confirm-switch":staleSelection("switch",false);break;
            case "stale-confirm-relog":staleSelection("relog",false);break;
            case "stale-confirm-uid0":staleSelection("uid0",false);break;
            case "stale-receipt-destroy":staleSelection("destroy",true);break;
            case "stale-receipt-switch":staleSelection("switch",true);break;
            case "stale-receipt-relog":staleSelection("relog",true);break;
            case "stale-receipt-uid0":staleSelection("uid0",true);break;
            case "mixed-json":mixedJson("valid",false);break;
            case "mixed-metadata-null":mixedJson("metadata-null",false);break;
            case "mixed-metadata-denied":mixedJson("metadata-denied",false);break;
            case "mixed-confirmed-guard-changes":mixedJson("valid",true);break;
            case "mixed-other":mixedOtherFormat();break;
            case "mixed-cancel":mixedCancelOrTimeout(false);break;
            case "mixed-timeout":mixedCancelOrTimeout(true);break;
            case "mixed-stale-guard":mixedStale("guard",false);break;
            case "mixed-stale-relog":mixedStale("relog",false);break;
            case "mixed-stale-destroy":mixedStale("destroy",false);break;
            case "mixed-stale-confirm-guard":mixedStale("guard",true);break;
            case "mixed-stale-confirm-relog":mixedStale("relog",true);break;
            case "mixed-guard-initial":mixedGuardAlreadyInvalid();break;
            case "mixed-metadata-rejected":mixedMetadataRejected();break;
            case "mixed-display-stale-guard":staleQueuedDisplay(true,"guard");break;
            case "mixed-display-stale-destroy":staleQueuedDisplay(true,"destroy");break;
            case "mixed-display-stale-relog":staleQueuedDisplay(true,"relog");break;
            case "direct-display-stale-switch":staleQueuedDisplay(false,"switch");break;
            case "direct-display-stale-destroy":staleQueuedDisplay(false,"destroy");break;
            case "direct-display-stale-relog":staleQueuedDisplay(false,"relog");break;
            case "known-guard-initial":guardedKnownSelection("initial");break;
            case "known-guard-display":guardedKnownSelection("display");break;
            case "known-guard-positive":guardedKnownSelection("positive");break;
            case "known-guard-confirmed":guardedKnownSelection("confirmed");break;
            case "mixed-stage-aba":mixedStageAba();break;
            case "mixed-one-shot":oneShotConfirmation(true);break;
            case "direct-one-shot":oneShotConfirmation(false);break;
            case "file-control":directFileControl();break;
            default:throw new AssertionError(args[0]);
        }
    }
}
