package tw.nekomimi.nekogram.helpers;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import com.google.gson.JsonObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import tw.nekomimi.nekogram.utils.GsonUtil;

/** Pure local-backup read and parse. The caller owns all state changes and error presentation. */
final class LocalSettingsBackupReader {
    private LocalSettingsBackupReader() {
    }

    static JsonObject read(File file) throws IOException {
        if (file == null) throw new IOException("Invalid settings backup");
        return readStream(new FileInputStream(file));
    }

    /** Open the user-selected provider URI only on the confirmed read worker. */
    static JsonObject read(ContentResolver resolver, Uri uri) throws IOException {
        if (resolver == null || uri == null) throw new IOException("Invalid settings backup");
        return readStream(resolver.openInputStream(uri));
    }

    /** Preserve mixed-picker filename routing without reading provider bytes. */
    static boolean isJsonUri(ContentResolver resolver, Uri uri) {
        if (uri == null) return false;
        try {
            String scheme = uri.getScheme();
            if (scheme == null) return false;
            String name = null;
            if ("content".equals(scheme) && resolver != null) {
                try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst()) {
                        int column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                        if (column >= 0) name = cursor.getString(column);
                    }
                } catch (RuntimeException ignored) {
                    // Providers may omit or deny metadata. Fall back to the
                    // same last path component used by the original picker.
                }
            }
            if (name == null) {
                String path = uri.getPath();
                if (path == null) return false;
                name = path.substring(path.lastIndexOf('/') + 1);
            }
            return name.toLowerCase(Locale.ROOT).endsWith(".json");
        } catch (RuntimeException ignored) {
            // No provider exception, path or URI is logged.
            return false;
        }
    }

    /** Own and close the acquired source exactly once, including parser failures. */
    private static JsonObject readStream(InputStream input) throws IOException {
        if (input == null) throw new IOException("Invalid settings backup");
        // Outer ownership also closes the source if a Reader constructor fails.
        // Closing the Reader must not close the provider a second time.
        // Match File.readText's UTF-8 InputStreamReader decoding and Gson's
        // existing lenient Reader path without retaining a full input String.
        // Do not impose the unrelated cloud payload limits on local backups.
        try (InputStream owned = input;
             BufferedReader reader = new BufferedReader(new InputStreamReader(
                     new FilterInputStream(owned) {
                         @Override public void close() {
                             // The outer resource owns the physical input.
                         }
                     }, StandardCharsets.UTF_8))) {
            JsonObject result = GsonUtil.readJsonObject(reader);
            if (result == null) throw new IOException("Invalid settings backup");
            return result;
        }
    }
}
