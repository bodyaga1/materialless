import java.util.*;
import java.lang.ref.WeakReference;

/** Actual onboarding picker ownership/UI methods and actual request allocation/dispatch.
 * Intents, Activity/session/prefs and importer admission are synthetic; no files or plugins execute. */
public class OnboardingPickerLifecycleFixture {
    static final Uri FIRST=new Uri("synthetic-first"),SECOND=new Uri("synthetic-second");
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    static void equal(Object actual,Object expected,String label){if(!Objects.equals(actual,expected))throw new AssertionError(label+": actual="+actual+" expected="+expected);}
    static void setup(){UserConfig.reset();MediaDataController.generations=new long[]{0,0};OnboardingPluginImport.imports=0;OnboardingPluginImport.calls=0;OnboardingPluginImport.throwAdmission=false;OnboardingPluginImport.lastData=null;OnboardingPluginImport.lastActivity=null;Toast.shown=0;}
    static Intent selected(Uri uri){return new Intent(uri);}
    static void result(Activity host,BaseFragment top,int code,int status,Intent data){
        if(OnboardingPickerOrigin.dispatchActivityResult(host,code,status,data))return;
        if(top!=null)top.onActivityResultFragment(code,status,data);
    }
    static void hostDestroyed(Activity host){
        OnboardingPickerOrigin.onActivityDestroyed(host);
        host.destroyed=true;
    }
    static void noImport(String label){equal(OnboardingPluginImport.imports,0,label+": no importer admission");}
    static void admitted(Activity host,Uri uri){equal(OnboardingPluginImport.imports,1,"exactly one importer admission");require(OnboardingPluginImport.lastActivity==host&&OnboardingPluginImport.lastData.getData()==uri,"only rightful host and selected data reach importer");}
    static void retry(Wizard wizard,int previous){
        int before=wizard.activity.launches;wizard.launch();require(wizard.activity.launches==before+1,"fresh retry opens picker after stale/canceled ownership consumed");require(wizard.activity.lastCode!=previous,"new selection never reuses prior request code");
        result(wizard.activity,wizard,wizard.activity.lastCode,Activity.RESULT_OK,selected(SECOND));admitted(wizard.activity,SECOND);
    }
    static void validBeforeResume(){
        setup();Wizard w=new Wizard();w.launch();int code=w.activity.lastCode;require(w.activity.launches==1&&w.awaiting(),"first picker open with live outstanding result");
        Intent picker=w.activity.lastIntent;require(Intent.ACTION_OPEN_DOCUMENT.equals(picker.action)&&"*/*".equals(picker.type)&&picker.multiple&&picker.readGrant&&Intent.CATEGORY_OPENABLE.equals(picker.category),"existing multi-select read-only SAF chooser contract");
        w.paused=true;result(w.activity,w,code,Activity.RESULT_OK,selected(FIRST));admitted(w.activity,FIRST);
        require(!w.awaiting(),"matching result consumes outstanding picker before onResume");w.onResume();result(w.activity,w,code,Activity.RESULT_OK,selected(SECOND));admitted(w.activity,FIRST);
    }
    static void sameUidStale(boolean zero){
        setup();if(zero)UserConfig.prelogin();Wizard w=new Wizard(!zero);w.launch();int code=w.activity.lastCode;
        UserConfig.relogin(0,zero?0:101);result(w.activity,w,code,Activity.RESULT_OK,selected(FIRST));noImport("same UID reauthorization invalidates old picker (including UID0)");
        require(!w.awaiting()&&w.needsRetry(),"stale rightful result clears pending selection and reports choose again");
        if(zero)retry(w,code);else {int launches=w.activity.launches;w.launch();equal(w.activity.launches,launches,"stale settings wizard cannot silently bind a replacement session");Wizard fresh=new Wizard();retry(fresh,code);}
    }
    static void wrongHost(){
        setup();Wizard owner=new Wizard();owner.launch();int code=owner.activity.lastCode;Activity foreign=new Activity();
        result(foreign,owner,code,Activity.RESULT_OK,selected(SECOND));noImport("matching code delivered through wrong Activity must not import");require(owner.awaiting(),"wrong-host receipt does not consume rightful owner ticket");
        result(owner.activity,owner,code,Activity.RESULT_OK,selected(FIRST));admitted(owner.activity,FIRST);
    }
    static void hiddenOwner(){
        setup();Wizard owner=new Wizard();owner.launch();int code=owner.activity.lastCode;owner.last=false;BaseFragment unrelated=new BaseFragment();unrelated.activity=owner.activity;
        result(owner.activity,unrelated,code,Activity.RESULT_OK,selected(FIRST));noImport("hidden retained wizard cannot import");require(unrelated.superResults==0,"reserved picker result never leaks to unrelated top fragment");
        require(!owner.awaiting()&&owner.needsRetry(),"actual retained origin consumes hidden result and marks choose again");owner.last=true;retry(owner,code);
    }
    static void staleState(String reason){
        setup();Wizard w=new Wizard();w.launch();int code=w.activity.lastCode;Activity original=w.activity;
        switch(reason){
            case "selected":UserConfig.selectedAccount=1;break;
            case "fragment-account":w.currentAccount=1;break;
            case "uidchange":UserConfig.relogin(0,999);break;
            case "cleanup":MediaDataController.generations[0]++;break;
            case "hidden":w.last=false;break;
            case "removing":w.removing=true;break;
            case "finishing":w.activity.finishing=true;break;
            case "destroyed":w.activity.destroyed=true;break;
            case "covered-host":((HostActivity)w.activity).allowed=false;break;
            case "host-check-throws":((HostActivity)w.activity).throwsCheck=true;break;
            case "activity-replaced":w.activity=new HostActivity();break;
            case "page":w.leaveMigration();break;
            case "busy":w.setBusy(true);break;
            case "completing":w.setCompleting(true);break;
            default:throw new AssertionError(reason);
        }
        result(original,w,code,Activity.RESULT_OK,selected(FIRST));noImport("stale "+reason+" receipt rejected before importer");
        // Restore a valid current source for a new selection, not the old result.
        UserConfig.selectedAccount=0;w.currentAccount=0;w.last=true;w.removing=false;w.activity.finishing=false;w.activity.destroyed=false;((HostActivity)w.activity).allowed=true;((HostActivity)w.activity).throwsCheck=false;w.setMigration();w.setBusy(false);w.setCompleting(false);
        if(reason.equals("uidchange"))retry(new Wizard(),code);else retry(w,code);
    }
    static void hostReplacement(){
        setup();Wizard w=new Wizard();w.launch();Activity original=w.activity;int code=original.lastCode;hostDestroyed(original);w.activity=new HostActivity();
        require(!w.awaiting()&&w.needsRetry(),"old host destruction retires pending ticket and marks choose again even retained wizard");
        w.launch();int fresh=w.activity.lastCode;require(w.activity.launches==1&&fresh!=code,"retained wizard reselects new unique ticket on replacement host");
        result(w.activity,w,code,Activity.RESULT_OK,selected(FIRST));noImport("stale prior-host request ignored on replacement host");
        result(w.activity,w,fresh,Activity.RESULT_OK,selected(SECOND));admitted(w.activity,SECOND);
    }
    static void fragmentDestroyed(){
        setup();Wizard w=new Wizard();w.launch();int code=w.activity.lastCode;Activity host=w.activity;w.readingTouchActive=true;w.onFragmentDestroy();require(!w.readingTouchActive&&w.readingAbandons==1&&w.shortcutAbandons==1,"fragment destruction abandons pending reading restore and active touch alongside picker authorization");Wizard next=new Wizard();next.activity=host;next.launch();int fresh=host.lastCode;
        require(fresh!=code,"new wizard uses unique request code after fragment destruction");result(host,next,code,Activity.RESULT_OK,selected(FIRST));noImport("old destroyed wizard result ignored");
        result(host,next,fresh,Activity.RESULT_OK,selected(SECOND));admitted(host,SECOND);
    }
    static void cancelRetry(boolean nullData){
        setup();Wizard w=new Wizard();w.launch();int code=w.activity.lastCode;
        result(w.activity,w,code,nullData?Activity.RESULT_OK:Activity.RESULT_CANCELED,null);noImport("canceled/missing data");require(!w.awaiting(),"cancellation clears pending picker");equal(w.needsRetry(),nullData,"explicit live cancel differs from missing data on RESULT_OK");
        w.launch();int fresh=w.activity.lastCode;require(fresh!=code,"retry unique after cancel");result(w.activity,w,code,Activity.RESULT_OK,selected(FIRST));noImport("old success after cancel cannot own newer ticket");require(w.awaiting(),"old result doesn't clear newer pending picker");
        result(w.activity,w,fresh,Activity.RESULT_OK,selected(SECOND));admitted(w.activity,SECOND);
    }
    static void launchError(){
        setup();Wizard w=new Wizard();w.activity.failLaunch=true;w.launch();int failed=w.activity.lastCode;require(!w.awaiting(),"failed chooser launch releases pending ownership");require(Toast.shown==1,"launch failure feedback");
        w.activity.failLaunch=false;w.launch();int fresh=w.activity.lastCode;require(fresh!=failed,"launch failure burns prior reserved ticket");result(w.activity,w,failed,Activity.RESULT_OK,selected(FIRST));noImport("failed launch's late data never admitted");
        result(w.activity,w,fresh,Activity.RESULT_OK,selected(SECOND));admitted(w.activity,SECOND);
    }
    static void concurrentOwners(){
        setup();Wizard a=new Wizard(),b=new Wizard();b.activity=a.activity;a.launch();int ca=a.activity.lastCode;b.launch();int cb=b.activity.lastCode;require(ca!=cb,"two live wizard requests globally unique");
        result(a.activity,b,ca,Activity.RESULT_OK,selected(FIRST));admitted(a.activity,FIRST);require(!a.awaiting()&&b.awaiting(),"origin A admitted while unrelated top B retains own request");
        OnboardingPluginImport.imports=0;result(b.activity,a,cb,Activity.RESULT_OK,selected(SECOND));admitted(b.activity,SECOND);
    }
    static void uid0Valid(){setup();UserConfig.prelogin();Wizard w=new Wizard(false);w.launch();int code=w.activity.lastCode;require(w.activity.launches==1,"pre-login UID0 is a legitimate original device-only picker owner");result(w.activity,w,code,Activity.RESULT_OK,selected(FIRST));admitted(w.activity,FIRST);}
    static void separateSlots(){
        setup();Wizard w=new Wizard();w.currentAccount=1;w.launch();require(w.activity.launches==0,"settings wizard rejects selected/current slot mismatch at admission");noImport("mismatched wizard cannot choose");
        OnboardingPickerOrigin ticket=new OnboardingPickerOrigin(w);require(ticket.currentFragment()==null&&ticket.registerRequest()==-1,"registry independently rejects mismatched current and selected slot");
    }
    static void selectedRoundTrip(){
        setup();Wizard w=new Wizard();w.launch();int code=w.activity.lastCode;UserConfig.selectedAccount=1;UserConfig.selectedAccount=0;
        result(w.activity,w,code,Activity.RESULT_OK,selected(FIRST));admitted(w.activity,FIRST);
    }
    static void directUnrouted(){
        setup();Wizard w=new Wizard();w.launch();int code=w.activity.lastCode;
        w.onActivityResultFragment(code,Activity.RESULT_OK,selected(FIRST));noImport("direct top-only matching callback without central authorization cannot admit");require(w.awaiting(),"un-dispatched callback must not consume rightful ticket");
        result(w.activity,w,code,Activity.RESULT_OK,selected(SECOND));admitted(w.activity,SECOND);
    }
    static void unknownReserved(){
        setup();Wizard w=new Wizard();BaseFragment unrelated=new BaseFragment();
        for(int code:new int[]{27101,27356,27357,27999})result(w.activity,unrelated,code,Activity.RESULT_OK,selected(FIRST));
        result(null,unrelated,27357,Activity.RESULT_OK,selected(FIRST));
        require(unrelated.superResults==0,"legacy/new unknown reserved codes, even with no host, swallowed before generic routing");noImport("unknown reserved results");
        result(w.activity,unrelated,27100,Activity.RESULT_OK,selected(FIRST));result(w.activity,unrelated,28000,Activity.RESULT_OK,selected(FIRST));require(unrelated.superResults==2,"neighboring non-onboarding codes retain generic fallback");
    }
    static SharedPreferences prefs(){return ApplicationLoader.applicationContext.getSharedPreferences("materialless_plugin_migration",Context.MODE_PRIVATE);}
    static int following(int code){return code==27999?27357:code+1;}
    static void durableFailure(String mode){
        setup();SharedPreferences p=prefs();if(mode.equals("false"))p.failCommit=true;else if(mode.equals("throw"))p.throwCommit=true;else if(mode.equals("read"))p.failRead=true;else throw new AssertionError(mode);
        Wizard w=new Wizard();w.launch();require(w.activity.launches==0,"durable reservation failure never starts SAF");require(!w.awaiting(),"failed reservation does not retain pending ticket");equal(Toast.shown,1,"failed reservation provides localized feedback");
        p.failCommit=p.throwCommit=p.failRead=false;w.launch();int code=w.activity.lastCode;require(w.activity.launches==1&&code>=27357&&code<=27999,"retry allocates new-range ticket only");equal(p.values.get("next_picker_v2"),following(code),"cursor durably advanced before actual launch");equal(p.applies,0,"request allocator never uses asynchronous apply");
        result(w.activity,w,code,Activity.RESULT_OK,selected(SECOND));admitted(w.activity,SECOND);
    }
    static void durableRange(){
        setup();SharedPreferences p=prefs();p.values.put("next_picker",27101);p.values.put("next_picker_v2",27999);Wizard w=new Wizard();Set<Integer> codes=new HashSet<>();
        for(int i=0;i<643;i++){
            w.launch();int code=w.activity.lastCode;require(code>=27357&&code<=27999&&codes.add(code),"every emitted new-range request unique despite wrap/cancel: "+code);
            equal(p.values.get("next_picker_v2"),following(code),"each request advances durable cursor first");
            result(w.activity,w,code,Activity.RESULT_CANCELED,null);require(!w.awaiting(),"each canceled ticket releases pending ownership");
        }
        equal(codes.size(),643,"all new reserved codes used once");equal(w.activity.launches,643,"one launch per successfully reserved code");equal(p.commits,643,"one checked durable commit per launch");equal(p.applies,0,"no asynchronous request reservation");
        w.launch();equal(w.activity.launches,643,"exhausted process refuses reuse");require(!w.awaiting(),"exhaustion no pending owner");equal(Toast.shown,1,"exhaustion reported as retry/open failure");noImport("only canceled synthetic picks");
    }
    static void processRestart() throws Exception {
        setup();SharedPreferences p=prefs();p.values.put("next_picker",27101);Wizard old=new Wizard();old.launch();int first=old.activity.lastCode;
        require(first>=27357&&first<=27999,"never issue a legacy pre-upgrade request code");equal(p.values.get("next_picker_v2"),following(first),"v2 cursor persists before process loss");
        // Simulate process restart: ephemeral registry/issued counter gone; durable cursor retained.
        java.lang.reflect.Field issued=OnboardingPickerOrigin.class.getDeclaredField("issuedRequests");issued.setAccessible(true);issued.setInt(null,0);
        java.lang.reflect.Field registry=OnboardingPickerOrigin.class.getDeclaredField("pendingRequests");registry.setAccessible(true);((Map<?,?>)registry.get(null)).clear();
        java.lang.reflect.Field next=OnboardingPickerOrigin.class.getDeclaredField("nextRequestCode");next.setAccessible(true);next.setInt(null,27357);
        Wizard fresh=new Wizard();fresh.launch();int code=fresh.activity.lastCode;equal(code,following(first),"fresh process consumes persisted next cursor, not first old request");
        result(fresh.activity,fresh,first,Activity.RESULT_OK,selected(FIRST));result(fresh.activity,fresh,27101,Activity.RESULT_OK,selected(FIRST));noImport("predeath and pre-upgrade data cannot bind to new process picker");require(fresh.awaiting(),"obsolete result cannot consume current owner");
        result(fresh.activity,fresh,code,Activity.RESULT_OK,selected(SECOND));admitted(fresh.activity,SECOND);
    }
    static void doubleLaunch(){
        setup();Wizard w=new Wizard();w.launch();int code=w.activity.lastCode;w.launch();require(w.activity.launches==1&&w.activity.lastCode==code,"live outstanding picker blocks immediate double launch");
        result(w.activity,w,code,Activity.RESULT_OK,selected(FIRST));admitted(w.activity,FIRST);
    }
    static void prelaunchInvalid(String kind){
        setup();Wizard w=new Wizard();if(kind.equals("hidden"))w.last=false;else if(kind.equals("finished"))w.isFinished=true;else if(kind.equals("removing"))w.removing=true;
        else if(kind.equals("finishing"))w.activity.finishing=true;else if(kind.equals("destroyed"))w.activity.destroyed=true;else if(kind.equals("no-layout"))w.layout=false;
        else if(kind.equals("non-host"))w.activity=new Activity();else if(kind.equals("host-denied"))((HostActivity)w.activity).allowed=false;
        else if(kind.equals("unknown-slot"))w.currentAccount=-1;else throw new AssertionError(kind);
        w.launch();require(w.activity.launches==0,"invalid original wizard cannot open picker: "+kind);require(!w.awaiting(),"invalid source never owns pending picker");noImport("invalid source launch");
    }
    static void staleResumeRetry(String reason){
        setup();Wizard w=new Wizard();w.launch();Activity original=w.activity;int code=original.lastCode;w.paused=true;
        if(reason.equals("relog"))UserConfig.relogin(0,101);else if(reason.equals("replacement"))w.activity=new HostActivity();else throw new AssertionError(reason);
        w.onResume();require(!w.awaiting()&&w.needsRetry(),"return to wizard after lost ownership retires obsolete picker");
        Wizard target=w;if(reason.equals("relog")){int launches=w.activity.launches;w.launch();equal(w.activity.launches,launches,"settings wizard remains tied to original session");target=new Wizard();}
        target.launch();int fresh=target.activity.lastCode;require(fresh!=code,"safe resume retry reserves distinct request");result(original,w,code,Activity.RESULT_OK,selected(FIRST));noImport("obsolete pre-resume result never imported");
        result(target.activity,target,fresh,Activity.RESULT_OK,selected(SECOND));admitted(target.activity,SECOND);
    }
    static void resumeLateOrReselect(boolean reselect){
        setup();Wizard w=new Wizard();w.launch();int old=w.activity.lastCode;w.paused=true;w.onResume();
        require(w.awaiting()&&!w.needsRetry(),"same live origin remains eligible for late result after resume");
        if(reselect){w.launch();int fresh=w.activity.lastCode;require(fresh!=old,"explicit reselection after resume retires old owner and uses new ticket");result(w.activity,w,old,Activity.RESULT_OK,selected(FIRST));noImport("late obsolete result after reselection");require(w.awaiting(),"old result cannot consume replacement ticket");result(w.activity,w,fresh,Activity.RESULT_OK,selected(SECOND));admitted(w.activity,SECOND);}
        else{result(w.activity,w,old,Activity.RESULT_OK,selected(FIRST));admitted(w.activity,FIRST);}
    }
    static void leavePageAfterResume(){
        setup();Wizard w=new Wizard();w.launch();int code=w.activity.lastCode;w.paused=true;w.onResume();w.goBackFromMigration();
        require(!w.awaiting()&&!w.needsRetry(),"explicit page navigation retires awaiting selection without fake retry state");
        result(w.activity,w,code,Activity.RESULT_OK,selected(FIRST));noImport("retired result after leaving migration page never imports");w.setMigration();retry(w,code);
    }
    static void emptySuccess(){
        setup();Wizard w=new Wizard();w.launch();int code=w.activity.lastCode;result(w.activity,w,code,Activity.RESULT_OK,new Intent("empty-result"));
        noImport("missing selected documents on success cannot admit import job");equal(OnboardingPluginImport.calls,1,"actual admission boundary gets nonnull Intent and finds no selected URI");require(!w.awaiting()&&w.needsRetry(),"empty successful result asks user to choose again");retry(w,code);
    }
    static void firstRunActivated(){
        setup();Wizard w=new Wizard(false);w.launch();require(w.activity.launches==0,"first-run wizard with existing activated account cannot choose plugins under stale onboarding session");noImport("activated stale first-run wizard");
    }
    static void corruptCursor(){
        setup();SharedPreferences p=prefs();p.values.put("next_picker_v2",27101);Wizard w=new Wizard();w.launch();require(w.activity.launches==0&&!w.awaiting(),"corrupt v2 cursor outside issued range fails closed, not resets to potentially stale code");equal(Toast.shown,1,"invalid durable cursor reports unavailable");equal(p.values.get("next_picker_v2"),27101,"invalid cursor not silently overwritten");
    }
    static void hostPriority(){
        setup();Wizard w=new Wizard();w.launch();int code=w.activity.lastCode;((HostActivity)w.activity).active=new BaseFragment();require(w.last,"wizard may remain locally top while another host stack covers it");
        result(w.activity,w,code,Activity.RESULT_OK,selected(FIRST));noImport("host-wide top owner check denies covered wizard even locally last");require(w.needsRetry()&&!w.awaiting(),"covered host result marks choose again");
        ((HostActivity)w.activity).active=w;retry(w,code);
    }
    static void multiSelect(){
        setup();Wizard w=new Wizard();w.launch();int code=w.activity.lastCode;Intent result=new Intent("multi-result");result.clip=new ClipData();result.clip.items.add(new ClipData.Item(FIRST));result.clip.items.add(new ClipData.Item(SECOND));
        result(w.activity,w,code,Activity.RESULT_OK,result);equal(OnboardingPluginImport.imports,1,"multi-document choice admitted once");require(OnboardingPluginImport.lastData==result,"exact original multi-selection Intent reaches importer without reconstruction");
    }
    static void admissionFailure(){
        setup();Wizard w=new Wizard();w.launch();int code=w.activity.lastCode;OnboardingPluginImport.throwAdmission=true;
        result(w.activity,w,code,Activity.RESULT_OK,selected(FIRST));noImport("admission exception before any job must not invent file result");require(w.needsRetry()&&!w.awaiting()&&w.failedCount()==0,"exception marks retry, not fake failed plugin count");
        OnboardingPluginImport.throwAdmission=false;retry(w,code);
    }
    static void syncRace(String reason){
        setup();Wizard w=new Wizard();w.launch();int code=w.activity.lastCode;Activity original=w.activity;
        if(reason.equals("relog"))w.syncHook=()->UserConfig.relogin(0,101);
        else if(reason.equals("replacement"))w.syncHook=()->w.activity=new HostActivity();
        else if(reason.equals("busy"))w.syncHook=()->w.setBusy(true);
        else throw new AssertionError(reason);
        result(original,w,code,Activity.RESULT_OK,selected(FIRST));noImport("ownership changed during sync after callback captured initial valid source: "+reason);require(w.needsRetry()&&!w.awaiting(),"post-sync recheck rejects and marks retry");w.setBusy(false);
        retry(reason.equals("relog")?new Wizard():w,code);
    }
    static void historyStatus(boolean abandoned){
        setup();Wizard w=new Wizard();w.seedCanceledReceipt();w.launch();int code=w.activity.lastCode;require(w.status().startsWith(w.getString(R.string.OBWaitingForFileSelection)),"active picker status takes priority over historical canceled result");
        require(w.status().contains(w.formatString(R.string.OBKnownImportReceipt,2,1,0)),"known historical import counts remain visible while picker pending");
        w.paused=true;w.onResume();require(w.status().startsWith(w.getString(R.string.OBWaitingForFileSelection)),"late-result waiting status survives onResume");
        if(abandoned){hostDestroyed(w.activity);require(w.status().contains(w.getString(R.string.OBPickerSelectionInterrupted)),"lost chooser state appends choose-again status");require(w.status().startsWith(w.getString(R.string.OBRemainingTransferStoppedAddedPlugins)),"historical terminal receipt retained before choose-again status");}
        else{result(w.activity,w,code,Activity.RESULT_CANCELED,null);require(!w.status().contains(w.getString(R.string.OBPickerSelectionInterrupted)),"ordinary current chooser cancel has no choose-again warning");}
        require(w.status().contains(w.formatString(R.string.OBKnownImportReceipt,2,1,0)),"confirmed historical counts not lost or fabricated");equal(w.failedCount(),0,"picker lifecycle never fabricates failed plugin count");noImport("historical receipt retained without new plugin admission");
    }
    static void retryStatusEmpty(){
        setup();Wizard w=new Wizard();w.launch();int code=w.activity.lastCode;result(w.activity,w,code,Activity.RESULT_OK,new Intent("empty-result"));
        equal(w.status(),w.getString(R.string.OBPickerSelectionInterrupted),"empty/lost selection with no actual import receipt shows only choose-again status");equal(w.failedCount(),0,"no invented failed file");noImport("empty selection no job");
    }
    static void launchChromeRace(String reason){
        setup();Wizard w=new Wizard();Activity original=w.activity;
        if(reason.equals("relog"))w.chromeHook=()->UserConfig.relogin(0,101);
        else if(reason.equals("replacement"))w.chromeHook=()->w.activity=new HostActivity();
        else if(reason.equals("throw"))w.chromeHook=()->{throw new IllegalStateException("synthetic UI refresh failure");};
        else throw new AssertionError(reason);
        w.launch();require(original.launches==0,"owner changed or UI failed after reservation before start must not open chooser");require(!w.awaiting()&&w.needsRetry(),"post-reservation failure retires ownership and reports retry");equal(Toast.shown,1,"sanitized unavailable picker feedback");
        int burned=prefs().values.get("next_picker_v2")==27357?27999:prefs().values.get("next_picker_v2")-1;require(burned>=27357&&burned<=27999,"durably reserved ticket burned even when chooser not opened");
        Wizard target=reason.equals("relog")?new Wizard():w;target.launch();int fresh=target.activity.lastCode;require(fresh!=burned,"retry after prelaunch race never reuses reservation");result(original,target,burned,Activity.RESULT_OK,selected(FIRST));noImport("late obsolete burned-ticket result ignored");
        result(target.activity,target,fresh,Activity.RESULT_OK,selected(SECOND));admitted(target.activity,SECOND);
    }
    public static void main(String[] args)throws Exception{String s=args[0];switch(s){
        case "valid-before-resume":validBeforeResume();break;case "same-uid":sameUidStale(false);break;case "uid0-relog":sameUidStale(true);break;
        case "wrong-host":wrongHost();break;case "hidden-owner":hiddenOwner();break;case "host-replacement":hostReplacement();break;case "fragment-destroy":fragmentDestroyed();break;
        case "history-cancel":historyStatus(false);break;case "history-abandoned":historyStatus(true);break;case "retry-status-empty":retryStatusEmpty();break;
        case "chrome-race-relog":launchChromeRace("relog");break;case "chrome-race-replacement":launchChromeRace("replacement");break;case "chrome-race-throw":launchChromeRace("throw");break;
        case "resume-late":resumeLateOrReselect(false);break;case "resume-reselect":resumeLateOrReselect(true);break;case "leave-page":leavePageAfterResume();break;case "empty-success":emptySuccess();break;case "first-run-activated":firstRunActivated();break;
        case "double-launch":doubleLaunch();break;case "resume-relog":staleResumeRetry("relog");break;case "resume-replacement":staleResumeRetry("replacement");break;
        case "uid0-valid":uid0Valid();break;case "separate-slots":separateSlots();break;case "selected-round-trip":selectedRoundTrip();break;
        case "direct-unrouted":directUnrouted();break;case "unknown-reserved":unknownReserved();break;case "durable-false":durableFailure("false");break;case "durable-throw":durableFailure("throw");break;case "durable-read":durableFailure("read");break;case "durable-range":durableRange();break;case "process-restart":processRestart();break;case "corrupt-cursor":corruptCursor();break;case "host-priority":hostPriority();break;case "multi-select":multiSelect();break;case "admission-failure":admissionFailure();break;
        case "cancel-retry":cancelRetry(false);break;case "null-data":cancelRetry(true);break;case "launch-error":launchError();break;case "concurrent-owners":concurrentOwners();break;
        default:if(s.startsWith("sync-race-"))syncRace(s.substring(10));else if(s.startsWith("prelaunch-"))prelaunchInvalid(s.substring(10));else if(s.startsWith("stale-"))staleState(s.substring(6));else throw new AssertionError(s);
    }}
}
class Wizard extends BaseFragment {
    //PRODUCTION_FIELDS
    Wizard(){this(true);}Wizard(boolean fromSettings){this.fromSettings=fromSettings;onFragmentCreate();page=MIGRATE;}
    final Runnable importPoll=()->{};boolean readingTouchActive;int readingAbandons,shortcutAbandons;void abandonReadingPosition(){readingAbandons++;}void abandonShortcutReveal(){shortcutAbandons++;}int renders,chrome,refreshes;Runnable syncHook,chromeHook;boolean importStopping,appearanceCommitAttempted,directMigration;int reviewEditPage=-1,reviewOrigin=MIGRATE;
    // Picker-only scenarios do not build appearance views; represent the
    // real callback cleanup API without creating an Android preview.
    OnboardingPersonalization personalization;
    static class OnboardingPersonalization {
        void setOnDraftChanged(Runnable callback){}
        void setReadingInteractionCallback(Runnable callback){}
        void setPreviewReturnCallback(java.util.function.Consumer<?> callback){}
    }
    boolean awaiting(){return pickerAwaiting;}boolean needsRetry(){return pickerNeedsRetry;}int failedCount(){return failed;}
    void launch(){pickPlugins();}void setMigration(){page=MIGRATE;}void setBusy(boolean b){importBusy=b;}void setCompleting(boolean b){completing=b;}
    void leaveMigration(){page=WELCOME;}void goBackFromMigration(){previousPage();}
    void syncImport(){if(syncHook!=null){Runnable hook=syncHook;syncHook=null;hook.run();}}void renderPage(boolean animated){renders++;}void updateChrome(){chrome++;if(chromeHook!=null){Runnable hook=chromeHook;chromeHook=null;hook.run();}}void refreshImport(){refreshes++;}void queueAdaptiveLayout(){}void cancelAdaptiveLayout(){}void cancelPageMotion(){}
    String getString(int resource){return "str-"+resource;}
    String formatString(int resource,Object... params){return "fmt-"+resource+":"+Arrays.toString(params);}
    String status(){return migrationStatus();}
    void seedCanceledReceipt(){imported=2;skipped=1;seenImported=2;seenSkipped=1;importCanceled=true;importPhase=OnboardingImportSession.State.CANCELED;importId="synthetic-prior";}
    //PRODUCTION_WIZARD
}
class OnboardingPluginImport {
    static int imports,calls;static boolean throwAdmission;static Activity lastActivity;static Intent lastData;
    static OnboardingImportSession.Snapshot importResult(Activity activity,Intent data){
        calls++;
        boolean hasSelection=data!=null&&data.getData()!=null;
        if(data!=null&&data.getClipData()!=null)for(int i=0;i<data.getClipData().getItemCount();i++)hasSelection|=data.getClipData().getItemAt(i).getUri()!=null;
        if(!hasSelection)return null; // actual importResult rejects an empty selection before admitting a job.
        if(throwAdmission)throw new IllegalStateException("synthetic chooser admission failure");
        imports++;lastActivity=activity;lastData=data;return new OnboardingImportSession.Snapshot("synthetic-session-"+imports);
    }
    //PRODUCTION_ALLOCATOR
}
class OnboardingImportSession{enum State{WAITING_INSTALLER,STOPPING,FINALIZING,INSTALLING,ENGINE_UNAVAILABLE,CANCELED,INTERRUPTED}static class Snapshot{final String id;Snapshot(String id){this.id=id;}}}
class BaseFragment {
    Activity activity=new HostActivity();boolean isFinished,paused,removing,last=true;int currentAccount=UserConfig.selectedAccount,superResults;boolean layout=true;
    Activity getParentActivity(){return activity;}Object getParentLayout(){return layout?this:null;}boolean isLastFragment(){return last;}boolean isRemovingFromStack(){return removing;}
    int getCurrentAccount(){return currentAccount;}boolean isPaused(){return paused;}
    void startActivityForResult(Intent intent,int code){if(layout&&activity!=null)activity.startActivityForResult(intent,code);}
    public void onActivityResultFragment(int code,int status,Intent data){superResults++;}
    public boolean onFragmentCreate(){return true;} public void onResume(){paused=false;}public void onFragmentDestroy(){isFinished=true;}
}
class Context {static final int MODE_PRIVATE=0;final Map<String,SharedPreferences> prefs=new HashMap<>();Context getApplicationContext(){return ApplicationLoader.applicationContext;}SharedPreferences getSharedPreferences(String name,int mode){return prefs.computeIfAbsent(name,unused->new SharedPreferences());}}
class Activity extends Context {static final int RESULT_OK=-1,RESULT_CANCELED=0;boolean finishing,destroyed,failLaunch;int launches,lastCode;Intent lastIntent;boolean isFinishing(){return finishing;}boolean isDestroyed(){return destroyed;}
    void startActivityForResult(Intent intent,int code){
        if(code>=27357&&code<=27999){SharedPreferences p=ApplicationLoader.applicationContext.getSharedPreferences("materialless_plugin_migration",Context.MODE_PRIVATE);if(!Objects.equals(p.values.get("next_picker_v2"),code==27999?27357:code+1)||p.commits==0)throw new AssertionError("durable cursor must advance before starting chooser");}
        launches++;lastCode=code;lastIntent=intent;if(failLaunch)throw new IllegalStateException("synthetic chooser launch error");}}
