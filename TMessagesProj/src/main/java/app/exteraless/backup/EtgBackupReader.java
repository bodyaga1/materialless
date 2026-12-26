package app.exteraless.backup;

import android.content.ContentResolver;
import android.net.Uri;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

/** Pure local backup reader. No preference access or input diagnostics. */
final class EtgBackupReader {
    private static final int MAX_BACKUP_BYTES = 32 * 1024 * 1024;

    private EtgBackupReader() {}

    static JsonObject read(File file, Gson gson) throws IOException {
        if (file == null) throw new IOException("Invalid settings backup");
        if (file.length() > MAX_BACKUP_BYTES) throw tooLarge();
        return readStream(new FileInputStream(file), gson);
    }

    static JsonObject read(ContentResolver resolver, Uri uri, Gson gson) throws IOException {
        if (resolver == null || uri == null) throw new IOException("Invalid settings backup");
        return readStream(resolver.openInputStream(uri), gson);
    }

    private static IOException tooLarge() {
        return new IOException("Settings backup too large");
    }

    /** Count the actual raw bytes even if a File length or provider metadata lies. */
    private static final class BoundedInput extends FilterInputStream {
        private int remaining = MAX_BACKUP_BYTES;

        BoundedInput(InputStream input) {
            super(input);
        }

        @Override public int read() throws IOException {
            int value = in.read();
            if (value != -1) {
                if (remaining == 0) throw tooLarge();
                remaining--;
            }
            return value;
        }

        @Override public int read(byte[] bytes, int offset, int length) throws IOException {
            if (length == 0) return 0;
            // Read at most one byte past the cap to distinguish exact EOF.
            int count = in.read(bytes, offset, Math.min(length, remaining + 1));
            if (count > remaining) throw tooLarge();
            if (count > 0) remaining -= count;
            return count;
        }

        @Override public int available() {
            // An estimate from a provider is not needed to read to EOF.
            return 0;
        }

        @Override public void close() {
            // The outer resource owns the physical input exactly once.
        }
    }

    private static JsonObject readStream(InputStream input, Gson gson) throws IOException {
        if (input == null) throw new IOException("Invalid settings backup");
        String content;
        try (InputStream owned = input;
             Reader reader = new InputStreamReader(new BoundedInput(owned), StandardCharsets.UTF_8)) {
            StringBuilder builder = new StringBuilder();
            char[] chars = new char[8192];
            int count;
            while ((count = reader.read(chars)) != -1) {
                // Match legacy BufferedReader.readLine concatenation: remove
                // CR and LF after UTF-8 decoding, even across read boundaries.
                int start = 0;
                for (int i = 0; i < count; i++) {
                    if (chars[i] == '\r' || chars[i] == '\n') {
                        if (i > start) builder.append(chars, start, i - start);
                        start = i + 1;
                    }
                }
                if (count > start) builder.append(chars, start, count - start);
            }
            content = builder.toString();
        }
        if (InvisibleEncryptor.isEncrypted(content)) content = InvisibleEncryptor.decode(content);
        if (content.isEmpty()) return null;
        JsonElement parsed = gson.fromJson(content, JsonElement.class);
        return parsed != null && parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
    }
}
