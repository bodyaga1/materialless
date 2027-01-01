/*
 * This is the source code of AyuGram for Android.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright @Radolyn, 2023
 */

package com.radolyn.ayugram.messages;


import android.os.Looper;

import org.telegram.messenger.ChatObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;

import tw.nekomimi.nekogram.NekoConfig;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import xyz.nextalone.nagram.NaConfig;

public class AyuSavePreferences {
    public static final String saveExclusionPrefix = "saveDeletedExclusion_";
    public static final String saveEditedExclusionPrefix = "saveEditedExclusion_";
    private final TLRPC.Message message;
    private final int accountId;
    private final UserConfig.AccountSession ownerSession;
    private long dialogId = -1;
    private long topicId = -1;
    private int messageId = -1;
    private int requestCatchTime = -1;

    public AyuSavePreferences(TLRPC.Message msg, int accountId, long dialogId, long topicId, int messageId, int requestCatchTime) {
        this.message = msg;
        this.accountId = accountId;
        this.ownerSession = UserConfig.getInstance(accountId).getAccountSession();

        if (msg == null) {
            return;
        }

        this.dialogId = dialogId;
        this.topicId = topicId;
        this.messageId = messageId;
        this.requestCatchTime = requestCatchTime;
    }

    public AyuSavePreferences(TLRPC.Message msg, int accountId) {
        this.message = msg;
        this.accountId = accountId;
        this.ownerSession = UserConfig.getInstance(accountId).getAccountSession();

        if (msg == null) {
            return;
        }

        this.dialogId = msg.dialog_id;
        this.topicId = MessageObject.getTopicId(accountId, msg, false);
        this.messageId = msg.id;
        this.requestCatchTime = (int) (System.currentTimeMillis() / 1000);
    }

    public static boolean saveDeletedMessageFor(int accountId, long dialogId, MessageObject messageObject) {
        if (messageObject != null && messageObject.messageOwner != null && messageObject.messageOwner.from_id != null) {
            return saveDeletedMessageFor(accountId, dialogId, messageObject.messageOwner.from_id.user_id);
        }
        return saveDeletedMessageFor(accountId, dialogId, 0);
    }

