import java.util.*;

/** Actual queued LaunchActivity cloud handoff methods with only platform/navigation fakes. */
public class CloudLaunchSessionFixture {
    boolean cloudOpenQueued,cloudOrdinaryIntent=true,isResumed=true,switchingAccount;
    int currentAccount=0;
    boolean finishing,destroyed,accessScreen,overlay,windowFocus=true;
    Dialog dialog;
    View termsOfServiceView,blockingUpdateView;
    PasscodeDialog passcodeDialog;
    final List<INavigationLayout> sheetFragmentsStack=new ArrayList<>();
    final INavigationLayout actionBarLayout=new INavigationLayout();
    INavigationLayout layersActionBarLayout,rightActionBarLayout;
    final MainTabsActivity main=new MainTabsActivity(actionBarLayout);
    CloudLaunchSessionFixture(){actionBarLayout.stack.add(main);}
    boolean isFinishing(){return finishing;}boolean isDestroyed(){return destroyed;}boolean hasWindowFocus(){return windowFocus;}
    boolean showingClientAccessScreen(){return accessScreen;}boolean hasVisibleOverlayPasscode(){return overlay;}Dialog getVisibleDialog(){return dialog;}
    // PRODUCTION

    static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
    static CloudLaunchSessionFixture reset(){UserConfig.selectedAccount=0;UserConfig.relogin();UserConfig.CONFIG.unacceptedTermsOfService=null;SharedConfig.appLocked=SharedConfig.isWaitingForPasscodeEnter=false;SharedConfig.pendingAppUpdate=null;ClientAccess.denied=false;PasscodeHelper.hidden=false;OnboardingState.reset();AndroidUtilities.tasks.clear();return new CloudLaunchSessionFixture();}
    static void queuedIdentity(){
        var host=reset();host.maybeOpenOnboardingCloud(host.main);check(host.cloudOpenQueued,"valid login capability queues handoff");
        UserConfig.relogin();AndroidUtilities.pump();check(OnboardingState.claims==0&&host.main.presents==0&&!host.cloudOpenQueued,"same UID relogin before posted task rejects old handoff");
        host=reset();host.maybeOpenOnboardingCloud(host.main);OnboardingState.token="replacement";AndroidUtilities.pump();check(OnboardingState.claims==0&&host.main.presents==0,"another durable capability cannot be consumed by old queued task");
        host=reset();UserConfig.AccountSession original=UserConfig.getInstance(0).getAccountSession();host.maybeOpenOnboardingCloud(host.main);UserConfig.refreshProfile();AndroidUtilities.pump();
        check(OnboardingState.claims==1&&host.main.presents==1&&host.main.presentedSession==original&&OnboardingState.finishes==1,"same session profile refresh opens exact captured session and consumes claim");
    }
    static void rejectedPresentation(){
        var host=reset();host.main.accept=false;host.maybeOpenOnboardingCloud(host.main);AndroidUtilities.pump();
        check(OnboardingState.claims==1&&OnboardingState.retries==1&&OnboardingState.finishes==0,"rejected navigation may retry only in bound session");
        host=reset();host.main.accept=false;host.main.onPresent=UserConfig::relogin;host.maybeOpenOnboardingCloud(host.main);AndroidUtilities.pump();
        check(OnboardingState.claims==1&&host.main.presents==1&&OnboardingState.retries==0&&OnboardingState.finishes==1,"relogin while presentation is rejected cancels old claim, never retries on fresh same UID");
        host=reset();OnboardingState.afterClaim=UserConfig::relogin;host.maybeOpenOnboardingCloud(host.main);AndroidUtilities.pump();
        check(OnboardingState.claims==1&&host.main.presents==0&&OnboardingState.finishes==1&&OnboardingState.retries==0,"session change immediately after claim cannot present old bound screen");
    }
    static void settingsHandoff(){
        var host=reset();var old=new MateriallessOnboardingActivity(host);UserConfig.relogin();
        check(!host.openCloudSettingsFromSetup(old)&&old.presents==0,"stale settings wizard cannot open fresh same-UID session");
        var fresh=new MateriallessOnboardingActivity(host);UserConfig.refreshProfile();
        check(host.openCloudSettingsFromSetup(fresh)&&fresh.presentedSession==fresh.session,"valid settings wizard passes exact pinned session into bound cloud screen");
    }
    static void settingsPreflight(){
        // Preflight and actual open must share the same route admission. The
        // former must not construct/present a screen or modify any wizard state.
        for (int i=0;i<33;i++) {
            var host=reset();var wizard=new MateriallessOnboardingActivity(host);
            switch(i){
                case 0 -> host.isResumed=false;
                case 1 -> wizard.paused=true;
                case 2 -> wizard.isFinished=true;
                case 3 -> wizard.removing=true;
                case 4 -> host.finishing=true;
                case 5 -> host.destroyed=true;
                case 6 -> host.switchingAccount=true;
                case 7 -> SharedConfig.appLocked=true;
                case 8 -> SharedConfig.isWaitingForPasscodeEnter=true;
                case 9 -> host.passcodeDialog=new PasscodeDialog();
                case 10 -> host.overlay=true;
                case 11 -> host.accessScreen=true;
                case 12 -> host.dialog=new Dialog();
                case 13 -> host.sheetFragmentsStack.add(new INavigationLayout());
                case 14 -> wizard.ownSheet=true;
                case 15 -> wizard.dialog=new Dialog();
                case 16 -> UserConfig.selectedAccount=1;
                case 17 -> UserConfig.relogin();
                case 18 -> ClientAccess.denied=true;
                case 19 -> PasscodeHelper.hidden=true;
                case 20 -> UserConfig.CONFIG.unacceptedTermsOfService=new Object();
                case 21 -> host.termsOfServiceView=new View();
                case 22 -> host.blockingUpdateView=new View();
                case 23 -> {SharedConfig.pendingAppUpdate=new SharedConfig.Pending();SharedConfig.pendingAppUpdate.can_not_skip=true;}
                case 24 -> wizard.nav.stack.add(new BaseFragment());
                case 25 -> wizard.nav.transition=true;
                case 26 -> wizard.nav.swipe=true;
                case 27 -> wizard.nav.preview=true;
                case 28 -> wizard.nav.view.visibility=View.GONE;
                case 29 -> {host.layersActionBarLayout=new INavigationLayout();host.layersActionBarLayout.stack.add(new BaseFragment());}
                case 30 -> wizard.globalSheet=true;
                case 31 -> wizard.account=1;
                case 32 -> host.currentAccount=1;
                default -> throw new AssertionError();
            }
            check(!host.openCloudSettingsFromSetup(wizard)&&wizard.presents==0,"known blocked setup route "+i+" cannot present");
            check(!host.canOpenCloudSettingsFromSetup(wizard)&&wizard.presents==0,"same known route rejected in pure preflight "+i);
        }
        var host=reset();var wizard=new MateriallessOnboardingActivity(host);
        check(!host.canOpenCloudSettingsFromSetup(null)&&!host.openCloudSettingsFromSetup(null),"null wizard safely rejected in both methods");
        check(!new CloudLaunchSessionFixture().canOpenCloudSettingsFromSetup(wizard),"different launcher rejected");
        check(host.canOpenCloudSettingsFromSetup(wizard)&&wizard.presents==0,"ordinary visible Settings wizard passes pure preflight");
        check(host.canOpenCloudSettingsFromSetup(wizard)&&wizard.presents==0&&wizard.nav.getLastFragment()==wizard,"repeated preflight never presents nor removes owner");
        check(host.openCloudSettingsFromSetup(wizard)&&wizard.presents==1&&wizard.nav.stack.contains(wizard),"ordinary Settings cloud opens and retains wizard for Back");
        host=reset();host.rightActionBarLayout=new INavigationLayout();wizard=new MateriallessOnboardingActivity(host,host.rightActionBarLayout);
        check(host.canOpenCloudSettingsFromSetup(wizard)&&wizard.presents==0,"visible managed right pane eligible");
        host.layersActionBarLayout=new INavigationLayout();host.layersActionBarLayout.view.visibility=View.GONE;host.layersActionBarLayout.stack.add(new BaseFragment());
        check(host.canOpenCloudSettingsFromSetup(wizard),"hidden retained modal does not occlude right pane");
        wizard.accept=false;wizard.redirect=host.layersActionBarLayout;
        check(host.openCloudSettingsFromSetup(wizard)&&wizard.presents==1&&wizard.presentedSession==wizard.session,"tablet delegate accepted destination despite false return");
        host=reset();host.layersActionBarLayout=new INavigationLayout();wizard=new MateriallessOnboardingActivity(host,host.layersActionBarLayout);
        check(host.canOpenCloudSettingsFromSetup(wizard)&&host.openCloudSettingsFromSetup(wizard),"visible modal wizard itself is legitimate owner");
        host=reset();wizard=new MateriallessOnboardingActivity(host,new INavigationLayout());
        check(!host.canOpenCloudSettingsFromSetup(wizard)&&!host.openCloudSettingsFromSetup(wizard)&&wizard.presents==0,"unmanaged navigation cannot admit cloud");
        host=reset();wizard=new MateriallessOnboardingActivity(host);wizard.accept=false;
        check(host.canOpenCloudSettingsFromSetup(wizard)&&!host.openCloudSettingsFromSetup(wizard)&&wizard.presents==1,"unforeseen navigation rejection remains reportable");
    }
    public static void main(String[] args){queuedIdentity();rejectedPresentation();settingsHandoff();settingsPreflight();System.out.println("Actual queued cloud launch/session and pure setup route parity scenarios passed");}
}
class UserConfig {
    static final int MAX_ACCOUNT_COUNT=4;
    static int selectedAccount=0; static AccountSession current=new AccountSession(101);static final UserConfig CONFIG=new UserConfig();
    static final class AccountSession{final long userId;AccountSession(long uid){userId=uid;}}
    Object unacceptedTermsOfService;static UserConfig getInstance(int a){return CONFIG;}AccountSession getAccountSession(){return current;}
    boolean matchesAccountSession(AccountSession expected){return expected!=null&&expected==current&&expected.userId>0;}long getClientUserId(){return current.userId;}boolean isClientActivated(){return current.userId>0;}
    static void relogin(){current=new AccountSession(101);}static void refreshProfile(){}
}
class OnboardingState {
    static String token;static boolean claimed;static int claims,finishes,retries;static Runnable afterClaim;
    static void reset(){token="login-capability";claimed=false;claims=finishes=retries=0;afterClaim=null;}
    static String boundCloudToken(CloudLaunchSessionFixture host,int account,long user){return !claimed&&account==0&&user==101?token:null;}
    static boolean claimCloud(CloudLaunchSessionFixture host,String requested,int account,long user){if(!requested.equals(boundCloudToken(host,account,user)))return false;claims++;claimed=true;if(afterClaim!=null)afterClaim.run();return true;}
    static void retryRejectedCloud(CloudLaunchSessionFixture host,String requested,int account,long user){if(requested.equals(token)&&claimed){retries++;claimed=false;}}
    static void finishCloudClaim(CloudLaunchSessionFixture host,String requested){if(requested.equals(token)&&claimed){finishes++;token=null;claimed=false;}}
}
class AndroidUtilities {static Queue<Runnable> tasks=new ArrayDeque<>();static void runOnUIThread(Runnable task){tasks.add(task);}static void pump(){while(!tasks.isEmpty())tasks.remove().run();}}
class FileLog{static void e(Throwable error){throw new AssertionError(error);}}
class Dialog{boolean isShowing(){return true;}}
class View{static final int VISIBLE=0,GONE=8;int visibility=VISIBLE;int getVisibility(){return visibility;}}
class PasscodeDialog{final View passcodeView=new View();}
class SharedConfig{static boolean appLocked,isWaitingForPasscodeEnter;static Pending pendingAppUpdate;static class Pending{boolean can_not_skip;}}
class ClientAccess{static boolean denied;static boolean isDenied(int a){return denied;}}
class PasscodeHelper{static boolean hidden;static boolean isAccountHidden(int a){return hidden;}}
class INavigationLayout{final List<BaseFragment> stack=new ArrayList<>();final View view=new View();boolean transition,swipe,preview;
    List<BaseFragment> getFragmentStack(){return stack;} BaseFragment getLastFragment(){return stack.isEmpty()?null:stack.get(stack.size()-1);}
    View getView(){return view;} boolean checkTransitionAnimation(){return transition;} boolean isTransitionAnimationInProgress(){return transition;} boolean isSwipeInProgress(){return swipe;} boolean isInPreviewMode(){return preview;}}