class HostActivity extends Activity implements OnboardingPickerOrigin.Host {boolean allowed=true,throwsCheck;BaseFragment active;
    public boolean allowsOnboardingPickerResult(BaseFragment owner){if(throwsCheck)throw new IllegalStateException("synthetic host priority check");return allowed&&(active==null||active==owner);}}
class ApplicationLoader {static final Context applicationContext=new Context();}
class OnboardingState{static void prepareLogin(int account){}}
class SharedPreferences {Map<String,Integer> values=new HashMap<>();boolean failCommit,throwCommit,failRead;int commits,applies;
    int getInt(String key,int fallback){if(failRead)throw new IllegalStateException("synthetic prefs read error");return values.getOrDefault(key,fallback);}Editor edit(){return new Editor(this);}
    static final class Editor{final SharedPreferences owner;final Map<String,Integer> pending=new HashMap<>();Editor(SharedPreferences owner){this.owner=owner;}Editor putInt(String k,int v){pending.put(k,v);return this;}
        void apply(){owner.applies++;owner.values.putAll(pending);}boolean commit(){owner.commits++;if(owner.throwCommit)throw new IllegalStateException("synthetic prefs commit error");if(owner.failCommit)return false;owner.values.putAll(pending);return true;}}
}
class UserConfig {static int selectedAccount;static final int MAX_ACCOUNT_COUNT=2;static final UserConfig[] INSTANCES={new UserConfig(),new UserConfig()};static final class AccountSession{final long userId;AccountSession(long uid){userId=uid;}}AccountSession session;
    static void reset(){selectedAccount=0;relogin(0,101);relogin(1,202);}static void prelogin(){selectedAccount=0;relogin(0,0);relogin(1,0);}static int getActivatedAccountsCount(){int count=0;for(UserConfig cfg:INSTANCES)if(cfg.session!=null&&cfg.session.userId>0)count++;return count;}static void relogin(int account,long uid){INSTANCES[account].session=new AccountSession(uid);}static UserConfig getInstance(int a){return INSTANCES[a];}
    AccountSession getAccountSession(){return session;}long getClientUserId(){return session.userId;}boolean matchesAccountSession(AccountSession token){return token!=null&&token==session&&token.userId>0;}}
