package org.telegram.messenger;

import org.telegram.SQLite.SQLiteCursor;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Two adjacent voice-note lookups anchored to the actual playing message.
 * Network search is authoritative (loaded chat history may have gaps);
 * secret chats and offline/error paths use only local media storage.
 */
final class VoiceHistoryNavigation {
    private static final int PAGE_SIZE = 32;
    final MessageObject anchor;
    private final MediaController controller;
    private Runnable changed;
    final Slot previous = new Slot(-1);
    final Slot next = new Slot(1);
    private boolean closed;
    private int pendingDirection;

    private final class Slot {
        final int direction;
        int request;
        Runnable timeout;
        boolean resolved;
        boolean retryable;
        MessageObject target;

        Slot(int direction) {
            this.direction = direction;
        }
    }

    VoiceHistoryNavigation(MediaController controller, MessageObject anchor, Runnable changed) {
        this.controller = controller;
        this.anchor = anchor;
        this.changed = changed;
    }

    boolean active() {
        return !closed && controller.getPlayingMessageObject() == anchor;
    }

    void start() {
        start(previous);
        start(next);
    }

    private boolean remoteEligible() {
        final long topic = anchor.getTopicId();
        return anchor.getId() > 0 && !DialogObject.isEncryptedDialog(anchor.getDialogId())
                && !anchor.scheduled && !anchor.isVoiceOnce()
                && (topic == 0 || anchor.getDialogId() == UserConfig.getInstance(anchor.currentAccount).getClientUserId()
                    || topic > 0 && topic <= Integer.MAX_VALUE);
    }

    private boolean remoteAllowed() {
        return remoteEligible() && ConnectionsManager.getInstance(anchor.currentAccount).getConnectionState() != ConnectionsManager.ConnectionStateWaitingForNetwork;
    }

    private void start(Slot slot) {
        if (!active()) return;
        if (remoteAllowed()) {
            search(slot, anchor.getId());
        } else {
            loadLocal(slot);
        }
    }

    private boolean allowed(MessageObject candidate, Slot slot) {
        return MediaController.voiceNavigationAllowed(anchor, candidate)
                && !candidate.scheduled && !candidate.isRoundVideo()
                && slot.direction * Integer.signum(MediaController.compareVoiceNavigation(anchor, candidate)) < 0;
    }

    // Select the nearest result, independent of response ordering.
    private MessageObject nearer(Slot slot, MessageObject best, MessageObject candidate) {
        if (!allowed(candidate, slot)) return best;
        return best == null || slot.direction * Integer.signum(MediaController.compareVoiceNavigation(candidate, best)) < 0
                ? candidate : best;
    }

