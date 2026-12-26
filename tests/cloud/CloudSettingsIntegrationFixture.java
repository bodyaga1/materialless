// JVM fixture: compile with the real CloudSettingsHelper and CloudOperationGate.
// Fakes: Android services, UI feedback, settings capture/import, worker mailbox and Telegram storage.

import java.io.*;
import java.util.*;
import java.util.function.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.regex.*;
import java.util.zip.*;

public class CloudIntegrationAudit {
    static final CloudSettingsHelper helper = CloudSettingsHelper.getInstance();
    static final String MANIFEST="neko_settings_manifest_v2", PREFIX="neko_settings_v2_";
    static boolean tombstone(CloudStorageHelper storage) {
        return storage.backing.getOrDefault(MANIFEST,"").startsWith("deleted_v2:");
    }
    static String generationChunk(String pointer,int chunk) {
        return PREFIX+pointer.split(":")[1]+"_"+chunk;
    }
    static void untilPointerMutation(CloudStorageHelper storage) {
        while (!storage.pending.isEmpty() && !MANIFEST.equals(storage.pending.get(0).target())) storage.ackFirst();
        expect(storage.pending.size()==1 && MANIFEST.equals(storage.pending.get(0).target()),"expected in-flight pointer setter");
    }
    static void leaveUnverifiedPointer(CloudStorageHelper storage, String json, List<Result> results) {
        SettingsBackupHelper.current=json;
        helper.sync(collect(results));runQueued();untilPointerMutation(storage);
        storage.deferDate=true;storage.ackFirst();Handler.advance(46_000);
        storage.deferDate=false;
    }
    record Result(boolean ok, String error) {}
    static String fixture(int seed) { return fixture(seed, 14_400); }
    static String fixture(int seed, int size) {
        Random random = new Random(seed);
        byte[] bytes = new byte[size];
        random.nextBytes(bytes);
        return "{\"fixture\":\""+java.util.Base64.getEncoder().encodeToString(bytes)+"\"}";
    }
    static void expect(boolean v, String message) { if (!v) throw new AssertionError(message); }
    static void result(List<Result> results, boolean ok, String detail) {
        expect(results.size()==1 && results.get(0).ok == ok, detail + ": " + results);
    }
    static void runQueued() { Handler.advance(0); }
    static void mainOnly(String action) { expect(Looper.myLooper() == Looper.getMainLooper(), action + " must run on main"); }
    static void workerOnly(String action) { expect(Looper.myLooper() != Looper.getMainLooper(), action + " must run off main"); }
    static Utilities.Callback2<Boolean,String> collect(List<Result> results) { return (ok,error) -> { mainOnly("result callback"); results.add(new Result(ok,error)); }; }
    static void pendingLocalWork(List<Result> results, CloudStorageHelper storage, String purpose) {
        expect(results.isEmpty(), purpose + " not yet completed");
        expect(storage.pending.isEmpty(), purpose + " cannot mutate until continuation");
        expect(SettingsBackupHelper.imported == null, purpose + " cannot import until continuation");
    }
    static void assertMainResponsive() {
        boolean[] ran={false};
        new Handler(Looper.getMainLooper()).post(() -> ran[0]=true);
        runQueued();
        expect(ran[0], "main can execute unrelated work while local worker blocked");
    }
    static void seedRemote(CloudStorageHelper storage, String json, boolean gzip) throws Exception {
        String payload=json;
        if (gzip) {
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try (GZIPOutputStream out=new GZIPOutputStream(bytes)) { out.write(json.getBytes(StandardCharsets.UTF_8)); }
            payload=java.util.Base64.getEncoder().encodeToString(bytes.toByteArray());
            storage.backing.put("neko_settings_encoding", "gzip_base64_v1");
        }
        int count=(payload.length()+2999)/3000;
        storage.backing.put("neko_settings",String.valueOf(count));
        storage.backing.put("neko_settings_updated_at","1234");
        for(int i=0;i<count;i++)storage.backing.put("neko_settings_"+i,payload.substring(i*3000,Math.min((i+1)*3000,payload.length())));
    }
    static void seedKnownCloudDate(CloudStorageHelper storage, String json) throws Exception {
        seedRemote(storage,json,true);
        List<Long> dates=new ArrayList<>();
        helper.fetchCloudSyncedDate(dates::add); runQueued();
        expect(dates.equals(List.of(1234L))&&helper.getCloudSyncedDate()==1234L,"seed known verified date");
    }
    static void assertLocalFailureClean(CloudStorageHelper storage, List<Result> results, long lastGoodDate) {
        result(results,false,"local worker failure settled once");
        expect(results.get(0).error!=null,"local worker failure has a reason");
        expect(storage.pending.isEmpty(),"no network write admitted on local failure");
        expect(helper.getLocalSyncedDate()==lastGoodDate,"local failure cannot advance verified sync date");
        expect(helper.getCloudSyncedDate()!=CloudSettingsHelper.CLOUD_DATE_REPAIR_REQUIRED,"local-only failure cannot mark remote backup dirty");
    }
    static void uploadPreparationOwnership() throws Exception {
        var storage=CloudStorageHelper.getInstance(0);
        var result=new ArrayList<Result>();
        String json=fixture(201);
        SettingsBackupHelper.current=json;
        FakeWorker.defer=true;
        SettingsBackupHelper.requireWorker=true;
        Base64.requireWorker=true;
        helper.sync(collect(result));
        expect(FakeWorker.pending.size()==1,"upload preparation posted off main");
        expect(SettingsBackupHelper.snapshotCount==1&&SettingsBackupHelper.serializationCount==0,"snapshot captured at admission, expensive JSON serialization deferred");
        SettingsBackupHelper.current=fixture(221); // later preference edit must not change immutable admitted upload
        pendingLocalWork(result,storage,"queued upload");
        assertMainResponsive();
        var competing=new ArrayList<Result>();
        helper.restore(collect(competing)); runQueued();
        result(competing,false,"local preparation holds cloud operation lane");
        expect(storage.readCount==0,"restore cannot start network during upload prep");
        FakeWorker.runFirst();
        pendingLocalWork(result,storage,"worker-completed upload before main");
        CloudPayloadWorker.replayLast(); // duplicate receipt queued before first main continuation
        expect(SettingsBackupHelper.snapshotCount==1&&SettingsBackupHelper.serializationCount==1&&Base64.encodeCount>0,"immutable snapshot serialization and compression ran on worker");
        runQueued();
        expect(storage.pending.size()==1,"main owner starts transport only after worker continuation");
        storage.ackAll(); result(result,true,"prepared upload verified");
        CloudPayloadWorker.replayLast(); runQueued();
        result(result,true,"duplicate worker receipt notifies only once");
        expect(storage.pending.isEmpty(),"duplicate worker receipt cannot start another write chain");
        GsonUtil.requireWorker=true;
        var restored=new ArrayList<Result>();
        helper.restore(collect(restored)); runQueued();
        expect(FakeWorker.pending.size()==1,"restore decode posted off main");
        pendingLocalWork(restored,storage,"queued restore");
        assertMainResponsive();
        FakeWorker.runFirst();
        pendingLocalWork(restored,storage,"decoded restore before main");
        CloudPayloadWorker.replayLast();
        runQueued(); result(restored,true,"prepared restore applied once");
        expect(json.equals(SettingsBackupHelper.imported)&&SettingsBackupHelper.importCount==1,"prepared cloud bytes round trip exactly once");
    }
    static void pauseRestoreWorker(String fault) throws Exception {
        var storage=CloudStorageHelper.getInstance(0);
        var results=new ArrayList<Result>();
        seedKnownCloudDate(storage,fixture(202));
        long localDate=helper.getLocalSyncedDate();
        FakeWorker.defer=true;
        CloudPayloadWorker.deliverCanceled=true;
        GsonUtil.requireWorker=true; Base64.requireWorker=true;
        helper.setAutoSync(true);
        helper.restore(collect(results)); runQueued();
        expect(FakeWorker.pending.size()==1,"one decode job submitted after reads");
        pendingLocalWork(results,storage,"restore before decode");
        if(fault.equals("timeout")) {
            Handler.advance(300_000);
            assertLocalFailureClean(storage,results,localDate);
            expect(LocaleController.getString(R.string.CloudConfigProcessingTimeout).equals(results.get(0).error),"local processing timeout not mislabeled as remote timeout");
            expect(FakeWorker.cancelCount>0,"timeout cancels worker receipt/queued work");
            expect(helper.getCloudSyncedDate()==1234L,"timed-out read-only decode preserves known cloud date");
            expect(SettingsBackupHelper.imported==null,"restore timeout must not apply");
            FakeWorker.runIfPending(); runQueued();
            result(results,false,"late decode must not replay result");
            expect(SettingsBackupHelper.imported==null,"late decode must not apply");
        } else {
            FakeWorker.runFirst();
            pendingLocalWork(results,storage,"decoded restore queued for main");
            if(fault.equals("switch")) UserConfig.selectedAccount=1;
            if(fault.equals("uid")) UserConfig.ids[0]=999;
            runQueued(); result(results,false,"stale decoded result not applied");
            expect(SettingsBackupHelper.imported==null,"stale account decode must not apply prefs");
            expect(helper.getLocalSyncedDate()==localDate,"stale decode date unchanged");
        }
        Handler.advance(1500);
        expect(storage.pending.isEmpty(),"restore failure must not trigger autosync");
        helper.setAutoSync(false);
    }
    static void rejectedWorker(boolean restoring) throws Exception {
        var storage=CloudStorageHelper.getInstance(0);
        var results=new ArrayList<Result>();
        SettingsBackupHelper.current=fixture(203);
        seedKnownCloudDate(storage,fixture(204));
        long localDate=helper.getLocalSyncedDate();
        FakeWorker.reject=true;
        if(restoring) helper.restore(collect(results)); else helper.sync(collect(results));
        runQueued(); assertLocalFailureClean(storage,results,localDate);
        expect(LocaleController.getString(R.string.CloudConfigProcessingBusy).equals(results.get(0).error),"worker rejection gets localized processing busy reason");
        expect(SettingsBackupHelper.imported==null,"rejected worker cannot import");
        expect(helper.getCloudSyncedDate()==1234L,"pre-network failure preserves previously known remote date");
        FakeWorker.reject=false;
        results.clear(); helper.restore(collect(results)); runQueued();
        result(results,true,"retry after known local rejection may restore existing backup");
        expect(fixture(204).equals(SettingsBackupHelper.imported),"prior remote backup retained");
    }
    static void pausedUploadFault(String mode) throws Exception {
        var storage=CloudStorageHelper.getInstance(0); var results=new ArrayList<Result>();
        SettingsBackupHelper.current=fixture(205); seedKnownCloudDate(storage,fixture(206));
        long previousDate=helper.getLocalSyncedDate();
        FakeWorker.defer=true; CloudPayloadWorker.deliverCanceled=true; helper.sync(collect(results)); runQueued();
        expect(FakeWorker.pending.size()==1,"worker preparation pending");
        pendingLocalWork(results,storage,"queued upload");
        if(mode.equals("timeout")) {
            Handler.advance(300_000);
            assertLocalFailureClean(storage,results,previousDate);
            expect(LocaleController.getString(R.string.CloudConfigProcessingTimeout).equals(results.get(0).error),"local timeout reason distinct from cloud transport");
            expect(helper.getCloudSyncedDate()==1234L,"clean pre-network timeout preserves verified metadata");
            FakeWorker.runIfPending(); runQueued();
        } else {
            FakeWorker.runFirst();
            pendingLocalWork(results,storage,"prepared upload before continuation");
            UserConfig.selectedAccount=1;
            runQueued();
        }
        result(results,false,"stale preparation settles once");
        expect(storage.pending.isEmpty()&&CloudStorageHelper.getInstance(1).pending.isEmpty(),"stale preparation cannot write either account");
        UserConfig.selectedAccount=0;
        expect(helper.getCloudSyncedDate()!=CloudSettingsHelper.CLOUD_DATE_REPAIR_REQUIRED,"no dirty marker for unsent preparation");
        FakeWorker.defer=false;
        var retry=new ArrayList<Result>(); helper.restore(collect(retry)); runQueued();
        result(retry,true,"old remote backup remains readable after unsent prep");
        expect(fixture(206).equals(SettingsBackupHelper.imported),"old backup unchanged by local failure");
    }
    static void staleWorkerDuringNewOperation() throws Exception {
        var storage=CloudStorageHelper.getInstance(0); var old=new ArrayList<Result>();
        SettingsBackupHelper.current=fixture(219); seedKnownCloudDate(storage,fixture(220));
        long previous=helper.getLocalSyncedDate();
        FakeWorker.defer=true; CloudPayloadWorker.deliverCanceled=true;
        helper.sync(collect(old)); runQueued();
        expect(FakeWorker.pending.size()==1,"old worker queued");
        Handler.advance(300_000);assertLocalFailureClean(storage,old,previous);
        var fresh=new ArrayList<Result>(); helper.restore(collect(fresh));runQueued();
        expect(FakeWorker.pending.size()==2,"new decode admitted after read-only local timeout");
        FakeWorker.runFirst();runQueued();
        result(old,false,"late old receipt cannot replay failed callback");
        pendingLocalWork(fresh,storage,"new restore while old local receipt arrives");
        FakeWorker.runFirst();runQueued();result(fresh,true,"new operation alone may apply");
        expect(fixture(220).equals(SettingsBackupHelper.imported)&&SettingsBackupHelper.importCount==1,"stale upload worker neither wrote nor applied another snapshot");
    }
    static void blockedWorkerResponsiveness() throws Exception {
        var storage=CloudStorageHelper.getInstance(0); var results=new ArrayList<Result>();
        SettingsBackupHelper.current=fixture(207); FakeWorker.defer=true; CloudPayloadWorker.deliverCanceled=true;
        Base64.blockEncode=true;
        helper.sync(collect(results)); runQueued();
        Thread worker=FakeWorker.startFirst();
        expect(Base64.entered.await(5,TimeUnit.SECONDS),"actual gzip/base64 encoding entered worker");
        try {
            assertMainResponsive();
            pendingLocalWork(results,storage,"physically blocked worker");
            var competing=new ArrayList<Result>(); helper.delete(collect(competing)); runQueued();
            result(competing,false,"main remains responsive while worker holds operation lane");
            expect(storage.readCount==0,"delete never reads while local preparation owns lane");
            Handler.advance(300_000);
            assertLocalFailureClean(storage,results,-1L);
            expect(helper.getCloudSyncedDate()!=CloudSettingsHelper.CLOUD_DATE_REPAIR_REQUIRED,"blocked local worker timeout not dirty");
        } finally { Base64.release.countDown(); FakeWorker.join(worker); }
        runQueued(); result(results,false,"expired actual worker completion is ignored");
        expect(storage.pending.isEmpty(),"late CPU work cannot dispatch mutation");
    }
    static void uploadLocalFailure(boolean capture) throws Exception {
        var storage=CloudStorageHelper.getInstance(0); var results=new ArrayList<Result>();
        seedKnownCloudDate(storage,fixture(222));
        long previous=helper.getLocalSyncedDate();
        SettingsBackupHelper.current=fixture(223);
        FakeWorker.defer=true;
        SettingsBackupHelper.captureFailure=capture;
        SettingsBackupHelper.serializeFailure=!capture;
        helper.sync(collect(results));runQueued();
        if(!capture){
            expect(FakeWorker.pending.size()==1,"serialization failure occurs only on worker");
            FakeWorker.runFirst();pendingLocalWork(results,storage,"failed serialization before main");runQueued();
        }
        assertLocalFailureClean(storage,results,previous);
        expect(LocaleController.getString(R.string.CloudConfigProcessingFailed).equals(results.get(0).error),"local snapshot failure sanitized and localized");
        expect(helper.getCloudSyncedDate()==1234L,"capture/serialization failure preserves old remote date");
    }
    static void decodeFailure() throws Exception {
        var storage=CloudStorageHelper.getInstance(0); var results=new ArrayList<Result>();
        seedKnownCloudDate(storage,fixture(208));
        long previous=helper.getLocalSyncedDate();
        FakeWorker.defer=true; GsonUtil.requireWorker=true; GsonUtil.fail=true;
        helper.restore(collect(results)); runQueued();
        FakeWorker.runFirst(); pendingLocalWork(results,storage,"failed parse before main");
        runQueued(); assertLocalFailureClean(storage,results,previous);
        expect(LocaleController.getString(R.string.CloudConfigProcessingFailed).equals(results.get(0).error),"parse failure sanitized and localized");
        expect(helper.getCloudSyncedDate()==1234L&&SettingsBackupHelper.imported==null,"parse failure leaves clean cloud/date and no imported settings");
    }
    static void autoDisabledBeforeDispatch(boolean preflight) throws Exception {
        var storage=CloudStorageHelper.getInstance(0);
        seedKnownCloudDate(storage,fixture(209));
        SettingsBackupHelper.current=fixture(210);
        FakeWorker.defer=true; helper.setAutoSync(true); helper.doAutoSync(); Handler.advance(1200);
        expect(FakeWorker.pending.size()==1,"autosync admitted with queued local prep");
        if(preflight){
            storage.deferDispatch=true;
            FakeWorker.runFirst(); runQueued();
            expect(storage.lateDispatch.size()==1&&storage.pending.isEmpty(),"worker result reached bot preflight but no mutation enqueued");
            helper.setAutoSync(false);
            storage.lateDispatch.removeFirst().run(); runQueued();
        }else{
            helper.setAutoSync(false); FakeWorker.runFirst(); runQueued();
        }
        expect(storage.pending.isEmpty()&&storage.attemptedWrites.isEmpty(),"revoked autosync before first mutation cannot write");
        expect(helper.getCloudSyncedDate()==1234L,"automatic cancellation preserves known remote date");
        expect(BulletinFactory.messages.isEmpty(),"voluntary autosync disable not reported as failure");
        Handler.advance(300_000);
        expect(storage.pending.isEmpty(),"no disabled autosync replay");
    }
    static void autoCoalescesDuringLocalPrep() throws Exception {
        var storage=CloudStorageHelper.getInstance(0); var results=new ArrayList<Result>();
        String firstJson=fixture(211); SettingsBackupHelper.current=firstJson;
        FakeWorker.defer=true; Base64.blockEncode=true;
        helper.setAutoSync(true); helper.sync(collect(results)); runQueued();
        Thread worker=FakeWorker.startFirst();
        expect(Base64.entered.await(5,TimeUnit.SECONDS),"snapshot captured before blocked encoder");
        try {
            for(int i=212;i<=216;i++){
                SettingsBackupHelper.current=fixture(i); helper.doAutoSync(); runQueued();
            }
            Handler.advance(1500);
            pendingLocalWork(results,storage,"busy local preparation");
            expect(FakeWorker.pending.isEmpty(),"latest queued auto cannot submit over active local operation");
            expect(SettingsBackupHelper.snapshotCount==1,"one original snapshot read");
        }finally{Base64.blockEncode=false;Base64.release.countDown();FakeWorker.join(worker);}
        runQueued(); storage.ackAll(); result(results,true,"original upload verified");
        Handler.advance(1500);
        expect(FakeWorker.pending.size()==1,"only one latest coalesced autosync admitted after first verify");
        FakeWorker.runFirst();runQueued();storage.ackAll();Handler.advance(1500);
        expect(FakeWorker.pending.isEmpty()&&storage.pending.isEmpty()&&SettingsBackupHelper.snapshotCount==2,"exactly one coalesced auto snapshot");
        var restored=new ArrayList<Result>();helper.restore(collect(restored));runQueued();
        FakeWorker.runFirst(); runQueued();result(restored,true,"restore after coalescing");
        expect(fixture(216).equals(SettingsBackupHelper.imported),"coalesced auto uses latest settings");
        helper.setAutoSync(false);
    }
    static void dirtyRepairPrepFailure() throws Exception {
        var storage=CloudStorageHelper.getInstance(0); var results=new ArrayList<Result>();
        uploadSnapshot(fixture(217),results); result(results,true,"seed verified backup");
        long oldDate=helper.getLocalSyncedDate(); results.clear();
        leaveUnverifiedPointer(storage,fixture(218),results);
        expectRepair(results,oldDate,"unverified publication requires reconciliation");
        results.clear();
        int before=storage.attemptedWrites.size();
        FakeWorker.reject=true; helper.sync(collect(results)); runQueued();
        expectRepair(results,oldDate,"local prep rejection must not clear preexisting repair state");
        expect(storage.pending.isEmpty()&&storage.attemptedWrites.size()==before,"failed local repair has not written remote");
        helper.setAutoSync(true); helper.doAutoSync(); Handler.advance(1500);
        expect(storage.pending.isEmpty()&&FakeWorker.pending.isEmpty(),"dirty state suppresses autosync even after local repair failure");
        FakeWorker.reject=false; results.clear();
        uploadSnapshot(fixture(218),results); result(results,true,"manual replacement can repair after local failure");
        expect(helper.getCloudSyncedDate()>0,"verified repair clears dirty state only after writes/readback");
        helper.setAutoSync(false);
    }
    static void sameUidStaleUploadWorker() throws Exception {
        var storage=CloudStorageHelper.getInstance(0); var results=new ArrayList<Result>();
        seedKnownCloudDate(storage,fixture(230)); long previous=helper.getLocalSyncedDate();
        SettingsBackupHelper.current=fixture(231); FakeWorker.defer=true;
        helper.sync(collect(results)); runQueued();
        expect(FakeWorker.pending.size()==1,"old-session upload snapshot admitted");
        FakeWorker.runFirst(); pendingLocalWork(results,storage,"old prepared upload before owner continuation");
        UserConfig.relogin(0); // same slot and same UID; only authorization generation changed
        runQueued(); result(results,false,"stale upload worker must fail after same-UID relogin");
        expect(storage.pending.isEmpty()&&storage.attemptedWrites.isEmpty(),"no stale local snapshot reaches transport");
        expect(helper.getLocalSyncedDate()==previous,"stale local preparation cannot advance date");
        expect(helper.getCloudSyncedDate()<=0 && helper.getCloudSyncedDate()!=CloudSettingsHelper.CLOUD_DATE_REPAIR_REQUIRED,
                "new session cannot inherit old clean cache or become dirty for unsent upload");
        CloudPayloadWorker.replayLast();runQueued();result(results,false,"late duplicate worker result suppressed");
        FakeWorker.defer=false;
        var fresh=new ArrayList<Result>();helper.restore(collect(fresh));runQueued();
        result(fresh,true,"fresh session can still restore existing backup");
        expect(fixture(230).equals(SettingsBackupHelper.imported),"unsent old payload did not modify remote backup");
    }
    static void sameUidStaleBotPreflight() throws Exception {
        var storage=CloudStorageHelper.getInstance(0); var results=new ArrayList<Result>();
        seedKnownCloudDate(storage,fixture(232));
        SettingsBackupHelper.current=fixture(233); storage.deferDispatch=true;
        helper.sync(collect(results));runQueued();
        expect(storage.lateDispatch.size()==1&&storage.pending.isEmpty(),"old session prepared bot lookup but did not dispatch");
        UserConfig.relogin(0);
        Runnable lookup=storage.lateDispatch.removeFirst();lookup.run();runQueued();
        result(results,false,"stale same-UID bot lookup cannot admit write");
        expect(storage.pending.isEmpty()&&storage.attemptedWrites.isEmpty(),"old bot lookup has no admitted mutation");
        expect(helper.getCloudSyncedDate()!=CloudSettingsHelper.CLOUD_DATE_REPAIR_REQUIRED,"unsent bot lookup is clean");
        storage.deferDispatch=false;
        var fresh=new ArrayList<Result>();helper.sync(collect(fresh));runQueued();
        expect(storage.pending.size()==1,"new session can submit fresh upload");
        lookup.run();runQueued();
        expect(storage.pending.size()==1,"old resolved lookup cannot enqueue over new owner");
        storage.ackAll();result(fresh,true,"new session upload verified");
        result(results,false,"old lookup callback not replayed");
    }
    static void sameUidStalePhysicalAck(boolean timeoutFirst) throws Exception {
        var storage=CloudStorageHelper.getInstance(0); var results=new ArrayList<Result>();
        uploadSnapshot(fixture(234),results);result(results,true,"seed verified backup");
        long previous=helper.getLocalSyncedDate();results.clear();
        SettingsBackupHelper.current=fixture(235);
        helper.sync(collect(results));runQueued();
        untilPointerMutation(storage);
        expect(storage.pending.size()==1,"old-session pointer mutation physically admitted");
        if(timeoutFirst){Handler.advance(300_000);result(results,false,"old admitted mutation times out once");}
        UserConfig.relogin(0);
        var blocked=new ArrayList<Result>();helper.restore(collect(blocked));runQueued();
        result(blocked,false,"new session must not overlap outstanding physical old mutation");
        expect(storage.pending.size()==1,"old physical mutation still owns ambiguity fence");
        var ack=storage.ackFirst();runQueued();
        result(results,false,"old same-UID ACK does not complete old upload successfully or replay timeout");
        expect(storage.pending.isEmpty(),"stale ACK can retire ownership but cannot advance old write chain");
        expect(helper.getCloudSyncedDate()==CloudSettingsHelper.CLOUD_DATE_REPAIR_REQUIRED,"same UID keeps partial-mutation repair state across generations");
        expect(helper.getLocalSyncedDate()==previous,"partial old upload cannot advance local verified date");
        var restore=new ArrayList<Result>();helper.restore(collect(restore));runQueued();
        result(restore,false,"new session cannot restore partial old mutation");
        expect(SettingsBackupHelper.imported==null,"no invalid restore applied");
        var repaired=new ArrayList<Result>();SettingsBackupHelper.current=fixture(236);
        helper.sync(collect(repaired));runQueued();
        expect(storage.pending.size()==1,"manual repair after physical ACK allowed for fresh session");
        ack.reply(true);runQueued();expect(storage.pending.size()==1,"duplicate stale ACK cannot affect fresh repair");
        storage.ackAll();result(repaired,true,"fresh repair verified");
        restore.clear();helper.restore(collect(restore));runQueued();result(restore,true,"fresh repair restores");
        expect(fixture(236).equals(SettingsBackupHelper.imported),"new generation repaired exact remote snapshot");
    }
    static void sameUidStaleOpaqueMutation(boolean automatic) throws Exception {
        var storage=CloudStorageHelper.getInstance(0);var results=new ArrayList<Result>();
        SettingsBackupHelper.current=fixture(237);
        if(automatic){helper.setAutoSync(true);helper.doAutoSync();Handler.advance(1200);}
        else{helper.sync(collect(results));runQueued();}
        expect(storage.pending.size()==1,"old-session physical mutation admitted");
        UserConfig.relogin(0);
        var request=storage.pending.remove(0); request.failure().accept("NETWORK_TIMEOUT");runQueued();
        if(automatic)expect(BulletinFactory.messages.isEmpty(),"old-session auto error cannot display in new same-UID session");
        else result(results,false,"old physical error callback exactly once");
        expect(helper.getCloudSyncedDate()==CloudSettingsHelper.CLOUD_DATE_UNKNOWN,"non-definitive mutation error still unknown across relogin");
        var blocked=new ArrayList<Result>();helper.sync(collect(blocked));runQueued();
        result(blocked,false,"new session cannot clear opaque physical write uncertainty");
        request.success().run();runQueued();
        expect(helper.getCloudSyncedDate()==CloudSettingsHelper.CLOUD_DATE_UNKNOWN,"duplicate delivery after opaque response is not a trusted settlement");
        expect(storage.pending.isEmpty(),"no fresh mutation entered uncertain lane");
        helper.setAutoSync(false);
    }
    static void sameUidStaleDelete(boolean physical) throws Exception {
        var storage=CloudStorageHelper.getInstance(0);var results=new ArrayList<Result>();
        seedKnownCloudDate(storage,fixture(243));
        storage.backing.put("unrelated", "keep");
        Map<String,String> before=new LinkedHashMap<>(storage.backing);
        if(!physical)storage.deferKeys=true;
        helper.delete(collect(results));runQueued();
        expect(physical?storage.pending.size()==1:storage.lateReads.size()==1&&storage.pending.isEmpty(),"expected old-session delete stage");
        int reads=storage.readCount;
        UserConfig.relogin(0);
        if(physical){
            storage.ackAll();
            result(results,false,"stale physical delete cannot report verified success");
            expect(storage.readCount==reads,"stale deletion ACK cannot initiate verification");
            expect(tombstone(storage) && storage.backing.containsKey("neko_settings_0"),
                    "only pointer write could land; old local session cannot remove chunks");
            expect(helper.getCloudSyncedDate()==CloudSettingsHelper.CLOUD_DATE_REPAIR_REQUIRED,"unverified stale delete remains repair-required");
            results.clear();helper.delete(collect(results));runQueued();storage.ackAll();
            result(results,true,"fresh deletion completes residual cleanup");
            expect(helper.getCloudSyncedDate()==-1L,"fresh empty list confirms absence and clears repair state");
            expect(storage.backing.keySet().equals(Set.of(MANIFEST,"unrelated")),"verified delete retains tombstone and unrelated key");
        }else{
            storage.lateReads.removeFirst().run();runQueued();
            result(results,false,"stale read-only delete list cannot admit removal");
            expect(storage.pending.isEmpty()&&storage.backing.equals(before),"old list had no side effects");
            expect(helper.getCloudSyncedDate()!=CloudSettingsHelper.CLOUD_DATE_REPAIR_REQUIRED,"read-only stale list does not mark dirty");
            storage.deferKeys=false;results.clear();helper.delete(collect(results));runQueued();storage.ackAll();
            result(results,true,"new session can delete verified old backup");
            expect(tombstone(storage) && storage.backing.keySet().equals(Set.of(MANIFEST,"unrelated"))
                    && "keep".equals(storage.backing.get("unrelated")),"new deletion preserves unrelated entries and retains tombstone");
        }
    }
    static void unrelatedDirtyUidKeepsRepairStatus() throws Exception {
        var a=CloudStorageHelper.getInstance(0);var b=CloudStorageHelper.getInstance(1);var results=new ArrayList<Result>();
        uploadSnapshot(fixture(244),results);result(results,true,"seed A backup");
        long previous=helper.getLocalSyncedDate();results.clear();
        leaveUnverifiedPointer(a,fixture(245),results);
        expectRepair(results,previous,"A has an unverified pointer");
        UserConfig.selectedAccount=1;SettingsBackupHelper.current=fixture(246);
        var uncertain=new ArrayList<Result>();helper.sync(collect(uncertain));runQueued();
        expect(b.pending.size()==1,"B physical mutation admitted");
        b.pending.remove(0).failure().accept("NETWORK_TIMEOUT");runQueued();result(uncertain,false,"B mutation uncertainty");
        expect(helper.getCloudSyncedDate()==CloudSettingsHelper.CLOUD_DATE_UNKNOWN,"B has unresolved physical mutation");
        UserConfig.selectedAccount=0;UserConfig.relogin(0);
        expect(helper.getCloudSyncedDate()==CloudSettingsHelper.CLOUD_DATE_REPAIR_REQUIRED,"A remains repair-required; unrelated B uncertainty does not change A receipt");
        var dates=new ArrayList<Long>();int reads=a.readCount;helper.fetchCloudSyncedDate(dates::add);runQueued();
        expect(dates.equals(List.of(CloudSettingsHelper.CLOUD_DATE_REPAIR_REQUIRED))&&a.readCount==reads,"A dirty status is local evidence, no unsafe remote status read");
        var blocked=new ArrayList<Result>();helper.sync(collect(blocked));runQueued();result(blocked,false,"global lane still blocks A repair while B uncertain");
        expect(a.pending.isEmpty(),"status distinction does not weaken global write fence");
    }
    static void sameUidStaleRestoreWorker() throws Exception {
        var storage=CloudStorageHelper.getInstance(0);var results=new ArrayList<Result>();
        seedKnownCloudDate(storage,fixture(238));long previous=helper.getLocalSyncedDate();
        FakeWorker.defer=true;helper.setAutoSync(true);helper.restore(collect(results));runQueued();
        expect(FakeWorker.pending.size()==1,"old restore acquired read-only payload/decode");
        FakeWorker.runFirst();pendingLocalWork(results,storage,"old parsed settings waiting main continuation");
        UserConfig.relogin(0);
        runQueued();result(results,false,"stale parsed same-UID settings not applied");
        expect(SettingsBackupHelper.imported==null&&SettingsBackupHelper.importCount==0,"stale old parse cannot apply preferences");
        expect(helper.getLocalSyncedDate()==previous,"stale parse cannot advance synced date");
        CloudPayloadWorker.replayLast();runQueued();result(results,false,"duplicate old parse cannot replay result");
        expect(SettingsBackupHelper.importCount==0,"duplicate old parse cannot apply");
        FakeWorker.defer=false;
        var fresh=new ArrayList<Result>();helper.restore(collect(fresh));runQueued();result(fresh,true,"fresh session can restore");
        expect(fixture(238).equals(SettingsBackupHelper.imported)&&SettingsBackupHelper.importCount==1,"one current-session apply only");
        Handler.advance(1500);expect(storage.pending.isEmpty(),"restore-generated change never autosyncs");
        helper.setAutoSync(false);
    }
    static void sameUidStatusCache() throws Exception {
        var storage=CloudStorageHelper.getInstance(0);
        seedKnownCloudDate(storage,fixture(239));
        expect(helper.getCloudSyncedDate()==1234L,"old session known date cached");
        UserConfig.relogin(0);
        expect(helper.getCloudSyncedDate()<=0,"same UID is not enough to reuse a clean cache from old auth session");
        storage.backing.put("neko_settings_updated_at","5678");
        var dates=new ArrayList<Long>();helper.fetchCloudSyncedDate(dates::add);runQueued();
        expect(dates.equals(List.of(5678L))&&helper.getCloudSyncedDate()==5678L,"fresh auth session learns new remote date");
    }
    static void sameUidOldStatusResponse(boolean freshFirst) throws Exception {
        var storage=CloudStorageHelper.getInstance(0);
        seedRemote(storage,fixture(240),true);
        storage.deferDate=true;
        var old=new ArrayList<Long>();helper.fetchCloudSyncedDate(old::add);runQueued();
        expect(storage.lateReads.size()==1,"old session date read pending");
        Runnable stale=storage.lateReads.removeFirst();
        UserConfig.relogin(0);storage.backing.put("neko_settings_updated_at","5678");
        var fresh=new ArrayList<Long>();
        if(freshFirst){storage.deferDate=false;helper.fetchCloudSyncedDate(fresh::add);runQueued();expect(fresh.equals(List.of(5678L)),"fresh date read before old response");}
        stale.run();runQueued();
        expect(old.equals(List.of(CloudSettingsHelper.CLOUD_DATE_UNKNOWN)),"old same-UID status result belongs to expired session");
        if(freshFirst)expect(helper.getCloudSyncedDate()==5678L,"stale response cannot replace fresh session cache");
        else expect(helper.getCloudSyncedDate()<=0,"stale response cannot populate cache of new session");
        if(!freshFirst){storage.deferDate=false;helper.fetchCloudSyncedDate(fresh::add);runQueued();expect(fresh.equals(List.of(5678L)),"fresh date read after ignoring old");}
        expect(helper.getCloudSyncedDate()==5678L,"new session cache stable");
        stale.run();runQueued();expect(old.equals(List.of(CloudSettingsHelper.CLOUD_DATE_UNKNOWN)),"duplicate stale status receipt ignored");
    }
    static void sameUidQueuedAuto(boolean inFlightManual) throws Exception {
        var storage=CloudStorageHelper.getInstance(0);var manual=new ArrayList<Result>();
        SettingsBackupHelper.current=fixture(241);helper.setAutoSync(true);
        if(inFlightManual){FakeWorker.defer=true;helper.sync(collect(manual));runQueued();expect(FakeWorker.pending.size()==1,"old manual snapshot holds lane");}
        int captures=SettingsBackupHelper.snapshotCount;
        helper.doAutoSync();runQueued();
        UserConfig.relogin(0);
        if(inFlightManual){FakeWorker.runFirst();runQueued();result(manual,false,"old manual worker rejects same UID new session");FakeWorker.defer=false;}
        Handler.advance(1500);
        expect(SettingsBackupHelper.snapshotCount==captures&&storage.pending.isEmpty()&&FakeWorker.pending.isEmpty(),"queued autosync from expired session not replayed");
        expect(BulletinFactory.messages.isEmpty(),"expired queued autosync silent");
        SettingsBackupHelper.current=fixture(242);helper.doAutoSync();Handler.advance(1500);
        expect(storage.pending.size()==1&&SettingsBackupHelper.snapshotCount==captures+1,"fresh session auto sync admitted on new trigger only");
        storage.ackAll();expect(helper.getCloudSyncedDate()>0,"new session auto upload verified");
        helper.setAutoSync(false);
    }
    static void uploadSerialization() {
        var storage = CloudStorageHelper.getInstance(0);
        List<Result> a = new ArrayList<>(), b = new ArrayList<>(), r = new ArrayList<>(), d = new ArrayList<>();
        SettingsBackupHelper.current = fixture(11);
        helper.sync((ok,x) -> a.add(new Result(ok,x)));
        runQueued();
        expect(storage.pending.size()==1,"A must dispatch one chunk");
        int ownerReads=storage.readCount;
        SettingsBackupHelper.current = fixture(22);
        helper.sync((ok,x) -> b.add(new Result(ok,x)));
        helper.restore((ok,x) -> r.add(new Result(ok,x)));
        helper.delete((ok,x) -> d.add(new Result(ok,x)));
        runQueued();
        expect(storage.pending.size()==1,"No second write while A pending, got "+storage.pending);
        result(b,false,"manual concurrent upload rejected once");
        result(r,false,"concurrent restore rejected once");
        result(d,false,"concurrent delete rejected once");
        expect(storage.readCount==ownerReads,"no parallel cloud reads from restore/delete");
        storage.ackAll();
        result(a,true,"A finishes once");
        r.clear();
        helper.restore((ok,x) -> r.add(new Result(ok,x)));
        runQueued(); storage.ackAll();
        result(r,true,"A can be restored");
        expect(SettingsBackupHelper.imported.equals(fixture(11)), "restoration must get A exactly");
    }
    static void duplicateAck() {
        var storage = CloudStorageHelper.getInstance(0);
        List<Result> results = new ArrayList<>();
        SettingsBackupHelper.current = fixture(30);
        helper.sync((ok,x) -> results.add(new Result(ok,x)));
        runQueued();
        var request=storage.ackFirst();
        expect(storage.pending.size()==1,"one next chunk");
        request.reply(true);
        runQueued();
        expect(storage.pending.size()==1,"duplicate ACK within same op must not resend next chunk");
        storage.ackAll();
        result(results,true,"upload succeeds once");
        request.reply(true);
        runQueued();
        expect(storage.pending.isEmpty(),"late ACK must not start old chain");
        result(results,true,"late ACK doesn't invoke UI twice");
    }
    static void autoQueue() {
        var storage = CloudStorageHelper.getInstance(0);
        List<Result> results = new ArrayList<>();
        helper.setAutoSync(true);
        runQueued();
        SettingsBackupHelper.current=fixture(40);
        helper.sync((ok,x) -> results.add(new Result(ok,x)));
        runQueued();
        int snapshotCount = SettingsBackupHelper.snapshotCount;
        for(int i=41;i<46;i++){
            SettingsBackupHelper.current=fixture(i);
            helper.doAutoSync();
            runQueued();
        }
        Handler.advance(1500);
        expect(storage.pending.size()==1,"queue does not dispatch over write");
        expect(SettingsBackupHelper.snapshotCount==snapshotCount,"queued auto not yet captured");
        storage.ackAll();
        result(results,true,"manual success");
        Handler.advance(1500);
        storage.ackAll();
        expect(SettingsBackupHelper.snapshotCount==snapshotCount+1,"only one coalesced latest upload");
        var restored=new ArrayList<Result>();
        SettingsBackupHelper.onImport=helper::doAutoSync;
        helper.restore((ok,x)->restored.add(new Result(ok,x)));
        runQueued(); storage.ackAll(); Handler.advance(1500);
        result(restored,true,"latest auto backup restores");
        expect(SettingsBackupHelper.imported.equals(fixture(45)),"auto snapshot latest data");
        expect(storage.pending.isEmpty(),"cloud restore did not auto upload itself");
        SettingsBackupHelper.onImport=null;
        helper.setAutoSync(false); runQueued();
    }
    static void timeoutPreservesMutationFence() {
        var storage = CloudStorageHelper.getInstance(0);
        var results = new ArrayList<Result>();
        SettingsBackupHelper.current=fixture(50);
        helper.sync((ok,x)->results.add(new Result(ok,x)));
        runQueued();
        untilPointerMutation(storage);
        Handler.advance(300_000);
        result(results,false,"UI timeout delivered exactly once");
        expect(results.get(0).error != null, "timeout is distinguished from no backup");
        expect(helper.getCloudSyncedDate() == CloudSettingsHelper.CLOUD_DATE_UNKNOWN,
                "dispatched write is still uncertain until a late ACK");
        var blocked = new ArrayList<Result>();
        helper.sync((ok, x) -> blocked.add(new Result(ok, x)));
        runQueued();
        result(blocked, false, "manual mutation cannot pass uncertainty fence");
        expect(storage.pending.size() == 1, "no new overlapping mutations");
        storage.ackFirst();
        Handler.advance(10_000);
        expect(storage.pending.isEmpty(), "late conclusive ACK must not advance timed-out upload");
        result(results, false, "late ACK must not re-notify UI");
        expect(helper.getCloudSyncedDate() == CloudSettingsHelper.CLOUD_DATE_REPAIR_REQUIRED,
                "late ACK settles request, but cannot repair the interrupted backup");
        var restore = new ArrayList<Result>();
        int reads = storage.readCount;
        helper.restore((ok, x) -> restore.add(new Result(ok, x)));
        runQueued();
        result(restore, false, "interrupted backup must not be restored");
        expect(LocaleController.getString(R.string.CloudConfigRepairRequired).equals(restore.get(0).error),
                "restore blocked with explicit repair status");
        expect(storage.readCount == reads, "blocked restore does not read settings");
        var after = new ArrayList<Result>();
        helper.sync((ok, x) -> after.add(new Result(ok, x)));
        runQueued();
        storage.ackAll();
        result(after, true, "definitive ACK clears uncertainty and manual repair succeeds");
        expect(helper.getCloudSyncedDate() > 0, "confirmed replacement clears repair status");
        restore.clear();
        helper.restore((ok, x) -> restore.add(new Result(ok, x)));
        runQueued();
        storage.ackAll();
        result(restore, true, "confirmed manual repair can be restored");
        expect(SettingsBackupHelper.imported.equals(fixture(50)), "repaired snapshot is complete");
    }
    static void autoBulletin(boolean changeAccount) {
        var storage = CloudStorageHelper.getInstance(0);
        SettingsBackupHelper.current=fixture(52);
        helper.setAutoSync(true);
        helper.doAutoSync();
        Handler.advance(1_200);
        expect(storage.pending.size() == 1, "automatic mutation sent");
        if (changeAccount) UserConfig.selectedAccount = 1;
        storage.pending.remove(0).failure().accept("NETWORK_TIMEOUT");
        runQueued();
        if (changeAccount) {
            expect(BulletinFactory.messages.isEmpty(), "old account's automatic error is not shown to another account");
        } else {
            expect(BulletinFactory.messages.size() == 1, "one automatic error bulletin");
            Object[] args = BulletinFactory.messages.get(0);
            expect(args.length == 2 && LocaleController.getString(R.string.CloudConfigOperationUnknown).equals(args[1]),
                    "ambiguous result is not mislabeled as definite failure");
        }
    }
    static void rejectedSettingsRestoreDoesNotReportSuccessOrUpdateDates() {
        var storage = CloudStorageHelper.getInstance(0);
        SettingsBackupHelper.current = fixture(54);
        var saved = new ArrayList<Result>();
        helper.sync((ok,x) -> saved.add(new Result(ok,x)));
        runQueued(); storage.ackAll();
        result(saved,true,"seed backup");
        long oldLocalDate = helper.getLocalSyncedDate();
        long oldCloudDate = helper.getCloudSyncedDate();
        long oldPersistedDate = ApplicationLoader.applicationContext.prefs.getLong("updated_at_0_101_1",-1L);
        String detail = LocaleController.getString(R.string.CloudConfigNoSupportedSettings);
        SettingsBackupHelper.importFailure = new SettingsBackupHelper.CloudNoSupportedSettingsException();
        SettingsBackupHelper.imported = null;
        helper.setAutoSync(true);
        helper.doAutoSync();
        var restored = new ArrayList<Result>();
        helper.restore((ok,x) -> restored.add(new Result(ok,x)));
        runQueued();
        result(restored,false,"rejected settings restore cannot report success");
        expect(detail.equals(restored.get(0).error),"localized reason propagates");
        expect(helper.getLocalSyncedDate()==oldLocalDate && helper.getCloudSyncedDate()==oldCloudDate,
                "rejected settings cannot advance dates or mark remote backup bad");
        expect(ApplicationLoader.applicationContext.prefs.getLong("updated_at_0_101_1",-1L)==oldPersistedDate,
                "rejected settings cannot advance persisted date");
        expect(SettingsBackupHelper.imported==null,"no recognized settings applied");
        Handler.advance(3000);
        expect(storage.pending.isEmpty(),"rejected restore does not replay pending autosync");
        SettingsBackupHelper.importFailure = null;
        restored.clear();
        helper.restore((ok,x) -> restored.add(new Result(ok,x)));
        runQueued();
        result(restored,true,"subsequent valid restore allowed");
        expect(SettingsBackupHelper.imported.equals(fixture(54)),"accepted payload still restored");
        helper.setAutoSync(false);
    }
    static void missingOrMalformedCloudMetadataDoesNotThrow() {
        var storage = CloudStorageHelper.getInstance(0);
        var dates = new ArrayList<Long>();
        helper.fetchCloudSyncedDate(dates::add);
        runQueued();
        expect(dates.equals(List.of(-1L)), "missing date is confirmed absent");
        storage.backing.put("neko_settings_updated_at", "invalid");
        helper.fetchCloudSyncedDate(dates::add);
        runQueued();
        expect(dates.get(1) == -1L && helper.getCloudBackupState() == CloudSettingsHelper.CloudBackupState.RESIDUAL,
                "stray metadata is residual, not an available backup or true absence");
        var restored = new ArrayList<Result>();
        helper.restore((ok,x)->restored.add(new Result(ok,x)));
        runQueued();
        result(restored,false,"missing chunk count does not throw");
        restored.clear();
        storage.backing.put("neko_settings", "invalid");
        helper.restore((ok,x)->restored.add(new Result(ok,x)));
        runQueued();
        result(restored,false,"malformed chunk count does not throw");
        expect(SettingsBackupHelper.imported == null, "invalid metadata never reaches import");
    }
    static void lateAcknowledgmentRefreshesStatusWithoutRepeatingResult() {
        var storage = CloudStorageHelper.getInstance(0);
        var results = new ArrayList<Result>();
        var status = new ArrayList<Long>();
        Runnable observer = () -> status.add(helper.getCloudSyncedDate());
        helper.addCloudStatusObserver(observer);
        helper.addCloudStatusObserver(observer); // duplicate registration stays singular
        SettingsBackupHelper.current = fixture(51);
        helper.sync((ok,x) -> results.add(new Result(ok,x)));
        runQueued(); untilPointerMutation(storage);
        Handler.advance(300_000);
        result(results,false,"timeout completes once");
        expect(!status.isEmpty() && status.get(status.size()-1) == CloudSettingsHelper.CLOUD_DATE_UNKNOWN,
                "observer sees active uncertainty");
        status.clear();
        storage.ackFirst();
        runQueued();
        expect(status.size() == 1 && status.get(0) == CloudSettingsHelper.CLOUD_DATE_REPAIR_REQUIRED,
                "late ACK redraws repair status exactly once");
        result(results,false,"status change is not a repeated result callback");
        helper.removeCloudStatusObserver(observer);
        status.clear();
        helper.delete((ok,x) -> {});
        runQueued(); storage.ackAll();
        expect(status.isEmpty(), "dismissed screen no longer observed");
    }
    static void oldAccountCompletion() {
        var storage = CloudStorageHelper.getInstance(0);
        var newStorage=CloudStorageHelper.getInstance(1);
        var results=new ArrayList<Result>();
        SettingsBackupHelper.current=fixture(60);
        helper.sync((ok,x)->results.add(new Result(ok,x)));
        runQueued();
        UserConfig.selectedAccount=1;
        storage.ackFirst(); Handler.advance(3_000);
        expect(storage.pending.isEmpty() && newStorage.pending.isEmpty(), "switched account means no new writes");
        result(results,false,"identity change fails only once");
        UserConfig.selectedAccount=0;
    }
    static void staleDateAfterDelete() {
        var storage = CloudStorageHelper.getInstance(0);
        var results = new ArrayList<Result>();
        SettingsBackupHelper.current=fixture(70);
        helper.sync((ok,x)->results.add(new Result(ok,x)));
        runQueued(); storage.ackAll();
        result(results,true,"seed backup");
        expect(helper.getCloudSyncedDate()>0,"seed cloud cache");
        storage.deferDate=true;
        var dates=new ArrayList<Long>();
        helper.fetchCloudSyncedDate(dates::add);
        runQueued();
        expect(storage.lateReads.size()==1,"date request in flight");
        results.clear();
        helper.delete((ok,x)->results.add(new Result(ok,x)));
        runQueued(); storage.ackAll();
        result(results,true,"delete seed backup");
        expect(helper.getCloudSyncedDate()<=0,"cache cleared after delete");
        storage.lateReads.removeFirst().run(); Handler.advance(0);
        expect(helper.getCloudSyncedDate()<=0,"old date response cannot resurrect deleted copy in cache");
        storage.deferDate=false;
    }
    static void timedOutRestoreReadCannotMutate() {
        var storage = CloudStorageHelper.getInstance(0);
        var results = new ArrayList<Result>();
        SettingsBackupHelper.current=fixture(80);
        helper.sync((ok,x)->results.add(new Result(ok,x)));
        runQueued(); storage.ackAll();
        result(results,true,"seed backup");
        storage.deferItemBatches=true;
        var restored=new ArrayList<Result>();
        SettingsBackupHelper.imported=null;
        helper.restore((ok,x)->restored.add(new Result(ok,x)));
        runQueued();
        expect(storage.lateReads.size()==1,"restore metadata read in flight");
        Handler.advance(300_000);
        result(restored,false,"read timeout delivered once");
        storage.deferItemBatches=false;
        var retried=new ArrayList<Result>();
        helper.sync((ok,x)->retried.add(new Result(ok,x)));
        runQueued(); storage.ackAll();
        result(retried,true,"read timeout cannot leave a permanent write fence");
        storage.lateReads.removeFirst().run(); Handler.advance(0);
        expect(SettingsBackupHelper.imported==null,"late restore metadata may not apply any settings");
        result(restored,false,"late restore does not change completed timeout result");
    }
    static void opaqueMutationErrorFencesRetry() {
        var storage = CloudStorageHelper.getInstance(0);
        var results = new ArrayList<Result>();
        SettingsBackupHelper.current=fixture(90);
        helper.sync((ok,x)->results.add(new Result(ok,x)));
        runQueued();
        expect(storage.pending.size()==1,"write submitted");
        var first=storage.pending.remove(0);
        first.failure().accept("NETWORK_TIMEOUT"); runQueued();
        result(results,false,"opaque transport error once");
        var retry=new ArrayList<Result>();
        helper.sync((ok,x)->retry.add(new Result(ok,x)));
        helper.setAutoSync(true);
        helper.doAutoSync(); Handler.advance(300_000);
        result(retry,false,"uncertain post-enqueue error blocks retry");
        expect(storage.pending.isEmpty(),"no mutation crossed uncertainty fence");
        helper.setAutoSync(false); runQueued();
    }
    static void deleteCancelsAuto() {
        var storage = CloudStorageHelper.getInstance(0);
        var upload = new ArrayList<Result>();
        SettingsBackupHelper.current=fixture(100);
        helper.sync((ok,x)->upload.add(new Result(ok,x)));
        runQueued(); storage.ackAll();
        result(upload,true,"seed backup");
        helper.setAutoSync(true); runQueued();
        helper.doAutoSync(); runQueued();
        var deleted=new ArrayList<Result>();
        helper.delete((ok,x)->deleted.add(new Result(ok,x)));
        runQueued();
        expect(storage.pending.size()==1,"delete in-flight");
        helper.doAutoSync(); runQueued();
        Handler.advance(1500);
        expect(storage.pending.size()==1,"autosync may not overlap deletion");
        storage.ackAll(); Handler.advance(1500);
        result(deleted,true,"delete accepted");
        expect(storage.pending.isEmpty() && tombstone(storage) && storage.backing.keySet().equals(Set.of(MANIFEST)),
                "stale queued autosync must not replace the required tombstone");
        helper.setAutoSync(false); runQueued();
    }
    static void crossAccountEpochInvalidatesDateWithoutCheckingForever() {
        var a = CloudStorageHelper.getInstance(0);
        var b = CloudStorageHelper.getInstance(1);
        var results = new ArrayList<Result>();
        SettingsBackupHelper.current=fixture(110);
        helper.sync((ok,x)->results.add(new Result(ok,x)));
        runQueued();
        expect(a.pending.size()==1,"A has in-flight write");
        UserConfig.selectedAccount=1;
        b.deferDate=true;
        b.backing.put("neko_settings_updated_at","1234");
        b.backing.put("neko_settings","1");
        var dates=new ArrayList<Long>();
        helper.fetchCloudSyncedDate(dates::add);
        runQueued();
        expect(b.lateReads.size()==1,"B date request starts before A completes");
        a.ackFirst(); Handler.advance(0);
        result(results,false,"A fails cleanly when account changed");
        b.lateReads.removeFirst().run(); Handler.advance(0);
        expect(dates.equals(List.of(-2L)),"invalidated B date callback returns explicit UNKNOWN: "+dates);
        expect(helper.getCloudSyncedDate()==-2L,"invalidated B's cache must also be UNKNOWN, not checking forever");
        b.deferDate=false;
        dates.clear();
        helper.fetchCloudSyncedDate(dates::add);
        runQueued();
        expect(dates.equals(List.of(1234L)) && helper.getCloudSyncedDate()==1234L,"newer valid B refresh replaces unknown.");
        UserConfig.selectedAccount=0;
    }
    static void abortedBeforeDispatchAllowsSafeRetry() {
        var storage = CloudStorageHelper.getInstance(0);
        var results = new ArrayList<Result>();
        SettingsBackupHelper.current=fixture(120);
        storage.deferDispatch=true;
        helper.sync((ok,x)->results.add(new Result(ok,x)));
        runQueued();
        expect(storage.pending.isEmpty() && storage.lateDispatch.size()==1,"no mutation sent until preflight resolves");
        Handler.advance(300_000);
        result(results,false,"preflight timeout notifies caller once");
        storage.deferDispatch=false;
        var retry=new ArrayList<Result>();
        helper.sync((ok,x)->retry.add(new Result(ok,x)));
        runQueued();
        expect(storage.pending.size()==1,"new request can start when expired preflight was never sent");
        storage.lateDispatch.removeFirst().run(); runQueued();
        expect(storage.pending.size()==1,"late bot lookup from timed-out preflight can't enqueue old write");
        storage.ackAll();
        result(retry,true,"new request succeeds");
        result(results,false,"old callback does not re-fire");
    }

