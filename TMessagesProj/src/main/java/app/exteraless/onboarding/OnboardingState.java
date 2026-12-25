package app.exteraless.onboarding;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;

/** Install-wide welcome state. A completed welcome never resets on account logout or app update. */
public final class OnboardingState {
    private static final String PREFERENCES = "materialless_onboarding";
    private static final String STARTED = "started";
    private static final String COMPLETED = "completed";
    // A one-time auth handoff before the first account is activated. Do not revive the
    // old intro if the user backgrounds or force-stops the app on the phone-number screen.
    private static final String LOGIN_PENDING = "login_pending";
    private static final String CLOUD_TOKEN = "cloud_token";
    private static final String CLOUD_ACCOUNT = "cloud_account";
    private static final String CLOUD_USER = "cloud_user";
    private static final String CLOUD_CLAIMED = "cloud_claimed";

    private OnboardingState() {
    }

    /** Pure decision, kept separate for host-side regression checks. */
    public static boolean shouldShow(boolean completed, boolean started, boolean freshInstall,
                                     boolean ordinaryLaunch, int activatedAccounts, boolean loginInProgress) {
        return !completed && (started || freshInstall) && ordinaryLaunch
                && activatedAccounts == 0 && !loginInProgress;
    }

    static boolean isFreshInstall(long firstInstallTime, long lastUpdateTime) {
        // Old installations without a completion flag are not new installations.
        return firstInstallTime > 0 && firstInstallTime == lastUpdateTime;
    }

    static boolean isOrdinaryLaunch(boolean started, String action, boolean hasData) {
        // LaunchActivity clears its processed Intent action. Allow a pending welcome
        // to resume on recreation, but never intercept explicit links or shares.
        return !hasData && (Intent.ACTION_MAIN.equals(action) || (started && action == null));
    }

    static boolean hasIntentPayload(Intent intent) {
        return intent != null && (intent.getData() != null || intent.getClipData() != null
                || intent.getExtras() != null && !intent.getExtras().isEmpty());
    }

