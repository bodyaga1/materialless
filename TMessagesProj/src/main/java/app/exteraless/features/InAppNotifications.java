package app.exteraless.features;

import android.content.Context;
import android.os.Bundle;
import android.os.Vibrator;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;

import app.exteraless.appearance.FloatingDockConfig;

/**
 * Встроенные уведомления в приложении: вместо системного уведомления сверху или снизу
 * показывается плашка с аватаркой, названием чата и текстом сообщения.
 */
public final class InAppNotifications implements NotificationCenter.NotificationCenterDelegate {

    private static InAppNotifications instance;

    public static void start() {
        if (instance != null) {
            return;
        }
        instance = new InAppNotifications();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            NotificationCenter.getInstance(a).addObserver(instance, NotificationCenter.didReceiveNewMessages);
        }
    }

    /** Системные уведомления глушатся, пока приложение открыто и включены плашки. */
    public static boolean shouldSuppressSystemNotification() {
        return BuiltInFeatures.inAppEnabled()
                && BuiltInFeatures.boolDefaultTrue(BuiltInFeatures.IGNORE_SYSTEM)
                && !ApplicationLoader.mainInterfacePaused;
    }

    private static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id != NotificationCenter.didReceiveNewMessages || !BuiltInFeatures.inAppEnabled()
                || ApplicationLoader.mainInterfacePaused) {
            return;
        }
        try {
            long dialogId = (Long) args[0];
            ArrayList<MessageObject> messages = (ArrayList<MessageObject>) args[1];
            if (messages == null || messages.isEmpty()) {
                return;
            }
            handle(account, dialogId, messages.get(0));
        } catch (Throwable ignore) {
        }
    }

    private void handle(int account, long dialogId, MessageObject message) {
        BaseFragment fragment = LaunchActivity.getLastFragment();
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        if (fragment instanceof ChatActivity && ((ChatActivity) fragment).getDialogId() == dialogId) {
            return;
        }
        if (message.isOut() || message.messageOwner == null) {
            return;
        }
        if (BuiltInFeatures.boolDefaultTrue(BuiltInFeatures.CURRENT_ACCOUNT_ONLY)
                && account != UserConfig.selectedAccount) {
            return;
        }
        MessagesController mc = MessagesController.getInstance(account);

        TLObject object;
        String title;
        String senderName = "";
        boolean isChat = dialogId < 0;
        if (isChat) {
            TLRPC.Chat chat = mc.getChat(-dialogId);
            if (chat == null || chat.kicked || chat.left || chat.deactivated) {
                return;
            }
            boolean channel = ChatObject.isChannel(chat) && !chat.megagroup;
            if (channel ? !BuiltInFeatures.boolDefaultTrue(BuiltInFeatures.SOURCE_CHANNELS)
                    : !BuiltInFeatures.boolDefaultTrue(BuiltInFeatures.SOURCE_GROUPS)) {
                return;
            }
            object = chat;
            title = chat.title;
            long fromId = message.getFromChatId();
            if (fromId > 0) {
                TLRPC.User from = mc.getUser(fromId);
                if (from != null) {
                    senderName = from.first_name == null ? "" : from.first_name;
                }
            }
        } else {
            TLRPC.User user = mc.getUser(dialogId);
            if (user == null) {
                return;
            }
            if (user.bot ? !BuiltInFeatures.boolDefaultTrue(BuiltInFeatures.SOURCE_BOTS)
                    : !BuiltInFeatures.boolDefaultTrue(BuiltInFeatures.SOURCE_PRIVATE)) {
                return;
            }
            object = user;
            title = user.first_name == null ? "" : user.first_name;
        }

        if (!BuiltInFeatures.bool(BuiltInFeatures.NOTIFY_ALL, false) && !matchesFilters(mc, account, dialogId, message)) {
            return;
        }

        show(fragment, account, object, title, senderName, message, dialogId);
        vibrate();
    }

    private boolean matchesFilters(MessagesController mc, int account, long dialogId, MessageObject message) {
        boolean ok = false;
        if (BuiltInFeatures.boolDefaultTrue(BuiltInFeatures.NOTIFY_UNMUTED)) {
            ok = !mc.isDialogMuted(dialogId, message.getTopicId());
        }
        if (!ok && BuiltInFeatures.boolDefaultTrue(BuiltInFeatures.NOTIFY_MENTIONS)) {
            ok = message.messageOwner.mentioned;
        }
        if (!ok && BuiltInFeatures.boolDefaultTrue(BuiltInFeatures.NOTIFY_ONLY_PRIVATE)) {
            ok = dialogId > 0;
        }
        if (!ok && BuiltInFeatures.boolDefaultTrue(BuiltInFeatures.NOTIFY_ARCHIVE)) {
            TLRPC.Dialog dialog = mc.dialogs_dict.get(dialogId);
            ok = dialog != null && dialog.folder_id == 1;
        }
        return ok;
    }

    private int durationMs() {
        switch (BuiltInFeatures.integer(BuiltInFeatures.DURATION, 0)) {
            case 1:
                return 2750;
            case 2:
                return 5000;
            default:
                return 1500;
        }
    }

    private void show(BaseFragment fragment, int account, TLObject object, String title,
                      String senderName, MessageObject message, long dialogId) {
        Context context = fragment.getContext();
        Theme.ResourcesProvider rp = fragment.getResourceProvider();
        int maxLines = Math.max(1, BuiltInFeatures.integer(BuiltInFeatures.MAX_LINES, 2));

        String prefix = !TextUtils.isEmpty(senderName) && !senderName.equals(title) ? senderName + ": " : "";
        CharSequence body = message.messageText == null ? "" : message.messageText;
        CharSequence text = TextUtils.isEmpty(prefix) ? body : prefix + body;

        Bulletin.UsersLayout layout = new Bulletin.UsersLayout(context, true, rp);
        layout.avatarsImageView.setCount(1);
        layout.avatarsImageView.setObject(0, account, object);
        layout.avatarsImageView.setTranslationX(AndroidUtilities.dp(4));
        layout.avatarsImageView.setScaleX(1.2f);
        layout.avatarsImageView.setScaleY(1.2f);
        layout.avatarsImageView.commitTransition(false);

        layout.textView.setText(title);
        layout.textView.setSingleLine(true);
        layout.textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        layout.textView.setTypeface(AndroidUtilities.bold());
        layout.textView.setEllipsize(TextUtils.TruncateAt.END);

        layout.subtitleView.setText(text);
        layout.subtitleView.setSingleLine(maxLines == 1);
        layout.subtitleView.setMaxLines(maxLines);
        layout.subtitleView.setEllipsize(TextUtils.TruncateAt.END);
        layout.subtitleView.setTextColor(Theme.getColor(Theme.key_chats_message, rp));

        int action = BuiltInFeatures.integer(BuiltInFeatures.BUTTON_ACTION, 0);
        Bulletin.UndoButton button = new Bulletin.UndoButton(context, true, rp);
        button.setText(action == 1 ? tr("Прочитано", "Read") : tr("Открыть", "Open"));
        button.setUndoAction(() -> runAction(fragment, account, dialogId, message, action));
        layout.setButton(button);

        Bulletin bulletin = BulletinFactory.of(fragment).create(layout, durationMs());

        // нажатие в любом месте плашки открывает чат
        final View.OnClickListener openChat = v -> {
            openChat(fragment, dialogId, message);
            bulletin.hide();
        };
        layout.setOnClickListener(openChat);
        layout.textView.setOnClickListener(openChat);
        layout.subtitleView.setOnClickListener(openChat);
        layout.avatarsImageView.setOnClickListener(openChat);
        if (BuiltInFeatures.boolDefaultTrue(BuiltInFeatures.BLUR)) {
            bulletin.allowBlur();
        }
        boolean top = BuiltInFeatures.boolDefaultTrue(BuiltInFeatures.POSITION_TOP);
        AndroidUtilities.runOnUIThread(() -> bulletin.show(top));
    }

    private void runAction(BaseFragment fragment, int account, long dialogId, MessageObject message, int action) {
        if (action == 1) {
            MessagesController.getInstance(account).markDialogAsRead(dialogId, message.getId(), message.getId(),
                    message.messageOwner.date, false, 0, 0, true, 0);
            return;
        }
        openChat(fragment, dialogId, message);
    }

    private void openChat(BaseFragment fragment, long dialogId, MessageObject message) {
        Bundle args = new Bundle();
        if (dialogId > 0) {
            args.putLong("user_id", dialogId);
        } else {
            args.putLong("chat_id", -dialogId);
        }
        args.putInt("message_id", message.getId());
        fragment.presentFragment(new ChatActivity(args));
    }

    private void vibrate() {
        if (!BuiltInFeatures.boolDefaultTrue(BuiltInFeatures.VIBRATION)) {
            return;
        }
        try {
            Vibrator vibrator = (Vibrator) ApplicationLoader.applicationContext.getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator != null && vibrator.hasVibrator()) {
                long[] power = {10, 50, 100};
                int i = Math.max(0, Math.min(2, BuiltInFeatures.integer(BuiltInFeatures.VIBRATION_POWER, 0)));
                vibrator.vibrate(power[i]);
            }
        } catch (Throwable ignore) {
        }
    }
}
