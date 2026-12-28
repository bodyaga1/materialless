import java.util.*;

import com.radolyn.ayugram.utils.AyuGhostPreferences;
import com.radolyn.ayugram.utils.AyuGhostUtils;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.tl.TL_stories;
import org.telegram.ui.ActionBar.AlertDialog;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ExpressiveActionSheet;
import tw.nekomimi.nekogram.NekoConfig;

public class StoryGhostSessionTest {
    static class Context {boolean safe = true;}
    static class StoriesController {static class StoriesList {}}
    static class PlaceProvider {}
    static class Fragment {boolean isFinished; Object getResourceProvider(){return null;}}
    final Fragment fragment = new Fragment();
    final ArrayList<Runnable> doOnAnimationReadyRunnables = new ArrayList<>();
    boolean isShowing, canOpen = true, throwOnOpen;
    int currentAccount;
    // PRODUCTION_FIELDS
    boolean isContextSafe(Context context) {return context.safe;}
    public void open(int account, Context context, TL_stories.StoryItem storyItem, ArrayList<Long> peerIds,
                     int position, StoriesController.StoriesList storiesList, TL_stories.PeerStories userStories,
                     PlaceProvider placeProvider, boolean reversed) {
        // PRODUCTION_OPEN
        if (isShowing) return;
        currentAccount = account;
        if (throwOnOpen) throw new IllegalStateException("window unavailable");
        if (canOpen) isShowing = true;
    }
    // PRODUCTION_METHODS

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    static void ask(StoryGhostSessionTest viewer, int account, Context context) {
        TL_stories.StoryItem item = new TL_stories.StoryItem();
        item.dialogId = 42;
        viewer.open(account, context, item, new ArrayList<>(Arrays.asList(42L)), 0, null, null, null, false);
    }
    static void choose(int index) {
        if (BuiltInFeatures.material) ExpressiveActionSheet.last.choose(index);
        else AlertDialog.last.choose(index);
    }
    static void cancel() {
        if (BuiltInFeatures.material) ExpressiveActionSheet.last.cancel();
        else AlertDialog.last.cancel();
    }
    static Runnable priorPrompt() {
        if (BuiltInFeatures.material) {
            ExpressiveActionSheet first = ExpressiveActionSheet.last;
            return () -> first.choose(0);
        }
        AlertDialog.Builder first = AlertDialog.last;
        return () -> first.choose(0);
    }
    static StoryGhostSessionTest ghost(int account) {
        StoryGhostSessionTest viewer = new StoryGhostSessionTest();
        ask(viewer, account, new Context());
        choose(0);
        return viewer;
    }
    static boolean blocked(int account) {
        TL_stories.TL_stories_readStories request = new TL_stories.TL_stories_readStories();
        request.peer = new org.telegram.tgnet.TLRPC.InputPeer();
        request.peer.user_id = 42;
        boolean read = AyuGhostUtils.interceptRequest(account, request, null).blockRequest();
        TL_stories.TL_stories_incrementStoryViews views = new TL_stories.TL_stories_incrementStoryViews();
        views.peer = request.peer;
        check(read == AyuGhostUtils.interceptRequest(account, views, null).blockRequest(),
                "Story views and read receipts disagree about the session");
        return read;
    }

    public static void main(String[] args) {
        String scenario = args[0];
        BuiltInFeatures.material = args.length>1 && Boolean.parseBoolean(args[1]);
        NekoConfig.sendReadStoriesPackets.value = true;
        if (scenario.equals("legacy")) {
            AyuGhostUtils.storyGhostSession = true;
            check(blocked(0) && blocked(1), "Legacy plugin override stopped working");
            StoryGhostSessionTest viewer = ghost(0);
            viewer.releaseStoryGhostSession();
            check(blocked(0) && blocked(1), "Closing a viewer cleared the plugin override");
            AyuGhostUtils.storyGhostSession = false;
            check(!blocked(0) && !blocked(1), "Legacy plugin override could not be disabled");
            return;
        }
        if (Arrays.asList("normal", "cancel", "failed-open", "exception", "prompt-owner", "prompt-context", "logged-out", "prompt-fragment", "normal-owner", "cancel-then-choice").contains(scenario)) {
            StoryGhostSessionTest viewer = new StoryGhostSessionTest();
            Context context = new Context();
            if (scenario.equals("failed-open")) viewer.canOpen = false;
            if (scenario.equals("exception")) viewer.throwOnOpen = true;
            if (scenario.equals("logged-out")) UserConfig.users[0] = 0;
            ask(viewer, 0, context);
            if (scenario.equals("prompt-owner") || scenario.equals("normal-owner")) UserConfig.users[0] = 300;
            if (scenario.equals("prompt-context")) context.safe = false;
            if (scenario.equals("prompt-fragment")) viewer.fragment.isFinished = true;
            try {
                if (scenario.equals("cancel")) cancel();
                else if (scenario.equals("cancel-then-choice")) {cancel(); choose(0);}
                else choose(scenario.equals("normal") || scenario.equals("normal-owner") ? 1 : 0);
            } catch (IllegalStateException expected) {
                check(scenario.equals("exception"), "Unexpected window failure");
            }
            check(!blocked(0) && !blocked(1), "An unopened or ordinary viewer retained ghost mode");
            check(viewer.isShowing == scenario.equals("normal"), "A stale prompt opened for another owner or context");
            return;
        }
        if (scenario.equals("parallel-prompts")) {
            StoryGhostSessionTest viewer = new StoryGhostSessionTest();
            ask(viewer, 0, new Context());
            Runnable firstPrompt = priorPrompt();
            ask(viewer, 0, new Context());
            choose(0);
            firstPrompt.run();
            viewer.releaseStoryGhostSession();
            check(!blocked(0) && !blocked(1), "A stale parallel prompt leaked a ghost session");
            return;
        }
        StoryGhostSessionTest first = ghost(0);
        check(blocked(0), "Ghost viewer did not block story receipts");
        if (scenario.equals("active")) {
            UserConfig.selectedAccount = 1;
            check(blocked(0), "Switching accounts lost the original ghost session");
        } else if (scenario.equals("accounts")) {
            check(!blocked(1), "Ghost viewing crossed accounts");
            StoryGhostSessionTest second = ghost(1);
            first.releaseStoryGhostSession();
            check(!blocked(0) && blocked(1), "Closing one account cleared another account's session");
            second.releaseStoryGhostSession();
        } else if (scenario.equals("two-viewers") || scenario.equals("close-twice")) {
            StoryGhostSessionTest second = ghost(0);
            first.releaseStoryGhostSession();
            if (scenario.equals("close-twice")) first.releaseStoryGhostSession();
            check(blocked(0), "Closing one viewer cleared another viewer's session");
            second.releaseStoryGhostSession();
        } else if (scenario.equals("owner-change")) {
            UserConfig.users[0] = 300;
            check(!blocked(0), "Ghost viewing crossed account owners");
            StoryGhostSessionTest replacement = ghost(0);
            first.releaseStoryGhostSession();
            check(blocked(0), "Old viewer cleared the replacement owner's session");
            replacement.releaseStoryGhostSession();
        } else if (scenario.equals("read-exclusion")) {
            AyuGhostPreferences.readExcluded = true;
            check(blocked(0), "A read exclusion overrode an explicit ghost choice");
        }
        first.releaseStoryGhostSession();
        check(!blocked(0) && !blocked(1), "Last viewer did not release its ghost session");
    }
}