    // A transport ACK can be positive even when the application-layer operation did nothing.
    // These are synthetic storage behaviors, not claims about the production bot's ACK schema.
    static void uploadSnapshot(String json, List<Result> results) {
        SettingsBackupHelper.current = json;
        helper.sync((ok, error) -> results.add(new Result(ok, error)));
        runQueued();
        CloudStorageHelper.getInstance(0).ackAll();
    }

    static void expectRepair(List<Result> results, long lastGoodDate, String detail) {
        result(results, false, detail);
        expect(results.get(0).error != null, "verification failure must not look like missing backup");
        expect(helper.getCloudSyncedDate() == CloudSettingsHelper.CLOUD_DATE_REPAIR_REQUIRED,
                "pointer may have changed without proof: explicit reconciliation required");
        expect(helper.getLocalSyncedDate() == lastGoodDate, "unverified mutation cannot advance last verified sync");
    }

    static void droppedChunkDespitePositiveAck(int size, int chunk) {
        var storage = CloudStorageHelper.getInstance(0);
        var results = new ArrayList<Result>();
        uploadSnapshot(fixture(130, size), results);
        result(results, true, "seed complete cloud snapshot");
        String oldPointer = storage.backing.get(MANIFEST);
        String oldKey = generationChunk(oldPointer, chunk);
        String oldChunk = storage.backing.get(oldKey);
        long oldDate = helper.getLocalSyncedDate();
        expect(oldChunk != null, "selected chunk exists in seed");

        // Acknowledge one new-generation write without storing it. The published generation
        // must never change, including when the missing chunk falls in a later readback batch.
        storage.ignoredWrite = key -> key.startsWith(PREFIX) && key.endsWith("_"+chunk);
        results.clear();
        uploadSnapshot(fixture(131, size), results);
        result(results, false, "positive ACK is not verification of the full snapshot");
        expect(oldPointer.equals(storage.backing.get(MANIFEST)) && oldChunk.equals(storage.backing.get(oldKey)),
                "failed immutable generation cannot corrupt or replace the previous backup");
        expect(helper.getLocalSyncedDate()==oldDate && helper.getCloudSyncedDate()==oldDate,
                "unsuccessful unpublished generation keeps old verified dates");
        expect(storage.attemptedWrites.entrySet().stream().anyMatch(e -> storage.ignoredWrite.test(e.getKey())
                && !oldKey.equals(e.getKey()) && !oldChunk.equals(e.getValue())), "new chunk omission exercised");

        var restore = new ArrayList<Result>();
        helper.restore(collect(restore));runQueued();
        result(restore,true,"previous verified backup is still restorable");
        expect(fixture(130,size).equals(SettingsBackupHelper.imported),"old generation remained complete");
        storage.ignoredWrite = key -> false;
        results.clear();uploadSnapshot(fixture(131,size),results);
        result(results,true,"fresh user-requested replacement verifies");
        restore.clear();helper.restore(collect(restore));runQueued();
        result(restore,true,"verified replacement restores");
        expect(fixture(131,size).equals(SettingsBackupHelper.imported),"all replacement bytes round trip");
    }

