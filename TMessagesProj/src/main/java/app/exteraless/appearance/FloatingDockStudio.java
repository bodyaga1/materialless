package app.exteraless.appearance;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.Keep;
import androidx.core.content.FileProvider;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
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

    /** Preserve the original Studio's entire visual tree and internal navigation inside Telegram. */
    @Keep
    public static final class StudioActivity extends BaseFragment {
        private final String page, key;
        private File incomingFile;
        private String incomingName;
        private PyObject session;
        private FrameLayout root;

        public StudioActivity(String page, String key) {
            this.page = page;
            this.key = key;
        }

        public StudioActivity(File file, String name) {
            this("home", null);
            incomingFile = file;
            incomingName = name;
        }

        @Override public boolean isSupportEdgeToEdge() { return true; }
        @Override public boolean isActionBarCrossfadeEnabled() { return false; }
        @Override public int getSwipeBackStatusBarColor() { return Theme.getColor(Theme.key_windowBackgroundGray, getResourceProvider()) | 0xff000000; }
        @Override public int getNavigationBarColor() { return getSwipeBackStatusBarColor(); }

        @Override public View createView(Context context) {
            actionBar.setAddToContainer(false); // The original Studio owns its header.
            FrameLayout container = root = new FrameLayout(context);
            fragmentView = container;
            container.setBackgroundColor(getSwipeBackStatusBarColor());
            int size = AndroidUtilities.dp(40);
            container.addView(new ProgressBar(context), new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
            onInsets(mSystemInsets.left, mSystemInsets.top == 0 && !AndroidUtilities.isTablet()
                    ? AndroidUtilities.statusBarHeight : mSystemInsets.top, mSystemInsets.right, mSystemInsets.bottom);
            Activity activity = getParentActivity();
            if (activity != null) container.post(() -> run(activity, studio -> {
                if (isFinished || root != container) return;
                session = studio.callAttr("mount_fragment", activity, this, page, key);
                View view = studio.callAttr("fragment_view", session).toJava(View.class);
                container.removeAllViews();
                container.addView(view, new FrameLayout.LayoutParams(-1, -1));
                if (incomingFile != null) {
                    File file = incomingFile;
                    incomingFile = null;
                    session.callAttr("read_config_file", file.getAbsolutePath(), incomingName);
                }
            }, () -> showFallback(container)));
            else showFallback(container);
            return container;
        }

        private void showFallback(FrameLayout container) {
            if (isFinished || root != container) return;
            disposeSession();
            container.removeAllViews();
            TextView retry = new TextView(container.getContext());
            retry.setGravity(Gravity.CENTER);
            retry.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, getResourceProvider()));
            retry.setText(FloatingDockConfig.tr("Студия недоступна. Открыть базовые настройки", "Studio unavailable. Open basic settings"));
            retry.setOnClickListener(v -> {
                int nativePage = switch (page) {
                    case "spacing" -> FloatingDockSettingsActivity.PAGE_SIZE;
                    case "search" -> FloatingDockSettingsActivity.PAGE_SEARCH;
                    case "finish" -> FloatingDockSettingsActivity.PAGE_COLORS;
                    case "motion" -> FloatingDockSettingsActivity.PAGE_BEHAVIOR;
                    case "details" -> FloatingDockSettingsActivity.PAGE_LABELS;
                    default -> FloatingDockSettingsActivity.PAGE_MAIN;
                };
                BaseFragment nativeSettings = incomingFile != null ? new FloatingDockSettingsActivity(incomingFile)
                        : "buttons".equals(page) ? new FloatingDockEditor.ButtonsActivity() : new FloatingDockSettingsActivity(nativePage);
                nativeSettings.setCurrentAccount(getCurrentAccount());
                if (presentFragment(nativeSettings, true) && nativeSettings instanceof FloatingDockSettingsActivity settings) {
                    settings.highlightSetting(key);
                }
            });
            container.addView(retry, new FrameLayout.LayoutParams(-1, -1));
        }

        @Override public void onInsets(int left, int top, int right, int bottom) {
            if (root != null) root.setPadding(left, top, right, bottom);
        }

        public void closeStudio() { finishFragment(); }

        private boolean innerBack() {
            return session != null && module.callAttr("fragment_has_back", session).toBoolean();
        }

        @Override public boolean isSwipeBackEnabled(MotionEvent event) {
            // Subpages retain the Studio's own directional back gestures.
            return !innerBack() && super.isSwipeBackEnabled(event);
        }

        @Override public boolean onBackPressed(boolean invoked) {
            if (!super.onBackPressed(invoked)) return false;
            if (!innerBack()) return true;
            if (invoked) module.callAttr("fragment_back", session);
            return false;
        }

        private void disposeSession() {
            PyObject old = session;
            session = null;
            if (old != null) {
                try { module.callAttr("dispose_fragment", old); }
                catch (Exception e) { FileLog.e(e); }
            }
        }

        @Override public void clearViews() {
            disposeSession();
            root = null;
            super.clearViews();
        }

        @Override public void onFragmentDestroy() {
            disposeSession();
            root = null;
            super.onFragmentDestroy();
        }
    }

    public static boolean openFile(Activity activity, File file, String name) {
        if (activity == null || name == null || !name.toLowerCase(Locale.ROOT).endsWith(".fdock")) return false;
        BaseFragment fragment = LaunchActivity.getLastFragment();
        if (fragment == null || fragment.isFinished || fragment.getParentActivity() != activity) return false;
        StudioActivity settings = new StudioActivity(file, name);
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
