package app.exteraless.premium;

/** Durable, per-user appearance intent. A lost PUT response is not proof of non-publication. */
record AppearanceShareIntent(long generation, boolean published, boolean maybePublished,
                             boolean pendingPublish, boolean pendingRevoke) {
    AppearanceShareIntent activate() {
        return new AppearanceShareIntent(generation + 1, published, maybePublished, true, false);
    }

    AppearanceShareIntent optOut() {
        boolean revoke = published || maybePublished || pendingRevoke;
        if (!pendingPublish && revoke == pendingRevoke) return this;
        return new AppearanceShareIntent(generation + 1, published, maybePublished, false, revoke);
    }

    boolean canPublish(long attempt) {
        return generation == attempt && pendingPublish && !pendingRevoke;
    }

    boolean canRevoke(long attempt) {
        return generation == attempt && pendingRevoke;
    }

    AppearanceShareIntent beforePut() {
        return new AppearanceShareIntent(generation, published, true, pendingPublish, pendingRevoke);
    }

    AppearanceShareIntent putAcknowledged(long attempt) {
        return new AppearanceShareIntent(generation, true, false,
                attempt != generation && pendingPublish, pendingRevoke);
    }

    AppearanceShareIntent deleteAcknowledged(long attempt) {
        return new AppearanceShareIntent(generation, false, false, pendingPublish,
                attempt != generation && pendingRevoke);
    }
}
