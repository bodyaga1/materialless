package app.exteraless.feed;

import java.util.ArrayList;
import java.util.HashSet;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

/**
 * Дозагружает старые посты каналов, у которых кончилась локальная история.
 * Раунд запрашивает несколько каналов сразу и завершается, когда ответили все
 * либо истёк таймаут.
 */
final class FeedBackfillCoordinator {

    private static final int MAX_CHANNELS_PER_ROUND = 4;
    private static final int MESSAGES_PER_CHANNEL = 20;
    private static final long ROUND_TIMEOUT_MS = 10000L;
    private static final long RETRY_DELAY_MS = 1000L;
    private static final int MAX_RETRY_SHIFT = 3;

    private final int currentAccount;
    private final Runnable onRoundFinished;
    private int guid;
    private final HashSet<Long> pending = new HashSet<>();
    private final HashSet<Long> exhausted = new HashSet<>();

    private int loadIndex;
    private int roundId;
    private boolean running;
    private boolean roundFailed;
    private int retryShift;
    private Runnable roundTimer;

    public FeedBackfillCoordinator(int currentAccount, Runnable onRoundFinished) {
        this.currentAccount = currentAccount;
        this.onRoundFinished = onRoundFinished;
    }

    private void finishRound() {
        retryShift = roundFailed ? Math.min(MAX_RETRY_SHIFT, retryShift + 1) : 0;
        cancel();
        onRoundFinished.run();
    }

    private void onRoundTimeout(int startedRoundId) {
        if (startedRoundId == roundId && running) {
            // A timeout says nothing about whether the server has older posts.
            roundFailed = true;
            finishRound();
        }
    }

    private void onResult(long dialogId) {
        if (running && pending.remove(dialogId) && pending.isEmpty()) {
            if (roundFailed) {
                // FeedController bounds the number of rounds per page. Space out failures
                // so a disconnected channel cannot cause a tight network retry loop.
                cancelTimer();
                final int startedRoundId = roundId;
                roundTimer = () -> {
                    if (startedRoundId == roundId && running) finishRound();
                };
                AndroidUtilities.runOnUIThread(roundTimer, RETRY_DELAY_MS << retryShift);
            } else {
                finishRound();
            }
        }
    }

    private void cancelTimer() {
        if (roundTimer != null) {
            AndroidUtilities.cancelRunOnUIThread(roundTimer);
            roundTimer = null;
        }
    }

    public void cancel() {
        running = false;
        roundFailed = false;
        roundId++;
        cancelTimer();
        pending.clear();
        if (guid != 0) {
            ConnectionsManager.getInstance(currentAccount).cancelRequestsForGuid(guid);
            guid = 0;
        }
    }

    public void clearExhausted() {
        exhausted.clear();
        retryShift = 0;
    }

    public HashSet<Long> getExhaustedSnapshot() {
        return new HashSet<>(exhausted);
    }

    /**
     * Ошибка запроса завершает ожидание канала в раунде, но не означает конец истории.
     */
    public void onLoadingMessagesFailed(Object... args) {
        if (!running || (Integer) args[0] != guid) {
            return;
        }
        long dialogId = 0;
        Object request = args[1];
        if (request instanceof TLRPC.TL_messages_getHistory) {
            TLRPC.InputPeer peer = ((TLRPC.TL_messages_getHistory) request).peer;
            if (peer != null) {
                long peerId = peer.channel_id != 0 ? peer.channel_id : peer.chat_id;
                dialogId = -peerId;
            }
        }
        if (pending.contains(dialogId)) {
            roundFailed = true;
            onResult(dialogId);
        }
    }

    /**
     * Обработчик {@code NotificationCenter.messagesDidLoad}: неполная страница означает,
     * что у канала больше нечего дозагружать.
     */
    public void onMessagesDidLoad(Object... args) {
        if (!running || (Integer) args[10] != guid) {
            return;
        }
        Long dialogId = (Long) args[0];
        if (!pending.contains(dialogId)) {
            return;
        }
        if (((ArrayList<?>) args[2]).size() < MESSAGES_PER_CHANNEL) {
            exhausted.add(dialogId);
        }
        onResult(dialogId);
    }

    /**
     * Запускает раунд дозагрузки. Каждый элемент списка — пара
     * {@code {dialogId, maxId}}: канал и идентификатор, ниже которого просить историю.
     */
    public void startRound(ArrayList<long[]> candidates) {
        cancel();
        if (candidates.isEmpty()) {
            onRoundFinished.run();
            return;
        }
        guid = ConnectionsManager.generateClassGuid();
        running = true;
        final int startedRoundId = ++roundId;
        pending.clear();

        int channelCount = Math.min(MAX_CHANNELS_PER_ROUND, candidates.size());
        for (int i = 0; i < channelCount; i++) {
            pending.add(candidates.get(i)[0]);
        }
        roundTimer = () -> onRoundTimeout(startedRoundId);
        AndroidUtilities.runOnUIThread(roundTimer, ROUND_TIMEOUT_MS);

        MessagesController messagesController = MessagesController.getInstance(currentAccount);
        for (int i = 0; i < channelCount; i++) {
            long dialogId = candidates.get(i)[0];
            int maxId = (int) candidates.get(i)[1];
            messagesController.loadMessages(dialogId, 0L, false, MESSAGES_PER_CHANNEL, maxId, 0, false, 0,
                    guid, 0, 0, 0, 0L, 0, loadIndex++, false);
        }

    }
}
