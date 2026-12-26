import java.util.*;
import java.util.function.*;

/** Actual cloud screens' callback adapters with display-only fake Android views. */
public class CloudLocalUiFixture {
    static String getString(int resource){return R.string.text.get(resource);}
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    static int[] localErrors={R.string.CloudConfigProcessingTimeout,R.string.CloudConfigProcessingBusy,
            R.string.CloudConfigProcessingFailed,R.string.CloudConfigApiKeysChanged};
    static void modern(){
        Modern host=new Modern(0,UserConfig.getInstance(0).getAccountSession());
        check(host.onFragmentCreate(),"bound modern screen opens");
        for(int code:localErrors){
            host.upload();check(host.state==Modern.UPLOADING,"upload remains active during local worker");
            int before=host.helper.calls;host.restore();check(host.helper.calls==before,"overlap blocked while worker pending");
            host.helper.complete(false,getString(code));check(host.state==Modern.IDLE,"local upload failure returns to idle");
            check(BulletinFactory.last.equals(getString(code)),"local preparation reason shown standalone");
            host.restore();check(host.state==Modern.RESTORING,"restore remains active during parse worker");
            host.helper.complete(false,getString(code));check(host.state==Modern.IDLE&&AppRestartHelper.calls==0&&!host.restartAfterRestore,"local restore failure never restarts");
            check(BulletinFactory.last.equals(getString(code)),"local decode reason shown standalone");
        }
        host.restore();UserConfig.selectedAccount=1;int shows=BulletinFactory.shows;
        host.helper.complete(false,getString(R.string.CloudConfigProcessingTimeout));
        check(host.state==Modern.IDLE&&BulletinFactory.shows==shows,"stale account result silent but clears busy state");
        UserConfig.selectedAccount=0;host.restore();host.paused=true;host.helper.complete(true,null);
        check(host.restartAfterRestore&&AppRestartHelper.calls==0,"successful restore cannot restart hidden screen");
        host.paused=false;host.maybeRestartAfterRestore();check(AppRestartHelper.calls==1&&!host.restartAfterRestore,"visible same screen consumes actual success once");
    }
    static void legacy(){
        Legacy host=new Legacy(); BaseFragment fragment=new BaseFragment();host.showDialog(fragment);
        ButtonWithCounterView upload=ButtonWithCounterView.find(R.string.CloudConfigSync),restore=ButtonWithCounterView.find(R.string.CloudConfigRestore);
        check(restore.enabled&&restore.clickable,"known cloud copy can be restored");
        for(int code:localErrors){
            upload.tap();AlertDialog.mostRecent.tapPositive();
            check(TextViewSwitcher.last.text.equals(getString(R.string.CloudConfigSyncing)),"legacy worker shows syncing while pending");
            int before=host.calls;restore.tap();check(host.calls==before,"legacy duplicate restore blocked during local worker");
            host.complete(false,getString(code));check(TextViewSwitcher.last.text.equals(host.formatSyncedDate()),"legacy terminal local upload failure resets date label");
            check(BulletinFactory.last.equals(getString(code)),"legacy standalone local reason");
        }
        upload.tap();AlertDialog.mostRecent.tapPositive();fragment.paused=true;int shown=BulletinFactory.shows;
        host.complete(false,getString(R.string.CloudConfigProcessingTimeout));
        check(TextViewSwitcher.last.text.equals(host.formatSyncedDate()),"paused attached legacy dialog must not stay Syncing after worker timeout");
        check(BulletinFactory.shows==shown,"no foreground bulletin while paused");
        host.cloudDate=-1;host.observer.run();check(!restore.enabled&&!restore.clickable,"paused live status observer refreshes restore availability");
        host.cloudDate=89;host.observer.run();check(restore.enabled&&restore.clickable,"paused status still updates known copy");
        fragment.paused=false;restore.tap();AlertDialog.mostRecent.tapPositive();fragment.paused=true;int restarted=AppRestartHelper.calls;
        host.complete(false,getString(R.string.CloudConfigProcessingFailed));check(TextViewSwitcher.last.text.equals(host.formatSyncedDate())&&AppRestartHelper.calls==restarted,"paused decode failure settles without restart");
        fragment.paused=false;upload.tap();AlertDialog.mostRecent.tapPositive();String staleText=TextViewSwitcher.last.text;UserConfig.selectedAccount=1;shown=BulletinFactory.shows;
        host.complete(false,getString(R.string.CloudConfigProcessingFailed));check(TextViewSwitcher.last.text.equals(staleText)&&BulletinFactory.shows==shown,"stale identity cannot update legacy views or display errors");UserConfig.selectedAccount=0;
        fragment.paused=false;host.observer.run();check(TextViewSwitcher.last.text.equals(host.formatSyncedDate()),"same attached owner can reconcile on later status");
    }
    static void modernSessions(){
        Modern prototype=new Modern(); // settings search can instantiate before actual presentation
        UserConfig.relogin(0);check(prototype.onFragmentCreate(),"unbound screen captures session at first creation, not search construction");
        Modern oldBound=new Modern(0,101), oldHandoff=new Modern(0,UserConfig.getInstance(0).getAccountSession());
        UserConfig.relogin(0);check(!oldBound.onFragmentCreate()&&!oldHandoff.onFragmentCreate(),"both bound constructors retain explicit origin session");
        Modern old=new Modern(0,101);check(old.onFragmentCreate(),"fresh bound screen accepted");
        UserConfig.refreshProfile(0);check(old.validCloudAccount(),"normal same-user profile refresh keeps screen session valid");
        old.confirmUpload();AlertDialog confirm=AlertDialog.mostRecent;UserConfig.relogin(0);confirm.tapPositive();
        check(old.helper.calls==0,"same-UID relogin cannot revive old upload confirmation");
        old.onItemClick(new TextCheckCell(),old.autoSyncRow,0,0);old.onItemClick(new TextCheckCell(),old.apiKeysRow,0,0);
        check(!old.helper.autoSync&&!old.helper.includeApiKeys,"stale same-UID options cannot change settings");
        old.cloudDateLoaded=false;int rows=old.rows;old.helper.observer.run();check(!old.cloudDateLoaded&&old.rows==rows,"old observer cannot update new session's status");
        Modern pending=new Modern(0,101);check(pending.onFragmentCreate(),"new same UID session may open fresh screen");pending.restore();
        int restarts=AppRestartHelper.calls,shows=BulletinFactory.shows;UserConfig.relogin(0);pending.helper.complete(true,null);
        check(pending.state==Modern.IDLE&&!pending.restartAfterRestore&&AppRestartHelper.calls==restarts&&BulletinFactory.shows==shows,"old successful callback cannot restart new same-UID login");
        Modern deferred=new Modern(0,101);check(deferred.onFragmentCreate(),"new screen valid");deferred.restore();deferred.paused=true;deferred.helper.complete(true,null);
        check(deferred.restartAfterRestore&&AppRestartHelper.calls==restarts,"actual hidden success deferred");
        UserConfig.selectedAccount=1;deferred.onResume();check(deferred.restartAfterRestore&&AppRestartHelper.calls==restarts,"temporary switch must not discard valid deferred result");
        UserConfig.selectedAccount=0;UserConfig.relogin(0);deferred.onResume();check(!deferred.restartAfterRestore&&AppRestartHelper.calls==restarts,"same-UID new session permanently clears old deferred restart");
        Modern valid=new Modern(0,101);check(valid.onFragmentCreate(),"fresh screen valid");valid.restore();valid.paused=true;valid.helper.complete(true,null);
        UserConfig.selectedAccount=1;valid.onResume();UserConfig.selectedAccount=0;UserConfig.refreshProfile(0);valid.onResume();
        check(AppRestartHelper.calls==restarts+1&&!valid.restartAfterRestore,"same session profile refresh and temporary switch preserve valid deferred restart");
    }
    static void legacySessions(){
        ButtonWithCounterView.buttons.clear();MiniCheckBoxCell.cells.clear();Legacy old=new Legacy();BaseFragment parent=new BaseFragment();old.showDialog(parent);
        ButtonWithCounterView upload=ButtonWithCounterView.find(R.string.CloudConfigSync);upload.tap();AlertDialog confirm=AlertDialog.mostRecent;
        UserConfig.relogin(0);confirm.tapPositive();check(old.calls==0,"same-UID legacy confirmation cannot start upload");
        MiniCheckBoxCell.find(R.string.CloudConfigAutoSync).tap();MiniCheckBoxCell.find(R.string.OECloudGeminiKeyOptIn).tap();
        check(!old.autoSync&&!old.includeApiKeys,"old legacy toggles cannot mutate new session");
        String text=TextViewSwitcher.last.text;old.cloudDate=-1;old.observer.run();check(TextViewSwitcher.last.text.equals(text),"old legacy observer cannot rebind");
        ButtonWithCounterView.buttons.clear();MiniCheckBoxCell.cells.clear();Legacy fresh=new Legacy();fresh.showDialog(new BaseFragment());
        ButtonWithCounterView restore=ButtonWithCounterView.find(R.string.CloudConfigRestore);UserConfig.refreshProfile(0);restore.tap();AlertDialog.mostRecent.tapPositive();
        check(fresh.calls==1,"same-session profile update does not invalidate legacy actions");fresh.complete(true,null);AlertDialog restart=AlertDialog.mostRecent;
        int restarts=AppRestartHelper.calls;UserConfig.relogin(0);restart.tapPositive();check(AppRestartHelper.calls==restarts,"old legacy restore restart confirm cannot kill new same-UID login");
        ButtonWithCounterView.buttons.clear();MiniCheckBoxCell.cells.clear();Legacy valid=new Legacy();valid.showDialog(new BaseFragment());
        restore=ButtonWithCounterView.find(R.string.CloudConfigRestore);restore.tap();AlertDialog.mostRecent.tapPositive();valid.complete(true,null);
        UserConfig.refreshProfile(0);AlertDialog.mostRecent.tapPositive();check(AppRestartHelper.calls==restarts+1,"valid same-session legacy restart still works");
    }
    static void freshStatusCache(){
        Modern host=new Modern();host.helper.cloudDate=CloudSettingsHelper.CLOUD_DATE_UNKNOWN;AndroidUtilities.defer=true;
        check(host.onFragmentCreate()&&host.helper.fetches==1&&host.cloudDateFetchInFlight,"initial status request waits for UI receipt");
        // Old read-only operation released while its UNKNOWN result is queued to UI.
        host.helper.cloudDate=0;host.helper.nextCloudDate=96L;host.helper.observer.run();
        check(host.helper.fetches==1,"observer cannot overlap in-flight status request");
        AndroidUtilities.drain();AndroidUtilities.defer=false;
        check(host.helper.fetches==2&&host.helper.cloudDate==96&&host.hasCloudCopy(),"UNKNOWN callback follows empty fresh cache with exactly one new read");
        host.helper.cloudDate=0;host.helper.observer.run();int reads=host.helper.fetches;
        host.helper.observer.run();check(host.helper.fetches==reads,"repeated empty result does not spin");
        Modern bound=new Modern(0,101);bound.helper.cloudDate=-2;check(bound.onFragmentCreate(),"onboarding bound screen created");
        bound.helper.observer.run();bound.helper.cloudDate=0;bound.helper.observer.run();check(bound.helper.fetches==0,"bound initial read remains fully-visible gated");
        bound.helper.nextCloudDate=97L;bound.onBecomeFullyVisible();check(bound.helper.fetches==1&&bound.hasCloudCopy(),"fully visible bound screen loads its own session date");
        Legacy legacy=new Legacy();ButtonWithCounterView.buttons.clear();MiniCheckBoxCell.cells.clear();legacy.cloudDate=-2;legacy.holdDate=true;legacy.showDialog(new BaseFragment());
        legacy.cloudDate=0;legacy.nextCloudDate=98L;legacy.observer.run();check(legacy.fetches==1,"legacy observer respects in-flight status");
        legacy.holdDate=false;legacy.dateCallback.accept(-2L);check(legacy.fetches==2&&legacy.cloudDate==98&&ButtonWithCounterView.find(R.string.CloudConfigRestore).enabled,"legacy stale UNKNOWN callback triggers one fresh date read");
        legacy.cloudDate=0;legacy.observer.run();reads=legacy.fetches;legacy.observer.run();check(legacy.fetches==reads,"legacy repeated empty result does not spin");
    }
    static void verifiedStatusActions() {
        Modern host=new Modern();
        check(host.onFragmentCreate(),"cloud screen opens");
        host.helper.cloudDate=-1;
        host.helper.remoteState=CloudBackupState.AVAILABLE;
        check(host.hasCloudCopy()&&host.canClearCloud(),"valid legacy copy with no date is restorable and clearable");
        host.helper.remoteState=CloudBackupState.INVALID;
        check(!host.hasCloudCopy()&&host.canClearCloud(),"invalid backup is only clearable");
        host.helper.remoteState=CloudBackupState.RESIDUAL;
        check(!host.hasCloudCopy()&&host.canClearCloud(),"residual data remains clearable");
        host.helper.remoteState=CloudBackupState.UNAVAILABLE;
        check(!host.hasCloudCopy()&&!host.canClearCloud(),"unavailable is not proof of an existing copy");
        host.helper.remoteState=CloudBackupState.AVAILABLE;
        host.restore();
        int restarted=AppRestartHelper.calls;
        host.helper.complete(false,CloudSettingsHelper.RESTORE_ROLLBACK_INCOMPLETE);
        check(host.state==Modern.IDLE&&!host.restartAfterRestore&&AppRestartHelper.calls==restarted,
                "incomplete local rollback is not success and cannot trigger restart");
        check(AlertDialog.mostRecent.message.equals(getString(R.string.OECloudRestoreRollbackIncomplete)),
                "incomplete local rollback gets explicit localized warning");
    }
    public static void main(String[] args){modern();legacy();modernSessions();legacySessions();freshStatusCache();verifiedStatusActions();System.out.println("Cloud UI processing and account-session lifecycle scenarios passed");}
    static class Modern extends ModernBase {
    static final int IDLE=0,UPLOADING=1,RESTORING=2,CLEARING=3;
    int state=IDLE,screenAccount=-1;long screenUser;
    final int boundAccount;final long boundUser;final UserConfig.AccountSession boundSession;
    UserConfig.AccountSession screenSession;
    boolean restartAfterRestore,cloudDateLoaded,initialCloudFetch,cloudDateFetchInFlight,cloudDateEmptyRefreshAttempted;
    int uploadRow=1,restoreRow=2,clearRow=3,localDateRow=4,cloudDateRow=5,autoSyncRow=6,apiKeysRow=7,rows;
    final FakeHelper helper=new FakeHelper();final Context context=new Context();final Layout layout=new Layout(this);
    FakeHelper helper(){return helper;}Context getParentActivity(){return context;}Layout getParentLayout(){return layout;}
    Theme.ResourcesProvider getResourceProvider(){return new Theme.ResourcesProvider();}AlertDialog showDialog(AlertDialog dialog){dialog.show();return dialog;}
    boolean isFinishing(){return isFinishing;}boolean isPaused(){return paused;}void notifyRows(int... ids){rows++;}void setState(int value){state=value;}
    static String getString(int r){return CloudLocalUiFixture.getString(r);}
    // MODERN PRODUCTION
}
    static class Legacy extends FakeHelper {
    boolean autoSync,includeApiKeys;
    Runnable observer;
    long cloudDate=88,localSyncedDate=77;boolean holdDate;Long nextCloudDate;Consumer<Long> dateCallback;int fetches;
    void addCloudStatusObserver(Runnable r){observer=r;}void removeCloudStatusObserver(Runnable r){if(observer==r)observer=null;}
    long getCloudSyncedDate(){return cloudDate;}void fetchCloudSyncedDate(Consumer<Long> cb){fetches++;if(holdDate){dateCallback=cb;return;}if(nextCloudDate!=null){cloudDate=nextCloudDate;nextCloudDate=null;}cb.accept(cloudDate);}
    void setAutoSync(boolean value){autoSync=value;}void setIncludeApiKeys(boolean value){includeApiKeys=value;}
    static final long CLOUD_DATE_UNKNOWN=-2L,CLOUD_DATE_REPAIR_REQUIRED=-3L;
    static String formatSyncDate(long date){return "date="+date;}
    long getLocalSyncedDate(){return localSyncedDate;}
    String formatCloudBackupStatus(){return formatSyncDate(getCloudSyncedDate());}
    boolean isAutoSync(){return autoSync;}
    boolean isIncludeApiKeys(){return includeApiKeys;}
    static final String RESTORE_ROLLBACK_INCOMPLETE=CloudSettingsHelper.RESTORE_ROLLBACK_INCOMPLETE,
        RESTORE_APPLY_FAILED=CloudSettingsHelper.RESTORE_APPLY_FAILED,DELETE_INCOMPLETE=CloudSettingsHelper.DELETE_INCOMPLETE;
    static String getString(int r){return CloudLocalUiFixture.getString(r);}
    // LEGACY PRODUCTION
    }
}
class ModernBase {int currentAccount=UserConfig.selectedAccount;boolean isFinished,isFinishing,paused;public boolean onFragmentCreate(){return true;}public void onResume(){paused=false;}public void onBecomeFullyVisible(){}public void onFragmentDestroy(){isFinished=true;}}
enum CloudBackupState { AVAILABLE, NONE, INVALID, RESIDUAL, UNAVAILABLE, REPAIR_REQUIRED }
class CloudSettingsHelper {
    static final long CLOUD_DATE_UNKNOWN=-2L,CLOUD_DATE_REPAIR_REQUIRED=-3L;
    static final String RESTORE_ROLLBACK_INCOMPLETE="rollback",RESTORE_APPLY_FAILED="apply",DELETE_INCOMPLETE="partial";
}
class View {} class TextCheckCell extends View {boolean checked;void setChecked(boolean value){checked=value;}}
class FakeHelper {
    CloudBackupState remoteState;
    CloudBackupState getCloudBackupState(){
        if(remoteState!=null)return remoteState;
        long date=getCloudSyncedDate();
        if(date>0)return CloudBackupState.AVAILABLE;
        if(date==-1)return CloudBackupState.NONE;
        if(date==CloudSettingsHelper.CLOUD_DATE_REPAIR_REQUIRED)return CloudBackupState.REPAIR_REQUIRED;
        return CloudBackupState.UNAVAILABLE;
    }
    int calls,fetches;long cloudDate=88;Long nextCloudDate;boolean autoSync,includeApiKeys;Runnable observer;void addCloudStatusObserver(Runnable r){observer=r;}void removeCloudStatusObserver(Runnable r){if(observer==r)observer=null;}long getCloudSyncedDate(){return cloudDate;}void fetchCloudSyncedDate(Consumer<Long> cb){fetches++;if(nextCloudDate!=null){cloudDate=nextCloudDate;nextCloudDate=null;}cb.accept(cloudDate);}boolean isAutoSync(){return autoSync;}void setAutoSync(boolean value){autoSync=value;}boolean isIncludeApiKeys(){return includeApiKeys;}void setIncludeApiKeys(boolean value){includeApiKeys=value;}BiConsumer<Boolean,String> pending;void sync(BiConsumer<Boolean,String> cb){begin(cb);}void restore(BiConsumer<Boolean,String> cb){begin(cb);}void delete(BiConsumer<Boolean,String> cb){begin(cb);}void begin(BiConsumer<Boolean,String> cb){calls++;pending=cb;}void complete(boolean ok,String error){BiConsumer<Boolean,String> cb=pending;pending=null;if(cb==null)throw new AssertionError("missing operation");cb.accept(ok,error);}}
