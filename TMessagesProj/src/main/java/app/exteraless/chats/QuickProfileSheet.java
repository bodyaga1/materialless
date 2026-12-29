package app.exteraless.chats;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;
import static app.exteraless.appearance.FloatingDockConfig.tr;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.exteraless.appearance.ChatHeaderUiHelper;
import app.exteraless.appearance.TapFeedback;
import app.exteraless.badges.BadgesRepository;
import app.exteraless.badges.MultiBadgeDrawable;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ExpressiveActionSheet;
import app.exteraless.settingslist.ExpressiveStyle;

import com.exteragram.messenger.api.dto.BadgeDTO;
import com.exteragram.messenger.badges.BadgesController;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.AvatarPreviewer;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

import java.util.Collections;
import java.util.List;

/** Compact, account-bound alternative to the classic avatar preview. No profile writes. */
public final class QuickProfileSheet {
    private QuickProfileSheet() {}

    public static boolean show(ChatActivity fragment, TLObject peer,
                               AvatarPreviewer.MenuItem[] actions, AvatarPreviewer.Callback callback) {
        Context context = fragment.getParentActivity();
        // The header style is an independent appearance setting (off by default).
        // Quick profile follows the Materialless master switch, not the shape of the header.
        if (!BuiltInFeatures.redesignsEnabled() || context == null || fragment.isFinished
                || fragment.isRemovingFromStack() || !fragment.isLastFragment()) return false;
        final TLRPC.User user = peer instanceof TLRPC.User ? (TLRPC.User) peer : null;
        final TLRPC.Chat chat = peer instanceof TLRPC.Chat ? (TLRPC.Chat) peer : null;
        if (user == null && chat == null || user != null && (user.id <= 0 || UserObject.isDeleted(user)
                || user.id == UserObject.VERIFY || UserObject.isReplyUser(user))) return false;
        int account = fragment.getCurrentAccount();
        long owner = fragment.getUserConfig().getClientUserId();
        long dialog = fragment.getDialogId();
        if (owner == 0) return false;
        final ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, fragment.getResourceProvider(), null);
        final boolean[] handled = {false};
        java.util.function.BooleanSupplier valid = () -> !handled[0] && !fragment.isFinished
                && !fragment.isRemovingFromStack() && fragment.isLastFragment()
                && fragment.getParentActivity() == context && fragment.getCurrentAccount() == account
                && fragment.getUserConfig().getClientUserId() == owner && fragment.getDialogId() == dialog;

        LinearLayout identity = createIdentity(context, fragment.getResourceProvider(), account, peer);
        String username = username(peer);

        addBadges(identity, fragment.getResourceProvider(), account, () -> valid.getAsBoolean() && !sheet.isDismissed(),
                () -> currentPeer(fragment, peer), badge -> {
                    if (!valid.getAsBoolean() || sheet.isDismissed()) return;
                    TLObject latest = currentPeer(fragment, peer);
                    if (!visibleBadges(latest).contains(badge)) return;
                    handled[0] = true;
                    sheet.dismiss();
                    if (latest instanceof TLRPC.User u) {
                        BadgesController.INSTANCE.showBadgeBulletin(fragment, badge, u, fragment.getResourceProvider(), account);
                    } else if (latest instanceof TLRPC.Chat c) {
                        BadgesController.INSTANCE.showBadgeBulletin(fragment, badge, c, fragment.getResourceProvider(), account);
                    }
                });
        // Only show a bio already available through this account; a quick preview does not load
        // the full profile or guess about a missing field.
        TLRPC.UserFull userFull = user == null ? null : fragment.getMessagesController().getUserFull(user.id);
        TLRPC.ChatFull chatFull = chat == null ? null : fragment.getMessagesController().getChatFull(chat.id);
        String about = userFull != null ? userFull.about : chatFull != null ? chatFull.about : null;
        addBio(identity, fragment.getResourceProvider(), about);
        sheet.addContentView(identity);