    static void wrongMetadataDespitePositiveAck(String key, String wrongValue) {
        var storage = CloudStorageHelper.getInstance(0);
        var results = new ArrayList<Result>();
        long oldDate = helper.getLocalSyncedDate();
        int field = switch (key) {
            case "neko_settings" -> 2;
            case "neko_settings_encoding" -> 4;
            default -> 6;
        };
        storage.manifestOverride = value -> {
            String[] fields = value.split(":");
            fields[field] = wrongValue;
            return String.join(":",fields);
        };
        uploadSnapshot(fixture(140), results);
        expect(wrongValue.equals(storage.backing.get(MANIFEST).split(":")[field]), "synthetic bad manifest field persisted");
        expect(!storage.backing.get(MANIFEST).equals(storage.attemptedWrites.get(MANIFEST)), "acknowledged pointer differed from remote pointer");
        result(results,false,"cannot claim success with wrong "+key);
        expect(helper.getLocalSyncedDate()==oldDate, "unverified pointer cannot advance local timestamp");
        storage.manifestOverride = UnaryOperator.identity();
        results.clear();uploadSnapshot(fixture(140),results);
        result(results,true,"manual replacement fixes mismatched pointer");
        expect(helper.getCloudSyncedDate()>0,"verified date published");
    }

    static void deleteAckRetainsChunk() {
        var storage = CloudStorageHelper.getInstance(0);
        var results = new ArrayList<Result>();
        uploadSnapshot(fixture(150), results);
        result(results, true, "seed cloud data");
        long oldDate = helper.getLocalSyncedDate();
        String key = generationChunk(storage.backing.get(MANIFEST),3);
        storage.backing.put("other_client_data", "keep unrelated data");
        storage.ignoredRemovals.add(key);
        results.clear();
        helper.delete(collect(results));runQueued();storage.ackAll();
        expect(storage.backing.containsKey(key) && tombstone(storage),"one chunk survived acknowledged deletion while manifest is tombstoned");
        result(results,false,"partial delete cannot report success");
        expect(CloudSettingsHelper.DELETE_INCOMPLETE.equals(results.get(0).error)
                && helper.getCloudBackupState()==CloudSettingsHelper.CloudBackupState.RESIDUAL
                && helper.getLocalSyncedDate()==oldDate,"partial cleanup is residual, not corruption");
        storage.ignoredRemovals.clear();
        results.clear();helper.delete(collect(results));runQueued();storage.ackAll();
        result(results,true,"subsequent deliberate delete confirms absence");
        expect(helper.getCloudSyncedDate()==-1L && helper.getCloudBackupState()==CloudSettingsHelper.CloudBackupState.NONE,
                "verified deletion confirms no remote backup");
        expect(tombstone(storage) && storage.backing.keySet().equals(Set.of(MANIFEST,"other_client_data"))
                && "keep unrelated data".equals(storage.backing.get("other_client_data")),"delete preserves unrelated keys and tombstone");
    }

