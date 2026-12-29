package app.exteraless.premium;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import tw.nekomimi.nekogram.NekoConfig;

public final class LocalPremiumReactions {
    private static final String HEX = "0123456789abcdef";
    private static final Map<ChatKey, Map<String, List<LocalReaction>>> reactionsByChat = new LinkedHashMap<>(16, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<ChatKey, Map<String, List<LocalReaction>>> eldest) {
            return size() > 16;
        }
    };

    private LocalPremiumReactions() {}

    private record ChatKey(long self, long peer) {}

    private record LocalReaction(long actor, long emoji) {}

    public static boolean supportsPeer(int account, long peer) {
        TLRPC.User user = peer > 0 ? MessagesController.getInstance(account).getUser(peer) : null;
        return user != null && !user.bot && !user.deleted && peer != UserConfig.getInstance(account).getClientUserId();
    }

    public static boolean canChoose(int account, MessageObject message) {
        return canChoose(account, message, 0);
    }

    public static boolean canChoose(int account, MessageObject message, long emoji) {
        if (!NekoConfig.localPremium.Bool() || UserConfig.getInstance(account).isPremium()) return false;
        if (message != null && message.getDialogId() < 0) {
            return groupKey(account, message) != null && allowsGroupEmoji(account, message, emoji);
        }
        return key(account, message) != null;
    }

    public static boolean shouldHandle(int account, MessageObject message, long emoji) {
        return canChoose(account, message, emoji) &&
                (message.getDialogId() > 0 || !hasTelegramEmoji(message.messageOwner.reactions, emoji));
    }

    // Local visual reactions must not circumvent the group administrator's reaction policy.
    private static boolean allowsGroupEmoji(int account, MessageObject message, long emoji) {
        TLRPC.ChatFull full = MessagesController.getInstance(account).getChatFull(-message.getDialogId());
        if (full == null) return false;
        if (full.available_reactions instanceof TLRPC.TL_chatReactionsAll all) return all.allow_custom;
        if (full.available_reactions instanceof TLRPC.TL_chatReactionsSome some) {
            for (TLRPC.Reaction reaction : some.reactions) {
                if (reaction instanceof TLRPC.TL_reactionCustomEmoji custom &&
                        (emoji == 0 || custom.document_id == emoji)) return true;
            }
        }
        return false;
    }

    private static String groupKey(int account, MessageObject message) {
        if (message == null || message.currentAccount != account ||
                UserConfig.getInstance(account).getClientUserId() <= 0 ||
                message.getDialogId() >= 0 || !(message.messageOwner instanceof TLRPC.TL_message) ||
                message.getId() <= 0 || message.scheduled || !message.isReactionsAvailable() ||
                message.isSecretMedia() || message.isSecret() || message.isAyuDeleted() ||
                message.isForwardedChannelPost() || message.messageOwner.noforwards) return null;
        MessagesController controller = MessagesController.getInstance(account);
        TLRPC.Chat chat = controller.getChat(-message.getDialogId());
        if (controller.isFrozen() || controller.isPeerNoForwards(message.getDialogId()) ||
                !ChatObject.isInChat(chat) || ChatObject.isKickedFromChat(chat) || ChatObject.isMonoForum(chat) ||
                !ChatObject.canUserDoAction(chat, ChatObject.ACTION_SEND_REACTIONS)) return null;
        return groupIdentity(message);
    }

    private static String groupIdentity(MessageObject message) {
        return message.getDialogId() + ":" + message.getId() + ":" + message.messageOwner.date;
    }

    public static int toggleGroup(int account, MessageObject message, long emoji) {
        if (emoji <= 0 || message == null || message.getDialogId() >= 0 ||
                !shouldHandle(account, message, emoji)) return -1;
        String id = groupKey(account, message);
        return id == null ? -1 : GroupVisualReactions.toggle(UserConfig.getInstance(account).getClientUserId(), id, emoji);
    }

    public static void confirmLink(BaseFragment fragment, SharedLocalPremium.Result result) {
        if (fragment.getParentActivity() == null) return;
        final int account = fragment.getCurrentAccount();
        final long userId = UserConfig.getInstance(account).getClientUserId();
        final boolean premium = NekoConfig.localPremium.Bool() && !SharedLocalPremium.pendingRevocation(userId);
        final SharedLocalPremium.AppearanceLinkReview review = premium ? SharedLocalPremium.reviewAppearanceLink(account) : null;
        final String title = LocaleController.getString(R.string.MateriallessLocalReactionLinkTitle);
        final String message = premium ? (!review.needsLink()
                ? LocaleController.getString(R.string.MateriallessLocalPremiumExistingLinkText)
                : LocaleController.getString(R.string.MateriallessLocalPremiumLinkText))
                : LocaleController.getString(R.string.MateriallessLocalReactionLinkText);
        final String cancel = LocaleController.getString(R.string.Cancel);
        final String confirm = LocaleController.getString(R.string.MateriallessLocalReactionLinkAction);
        final Runnable consent = () -> {
            if (fragment.isFinished || fragment.getCurrentAccount() != account || UserConfig.getInstance(account).getClientUserId() != userId) {
                result.done(false);
            } else if (premium) {
                SharedLocalPremium.activateReviewed(review, ok -> {
                    result.done(ok);
                    if (!ok && !review.needsLink() && SharedLocalPremium.appearanceLinkChanged(review)
                            && !fragment.isFinished && !fragment.isPaused() && fragment.getParentActivity() != null
                            && fragment.getCurrentAccount() == account
                            && UserConfig.getInstance(account).getClientUserId() == userId) {
                        BulletinFactory.of(fragment).createErrorBulletin(LocaleController.getString(
                                R.string.MateriallessLocalPremiumLinkChanged)).show();
                    }
                });
            } else SharedLocalPremium.linkForGifts(account, result);
        };
        if (app.exteraless.features.BuiltInFeatures.expressiveSettings()) {
            fragment.showDialog(app.exteraless.settingslist.ExpressiveActionSheet.createIconConfirmation(
                    fragment.getParentActivity(), fragment.getResourceProvider(), title, R.drawable.msg_link,
                    message, cancel, confirm, consent));
        } else {
            fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                    .setTitle(title).setMessage(message).setNegativeButton(cancel, null)
                    .setPositiveButton(confirm, (dialog, which) -> consent.run()).create());
        }
    }

    private static String key(int account, MessageObject message) {
        if (message == null || !(message.messageOwner instanceof TLRPC.TL_message) ||
                message.getId() <= 0 || message.scheduled || message.isSecretMedia() || message.isForwardedChannelPost() ||
                !supportsPeer(account, message.getDialogId())) return null;
        TLRPC.Message owner = message.messageOwner;
        TLRPC.MessageMedia media = MessageObject.getMedia(owner);
        String content;
        if (media instanceof TLRPC.TL_messageMediaPhoto && media.photo != null && media.photo.id != 0) {
            content = "photo:" + media.photo.id;
        } else if (media instanceof TLRPC.TL_messageMediaDocument && media.document != null && media.document.id != 0) {
            content = "document:" + media.document.id;
        } else if (message.isMediaEmpty() && owner.message != null && !owner.message.isEmpty()) {
            content = "text:" + owner.message;
        } else {
            return null;
        }
        long sender = message.isOut() ? UserConfig.getInstance(account).getClientUserId() : message.getDialogId();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                    (sender + ":" + owner.date + ":" + content).getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte value : digest) {
                result.append(HEX.charAt((value & 255) >>> 4)).append(HEX.charAt(value & 15));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<LocalReaction> entries(int account, MessageObject message) {
        if (message == null) return null;
        if (message.getDialogId() < 0) {
            if (!canChoose(account, message)) return null;
            long self = UserConfig.getInstance(account).getClientUserId();
            String key = groupKey(account, message);
            if (key == null) return null;
            long emoji = GroupVisualReactions.get(self, key);
            return emoji > 0 && allowsGroupEmoji(account, message, emoji)
                    ? Collections.singletonList(new LocalReaction(self, emoji)) : null;
        }
        if (reactionsByChat.isEmpty()) return null;
        Map<String, List<LocalReaction>> chat = reactionsByChat.get(new ChatKey(
                UserConfig.getInstance(account).getClientUserId(), message.getDialogId()));
        return chat == null ? null : chat.get(key(account, message));
    }

    public static void refresh(int account, long peer, Consumer<Boolean> result) {
        if (!supportsPeer(account, peer)) {
            result.accept(false);
            return;
        }
        ChatKey chat = new ChatKey(UserConfig.getInstance(account).getClientUserId(), peer);
        SharedLocalPremium.requestReactions(account, peer, null, (data, error) -> {
            if (data == null || UserConfig.getInstance(account).getClientUserId() != chat.self()) {
                boolean cleared = "unauthorized".equals(error) && reactionsByChat.remove(chat) != null;
                result.accept(cleared);
                return;
            }
            JSONArray items = data.optJSONArray("reactions");
            if (items == null) {
                result.accept(false);
                return;
            }
            Map<String, List<LocalReaction>> next = readReactions(items, chat);
            result.accept(!next.equals(reactionsByChat.put(chat, next)));
        });
    }

    private static Map<String, List<LocalReaction>> readReactions(JSONArray items, ChatKey chat) {
        Map<String, List<LocalReaction>> reactions = new HashMap<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            long actor = item.optLong("actor");
            if (actor != chat.self() && actor != chat.peer()) continue;
            long emoji;
            try {
                emoji = Long.parseLong(item.optString("emoji"));
            } catch (NumberFormatException ignored) {
                continue;
            }
            if (emoji != 0) {
                reactions.computeIfAbsent(item.optString("message"), key -> new ArrayList<>()).add(new LocalReaction(actor, emoji));
            }
        }
        return reactions;
    }

    public static void toggle(int account, MessageObject message, long emoji, SharedLocalPremium.GiftResult result) {
        String key = key(account, message);
        if (key == null || emoji == 0) {
            result.done(null, "bad_reaction");
            return;
        }
        long self = UserConfig.getInstance(account).getClientUserId();
        long peer = message.getDialogId();
        Map<String, List<LocalReaction>> chat = reactionsByChat.get(new ChatKey(self, peer));
        List<LocalReaction> entries = chat == null ? null : chat.get(key);
        boolean remove = entries != null && entries.stream().anyMatch(entry -> entry.actor == self && entry.emoji == emoji);
        try {
            JSONObject body = new JSONObject().put("message", key).put("emoji", remove ? JSONObject.NULL : Long.toString(emoji));
            SharedLocalPremium.requestReactions(account, peer, body, result);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    public static boolean isLocalButton(int account, MessageObject message, long emoji) {
        if (hasTelegramEmoji(message.messageOwner.reactions, emoji)) return false;
        // A stale local bubble must never turn into a real Telegram reaction on tap
        // if permissions or Local Premium have changed since that bubble was drawn.
        if (message.getDialogId() < 0 && message.currentAccount == account) {
            long owner = UserConfig.getInstance(account).getClientUserId();
            return owner > 0 && GroupVisualReactions.get(owner, groupIdentity(message)) == emoji;
        }
        List<LocalReaction> entries = entries(account, message);
        return entries != null && entries.stream().anyMatch(entry -> entry.emoji == emoji);
    }

    private static boolean hasTelegramEmoji(TLRPC.TL_messageReactions official, long emoji) {
        if (official == null) return false;
        for (TLRPC.ReactionCount count : official.results) {
            if (count.reaction instanceof TLRPC.TL_reactionCustomEmoji custom && custom.document_id == emoji) return true;
        }
        return false;
    }

    public static TLRPC.TL_messageReactions forDisplay(int account, MessageObject message) {
        TLRPC.TL_messageReactions official = message.messageOwner.reactions;
        List<LocalReaction> entries = entries(account, message);
        if (entries == null || entries.isEmpty()) return official;
        long self = UserConfig.getInstance(account).getClientUserId();
        TLRPC.TL_messageReactions combined = new TLRPC.TL_messageReactions();
        if (official != null) {
            combined.results.addAll(official.results);
            combined.recent_reactions.addAll(official.recent_reactions);
            combined.top_reactors.addAll(official.top_reactors);
            combined.flags = official.flags;
            combined.min = official.min;
            combined.can_see_list = official.can_see_list;
            combined.reactions_as_tags = official.reactions_as_tags;
        }
        Map<Long, TLRPC.ReactionCount> counters = new LinkedHashMap<>();
        for (LocalReaction entry : entries) {
            if (hasTelegramEmoji(official, entry.emoji)) continue;
            TLRPC.ReactionCount count = counters.get(entry.emoji);
            if (count == null) {
                TLRPC.TL_reactionCustomEmoji custom = new TLRPC.TL_reactionCustomEmoji();
                custom.document_id = entry.emoji;
                count = new TLRPC.TL_reactionCount();
                count.reaction = custom;
                counters.put(entry.emoji, count);
            }
            count.count++;
            count.chosen |= self == entry.actor;
        }
        combined.results.addAll(counters.values());
        return combined;
    }
}