        for (AvatarPreviewer.MenuItem item : actions) {
            Runnable run = () -> {
                if (!valid.getAsBoolean()) return;
                handled[0] = true;
                callback.onMenuClick(item);
            };
            switch (item) {
                case OPEN_PROFILE -> sheet.addPrimaryAction(getString(R.string.OpenProfile), R.drawable.msg_openprofile, run);
                case SEND_MESSAGE -> sheet.addAction(getString(R.string.SendMessage), R.drawable.msg_discussion, false, run);
                case OPEN_CHANNEL -> sheet.addAction(getString(R.string.OpenChannel2), R.drawable.msg_channel, false, run);
                case OPEN_GROUP -> sheet.addAction(getString(R.string.OpenGroup2), R.drawable.msg_discussion, false, run);
                case MENTION -> sheet.addAction(getString(R.string.Mention), R.drawable.msg_mention, false, run);
                case SEARCH_MESSAGES -> sheet.addAction(getString(R.string.AvatarPreviewSearchMessages), R.drawable.msg_search, false, run);
            }
        }
        if (!TextUtils.isEmpty(username)) {
            sheet.addAction(tr("Копировать @" + username, "Copy @" + username), R.drawable.msg_copy, false, () -> {
                if (!valid.getAsBoolean() || !username.equals(username(currentPeer(fragment, peer)))) return;
                handled[0] = true;
                if (AndroidUtilities.addToClipboard("@" + username)) {
                    BulletinFactory.of(fragment).createCopyBulletin(getString(R.string.UsernameCopied)).show();
                }
            });
        }
        return fragment.showDialog(sheet) != null;
    }


    /** Shared read-only identity card, used by chat and call account-bound previews. */
    public static LinearLayout createIdentity(Context context, org.telegram.ui.ActionBar.Theme.ResourcesProvider provider,
                                               int account, TLObject peer) {
        TLRPC.User user = peer instanceof TLRPC.User u ? u : null;
        TLRPC.Chat chat = peer instanceof TLRPC.Chat c ? c : null;
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        LinearLayout identity = new LinearLayout(context);
        identity.setOrientation(LinearLayout.VERTICAL);
        identity.setPadding(dp(14), dp(14), dp(14), dp(14));
        identity.setBackground(ExpressiveStyle.shape(ExpressiveStyle.mix(colors.surface, colors.primary, .09f), 28, 28));

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        identity.addView(header, LayoutHelper.createLinear(-1, -2));
        BackupImageView avatar = new BackupImageView(context);
        AvatarDrawable placeholder = new AvatarDrawable();
        placeholder.setInfo(account, peer);
        avatar.getImageReceiver().setCurrentAccount(account);
        avatar.getImageReceiver().setAvatarCornersApplied(true);
        avatar.setRoundRadius(ChatHeaderUiHelper.getChatAvatarRadius(84, ChatObject.isForum(chat), false));
        avatar.getImageReceiver().setForUserOrChat(peer, placeholder, null, false, 0, true);
        avatar.setContentDescription(getString(R.string.AccDescrProfilePicture));
        header.addView(avatar, LayoutHelper.createLinear(84, 84));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPaddingRelative(dp(14), 0, 0, 0);
        header.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        String name = user != null ? UserObject.getUserName(user) : chat.title;
        TextView title = ExpressiveStyle.label(context, name, 21, colors.text, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(title);

        String username = username(peer);
        if (!TextUtils.isEmpty(username)) labels.addView(ExpressiveStyle.label(context, "@" + username, 14, colors.secondary, false));
        boolean scam = user != null ? user.scam : chat.scam;
        boolean fake = user != null ? user.fake : chat.fake;
        boolean verified = user != null ? user.verified : chat.verified;
        if (scam || fake || verified) {
            labels.addView(ExpressiveStyle.label(context, getString(scam ? R.string.ScamMessage : fake ? R.string.FakeMessage : R.string.AccDescrVerified),
                    13, scam || fake ? org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_text_RedRegular, provider) : colors.primary, true));
        }
        if (user != null && user.bot) {
            labels.addView(ExpressiveStyle.label(context, getString(R.string.Bot), 13, colors.secondary, false));
        } else if (user != null && user.status != null && !UserObject.isUserSelf(user)) {
            labels.addView(ExpressiveStyle.label(context, LocaleController.formatUserStatus(account, user),
                    13, colors.secondary, false));
        }

        return identity;
    }

    /** The call can render the same verified chips read-only without trying to open a bulletin behind its dialog. */
    public static void addBadges(LinearLayout identity, org.telegram.ui.ActionBar.Theme.ResourcesProvider provider, int account,
                                 java.util.function.BooleanSupplier valid, java.util.function.Supplier<TLObject> currentPeer,
                                 java.util.function.Consumer<BadgeDTO> open) {
        Context context = identity.getContext();
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        // Exactly the same badge lookup and trust-warning priority as the full profile.
        LinearLayout badges = new LinearLayout(context) {
            private final BadgesRepository.Listener listener = this::refresh;
            @Override protected void onAttachedToWindow() {
                super.onAttachedToWindow();
                BadgesRepository.INSTANCE.addListener(listener);
                refresh();
            }
            @Override protected void onDetachedFromWindow() {
                BadgesRepository.INSTANCE.removeListener(listener);
                super.onDetachedFromWindow();
            }
            @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                // Four chips fit the existing wide row. In narrow split-screen,
                // reduce their width uniformly rather than clip the final seal.
                int count = getChildCount(), gap = dp(6);
                if (count > 0 && MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
                    int slot = Math.max(0, (MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft()
                            - getPaddingRight() - count * gap) / count);
                    for (int i = 0; i < count; i++) {
                        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) getChildAt(i).getLayoutParams();
                        lp.width = Math.min(dp(48), slot);
                    }
                }
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }
            private void refresh() {
                removeAllViews();
                if (!valid.getAsBoolean()) {
                    setVisibility(View.GONE);
                    return;
                }
                TLObject current = currentPeer.get();
                List<BadgeDTO> list = visibleBadges(current);
                setVisibility(list.isEmpty() ? View.GONE : View.VISIBLE);
                for (int i = 0; i < Math.min(list.size(), MultiBadgeDrawable.PROFILE_MAX); i++) {
                    BadgeDTO badge = list.get(i);
                    ImageView icon = new ImageView(context) {
                        private final MultiBadgeDrawable drawable = new MultiBadgeDrawable(this, dp(30));
                        {
                            drawable.setCurrentAccount(account);
                            drawable.set(new long[]{badge.getDocumentId()}, false);
                            setImageDrawable(drawable);
                            setScaleType(ScaleType.CENTER_INSIDE);
                        }
                        @Override protected void onAttachedToWindow() {
                            super.onAttachedToWindow();
                            drawable.attach();
                        }
                        @Override protected void onDetachedFromWindow() {
                            drawable.detach();
                            super.onDetachedFromWindow();
                        }
                    };
                    icon.setContentDescription(TextUtils.isEmpty(badge.getText()) ? tr("Значок профиля", "Profile badge") : badge.getText());
                    icon.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(colors.surface, 24, 24), colors.text));
                    if (open != null) icon.setOnClickListener(v -> {
                        if (!valid.getAsBoolean()) return;
                        TLObject latest = currentPeer.get();
                        if (!visibleBadges(latest).contains(badge)) return;
                        TapFeedback.perform(v);
                        open.accept(badge);
                    });
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(48), dp(48));
                    params.setMarginEnd(dp(6));
                    addView(icon, params);
                }
            }
        };
        badges.setGravity(Gravity.CENTER_VERTICAL);
        badges.setVisibility(View.GONE);
        identity.addView(badges, LayoutHelper.createLinear(-1, -2, 0, 8, 0, 0));
    }

    /** The caller supplies only the bio already visible through the originating account. */
    public static void addBio(LinearLayout identity, org.telegram.ui.ActionBar.Theme.ResourcesProvider provider, String about) {
        Context context = identity.getContext();
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        if (!TextUtils.isEmpty(about)) {
            TextView bio = ExpressiveStyle.label(context, about, 14, colors.secondary, false);
            bio.setMaxLines(3);
            bio.setEllipsize(TextUtils.TruncateAt.END);
            identity.addView(bio, LayoutHelper.createLinear(-1, -2, 0, 10, 0, 0));
        }
    }
    private static String username(TLObject peer) {
        return peer instanceof TLRPC.User u ? UserObject.getPublicUsername(u)
                : peer instanceof TLRPC.Chat c ? ChatObject.getPublicUsername(c) : null;
    }

    private static TLObject currentPeer(ChatActivity fragment, TLObject peer) {
        if (peer instanceof TLRPC.User u) {
            TLRPC.User current = fragment.getMessagesController().getUser(u.id);
            return current != null ? current : u;
        }
        TLRPC.Chat c = (TLRPC.Chat) peer;
        TLRPC.Chat current = fragment.getMessagesController().getChat(c.id);
        return current != null ? current : c;
    }

    private static List<BadgeDTO> visibleBadges(TLObject peer) {
        if (peer == null || peer instanceof TLRPC.User u && (u.scam || u.fake || u.verified || UserObject.isDeleted(u))
                || peer instanceof TLRPC.Chat c && (c.scam || c.fake || c.verified)) return Collections.emptyList();
        return BadgesController.INSTANCE.getProfileBadges(peer);
    }
}
