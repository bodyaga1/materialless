package app.exteraless.premium;

public final class AppearanceShareIntentTest {
    public static void main(String[] args) {
        AppearanceShareIntent initial = new AppearanceShareIntent(0, false, false, false, false);
        AppearanceShareIntent requested = initial.activate();
        long publish = requested.generation();
        expect(requested.canPublish(publish), "explicit activation authorizes one generation");
        expect(!requested.optOut().pendingRevoke(), "no PUT, no remote work to remove");
        AppearanceShareIntent uncertain = requested.beforePut();
        AppearanceShareIntent optedOut = uncertain.optOut();
        long revoke = optedOut.generation();
        expect(optedOut.pendingRevoke() && !optedOut.canPublish(publish), "lost PUT response must be removed");
        expect(optedOut.optOut() == optedOut, "foreground retry preserves same revoke generation");
        expect(optedOut.canRevoke(revoke), "offline/401 can retry after token restored");
        AppearanceShareIntent late = optedOut.putAcknowledged(publish);
        expect(late.published() && late.pendingRevoke() && !late.pendingPublish(), "late PUT cannot erase opt-out");
        AppearanceShareIntent removed = late.deleteAcknowledged(revoke);
        expect(!removed.published() && !removed.pendingRevoke() && !removed.pendingPublish(), "only ack clears removal");
        AppearanceShareIntent otherAccount = initial.activate();
        expect(otherAccount.canPublish(otherAccount.generation()) && late.pendingRevoke(), "accounts do not share intent");
        AppearanceShareIntent reenabled = late.activate();
        expect(!reenabled.pendingRevoke() && reenabled.pendingPublish(), "explicit same-user activation supersedes removal");
        AppearanceShareIntent lateDelete = reenabled.deleteAcknowledged(revoke);
        expect(lateDelete.pendingPublish() && lateDelete.canPublish(reenabled.generation()), "late DELETE cannot erase explicit activation");
        AppearanceShareIntent twice = reenabled.beforePut().optOut();
        expect(twice.deleteAcknowledged(revoke).pendingRevoke(), "stale ack cannot erase a newer removal intent");
        AppearanceShareIntent legacy = new AppearanceShareIntent(0, false, true, true, false);
        expect(legacy.optOut().pendingRevoke(), "legacy pending publish may have been sent before migration");
    }

    private static void expect(boolean condition, String text) {
        if (!condition) throw new AssertionError(text);
    }
}
