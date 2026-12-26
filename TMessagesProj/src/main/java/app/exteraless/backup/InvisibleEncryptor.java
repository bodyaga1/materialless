package app.exteraless.backup;

import android.text.TextUtils;

import org.telegram.messenger.FileLog;

import java.nio.charset.StandardCharsets;

/**
 * Обёртка бэкапа настроек в невидимые символы Unicode.
 *
 * Побайтовый порт com/exteragram/messenger/backup/InvisibleEncryptor.java из exteraGram 12.9.0:
 * каждый байт UTF-8 пишется в системе счисления по основанию 11 алфавитом из невидимых
 * символов, байты разделяются U+2000, вся строка начинается с U+2001 U+2002. Формат обязан
 * совпадать до символа — иначе exteraGram не прочитает наш файл, а мы не прочитаем его.
 */
public final class InvisibleEncryptor {

    private static final String PREFIX = "\u2001\u2002";
    private static final String SEPARATOR = "\u2000";
    private static final String ALPHABET =
            "\u200a\u200b\u200c\u200f\u202f\u206a\u206b\u206c\u206d\u206e\u206f";
    private static final int BASE = 11;

    /**
     * У exteraGram в классе символов нет разделителя U+2000: на Android он проходит по {@code \s},
     * потому что регулярки там ICU-шные. Мы добавляем его явно — тот же смысл, но без зависимости
     * от реализации регулярок.
     */
    private static final String PATTERN =
            "^" + PREFIX + "([" + ALPHABET + SEPARATOR + "\\s]*)";

    private InvisibleEncryptor() {
    }

    public static String encode(String text) {
        try {
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            StringBuilder builder = new StringBuilder(PREFIX);
            for (int i = 0; i < bytes.length; i++) {
                if (i > 0) {
                    builder.append(SEPARATOR);
                }
                builder.append(toStr(bytes[i] & 0xff));
            }
            return builder.toString();
        } catch (Exception e) {
            FileLog.e(e);
            return text;
        }
    }

    public static String decode(String text) {
        if (text == null) return null;
        try {
            // The old split(SEPARATOR) created a String for every byte. Even
            // a bounded encoded backup can have millions of tokens.
            int start = text.startsWith(PREFIX) ? PREFIX.length() : 0;
            int end = text.length();
            // Java split with its default zero limit discards all trailing
            // empty tokens, except that an empty input yields one empty token.
            while (end > start && text.charAt(end - 1) == SEPARATOR.charAt(0)) end--;
            if (end == start && text.length() != start) return "";
            int count = 1;
            for (int i = start; i < end; i++) {
                if (text.charAt(i) == SEPARATOR.charAt(0)) count++;
            }
            byte[] bytes = new byte[count];
            int tokenStart = start;
            int index = 0;
            for (int i = start; i <= end; i++) {
                if (i == end || text.charAt(i) == SEPARATOR.charAt(0)) {
                    bytes[index++] = (byte) toNum(text, tokenStart, i);
                    tokenStart = i + 1;
                }
            }
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            // Preserve the old fallback without exposing selected input.
            return text;
        }
    }

    public static boolean isEncrypted(String text) {
        if (TextUtils.isEmpty(text)) {
            return false;
        }
        return text.matches(PATTERN);
    }

    private static int toNum(String text, int start, int end) {
        int value = 0;
        for (int position = end - 1, i = 0; position >= start; position--, i++) {
            int digit = ALPHABET.indexOf(text.charAt(position));
            // 11^9 exceeds Integer.MAX_VALUE. Match the old double-to-int
            // saturation for malformed overlong tokens without repeated pow;
            // zero remains zero even when the old product became NaN.
            value += i >= 9
                    ? digit > 0 ? Integer.MAX_VALUE : digit < 0 ? Integer.MIN_VALUE : 0
                    : (int) (digit * Math.pow(BASE, i));
        }
        return value;
    }

    private static String toStr(int value) {
        StringBuilder builder = new StringBuilder();
        while (value > 0) {
            builder.insert(0, ALPHABET.charAt(value % BASE));
            value /= BASE;
        }
        return builder.toString();
    }
}