class MediaDataController {static long[] generations={0,0};final int account;MediaDataController(int account){this.account=account;}static MediaDataController getInstance(int a){return new MediaDataController(a);}long getFaveStickerImportGeneration(){return generations[account];}}
class Uri {final String id;Uri(String id){this.id=id;}}
class ClipData {static class Item{final Uri uri;Item(Uri uri){this.uri=uri;}Uri getUri(){return uri;}}final List<Item> items=new ArrayList<>();int getItemCount(){return items.size();}Item getItemAt(int i){return items.get(i);}}
class Intent {static final String ACTION_OPEN_DOCUMENT="open-document",CATEGORY_OPENABLE="openable",EXTRA_ALLOW_MULTIPLE="allow-multiple";static final int FLAG_GRANT_READ_URI_PERMISSION=1;String action,type,category;boolean multiple,readGrant;Uri data;ClipData clip;
    Intent(String action){this.action=action;}Intent(Uri data){this.data=data;}void setType(String type){this.type=type;}void addCategory(String category){this.category=category;}Intent putExtra(String key,boolean value){if(EXTRA_ALLOW_MULTIPLE.equals(key))multiple=value;return this;}Intent addFlags(int flags){readGrant=(flags&FLAG_GRANT_READ_URI_PERMISSION)!=0;return this;}Uri getData(){return data;}ClipData getClipData(){return clip;}}
class Toast {static final int LENGTH_SHORT=1,LENGTH_LONG=2;static int shown;static Toast makeText(Activity activity,String text,int length){return new Toast();}void show(){shown++;}}
class FileLog{static void e(Throwable error){}static void e(String error){}}
class AndroidUtilities{static void cancelRunOnUIThread(Runnable task){}static void runOnUIThread(Runnable task){task.run();}static void runOnUIThread(Runnable task,long delay){}}
class R {static class string { //RESOURCES
}}
//PRODUCTION_REGISTRY