    private void search(Slot slot, int cursor) {
        if (!active()) return;
        final int account = anchor.currentAccount;
        final long dialog = anchor.getDialogId();
        final long topic = anchor.getTopicId();
        final TLRPC.TL_messages_search req = new TLRPC.TL_messages_search();
        req.peer = MessagesController.getInstance(account).getInputPeer(dialog);
        if (req.peer == null || req.peer instanceof TLRPC.TL_inputPeerEmpty) {
            loadLocal(slot);
            return;
        }
        req.q = "";
        req.filter = new TLRPC.TL_inputMessagesFilterVoice();
        req.limit = PAGE_SIZE;
        req.offset_id = cursor;
        // Match Telegram's shared-media paging: backward offset_id, forward
        // offset_id + negative add_offset. Additional min/max bounds can shift
        // the search window; strict directional filtering below excludes anchor.
        if (slot.direction == 1) req.add_offset = -PAGE_SIZE;
        if (topic != 0) {
            if (dialog == UserConfig.getInstance(account).getClientUserId()) {
                req.saved_peer_id = MessagesController.getInstance(account).getInputPeer(topic);
                if (req.saved_peer_id == null || req.saved_peer_id instanceof TLRPC.TL_inputPeerEmpty) {
                    loadLocal(slot);
                    return;
                }
                req.flags |= 4;
            } else {
                req.top_msg_id = (int) topic;
                req.flags |= 2;
            }
        }
        ConnectionsManager connection = ConnectionsManager.getInstance(account);
        final int[] token = new int[1];
        token[0] = connection.sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (!active() || slot.resolved || slot.request != token[0]) return;
            slot.request = 0;
            if (slot.timeout != null) AndroidUtilities.cancelRunOnUIThread(slot.timeout);
            slot.timeout = null;
            if (error != null || !(response instanceof TLRPC.messages_Messages)) {
                loadLocal(slot);
                return;
            }
            TLRPC.messages_Messages results = (TLRPC.messages_Messages) response;
            MessagesController messages = MessagesController.getInstance(account);
            messages.putUsers(results.users, false);
            messages.putChats(results.chats, false);
            int rawCount = results.messages.size();
            int boundary = cursor;
            // Keep the raw paging boundary even where deleted, wrong-topic or
            // otherwise ineligible records are removed from the result.
            for (TLRPC.Message message : results.messages) {
                if (message.id > 0) boundary = slot.direction < 0
                        ? Math.min(boundary, message.id) : Math.max(boundary, message.id);
            }
            messages.removeDeletedMessagesFromArray(dialog, results.messages);
            MessageObject best = null;
            for (TLRPC.Message message : results.messages) {
                if (message.id <= 0 || !MessageObject.isVoiceMessage(message)
                        || MessageObject.getDialogId(message) != dialog) continue;
                if (slot.direction < 0 ? message.id >= cursor : message.id <= cursor) continue;
                MessageObject candidate = new MessageObject(account, message, false, true);
                best = nearer(slot, best, candidate);
            }
            if (best != null) {
                resolve(slot, best);
            } else if (rawCount >= PAGE_SIZE && boundary != cursor) {
                search(slot, boundary);
            } else {
                resolve(slot, null);
            }
        }));
        slot.request = token[0];
        // Never allow a stalled connection to leave the transport stuck.
        slot.timeout = () -> {
            if (!active() || slot.resolved || slot.request != token[0]) return;
            connection.cancelRequest(slot.request, true);
            slot.request = 0;
            slot.timeout = null;
            loadLocal(slot);
        };
        AndroidUtilities.runOnUIThread(slot.timeout, 5000);
    }

    private void loadLocal(Slot slot) {
        // If a server lookup failed transiently, allow a later tap to retry
        // rather than treating an incomplete cache as the true end of history.
        slot.retryable = remoteEligible();
        final int account = anchor.currentAccount;
        final long dialog = anchor.getDialogId();
        final long topic = anchor.getTopicId();
        final boolean encrypted = DialogObject.isEncryptedDialog(dialog);
        MessagesStorage storage = MessagesStorage.getInstance(account);
        storage.getStorageQueue().postRunnable(() -> {
            ArrayList<MessageObject> candidates = new ArrayList<>();
            SQLiteCursor cursor = null;
            try {
                // Both media_v4 and media_topics use the existing MEDIA_AUDIO
                // index. It includes round videos, so filter their TL type below.
                int sign = encrypted ? -slot.direction : slot.direction;
                String table = topic != 0 ? "media_topics" : "media_v4";
                String scope = topic != 0 ? " AND m.topic_id = " + topic : "";
                if (!encrypted) scope += " AND m.mid > 0";
                String dateOrder = slot.direction < 0 ? "DESC" : "ASC";
                String dateCmp = slot.direction < 0 ? "<" : ">";
                String idOrder = sign < 0 ? "DESC" : "ASC";
                String idCmp = sign < 0 ? "<" : ">";
                String join = encrypted ? " LEFT JOIN randoms_v2 r ON r.mid = m.mid" : "";
                String extra = encrypted ? ", r.random_id" : "";
                cursor = storage.getDatabase().queryFinalized(String.format(Locale.US,
                        "SELECT m.data, m.mid%s FROM %s m%s WHERE m.uid = %d%s AND m.type = %d AND (m.date %s %d OR (m.date = %d AND m.mid %s %d)) ORDER BY m.date %s, m.mid %s",
                        extra, table, join, dialog, scope, MediaDataController.MEDIA_AUDIO,
                        dateCmp, anchor.messageOwner.date, anchor.messageOwner.date, idCmp, anchor.getId(), dateOrder, idOrder));
                while (cursor.next()) {
                    NativeByteBuffer data = cursor.byteBufferValue(0);
                    if (data == null) continue;
                    TLRPC.Message message;
                    try {
                        message = TLRPC.Message.TLdeserialize(data, data.readInt32(false), false);
                        if (message != null) message.readAttachPath(data, UserConfig.getInstance(account).clientUserId);
                    } finally {
                        data.reuse();
                    }
                    if (message == null || !MessageObject.isVoiceMessage(message)) continue;
                    message.id = cursor.intValue(1);
                    message.dialog_id = dialog;
                    if (encrypted) message.random_id = cursor.longValue(2);
                    MessageObject candidate = new MessageObject(account, message, false, true);
                    if (!allowed(candidate, slot)) continue;
                    candidates.add(candidate);
                    break;
                }
            } catch (Exception e) {
                FileLog.e(e);
            } finally {
                if (cursor != null) cursor.dispose();
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (!active() || slot.resolved) return;
                MessageObject best = nearer(slot, null, controller.voiceNavigationTarget(anchor, slot.direction));
                for (MessageObject candidate : candidates) best = nearer(slot, best, candidate);
                resolve(slot, best);
            });
        });
    }

    private void resolve(Slot slot, MessageObject target) {
        if (!active()) return;
        slot.target = target == null ? null : controller.canonicalVoiceNavigationTarget(anchor, target);
        target = slot.target;
        slot.resolved = true;
        if (pendingDirection == slot.direction) {
            pendingDirection = 0;
            if (target != null && controller.playVoiceNavigationTarget(anchor, target)) return;
        }
        if (changed != null) changed.run();
    }

    boolean canSkip(int direction) {
        Slot slot = direction == -1 ? previous : next;
        return active() && (!slot.resolved || slot.target != null || slot.retryable);
    }

    boolean skip(int direction) {
        if (!active()) return false;
        Slot slot = direction == -1 ? previous : next;
        if (!slot.resolved) {
            // Last requested direction wins; repeat taps do not queue multiple skips.
            pendingDirection = direction;
            return true;
        }
        if (slot.target == null && slot.retryable) {
            slot.resolved = false;
            slot.retryable = false;
            pendingDirection = direction;
            start(slot);
            return true;
        }
        pendingDirection = 0;
        return slot.target != null && controller.playVoiceNavigationTarget(anchor, slot.target);
    }

    void close() {
        closed = true;
        changed = null;
        pendingDirection = 0;
        if (previous.timeout != null) AndroidUtilities.cancelRunOnUIThread(previous.timeout);
        if (next.timeout != null) AndroidUtilities.cancelRunOnUIThread(next.timeout);
        previous.timeout = next.timeout = null;
        ConnectionsManager connection = ConnectionsManager.getInstance(anchor.currentAccount);
        if (previous.request != 0) connection.cancelRequest(previous.request, true);
        if (next.request != 0) connection.cancelRequest(next.request, true);
        previous.request = next.request = 0;
    }
}
