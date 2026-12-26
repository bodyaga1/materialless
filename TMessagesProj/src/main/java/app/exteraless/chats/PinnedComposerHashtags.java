package app.exteraless.chats;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Local composer pins. Feature idea inspired by OctoGram's pinned hashtags;
 * this implementation is independent.
 * @see <a href="https://github.com/OctoGramApp/OctoGram/tree/895d766d7277dbf23638be4844295ea0fe56558e">OctoGram inspiration</a>
 */
public final class PinnedComposerHashtags {
    public static final int MAX_PINS = 15;
    private static final int MAX_TOKEN_CODE_POINTS = 256;

    private PinnedComposerHashtags() {}

    public static String preferenceKey(long userId) {
        return "materialless_pinned_composer_hashtags_" + userId;
    }

    /** SharedPreferences may contain a restored non-string value. Let the user repair it. */
    public static String readStored(Supplier<String> read) {
        try {
            String stored = read.get();
            return stored == null ? "" : stored;
        } catch (ClassCastException invalidType) {
            return "";
        }
    }

    /** One hashtag per line. Reject the whole edit rather than silently dropping invalid entries. */
    public static List<String> parse(String text) {
        LinkedHashMap<String, String> pins = new LinkedHashMap<>();
        for (String line : text.split("\\r\\n|[\\n\\r]")) {
            String tag = line.trim();
            if (tag.isEmpty()) {
                continue;
            }
            if (!isPlainHashtag(tag)) {
                throw new IllegalArgumentException();
            }
            pins.putIfAbsent(fold(tag), tag);
            if (pins.size() > MAX_PINS) {
                throw new IllegalArgumentException();
            }
        }
        return new ArrayList<>(pins.values());
    }

    /** Keep the order and spelling of the first matching occurrence, checking the pins first. */
    public static <T> ArrayList<String> suggestions(String prefix, Iterable<String> pins,
            Iterable<T> recents, Function<T, String> recentText) {
        String foldedPrefix = fold(prefix);
        LinkedHashMap<String, String> matches = new LinkedHashMap<>();
        addMatches(matches, foldedPrefix, pins, Function.identity());
        addMatches(matches, foldedPrefix, recents, recentText);
        return new ArrayList<>(matches.values());
    }

    private static <T> void addMatches(LinkedHashMap<String, String> matches, String foldedPrefix,
            Iterable<T> tags, Function<T, String> getText) {
        for (T entry : tags) {
            String tag = entry == null ? null : getText.apply(entry);
            if (tag != null) {
                String folded = fold(tag);
                if (folded.startsWith(foldedPrefix)) {
                    matches.putIfAbsent(folded, tag);
                }
            }
        }
    }

    private static String fold(String value) {
        return value.toLowerCase(Locale.ROOT);
    }

    /** Plain Telegram hashtag (no channel suffix): no separators and at least one letter. */
    private static boolean isPlainHashtag(String tag) {
        if (tag.charAt(0) != '#' || tag.codePointCount(1, tag.length()) > MAX_TOKEN_CODE_POINTS) {
            return false;
        }
        boolean hasLetter = false;
        for (int i = 1; i < tag.length();) {
            int cp = tag.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isLetter(cp)) {
                hasLetter = true;
            } else if (!Character.isDigit(cp) && cp != '_' && cp != 0x200C && cp != 0x00B7
                    && (cp < 0x0D80 || cp > 0x0DFF)) {
                return false;
            }
        }
        return hasLetter;
    }
}