    static void readBackTimeout(boolean deleting) {
        var storage = CloudStorageHelper.getInstance(0);
        var results = new ArrayList<Result>();
        if (deleting) {
            uploadSnapshot(fixture(160), results);
            result(results, true, "seed backup before delete");
            results.clear();
            helper.delete((ok, error) -> results.add(new Result(ok, error)));
        } else {
            SettingsBackupHelper.current = fixture(160);
            helper.sync((ok, error) -> results.add(new Result(ok, error)));
        }
        runQueued();
        expect(storage.pending.size() == 1, "mutation started");
        long oldDate = helper.getLocalSyncedDate();
        untilPointerMutation(storage);
        // Delay the read-back of the single canonical pointer after it positively ACKs.
        storage.deferDate = true;
        storage.ackFirst();
        expect(results.isEmpty(), "success callback must wait for read-back");
        expect(storage.lateReads.size() == 1, "verification read really in flight");

        var concurrent = new ArrayList<Result>();
        helper.sync((ok, error) -> concurrent.add(new Result(ok, error)));
        runQueued();
        result(concurrent, false, "verification is still inside the mutation lane");
        expect(storage.pending.isEmpty(), "no overlapping writes while verifying previous snapshot");

        Handler.advance(300_000);
        expectRepair(results, oldDate, "read-back timeout, although all writes ACKed");
        storage.deferDate = false;

        // Once the read-only verification timed out, the old continuation is invalidated,
        // so a fresh deliberate upload is safe. A stale verification result cannot settle it.
        var repair = new ArrayList<Result>();
        SettingsBackupHelper.current = fixture(161);
        helper.sync((ok, error) -> repair.add(new Result(ok, error)));
        runQueued();
        expect(storage.pending.size() == 1, "manual repair can start after read-only timeout");
        storage.lateReads.removeFirst().run();
        runQueued();
        result(results, false, "late verification must not change prior failure callback");
        expect(repair.isEmpty(), "stale verification must not complete newer repair");
        storage.ackAll();
        result(repair, true, "verified manual replacement succeeds");
    }


