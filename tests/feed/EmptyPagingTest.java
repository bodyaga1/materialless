import java.util.ArrayList;
import java.util.function.Consumer;

public class EmptyPagingTest {
    static final class FeedStore {
        boolean end;
        int visible;
        final Cursor oldest = new Cursor();
        boolean isEndReached() { return end; }
        int getVisibleCount() { return visible; }
        Cursor getOldestCursor() { return oldest; }
        static class Cursor { boolean isEmpty() { return false; } }
    }

    static final class Backfill {
        int cancels;
        void cancel() { cancels++; }
    }

    static final class FeedController {
        static FeedController instance;
        static FeedController getInstance(int account) { return instance; }
        final FeedStore store = new FeedStore();
        final Backfill backfill = new Backfill();
        final ArrayList<int[]> initialLoadWaiters = new ArrayList<>();
        boolean loading, loadingNewer, olderPagingBoundsDirty, newerPagingBoundsDirty;
        int emptyAutoPages, attemptRounds, sessionGeneration, heldGuid, heldLoadIndex, requests;
        boolean hasChannels() { return true; }
        boolean hasIncludedChannels() { return true; }
        void ensureCurrentConfig() {}
        void runAttempt() { requests++; }
        // CONTROLLER
        void complete(int rounds, int visible, boolean end) {
            attemptRounds = rounds;
            store.visible = visible;
            store.end = end;
            loading = false;
            recordEmptyOlderPage();
        }
    }

    static final class View {
        static final int GONE = 8, VISIBLE = 0;
        int visibility;
        String text;
        Consumer<View> click;
        void setVisibility(int visibility) { this.visibility = visibility; }
        void setText(CharSequence text) { this.text = text.toString(); }
        void setText(CharSequence text, boolean animate) { setText(text); }
        void setOnClickListener(Consumer<View> callback) { click = callback; }
        void tap() { if (visibility == VISIBLE && click != null) click.accept(this); }
    }

    static final class StickerEmptyView {
        View title = new View(), subtitle = new View(), button = new View();
        boolean progress;
        void showProgress(boolean progress) { this.progress = progress; }
    }

    static final class R {
        static final class string {
            static final int FeedLoadPaused = 1, FeedLoadPausedInfo = 2, Retry = 3, FeedNoPosts = 4,
                    FeedCategoryEmpty = 5, FeedCategoryEmptyInfo = 6, FeedCategoryAddChannels = 7,
                    FeedAllChannelsExcluded = 8, FeedAllChannelsExcludedInfo = 9, FeedSettings = 10;
        }
    }
    static final class LocaleController {
        static String getString(int resource) { return "resource-" + resource; }
    }
    static class BaseFragment {
        int getCurrentAccount() { return 0; }
        void presentFragment(Object fragment) {}
    }
    static class FeedConfig {
        static FeedConfig getInstance(int account) { return new FeedConfig(); }
        static class Category { int getId() { return 0; } }
        Category getSelectedCategory() { return null; }
        ArrayList<Category> getVisibleCategories() { return new ArrayList<>(); }
    }
    static class FeedCategoryEditActivity {
        FeedCategoryEditActivity(int id, boolean editing) {}
    }
    static class FeedChannelsActivity {}
    static final class FeedEmptyState {
        // EMPTY_STATE
    }

    static final class ChatHost extends BaseFragment {
        boolean isFinished, loading;
        final int currentAccount = 0, classGuid = 99;
        int lastLoadIndex, emptyShows, progressShows;
        final ArrayList<Integer> waitingForLoad = new ArrayList<>();
        final StickerEmptyView hashtagSearchEmptyView = new StickerEmptyView();
        boolean isFeedSearch() { return true; }
        void showEmptyFeedState() {
            emptyShows++;
            FeedEmptyState.bind(this, hashtagSearchEmptyView, () -> requestOlderFeedPage(true));
            hashtagSearchEmptyView.showProgress(false);
        }
        void showEmptyFeedProgress() { progressShows++; hashtagSearchEmptyView.showProgress(true); }
        void requestOlderFeedPage() { requestOlderFeedPage(false); }
        // CHAT
        void finish(int rounds, int visible, boolean end) {
            waitingForLoad.clear();
            loading = false;
            FeedController.instance.complete(rounds, visible, end);
        }
    }

    static final class Integration {
        final ChatHost host;
        boolean destroyed;
        Integration(ChatHost host) { this.host = host; }
        // INTEGRATION
        void reconcile() { updateEmptyFeed(FeedController.instance); }
    }

    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }

    public static void main(String[] args) {
        FeedController controller = FeedController.instance = new FeedController();
        ChatHost host = new ChatHost();
        Integration integration = new Integration(host);

        // A store may contain only excluded rows. No progress is visible despite older pages arriving.
        integration.reconcile();
        check(controller.requests == 1, "initial empty page did not start");
        for (int page = 1; page <= 3; page++) {
            host.finish(0, 0, false);
            integration.reconcile();
        }
        check(controller.requests == 3 && controller.isEmptyRetryRequired(), "unbounded zero-visible paging");
        for (int i = 0; i < 10; i++) {
            integration.reconcile();
            check(!controller.loadMore(99, 99), "other automatic caller bypassed gate");
        }
        check(controller.requests == 3 && !controller.store.end, "paused was mistaken for history exhausted");
        check(!host.hashtagSearchEmptyView.progress, "empty list still shows progress while paused");
        check(host.hashtagSearchEmptyView.button.visibility == View.VISIBLE
                && LocaleController.getString(R.string.Retry).equals(host.hashtagSearchEmptyView.button.text), "no visible retry");
        int nextIndex = host.lastLoadIndex;
        Object oldCursor = controller.store.oldest;
        host.hashtagSearchEmptyView.button.tap();
        host.hashtagSearchEmptyView.button.tap();
        check(controller.requests == 4 && controller.heldLoadIndex == nextIndex
                && controller.store.oldest == oldCursor, "retry duplicated or reset cursor");
        check(host.hashtagSearchEmptyView.progress && !controller.isEmptyRetryRequired(), "manual retry did not resume");
        host.finish(0, 2, false);
        check(!controller.isEmptyRetryRequired() && controller.loadMore(99, 100), "visible data did not preserve normal paging");

        host.finish(3, 0, false);
        integration.reconcile();
        check(controller.isEmptyRetryRequired() && !host.hashtagSearchEmptyView.progress, "exhausted backfill rounds immediately restarted");
        int beforeCancel = controller.sessionGeneration;
        controller.cancelLoads();
        check(controller.sessionGeneration == beforeCancel + 1 && controller.backfill.cancels == 1, "cancellation lost");
        check(controller.isEmptyRetryRequired() && !controller.loadMore(99, 101), "cancellation silently reenabled retries");
        integration.destroyed = true;
        int beforeDestroy = host.emptyShows;
        integration.reconcile();
        check(host.emptyShows == beforeDestroy, "destroyed integration touched empty UI");

        integration.destroyed = false;
        host.finish(0, 0, true);
        integration.reconcile();
        check(!controller.isEmptyRetryRequired() && host.hashtagSearchEmptyView.button.visibility == View.GONE,
                "genuine end of history presented as temporary failure");
    }
}