    private static SharedPreferences preferences(Context context) {
        // Separate from account settings and SharedConfig, which are cleared on logout.
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    private static boolean isFreshInstall(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return isFreshInstall(info.firstInstallTime, info.lastUpdateTime);
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    /**
     * Called only after LaunchActivity has checked for a saved in-progress login.
     * Fail closed for unknown installation metadata so an upgrade cannot surprise a user.
     */
    public static boolean tryStart(Context context, Intent intent) {
        SharedPreferences prefs = preferences(context);
        if (prefs.getBoolean(COMPLETED, false)) {
            return false;
        }
        int activated = UserConfig.getActivatedAccountsCount();
        if (activated != 0) {
            complete(context);
            return false;
        }
        boolean started = prefs.getBoolean(STARTED, false);
        boolean ordinaryLaunch = isOrdinaryLaunch(started,
                intent == null ? null : intent.getAction(),
                hasIntentPayload(intent));
        if (!ordinaryLaunch) {
            return false;
        }
        if (!shouldShow(false, started, !started && isFreshInstall(context),
                ordinaryLaunch, activated, false)) {
            return false;
        }
        if (!started) {
            // Remember a pending welcome across process death, even if an app update
            // occurs before the user finishes. Completion is written only on exit.
            if (!prefs.edit().putBoolean(STARTED, true).commit()) {
                FileLog.e("Unable to persist the pending materialless welcome");
            }
        }
        return true;
    }

    static boolean shouldResumeLogin(boolean completed, boolean pendingLogin, boolean ordinaryLaunch,
                                     int activatedAccounts) {
        return completed && pendingLogin && ordinaryLaunch && activatedAccounts == 0;
    }

    /** Called after checking LoginActivity's own saved state; deep links keep their original path. */
    public static boolean tryResumeLogin(Context context, Intent intent) {
        if (intent == null) return false;
        SharedPreferences prefs = preferences(context);
        return shouldResumeLogin(prefs.getBoolean(COMPLETED, false), prefs.getBoolean(LOGIN_PENDING, false),
                isOrdinaryLaunch(true, intent.getAction(), hasIntentPayload(intent)),
                UserConfig.getActivatedAccountsCount());
    }

    /** Match the original intro's non-blocking network preparation for both direct entry and resume. */
    public static void prepareLogin(int account) {
        ConnectionsManager.getInstance(account).updateDcSettings();
        LocaleController.getInstance().loadRemoteLanguages(account);
    }

    /** User chose normal phone login directly from the welcome; retain that route until authentication. */
    public static void completeToLogin(Context context) {
        persistCompletion(context, true, false);
    }

    /** Explicit cloud choice is committed only after the normal login fragment was accepted. */
    public static boolean completeToCloudLogin(Context context, int account, String token) {
        if (context == null || token == null || UserConfig.getActivatedAccountsCount() != 0
                || account != UserConfig.selectedAccount) return false;
        return preferences(context).edit().putBoolean(COMPLETED, true).remove(STARTED)
                .putBoolean(LOGIN_PENDING, true).putString(CLOUD_TOKEN, token)
                .putInt(CLOUD_ACCOUNT, account).remove(CLOUD_USER).remove(CLOUD_CLAIMED).commit();
    }

    /** Only the original first-account LoginActivity may carry this capability across recreation. */
    public static String resumeCloudLoginToken(Context context, boolean ordinary, int account) {
        SharedPreferences prefs = preferences(context);
        if (!ordinary || !prefs.getBoolean(LOGIN_PENDING, false) || prefs.getLong(CLOUD_USER, 0) != 0
                || prefs.getInt(CLOUD_ACCOUNT, -1) != account || account != UserConfig.selectedAccount
                || UserConfig.getActivatedAccountsCount() != 0) return null;
        return prefs.getString(CLOUD_TOKEN, null);
    }

    static boolean canBindCloud(String expected, String supplied, int slot, int account, long alreadyBound, long user) {
        return expected != null && expected.equals(supplied) && slot == account && alreadyBound == 0 && user > 0;
    }

    /** Called after Telegram saved the authenticated user; never from an alternate auth flow. */
    public static void bindCloudLogin(Context context, String supplied, int account, long user) {
        SharedPreferences prefs = preferences(context);
        String expected = prefs.getString(CLOUD_TOKEN, null);
        long bound = prefs.getLong(CLOUD_USER, 0);
        if (canBindCloud(expected, supplied, prefs.getInt(CLOUD_ACCOUNT, -1), account, bound, user)
                && account == UserConfig.selectedAccount && UserConfig.getInstance(account).getClientUserId() == user) {
            if (!prefs.edit().putLong(CLOUD_USER, user).remove(LOGIN_PENDING).commit()) cancelCloudRequest(context);
        } else if (expected != null && bound == 0) {
            // A different login consumed the unauthenticated route; do not bind it later.
            cancelCloudRequest(context);
        }
    }

    static boolean isBoundCloud(String token, int slot, long bound, int account, long user) {
        return token != null && slot == account && bound > 0 && bound == user;
    }

    public static String boundCloudToken(Context context, int account, long user) {
        SharedPreferences prefs = preferences(context);
        String token = prefs.getString(CLOUD_TOKEN, null);
        return !prefs.getBoolean(CLOUD_CLAIMED, false) && isBoundCloud(token, prefs.getInt(CLOUD_ACCOUNT, -1), prefs.getLong(CLOUD_USER, 0), account, user)
                ? token : null;
    }

    /** A durable in-flight claim prevents duplicate opening after a process interruption. */
    public static boolean claimCloud(Context context, String token, int account, long user) {
        SharedPreferences prefs = preferences(context);
        return token != null && token.equals(boundCloudToken(context, account, user))
                && prefs.edit().putBoolean(CLOUD_CLAIMED, true).commit();
    }

    public static void retryRejectedCloud(Context context, String token, int account, long user) {
        SharedPreferences prefs = preferences(context);
        if (prefs.getBoolean(CLOUD_CLAIMED, false)
                && isBoundCloud(prefs.getString(CLOUD_TOKEN, null), prefs.getInt(CLOUD_ACCOUNT, -1), prefs.getLong(CLOUD_USER, 0), account, user)
                && token.equals(prefs.getString(CLOUD_TOKEN, null))
                && account == UserConfig.selectedAccount && UserConfig.getInstance(account).getClientUserId() == user) {
            prefs.edit().remove(CLOUD_CLAIMED).commit();
        }
    }

    public static void finishCloudClaim(Context context, String token) {
        SharedPreferences prefs = preferences(context);
        if (token != null && token.equals(prefs.getString(CLOUD_TOKEN, null)) && prefs.getBoolean(CLOUD_CLAIMED, false))
            cancelCloudRequest(context);
    }

    public static void cancelCloudRequest(Context context) {
        if (context == null) return;
        SharedPreferences prefs = preferences(context);
        if (prefs.contains(CLOUD_TOKEN))
            prefs.edit().remove(CLOUD_TOKEN).remove(CLOUD_ACCOUNT).remove(CLOUD_USER).remove(CLOUD_CLAIMED).commit();
    }

    /** Clear stale explicit intent on alternate entry or after a slot/lifecycle reset. */
    public static void reconcileCloudStartup(Context context, boolean ordinary, int account) {
        SharedPreferences prefs = preferences(context);
        if (!prefs.contains(CLOUD_TOKEN)) return;
        if (!ordinary || prefs.getInt(CLOUD_ACCOUNT, -1) != account
                || UserConfig.getActivatedAccountsCount() == 0 && prefs.getLong(CLOUD_USER, 0) != 0) {
            cancelCloudRequest(context);
        }
    }

    /** Existing authenticated startup may retain only a token already bound to this exact account. */
    public static void completeActivatedStartup(Context context, int account) {
        persistCompletion(context, false, boundCloudToken(context, account,
                UserConfig.getInstance(account).getClientUserId()) != null);
    }

    /** Account already exists, logout, or the user explicitly chose the original intro. */
    public static void complete(Context context) {
        persistCompletion(context, false, false);
    }

    private static void persistCompletion(Context context, boolean pendingLogin, boolean preserveCloud) {
        if (context == null) return;
        SharedPreferences prefs = preferences(context);
        if (!preserveCloud) cancelCloudRequest(context);
        if (!prefs.getBoolean(COMPLETED, false) || prefs.getBoolean(LOGIN_PENDING, false) != pendingLogin) {
            SharedPreferences.Editor editor = prefs.edit().putBoolean(COMPLETED, true).remove(STARTED);
            if (pendingLogin) editor.putBoolean(LOGIN_PENDING, true);
            else editor.remove(LOGIN_PENDING);
            if (!editor.commit()) FileLog.e("Unable to persist materialless welcome completion");
        }
    }
}