    static void missingMetadataDespitePositiveAck() {
        var storage = CloudStorageHelper.getInstance(0);
        var results = new ArrayList<Result>();
        long oldDate = helper.getLocalSyncedDate();
        storage.ignoredWrites.add(MANIFEST);
        uploadSnapshot(fixture(170),results);
        expect(storage.attemptedWrites.containsKey(MANIFEST),"pointer setter positively acknowledged");
        expect(!storage.backing.containsKey(MANIFEST),"a literal no-op left the pointer missing");
        result(results,false,"missing acknowledged pointer must not report success");
        expect(helper.getLocalSyncedDate()==oldDate,"missing pointer cannot update verification timestamp");
    }

    static void metadataChangesDuringVerification() {
        var storage = CloudStorageHelper.getInstance(0);
        var results = new ArrayList<Result>();
        uploadSnapshot(fixture(170),results);
        result(results,true,"seed before concurrent pointer mutation");
        String oldPointer=storage.backing.get(MANIFEST);
        String newPointer=oldPointer.substring(0,oldPointer.lastIndexOf(':')+1)+"1";
        long oldDate=helper.getLocalSyncedDate();
        storage.afterItemRead=keys -> {
            if (Arrays.stream(keys).anyMatch(key -> key.startsWith(PREFIX))) {
                storage.backing.put(MANIFEST,newPointer);
                storage.afterItemRead=null;
            }
        };
        results.clear();uploadSnapshot(fixture(171),results);
        result(results,false,"external pointer change during readback aborts publication");
        expect(newPointer.equals(storage.backing.get(MANIFEST)) && helper.getLocalSyncedDate()==oldDate,
                "operation did not overwrite new pointer or report a verified local sync");
    }

