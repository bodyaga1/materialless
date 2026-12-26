package app.exteraless.onboarding;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Process-local authorization of a single user-selected migration picker. Main/UI thread only. */
public final class OnboardingPickerOrigin {
    // Older versions issued 27101..27356 with an unconfirmed rotating cursor.
    // Always consume that range, but never issue another legacy request code.
    private static final int LEGACY_FIRST = 27101;
    private static final int REQUEST_FIRST = 27357;
    private static final int REQUEST_LAST = 27999;
    private static final String REQUEST_PREFS = "materialless_plugin_migration";
    private static final String NEXT_REQUEST = "next_picker_v2";
    private static int nextRequestCode = REQUEST_FIRST;
    private static int issuedRequests;
    private static final Map<Integer, OnboardingPickerOrigin> pendingRequests = new HashMap<>();

    /** Implemented only by the actual navigation Activities that route results. */
    public interface Host {
        boolean allowsOnboardingPickerResult(BaseFragment owner);
    }

    private final WeakReference<MateriallessOnboardingActivity> fragment;
    private final WeakReference<Activity> activity;
    private final int account;
    private final int selectedAccount;
    private final UserConfig.AccountSession accountSession;
    private final UserConfig.AccountSession selectedSession;
    private int requestCode = -1;
    private boolean dispatching;
    private boolean abandoned;

    public OnboardingPickerOrigin(MateriallessOnboardingActivity fragment) {
        this.fragment = new WeakReference<>(fragment);
        this.activity = new WeakReference<>(fragment.getParentActivity());
        this.account = fragment.getCurrentAccount();
        this.selectedAccount = UserConfig.selectedAccount;
        this.accountSession = captureSession(account);
        this.selectedSession = account == selectedAccount ? accountSession : captureSession(selectedAccount);
    }

    private static UserConfig.AccountSession captureSession(int account) {
        return account >= 0 && account < UserConfig.MAX_ACCOUNT_COUNT
                ? UserConfig.getInstance(account).getAccountSession() : null;
    }

    private static boolean matchesSession(int account, UserConfig.AccountSession expected) {
        if (expected == null || account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT) return false;
        UserConfig config = UserConfig.getInstance(account);
        // Pre-login device migration has UID zero, but a recycled inactive
        // slot is not interchangeable with the original session object.
        return expected.userId == 0L
                ? config.getAccountSession() == expected && config.getClientUserId() == 0L
                : config.matchesAccountSession(expected);
    }

    /** Consume old and new reserved results before generic fragment dispatch. */
    public static boolean isPickerRequest(int code) {
        return code >= LEGACY_FIRST && code <= REQUEST_LAST;
    }

    private static boolean isIssuedRequest(int code) {
        return code >= REQUEST_FIRST && code <= REQUEST_LAST;
    }

    /** Reserve and durably advance before launching; never reuse in this process. */
    public int registerRequest() {
        Activity source = currentActivity();
        if (source == null || requestCode != -1 || issuedRequests >= REQUEST_LAST - REQUEST_FIRST + 1) return -1;
        try {
            SharedPreferences prefs = source.getApplicationContext().getSharedPreferences(REQUEST_PREFS, Context.MODE_PRIVATE);
            if (issuedRequests == 0) {
                int saved = prefs.getInt(NEXT_REQUEST, REQUEST_FIRST);
                if (!isIssuedRequest(saved)) return -1;
                nextRequestCode = saved;
            }
            int code = nextRequestCode;
            int next = code == REQUEST_LAST ? REQUEST_FIRST : code + 1;
            if (!prefs.edit().putInt(NEXT_REQUEST, next).commit()) return -1;
            nextRequestCode = next;
            issuedRequests++;
            requestCode = code;
            pendingRequests.put(code, this);
            return code;
        } catch (RuntimeException ignored) {
            return -1;
        }
    }

    public boolean matchesRequest(int code) {
        return isIssuedRequest(requestCode) && requestCode == code;
    }

    /** Result handlers accept only the registry's one-shot dispatch, not a direct replay. */
    public boolean matchesDispatchedResult(int code) {
        return dispatching && matchesRequest(code);
    }

    /** Destruction-induced cancellation is not a user cancel. */
    public boolean wasAbandoned() {
        return abandoned;
    }

    public void releaseRequest() {
        if (pendingRequests.get(requestCode) == this) pendingRequests.remove(requestCode);
        requestCode = -1;
    }

    public static boolean dispatchActivityResult(Activity activity, int code, int resultCode, Intent data) {
        if (!isPickerRequest(code)) return false;
        OnboardingPickerOrigin origin = pendingRequests.get(code);
        // A replaced host or old legacy request must not be assigned to any
        // other wizard, even if it is now at the migration page.
        if (activity == null || origin == null || origin.activity.get() != activity) return true;
        pendingRequests.remove(code);
        origin.deliverResult(code, resultCode, data);
        return true;
    }

    /** No authorization transfer between Activity instances, including recreation. */
    public static void onActivityDestroyed(Activity activity) {
        ArrayList<OnboardingPickerOrigin> retired = new ArrayList<>();
        Iterator<OnboardingPickerOrigin> iterator = pendingRequests.values().iterator();
        while (iterator.hasNext()) {
            OnboardingPickerOrigin origin = iterator.next();
            Activity source = origin.activity.get();
            if (source == null || source == activity) {
                iterator.remove();
                origin.abandoned = true;
                retired.add(origin);
            }
        }
        for (OnboardingPickerOrigin origin : retired) {
            origin.deliverResult(origin.requestCode, Activity.RESULT_CANCELED, null);
        }
    }

    private void deliverResult(int code, int resultCode, Intent data) {
        dispatching = true;
        try {
            MateriallessOnboardingActivity owner = fragment.get();
            if (owner != null && !owner.isFinished) {
                // A hidden retained owner still consumes its pending ticket.
                // Its currentActivity check will prohibit importing stale data.
                owner.onActivityResultFragment(code, resultCode, data);
            }
        } finally {
            dispatching = false;
            releaseRequest();
        }
    }

    public MateriallessOnboardingActivity currentFragment() {
        MateriallessOnboardingActivity owner = fragment.get();
        Activity source = activity.get();
        // Android can dispatch the picker result before Activity.onResume.
        // Guard navigation/session ownership rather than the paused flag.
        if (abandoned || owner == null || owner.isFinished || owner.isRemovingFromStack()
                || !owner.isLastFragment() || source == null || source.isFinishing() || source.isDestroyed()
                || owner.getParentActivity() != source || owner.getCurrentAccount() != account
                || account != selectedAccount || UserConfig.selectedAccount != selectedAccount
                || !matchesSession(account, accountSession)
                || !matchesSession(selectedAccount, selectedSession) || !(source instanceof Host)) {
            return null;
        }
        try {
            return ((Host) source).allowsOnboardingPickerResult(owner) ? owner : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    public Activity currentActivity() {
        MateriallessOnboardingActivity owner = currentFragment();
        return owner == null ? null : owner.getParentActivity();
    }
}
