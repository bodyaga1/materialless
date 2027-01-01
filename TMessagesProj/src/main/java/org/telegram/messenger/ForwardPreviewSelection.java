package org.telegram.messenger;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Forwarding message IDs are scoped to their original account and dialog. */
final class ForwardPreviewSelection {
    static final class Key {
        final int account, id;
        final long dialogId;

        Key(int account, long dialogId, int id) {
            this.account = account;
            this.dialogId = dialogId;
            this.id = id;
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Key)) return false;
            Key key = (Key) other;
            return account == key.account && dialogId == key.dialogId && id == key.id;
        }

        @Override public int hashCode() { return Objects.hash(account, dialogId, id); }
    }

    private final Map<Key, Boolean> states = new HashMap<>();

    void add(Key key, ForwardPreviewSelection previous) {
        states.put(key, previous == null ? true : previous.states.getOrDefault(key, true));
    }

    boolean isSelected(Key key) { return Boolean.TRUE.equals(states.get(key)); }

    int count() {
        int count = 0;
        for (boolean selected : states.values()) if (selected) count++;
        return count;
    }

    boolean toggle(Key key) {
        if (!states.containsKey(key) || isSelected(key) && count() == 1) return false;
        states.put(key, !isSelected(key));
        return true;
    }

    void ensureNotEmpty() {
        if (!states.isEmpty() && count() == 0) {
            for (Map.Entry<Key, Boolean> entry : states.entrySet()) entry.setValue(true);
        }
    }
}