    static void newBackupKeyAppearsAfterDelete() {
        var storage = CloudStorageHelper.getInstance(0);
        var results = new ArrayList<Result>();
        uploadSnapshot(fixture(172), results);
        result(results, true, "seed backup");
        long oldDate = helper.getLocalSyncedDate();
        results.clear();
        // Another client might have created a new key while the expected old keys
        // were removed. All targeted removals applied; the server namespace isn't empty.
        storage.afterRemove = () -> storage.backing.put("neko_settings_999", "new concurrent chunk");
        helper.delete((ok, error) -> results.add(new Result(ok, error)));
        runQueued();
        storage.ackAll();
        expect(tombstone(storage) && storage.backing.keySet().equals(Set.of(MANIFEST,"neko_settings_999")),
                "only tombstone and concurrent new key remain after delete");
        result(results,false,"delete verification must use the current backup namespace");
        expect(CloudSettingsHelper.DELETE_INCOMPLETE.equals(results.get(0).error)
                && helper.getLocalSyncedDate()==oldDate,"leftover data is reported separately from successful deletion");
    }


    static void verificationTotalDeadlineBeatsTimelyPerRequestReplies() {
        var storage = CloudStorageHelper.getInstance(0);
        var results = new ArrayList<Result>();
        long oldDate = helper.getLocalSyncedDate();
        SettingsBackupHelper.current = fixture(180, 730_000);
        helper.sync(collect(results));runQueued();
        storage.deferItemBatches = true;
        storage.ackAll();
        long chunks=storage.backing.keySet().stream().filter(key->key.startsWith(PREFIX)).count();
        expect(chunks>200,"fixture spans at least five verification batches, got "+chunks);
        expect(results.isEmpty()&&storage.lateReads.size()==1,"first verification batch in flight");
        for (int i=0;i<4;i++) {
            Handler.advance(44_000);
            expect(results.isEmpty()&&storage.lateReads.size()==1,"only one batch in flight within deadline");
            storage.lateReads.removeFirst().run();runQueued();
            expect(storage.pending.isEmpty(),"no early publication");
        }
        expect(results.isEmpty()&&storage.lateReads.size()==1,"fifth verification admitted after 176 seconds");
        Handler.advance(3_999);expect(results.isEmpty(),"budget has one millisecond remaining");
        Handler.advance(1);
        result(results,false,"deadline expires despite timely earlier responses");
        expect(!storage.backing.containsKey(MANIFEST)&&helper.getLocalSyncedDate()==oldDate,"no pointer was published from incomplete verification");
        storage.deferItemBatches=false;
        var repaired=new ArrayList<Result>();SettingsBackupHelper.current=fixture(181);
        helper.sync(collect(repaired));runQueued();
        expect(storage.pending.size()==1,"manual replacement after read-only timeout");
        storage.lateReads.removeFirst().run();runQueued();
        result(results,false,"late final batch cannot re-complete older timeout");
        expect(repaired.isEmpty(),"late verification cannot settle new retry");
        storage.ackAll();result(repaired,true,"new replacement verified");
    }

