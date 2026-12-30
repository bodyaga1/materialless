package app.exteraless.onboarding;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import app.exteraless.chats.ChatsConfig;
import app.exteraless.chats.MessageSwipeAction;
import app.exteraless.chats.MessageSwipePreview;
import app.exteraless.settingslist.ExpressiveStyle;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.Switch;
import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.config.ConfigItem;
import xyz.nextalone.nagram.NaConfig;

/** Onboarding-only, staged native menu and swipe settings. No real message is involved in either preview. */
final class OnboardingMessageActionsPanel extends LinearLayout {
    private static final int GROUP = 0, LOOP = 25, REVERSED = 26;
    private static final int ALLOWED_MASK = (1 << 27) - 1;
    private static final int[] LABELS = {
            R.string.GroupedMessageMenu,
            R.string.Reactions, R.string.ReplyInPrivate, R.string.CopyLink, R.string.CopyVideoFrame,
            R.string.OEChatsMenuCopyPhoto, R.string.CopyPhotoAsSticker, R.string.AddToStickers,
            R.string.AddToFavorites, R.string.NoQuoteForward, R.string.SetReminder, R.string.OEChatsMenuSave,
            R.string.AddBookmark, R.string.OEChatsMenuRepeat, R.string.RepeatAsCopy, R.string.OEChatsMenuClear,
            R.string.OEChatsMenuHistory, R.string.Translate, R.string.TranslateMessageLLM, R.string.ShareMessages,
            R.string.Hide, R.string.OEChatsMenuReport, R.string.EditAdminRights, R.string.ChangePermissions,
            R.string.OEChatsMenuDetails, R.string.OEChatsSwipeLoop, R.string.OEChatsSwipeReversed
    };

    private record Choice(int mask, List<MessageSwipeAction> order) {
        boolean on(int bit) { return (mask & (1 << bit)) != 0; }
        Choice flip(int bit) { return new Choice(mask ^ (1 << bit), order); }
        String encode() {
            StringBuilder result = new StringBuilder("1:").append(mask).append(':');
            for (int i = 0; i < order.size(); i++) {
                if (i > 0) result.append(',');
                result.append(order.get(i).name());
            }
            return result.toString();
        }
    }

