package app.exteraless.appearance;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;

import androidx.annotation.Keep;
import androidx.core.content.FileProvider;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;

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
import java.util.function.Consumer;

import app.exteraless.plugins.PythonPluginsEngine;

/** Entry points for the built-in editor. Navigation and live settings stay in the Android client. */
@Keep
public final class FloatingDockStudio {
    private static PyObject module;

    private FloatingDockStudio() { }

    public static void open(Context context, String page, String key, Runnable fallback) {
        Activity activity = context == null ? null : AndroidUtilities.findActivity(context);
        if (activity == null) {
            if (fallback != null) fallback.run();
            return;
        }
        run(activity, studio -> {
            if (!studio.callAttr("show", activity, page, key).toBoolean() && fallback != null) {
                fallback.run();
            }
        }, fallback);
    }

    public static boolean openFile(Activity activity, File file, String name) {
        if (activity == null || name == null || !name.toLowerCase(Locale.ROOT).endsWith(".fdock")) return false;
        BaseFragment fragment = LaunchActivity.getLastFragment();
        if (fragment == null || fragment.isFinished || fragment.getParentActivity() != activity) return false;
        FloatingDockSettingsActivity settings = new FloatingDockSettingsActivity(file);
        settings.setCurrentAccount(fragment.getCurrentAccount());
        return fragment.presentFragment(settings);
    }

    private static void run(Activity activity, Consumer<PyObject> callback, Runnable fallback) {
        PythonPluginsEngine.getInstance().ensureStarted(activity.getApplicationContext(), ready ->
                AndroidUtilities.runOnUIThread(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    try {
                        if (!ready) throw new IllegalStateException("Python runtime unavailable");
                        if (module == null) module = Python.getInstance().getModule("floating_dock_studio");
                        callback.accept(module);
                    } catch (Exception e) {
                        FileLog.e(e);
                        if (fallback != null) {
                            fallback.run();
                        } else {
                            new AlertDialog.Builder(activity)
                                    .setTitle("Floating Dock")
                                    .setMessage(FloatingDockConfig.tr("Не удалось открыть настройки панели.", "The dock settings could not be opened."))
                                    .setPositiveButton(FloatingDockConfig.tr("Закрыть", "Close"), null).show();
                        }
                    }
                }));
    }

    public static void close(Activity activity) {
        if (module == null) return;
        try {
            module.callAttr("close", activity);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    public static String settingsJson() {
        return new org.json.JSONObject(FloatingDockConfig.snapshot(false)).toString();
    }

    /** The Python Studio's draft uses the exact native palette without applying settings. */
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