    static void guardedPointerUnsent(boolean afterTimeout) {
        var storage=CloudStorageHelper.getInstance(0);
        var results=new ArrayList<Result>();
        uploadSnapshot(fixture(275),results);
        result(results,true,"existing canonical backup");
        String previous=storage.backing.get(MANIFEST);
        long date=helper.getCloudSyncedDate();
        results.clear();helper.setIncludeApiKeys(true);SettingsBackupHelper.current=fixture(276);
        helper.sync(collect(results));runQueued();untilPointerMutation(storage);
        var request=storage.pending.remove(0);
        expect(request.stillAllowed().getAsBoolean(),"admitted write initially has valid consent");
        helper.setIncludeApiKeys(false);
        if(afterTimeout){
            Handler.advance(46_000);
            result(results,false,"watchdog delivered pending uncertainty once");
            expect(helper.getCloudSyncedDate()==CloudSettingsHelper.CLOUD_DATE_UNKNOWN,"pointer unresolved until local rejection");
        }
        helper.setIncludeApiKeys(true);
        expect(!request.stillAllowed().getAsBoolean(),"a revoked queued write stays revoked even after re-enabling");
        request.unsent().run();runQueued();
        expect(previous.equals(storage.backing.get(MANIFEST)),"proven-unsent pointer was never written");
        result(results,false,"local rejection neither succeeds nor duplicates prior timeout");
        if(!afterTimeout)expect(LocaleController.getString(R.string.CloudConfigApiKeysChanged).equals(results.get(0).error),
                "pre-native consent revocation uses the localized reason");
        expect(helper.getCloudSyncedDate()==date&&helper.getLocalSyncedDate()==date,
                "known-unsent is not repair-required and cannot replace previously verified date");
        var retry=new ArrayList<Result>();helper.sync(collect(retry));runQueued();storage.ackAll();
        result(retry,true,"independent retry after local no-send can enter transport");
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected one scenario");
        String mode = args[0];
        if(mode.equals("serialization")) uploadSerialization();
        if(mode.equals("duplicate")) duplicateAck();
        if(mode.equals("auto")) autoQueue();
        if(mode.equals("timeout")) timeoutPreservesMutationFence();
        if(mode.equals("account")) oldAccountCompletion();
        if(mode.equals("statusobserver")) lateAcknowledgmentRefreshesStatusWithoutRepeatingResult();
        if(mode.equals("missingmetadata")) missingOrMalformedCloudMetadataDoesNotThrow();
        if(mode.equals("rejectedsettings")) rejectedSettingsRestoreDoesNotReportSuccessOrUpdateDates();
        if(mode.equals("autobulletin")) autoBulletin(false);
        if(mode.equals("autobulletinswitched")) autoBulletin(true);
        if(mode.equals("date")) staleDateAfterDelete();
        if(mode.equals("readtimeout")) timedOutRestoreReadCannotMutate();
        if(mode.equals("opaqueerror")) opaqueMutationErrorFencesRetry();
        if(mode.equals("autodelete")) deleteCancelsAuto();
        if(mode.equals("crossepoch")) crossAccountEpochInvalidatesDateWithoutCheckingForever();
        if(mode.equals("preflight")) abortedBeforeDispatchAllowsSafeRetry();
        if (mode.equals("dropmiddle")) droppedChunkDespitePositiveAck(14_400, 3);
        if (mode.equals("droplaterbatch")) droppedChunkDespitePositiveAck(240_000, 53);
        if (mode.equals("badverifycount")) wrongMetadataDespitePositiveAck("neko_settings", "999");
        if (mode.equals("badverifyencoding")) wrongMetadataDespitePositiveAck("neko_settings_encoding", "unknown");
        if (mode.equals("badverifydate")) wrongMetadataDespitePositiveAck("neko_settings_updated_at", "1");
        if (mode.equals("partialdelete")) deleteAckRetainsChunk();
        if (mode.equals("uploadverifytimeout")) readBackTimeout(false);
        if (mode.equals("deleteverifytimeout")) readBackTimeout(true);
        if (mode.equals("missingverifymetadata")) missingMetadataDespitePositiveAck();
        if (mode.equals("changedverifymetadata")) metadataChangesDuringVerification();
        if (mode.equals("concurrentdeletekey")) newBackupKeyAppearsAfterDelete();
        if (mode.equals("verifytotaldeadline")) verificationTotalDeadlineBeatsTimelyPerRequestReplies();
        if (mode.equals("localprep")) uploadPreparationOwnership();
        if (mode.equals("localupreject")) rejectedWorker(false);
        if (mode.equals("localrestorereject")) rejectedWorker(true);
        if (mode.equals("localuptimeout")) pausedUploadFault("timeout");
        if (mode.equals("localupswitch")) pausedUploadFault("switch");
        if (mode.equals("localrestoretimeout")) pauseRestoreWorker("timeout");
        if (mode.equals("localrestoreswitch")) pauseRestoreWorker("switch");
        if (mode.equals("localrestoreuid")) pauseRestoreWorker("uid");
        if (mode.equals("localblockedworker")) blockedWorkerResponsiveness();
        if (mode.equals("localtimeoutnewowner")) staleWorkerDuringNewOperation();
        if (mode.equals("localparsefailure")) decodeFailure();
        if (mode.equals("localcapturefailure")) uploadLocalFailure(true);
        if (mode.equals("localserializefailure")) uploadLocalFailure(false);
        if (mode.equals("localautodisable")) autoDisabledBeforeDispatch(false);
        if (mode.equals("localautopreflightdisable")) autoDisabledBeforeDispatch(true);
        if (mode.equals("localautocoalesce")) autoCoalescesDuringLocalPrep();
        if (mode.equals("localdirtyrepairfailure")) dirtyRepairPrepFailure();
        if (mode.equals("epochworker")) sameUidStaleUploadWorker();
        if (mode.equals("epochpreflight")) sameUidStaleBotPreflight();
        if (mode.equals("epochack")) sameUidStalePhysicalAck(false);
        if (mode.equals("epochlateack")) sameUidStalePhysicalAck(true);
        if (mode.equals("epochopaque")) sameUidStaleOpaqueMutation(false);
        if (mode.equals("epochautoopaque")) sameUidStaleOpaqueMutation(true);
        if (mode.equals("epochrestore")) sameUidStaleRestoreWorker();
        if (mode.equals("epochdeletelist")) sameUidStaleDelete(false);
        if (mode.equals("epochdeleteack")) sameUidStaleDelete(true);
        if (mode.equals("epochdirtyotheruid")) unrelatedDirtyUidKeepsRepairStatus();
        if (mode.equals("epochcache")) sameUidStatusCache();
        if (mode.equals("epochstatus")) sameUidOldStatusResponse(false);
        if (mode.equals("epochstatusfreshfirst")) sameUidOldStatusResponse(true);
        if (mode.equals("epochqueuedauto")) sameUidQueuedAuto(false);
        if (mode.equals("epochmanualauto")) sameUidQueuedAuto(true);
        if (mode.equals("guarded-unsent")) guardedPointerUnsent(false);
        if (mode.equals("guarded-late-unsent")) guardedPointerUnsent(true);
        System.out.println("PASS: real CloudSettingsHelper + fake Android clock and transport ("+mode+")");
    }
}
class Context { public static final int MODE_PRIVATE=0; }
class FakeApp {
    final SharedPreferences prefs=new SharedPreferences();
    SharedPreferences getSharedPreferences(String name,int mode){return prefs;}
    String getPackageName(){return "synthetic.app";}
}
class Build { static class VERSION { static final int SDK_INT=28; } }
class Application { static String getProcessName(){return "synthetic.app";} }
class NotificationCenter {
    static final int activeAccountChanged=1;
    interface Delegate { void run(int id,int account,Object...args); }
    static final NotificationCenter GLOBAL=new NotificationCenter();
    Delegate observer;
    static NotificationCenter getGlobalInstance(){return GLOBAL;}
    void addObserver(Delegate delegate,int id){observer=delegate;}
}
class ApplicationLoader { static final FakeApp applicationContext=new FakeApp(); }
class SharedPreferences {
    interface OnSharedPreferenceChangeListener { void onSharedPreferenceChanged(SharedPreferences p,String key); }
    final Map<String,Object> vals=new HashMap<>();
    long getLong(String k,long fallback){return ((Number)vals.getOrDefault(k,fallback)).longValue();}
    boolean getBoolean(String k,boolean fallback){return (Boolean)vals.getOrDefault(k,fallback);}
    String getString(String k,String fallback){return (String)vals.getOrDefault(k,fallback);}
    SharedPreferences putString(String k,String v){CloudIntegrationAudit.mainOnly("receipt preference");vals.put(k,v);return this;}
    SharedPreferences remove(String k){CloudIntegrationAudit.mainOnly("remove preference");vals.remove(k);return this;}
    boolean commit(){return true;}
    SharedPreferences edit(){return this;}
    SharedPreferences putLong(String k,long v){CloudIntegrationAudit.mainOnly("date preference");vals.put(k,v);return this;}
    SharedPreferences putBoolean(String k,boolean v){CloudIntegrationAudit.mainOnly("boolean preference");vals.put(k,v);return this;}
    void apply(){}
}
class Handler {
    record Job(Runnable run,long at,long sequence) {}
    static volatile long now;
    static long sequence;
    static final PriorityQueue<Job> queue=new PriorityQueue<>(Comparator.comparingLong(Job::at).thenComparingLong(Job::sequence));
    Handler(Looper looper) {}
    boolean post(Runnable r){return postDelayed(r,0);}
    boolean postDelayed(Runnable r,long delay){synchronized(Handler.class){queue.add(new Job(r,now+Math.max(0,delay),sequence++));}return true;}
    boolean postAtTime(Runnable r,long when){synchronized(Handler.class){queue.add(new Job(r,when,sequence++));}return true;}
    void removeCallbacks(Runnable r){synchronized(Handler.class){queue.removeIf(job->job.run==r);}}
    static void advance(long millis){
        CloudIntegrationAudit.mainOnly("Handler drain");
        long end=now+millis;
        int n=0;
        for(;;){
            Job job;
            synchronized(Handler.class){
                if(queue.isEmpty()||queue.peek().at>end){now=end;return;}
                job=queue.remove(); now=job.at;
            }
            if(++n>20_000) throw new AssertionError("scheduler did not become idle");
            job.run.run();
        }
    }
}
class Looper {
    static final Thread owner=Thread.currentThread();
    static final Looper main=new Looper();
    static Looper getMainLooper(){return main;}
    static Looper myLooper(){return Thread.currentThread()==owner?main:null;}
}
/** Test-controlled worker executor: default fixtures run each work item on its own
 * real host thread and join before returning. Fault fixtures defer admission and
 * hold/release it explicitly so main tasks/watchdogs can execute while work stalls. */
