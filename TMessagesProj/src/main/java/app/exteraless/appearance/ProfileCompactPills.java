package app.exteraless.appearance;

/** Local display choices only. Ownership, public showcase visibility and wallet data are separate. */
public final class ProfileCompactPills {
    public static final int SHOWCASE = 1;
    public static final int PREFER_SHOWCASE = 2;

    private ProfileCompactPills() {}

    public record Selection(boolean music, boolean showcase) {}

    /** At most two pills: the wallet, when present, always keeps its place. */
    public static Selection select(boolean musicAvailable, boolean showcaseAvailable,
                                   boolean wallet, boolean compactMusic, int choice) {
        boolean music = musicAvailable && compactMusic;
        boolean showcase = showcaseAvailable && (choice & SHOWCASE) != 0;
        if (wallet && music && showcase) {
            if ((choice & PREFER_SHOWCASE) != 0) music = false;
            else showcase = false;
        }
        return new Selection(music, showcase);
    }

    public static int chooseShowcase(int choice, boolean compact) {
        return compact ? choice | SHOWCASE | PREFER_SHOWCASE
                : choice & ~(SHOWCASE | PREFER_SHOWCASE);
    }

    public static int chooseMusic(int choice) {
        return choice & ~PREFER_SHOWCASE;
    }
}
