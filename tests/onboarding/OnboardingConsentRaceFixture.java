import java.util.*;

/** Actual onboarding navigation/leave/cloud dialog methods and real import session.
 * Synthetic dialogs, host/account/draft state and exact-ID importer boundary only.
 * Neither actual plugin installation nor user files, settings or network are used. */
public class OnboardingConsentRaceFixture {
    static final int WELCOME=0,APPEARANCE=1,MIGRATE=2,READY=3;
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    static void equal(Object actual,Object expected,String label){if(!Objects.equals(actual,expected))throw new AssertionError(label+": actual="+actual+" expected="+expected);}
    static void reset(boolean firstRun){UserConfig.reset(firstRun);OnboardingPluginImport.reset();AndroidUtilities.clear();Toast.messages.clear();LaunchActivity.cloudOpens=0;}
    static OnboardingImportSession active(String id){OnboardingImportSession job=new OnboardingImportSession(id);job.staged(0,2);OnboardingPluginImport.current=job;return job;}
    static OnboardingImportSession completed(String id){OnboardingImportSession job=new OnboardingImportSession(id);job.staged(0,1);int ticket=job.claimNext();require(job.record(ticket,true,false)&&job.finish(),"fixture completes one admitted batch");OnboardingPluginImport.current=job;return job;}
    static OnboardingImportSession waiting(String id){OnboardingImportSession job=active(id);int ticket=job.claimNext();require(job.waitForInstaller(ticket),"fixture handoff holds actual installer receipt");return job;}
    static Wizard wizard(String route,boolean firstRun){reset(firstRun);Wizard w=new Wizard(!firstRun);w.setPage(route.equals("next")?MIGRATE:route.equals("ready")?READY:WELCOME);return w;}
    static AlertDialog open(Wizard w,String route){switch(route){case "next":case "ready":w.next();break;case "exit":w.exit(false);break;case "exit-classic":w.exit(true);break;case "cloud":w.cloud();break;default:throw new AssertionError(route);}require(w.dialog()!=null&&w.dialog().showing,"confirmation actually shown for "+route);return w.dialog();}
    static void click(AlertDialog dialog){dialog.clickPositive();AndroidUtilities.drainImmediate();}
    static void noTransition(Wizard w,String route,String label){equal(w.completions,0,label+": completion not admitted");equal(LaunchActivity.cloudOpens,0,label+": cloud handoff not admitted");equal(w.page(),route.equals("next")?MIGRATE:route.equals("ready")?READY:WELCOME,label+": wizard remains original page");}
    static void transitioned(Wizard w,String route,boolean firstRun){
        if(route.equals("next")){equal(w.page(),READY,"accepted migration Continue opens review");equal(w.completions,0,"migration review not completed directly");}
        else if(route.equals("cloud")&&!firstRun)equal(LaunchActivity.cloudOpens,1,"accepted settings cloud opens original handoff once");
        else{equal(w.completions,1,"accepted confirmation completes once");if(route.equals("cloud"))require(w.lastCloud,"first-run cloud handoff preserved");if(route.equals("exit-classic"))require(w.lastClassic,"classic exit destination preserved");}
    }
    static void replacedBatch(String route,boolean polled,boolean firstRun){
        Wizard w=wizard(route,firstRun);OnboardingImportSession old=active("old-A");AlertDialog consent=open(w,route);
        completed("old-A");OnboardingImportSession newer=active("new-B");if(polled)w.poll();
        click(consent);require(OnboardingPluginImport.stopIds.isEmpty(),"old consent must never stop replacement batch; checked stop IDs="+OnboardingPluginImport.stopIds);
        equal(newer.snapshot().state,OnboardingImportSession.State.INSTALLING,"replacement batch remains independently active");noTransition(w,route,"stale consent");
    }
    static void sameBatch(String route,boolean firstRun){
        Wizard w=wizard(route,firstRun);OnboardingImportSession job=active("old-A");AlertDialog consent=open(w,route);click(consent);
        equal(OnboardingPluginImport.stopIds,List.of("old-A"),"same active originally disclosed batch receives exact stop once");
        equal(job.snapshot().state,OnboardingImportSession.State.STOPPING,"accepted old operation stops remaining candidates");transitioned(w,route,firstRun);
        consent.replayPositive();AndroidUtilities.drainImmediate();equal(OnboardingPluginImport.stopIds,List.of("old-A"),"duplicate positive cannot issue a second stop");
        if(route.equals("cloud")&&!firstRun)equal(LaunchActivity.cloudOpens,1,"duplicate cloud positive cannot open twice");else if(!route.equals("next"))equal(w.completions,1,"duplicate positive cannot complete twice");
    }
    static void oldCompleted(String route,boolean firstRun){
        Wizard w=wizard(route,firstRun);active("old-A");AlertDialog consent=open(w,route);completed("old-A");w.poll();click(consent);
        require(OnboardingPluginImport.stopIds.isEmpty(),"completed originally authorized batch requires no stop call");transitioned(w,route,firstRun);
    }
    static void newWhenNone(String route,boolean firstRun){
        Wizard w=wizard(route,firstRun);w.setDraft(true);AlertDialog consent=open(w,route);OnboardingImportSession newer=active("new-B");w.poll();click(consent);
        require(OnboardingPluginImport.stopIds.isEmpty(),"no import disclosed when confirmation displayed; newly active one not authorized");equal(newer.snapshot().state,OnboardingImportSession.State.INSTALLING,"new undisclosed batch continues");noTransition(w,route,"new import after no import dialog");
    }
    static void postStopRace(String route,boolean firstRun){
        Wizard w=wizard(route,firstRun);OnboardingImportSession old=active("old-A");AlertDialog consent=open(w,route);
        OnboardingPluginImport.afterStop=()->{require(old.finish(),"stopped old job finishes before new one begins");active("new-B");};click(consent);
        equal(OnboardingPluginImport.stopIds,List.of("old-A"),"authorized stop only old batch even if newer starts synchronously after stop");equal(OnboardingPluginImport.current.snapshot().id,"new-B","new batch now current");
        equal(OnboardingPluginImport.current.snapshot().state,OnboardingImportSession.State.INSTALLING,"post-stop new batch remains active");noTransition(w,route,"post-stop import race");
    }
    static void cloudPostedRace(){
        Wizard w=wizard("cloud",false);active("old-A");AlertDialog consent=open(w,"cloud");consent.clickPositive();
        // Positive callbacks post ownership checks after real modal dismissal. A
        // replacement transfer can appear before that queued action executes.
        completed("old-A");active("new-B");AndroidUtilities.drainImmediate();
        require(OnboardingPluginImport.stopIds.isEmpty(),"replacement before posted confirmation must not stop any batch");noTransition(w,"cloud","new active batch before posted cloud handoff");
    }
    static void waitingDeparture(String route,boolean firstRun){
        Wizard w=wizard(route,firstRun);OnboardingImportSession job=waiting("waiting-A");
        if(route.equals("next")||route.equals("ready")){w.next();AndroidUtilities.drainImmediate();}
        else click(open(w,route));
        require(OnboardingPluginImport.stopIds.isEmpty(),"WAITING_INSTALLER already stopping, departure cannot call stop again");equal(job.snapshot().state,OnboardingImportSession.State.WAITING_INSTALLER,"waiting admitted installer remains pending, no fake finish");
        require(job.claimNext()==-1,"no new candidate while waiting");transitioned(w,route,firstRun);require(job.record(0,true,false)&&job.finish(),"actual pending installer result still accepted later");equal(job.snapshot().imported,1,"known late result preserved");
    }
    static void staleState(String route,String reason){
        Wizard w=wizard(route,false);active("old-A");if(reason.equals("draft-cleared"))w.setDraft(true);AlertDialog consent=open(w,route);
        switch(reason){case "host":w.activity=new LaunchActivity();break;case "page":w.setPage(APPEARANCE);break;case "relog":UserConfig.relogin(0,101);break;case "selected":UserConfig.selectedAccount=1;break;
            case "hidden":w.last=false;break;case "removing":w.removing=true;break;case "paused":w.isPaused=true;break;case "destroyed":w.activity.destroyed=true;break;case "finishing":w.activity.finishing=true;break;
            case "picker":w.setPicker(true,true);break;case "draft":w.setDraft(true);break;case "draft-cleared":w.setDraft(false);break;case "view":w.fragmentView=new View();break;case "layout":w.nav=new INavigationLayout(w);break;case "replaced-dialog":w.showDialog(new AlertDialog.Builder(w.activity,null).setTitle("replacement").create());break;
            case "cancel":consent.clickNegative();break;default:throw new AssertionError(reason);}
        consent.replayPositive();AndroidUtilities.drainImmediate();require(OnboardingPluginImport.stopIds.isEmpty(),"stale "+reason+" confirmation cannot stop old batch");equal(w.completions,0,"stale "+reason+" no completion");equal(LaunchActivity.cloudOpens,0,"stale "+reason+" no cloud handoff");
    }
    static void activeBecomesWaiting(String route,boolean firstRun){
        Wizard w=wizard(route,firstRun);OnboardingImportSession job=active("old-A");int ticket=job.claimNext();AlertDialog consent=open(w,route);
        require(job.waitForInstaller(ticket),"old admitted installer enters WAITING after dialog shown");w.poll();click(consent);
        require(OnboardingPluginImport.stopIds.isEmpty(),"same old batch already WAITING needs no second stop");equal(job.snapshot().state,OnboardingImportSession.State.WAITING_INSTALLER,"continue preserves admitted pending installer");transitioned(w,route,firstRun);
        require(job.record(ticket,true,false)&&job.finish(),"pending actual callback remains acceptable after confirmed transition");equal(job.snapshot().imported,1,"known receipt preserved");
    }
    static void postedOwnerRace(String route,String reason){
        Wizard w=wizard(route,false);active("old-A");AlertDialog consent=open(w,route);consent.clickPositive();
        if(reason.equals("host"))w.activity=new LaunchActivity();else if(reason.equals("relog"))UserConfig.relogin(0,101);else if(reason.equals("view"))w.fragmentView=new View();else if(reason.equals("page"))w.setPage(APPEARANCE);
        else if(reason.equals("picker"))w.setPicker(true,true);else if(reason.equals("draft"))w.setDraft(true);else if(reason.equals("covered"))w.last=false;else throw new AssertionError(reason);
        AndroidUtilities.drainImmediate();require(OnboardingPluginImport.stopIds.isEmpty(),"ownership changed after button click but before queued acceptance: "+reason);equal(w.completions,0,"posted stale owner cannot complete");equal(LaunchActivity.cloudOpens,0,"posted stale owner cannot open cloud");
    }
    static void replacementAfterLatest(String route,boolean noPrior){
        Wizard w=wizard(route,false);if(noPrior)w.setDraft(true);else active("old-A");AlertDialog consent=open(w,route);consent.clickPositive();
        OnboardingPluginImport.afterLatest=()->{if(!noPrior)completed("old-A");active("new-B");};AndroidUtilities.drainImmediate();
        require(OnboardingPluginImport.stopIds.stream().noneMatch(id->id.equals("new-B")),"exact stop id survives replacement after a latest snapshot");
        noTransition(w,route,"replacement after latest read before stop/final validation");equal(OnboardingPluginImport.current.snapshot().state,OnboardingImportSession.State.INSTALLING,"replacement session remains active");
    }
    static void directNoDialog(boolean race){
        Wizard w=wizard("exit",false);
        if(race)OnboardingPluginImport.afterLatest=()->active("new-B");
        w.exit(false);AndroidUtilities.drainImmediate();require(w.dialog()==null,"no-draft/no-transfer departure has no confirmation");
        require(OnboardingPluginImport.stopIds.isEmpty(),"no unshown stop consent");
        if(race)noTransition(w,"exit","new batch at final direct departure sync");else transitioned(w,"exit",false);
    }
    static void duplicatePosted(){
        Wizard w=wizard("next",false);active("old-A");AlertDialog consent=open(w,"next");
        consent.replayPositive();consent.replayPositive();require(AndroidUtilities.immediate.size()==1,"only one accepted positive can enqueue action");
        require(OnboardingPluginImport.stopIds.isEmpty(),"actual consent waits for modal dismissal");consent.dismiss();AndroidUtilities.drainImmediate();
        equal(OnboardingPluginImport.stopIds,List.of("old-A"),"queued positive exact once");transitioned(w,"next",false);
    }
    static void cloudHost(String reason){
        boolean first=!reason.equals("unsupported-cloud-host");
        Wizard w=wizard("cloud",first);active("old-A");
        if(reason.equals("unsupported-cloud-host")){w.activity=new Activity();w.cloud();}
        else if(reason.equals("cloud-host-denied")){((LaunchActivity)w.activity).allowed=false;w.cloud();}
        else {AlertDialog d=open(w,"cloud");d.clickPositive();((LaunchActivity)w.activity).allowed=false;AndroidUtilities.drainImmediate();}
        require(OnboardingPluginImport.stopIds.isEmpty(),"unsupported/denied cloud host cannot stop import");
        noTransition(w,"cloud","unsupported/denied cloud host");
    }
    static void settingsCloudDenied(String reason,String when){
        boolean afterClick=!when.equals("before");
        Wizard w=wizard("cloud",false);active("old-A");LaunchActivity host=(LaunchActivity)w.activity;
        AlertDialog consent=afterClick?open(w,"cloud"):null;
        if(afterClick)consent.clickPositive();
        Runnable deny=()->{switch(reason){
            case "hidden-account":host.hiddenAccount=true;break;
            case "sheet":host.sheetBlocked=true;break;
            case "unresumed":host.resumed=false;break;
            case "host-denied":host.cloudDenied=true;break;
            default:throw new AssertionError(reason);
        }};
        if(when.equals("latest"))OnboardingPluginImport.afterLatest=deny;else deny.run();
        if(!afterClick){w.cloud();require(w.dialog()==null,"unopenable settings cloud route never shows a stop warning: "+reason);}
        AndroidUtilities.drainImmediate();
        require(OnboardingPluginImport.stopIds.isEmpty(),"unopenable settings cloud route never stops transfer: "+reason);
        noTransition(w,"cloud","settings cloud preflight denied");
    }
    static void firstCloudEmpty(){
        Wizard w=wizard("cloud",true);LaunchActivity host=(LaunchActivity)w.activity;
        // A first-run cloud login does not require the settings-only preflight.
        require(!host.canOpenCloudSettingsFromSetup(w),"settings-only preflight cannot authorize a first-run wizard");
        click(open(w,"cloud"));transitioned(w,"cloud",true);
        require(OnboardingPluginImport.stopIds.isEmpty(),"no actual transfer to stop on ordinary first-run route");
    }
    static void finalSyncRace(String route){
        Wizard w=wizard(route,false);OnboardingImportSession old=active("old-A");AlertDialog d=open(w,route);d.clickPositive();
        // One latest read in accept; one in post-stop refresh; then a
        // new operation is admitted before the transition's own final read.
        OnboardingPluginImport.afterStop=()->OnboardingPluginImport.afterLatest=()->{require(old.finish(),"stopped transfer can finish");active("new-B");};
        AndroidUtilities.drainImmediate();
        equal(OnboardingPluginImport.stopIds,List.of("old-A"),"transition's final sync does not issue another stop");
        noTransition(w,route,"replacement before final navigation sync");equal(OnboardingPluginImport.current.snapshot().state,OnboardingImportSession.State.INSTALLING,"new transfer remains active");
    }
    static void firstRun(String reason){
        Wizard w=wizard("exit",true);
        if(reason.equals("first-run-normal-exit")){w.exit(false);transitioned(w,"exit",true);return;}
        active("old-A");AlertDialog d=open(w,"exit");d.clickPositive();
        if(reason.equals("first-run-zero-relog"))UserConfig.relogin(0,0);else UserConfig.relogin(1,202);
        AndroidUtilities.drainImmediate();
        require(OnboardingPluginImport.stopIds.isEmpty(),"first-run UID0 token/session guard");noTransition(w,"exit","first-run owner changed");
    }
    static void directPicker(String reason){
        Wizard w=wizard("next",reason.contains("zero-relog"));
        boolean choose=reason.equals("choose")||reason.equals("new-none");
        OnboardingImportSession old=choose?null:active("old-A");
        w.refreshDisplayed();View clicked=w.picker;
        switch(reason){
            case "same":case "choose":break;
            case "replaced":completed("old-A");active("new-B");break;
            case "completed":completed("old-A");break;
            case "new-none":active("new-B");break;
            case "hidden":w.last=false;break;
            case "paused":w.isPaused=true;break;
            case "wrong-view":w.picker=new TextView();break;
            case "wrong-page":w.setPage(READY);break;
            case "relog":UserConfig.relogin(0,101);break;
            case "selected":UserConfig.selectedAccount=1;break;
            case "zero-relog":UserConfig.relogin(0,0);break;
            case "mid-sync-reparent":OnboardingPluginImport.afterLatest=()->w.activity=new LaunchActivity();break;
            case "mid-sync-zero-relog":OnboardingPluginImport.afterLatest=()->UserConfig.relogin(0,0);break;
            case "covered":w.showDialog(new AlertDialog.Builder(w.activity,null).setTitle("cover").create());break;
            case "waiting":int ticket=old.claimNext();require(old.waitForInstaller(ticket),"old still has admitted installer");break;
            case "post-stop":OnboardingPluginImport.afterStop=()->{require(old.finish(),"old finishes after stop");active("new-B");};break;
            default:throw new AssertionError(reason);
        }
        w.clickPicker(clicked);AndroidUtilities.drainImmediate();
        if(reason.equals("same")||reason.equals("post-stop"))equal(OnboardingPluginImport.stopIds,List.of("old-A"),"direct displayed exact stop id");else require(OnboardingPluginImport.stopIds.isEmpty(),"stale/choose direct action cannot stop different transfer: "+reason);
        equal(w.picks,reason.equals("choose")?1:0,"choose only from fresh displayed choose");
        if(reason.equals("waiting"))equal(old.snapshot().state,OnboardingImportSession.State.WAITING_INSTALLER,"direct old Stop does not disturb admitted installer");
    }
    static void dialogRejected(){
        Wizard w=wizard("next",false);active("old-A");w.rejectDialog=true;w.next();require(w.dialog()==null,"platform refuses modal display");require(OnboardingPluginImport.stopIds.isEmpty(),"unshown confirmation cannot stop");
        w.rejectDialog=false;AlertDialog fresh=open(w,"next");click(fresh);transitioned(w,"next",false);equal(OnboardingPluginImport.stopIds,List.of("old-A"),"fresh displayed dialog authorizes stop only once");
    }
    public static void main(String[] args){String[] p=args[0].split(":");String test=p[0],route=p.length>1?p[1]:"next";boolean first=p.length>2&&p[2].equals("first");
        switch(test){case "replaced":replacedBatch(route,true,first);break;case "replaced-unpolled":replacedBatch(route,false,first);break;case "same":sameBatch(route,first);break;case "completed":oldCompleted(route,first);break;
            case "new-none":newWhenNone(route,first);break;case "post-stop":postStopRace(route,first);break;case "cloud-posted":cloudPostedRace();break;case "waiting":waitingDeparture(route,first);break;case "stale":staleState(route,p[2]);break;case "active-waiting":activeBecomesWaiting(route,first);break;case "posted-owner":postedOwnerRace(route,p[2]);break;case "after-latest":replacementAfterLatest(route,false);break;case "after-latest-none":replacementAfterLatest(route,true);break;case "dialog-rejected":dialogRejected();break;
            case "direct-no-dialog-race":directNoDialog(true);break;case "direct-no-dialog-normal":directNoDialog(false);break;case "duplicate-posted":duplicatePosted();break;
            case "unsupported-cloud-host":case "cloud-host-denied":case "cloud-host-denied-after-click":cloudHost(test);break;case "final-sync":finalSyncRace(route);break;
            case "first-run-zero-relog":case "first-run-active-other":case "first-run-normal-exit":firstRun(test);break;case "settings-cloud-denied-before":settingsCloudDenied(route,"before");break;case "settings-cloud-denied-after":settingsCloudDenied(route,"after");break;case "settings-cloud-denied-latest":settingsCloudDenied(route,"latest");break;case "first-cloud-empty":firstCloudEmpty();break;case "direct":directPicker(route);break;default:throw new AssertionError(test);}
    }
}
class Wizard extends BaseFragment {
    //PRODUCTION_FIELDS
    final Runnable importPoll=()->{};int completions,chrome,renders,picks;boolean lastClassic,lastCloud,lastSkip;boolean draftChanges;int draftValue;TextView picker=new TextView();
    Wizard(boolean fromSettings){this.fromSettings=fromSettings;onFragmentCreate();}
    void setPage(int value){page=value;}int page(){return page;}void setDraft(boolean value){draftChanges=value;draftValue=value?1:0;}
    void setDraftValue(int value){draftChanges=value!=0;draftValue=value;}void setPicker(boolean open,boolean awaiting){pickerOpen=open;pickerAwaiting=awaiting;pickerOrigin=awaiting?new OnboardingPickerOrigin():null;}
    void next(){nextPage();}void exit(boolean classic){requestExit(classic);}void cloud(){requestCloudSettings();}void poll(){syncImport();}AlertDialog dialog(){return visibleDialog;}
    boolean hasDraftChanges(){return draftChanges;}
    void updateChrome(){chrome++;//PRODUCTION_CLEAR_ACTION
        boolean available=!importBusy&&!pickerOpen&&!completing;
        if(picker!=null){//PRODUCTION_DISPLAYED_ACTION
        }}
    void renderPage(boolean animated){renders++;activeTransitionConsent=null;updateChrome();}
    void retirePicker(boolean retry){pickerOpen=pickerAwaiting=false;pickerOrigin=null;pickerNeedsRetry=retry;}void pickPlugins(){picks++;}
    void refreshDisplayed(){refreshImport();}void clickPicker(View clicked){onPickerAction(clicked);}
    Object getResourceProvider(){return null;}String getString(int resource){return "str-"+resource;}
    //PRODUCTION_WIZARD
}
class OnboardingPluginImport {
    static OnboardingImportSession current;static final List<String> stopIds=new ArrayList<>();static Runnable afterStop,beforeLatest,afterLatest;
    static void reset(){current=null;stopIds.clear();afterStop=beforeLatest=afterLatest=null;}
    static OnboardingImportSession.Snapshot latest(Activity activity){if(beforeLatest!=null){Runnable hook=beforeLatest;beforeLatest=null;hook.run();}OnboardingImportSession.Snapshot value=current==null?null:current.snapshot();if(afterLatest!=null){Runnable hook=afterLatest;afterLatest=null;hook.run();}return value;}
    static void stopRemaining(Activity activity,String id){stopIds.add(id);if(current!=null&&current.snapshot().id.equals(id))current.stop();if(afterStop!=null){Runnable task=afterStop;afterStop=null;task.run();}}
}
class BaseFragment {
    Activity activity=new LaunchActivity();int currentAccount=UserConfig.selectedAccount;boolean isFinished,isPaused,removing,last=true,rejectDialog;AlertDialog visibleDialog;View fragmentView=new View();INavigationLayout nav=new INavigationLayout(this);
    Activity getParentActivity(){return activity;}int getCurrentAccount(){return currentAccount;}boolean isLastFragment(){return last;}boolean isRemovingFromStack(){return removing;}boolean isPaused(){return isPaused;}
    public boolean onFragmentCreate(){return true;}AlertDialog getVisibleDialog(){return visibleDialog;}INavigationLayout getParentLayout(){return nav;}
    AlertDialog showDialog(AlertDialog dialog){return showDialog(dialog,null);}
    AlertDialog showDialog(AlertDialog dialog,AlertDialog.DismissListener dismiss){if(rejectDialog)return null;if(visibleDialog!=null)visibleDialog.dismiss();visibleDialog=dialog;dialog.owner=this;dialog.dismissListener=dismiss;dialog.showing=true;return dialog;}
}
class View {boolean enabled=true;boolean isEnabled(){return enabled;} }
class TextView extends View {}
class INavigationLayout{final BaseFragment owner;INavigationLayout(BaseFragment owner){this.owner=owner;}BaseFragment getLastFragment(){return owner;}}
class OnboardingPickerOrigin{interface Host{boolean allowsOnboardingPickerResult(BaseFragment owner);}}
class Activity implements OnboardingPickerOrigin.Host {boolean destroyed,finishing;boolean isDestroyed(){return destroyed;}boolean isFinishing(){return finishing;}
    public boolean allowsOnboardingPickerResult(BaseFragment owner){return owner!=null&&owner.getParentActivity()==this&&!destroyed&&!finishing&&owner.last&&!owner.removing&&!owner.isFinished&&(owner.visibleDialog==null||!owner.visibleDialog.isShowing());}}

