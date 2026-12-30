package app.exteraless.badges;

import java.util.List;

/** Display-only support offers. Receiving a Telegram gift does not grant ownership. */
final class SupporterOffers {
    // Official owner account also pinned for the owner-reserved New Year #0000 preview.
    static final long OWNER_ID = 5714769221L;
    static final String OWNER_USERNAME = "letzlarp";
    static final List<SupporterBadge.Kind> KINDS = List.of(
            SupporterBadge.Kind.SUPPORTER,
            SupporterBadge.Kind.SUPPORTER_SILVER,
            SupporterBadge.Kind.SUPPORTER_GOLD,
            SupporterBadge.Kind.SUPPORTER_DIAMOND);

    private SupporterOffers() {}

    static int price(SupporterBadge.Kind kind) {
        return switch (kind) {
            case SUPPORTER -> 15;
            case SUPPORTER_SILVER -> 25;
            case SUPPORTER_GOLD -> 50;
            case SUPPORTER_DIAMOND -> 100;
            default -> 0;
        };
    }
}
