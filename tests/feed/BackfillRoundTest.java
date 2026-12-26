package app.exteraless.feed;

import java.util.*;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;

public class BackfillRoundTest {
    static ArrayList<long[]> candidates(long dialogId) {
        return new ArrayList<>(Collections.singletonList(new long[]{dialogId, 100}));
    }
    static Object[] page(int guid, long dialogId) {
        Object[] args = new Object[11];
        args[0] = dialogId;
        args[2] = new ArrayList<>();
        args[10] = guid;
        return args;
    }
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    public static void main(String[] args) {
        int[] finished = {0};
        FeedBackfillCoordinator backfill = new FeedBackfillCoordinator(0, () -> finished[0]++);
        backfill.startRound(candidates(-42));
        int first = MessagesController.lastGuid;
        Runnable timeout = AndroidUtilities.tasks.remove(0);
        backfill.cancel();
        backfill.startRound(candidates(-42));
        int second = MessagesController.lastGuid;
        backfill.onMessagesDidLoad(page(first, -42));
        check(finished[0] == 0, "Canceled round response finished the next round");
        check(backfill.getExhaustedSnapshot().isEmpty(), "Canceled round response exhausted a current channel");
        timeout.run();
        check(finished[0] == 0, "Old timeout finished the next round");
        backfill.onMessagesDidLoad(page(second, -42));
        check(finished[0] == 1, "Current round did not finish");
        backfill.clearExhausted();
        TLRPC.TL_messages_getHistory late = new TLRPC.TL_messages_getHistory();
        late.peer = new TLRPC.InputPeer(); late.peer.channel_id = 42;
        backfill.onLoadingMessagesFailed(second, late);
        check(backfill.getExhaustedSnapshot().isEmpty(), "Finished round failure changed exhaustion state");
        backfill.startRound(new ArrayList<>());
        check(finished[0] == 2, "Empty round waited for a timeout");
        backfill.startRound(candidates(-42));
        int failed = MessagesController.lastGuid;
        backfill.onLoadingMessagesFailed(failed, late);
        check(backfill.getExhaustedSnapshot().isEmpty(), "Network failure incorrectly exhausted channel");
        check(finished[0] == 2 && AndroidUtilities.tasks.size() == 1
                && AndroidUtilities.lastDelay == 1000, "Immediate failure did not back off");
        AndroidUtilities.tasks.remove(0).run();
        check(finished[0] == 3, "Retry backoff failed to release paging");
        backfill.startRound(candidates(-42));
        int retry = MessagesController.lastGuid;
        check(retry != failed, "Retry reused request GUID");
        backfill.onLoadingMessagesFailed(failed, late);
        check(finished[0] == 3 && AndroidUtilities.lastDelay == 10000, "Stale failure altered retry");
        backfill.onLoadingMessagesFailed(retry, late);
        check(AndroidUtilities.tasks.size() == 1 && AndroidUtilities.lastDelay == 2000, "Repeated failures did not back off");
        Runnable canceledRetry = AndroidUtilities.tasks.remove(0);
        backfill.cancel();
        backfill.startRound(candidates(-42));
        canceledRetry.run();
        check(finished[0] == 3, "Canceled backoff finished the next round");
        int timedOut = MessagesController.lastGuid;
        AndroidUtilities.tasks.remove(0).run();
        check(finished[0] == 4 && backfill.getExhaustedSnapshot().isEmpty(), "Timeout incorrectly exhausted channel");
        backfill.startRound(candidates(-42));
        int recovered = MessagesController.lastGuid;
        backfill.onMessagesDidLoad(page(timedOut, -42));
        check(finished[0] == 4, "Late successful page from timed-out round finished retry");
        backfill.onMessagesDidLoad(page(recovered, -42));
        check(finished[0] == 5 && backfill.getExhaustedSnapshot().contains(-42L),
                "Only actual successful short page should exhaust history");
        check(AndroidUtilities.tasks.isEmpty(), "Finished round left a scheduled callback");
        System.out.println("Feed backfill rounds: all checks passed");
    }
}