class FakeWorker extends AbstractExecutorService {
    static boolean defer,reject;
    static int cancelCount;
    static final Deque<Runnable> pending=new ArrayDeque<>();
    static final AtomicReference<Throwable> failure=new AtomicReference<>();
    @Override public void execute(Runnable task) {
        CloudIntegrationAudit.mainOnly("worker submission");
        if(reject)throw new RejectedExecutionException("synthetic worker rejection");
        pending.add(task);
        if(!defer)runFirst();
    }
    static Thread startFirst(){
        Runnable task=pending.removeFirst();
        Thread worker=new Thread(() -> {try{task.run();}catch(Throwable t){failure.set(t);}},"synthetic-cloud-worker");
        worker.setDaemon(true);worker.start();return worker;
    }
    static void join(Thread worker){try{worker.join(5000);}catch(InterruptedException e){throw new AssertionError(e);}CloudIntegrationAudit.expect(!worker.isAlive(),"synthetic worker did not stop");Throwable t=failure.getAndSet(null);if(t!=null)throw new AssertionError("worker threw",t);}
    static void runFirst(){join(startFirst());}
    static void runIfPending(){if(!pending.isEmpty())runFirst();}
    static void runAll(){while(!pending.isEmpty())runFirst();}
    @Override public void shutdown(){}
    @Override public List<Runnable> shutdownNow(){return new ArrayList<>();}
    @Override public boolean isShutdown(){return false;}
    @Override public boolean isTerminated(){return false;}
    @Override public boolean awaitTermination(long time,TimeUnit unit){return false;}
}
class CloudPayloadWorker {
    private final FakeWorker worker=new FakeWorker();
    // Keep an explicit result callback for injected duplicate/stale-delivery tests. Real worker
    // suppresses canceled completion; the fake can replay a result to model already-posted work.
    static volatile Runnable lastDelivery;
    static volatile boolean deliverCanceled;
    <T> Runnable submit(Callable<T> work, BiConsumer<T,Throwable> completion) {
        final AtomicBoolean canceled=new AtomicBoolean();
        Runnable task=()->{
            if(canceled.get()&&!deliverCanceled)return;
            T value=null; Throwable failure=null;
            try{value=work.call();}catch(Throwable error){failure=error;}
            final T completed=value; final Throwable error=failure;
            Runnable deliver=()->completion.accept(completed,error);
            lastDelivery=deliver;
            if(!canceled.get()||deliverCanceled)deliver.run();
        };
        worker.execute(task);
        return ()->{FakeWorker.cancelCount++;canceled.set(true);if(!deliverCanceled)FakeWorker.pending.remove(task);};
    }
    static void replayLast(){
        Runnable delivery=lastDelivery;
        CloudIntegrationAudit.expect(delivery!=null,"worker callback was produced");
        Thread replay=new Thread(()->{try{delivery.run();}catch(Throwable t){FakeWorker.failure.set(t);}},"synthetic-late-worker-result");replay.setDaemon(true);replay.start();FakeWorker.join(replay);
    }
}
class SystemClock {static long elapsedRealtime(){return Handler.now;} static long uptimeMillis(){return Handler.now;} }
class AndroidUtilities {
    static final Handler h=new Handler(Looper.getMainLooper());
    static void runOnUIThread(Runnable r){h.post(r);}
    static void runOnUIThread(Runnable r,long delay){h.postDelayed(r,delay);}
    static void cancelRunOnUIThread(Runnable r){h.removeCallbacks(r);}
}
class SparseArray<T> {
    final HashMap<Integer,T> m=new HashMap<>();
    T get(int k){return m.get(k);}
    T get(int k,T d){return m.getOrDefault(k,d);}
    void put(int k,T v){m.put(k,v);}
    void remove(int k){m.remove(k);}
    void delete(int k){m.remove(k);}
    void clear(){m.clear();}
}
class Utilities {
    interface Callback<T> { void run(T value); }
    interface Callback2<A,B> { void run(A a,B b); }
}
class UserConfig {
    static final int MAX_ACCOUNT_COUNT=2;
    static int selectedAccount=0;
    static void select(int slot){selectedAccount=slot;NotificationCenter.GLOBAL.observer.run(NotificationCenter.activeAccountChanged,slot);}
    int loginTime=1;
    static long[] ids={101,202};
    static final class AccountSession {
        final long userId;
        private AccountSession(long userId){this.userId=userId;}
    }
    static final AccountSession[] sessions={new AccountSession(101),new AccountSession(202)};
    static synchronized AccountSession sessionFor(int slot){
        // Existing tests set ids directly for account replacement. Rotate to model setCurrentUser.
        if(sessions[slot].userId!=ids[slot])sessions[slot]=new AccountSession(ids[slot]);
        return sessions[slot];
    }
    static synchronized void relogin(int slot){
        long sameUid=ids[slot];
        ids[slot]=0; sessionFor(slot); // clear invalidates in-flight work
        ids[slot]=sameUid; sessionFor(slot); // new authorization, same numeric UID
    }
    static synchronized void profileRefresh(int slot){sessionFor(slot); /* unchanged UID: same auth */ }
    AccountSession getAccountSession(){return sessionFor(i);}
    boolean matchesAccountSession(AccountSession expected){return expected!=null&&expected.userId>0&&sessionFor(i)==expected;}
    Object unacceptedTermsOfService;
    final int i;
    UserConfig(int i){this.i=i;}
    static UserConfig getInstance(int i){return new UserConfig(i);}
    long getClientUserId(){return ids[i];}
    boolean isClientActivated(){return getClientUserId()>0;}
}
class app { static class exteraless { static class badges { static class ClientAccess {
    static boolean isDenied(int slot){return false;}
}}}}
class Base64 {
    static final int NO_WRAP=0, DEFAULT=0;
    static volatile boolean requireWorker,blockEncode;
    static volatile int encodeCount;
    static final CountDownLatch entered=new CountDownLatch(1), release=new CountDownLatch(1);
    static String encodeToString(byte[] b,int flags){
        if(requireWorker)CloudIntegrationAudit.workerOnly("base64 encode");
        encodeCount++;
        if(blockEncode){
            CloudIntegrationAudit.workerOnly("blocked encoding");entered.countDown();
            // Deliberately model CPU work that cannot be interrupted immediately.
            boolean interrupted=false;
            while(true){try{release.await();break;}catch(InterruptedException e){interrupted=true;}}
            if(interrupted)Thread.currentThread().interrupt();
        }
        return java.util.Base64.getEncoder().encodeToString(b);
    }
    static byte[] decode(String s,int flags){if(requireWorker)CloudIntegrationAudit.workerOnly("base64 decode");return java.util.Base64.getDecoder().decode(s);}
}
class FileLog {static void e(Throwable t) {}}
class LocaleController { static String getString(int key){return "resource:"+key;} }
class SettingsBackupHelper {
    static volatile int snapshotCount,serializationCount,importCount;
    static volatile boolean requireWorker, lastIncludeApiKeys, captureFailure, serializeFailure;
    static volatile String current, imported;
    static Runnable onImport;
    static RuntimeException importFailure;
    static final class CloudBackupSnapshot {
        final String value;
        final boolean includeApiKeys;
        CloudBackupSnapshot(String value,boolean includeApiKeys){this.value=value;this.includeApiKeys=includeApiKeys;}
    }
    static CloudBackupSnapshot captureCloudBackup(boolean includeApiKeys){
        CloudIntegrationAudit.mainOnly("capture immutable settings snapshot");
        if(captureFailure)throw new IllegalArgumentException("synthetic fixture text never expose");
        snapshotCount++;lastIncludeApiKeys=includeApiKeys;return new CloudBackupSnapshot(current,includeApiKeys);
    }
    static String serializeCloudBackup(CloudBackupSnapshot snapshot){
        CloudIntegrationAudit.workerOnly("serialize immutable settings snapshot");
        if(serializeFailure)throw new IllegalArgumentException("synthetic fixture text never expose");
        serializationCount++;return snapshot.value;
    }
    // Baseline-only method. New helper must not call this from main or worker.
    static String backupSettingsJson(boolean cloud,int indent,boolean includeApiKeys){
        if(requireWorker)CloudIntegrationAudit.workerOnly("settings snapshot serialization");
        snapshotCount++;serializationCount++;lastIncludeApiKeys=includeApiKeys;return current;
    }
    static final class CloudNoSupportedSettingsException extends RuntimeException {}
    static final class CloudRestoreException extends RuntimeException {
        final boolean rollbackIncomplete;
        CloudRestoreException(boolean rollbackIncomplete){this.rollbackIncomplete=rollbackIncomplete;}
    }
    static JsonObject parseCloudSettings(String json, boolean includeApiKeys) { return GsonUtil.toJsonObject(json); }
    static void applyCloudSettings(JsonObject json, boolean includeApiKeys){CloudIntegrationAudit.mainOnly("settings import");if(importFailure!=null)throw importFailure;importCount++;imported=json.value;if(onImport!=null)onImport.run();}
}
class JsonObject { final String value; JsonObject(String value){this.value=value;} }
class GsonUtil {
    static volatile boolean requireWorker,fail;
    static JsonObject toJsonObject(String s){if(requireWorker)CloudIntegrationAudit.workerOnly("Gson parse");if(fail)throw new IllegalArgumentException("synthetic parse error");return new JsonObject(s);}
}
class BulletinFactory {
    static final List<Object[]> messages = new ArrayList<>();
    Object[] message;
    static BulletinFactory global(){return new BulletinFactory();}
    BulletinFactory createSimpleBulletin(Object... args){message=args;return this;}
    void show(){messages.add(message);}
}
class CloudStorageHelper {
    interface GuardedCallback<T>{
        void run(T value,String error,boolean positiveAck);
        default void definitelyUnsent(String error){run(null,error,false);}
        default boolean stillAllowed(){return true;}
    }
    boolean deferDispatch;
    final Deque<Runnable> lateDispatch = new ArrayDeque<>();
    private boolean admitted(BooleanSupplier identity, BooleanSupplier dispatch, GuardedCallback<?> callback) {
        CloudIntegrationAudit.mainOnly("transport dispatch");
        if (!identity.getAsBoolean()) {
            callback.run(null, "ACCOUNT_CHANGED", false);
            return false;
        }
        if (!dispatch.getAsBoolean()) {
            callback.run(null, "REQUEST_EXPIRED", false);
            return false;
        }
        return true;
    }
    private BooleanSupplier identity(UserConfig.AccountSession expected){return ()->UserConfig.getInstance(slot).matchesAccountSession(expected);}
    private BooleanSupplier identity(long expectedUser){return ()->UserConfig.getInstance(slot).getClientUserId()==expectedUser;}
    private <T> GuardedCallback<T> guardedReceipt(UserConfig.AccountSession session, GuardedCallback<T> callback){
        return new GuardedCallback<T>() {
            public void run(T value,String error,boolean ack) {
                // In-flight real ACK can retire the physical lane without exposing stale result bytes.
                if(!identity(session).getAsBoolean())callback.run(null,"ACCOUNT_CHANGED",ack);
                else callback.run(value,error,ack);
            }
            public boolean stillAllowed(){return identity(session).getAsBoolean()&&callback.stillAllowed();}
            public void definitelyUnsent(String error){callback.definitelyUnsent(error);}
        };
    }
    void setItem(String key,String value,long expectedUser,BooleanSupplier dispatch,GuardedCallback<String> callback){
        setItemCore(key,value,identity(expectedUser),dispatch,callback);
    }
    void setItem(String key,String value,UserConfig.AccountSession expected,BooleanSupplier dispatch,GuardedCallback<String> callback){
        setItemCore(key,value,identity(expected),dispatch,guardedReceipt(expected,callback));
    }
    private void setItemCore(String key,String value,BooleanSupplier identity,BooleanSupplier dispatch,GuardedCallback<String> callback){
        Runnable invoke=()->{
            if(admitted(identity,dispatch,callback))
                pending.add(new Request(key,() -> {
                    attemptedWrites.put(key, value);
                    if (!ignoredWrites.contains(key) && !ignoredWrite.test(key)) {
                        backing.put(key, key.equals(CloudIntegrationAudit.MANIFEST) ? manifestOverride.apply(value)
                                : forcedWriteValues.getOrDefault(key, value));
                    }
                }, () -> callback.run("true", null, true), e -> callback.run(null, e, false),
                    callback::stillAllowed, ()->callback.definitelyUnsent("REQUEST_NOT_SENT")));
        };
        if(deferDispatch)lateDispatch.add(invoke);else invoke.run();
    }
    void getItem(String key,UserConfig.AccountSession expected,BooleanSupplier dispatch,GuardedCallback<String> callback){
        getItems(new String[]{key},expected,dispatch,(result,error,ack)->callback.run(result==null?null:result.get(key),error,ack));
    }
    void getItems(String[] keys,long expectedUser,BooleanSupplier dispatch,GuardedCallback<HashMap<String,String>> callback){
        getItemsCore(keys,identity(expectedUser),dispatch,callback);
    }
    void getItems(String[] keys,UserConfig.AccountSession expected,BooleanSupplier dispatch,GuardedCallback<HashMap<String,String>> callback){
        getItemsCore(keys,identity(expected),dispatch,guardedReceipt(expected,callback));
    }
    private void getItemsCore(String[] keys,BooleanSupplier identity,BooleanSupplier dispatch,GuardedCallback<HashMap<String,String>> callback){
        if(!admitted(identity,dispatch,callback))return;
        readCount++;
        var result=new HashMap<String,String>();
        for(String key:keys)if(backing.containsKey(key))result.put(key,backing.get(key));
        if (afterItemRead != null) afterItemRead.accept(keys);
        boolean oneStatus = deferDate && keys.length == 1 && keys[0].equals(CloudIntegrationAudit.MANIFEST);
        if (oneStatus) deferDate=false;
        if(deferItemBatches || oneStatus)lateReads.add(()->callback.run(result,null,true));
        else callback.run(result,null,true);
    }
    void getKeys(long expectedUser,BooleanSupplier dispatch,GuardedCallback<String[]> callback){
        getKeysCore(identity(expectedUser),dispatch,callback);
    }
    void getKeys(UserConfig.AccountSession expected,BooleanSupplier dispatch,GuardedCallback<String[]> callback){
        getKeysCore(identity(expected),dispatch,guardedReceipt(expected,callback));
    }
    private void getKeysCore(BooleanSupplier identity,BooleanSupplier dispatch,GuardedCallback<String[]> callback){
        if(!admitted(identity,dispatch,callback))return;
        readCount++;
        String[] result = backing.keySet().toArray(String[]::new);
        if (deferKeys) lateReads.add(() -> callback.run(result, null, true));
        else callback.run(result, null, true);
    }
    void removeItems(String[] keys,long expectedUser,BooleanSupplier dispatch,GuardedCallback<String> callback){
        removeItemsCore(keys,identity(expectedUser),dispatch,callback);
    }
    void removeItems(String[] keys,UserConfig.AccountSession expected,BooleanSupplier dispatch,GuardedCallback<String> callback){
        removeItemsCore(keys,identity(expected),dispatch,guardedReceipt(expected,callback));
    }
    private void removeItemsCore(String[] keys,BooleanSupplier identity,BooleanSupplier dispatch,GuardedCallback<String> callback){
        if(admitted(identity,dispatch,callback))
            pending.add(new Request("remove",() -> {
                for (String key : keys) if (!ignoredRemovals.contains(key)) backing.remove(key);
                if (afterRemove != null) afterRemove.run();
            }, () -> callback.run("true", null, true), error -> callback.run(null, error, false),
                    callback::stillAllowed, ()->callback.definitelyUnsent("REQUEST_NOT_SENT")));
    }
    static final CloudStorageHelper[] instances = {new CloudStorageHelper(0), new CloudStorageHelper(1)};
    static CloudStorageHelper getInstance(int slot) { return instances[slot]; }
    final int slot;
    int readCount;
    boolean deferDate, deferItemBatches, deferKeys;
    final Set<String> ignoredWrites = new HashSet<>();
    Predicate<String> ignoredWrite = key -> false;
    UnaryOperator<String> manifestOverride = UnaryOperator.identity();
    final Set<String> ignoredRemovals = new HashSet<>();
    final Map<String, String> forcedWriteValues = new HashMap<>();
    final Map<String, String> attemptedWrites = new LinkedHashMap<>();
    Consumer<String[]> afterItemRead;
    Runnable afterRemove;
    final Deque<Runnable> lateReads = new ArrayDeque<>();
    final Map<String, String> backing = new LinkedHashMap<>();
    final List<Request> pending = new ArrayList<>();

    private CloudStorageHelper(int slot) { this.slot = slot; }

    record Request(String target, Runnable apply, Runnable success, Consumer<String> failure, BooleanSupplier stillAllowed, Runnable unsent) {}
    Ack ackFirst(){
        var request=pending.remove(0);
        request.apply.run();request.success.run();
        Handler.advance(0);
        return new Ack(request.success,request.failure);
    }
    record Ack(Runnable success,Consumer<String> failure){
        void reply(boolean ok){if(ok)success.run();else failure.accept("FAKE_ERROR");}
    }
    void ackAll(){for(int i=0;!pending.isEmpty() && i<10_000;i++)ackFirst();if(!pending.isEmpty())throw new AssertionError("transport did not drain");}
}
