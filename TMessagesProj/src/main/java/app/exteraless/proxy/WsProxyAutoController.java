/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.exteragram.md at the root of this repository.

 Adapted for materialless (exteraGram 216aa7de): opt-in WS proxy,
 explicit relay choice and coexistence with Telegram proxy settings.

*/

package app.exteraless.proxy;

import android.os.SystemClock;


import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.Components.ForegroundDetector;

public final class WsProxyAutoController implements NotificationCenter.NotificationCenterDelegate, ForegroundDetector.Listener {

    private static final long AUTO_ENGAGE_DELAY_MS = 5_000L;
    private static final long AUTO_RELEASE_DELAY_MS = 25_000L;
    private static final long AUTO_CONNECTED_RELEASE_DELAY_MS = 60_000L;
    private static final long AUTO_REENGAGE_COOLDOWN_MS = 10_000L;
    private static final int MAX_REENGAGE_BACKOFF_SHIFT = 5;

    private static final WsProxyAutoController INSTANCE = new WsProxyAutoController();

    private static volatile boolean autoEngaged;

    private boolean initialized;
    private boolean engageScheduled;
    private boolean releaseScheduled;
    private boolean connectedSinceEngage;
    private long lastReleasedAtMs;
    private int consecutiveReleaseCount;

    private final Runnable engageRunnable = () -> {
        engageScheduled = false;
        if (!canAutoEngageNow()) {
            return;
        }
        int account = UserConfig.selectedAccount;
        int state = ConnectionsManager.getInstance(account).getConnectionState();
        if (state != ConnectionsManager.ConnectionStateConnecting) {
            return;
        }
        autoEngaged = true;
        connectedSinceEngage = false;
        ConnectionsManager.refreshWsProxySettings();
        WsProxyTransport.notifyStateChanged();
        evaluateState();
    };

    private final Runnable releaseRunnable = () -> {
        releaseScheduled = false;
        if (!autoEngaged || WsProxyConfig.getMode() != WsProxyConfig.Mode.AUTO) {
            return;
        }
        if (WsProxyTransport.isCustomProxyEnabled() || !ApplicationLoader.isNetworkOnline()) {
            return;
        }
        int account = UserConfig.selectedAccount;
        int state = ConnectionsManager.getInstance(account).getConnectionState();
        if (state != ConnectionsManager.ConnectionStateConnectingToProxy) {
            return;
        }
        autoEngaged = false;
        connectedSinceEngage = false;
        lastReleasedAtMs = SystemClock.elapsedRealtime();
        consecutiveReleaseCount = Math.min(consecutiveReleaseCount + 1, MAX_REENGAGE_BACKOFF_SHIFT + 1);
        ConnectionsManager.refreshWsProxySettings();
        WsProxyTransport.notifyStateChanged();
        evaluateState();
    };

    private WsProxyAutoController() {
    }

    public static void init() {
        AndroidUtilities.runOnUIThread(INSTANCE::initInternal);
    }

    public static boolean isAutoEngaged() {
        return autoEngaged;
    }

    public static void onModeChanged() {
        AndroidUtilities.runOnUIThread(() -> {
            INSTANCE.cancelTimers();
            INSTANCE.consecutiveReleaseCount = 0;
            INSTANCE.lastReleasedAtMs = 0L;
            if (WsProxyConfig.getMode() != WsProxyConfig.Mode.AUTO || WsProxyConfig.isDisabledForNetwork()) {
                autoEngaged = false;
                INSTANCE.connectedSinceEngage = false;
            }
            WsProxyTransport.applyCurrentSettings();
            WsProxyTransport.notifyStateChanged();
            INSTANCE.evaluateState();
        });
    }

