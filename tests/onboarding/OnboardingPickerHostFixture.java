import java.util.ArrayList;
import java.util.List;

/** Synthetic navigation, account and window boundaries; no Android or plugin execution. */
public final class OnboardingPickerHostFixture {
    private static int assertions;

    private static void expect(boolean actual, boolean expected, String label) {
        if (actual != expected) {
            throw new AssertionError(label + ": actual=" + actual + ", expected=" + expected);
        }
        assertions++;
    }

    public static void main(String[] args) {
        LaunchActivity launch = new LaunchActivity();
        BaseFragment owner = new BaseFragment(launch, launch.actionBarLayout);
        expect(launch.allowsOnboardingPickerResult(owner), true, "first-run inactive eligible, no onResume");
        owner.paused = true;
        expect(launch.allowsOnboardingPickerResult(owner), true, "paused owner result before resume");
        owner.nav = launch.rightActionBarLayout;
        owner.nav.top = owner;
        expect(launch.allowsOnboardingPickerResult(owner), true, "right pane visible");
        launch.actionBarLayout.top = new BaseFragment(launch, launch.actionBarLayout);
        expect(launch.allowsOnboardingPickerResult(owner), true, "other pane distinct visible owner");
        BaseFragment modal = new BaseFragment(launch, launch.layersActionBarLayout);
        expect(launch.allowsOnboardingPickerResult(owner), false, "other visible layer occludes right");
        expect(launch.allowsOnboardingPickerResult(modal), true, "visible layer owner");
        launch.layersActionBarLayout.view.visibility = View.GONE;
        expect(launch.allowsOnboardingPickerResult(owner), true, "hidden retained layer not blocking");
        expect(launch.allowsOnboardingPickerResult(modal), false, "hidden layer owner rejected");
        launch.layersActionBarLayout.view.visibility = View.VISIBLE;

        INavigationLayout sheet = new INavigationLayout();
        BaseFragment sheetOwner = new BaseFragment(launch, sheet);
        launch.sheetFragmentsStack.add(sheet);
        expect(launch.allowsOnboardingPickerResult(modal), false, "sheet occludes modal");
        expect(launch.allowsOnboardingPickerResult(sheetOwner), true, "top sheet owner");
        INavigationLayout newerSheet = new INavigationLayout();
        BaseFragment newerOwner = new BaseFragment(launch, newerSheet);
        launch.sheetFragmentsStack.add(newerSheet);
        expect(launch.allowsOnboardingPickerResult(sheetOwner), false, "superseded sheet");
        expect(launch.allowsOnboardingPickerResult(newerOwner), true, "topmost actual sheet");
        launch.sheetFragmentsStack.clear();
        launch.layersActionBarLayout.top = null;
        owner.nav = new INavigationLayout();
        owner.nav.top = owner;
        expect(launch.allowsOnboardingPickerResult(owner), false, "unmanaged nav");
        owner.nav = launch.actionBarLayout;
        owner.nav.top = owner;

        for (int i = 0; i < 20; i++) {
            switch (i) {
                case 0 -> owner.isFinished = true;
                case 1 -> owner.removing = true;
                case 2 -> owner.parent = new Activity();
                case 3 -> launch.finishing = true;
                case 4 -> launch.destroyed = true;
                case 5 -> SharedConfig.appLocked = true;
                case 6 -> SharedConfig.isWaitingForPasscodeEnter = true;
                case 7 -> launch.switchingAccount = true;
                case 8 -> launch.accessScreen = true;
                case 9 -> launch.dialog = new Dialog();
                case 10 -> launch.passcodeDialog = new PasscodeViewDialog();
                case 11 -> launch.overlay = true;
                case 12 -> launch.termsOfServiceView = new View();
                case 13 -> launch.blockingUpdateView = new View();
                case 14 -> SharedConfig.pendingAppUpdate = new Update();
                case 15 -> owner.sheet = true;
                case 16 -> owner.dialog = new Dialog();
                case 17 -> UserConfig.selectedAccount = 1;
                case 18 -> ClientAccess.denied = 0;
                case 19 -> UserConfig.getInstance(0).unacceptedTermsOfService = new Object();
                default -> throw new AssertionError();
            }
            expect(launch.allowsOnboardingPickerResult(owner), false, "launch guard " + i);
            owner.isFinished = owner.removing = false;
            owner.parent = launch;
            launch.finishing = launch.destroyed = false;
            SharedConfig.appLocked = SharedConfig.isWaitingForPasscodeEnter = false;
            launch.switchingAccount = launch.accessScreen = launch.overlay = false;
            launch.dialog = null;
            launch.passcodeDialog = null;
            launch.termsOfServiceView = launch.blockingUpdateView = null;
            SharedConfig.pendingAppUpdate = null;
            owner.sheet = false;
            owner.dialog = null;
            UserConfig.selectedAccount = 0;
            ClientAccess.denied = -1;
            UserConfig.getInstance(0).unacceptedTermsOfService = null;
        }

        for (int i = 0; i < 5; i++) {
            switch (i) {
                case 0 -> owner.nav.top = null;
                case 1 -> owner.nav.view.visibility = View.GONE;
                case 2 -> owner.nav.transition = true;
                case 3 -> owner.nav.swipe = true;
                case 4 -> owner.nav.preview = true;
                default -> throw new AssertionError();
            }
            expect(launch.allowsOnboardingPickerResult(owner), false, "navigation guard " + i);
            owner.nav.top = owner;
            owner.nav.view.visibility = View.VISIBLE;
            owner.nav.transition = owner.nav.swipe = owner.nav.preview = false;
        }
        launch.currentAccount = 1;
        expect(launch.allowsOnboardingPickerResult(owner), false, "host account differs");
        launch.currentAccount = 0;
        expect(launch.allowsOnboardingPickerResult(owner), true, "launch normal again");

        BubbleActivity bubble = new BubbleActivity();
        BaseFragment b = new BaseFragment(bubble, bubble.actionBarLayout);
        expect(bubble.allowsOnboardingPickerResult(b), false, "bubble inactive account cannot be host");
        UserConfig.getInstance(0).active = true;
        b.paused = true;
        expect(bubble.allowsOnboardingPickerResult(b), true, "bubble exact active owner even paused");
        bubble.currentAccount = 1;
        UserConfig.getInstance(1).active = true;
        expect(bubble.allowsOnboardingPickerResult(b), false, "nonselected bubble host mismatch");
        bubble.currentAccount = 0;
        UserConfig.selectedAccount = 1;
        expect(bubble.allowsOnboardingPickerResult(b), false, "selected changed");
        UserConfig.selectedAccount = 0;
        b.nav = new INavigationLayout();
        b.nav.top = b;
        expect(bubble.allowsOnboardingPickerResult(b), false, "bubble unmanaged nav");
        b.nav = bubble.actionBarLayout;
        b.nav.top = b;
        bubble.passcodeView = new View();
        expect(bubble.allowsOnboardingPickerResult(b), false, "bubble passcode");
        bubble.passcodeView = null;
        ClientAccess.denied = 0;
        expect(bubble.allowsOnboardingPickerResult(b), false, "bubble denied access");
        ClientAccess.denied = -1;
        bubble.finished = true;
        expect(bubble.allowsOnboardingPickerResult(b), false, "bubble finished");
        bubble.finished = false;
        expect(bubble.allowsOnboardingPickerResult(b), true, "bubble normal again");

        ExternalActionActivity external = new ExternalActionActivity();
        BaseFragment e = new BaseFragment(external, external.actionBarLayout);
        e.paused = true;
        expect(external.allowsOnboardingPickerResult(e), true, "external normal even paused");
        BaseFragment em = new BaseFragment(external, external.layersActionBarLayout);
        expect(external.allowsOnboardingPickerResult(e), false, "external other modal occludes main");
        expect(external.allowsOnboardingPickerResult(em), true, "external modal actual owner");
        external.layersActionBarLayout.view.visibility = View.GONE;
        expect(external.allowsOnboardingPickerResult(e), true, "external hidden modal not blocking");
        expect(external.allowsOnboardingPickerResult(em), false, "external hidden modal cannot admit");
        external.passcodeView = new View();
        expect(external.allowsOnboardingPickerResult(e), false, "external passcode");
        external.passcodeView = null;
        UserConfig.selectedAccount = 1;
        expect(external.allowsOnboardingPickerResult(e), false, "external selected change");
        UserConfig.selectedAccount = 0;
        ClientAccess.denied = 0;
        expect(external.allowsOnboardingPickerResult(e), false, "external access denied");
        ClientAccess.denied = -1;
        external.finished = true;
        expect(external.allowsOnboardingPickerResult(e), false, "external finished");
        external.finished = false;
        expect(external.allowsOnboardingPickerResult(e), true, "external normal again");

        System.out.println("PASS " + assertions + " exact host guard assertions");
    }