class UserConfig {static final int MAX_ACCOUNT_COUNT=2;static int selectedAccount=0;static long[] ids={101,202};static AccountSession[] sessions={new AccountSession(101),new AccountSession(202)};Object unacceptedTermsOfService;final int account;UserConfig(int a){account=a;}static UserConfig getInstance(int a){return new UserConfig(a);}long getClientUserId(){return ids[account];}boolean isClientActivated(){return getClientUserId()>0;}static final class AccountSession{final long userId;AccountSession(long uid){userId=uid;}}AccountSession getAccountSession(){return sessions[account];}boolean matchesAccountSession(AccountSession expected){return expected!=null&&expected.userId>0&&expected==sessions[account];}static void relogin(int a){sessions[a]=new AccountSession(ids[a]);}static void refreshProfile(int a){/* ordinary same-UID metadata update leaves auth instance */}}
class app {static class exteraless{static class badges{static class ClientAccess{static boolean isDenied(int a){return false;}}}}}
class Context {boolean finishing,destroyed;boolean isFinishing(){return finishing;}boolean isDestroyed(){return destroyed;}}
class Layout {Object last;Layout(Object last){this.last=last;}Object getLastFragment(){return last;}}
class BaseFragment {boolean isFinished,paused;final Context context=new Context();Context getParentActivity(){return context;}Theme.ResourcesProvider getResourceProvider(){return new Theme.ResourcesProvider();}int getCurrentAccount(){return 0;}boolean isPaused(){return paused;}AlertDialog showDialog(AlertDialog dialog,AlertDialog.Dismiss dismissed){dialog.dismissed=dismissed;dialog.show();return dialog;}}
class Theme {static class ResourcesProvider{}static final int key_featuredStickers_addButton=1,key_dialogTextGray3=2,key_dialogTextRed=3;static int getColor(int key,ResourcesProvider... provider){return key;}}
class Gravity {static final int START=0;}
class TypedValue{static final int COMPLEX_UNIT_DIP=0;}
class TextView {TextView(Context c){}void setGravity(int value){}void setTextSize(int unit,int size){}void setTextColor(int color){}}
class TextViewSwitcher {static TextViewSwitcher last;String text;TextViewSwitcher(Context c){last=this;}void setFactory(Supplier<TextView> factory){factory.get();}void setInAnimation(Context c,int animation){}void setOutAnimation(Context c,int animation){}void setText(CharSequence text,boolean... animated){this.text=text.toString();}}
class ButtonWithCounterView {static List<ButtonWithCounterView> buttons=new ArrayList<>();String text;boolean enabled=true,clickable=true;Consumer<Object> listener;ButtonWithCounterView(Context c,boolean prominent,Theme.ResourcesProvider provider){buttons.add(this);}ButtonWithCounterView setRound(){return this;}void setText(String text,boolean animate){this.text=text;}void setTextColor(int color){}void setEnabled(boolean enabled){this.enabled=enabled;}void setClickable(boolean clickable){this.clickable=clickable;}boolean isEnabled(){return enabled;}void setOnClickListener(Consumer<Object> l){listener=l;}void tap(){if(enabled&&clickable)listener.accept(this);}static ButtonWithCounterView find(int resource){for(ButtonWithCounterView button:buttons)if(button.text.equals(CloudLocalUiFixture.getString(resource)))return button;throw new AssertionError("missing button");}}
class LinearLayout {static final int VERTICAL=0;LinearLayout(Context c){}void setOrientation(int o){}void addView(Object view,Object params){}}
class LayoutHelper {static final int MATCH_PARENT=-1,WRAP_CONTENT=-2;static Object createLinear(int... params){return new Object();}}
class MiniCheckBoxCell {static List<MiniCheckBoxCell> cells=new ArrayList<>();String text;Consumer<Object> listener;MiniCheckBoxCell(Context c,int pad,Theme.ResourcesProvider provider){cells.add(this);}void setTextAndValueAndCheck(String t,String value,boolean checked){text=t;}void setOnClickListener(Consumer<Object> l){listener=l;}void setChecked(boolean value){}void tap(){listener.accept(this);}static MiniCheckBoxCell find(int resource){for(MiniCheckBoxCell cell:cells)if(cell.text.equals(CloudLocalUiFixture.getString(resource)))return cell;throw new AssertionError("missing toggle");}}
class AndroidUtilities {static boolean defer;static Queue<Runnable> tasks=new ArrayDeque<>();static CharSequence replaceTags(CharSequence text){return text;}static void runOnUIThread(Runnable task){if(defer)tasks.add(task);else task.run();}static void drain(){int count=0;while(!tasks.isEmpty()){if(++count>20)throw new AssertionError("status loop");tasks.remove().run();}}}
class LocaleController {static String formatString(int resource,Object... params){return String.format(java.util.Locale.US,CloudLocalUiFixture.getString(resource),params);}}
class Intent {Intent(Context c,Class<?> destination){}}
class LaunchActivity {}
class AppRestartHelper {static int calls;static void triggerRebirth(Context c,Intent intent){calls++;}}
class Bulletin {static class BulletinWindow{static Object make(Context c){return c;}}}
class BulletinFactory {static String last;static int shows;static BulletinFactory of(Object owner,Theme.ResourcesProvider... provider){return new BulletinFactory();}BulletinFactory createSimpleBulletin(int type,String... text){last=String.join("|",text);return this;}void show(){shows++;}}
class AlertDialog {interface Button{void onClick(Object dialog,int which);}interface Dismiss{void onDismiss(Object dialog);}static final int BUTTON_POSITIVE=-1;static AlertDialog mostRecent;boolean showing;CharSequence message;Button positive;Dismiss dismissed;boolean isShowing(){return showing;}void show(){showing=true;mostRecent=this;}void dismiss(){showing=false;if(dismissed!=null)dismissed.onDismiss(this);}void tapPositive(){positive.onClick(this,BUTTON_POSITIVE);dismiss();}static class Builder{final AlertDialog dialog=new AlertDialog();Builder(Context c,Theme.ResourcesProvider p){}Builder setTitle(String title){return this;}Builder setMessage(CharSequence message){dialog.message=message;return this;}Builder setTopImage(int image,int color){return this;}Builder setView(Object v){return this;}Builder setPositiveButton(String label,Button button){dialog.positive=button;return this;}Builder setNegativeButton(String label,Button button){return this;}Builder makeRed(int button){return this;}AlertDialog create(){return dialog;}AlertDialog show(){dialog.show();return dialog;}}}
class R {static class string {static final Map<Integer,String> text=new HashMap<>(); // RESOURCE_STUBS
} static class raw {static final int error=1,done=2,info=3;}static class anim{static final int alpha_in=1,alpha_out=2;}static class drawable{static final int cloud=1;}}