    public static void onNetworkStateChanged() {
        if (WsProxyConfig.getMode() == WsProxyConfig.Mode.OFF && !autoEngaged && !WsProxyTransport.isRunning()) {
            WsProxyTransport.notifyStateChanged();
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            if (autoEngaged && WsProxyConfig.isDisabledForNetwork()) {
                autoEngaged = false;
                INSTANCE.connectedSinceEngage = false;
                INSTANCE.cancelTimers();
            }
            if (!WsProxyTransport.isCustomProxyEnabled() && WsProxyTransport.shouldUse() != WsProxyTransport.isRunning()) {
                ConnectionsManager.refreshWsProxySettings();
            }
            WsProxyTransport.notifyStateChanged();
            INSTANCE.evaluateState();
        });
    }

    public static void onNetworkSwitched() {
        AndroidUtilities.runOnUIThread(() -> {
            INSTANCE.lastReleasedAtMs = 0L;
            INSTANCE.consecutiveReleaseCount = 0;
            INSTANCE.connectedSinceEngage = false;
            INSTANCE.cancelTimers();
            WsProxyConfig.Mode mode = WsProxyConfig.getMode();
            boolean wasRunning = WsProxyTransport.isRunning();
            autoEngaged = false;
            if (wasRunning || mode != WsProxyConfig.Mode.OFF) {
                WsProxyTransport.onRelayConfigChanged();
                ConnectionsManager.refreshWsProxySettings();
                WsProxyTransport.notifyStateChanged();
            }
            INSTANCE.evaluateState();
        });
    }

    public static void onCustomProxyEnabled() {
        AndroidUtilities.runOnUIThread(() -> {
            INSTANCE.cancelTimers();
            INSTANCE.consecutiveReleaseCount = 0;
            INSTANCE.lastReleasedAtMs = 0L;
            autoEngaged = false;
            INSTANCE.connectedSinceEngage = false;
            WsProxyTransport.notifyStateChanged();
        });
    }

    private void initInternal() {
        if (initialized) {
            return;
        }
        initialized = true;
        for (int i = 0; i < UserConfig.MAX_ACCOUNT_COUNT; i++) {
            NotificationCenter.getInstance(i).addObserver(this, NotificationCenter.didUpdateConnectionState);
        }
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.proxySettingsChanged);
        ForegroundDetector detector = ForegroundDetector.getInstance();
        if (detector != null) {
            detector.addListener(this);
        }
        if (!WsProxyTransport.isCustomProxyEnabled() && WsProxyTransport.shouldUse() != WsProxyTransport.isRunning()) {
            ConnectionsManager.refreshWsProxySettings();
        }
        evaluateState();
    }

    @Override
    public void onBecameForeground() {
        consecutiveReleaseCount = 0;
        lastReleasedAtMs = 0L;
        evaluateState();
    }

    @Override
    public void onBecameBackground() {
        if (!autoEngaged && consecutiveReleaseCount > 0) {
            cancelEngageTimer();
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.proxySettingsChanged) {
            if (WsProxyTransport.isCustomProxyEnabled()) {
                WsProxyTransport.stop();
                cancelTimers();
                autoEngaged = false;
                connectedSinceEngage = false;
            }
            WsProxyTransport.notifyStateChanged();
            evaluateState();
        } else if (id == NotificationCenter.didUpdateConnectionState && account == UserConfig.selectedAccount) {
            evaluateState();
        }
    }

    private boolean canAutoEngageNow() {
        return WsProxyConfig.getMode() == WsProxyConfig.Mode.AUTO
                && !autoEngaged
                && !WsProxyTransport.isCustomProxyEnabled()
                && !WsProxyConfig.isDisabledForNetwork()
                && ApplicationLoader.isNetworkOnline();
    }

    private void evaluateState() {
        if (WsProxyConfig.getMode() != WsProxyConfig.Mode.AUTO
                || WsProxyTransport.isCustomProxyEnabled()
                || WsProxyConfig.isDisabledForNetwork()) {
            cancelTimers();
            if (autoEngaged) {
                autoEngaged = false;
                connectedSinceEngage = false;
            }
            return;
        }

        int account = UserConfig.selectedAccount;
        int state = ConnectionsManager.getInstance(account).getConnectionState();

        if (!autoEngaged) {
            cancelReleaseTimer();
            ForegroundDetector detector = ForegroundDetector.getInstance();
            if (consecutiveReleaseCount > 0 && detector != null && detector.isBackground()) {
                cancelEngageTimer();
                return;
            }
            if (state == ConnectionsManager.ConnectionStateConnecting && ApplicationLoader.isNetworkOnline()) {
                if (!engageScheduled) {
                    long delay = AUTO_ENGAGE_DELAY_MS;
                    if (lastReleasedAtMs != 0L) {
                        int shift = Math.min(Math.max(0, consecutiveReleaseCount - 1), MAX_REENGAGE_BACKOFF_SHIFT);
                        long cooldown = AUTO_REENGAGE_COOLDOWN_MS << shift;
                        long sinceRelease = SystemClock.elapsedRealtime() - lastReleasedAtMs;
                        if (sinceRelease < cooldown) {
                            delay = Math.max(delay, cooldown - sinceRelease);
                        }
                    }
                    engageScheduled = true;
                    AndroidUtilities.runOnUIThread(engageRunnable, delay);
                }
            } else {
                if (state == ConnectionsManager.ConnectionStateConnected
                        || state == ConnectionsManager.ConnectionStateUpdating) {
                    consecutiveReleaseCount = 0;
                    lastReleasedAtMs = 0L;
                }
                cancelEngageTimer();
            }
        } else {
            cancelEngageTimer();
            if (state == ConnectionsManager.ConnectionStateConnected
                    || state == ConnectionsManager.ConnectionStateUpdating) {
                connectedSinceEngage = true;
                consecutiveReleaseCount = 0;
                lastReleasedAtMs = 0L;
                cancelReleaseTimer();
            } else if (state == ConnectionsManager.ConnectionStateConnectingToProxy && ApplicationLoader.isNetworkOnline()) {
                if (!releaseScheduled) {
                    releaseScheduled = true;
                    long delay = connectedSinceEngage ? AUTO_CONNECTED_RELEASE_DELAY_MS : AUTO_RELEASE_DELAY_MS;
                    AndroidUtilities.runOnUIThread(releaseRunnable, delay);
                }
            } else {
                cancelReleaseTimer();
            }
        }
    }

    private void cancelEngageTimer() {
        if (engageScheduled) {
            engageScheduled = false;
            AndroidUtilities.cancelRunOnUIThread(engageRunnable);
        }
    }

    private void cancelReleaseTimer() {
        if (releaseScheduled) {
            releaseScheduled = false;
            AndroidUtilities.cancelRunOnUIThread(releaseRunnable);
        }
    }

    private void cancelTimers() {
        cancelEngageTimer();
        cancelReleaseTimer();
    }
}