class BaseFragment{boolean isFinished,paused,removing,ownSheet,globalSheet;Dialog dialog;int account;
    boolean isPaused(){return paused;} boolean isRemovingFromStack(){return removing;}
    boolean hasShownSheet(){return ownSheet;} static boolean hasSheets(BaseFragment f){return f.globalSheet;}
    Dialog getVisibleDialog(){return dialog;} int getCurrentAccount(){return account;}
    CloudLaunchSessionFixture getParentActivity(){return null;} INavigationLayout getParentLayout(){return null;}}
class MainTabsActivity extends BaseFragment {final INavigationLayout nav;boolean accept=true;int presents;Runnable onPresent;UserConfig.AccountSession presentedSession;MainTabsActivity(INavigationLayout nav){this.nav=nav;}BaseFragment getCurrentVisibleFragment(){return null;}boolean isLastFragment(){return true;}boolean presentFragment(app.exteraless.settings.OpenExteraCloudActivity cloud){presents++;presentedSession=cloud.session;if(onPresent!=null)onPresent.run();if(accept){cloud.nav=nav;nav.stack.add(cloud);}return accept;}}
class MateriallessOnboardingActivity extends BaseFragment{final CloudLaunchSessionFixture owner;final UserConfig.AccountSession session;final INavigationLayout nav;boolean accept=true;INavigationLayout redirect;UserConfig.AccountSession presentedSession;int presents;
    MateriallessOnboardingActivity(CloudLaunchSessionFixture owner){this(owner,owner.actionBarLayout);}
    MateriallessOnboardingActivity(CloudLaunchSessionFixture owner,INavigationLayout nav){this.owner=owner;this.nav=nav;session=UserConfig.getInstance(0).getAccountSession();nav.stack.add(this);}
    CloudLaunchSessionFixture getParentActivity(){return owner;} INavigationLayout getParentLayout(){return nav;}
    UserConfig.AccountSession getCloudSetupSession(){return UserConfig.getInstance(0).matchesAccountSession(session)?session:null;}
    boolean presentFragment(app.exteraless.settings.OpenExteraCloudActivity cloud){presents++;presentedSession=cloud.session;if(accept||redirect!=null){cloud.nav=redirect!=null?redirect:nav;cloud.nav.stack.add(cloud);}return accept;}}
class app{static class exteraless{static class settings{static class OpenExteraCloudActivity extends BaseFragment{final int account;final UserConfig.AccountSession session;INavigationLayout nav;OpenExteraCloudActivity(int account,UserConfig.AccountSession session){this.account=account;this.session=session;}INavigationLayout getParentLayout(){return nav;}}}}}
