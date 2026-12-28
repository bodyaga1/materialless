package app.exteraless.badges;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reserved, signed catalogue caption. A zero document ID denotes our native seal, not a Telegram emoji. */
public final class SupporterBadge {
    // UI-only ID; never written to the catalogue or sent to Telegram's emoji API.
    public static final long DISPLAY_ID = Long.MIN_VALUE + 194;
    private static final String PREFIX = "materialless Supporter #";
    private static final Pattern CAPTION = Pattern.compile("^materialless Supporter #([0-9]{4,9}) · ([0-9]{4}-[0-9]{2}-[0-9]{2})$");
    public final int number;
    public final LocalDate since;

    public SupporterBadge(int number, LocalDate since) {
        if (number <= 0 || number > 999999999 || since == null || since.getYear() < 2000 || since.getYear() > 9999) {
            throw new IllegalArgumentException("Invalid supporter");
        }
        this.number = number;
        this.since = since;
    }

    public String label() {
        return String.format(Locale.ROOT, "#%04d", number);
    }

    public String caption() {
        return PREFIX + label().substring(1) + " · " + since;
    }

    public static boolean reserved(long doc, String text) {
        return doc == DISPLAY_ID || doc == 0 && text != null && text.startsWith(PREFIX);
    }

    public static SupporterBadge parse(long doc, String text) {
        if (doc != 0 || text == null) return null;
        Matcher m = CAPTION.matcher(text);
        if (!m.matches()) return null;
        try {
            SupporterBadge badge = new SupporterBadge(Integer.parseInt(m.group(1)), LocalDate.parse(m.group(2)));
            return badge.caption().equals(text) ? badge : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    @Override public boolean equals(Object other) {
        return other instanceof SupporterBadge badge && number == badge.number && since.equals(badge.since);
    }

    @Override public int hashCode() {
        return Objects.hash(number, since);
    }
}