    private static class View {
        static final int VISIBLE = 0, GONE = 8;
        int visibility = VISIBLE;
        int getVisibility() { return visibility; }
    }

    private static class Activity {
        boolean finishing, destroyed;
        boolean isFinishing() { return finishing; }
        boolean isDestroyed() { return destroyed; }
    }

    private static class Dialog {
        boolean isShowing() { return true; }
    }

    private static class Update {
        boolean can_not_skip = true;
    }

    private static class SharedConfig {
        static boolean appLocked, isWaitingForPasscodeEnter;
        static Update pendingAppUpdate;
    }

    private static class UserConfig {
        static final int MAX_ACCOUNT_COUNT = 4;
        static int selectedAccount;
        static final UserConfig[] ALL = {new UserConfig(), new UserConfig(), new UserConfig(), new UserConfig()};
        boolean active;
        Object unacceptedTermsOfService;
        static UserConfig getInstance(int a) { return ALL[a]; }
        static boolean isValidAccount(int a) { return a >= 0 && a < MAX_ACCOUNT_COUNT && ALL[a].active; }
    }

    private static class ClientAccess {
        static int denied = -1;
        static boolean isDenied(int a) { return denied == a; }
    }

    // Preserve the actual fully qualified call in Bubble/External source.
    private static class app {
        static class exteraless {
            static class badges {
                static class ClientAccess {
                    static boolean isDenied(int a) { return OnboardingPickerHostFixture.ClientAccess.isDenied(a); }
                }
            }
        }
    }

