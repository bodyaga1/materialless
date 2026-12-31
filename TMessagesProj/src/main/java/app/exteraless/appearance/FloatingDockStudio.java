package app.exteraless.appearance;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;

import androidx.annotation.Keep;
import androidx.core.content.FileProvider;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.LaunchActivity;
import app.exteraless.settings.FloatingDockSettingsActivity;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

/** Entry points for the built-in editor. Navigation and live settings stay in the Android client. */
@Keep
public final class FloatingDockStudio {
    private FloatingDockStudio() { }

    private static BaseFragment owner(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return null;
        BaseFragment fragment = LaunchActivity.getLastFragment();
        return fragment != null && !fragment.isFinished && fragment.getParentActivity() == activity ? fragment : null;
    }

    private static boolean present(Activity activity, FloatingDockSettingsActivity target) {
        BaseFragment fragment = owner(activity);
        if (fragment == null) return false;
        target.setCurrentAccount(fragment.getCurrentAccount());
        return fragment.presentFragment(target);
    }

    public static void open(Context context, String page, String key, Runnable fallback) {
        Activity activity = context == null ? null : AndroidUtilities.findActivity(context);
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if ("buttons".equals(page) && key == null) {
            BaseFragment fragment = owner(activity);
            FloatingDockEditor.show(activity, fragment == null ? null : fragment.getResourceProvider());
            return;
        }
        try {
            FloatingDockSettingsActivity target = new FloatingDockSettingsActivity(
                    FloatingDockSettingsActivity.pageForStudioRoute(page), key);
            if (present(activity, target)) return;
        } catch (RuntimeException error) {
            FileLog.e(error);
        }
        if (fallback != null) fallback.run();
    }

    public static boolean openFile(Activity activity, File file, String name) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || file == null || name == null
                || !name.toLowerCase(Locale.ROOT).endsWith(".fdock")) return false;
        try {
            if (present(activity, FloatingDockSettingsActivity.forImport(file, name))) return true;
        } catch (RuntimeException error) {
            FileLog.e(error);
        }
        new AlertDialog.Builder(activity).setTitle("Floating Dock")
                .setMessage(FloatingDockConfig.tr("Не удалось открыть настройки панели.", "The dock settings could not be opened."))
                .setPositiveButton(FloatingDockConfig.tr("Закрыть", "Close"), null).show();
        return true;
    }

    // The native fragment owns its lifecycle; retain the old bridge entry for binary compatibility.
    public static void close(Activity activity) { }

    public static String settingsJson() {
        return new org.json.JSONObject(FloatingDockConfig.snapshot(false)).toString();
    }

    /** Compatibility bridge: read the native palette without applying settings. */
    public static String paletteJson(String values) {
        java.util.Map<String, Object> draft = FloatingDockConfig.parseJson(
                "{\"plugin\":\"floatingdock\",\"schema\":1,\"settings\":" + values + "}");
        final String[] result = {null};
        FloatingDockConfig.renderPreview(draft, () -> {
            FloatingDockStyle.Colors c = FloatingDockStyle.compute(null);
            result[0] = new org.json.JSONObject(java.util.Map.of(
                    "bar", c.bar, "bar_end", c.barEnd, "indicator", c.indicator,
                    "sel", c.sel, "unsel", c.unsel, "border", c.border,
                    "badge", c.badge, "badge_text", c.badgeText, "search_accent", c.searchAccent)).toString();
        });
        return result[0];
    }

    public static void applySettingsJson(String values) {
        FloatingDockConfig.apply(FloatingDockConfig.parseJson("{\"plugin\":\"floatingdock\",\"schema\":1,\"settings\":" + values + "}"));
    }

    public static String readStudioState(String key) {
        return FloatingDockConfig.readStudioState(key);
    }

    public static void writeStudioState(String key, String value) {
        FloatingDockConfig.writeStudioState(key, value);
    }

    public static Uri shareFile(String document, String name) throws IOException {
        Context context = ApplicationLoader.applicationContext;
        File file = FloatingDockConfig.shareFile(context.getCacheDir(), FloatingDockConfig.parseJson(document), name);
        return FileProvider.getUriForFile(context, ApplicationLoader.getApplicationId() + ".provider", file);
    }

    public static void rebuild() {
        FloatingDockConfig.requestRebuild();
    }

    public static String diagnostics() {
        return "Floating Dock 1.0.0\nmode=" + (FloatingDockConfig.isEnabled() ? "enabled" : "disabled")
                + "\nbuttons=" + FloatingDockConfig.join(FloatingDockConfig.enabledKeys())
                + "\nsearch_placement=" + FloatingDockConfig.num("search_placement")
                + "\nsearch_chats_only=" + FloatingDockConfig.bool("search_chats_only")
                + "\nsize=" + FloatingDockConfig.num("width_dp") + "x" + FloatingDockConfig.num("height_dp") + " dp"
                + "\nicon_source=" + FloatingDockConfig.num("icon_source");
    }
}
