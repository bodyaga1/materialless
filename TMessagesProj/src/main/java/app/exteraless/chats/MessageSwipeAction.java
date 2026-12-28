package app.exteraless.chats;

import org.telegram.messenger.R;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * Ordered swipe actions, inspired by exteraGram's configurable swipe menu.
 * @see <a href="https://github.com/exteraSquad/exteraGram/tree/b4d852f">exteraGram</a>
 */
public enum MessageSwipeAction {
    REACTION(R.drawable.msg_reactions2, R.string.DoubleTapSetting),
    REPLY(R.drawable.menu_reply, R.string.Reply),
    COPY(R.drawable.msg_copy, R.string.Copy),
    FORWARD(R.drawable.msg_forward, R.string.Forward),
    EDIT(R.drawable.msg_edit, R.string.Edit),
    SAVE(R.drawable.msg_saved, R.string.Save),
    REPEAT(R.drawable.msg_repeat, R.string.OEChatsSwipeRepeat),
    DELETE(R.drawable.msg_delete, R.string.Delete),
    TRANSLATE(R.drawable.msg_translate, R.string.TranslateMessage);

    public final int iconRes;
    public final int titleRes;

    MessageSwipeAction(int iconRes, int titleRes) {
        this.iconRes = iconRes;
        this.titleRes = titleRes;
    }

    /** Explicit opt-in; never auto-enable a destructive action on upgrade. */
    public static List<MessageSwipeAction> recommended() {
        return List.of(REPLY, COPY, EDIT, REPEAT, DELETE);
    }

    public static List<MessageSwipeAction> enabled() {
        ChatsConfig.ensureLoaded();
        Object stored = ChatsConfig.messageSwipeActions.value;
        return stored instanceof String value ? decode(value) : List.of();
    }

    static List<MessageSwipeAction> decode(String value) {
        if (value == null || value.isEmpty() || value.length() > 128) return List.of();
        ArrayList<MessageSwipeAction> selected = new ArrayList<>();
        EnumSet<MessageSwipeAction> seen = EnumSet.noneOf(MessageSwipeAction.class);
        // Stable names, not ordinals. Invalid imports fail closed to the stock swipe gesture.
        try {
            for (String name : value.split(",", -1)) {
                MessageSwipeAction action = valueOf(name);
                if (!seen.add(action)) return List.of();
                selected.add(action);
            }
        } catch (IllegalArgumentException malformed) {
            return List.of();
        }
        return List.copyOf(selected);
    }

    public static void setEnabled(List<MessageSwipeAction> actions) {
        if (actions == null) return;
        EnumSet<MessageSwipeAction> seen = EnumSet.noneOf(MessageSwipeAction.class);
        StringBuilder encoded = new StringBuilder();
        for (MessageSwipeAction action : actions) {
            if (action == null || !seen.add(action)) return;
            if (encoded.length() != 0) encoded.append(',');
            encoded.append(action.name());
        }
        ChatsConfig.ensureLoaded();
        ChatsConfig.messageSwipeActions.setConfigString(encoded.toString());
    }

    public static boolean loop() {
        ChatsConfig.ensureLoaded();
        return Boolean.TRUE.equals(ChatsConfig.messageSwipeLoop.value);
    }

    public static void setLoop(boolean value) {
        ChatsConfig.ensureLoaded();
        ChatsConfig.messageSwipeLoop.setConfigBool(value);
    }

    public static boolean reversed() {
        ChatsConfig.ensureLoaded();
        return Boolean.TRUE.equals(ChatsConfig.messageSwipeReversed.value);
    }

    public static void setReversed(boolean value) {
        ChatsConfig.ensureLoaded();
        ChatsConfig.messageSwipeReversed.setConfigBool(value);
    }
}