class LaunchActivity extends Activity{
    static int cloudOpens;boolean allowed=true,resumed=true,hiddenAccount,sheetBlocked,cloudDenied;
    boolean allowsOnboardingCloudLogin(){return allowed;}
    boolean canOpenCloudSettingsFromSetup(Wizard host){return resumed&&!hiddenAccount&&!sheetBlocked&&!cloudDenied&&allowsOnboardingPickerResult(host)&&host.getCloudSetupSession()!=null;}
    boolean openCloudSettingsFromSetup(Wizard host){if(!canOpenCloudSettingsFromSetup(host))return false;cloudOpens++;return true;}
}
class UserConfig {static final int MAX_ACCOUNT_COUNT=2;static int selectedAccount;static final UserConfig[] INSTANCES={new UserConfig(),new UserConfig()};static class AccountSession{final long userId;AccountSession(long uid){userId=uid;}}AccountSession session;
    static void reset(boolean firstRun){selectedAccount=0;relogin(0,firstRun?0:101);relogin(1,firstRun?0:202);}static void relogin(int a,long uid){INSTANCES[a].session=new AccountSession(uid);}static UserConfig getInstance(int a){return INSTANCES[a];}
    AccountSession getAccountSession(){return session;}boolean matchesAccountSession(AccountSession expected){return expected!=null&&expected==session&&expected.userId>0;}long getClientUserId(){return session.userId;}static int getActivatedAccountsCount(){int n=0;for(UserConfig c:INSTANCES)if(c.session.userId>0)n++;return n;}}
