import java.io.*;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Actual picker members and weak origin, with fake UI and synthetic non-JSON provider bytes. */
public class SettingsBackupPickerLifecycleFixture {
    static final Uri JSON = new Uri("settings.JSON"), ETG = new Uri("settings.extera");
    static final byte[] ETG_BYTES = new byte[]{11, 22, 33, 44};
    static void require(boolean value,String label) { if (!value) throw new AssertionError(label); }
    static void reset() throws Exception {
        UserConfig.selectedAccount=0; UserConfig.reset(); MediaDataController.generations=new long[]{0,0};
        SettingsBackupHelper.reset(); ApplicationLoader.applicationContext.resolver.reset(); AlertUtil.errors=0;
        EtgBackupUi.previews=0; EtgBackupUi.lastUri=null; EtgBackupUi.guard=null;
        for (File file : AndroidUtilities.cache.listFiles()) require(file.delete(), "remove synthetic prior cache");
    }
    static void result(BaseFragment owner,int resultCode,Intent data) {
        require(SettingsBackupPickerOrigin.dispatchActivityResult(owner.activity,owner.activity.lastCode,resultCode,data),"reserved result intercepted");
    }
    static void noCopy(String label) {
        require(ApplicationLoader.applicationContext.resolver.opens==0, label+": no provider byte open");
        require(AndroidUtilities.cache.list().length==0, label+": no cache file");
    }
    static void nekoNormal() throws Exception {
        reset(); NekoSettingsActivity neko=new NekoSettingsActivity(); neko.launch(); neko.launch();
        require(neko.activity.launches==1&&neko.activity.lastIntent.type.equals("application/json")&&neko.activity.lastIntent.category.equals(Intent.CATEGORY_OPENABLE),"one open per owner, original JSON picker");
        neko.onActivityResultFragment(91, Activity.RESULT_OK,new Intent(JSON));
        require(SettingsBackupHelper.knownCalls==0&&neko.superResults==0,"unrelated request unchanged");
        neko.paused=true; result(neko,Activity.RESULT_OK,new Intent(JSON));
        require(SettingsBackupHelper.knownCalls==1&&SettingsBackupHelper.lastKnown==JSON&&neko.superResults==1,"valid URI passed once even result-before-resume");
        BooleanSupplier firstGuard=SettingsBackupHelper.knownGuard; require(firstGuard.getAsBoolean(),"known JSON original picker guard is current");
        result(neko,Activity.RESULT_OK,new Intent(JSON)); require(SettingsBackupHelper.knownCalls==1,"duplicate result consumed");
        neko.launch(); require(!firstGuard.getAsBoolean(),"new known picker supersedes old queued confirmation"); result(neko,Activity.RESULT_CANCELED,null);
        result(neko,Activity.RESULT_OK,new Intent(JSON)); require(SettingsBackupHelper.knownCalls==1,"canceled picker consumes ticket");
        neko.launch(); result(neko,Activity.RESULT_OK,null); neko.launch(); result(neko,Activity.RESULT_OK,new Intent((Uri)null));
        neko.launch(); result(neko,Activity.RESULT_OK,new Intent(JSON));
        require(SettingsBackupHelper.knownCalls==2,"null result/data consume and allow reselect"); noCopy("known JSON picker");
    }
    static void nekoIdentity() throws Exception {
        reset(); NekoSettingsActivity neko=new NekoSettingsActivity(); neko.launch(); UserConfig.relogin(0,101);
        result(neko,Activity.RESULT_OK,new Intent(JSON)); require(SettingsBackupHelper.knownCalls==0,"same UID new login invalidates old picker");
        neko.launch(); UserConfig.profileRefresh(0); result(neko,Activity.RESULT_OK,new Intent(JSON));
        require(SettingsBackupHelper.knownCalls==1,"same session profile refresh stays valid");
        neko.launch(); MediaDataController.generations[0]++; result(neko,Activity.RESULT_OK,new Intent(JSON));
        neko.launch(); UserConfig.selectedAccount=1; result(neko,Activity.RESULT_OK,new Intent(JSON));
        UserConfig.selectedAccount=0; neko.launch(); int replacedCode=neko.activity.lastCode; neko.activity=new Activity();
        require(SettingsBackupPickerOrigin.dispatchActivityResult(neko.activity,replacedCode,Activity.RESULT_OK,new Intent(JSON)),"wrong Activity consumes stale reserved result");
        neko.launch(); neko.activity.destroyed=true; result(neko,Activity.RESULT_OK,new Intent(JSON));
        require(SettingsBackupHelper.knownCalls==1,"media/slot/activity identity and destruction reject old results");
        NekoSettingsActivity oldAccount=new NekoSettingsActivity(); oldAccount.currentAccount=1; oldAccount.launch();
        require(oldAccount.activity.launches==0,"stale tablet fragment cannot launch for another selected account");
        NekoSettingsActivity old=new NekoSettingsActivity(); old.launch(); old.onFragmentDestroy(); result(old,Activity.RESULT_OK,new Intent(JSON));
        NekoSettingsActivity replacement=new NekoSettingsActivity();
        require(SettingsBackupPickerOrigin.dispatchActivityResult(replacement.activity,old.activity.lastCode,Activity.RESULT_OK,new Intent(JSON)),"orphaned old result swallowed");
        require(SettingsBackupHelper.knownCalls==1,"destroyed or replacement fragment without ticket cannot import stale result");
        UserConfig.relogin(0,0); replacement.launch(); result(replacement,Activity.RESULT_OK,new Intent(JSON));
        require(SettingsBackupHelper.knownCalls==2,"valid UID-zero global settings picker");
        replacement.launch(); UserConfig.relogin(0,0); result(replacement,Activity.RESULT_OK,new Intent(JSON));
        require(SettingsBackupHelper.knownCalls==2,"recycled UID-zero token rejected"); noCopy("identity tests");
    }
    static SettingsBackupHelper.Route mixedPick(OpenExteraOtherActivity owner, Uri uri) {
        owner.launch(); result(owner,Activity.RESULT_OK,new Intent(uri));
        require(SettingsBackupHelper.routes.size()>0,"mixed metadata route requested");
        return SettingsBackupHelper.routes.get(SettingsBackupHelper.routes.size()-1);
    }
    static void mixedJson() throws Exception {
        reset(); OpenExteraOtherActivity owner=new OpenExteraOtherActivity(); owner.launch(); owner.launch();
        require(owner.activity.launches==1&&owner.activity.lastIntent.type.equals("*/*"),"original mixed picker and pending guard");
        owner.onActivityResultFragment(93,Activity.RESULT_OK,new Intent(JSON)); require(owner.superResults==1,"unrelated mixed result forwarded");
        owner.paused=true; result(owner,Activity.RESULT_OK,new Intent(JSON));
        require(SettingsBackupHelper.routes.size()==1,"paused result may route");
        SettingsBackupHelper.Route first=SettingsBackupHelper.routes.get(0); require(first.uri==JSON&&first.guard.getAsBoolean(),"exact URI and current ticket");
        result(owner,Activity.RESULT_OK,new Intent(JSON)); require(SettingsBackupHelper.routes.size()==1,"mixed duplicate result not routed");
        first.metadataResult(true); require(SettingsBackupHelper.jsonPrompts==1,"JSON metadata result requests existing confirmation"); noCopy("JSON metadata and prompt");
        owner.launch(); result(owner,Activity.RESULT_CANCELED,null);
        first.confirmJson(); require(SettingsBackupHelper.jsonConfirmed==0,"new picker invalidates earlier mixed JSON confirmation, even when canceled");
        first.forceOther(); noCopy("stale other callback also rechecks ticket");
        SettingsBackupHelper.Route next=mixedPick(owner,JSON); UserConfig.profileRefresh(0); next.metadataResult(true); next.confirmJson();
        require(SettingsBackupHelper.jsonPrompts==2&&SettingsBackupHelper.jsonConfirmed==1,"current mixed result survives ordinary profile refresh"); noCopy("mixed JSON route never stages bytes");
        for (Object callback : new Object[]{next.guard,next.other}) {
            for (Field field : callback.getClass().getDeclaredFields()) {
                field.setAccessible(true); Object value=field.get(callback);
                require(value instanceof SettingsBackupPickerOrigin,"route lambda captures only weak picker ticket");
                for (Field originField : value.getClass().getDeclaredFields()) {
                    originField.setAccessible(true); Object ref=originField.get(value);
                    require(!(ref instanceof Activity)&&!(ref instanceof BaseFragment),"ticket never strongly owns Activity or fragment");
                }
            }
        }
    }
    static void mixedStale() throws Exception {
        reset(); OpenExteraOtherActivity owner=new OpenExteraOtherActivity();
        SettingsBackupHelper.Route route=mixedPick(owner,ETG); UserConfig.relogin(0,101);
        route.metadataResult(false); route.forceOther(); require(!route.guard.getAsBoolean(),"stale same UID relog route rejected");
        route=mixedPick(owner,ETG); owner.activity=new Activity(); route.forceOther(); require(!route.guard.getAsBoolean(),"Activity replacement rejects late route");
        route=mixedPick(owner,ETG); owner.last=false;route.forceOther();require(!route.guard.getAsBoolean(),"another screen on top suppresses pending metadata"); owner.last=true;
        route=mixedPick(owner,ETG); owner.removing=true;route.forceOther();require(!route.guard.getAsBoolean(),"removing owner rejects late callback"); owner.removing=false;
        route=mixedPick(owner,ETG); UserConfig.selectedAccount=1;route.forceOther();require(!route.guard.getAsBoolean(),"slot changed rejects route"); UserConfig.selectedAccount=0;
        route=mixedPick(owner,ETG); MediaDataController.generations[0]++;route.forceOther();require(!route.guard.getAsBoolean(),"media cleanup invalidates route");
        route=mixedPick(owner,ETG); owner.currentAccount=1;route.forceOther();require(!route.guard.getAsBoolean(),"fragment account identity invalidates route");owner.currentAccount=0;
        route=mixedPick(owner,ETG); owner.onFragmentDestroy(); route.metadataResult(false); route.forceOther();require(!route.guard.getAsBoolean(),"destroyed fragment rejects stale route");
        OpenExteraOtherActivity replacement=new OpenExteraOtherActivity();
        require(SettingsBackupPickerOrigin.dispatchActivityResult(replacement.activity,owner.activity.lastCode,Activity.RESULT_OK,new Intent(ETG)),"stale reserved result swallowed");
        require(SettingsBackupHelper.routes.size()==8&&EtgBackupUi.previews==0,"replacement ignores old activity result"); noCopy("stale routes");
    }
    static void mixedEtg() throws Exception {
        reset(); OpenExteraOtherActivity owner=new OpenExteraOtherActivity();
        SettingsBackupHelper.Route route=mixedPick(owner,ETG); noCopy("non-JSON route before metadata");
        route.metadataResult(false);
        require(EtgBackupUi.previews==1&&EtgBackupUi.lastUri==ETG&&EtgBackupUi.guard.getAsBoolean(),"non-JSON passes exact URI and original current route to async preview");
        noCopy("ETG caller never stages or reads provider bytes");
        require(SettingsBackupHelper.knownCalls==0&&SettingsBackupHelper.jsonPrompts==0,"ETG never goes through Neko JSON confirmation");
        route.forceOther(); require(EtgBackupUi.previews==1,"other result starts async preview exactly once");
        BooleanSupplier oldGuard=EtgBackupUi.guard;
        owner.launch(); result(owner,Activity.RESULT_CANCELED,null);
        require(!oldGuard.getAsBoolean(),"new picker supersedes old ETG preview/confirmation/restart even when canceled");
        route.forceOther(); require(EtgBackupUi.previews==1,"superseded late fallback ignored");
        SettingsBackupHelper.Route current=mixedPick(owner,ETG);current.metadataResult(false);
        require(EtgBackupUi.previews==2&&EtgBackupUi.guard.getAsBoolean(),"fresh selected ETG URI may preview");
        owner.onFragmentDestroy(); require(!EtgBackupUi.guard.getAsBoolean(),"destroyed owner invalidates prepared ETG preview");
        noCopy("ETG caller defers every byte to async preview");
    }
    static void launchErrorAndSlotLifecycle() throws Exception {
        reset(); NekoSettingsActivity neko=new NekoSettingsActivity(); neko.activity.failLaunch=true; neko.launch(); neko.activity.failLaunch=false; neko.launch();
        require(AlertUtil.errors==1&&neko.activity.launches==2,"failed known picker clears ticket for retry"); result(neko,Activity.RESULT_OK,new Intent(JSON));
        neko.activity.failRuntime=true; neko.launch(); neko.activity.failRuntime=false; neko.launch();
        require(AlertUtil.errors==2&&neko.activity.launches==4,"other runtime launch failure also clears ticket"); result(neko,Activity.RESULT_OK,new Intent(JSON));
        OpenExteraOtherActivity mixed=new OpenExteraOtherActivity(); mixed.activity.failLaunch=true; mixed.launch(); mixed.activity.failLaunch=false; mixed.launch();
        require(AlertUtil.errors==3&&mixed.activity.launches==2,"failed mixed picker clears ticket for retry"); result(mixed,Activity.RESULT_OK,new Intent(JSON));
        require(SettingsBackupHelper.knownCalls==2&&SettingsBackupHelper.routes.size()==1,"retry results handled once"); noCopy("picker launch retry");
    }
    static void centralDispatch() throws Exception {
        reset(); NekoSettingsActivity hidden=new NekoSettingsActivity(); hidden.launch(); int oldCode=hidden.activity.lastCode;
        hidden.last=false;
        require(SettingsBackupPickerOrigin.dispatchActivityResult(hidden.activity,oldCode,Activity.RESULT_OK,new Intent(JSON)),"actual reserved dispatch owns hidden original");
        require(SettingsBackupHelper.knownCalls==0,"hidden retained owner consumes without importing");
        hidden.last=true;hidden.launch();int next=hidden.activity.lastCode;
        require(next!=oldCode&&hidden.activity.launches==2,"hidden-result owner can pick again with different code");
        require(SettingsBackupPickerOrigin.dispatchActivityResult(hidden.activity,oldCode,Activity.RESULT_OK,new Intent(JSON)),"duplicate retired result swallowed");
        require(SettingsBackupHelper.knownCalls==0,"old duplicate does not consume new ticket");
        result(hidden,Activity.RESULT_OK,new Intent(JSON));require(SettingsBackupHelper.knownCalls==1,"new ticket still usable");
        // Two separate live fragments on a tablet-like host use distinct codes.
        NekoSettingsActivity left=new NekoSettingsActivity();OpenExteraOtherActivity right=new OpenExteraOtherActivity();right.activity=left.activity;
        left.launch();int leftCode=left.activity.lastCode;right.launch();int rightCode=right.activity.lastCode;
        require(leftCode!=rightCode,"same host has different registered request codes");
        require(SettingsBackupPickerOrigin.dispatchActivityResult(new Activity(),leftCode,Activity.RESULT_OK,new Intent(JSON)),"wrong host result swallowed without removing rightful ticket");
        require(SettingsBackupPickerOrigin.dispatchActivityResult(left.activity,leftCode,Activity.RESULT_OK,new Intent(JSON)),"exact host dispatch reaches correct original owner");
        require(SettingsBackupHelper.knownCalls==2&&SettingsBackupHelper.routes.isEmpty(),"no cross-fragment misrouting");
        require(SettingsBackupPickerOrigin.dispatchActivityResult(right.activity,rightCode,Activity.RESULT_OK,new Intent(ETG)),"second registered owner separately reached");
        require(SettingsBackupHelper.routes.size()==1,"tablet second picker preserved");
        require(!SettingsBackupPickerOrigin.dispatchActivityResult(left.activity,21,Activity.RESULT_OK,new Intent(JSON)),"old unrelated request code untouched");
        require(!SettingsBackupPickerOrigin.dispatchActivityResult(left.activity,22,Activity.RESULT_OK,new Intent(JSON)),"second old unrelated request untouched");
        // Retained owner host replacement: exact lifecycle cleanup cancels old ticket.
        NekoSettingsActivity retained=new NekoSettingsActivity();retained.launch();Activity original=retained.activity;int abandoned=original.lastCode;
        SettingsBackupPickerOrigin.onActivityDestroyed(original);retained.activity=new Activity();retained.launch();
        require(retained.activity.launches==1&&retained.activity.lastCode!=abandoned,"host destroy permits retained owner to reselect");
        require(SettingsBackupPickerOrigin.dispatchActivityResult(retained.activity,abandoned,Activity.RESULT_OK,new Intent(JSON)),"old host's result swallowed after recreation");
        require(SettingsBackupHelper.knownCalls==2,"no recreated-host stale import");result(retained,Activity.RESULT_OK,new Intent(JSON));
        require(SettingsBackupHelper.knownCalls==3,"recreated host accepts distinct new ticket");
        OpenExteraOtherActivity covered=new OpenExteraOtherActivity();covered.launch();covered.last=false;result(covered,Activity.RESULT_OK,new Intent(ETG));
        covered.last=true;covered.launch();result(covered,Activity.RESULT_CANCELED,null);
        require(covered.activity.launches==2&&SettingsBackupHelper.routes.size()==1,"hidden mixed ticket clears, reselect works");
        noCopy("central dispatch");
    }
    static void persistentAllocation() throws Exception {
        reset(); SharedPreferences prefs=ApplicationLoader.applicationContext.prefs;
        NekoSettingsActivity owner=new NekoSettingsActivity();prefs.fail=true;owner.launch();
        require(owner.activity.launches==0&&AlertUtil.errors==1,"failed durable cursor reservation does not launch");prefs.fail=false;
        owner.launch();int first=owner.activity.lastCode;require(prefs.next==(first==30999?28000:first+1),"cursor persisted before picker start");result(owner,Activity.RESULT_CANCELED,null);
        // Simulate fresh process with persisted preference retained; no active origins.
        Field issued=SettingsBackupPickerOrigin.class.getDeclaredField("issuedRequests");issued.setAccessible(true);issued.setInt(null,0);
        Field registry=SettingsBackupPickerOrigin.class.getDeclaredField("pendingRequests");registry.setAccessible(true);((Map<?,?>)registry.get(null)).clear();
        NekoSettingsActivity next=new NekoSettingsActivity();next.launch();require(next.activity.lastCode!=first,"fresh process reads persisted next code");
        require(SettingsBackupPickerOrigin.dispatchActivityResult(next.activity,first,Activity.RESULT_OK,new Intent(JSON)),"predeath stale code swallowed");
        require(SettingsBackupHelper.knownCalls==0,"predeath result never owns new selection");result(next,Activity.RESULT_CANCELED,null);
        // Exercise a full reserved range beginning at the wrap boundary; no code reused.
        issued.setInt(null,0);prefs.next=30999;Set<Integer> codes=new HashSet<>();NekoSettingsActivity rangeOwner=new NekoSettingsActivity();
        for(int i=0;i<3000;i++){
            SettingsBackupPickerOrigin<NekoSettingsActivity> ticket=new SettingsBackupPickerOrigin<>(rangeOwner);
            int code=ticket.registerRequest();require(SettingsBackupPickerOrigin.isPickerRequest(code)&&codes.add(code),"unique reserved code through wrap");ticket.releaseRequest();
        }
        rangeOwner.launch();require(rangeOwner.activity.launches==0&&AlertUtil.errors==2,"exhausted process reports failure rather than reusing a code");
    }
    public static void main(String[] args) throws Exception {
        AndroidUtilities.cache=new File(args[0]); nekoNormal();nekoIdentity();mixedJson();mixedStale();mixedEtg();launchErrorAndSlotLifecycle();centralDispatch();persistentAllocation();
        System.out.println("Actual SAF caller lifecycle: reserved dispatch, persistent unique codes, exact owner, no caller-side JSON/ETG staging passed");
    }
}
class NekoSettingsActivity extends BaseFragment {
    void launch() { openFilePicker(); }
    //PRODUCTION_NEKO
}
class OpenExteraOtherActivity extends BaseFragment {
    void launch() { openEtgFilePicker(); }
    void cancelDeleteAccountTimer() {}
    //PRODUCTION_MIXED
}
//PRODUCTION_ORIGIN
class BaseFragment {
    Activity activity=new Activity();boolean isFinished,paused,removing, last=true;
    int currentAccount=UserConfig.selectedAccount,superResults;
    String getString(int resource){return "str-"+resource;}
    Activity getParentActivity(){return activity;} boolean isLastFragment(){return last;} boolean isRemovingFromStack(){return removing;}
    boolean isPaused(){return paused;} int getCurrentAccount(){return currentAccount;}
    public void onActivityResultFragment(int requestCode,int resultCode,Intent data){superResults++;}
    public void onFragmentDestroy(){isFinished=true;}
}
class Activity {
    static final int RESULT_OK=-1, RESULT_CANCELED=0; boolean destroyed,finishing,failLaunch,failRuntime;
    int launches,lastCode;Intent lastIntent;
    boolean isDestroyed(){return destroyed;}boolean isFinishing(){return finishing;}
    Context getApplicationContext(){return ApplicationLoader.applicationContext;}
    void startActivityForResult(Intent intent,int code){
        launches++;lastIntent=intent;lastCode=code;
        if(ApplicationLoader.applicationContext.prefs.next!=(code==30999?28000:code+1))throw new AssertionError("code must be persisted first");
        if(failLaunch)throw new android.content.ActivityNotFoundException();if(failRuntime)throw new IllegalStateException("synthetic launch failure");
    }
}
class android {static class content {static class ActivityNotFoundException extends RuntimeException{}}}
class Uri {final String name;Uri(String name){this.name=name;}}
class Intent {
    static final String ACTION_GET_CONTENT="get-content", CATEGORY_OPENABLE="openable";
    String type,category;Uri data;Intent(String action){if(!ACTION_GET_CONTENT.equals(action))throw new AssertionError("picker action changed");}
    Intent(Uri data){this.data=data;}void setType(String type){this.type=type;}void addCategory(String category){this.category=category;}Uri getData(){return data;}
}
class UserConfig {
    static int selectedAccount;static final UserConfig[] INSTANCES={new UserConfig(),new UserConfig()};
    static final class AccountSession{final long userId;AccountSession(long uid){userId=uid;}}
    AccountSession session;int profile;
    static void reset(){relogin(0,101);relogin(1,202);} static void relogin(int account,long uid){INSTANCES[account].session=new AccountSession(uid);}
    static void profileRefresh(int account){INSTANCES[account].profile++;}
    static UserConfig getInstance(int account){return INSTANCES[account];}AccountSession getAccountSession(){return session;} long getClientUserId(){return session.userId;}
    boolean matchesAccountSession(AccountSession expected){return expected!=null&&expected.userId>0&&expected==session;}
}
class MediaDataController {
    static long[] generations;static final MediaDataController[] INSTANCES={new MediaDataController(0),new MediaDataController(1)};
    final int account;MediaDataController(int account){this.account=account;}static MediaDataController getInstance(int account){return INSTANCES[account];}
    long getFaveStickerImportGeneration(){return generations[account];}
}
class SettingsBackupHelper {
    static int knownCalls,jsonPrompts,jsonConfirmed;static Uri lastKnown;static BooleanSupplier knownGuard; static final List<Route> routes=new ArrayList<>();
    static void reset(){knownCalls=jsonPrompts=jsonConfirmed=0;lastKnown=null;knownGuard=null;routes.clear();}
    static void importSettingsFromUri(Activity activity,Uri uri,BooleanSupplier stillCurrent){knownCalls++;lastKnown=uri;knownGuard=stillCurrent;}
    static void routeSettingsFromUri(Activity activity,Uri uri,BooleanSupplier stillCurrent,Consumer<Uri> otherFormat){routes.add(new Route(uri,stillCurrent,otherFormat));}
    // The classification worker's real behavior is covered in its own fixture.
    // Here synthetic receipts fire at controlled lifecycle boundaries.
    static class Route {
        final Uri uri;final BooleanSupplier guard;final Consumer<Uri> other;boolean prompted;
        Route(Uri uri,BooleanSupplier guard,Consumer<Uri> other){this.uri=uri;this.guard=guard;this.other=other;}
        void metadataResult(boolean json){if(!guard.getAsBoolean())return;if(json){jsonPrompts++;prompted=true;}else other.accept(uri);}
        void confirmJson(){if(prompted&&guard.getAsBoolean())jsonConfirmed++;}
        void forceOther(){other.accept(uri);}
    }
}
class AndroidUtilities {static File cache;static File getCacheDir(){return cache;}}
class ApplicationLoader {static final Context applicationContext=new Context();}
class Context {static final int MODE_PRIVATE=0;final Resolver resolver=new Resolver();final SharedPreferences prefs=new SharedPreferences();Resolver getContentResolver(){return resolver;}
    SharedPreferences getSharedPreferences(String name,int mode){return prefs;}}