    private static Choice parse(String value) {
        if (value == null || value.length() > 160) return null;
        String[] parts = value.split(":", -1);
        if (parts.length != 3 || !"1".equals(parts[0])) return null;
        try {
            int mask = Integer.parseInt(parts[1]);
            if (mask < 0 || (mask & ~ALLOWED_MASK) != 0 || !Integer.toString(mask).equals(parts[1])) return null;
            List<MessageSwipeAction> actions = new ArrayList<>();
            EnumSet<MessageSwipeAction> seen = EnumSet.noneOf(MessageSwipeAction.class);
            if (!parts[2].isEmpty()) {
                for (String token : parts[2].split(",", -1)) {
                    MessageSwipeAction action = MessageSwipeAction.valueOf(token);
                    if (!seen.add(action)) return null;
                    actions.add(action);
                }
            }
            return new Choice(mask, List.copyOf(actions));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    static boolean valid(String value) { return parse(value) != null; }

    /** Same flags as OpenExteraChatsActivity, not independent onboarding-only preferences. */
    private static ConfigItem[] items() {
        ChatsConfig.ensureLoaded();
        NaConfig n = NaConfig.INSTANCE;
        return new ConfigItem[]{
                n.getGroupedMessageMenu(), n.getShowReactions(), n.getShowReplyInPrivate(), n.getShowCopyLink(),
                n.getShowCopyFrame(), n.getShowCopyPhoto(), n.getShowCopyAsSticker(), n.getShowAddToStickers(),
                n.getShowAddToFavorites(), n.getShowNoQuoteForward(), n.getShowSetReminder(),
                NekoConfig.showAddToSavedMessages, n.getShowAddToBookmark(), NekoConfig.showRepeat,
                n.getShowRepeatAsCopy(), NekoConfig.showDeleteDownloadedFile, NekoConfig.showViewHistory,
                NekoConfig.showTranslate, n.getShowTranslateMessageLLM(), NekoConfig.showShareMessages,
                NekoConfig.showMessageHide, NekoConfig.showReport, NekoConfig.showAdminActions,
                NekoConfig.showChangePermissions, NekoConfig.showMessageDetails,
                ChatsConfig.messageSwipeLoop, ChatsConfig.messageSwipeReversed
        };
    }

    static String capture() {
        try {
            ConfigItem[] items = items();
            int flags = 0;
            for (int i = 0; i < items.length; i++) {
                if (items[i].Bool()) flags |= 1 << i;
            }
            return new Choice(flags, MessageSwipeAction.enabled()).encode();
        } catch (RuntimeException error) {
            org.telegram.messenger.FileLog.e(error);
            return "";
        }
    }

    static boolean save(String initial, String selected) {
        Choice original = parse(initial), current = parse(selected);
        if (original == null || current == null) return false;
        try {
            final ConfigItem[] items = items();
            boolean success = true;
            // Do not write untouched imported choices; every changed setting receives a durable commit.
            for (int i = 0; i < items.length; i++) {
                if (original.on(i) != current.on(i)) success &= items[i].setConfigBoolChecked(current.on(i));
            }
            if (!original.order.equals(current.order)) {
                StringBuilder order = new StringBuilder();
                for (MessageSwipeAction action : current.order) {
                    if (order.length() != 0) order.append(',');
                    order.append(action.name());
                }
                success &= ChatsConfig.messageSwipeActions.setConfigStringChecked(order.toString());
            }
            return success;
        } catch (RuntimeException error) {
            org.telegram.messenger.FileLog.e(error);
            return false;
        }
    }

    static String describe(String selected) {
        Choice choice = parse(selected);
        if (choice == null) return getString(R.string.OBActionsUnavailable);
        int optional = Integer.bitCount(choice.mask & ((1 << LOOP) - 2));
        return LocaleController.formatString(R.string.OBActionsSummary,
                getString(choice.on(GROUP) ? R.string.OBActionsGrouped : R.string.OBActionsOrdinary),
                optional, choice.order.size());
    }

    private final Supplier<String> selection;
    private final Consumer<String> onSelect;
    private final ExpressiveStyle colors;
    private final Theme.ResourcesProvider provider;
    private final LinearLayout menu, optional, swipeRows;
    private final TextView optionalButton, swipeButton;
    private final Switch[] switches = new Switch[LABELS.length];
    private final MessageSwipePreview swipe;
    private boolean optionalExpanded, swipeExpanded;

    OnboardingMessageActionsPanel(Context context, Theme.ResourcesProvider provider,
                                  Supplier<String> selection, Consumer<String> onSelect) {
        super(context);
        this.selection = selection;
        this.onSelect = onSelect;
        this.provider = provider;
        colors = new ExpressiveStyle(provider);
        setOrientation(VERTICAL);
        heading(R.string.OBActionsMenu);
        description(R.string.OBActionsNotice);
        menu = new LinearLayout(context);
        menu.setOrientation(VERTICAL);
        menu.setPadding(dp(10), dp(10), dp(10), dp(10));
        menu.setBackground(ExpressiveStyle.shape(colors.canvas, 24, 24));
        addView(menu, ExpressiveStyle.row(-1, -2, 0, 6));
        addView(flagRow(GROUP), ExpressiveStyle.row(-1, -2, 0, 6));
        optionalButton = button("");
        optionalButton.setOnClickListener(v -> {
            optionalExpanded = !optionalExpanded;
            refresh();
        });
        addView(optionalButton, ExpressiveStyle.row(-1, -2, 0, 6));
        optional = new LinearLayout(context);
        optional.setOrientation(VERTICAL);
        addView(optional, new LayoutParams(-1, -2));
        for (int i = 1; i < LOOP; i++) {
            optional.addView(flagRow(i), ExpressiveStyle.row(-1, -2, 0, 2));
        }

        heading(R.string.OBActionsSwipe);
        description(R.string.OBActionsSwipeNotice);
        swipe = new MessageSwipePreview(context, provider);
        addView(swipe, ExpressiveStyle.row(-1, -2, 0, 2));
        addView(flagRow(LOOP), ExpressiveStyle.row(-1, -2, 0, 6));
        addView(flagRow(REVERSED), ExpressiveStyle.row(-1, -2, 0, 2));
        swipeButton = button("");
        swipeButton.setOnClickListener(v -> {
            swipeExpanded = !swipeExpanded;
            refresh();
        });
        addView(swipeButton, ExpressiveStyle.row(-1, -2, 0, 6));
        swipeRows = new LinearLayout(context);
        swipeRows.setOrientation(VERTICAL);
        addView(swipeRows, new LayoutParams(-1, -2));
        refresh();
    }

    private Choice staged() { return parse(selection.get()); }
    private void update(Choice choice) {
        if (choice == null) return;
        onSelect.accept(choice.encode());
        refresh();
    }

    private void heading(int res) {
        TextView label = ExpressiveStyle.label(getContext(), getString(res), 15, colors.primary, true);
        label.setPaddingRelative(dp(8), dp(14), dp(8), dp(4));
        addView(label, -1, -2);
    }

    private void description(int res) {
        TextView label = ExpressiveStyle.label(getContext(), getString(res), 13, colors.secondary, false);
        label.setPaddingRelative(dp(8), dp(4), dp(8), dp(4));
        addView(label, -1, -2);
    }

    private TextView button(CharSequence text) {
        TextView v = ExpressiveStyle.label(getContext(), text, 14, colors.text, true);
        v.setMinHeight(dp(48));
        v.setPaddingRelative(dp(12), dp(8), dp(12), dp(8));
        v.setGravity(Gravity.CENTER);
        v.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(colors.surface, 18, 18), colors.text));
        return v;
    }

