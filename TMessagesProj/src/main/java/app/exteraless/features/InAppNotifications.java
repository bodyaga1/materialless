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
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.Forum.ForumUtilities;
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
                || ApplicationLoader.mainInterfacePaused
                || (args.length > 2 && Boolean.TRUE.equals(args[2]))
                || (args.length > 3 && args[3] instanceof Number && ((Number) args[3]).intValue() != ChatActivity.MODE_DEFAULT)) {
            return;
        }
        try {
            long dialogId = (Long) args[0];
            ArrayList<MessageObject> messages = (ArrayList<MessageObject>) args[1];
            if (messages == null || messages.isEmpty()) {
                return;
            }
            handle(account, dialogId, messages);
        } catch (Throwable ignore) {
        }
    }

    private void handle(int account, long dialogId, ArrayList<MessageObject> messages) {
        if (!UserConfig.isValidAccount(account) || tw.nekomimi.nekogram.helpers.PasscodeHelper.isAccountHidden(account)) {
            return;
        }
        BaseFragment fragment = LaunchActivity.getLastFragment();
        if (fragment == null || fragment.isFinished || fragment.getParentActivity() == null) {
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

        final boolean all = BuiltInFeatures.bool(BuiltInFeatures.NOTIFY_ALL, false);
        MessageObject message = null;
        for (MessageObject candidate : messages) {
            if (candidate == null || candidate.messageOwner == null || candidate.isOut() || !candidate.isUnread()) {
                continue;
            }
            if (message != null && (candidate.messageOwner.date < message.messageOwner.date
                    || candidate.messageOwner.date == message.messageOwner.date && candidate.getId() <= message.getId())) {
                continue;
            }
            if (fragment instanceof ChatActivity && fragment.getCurrentAccount() == account
                    && ((ChatActivity) fragment).getDialogId() == dialogId
                    && ((ChatActivity) fragment).getTopicId() == candidate.getTopicId()) {
                continue;
            }
            if (all || matchesFilters(mc, account, dialogId, candidate)) {
                message = candidate;
            }
        }
        if (message == null) {
            return;
        }
        long topicId = message.getTopicId();
        if (isChat && message.getFromChatId() > 0) {
            TLRPC.User from = mc.getUser(message.getFromChatId());
            if (from != null) {
                senderName = from.first_name == null ? "" : from.first_name;
            }
        }

        if (topicId != 0 && BuiltInFeatures.boolDefaultTrue(BuiltInFeatures.SHOW_TOPICS)) {
            TLRPC.TL_forumTopic topic = mc.getTopicsController().findTopic(-dialogId, topicId);
            if (topic != null && !TextUtils.isEmpty(topic.title)) {
                title += " · " + topic.title;
            }
        }

        show(fragment, account, object, title, senderName, message, dialogId);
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
        UserConfig.AccountSession session = UserConfig.getInstance(account).getAccountSession();
        View container = fragment.getBulletinLayoutContainer();
        if (!canUseOrigin(fragment, account, session) || container == null) {
            return;
        }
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
        button.setUndoAction(() -> runAction(fragment, account, session, dialogId, message, action));
        layout.setButton(button);

        Bulletin bulletin = BulletinFactory.of(fragment).create(layout, durationMs());

        // нажатие в любом месте плашки открывает чат
        final View.OnClickListener openChat = v -> {
            openChat(fragment, account, session, dialogId, message);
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
        AndroidUtilities.runOnUIThread(() -> {
            if (!canUseOrigin(fragment, account, session) || fragment.getBulletinLayoutContainer() != container
                    || !container.isAttachedToWindow()) {
                return;
            }
            bulletin.show(top);
            if (bulletin.isShowing()) {
                vibrate();
            }
        });
    }

    private void runAction(BaseFragment fragment, int account, UserConfig.AccountSession session, long dialogId, MessageObject message, int action) {
        if (!canUseOrigin(fragment, account, session)) {
            return;
        }
        if (action == 1) {
            MessagesController.getInstance(account).markDialogAsRead(dialogId, message.getId(), message.getId(),
                    message.messageOwner.date, false, message.getTopicId(), 0, true, 0);
            return;
        }
        openChat(fragment, account, session, dialogId, message);
    }

    private static boolean canUseOrigin(BaseFragment fragment, int account, UserConfig.AccountSession session) {
        return BuiltInFeatures.inAppEnabled() && !ApplicationLoader.mainInterfacePaused
                && fragment != null && !fragment.isFinished && fragment.getParentActivity() != null
                && fragment == LaunchActivity.getLastFragment()
                && UserConfig.isValidAccount(account)
                && UserConfig.getInstance(account).matchesAccountSession(session)
                && !tw.nekomimi.nekogram.helpers.PasscodeHelper.isAccountHidden(account);
    }

    private void openChat(BaseFragment fragment, int account, UserConfig.AccountSession session, long dialogId, MessageObject message) {
        if (!canUseOrigin(fragment, account, session)) {
            return;
        }
        final int selectedAccount = UserConfig.selectedAccount;
        Bundle args = new Bundle();
        if (dialogId > 0) {
            args.putLong("user_id", dialogId);
        } else {
            args.putLong("chat_id", -dialogId);
        }
        args.putInt("message_id", message.getId());
        long topicId = message.getTopicId();
        MessagesController mc = MessagesController.getInstance(account);
        if (topicId != 0 && mc.getTopicsController().findTopic(-dialogId, topicId) == null) {
            TLRPC.TL_forumTopic missing = new TLRPC.TL_forumTopic();
            missing.id = (int) topicId;
            missing.from_id = message.messageOwner.saved_peer_id;
            ArrayList<TLRPC.TL_forumTopic> topics = new ArrayList<>();
            topics.add(missing);
            mc.getTopicsController().reloadTopics(-dialogId, topics,
                    () -> presentChat(fragment, account, session, selectedAccount, dialogId, topicId, args));
            return;
        }
        presentChat(fragment, account, session, selectedAccount, dialogId, topicId, args);
    }

    private void presentChat(BaseFragment fragment, int account, UserConfig.AccountSession session, int selectedAccount,
                             long dialogId, long topicId, Bundle args) {
        if (!canUseOrigin(fragment, account, session) || selectedAccount != UserConfig.selectedAccount) {
            return;
        }
        ChatActivity chat = new ChatActivity(args);
        chat.setCurrentAccount(account);
        if (topicId != 0) {
            MessagesController mc = MessagesController.getInstance(account);
            TLRPC.TL_forumTopic topic = mc.getTopicsController().findTopic(-dialogId, topicId);
            TLRPC.Chat sourceChat = dialogId < 0 ? mc.getChat(-dialogId) : null;
            if (ChatObject.isMonoForum(sourceChat)) {
                if (topic != null && ChatObject.canManageMonoForum(account, sourceChat)) {
                    chat.setSavedDialog(topicId);
                    chat.setMonoForumThreadMessages(topic.read_inbox_max_id, topic.read_outbox_max_id, topic);
                }
            } else if (topic != null && topic.topicStartMessage != null) {
                ForumUtilities.applyTopic(chat, MessagesStorage.TopicKey.of(dialogId, topicId));
            }
        }
        fragment.presentFragment(chat);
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