class SharedPreferences {int next=28000;boolean fail;int getInt(String key,int fallback){return next;}
    Editor edit(){return new Editor();}class Editor{int value;Editor putInt(String key,int next){value=next;return this;}boolean commit(){if(fail)return false;next=value;return true;}}}
class R {static class string {static final int LocalConfigRestorePickerUnavailable=1;}}
class Resolver {
    int opens;boolean fail;void reset(){opens=0;fail=false;}
    InputStream openInputStream(Uri uri)throws IOException{opens++;if(fail)throw new IOException("synthetic provider unavailable");return new ByteArrayInputStream(SettingsBackupPickerLifecycleFixture.ETG_BYTES);}
}
class AlertUtil {static int errors;static void showSimpleAlert(Activity activity,Exception e){errors++;}static void showSimpleAlert(Activity activity,String message){errors++;}}
class EtgBackup {static final String EXTENSION=".extera";}
class EtgBackupUi {static int previews;static Uri lastUri;static BooleanSupplier guard;
    static void confirmImportAsync(SettingsBackupPickerOrigin<? extends BaseFragment> origin,Uri uri,BooleanSupplier stillCurrent){
        if(origin.currentFragment()==null||!stillCurrent.getAsBoolean())throw new AssertionError("async ETG requires current original ticket");
        previews++;lastUri=uri;guard=stillCurrent;
    }}
