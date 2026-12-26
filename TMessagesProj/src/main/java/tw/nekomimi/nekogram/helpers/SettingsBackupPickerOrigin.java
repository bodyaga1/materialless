package tw.nekomimi.nekogram.helpers;

import android.app.Activity;
import android.content.Intent;
import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** A process-local picker ticket. Only used on the UI thread. */
public final class SettingsBackupPickerOrigin<F extends BaseFragment> {
    // Reserved separately from the onboarding, wallet and ordinary fragment
    // request codes. Do not reuse a ticket in this process, even on cancellation.
    private static final int REQUEST_FIRST = 28000;
    private static final int REQUEST_LAST = 30999;
    private static final String REQUEST_PREFS = "settings_backup_picker_requests";
    private static int nextRequestCode = REQUEST_FIRST;
    private static int issuedRequests;
    private static final Map<Integer, SettingsBackupPickerOrigin<?>> pendingRequests = new HashMap<>();
    private int requestCode = -1;
    private final WeakReference<F> fragment;
    private final WeakReference<Activity> activity;
    private final int account = UserConfig.selectedAccount;
    private final UserConfig.AccountSession session = UserConfig.getInstance(account).getAccountSession();
    private final long accountGeneration = MediaDataController.getInstance(account).getFaveStickerImportGeneration();

    public SettingsBackupPickerOrigin(F fragment) {
        this.fragment = new WeakReference<>(fragment);
        this.activity = new WeakReference<>(fragment.getParentActivity());
    }

    /** Register before opening the system picker. All registry access is on main. */
    public int registerRequest() {
        Activity source = currentActivity();
        if (requestCode != -1 || source == null || issuedRequests >= REQUEST_LAST - REQUEST_FIRST + 1) return -1;
        try {
            SharedPreferences prefs = source.getApplicationContext().getSharedPreferences(REQUEST_PREFS, Context.MODE_PRIVATE);
            if (issuedRequests == 0) {
                int saved = prefs.getInt("next_request", REQUEST_FIRST);
                nextRequestCode = isPickerRequest(saved) ? saved : REQUEST_FIRST;
            }
            int code = nextRequestCode;
            int next = code == REQUEST_LAST ? REQUEST_FIRST : code + 1;
            // Store only the next request number. Advance it durably before
            // launching so an old result after process death is not the next ticket.
            if (!prefs.edit().putInt("next_request", next).commit()) return -1;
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
        return requestCode >= REQUEST_FIRST && requestCode == code;
    }

    public void releaseRequest() {
        if (pendingRequests.get(requestCode) == this) pendingRequests.remove(requestCode);
        requestCode = -1;
    }

    public static boolean isPickerRequest(int code) {
        return code >= REQUEST_FIRST && code <= REQUEST_LAST;
    }

    /** LaunchActivity calls this before its top-fragment result dispatch. */
    public static boolean dispatchActivityResult(Activity activity, int code, int resultCode, Intent data) {
        if (!isPickerRequest(code)) return false;
        SettingsBackupPickerOrigin<?> origin = pendingRequests.get(code);
        // Results from a replaced Activity or process must not be re-routed to
        // an unrelated current fragment. Never consume a different Activity's ticket.
        if (origin == null || origin.activity.get() != activity) return true;
        pendingRequests.remove(code);
        origin.deliverResult(code, resultCode, data);
        return true;
    }

    /** Retire abandoned tickets when their host is destroyed, even if a fragment is retained. */
    public static void onActivityDestroyed(Activity activity) {
        ArrayList<SettingsBackupPickerOrigin<?>> retired = new ArrayList<>();
        Iterator<SettingsBackupPickerOrigin<?>> iterator = pendingRequests.values().iterator();
        while (iterator.hasNext()) {
            SettingsBackupPickerOrigin<?> origin = iterator.next();
            Activity source = origin.activity.get();
            if (source == null || source == activity) {
                iterator.remove();
                retired.add(origin);
            }
        }
        for (SettingsBackupPickerOrigin<?> origin : retired) {
            origin.deliverResult(origin.requestCode, Activity.RESULT_CANCELED, null);
        }
    }

    private void deliverResult(int code, int resultCode, Intent data) {
        try {
            BaseFragment owner = fragment.get();
            if (owner != null && !owner.isFinished) {
                // Even a hidden retained owner must consume its pending ticket.
                // Its usual currentActivity() check prevents any stale import.
                owner.onActivityResultFragment(code, resultCode, data);
            }
        } finally {
            releaseRequest();
        }
    }

    public F currentFragment() {
        F owner = fragment.get();
        Activity source = activity.get();
        // Activity results can arrive before onResume. Check ownership, not isPaused().
        if (owner == null || owner.isFinished || owner.isRemovingFromStack() || !owner.isLastFragment()
                || source == null || source.isFinishing() || source.isDestroyed()
                || owner.getParentActivity() != source || owner.getCurrentAccount() != account
                || account != UserConfig.selectedAccount || session == null) {
            return null;
        }
        UserConfig config = UserConfig.getInstance(account);
        boolean same = session.userId == 0L
                ? config.getAccountSession() == session && config.getClientUserId() == 0L
                : config.matchesAccountSession(session);
        return same && accountGeneration == MediaDataController.getInstance(account).getFaveStickerImportGeneration()
                ? owner : null;
    }

    public Activity currentActivity() {
        F owner = currentFragment();
        return owner == null ? null : owner.getParentActivity();
    }
}
