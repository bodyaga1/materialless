package app.exteraless.settings;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import app.exteraless.chats.MessageSwipeAction;
import app.exteraless.chats.MessageSwipePreview;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;

/** The real swipe order and a sandbox preview. Changes apply immediately, but the preview never acts on messages. */
public final class MessageSwipeSettingsActivity extends BaseFragment {
    private static final int ID_PREVIEW = 1, ID_LOOP = 2, ID_REVERSED = 3, ID_RECOMMENDED = 4;
    private static final int ACTION_BASE = 100;
    private final Theme.ResourcesProvider provider;
    private UniversalRecyclerView listView;
    private MessageSwipePreview preview;
    private int enabledSection = -1;
    private List<MessageSwipeAction> renderedOrder = List.of();
    private List<MessageSwipeAction> dragStart;

    public MessageSwipeSettingsActivity(Theme.ResourcesProvider provider) {
        this.provider = provider;
    }

    @Override public Theme.ResourcesProvider getResourceProvider() { return provider; }
    @Override public boolean isSupportEdgeToEdge() { return true; }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.OEChatsSwipeActions));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });

        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray, provider));
        preview = new MessageSwipePreview(context, provider);
        listView = new UniversalRecyclerView(this, this::fillItems, this::onItemClick,
                (item, view, position, x, y) -> false) {
            @Override protected void onReorderStart(RecyclerView.ViewHolder holder) {
                if (listView == this) dragStart = renderedOrder;
            }

            @Override protected void onReorderEnd(RecyclerView.ViewHolder holder) {
                if (listView != this) return;
                dragStart = null;
                UniversalRecyclerView owner = this;
                AndroidUtilities.runOnUIThread(() -> {
                    if (listView == owner && !isFinished) refresh();
                });
            }
        };
        listView.setSettingsSections();
        listView.setUniversalSettingsGroupStyles();
        listView.adapter.setApplyBackground(false);
        listView.allowReorder(true);
        UniversalRecyclerView owner = listView;
        listView.listenReorder((section, rows) -> {
            if (listView == owner && !isFinished) saveOrder(section, rows);
        });
        listView.setReorderClampToSection(true);
        listView.setClipToPadding(false);
        root.addView(listView, LayoutHelper.createFrame(-1, -1));
        if (!applyStandaloneSettingsHeader(listView)) actionBar.setAdaptiveBackground(listView);
        fragmentView = root;
        return root;
    }

    @Override public void onInsets(int left, int top, int right, int bottom) {
        if (listView != null) listView.setPadding(0, 0, 0, bottom);
    }

    @Override public void onResume() {
        super.onResume();
        if (dragStart == null) refresh();
    }

    @Override public void onFragmentDestroy() {
        dragStart = null;
        listView = null;
        preview = null;
        super.onFragmentDestroy();
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        List<MessageSwipeAction> enabled = renderedOrder = MessageSwipeAction.enabled();
        UItem previewRow = UItem.asCustom(ID_PREVIEW, preview);
        previewRow.intValue = LayoutHelper.WRAP_CONTENT;
        items.add(previewRow);
        items.add(UItem.asShadow());

        adapter.whiteSectionStart();
        items.add(UItem.asHeader(getString(R.string.OEChatsSwipeBehavior)));
        items.add(UItem.asCheck(ID_LOOP, getString(R.string.OEChatsSwipeLoop),
                getString(R.string.OEChatsSwipeLoopInfo), true).setChecked(MessageSwipeAction.loop()));
        items.add(UItem.asCheck(ID_REVERSED, getString(R.string.OEChatsSwipeReversed),
                getString(R.string.OEChatsSwipeReversedInfo), true).setChecked(MessageSwipeAction.reversed()));
        adapter.whiteSectionEnd();
        items.add(UItem.asShadow());

        enabledSection = -1;
        adapter.whiteSectionStart();
        items.add(UItem.asHeader(getString(R.string.OEChatsSwipeEnabled)));
        if (enabled.isEmpty()) {
            UItem recommended = UItem.asButton(ID_RECOMMENDED, R.drawable.msg_add,
                    getString(R.string.OEChatsSwipeRecommended)).accent();
            recommended.bind = this::clearHandle;
            items.add(recommended);
        } else {
            enabledSection = adapter.reorderSectionStart();
            for (MessageSwipeAction action : enabled) items.add(actionRow(action, true));
            adapter.reorderSectionEnd();
        }
        adapter.whiteSectionEnd();
        items.add(UItem.asShadow(getString(enabled.isEmpty() ? R.string.OEChatsSwipeRecommendedInfo
                : R.string.OEChatsSwipeOrderInfo)));

        if (enabled.size() < MessageSwipeAction.values().length) {
            adapter.whiteSectionStart();
            items.add(UItem.asHeader(getString(R.string.OEChatsSwipeDisabled)));
            for (MessageSwipeAction action : MessageSwipeAction.values()) {
                if (!enabled.contains(action)) items.add(actionRow(action, false));
            }
            adapter.whiteSectionEnd();
            items.add(UItem.asShadow());
        }
    }

    private UItem actionRow(MessageSwipeAction action, boolean enabled) {
        UItem row = UItem.asButton(ACTION_BASE + action.ordinal(), action.iconRes, getString(action.titleRes));
        row.bind = view -> bindHandle(view, action, enabled);
        return row;
    }

    private void clearHandle(View view) {
        if (!(view instanceof TextCell cell)) return;
        ImageView handle = cell.getValueImageView();
        handle.setVisibility(View.GONE);
        handle.setOnClickListener(null);
        handle.setOnLongClickListener(null);
        handle.setClickable(false);
        handle.setLongClickable(false);
        handle.setFocusable(false);
        handle.setContentDescription(null);
    }

    private void bindHandle(View view, MessageSwipeAction action, boolean enabled) {
        if (!(view instanceof TextCell cell)) return;
        if (!enabled) {
            clearHandle(view);
            return;
        }
        ImageView handle = cell.getValueImageView();
        handle.setVisibility(View.VISIBLE);
        handle.setImageResource(R.drawable.list_reorder);
        handle.setColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, provider));
        handle.setContentDescription(LocaleController.formatString(R.string.OEChatsSwipeReorder,
                getString(action.titleRes)));
        handle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        handle.setFocusable(true);
        // Long-press/drag is available on the row or grip. The grip also opens a keyboard/TalkBack
        // friendly move menu, so precise drag gestures are not a prerequisite for reordering.
        handle.setOnClickListener(v -> showMoveMenu(action));
        handle.setOnLongClickListener(v -> {
            if (listView == null || cell.getParent() != listView || listView.itemTouchHelper == null
                    || !MessageSwipeAction.enabled().contains(action)) return false;
            RecyclerView.ViewHolder holder = listView.getChildViewHolder(cell);
            if (!listView.adapter.isReorderItem(holder.getAdapterPosition())) return false;
            listView.itemTouchHelper.startDrag(holder);
            return true;
        });
    }

    private void showMoveMenu(MessageSwipeAction action) {
        if (getParentActivity() == null || listView == null || listView.isReordering()) return;
        List<MessageSwipeAction> enabled = MessageSwipeAction.enabled();
        int index = enabled.indexOf(action);
        if (index < 0) return;
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Integer> moves = new ArrayList<>();
        if (index > 0) {
            labels.add(getString(R.string.OEChatsSwipeMoveUp));
            moves.add(-1);
        }
        if (index < enabled.size() - 1) {
            labels.add(getString(R.string.OEChatsSwipeMoveDown));
            moves.add(1);
        }
        labels.add(getString(R.string.Disable));
        moves.add(0);
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), provider);
        builder.setTitle(getString(action.titleRes)).setItems(labels.toArray(new String[0]), (dialog, which) -> {
            if (which < 0 || which >= moves.size() || listView == null || listView.isReordering()) return;
            ArrayList<MessageSwipeAction> ordered = new ArrayList<>(MessageSwipeAction.enabled());
            int old = ordered.indexOf(action), delta = moves.get(which);
            if (old < 0) return;
            if (delta == 0) ordered.remove(old);
            else if (old + delta >= 0 && old + delta < ordered.size()) Collections.swap(ordered, old, old + delta);
            else return;
            MessageSwipeAction.setEnabled(ordered);
            refresh();
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        showDialog(builder.create());
    }

    private void saveOrder(int section, ArrayList<UItem> rows) {
        // Only a permutation of the exact snapshot the user grabbed can be saved. If preferences
        // changed during the drag, refresh rather than resurrecting an action or disabling one.
        if (section != enabledSection || dragStart == null || !dragStart.equals(MessageSwipeAction.enabled())) return;
        ArrayList<MessageSwipeAction> ordered = new ArrayList<>();
        for (UItem row : rows) {
            MessageSwipeAction action = fromId(row.id);
            if (action == null || ordered.contains(action)) return;
            ordered.add(action);
        }
        if (ordered.size() != dragStart.size() || !ordered.containsAll(dragStart)) return;
        MessageSwipeAction.setEnabled(ordered);
    }

    private void onItemClick(UItem item, View view, int position, float x, float y) {
        if (listView == null || listView.isReordering()) return;
        if (item.id == ID_LOOP) MessageSwipeAction.setLoop(!MessageSwipeAction.loop());
        else if (item.id == ID_REVERSED) MessageSwipeAction.setReversed(!MessageSwipeAction.reversed());
        else if (item.id == ID_RECOMMENDED) {
            if (MessageSwipeAction.enabled().isEmpty()) MessageSwipeAction.setEnabled(MessageSwipeAction.recommended());
        } else {
            MessageSwipeAction action = fromId(item.id);
            if (action == null) return;
            ArrayList<MessageSwipeAction> ordered = new ArrayList<>(MessageSwipeAction.enabled());
            if (!ordered.remove(action)) ordered.add(action);
            MessageSwipeAction.setEnabled(ordered);
        }
        refresh();
    }

    private static MessageSwipeAction fromId(int id) {
        int index = id - ACTION_BASE;
        MessageSwipeAction[] actions = MessageSwipeAction.values();
        return index >= 0 && index < actions.length ? actions[index] : null;
    }

    private void refresh() {
        if (preview != null) preview.refresh();
        if (listView != null) listView.adapter.update(true);
    }
}
