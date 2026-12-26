package app.exteraless.onboarding;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.UserManager;
import android.util.AtomicFile;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Install-only cosmetic baseline. Never load Telegram configuration or trigger a network call here. */
public final class FreshAppearanceDefaults {
    private static final String TAG = "FreshAppearanceDefaults";
    private static final String MARKER_FILE = "materialless_appearance_defaults_v1";
    private static final String FEATURES = "materialless_features";
    private static final String SETTINGS_LIST = "msl_settings_list";
    private static final String HAT = "materialless_hat";
    private static final Map<String, Map<String, Object>> DEFAULTS = Map.of(
            FEATURES, Map.of("expressive_settings", true, "input_plate", true,
                    "profile_dropdown_motion", false, "splash_speed", 0),
            SETTINGS_LIST, Map.of("enabled", false),
            HAT, Map.of("enabled", false));
    private static boolean attempted;

    private FreshAppearanceDefaults() {}

    /** Invoked from Application.attachBaseContext before providers and app configuration load. */
    public static synchronized void initialize(Context context) {
        try {
            if (attempted || !isMainProcess(context)) return;
            attempted = true;
            if (Build.VERSION.SDK_INT >= 24) {
                UserManager manager = context.getSystemService(UserManager.class);
                if (context.isDeviceProtectedStorage() || manager == null || !manager.isUserUnlocked()) return;
            }
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            if (info.firstInstallTime <= 0 || info.firstInstallTime != info.lastUpdateTime) return;

            File dataDir = new File(context.getApplicationInfo().dataDir);
            if (!dataDir.isDirectory() || !dataDir.canRead()) return;
            File noBackup = context.getNoBackupFilesDir();
            if (noBackup == null || !noBackup.isDirectory() || !noBackup.canRead()) return;
            File markerFile = new File(noBackup, MARKER_FILE);
            AtomicFile marker = new AtomicFile(markerFile);
            String pending = "pending:" + info.firstInstallTime;
            String done = "done:" + info.firstInstallTime;
            boolean resume = markerFile.exists() || new File(noBackup, MARKER_FILE + ".bak").exists()
                    || new File(noBackup, MARKER_FILE + ".new").exists();
            if (resume && !pending.equals(readMarker(marker))) return;

            // Package times alone cannot distinguish Android's restored state from a clean install.
            // Check only app storage roots, without reading any user files or account credentials.
            if (!emptyDirectory(new File(dataDir, "files")) || !emptyDirectory(new File(dataDir, "databases"))
                    || !permittedDirectory(new File(dataDir, "shared_prefs"), resume, false)
                    || !permittedDirectory(noBackup, resume, true)) return;

            if (!resume && !writeMarker(marker, pending)) {
                Log.w(TAG, "Could not persist fresh appearance initialization marker");
                return;
            }

            // Only our three raw preferences files may exist during an interrupted initialization.
            // An onboarding/login/account file, restored data or other settings means we stop.
            for (Map.Entry<String, Map<String, Object>> section : DEFAULTS.entrySet()) {
                SharedPreferences preferences = context.getSharedPreferences(section.getKey(), Context.MODE_PRIVATE);
                if (!section.getValue().keySet().containsAll(preferences.getAll().keySet())) return;
            }
            for (Map.Entry<String, Map<String, Object>> section : DEFAULTS.entrySet()) {
                if (!fillMissing(context.getSharedPreferences(section.getKey(), Context.MODE_PRIVATE), section.getValue())) {
                    // A false commit can still change memory. Retain the pending marker and retry
                    // only on another clean process start, never overwrite a stored choice.
                    Log.w(TAG, "Fresh appearance initialization incomplete");
                    return;
                }
            }
            if (!writeMarker(marker, done)) Log.w(TAG, "Fresh appearance settings saved; completion marker not confirmed");
        } catch (Exception error) {
            // Unknown metadata, unavailable storage or malformed marker must never alter old settings.
            Log.w(TAG, "Fresh appearance initialization skipped", error);
        }
    }

    private static boolean emptyDirectory(File directory) {
        if (!directory.exists()) return true;
        String[] entries = directory.list();
        return entries != null && entries.length == 0;
    }

    private static boolean permittedDirectory(File directory, boolean resume, boolean markerDirectory) {
        if (!directory.exists()) return true;
        String[] entries = directory.list();
        if (entries == null) return false;
        for (String name : entries) {
            if (!resume) return false;
            if (markerDirectory) {
                if (!name.equals(MARKER_FILE) && !name.equals(MARKER_FILE + ".bak")
                        && !name.equals(MARKER_FILE + ".new")) return false;
            } else {
                boolean known = false;
                for (String section : DEFAULTS.keySet()) {
                    if (name.equals(section + ".xml") || name.equals(section + ".xml.bak")) {
                        known = true;
                        break;
                    }
                }
                if (!known) return false;
            }
        }
        return true;
    }

    private static boolean fillMissing(SharedPreferences preferences, Map<String, Object> defaults) {
        SharedPreferences.Editor editor = preferences.edit();
        boolean changed = false;
        for (Map.Entry<String, Object> entry : defaults.entrySet()) {
            if (preferences.contains(entry.getKey())) continue;
            if (entry.getValue() instanceof Boolean) editor.putBoolean(entry.getKey(), (Boolean) entry.getValue());
            else editor.putInt(entry.getKey(), (Integer) entry.getValue());
            changed = true;
        }
        return !changed || editor.commit();
    }

    private static String readMarker(AtomicFile marker) throws IOException {
        try (FileInputStream in = marker.openRead()) {
            byte[] data = new byte[128];
            int length = in.read(data);
            if (length <= 0 || length == data.length || in.read() != -1) return null;
            return new String(data, 0, length, StandardCharsets.UTF_8);
        }
    }

    private static boolean writeMarker(AtomicFile marker, String value) {
        FileOutputStream out = null;
        try {
            out = marker.startWrite();
            out.write(value.getBytes(StandardCharsets.UTF_8));
            // AtomicFile.finishWrite() can log errors instead of throwing. Confirm the saved marker.
            out.getFD().sync();
            marker.finishWrite(out);
            out = null;
            return value.equals(readMarker(marker));
        } catch (IOException | RuntimeException error) {
            if (out != null) marker.failWrite(out);
            return false;
        }
    }

    private static boolean isMainProcess(Context context) {
        String processName;
        if (Build.VERSION.SDK_INT >= 28) {
            processName = Application.getProcessName();
        } else {
            // Android 23–27 lack Application.getProcessName().
            try (FileInputStream in = new FileInputStream("/proc/self/cmdline")) {
                byte[] bytes = new byte[256];
                int length = in.read(bytes), end = 0;
                while (end < Math.max(length, 0) && bytes[end] != 0) end++;
                processName = new String(bytes, 0, end, StandardCharsets.UTF_8);
            } catch (IOException error) {
                return false;
            }
        }
        return context.getPackageName().equals(processName);
    }
}
