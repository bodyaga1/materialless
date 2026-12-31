package app.exteraless.proxy;

import android.os.SystemClock;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.Components.ForegroundDetector;

public final class ProxyPingController implements ForegroundDetector.Listener, NotificationCenter.NotificationCenterDelegate {

    private static final long INTERVAL_MS = 10_000L;
    private static final ProxyPingController INSTANCE = new ProxyPingController();
    private final Runnable pingRunnable = this::ping;
    private boolean initialized;
    private boolean scheduled;

    private ProxyPingController() {
    }

    public static void init() {
        INSTANCE.initOnUiThread();
    }

    public static void restart() {
        INSTANCE.schedule();
    }

    private void initOnUiThread() {
        if (initialized) return;
        initialized = true;
        ForegroundDetector.getInstance().addListener(this);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.proxySettingsChanged);
        schedule();
    }

    @Override
    public void onBecameForeground() {
        schedule();
    }

    @Override
    public void onBecameBackground() {
        cancel();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.proxySettingsChanged) {
            cancel();
            schedule();
        }
    }

    private SharedConfig.ProxyInfo activeProxy() {
        // isProxyEnabled() loads the saved list on first use; read currentProxy after it.
        return ForegroundDetector.getInstance().isForeground() && SharedConfig.isProxyEnabled()
                ? SharedConfig.currentProxy : null;
    }

    private void ping() {
        scheduled = false;
        SharedConfig.ProxyInfo proxy = activeProxy();
        if (proxy == null) return;
        int ping = ConnectionsManager.native_getCurrentPingTime(UserConfig.selectedAccount);
        if (ping > 0) {
            proxy.ping = ping;
            proxy.available = true;
            proxy.availableCheckTime = SystemClock.elapsedRealtime();
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxyPingUpdated, ping);
        }
        schedule();
    }

    private void schedule() {
        if (scheduled || activeProxy() == null) return;
        scheduled = true;
        AndroidUtilities.runOnUIThread(pingRunnable, INTERVAL_MS);
    }

    private void cancel() {
        if (!scheduled) return;
        scheduled = false;
        AndroidUtilities.cancelRunOnUIThread(pingRunnable);
    }
}
