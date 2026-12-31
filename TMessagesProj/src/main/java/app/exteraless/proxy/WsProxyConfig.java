package app.exteraless.proxy;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

import app.exteraless.OpenExteraConfig;
import app.exteraless.plugins.PluginSinkGate;
import org.telegram.messenger.ApplicationLoader;

/** Explicitly selected, independent of Telegram's ordinary stored proxy configuration. */
public final class WsProxyConfig {
    public enum Mode { OFF, AUTO, ALWAYS, CUSTOM }

    private static final String MODE = "ws_proxy_mode";
    private static final String RELAY = "ws_proxy_custom_relay";

    private WsProxyConfig() {}

    private static SharedPreferences prefs() {
        Context context = ApplicationLoader.applicationContext;
        return context == null ? null : context.getSharedPreferences("materialless_ws_proxy", Context.MODE_PRIVATE);
    }

    public static Mode getMode() {
        try {
            SharedPreferences store = prefs();
            if (store == null) return Mode.OFF;
            return Mode.valueOf(store.getString(MODE, Mode.OFF.name()));
        } catch (RuntimeException invalid) {
            return Mode.OFF;
        }
    }

    public static String getCustomRelay() {
        // Custom relay paths can contain access tokens. Never lend them to plugins.
        if (PluginSinkGate.refuseFromPlugin("readWsProxyRelay", false)) return "";
        SharedPreferences store = prefs();
        if (store == null) return "";
        try {
            return WsProxyTransport.normalizeCustomRelay(store.getString(RELAY, ""));
        } catch (RuntimeException invalid) {
            return "";
        }
    }

    public static boolean setMode(Mode mode) {
        if (PluginSinkGate.refuseFromPlugin("setWsProxyMode", false) || mode == null) return false;
        SharedPreferences store = prefs();
        if (store == null || mode == Mode.CUSTOM && getCustomRelay().isEmpty()) return false;
        if (getMode() == mode) return true;
        store.edit().putString(MODE, mode.name()).apply();
        // Changing mode invalidates old listeners, addresses and connection ownership.
        WsProxyTransport.onRelayConfigChanged();
        WsProxyAutoController.onModeChanged();
        return true;
    }

    public static boolean setCustomRelay(String input) {
        if (PluginSinkGate.refuseFromPlugin("setWsProxyRelay", false)) return false;
        SharedPreferences store = prefs();
        if (store == null || !WsProxyTransport.isValidCustomRelay(input)) return false;
        String normalized = WsProxyTransport.normalizeCustomRelay(input);
        if (normalized.isEmpty() && getMode() == Mode.CUSTOM) return false;
        if (normalized.equals(getCustomRelay())) return true;
        store.edit().putString(RELAY, normalized).apply();
        if (getMode() == Mode.CUSTOM) {
            WsProxyTransport.onRelayConfigChanged();
            WsProxyAutoController.onModeChanged();
        }
        return true;
    }

    public static boolean isDisabledForNetwork() {
        if (!OpenExteraConfig.hasProxyDisableConditions()) return false;
        Context context = ApplicationLoader.applicationContext;
        if (context == null) return true;
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            Network network = cm.getActiveNetwork();
            if (network == null) return true;
            NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            if (caps == null) return true;
            return caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    && OpenExteraConfig.isProxyDisabledOn(ProxyDisableCondition.VPN)
                    || caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                    && OpenExteraConfig.isProxyDisabledOn(ProxyDisableCondition.MOBILE_DATA)
                    || caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    && OpenExteraConfig.isProxyDisabledOn(ProxyDisableCondition.WIFI);
        } catch (RuntimeException unavailable) {
            return true;
        }
    }
}
