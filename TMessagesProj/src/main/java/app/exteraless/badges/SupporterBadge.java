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
    public enum Kind {
        SUPPORTER(DISPLAY_ID, ""),
        TREE(Long.MIN_VALUE + 195, " · NewYear2027"),
        ORBIT(Long.MIN_VALUE + 196, " · Orbit"),
        GUITAR_YUI(Long.MIN_VALUE + 197, " · GuitarYui"),
        GUITAR_MIO(Long.MIN_VALUE + 198, " · GuitarMio"),
        GUITAR_AZUSA(Long.MIN_VALUE + 199, " · GuitarAzusa"),
        PIONEER(Long.MIN_VALUE + 200, " · Pioneer"),
        SUPPORTER_GOLD(Long.MIN_VALUE + 201, " · SupporterGold"),
        SUPPORTER_DIAMOND(Long.MIN_VALUE + 202, " · SupporterDiamond"),
        SUPPORTER_SILVER(Long.MIN_VALUE + 203, " · SupporterSilver"),
        CLAUDE_ORANGE(Long.MIN_VALUE + 204, " · ClaudeOrange"),
        END_CRYSTAL(Long.MIN_VALUE + 205, " · EndCrystal"),
        TOTEM(Long.MIN_VALUE + 206, " · TotemOfUndying"),
        SKIPPY(Long.MIN_VALUE + 207, " · Skippy"),
        GOLDEN_APPLE(Long.MIN_VALUE + 208, " · GoldenApple");

        public final long displayId;
        private final String suffix;

        Kind(long displayId, String suffix) {
            this.displayId = displayId;
            this.suffix = suffix;
        }

        public boolean isModelCollectible() {
            return this == END_CRYSTAL || this == TOTEM || this == SKIPPY || this == GOLDEN_APPLE;
        }

        /** Experimental models are kept reserved for signed catalogue compatibility,
         * but are not available in the client until their art is ready. */
        public boolean isAvailable() {
            return !isModelCollectible();
        }

        public static Kind[] availableKinds() {
            return java.util.Arrays.stream(values()).filter(Kind::isAvailable).toArray(Kind[]::new);
        }

        public boolean isGuitar() {
            return this == GUITAR_YUI || this == GUITAR_MIO || this == GUITAR_AZUSA;
        }

        public boolean isSupporterTier() {
            return this == SUPPORTER_GOLD || this == SUPPORTER_DIAMOND || this == SUPPORTER_SILVER;
        }

        public static Kind fromDisplayId(long id) {
            for (Kind kind : values()) if (kind.displayId == id) return kind;
            return null;
        }
    }

    private static final String PREFIX = "materialless Supporter #";
    private static final Pattern CAPTION = Pattern.compile("^materialless Supporter #([0-9]{4,9}) · ([0-9]{4}-[0-9]{2}-[0-9]{2})(?: · (NewYear2027|Orbit|GuitarYui|GuitarMio|GuitarAzusa|Pioneer|SupporterGold|SupporterDiamond|SupporterSilver|ClaudeOrange|EndCrystal|TotemOfUndying|Skippy|GoldenApple))?$");
    public final Kind kind;
    public final int number;
    public final LocalDate since;

    public SupporterBadge(int number, LocalDate since) {
        this(Kind.SUPPORTER, number, since);
    }

    public SupporterBadge(Kind kind, int number, LocalDate since) {
        if (kind == null || number < 0 || number > 999999999 || since == null || since.getYear() < 2000 || since.getYear() > 9999) {
            throw new IllegalArgumentException("Invalid supporter");
        }
        this.kind = kind;
        this.number = number;
        this.since = since;
    }

    public String label() {
        return String.format(Locale.ROOT, "#%04d", number);
    }

    public String caption() {
        // Preserve the reserved legacy prefix so clients that do not understand
        // a collectible suffix hide it rather than show a forged generic badge.
        return PREFIX + label().substring(1) + " · " + since + kind.suffix;
    }

    public static boolean isDisplayId(long id) {
        return Kind.fromDisplayId(id) != null;
    }

    public static boolean reserved(long doc, String text) {
        return isDisplayId(doc) || doc == 0 && text != null && text.startsWith(PREFIX);
    }

    public static SupporterBadge parse(long doc, String text) {
        if (doc != 0 || text == null) return null;
        Matcher m = CAPTION.matcher(text);
        if (!m.matches()) return null;
        try {
            Kind kind = Kind.SUPPORTER;
            String suffix = m.group(3) == null ? "" : " · " + m.group(3);
            for (Kind candidate : Kind.values()) {
                if (candidate.suffix.equals(suffix)) {
                    kind = candidate;
                    break;
                }
            }
            SupporterBadge badge = new SupporterBadge(kind, Integer.parseInt(m.group(1)), LocalDate.parse(m.group(2)));
            return badge.caption().equals(text) ? badge : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    @Override public boolean equals(Object other) {
        return other instanceof SupporterBadge badge && kind == badge.kind && number == badge.number && since.equals(badge.since);
    }

    @Override public int hashCode() {
        return Objects.hash(kind, number, since);
    }
}