    public static boolean saveDeletedMessageFor(int accountId, long dialogId, long userId) {
        if (!NaConfig.INSTANCE.getEnableSaveDeletedMessages().Bool()) {
            return false;
        }

        if (isSaveDeletedSkipped(accountId, dialogId, userId)) {
            return false;
        }

        if (!saveDeletedForDialogKind(accountId, dialogId) || !saveInDialogFolder(accountId, dialogId)) {
            return false;
        }

        if (userId != 0) {
            var fromUser = MessagesController.getInstance(accountId).getUser(userId);
            if (fromUser != null) {
                return !fromUser.bot || NaConfig.INSTANCE.getSaveDeletedMessageForBotUser().Bool();
            } else {
                final MessagesStorage messagesStorage = MessagesStorage.getInstance(accountId);
                TLRPC.User storedUser = null;
                if (Thread.currentThread() == messagesStorage.getStorageQueue()) {
                    storedUser = messagesStorage.getUser(userId);
                } else if (Looper.myLooper() != Looper.getMainLooper()) {
                    final CountDownLatch countDownLatch = new CountDownLatch(1);
                    final TLRPC.User[] user = {null};
                    messagesStorage.getStorageQueue().postRunnable(() -> {
                        user[0] = messagesStorage.getUser(userId);
                        countDownLatch.countDown();
                    });
                    try {
                        if (countDownLatch.await(2, TimeUnit.SECONDS)) {
                            storedUser = user[0];
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                if (storedUser != null) {
                    return !storedUser.bot || NaConfig.INSTANCE.getSaveDeletedMessageForBotUser().Bool();
                }
            }
        }

        var user = MessagesController.getInstance(accountId).getUser(Math.abs(dialogId));
        if (user == null) {
            return true;
        }

        return !user.bot || NaConfig.INSTANCE.getSaveDeletedMessageForBot().Bool();
    }

    private static boolean saveDeletedForDialogKind(int accountId, long dialogId) {
        if (dialogId >= 0) {
            return NaConfig.INSTANCE.getSaveDeletedInPrivateChats().Bool();
        }
        var chat = MessagesController.getInstance(accountId).getChat(-dialogId);
        if (chat == null) {
            return true;
        }
        return ChatObject.isChannelAndNotMegaGroup(chat)
                ? NaConfig.INSTANCE.getSaveDeletedInChannels().Bool()
                : NaConfig.INSTANCE.getSaveDeletedInGroups().Bool();
    }

    public static boolean saveInDialogFolder(int accountId, long dialogId) {
        if (NaConfig.INSTANCE.getSaveInArchivedChats().Bool()) {
            return true;
        }
        try {
            TLRPC.Dialog dialog = MessagesController.getInstance(accountId).dialogs_dict.get(dialogId);
            return dialog == null || dialog.folder_id != 1;
        } catch (Exception e) {
            return true;
        }
    }

    private static String preferenceKey(int account, String prefix, long dialogId) {
        long owner = UserConfig.getInstance(account).getClientUserId();
        return owner == 0 ? null : "ayuScoped_" + prefix + owner + "_" + dialogId;
    }

    private static void setMarked(int account, String prefix, long dialogId, boolean value) {
        String key = preferenceKey(account, prefix, dialogId);
        if (key != null) NekoConfig.getPreferences().edit().putBoolean(key, value).apply();
    }

    private static boolean getMarked(int account, String prefix, long dialogId, boolean onlySelected) {
        String key = preferenceKey(account, prefix, dialogId);
        if (key == null) return !onlySelected;
        if (NekoConfig.getPreferences().contains(key)) return NekoConfig.getPreferences().getBoolean(key, false);
        // Keep ambiguous legacy exclusions restrictive; never turn a legacy
        // inclusion into permission to collect data on a different account.
        return !onlySelected && NekoConfig.getPreferences().getBoolean(prefix + Math.abs(dialogId), false);
    }

    public static void setSaveDeletedExclusion(int account, long chatId, boolean value) {
        setMarked(account, saveExclusionPrefix, chatId, value);
    }

    public static boolean getSaveDeletedExclusion(int account, long chatId) {
        return getMarked(account, saveExclusionPrefix, chatId, NaConfig.INSTANCE.getSaveDeletedExceptionsMode().Int() == 1);
    }

    public static boolean isSaveDeletedSkipped(int account, long dialogId, long userId) {
        boolean marked = getSaveDeletedExclusion(account, dialogId) || userId != 0 && getSaveDeletedExclusion(account, userId);
        return NaConfig.INSTANCE.getSaveDeletedExceptionsMode().Int() == 1 ? !marked : marked;
    }

    public static void setSaveEditedExclusion(int account, long chatId, boolean value) {
        setMarked(account, saveEditedExclusionPrefix, chatId, value);
    }

    public static boolean getSaveEditedExclusion(int account, long chatId) {
        return getMarked(account, saveEditedExclusionPrefix, chatId, NaConfig.INSTANCE.getSaveEditedExceptionsMode().Int() == 1);
    }

    public static boolean saveEditedMessageFor(int account, long dialogId, long userId) {
        boolean marked = getSaveEditedExclusion(account, dialogId) || userId != 0 && getSaveEditedExclusion(account, userId);
        return NaConfig.INSTANCE.getSaveEditedExceptionsMode().Int() == 1 ? marked : !marked;
    }

    public TLRPC.Message getMessage() {
        return message;
    }

    public int getAccountId() {
        return accountId;
    }

    public long getUserId() {
        return ownerSession.userId;
    }

    /** The queued disk job belongs to this login, not merely this reusable account slot. */
    public boolean isCurrentOwner() {
        return UserConfig.getInstance(accountId).matchesAccountSession(ownerSession);
    }

    public long getDialogId() {
        return dialogId;
    }

    public void setDialogId(long dialogId) {
        if (dialogId == 0) {
            return;
        }
        this.dialogId = dialogId;
    }

    public long getTopicId() {
        return topicId;
    }

    public int getMessageId() {
        return messageId;
    }

    public int getRequestCatchTime() {
        return requestCatchTime;
    }

    public long getFromUserId() {
        if (message == null || message.from_id == null) {
            return 0;
        }
        return message.from_id.user_id;
    }

}