    private View flagRow(int index) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));
        row.setPaddingRelative(dp(12), dp(7), dp(12), dp(7));
        row.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(colors.surface, 16, 16), colors.text));
        TextView label = ExpressiveStyle.label(getContext(), getString(LABELS[index]), 14, colors.text, true);
        row.addView(label, new LayoutParams(0, -2, 1));
        Switch toggle = switches[index] = new Switch(getContext(), provider);
        toggle.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
        toggle.setClickable(false);
        toggle.setFocusable(false);
        toggle.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(toggle, dp(36), dp(36));
        row.setOnClickListener(v -> {
            Choice choice = staged();
            if (choice != null) update(choice.flip(index));
        });
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Switch");
                info.setCheckable(true);
                info.setChecked(toggle.isChecked());
                info.setText(getString(LABELS[index]));
            }
        });
        return row;
    }

    /** Grouped icons have the same ordering as GroupedIconsView for a sample message. */
    private void drawMenu(Choice choice) {
        menu.removeAllViews();
        TextView sample = ExpressiveStyle.label(getContext(), getString(R.string.OBActionsSampleMessage), 15,
                Theme.getColor(Theme.key_chat_messageTextIn, provider), false);
        sample.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        sample.setPaddingRelative(dp(14), dp(10), dp(14), dp(10));
        sample.setBackground(ExpressiveStyle.shape(Theme.getColor(Theme.key_chat_inBubble, provider), 20, 20));
        menu.addView(sample, ExpressiveStyle.row(-1, -2, 0, 0));

        LinearLayout popup = new LinearLayout(getContext());
        popup.setOrientation(VERTICAL);
        popup.setPadding(dp(6), dp(6), dp(6), dp(6));
        popup.setBackground(ExpressiveStyle.shape(colors.surface, 20, 20));
        menu.addView(popup, ExpressiveStyle.row(-1, -2, 0, 6));
        MessageSwipeAction[] primary = {MessageSwipeAction.REPLY, MessageSwipeAction.COPY, MessageSwipeAction.DELETE, MessageSwipeAction.FORWARD};
        if (choice.on(GROUP)) {
            LinearLayout strip = new LinearLayout(getContext());
            strip.setOrientation(HORIZONTAL);
            popup.addView(strip, -1, -2);
            for (MessageSwipeAction action : primary) {
                ImageView icon = icon(action.iconRes);
                icon.setContentDescription(getString(action.titleRes));
                icon.setBackground(ExpressiveStyle.shape(colors.hero, 18, 18));
                LayoutParams lp = new LayoutParams(0, dp(44), 1f);
                lp.setMargins(dp(2), dp(2), dp(2), dp(2));
                strip.addView(icon, lp);
            }
        } else {
            for (MessageSwipeAction action : primary) menuRow(popup, action.iconRes, getString(action.titleRes));
        }
        // Some rows only appear for media, channels or administrators; example uses text actions.
        if (choice.on(3)) menuRow(popup, R.drawable.msg_link, getString(R.string.CopyLink));
        if (choice.on(11)) menuRow(popup, R.drawable.msg_saved, getString(LABELS[11]));
        if (choice.on(13)) menuRow(popup, R.drawable.msg_repeat, getString(LABELS[13]));
        if (choice.on(17)) menuRow(popup, R.drawable.msg_translate, getString(LABELS[17]));
        if (choice.on(24)) menuRow(popup, R.drawable.msg_info, getString(LABELS[24]));
    }

    private ImageView icon(int res) {
        ImageView icon = new ImageView(getContext());
        icon.setImageResource(res);
        icon.setColorFilter(colors.text);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        icon.setPadding(dp(8), dp(8), dp(8), dp(8));
        return icon;
    }

    private void menuRow(LinearLayout parent, int iconRes, CharSequence title) {
        LinearLayout line = new LinearLayout(getContext());
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setMinimumHeight(dp(42));
        line.addView(icon(iconRes), dp(40), dp(40));
        TextView label = ExpressiveStyle.label(getContext(), title, 14, colors.text, false);
        line.addView(label, new LayoutParams(0, -2, 1f));
        parent.addView(line, -1, -2);
    }

    private void drawSwipeRows(Choice choice) {
        swipeRows.removeAllViews();
        if (choice.order.isEmpty()) {
            TextView starter = button(getString(R.string.OBActionsSwipeStarter));
            starter.setOnClickListener(v -> {
                Choice current = staged();
                if (current != null && current.order.isEmpty()) update(new Choice(current.mask,
                        List.of(MessageSwipeAction.REPLY, MessageSwipeAction.COPY, MessageSwipeAction.FORWARD)));
            });
            swipeRows.addView(starter, ExpressiveStyle.row(-1, -2, 0, 4));
        }
        // Selected actions are first, in their actual order. Move buttons avoid precision dragging.
        List<MessageSwipeAction> all = new ArrayList<>(choice.order);
        for (MessageSwipeAction action : MessageSwipeAction.values()) if (!all.contains(action)) all.add(action);
        for (MessageSwipeAction action : all) {
            int position = choice.order.indexOf(action);
            LinearLayout row = new LinearLayout(getContext());
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView select = button((position >= 0 ? (position + 1) + ". " : "+ ") + getString(action.titleRes));
            select.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            select.setSelected(position >= 0);
            select.setContentDescription(getString(action.titleRes) + ". " + getString(position >= 0
                    ? R.string.OBActionsSwipeRemove : R.string.OBActionsSwipeAdd));
            select.setOnClickListener(v -> {
                Choice current = staged();
                if (current == null) return;
                List<MessageSwipeAction> order = new ArrayList<>(current.order);
                if (!order.remove(action)) order.add(action);
                update(new Choice(current.mask, List.copyOf(order)));
            });
            row.addView(select, new LayoutParams(0, -2, 1));
            if (position >= 0) {
                addMove(row, action, -1, position > 0);
                addMove(row, action, 1, position + 1 < choice.order.size());
            }
            swipeRows.addView(row, ExpressiveStyle.row(-1, -2, 0, 4));
        }
    }

    private void addMove(LinearLayout row, MessageSwipeAction action, int delta, boolean enabled) {
        TextView move = button(delta < 0 ? "↑" : "↓");
        move.setContentDescription(getString(delta < 0 ? R.string.OBActionsMoveUp : R.string.OBActionsMoveDown) + ": " + getString(action.titleRes));
        move.setEnabled(enabled);
        move.setAlpha(enabled ? 1f : .45f);
        move.setOnClickListener(v -> {
            Choice choice = staged();
            if (choice == null) return;
            List<MessageSwipeAction> order = new ArrayList<>(choice.order);
            int i = order.indexOf(action), j = i + delta;
            if (i < 0 || j < 0 || j >= order.size()) return;
            java.util.Collections.swap(order, i, j);
            update(new Choice(choice.mask, List.copyOf(order)));
        });
        LayoutParams lp = new LayoutParams(dp(48), -2);
        lp.setMarginStart(dp(2));
        row.addView(move, lp);
    }

    void refresh() {
        Choice choice = staged();
        if (choice == null) {
            setVisibility(GONE);
            return;
        }
        setVisibility(VISIBLE);
        for (int i = 0; i < switches.length; i++) switches[i].setCheckedImmediately(choice.on(i));
        int optionalCount = Integer.bitCount(choice.mask & ((1 << LOOP) - 2));
        optionalButton.setText(LocaleController.formatString(optionalExpanded ? R.string.OBActionsHideOptional : R.string.OBActionsShowOptional, optionalCount));
        optional.setVisibility(optionalExpanded ? VISIBLE : GONE);
        drawMenu(choice);
        swipe.refresh(choice.order, choice.on(LOOP), choice.on(REVERSED));
        swipeButton.setText(LocaleController.formatString(swipeExpanded ? R.string.OBActionsHideSwipe : R.string.OBActionsShowSwipe, choice.order.size()));
        swipeRows.setVisibility(swipeExpanded ? VISIBLE : GONE);
        if (swipeExpanded) drawSwipeRows(choice);
    }
}