    private static class BaseFragment {
        Activity parent;
        INavigationLayout nav;
        boolean isFinished, removing, paused, sheet;
        Dialog dialog;
        int account;
        BaseFragment(Activity a, INavigationLayout n) { parent = a; nav = n; n.top = this; }
        Activity getParentActivity() { return parent; }
        boolean isRemovingFromStack() { return removing; }
        INavigationLayout getParentLayout() { return nav; }
        static boolean hasSheets(BaseFragment b) { return b.sheet; }
        Dialog getVisibleDialog() { return dialog; }
        int getCurrentAccount() { return account; }
    }

    private static class INavigationLayout {
        BaseFragment top;
        View view = new View();
        boolean transition, swipe, preview;
        BaseFragment getLastFragment() { return top; }
        View getView() { return view; }
        List<BaseFragment> getFragmentStack() { return top == null ? List.of() : List.of(top); }
        boolean isTransitionAnimationInProgress() { return transition; }
        boolean isSwipeInProgress() { return swipe; }
        boolean isInPreviewMode() { return preview; }
    }

    private static class PasscodeViewDialog {
        View passcodeView = new View();
    }

    private static class LaunchActivity extends Activity {
        boolean switchingAccount, accessScreen, overlay;
        Dialog dialog;
        PasscodeViewDialog passcodeDialog;
        View termsOfServiceView, blockingUpdateView;
        int currentAccount;
        INavigationLayout actionBarLayout = new INavigationLayout(),
                rightActionBarLayout = new INavigationLayout(), layersActionBarLayout = new INavigationLayout();
        ArrayList<INavigationLayout> sheetFragmentsStack = new ArrayList<>();
        boolean showingClientAccessScreen() { return accessScreen; }
        Dialog getVisibleDialog() { return dialog; }
        boolean hasVisibleOverlayPasscode() { return overlay; }
        //PRODUCTION_LAUNCH
    }

    private static class BubbleActivity extends Activity {
        boolean finished;
        View passcodeView;
        int currentAccount;
        INavigationLayout actionBarLayout = new INavigationLayout();
        //PRODUCTION_BUBBLE
    }

    private static class ExternalActionActivity extends Activity {
        boolean finished;
        View passcodeView;
        INavigationLayout actionBarLayout = new INavigationLayout(), layersActionBarLayout = new INavigationLayout();
        //PRODUCTION_EXTERNAL
    }
}
