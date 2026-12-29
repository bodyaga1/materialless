package app.exteraless.premium;

import android.util.AtomicFile;

import org.telegram.messenger.ApplicationLoader;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** Device-local only: excluded from Android backup and the shared Premium protocol. */
final class GroupVisualReactions {
    private static final int LIMIT = 512;
    private static final Map<Long, LinkedHashMap<String, Long>> cache = new LinkedHashMap<>(4, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, LinkedHashMap<String, Long>> eldest) {
            return size() > 4;
        }
    };

    private static AtomicFile file(long owner) {
        return new AtomicFile(new File(ApplicationLoader.applicationContext.getNoBackupFilesDir(),
                "materialless_group_visual_reactions_" + owner));
    }

    private static LinkedHashMap<String, Long> load(long owner) {
        LinkedHashMap<String, Long> values = cache.get(owner);
        if (values != null) return values;
        values = new LinkedHashMap<>();
        try {
            for (String item : new String(file(owner).readFully(), StandardCharsets.UTF_8).split("\n")) {
                int split = item.lastIndexOf('=');
                if (split <= 0) continue;
                try {
                    long emoji = Long.parseLong(item.substring(split + 1));
                    if (emoji > 0) values.put(item.substring(0, split), emoji);
                } catch (NumberFormatException ignored) {}
                if (values.size() >= LIMIT) break;
            }
        } catch (IOException ignored) {}
        cache.put(owner, values);
        return values;
    }

    static synchronized long get(long owner, String key) {
        return load(owner).getOrDefault(key, 0L);
    }

    // -1: failed, 0: removed, 1: added. Update the display only after the local write.
    static synchronized int toggle(long owner, String key, long emoji) {
        LinkedHashMap<String, Long> values = new LinkedHashMap<>(load(owner));
        Long previous = values.remove(key);
        boolean added = previous == null || previous != emoji;
        if (added) values.put(key, emoji);
        while (values.size() > LIMIT) values.remove(values.keySet().iterator().next());
        StringBuilder serialized = new StringBuilder();
        values.forEach((id, value) -> serialized.append(id).append('=').append(value).append('\n'));
        AtomicFile file = file(owner);
        FileOutputStream stream = null;
        try {
            stream = file.startWrite();
            stream.write(serialized.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(stream);
            cache.put(owner, values);
            return added ? 1 : 0;
        } catch (IOException e) {
            if (stream != null) file.failWrite(stream);
            return -1;
        }
    }

    private GroupVisualReactions() {}
}