class OnboardingState{static void prepareLogin(int account){}}
class AlertDialog {
    interface ButtonListener{void click(AlertDialog dialog,int which);}interface DismissListener{void dismiss(AlertDialog dialog);}ButtonListener positive,negative;DismissListener dismissListener;String title,message;boolean showing;BaseFragment owner;
    boolean isShowing(){return showing;}
    void dismiss(){boolean was=showing;showing=false;if(owner!=null&&owner.visibleDialog==this)owner.visibleDialog=null;if(was&&dismissListener!=null)dismissListener.dismiss(this);}
    void clickPositive(){if(positive!=null)positive.click(this,1);dismiss();}
    void replayPositive(){if(positive!=null)positive.click(this,1);}
    void clickNegative(){if(negative!=null)negative.click(this,0);dismiss();}
    static class Builder{final AlertDialog dialog=new AlertDialog();Builder(Activity a,Object provider){}Builder setTitle(String value){dialog.title=value;return this;}Builder setMessage(String value){dialog.message=value;return this;}Builder setPositiveButton(String label,ButtonListener cb){dialog.positive=cb;return this;}Builder setNegativeButton(String label,ButtonListener cb){dialog.negative=cb;return this;}AlertDialog create(){return dialog;}}
}
class AndroidUtilities{static final ArrayDeque<Runnable> immediate=new ArrayDeque<>();static void clear(){immediate.clear();}static void runOnUIThread(Runnable task){immediate.add(task);}static void runOnUIThread(Runnable task,long wait){}static void cancelRunOnUIThread(Runnable task){}static void drainImmediate(){int count=0;while(!immediate.isEmpty()){if(++count>50)throw new AssertionError("UI queue did not drain");immediate.remove().run();}}}
class Toast{static final int LENGTH_LONG=1;static final List<String> messages=new ArrayList<>();final String text;Toast(String text){this.text=text;}static Toast makeText(Activity a,String text,int duration){return new Toast(text);}void show(){messages.add(text);}}
class R{static class string{ //RESOURCES
}}
//PRODUCTION_SESSION
