package app.exteraless.settings;

import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;
import java.util.List;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.settingslist.MslConfig;
import app.exteraless.settingslist.SettingsListTweaks;

/**
 * Настройки «Material Settings List» — порт плагина material_settings_list (@zwylair, @letzlarp)
 * в клиент: вид списка, перегруппировка, разделители, порядок пунктов и «убрать мусор».
 */
public class MaterialSettingsListActivity extends BaseFragment {

    private static final int T_HEADER = 0, T_SWITCH = 1, T_VALUE = 2, T_INFO = 3, T_ORDER = 4;

    private static final class Row {
        int type;
        String key;
        String title;
        String sub;
    }

    private final ArrayList<Row> rows = new ArrayList<>();
    private RecyclerListView listView;
    private Adapter adapter;

    private static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }

    private Row add(int type, String key, String title, String sub) {
        Row r = new Row();
        r.type = type;
        r.key = key;
        r.title = title;
        r.sub = sub;
        rows.add(r);
        return r;
    }

    private void buildRows() {
        rows.clear();
        add(T_HEADER, null, tr("Вид списка", "List style"), null);
        add(T_VALUE, "style", tr("Вид списка", "List style"), null);
        add(T_SWITCH, MslConfig.KEY_REGROUP, tr("Перегруппировать настройки", "Reorder options"),
                tr("Пункты собираются в группы по смыслу", "Items are collected into logical groups"));
        add(T_SWITCH, MslConfig.KEY_DIVIDERS, tr("Разделители между пунктами", "Dividers between items"), null);
        add(T_SWITCH, MslConfig.KEY_DIVIDERS_FROM_TEXT, tr("Разделители от начала текста", "Dividers start at the text"),
                tr("Линия начинается там же, где текст пункта, а не от иконки", "The line starts where the item text starts instead of at the icon"));
        add(T_INFO, null, tr("Изменения видны на главном экране настроек.",
                "Changes are visible on the main settings screen."), null);

        add(T_HEADER, null, tr("Порядок кнопок", "Items order"), null);
        add(T_ORDER, null, null, null);
        add(T_INFO, null, tr("Зажми ручку справа и тяни вверх или вниз.",
                "Hold the handle on the right and drag up or down."), null);

        add(T_HEADER, null, tr("Убрать мусор", "Remove clutter"), null);
        add(T_SWITCH, MslConfig.DEBLOAT_PREMIUM, LocaleController.getString(R.string.TelegramPremium), null);
        add(T_SWITCH, MslConfig.DEBLOAT_STARS, LocaleController.getString(R.string.TelegramStars), null);
        add(T_SWITCH, MslConfig.DEBLOAT_TON, LocaleController.getString(R.string.GramEarnings), null);
        add(T_SWITCH, MslConfig.DEBLOAT_WALLET, LocaleController.getString(R.string.WalletAttachMoney), null);
        add(T_SWITCH, MslConfig.DEBLOAT_BUSINESS, LocaleController.getString(R.string.TelegramBusiness), null);
        add(T_SWITCH, MslConfig.DEBLOAT_GIFT, LocaleController.getString(R.string.SendAGift), null);
        add(T_SWITCH, MslConfig.DEBLOAT_HELP, tr("Секция «Помощь»", "\"Help\" section"), null);
        add(T_INFO, null, tr("На основе MaterialSettingsList от @zwylair (доработка @letzlarp).",
                "Based on MaterialSettingsList by @zwylair (modified by @letzlarp)."), null);
    }

    private static boolean switchValue(Row r) {
        if (MslConfig.KEY_DIVIDERS.equals(r.key)) {
            return MslConfig.dividers();
        }
        if (MslConfig.KEY_DIVIDERS_FROM_TEXT.equals(r.key)) {
            return MslConfig.dividersFromText();
        }
        return MslConfig.bool(r.key, false);
    }

    private static String styleValue() {
        return AppearanceConfig.m3ListItems.Bool() ? "Material 3" : tr("Компактный", "Compact");
    }

    private void refresh() {
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
    }

    private void onRowClick(View view, int position) {
        Row r = rows.get(position);
        if (r.type == T_SWITCH) {
            boolean value = !switchValue(r);
            MslConfig.setBool(r.key, value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            if (r.key.startsWith("debloat_")) {
                // карточка порядка не должна показывать скрытые пункты
                refresh();
            }
        } else if (r.type == T_VALUE && "style".equals(r.key)) {
            showStyleSelector(r);
        }
    }

    private void showStyleSelector(Row r) {
        if (getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(getParentActivity());
        b.setTitle(r.title);
        b.setItems(new String[]{tr("Компактный", "Compact"), "Material 3"}, (DialogInterface d, int which) -> {
            AppearanceConfig.m3ListItems.setConfigBool(which == 1);
            AppearanceConfig.invalidateDividerStyle();
            Theme.applyCommonTheme();
            refresh();
        });
        showDialog(b.create());
    }

    // ------------------------------------------------------------------ данные для карточки порядка
    private final ArrayList<Integer> knownIds = new ArrayList<>();
    private final ArrayList<String> knownTitles = new ArrayList<>();

    private void loadOrderedKnown() {
        knownIds.clear();
        knownTitles.clear();
        List<String> hidden = SettingsListTweaks.hiddenTitles();
        ArrayList<Integer> ids = new ArrayList<>();
        ArrayList<String> titles = new ArrayList<>();
        String raw = MslConfig.str(MslConfig.KEY_KNOWN);
        if (!raw.isEmpty()) {
            for (String chunk : raw.split("\\|")) {
                int colon = chunk.indexOf(':');
                if (colon <= 0) continue;
                try {
                    int id = Integer.parseInt(chunk.substring(0, colon).trim());
                    String title = chunk.substring(colon + 1);
                    if (hidden.contains(title)) continue;
                    ids.add(id);
                    titles.add(title);
                } catch (NumberFormatException ignore) {
                }
            }
        }
        int[] order = SettingsListTweaks.readOrder();
        ArrayList<Integer> slots = new ArrayList<>();
        ArrayList<Integer> slotIds = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            for (int o = 0; o < order.length; o++) {
                if (order[o] == ids.get(i)) {
                    slots.add(i);
                    slotIds.add(o);
                    break;
                }
            }
        }
        ArrayList<Integer> sortedIdx = new ArrayList<>(slots);
        sortedIdx.sort((a, b) -> {
            int pa = indexOf(order, ids.get(a)), pb = indexOf(order, ids.get(b));
            return Integer.compare(pa, pb);
        });
        ArrayList<Integer> outIds = new ArrayList<>(ids);
        ArrayList<String> outTitles = new ArrayList<>(titles);
        for (int k = 0; k < slots.size(); k++) {
            outIds.set(slots.get(k), ids.get(sortedIdx.get(k)));
            outTitles.set(slots.get(k), titles.get(sortedIdx.get(k)));
        }
        knownIds.addAll(outIds);
        knownTitles.addAll(outTitles);
    }

    private static int indexOf(int[] arr, int v) {
        for (int i = 0; i < arr.length; i++) {
            if (arr[i] == v) return i;
        }
        return Integer.MAX_VALUE;
    }

    private void saveOrder() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < knownIds.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(knownIds.get(i));
        }
        MslConfig.setStr(MslConfig.KEY_ORDER, sb.toString());
    }

    // ------------------------------------------------------------------ карточка порядка
    private final class OrderCard extends FrameLayout {
        private static final int ROW_DP = 56;

        private final LinearLayout list;
        private final TextView empty;
        private final TextView reset;
        private final ArrayList<View> rowViews = new ArrayList<>();
        private final ArrayList<TextView> titleViews = new ArrayList<>();
        private int drag = -1, target = -1;
        private float startY;

        OrderCard(Context context) {
            super(context);
            setPadding(dp(12), dp(6), dp(12), dp(6));

            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Theme.getColor(Theme.key_windowBackgroundWhite));
            bg.setCornerRadius(dp(28));
            card.setBackground(bg);
            card.setPadding(dp(20), dp(10), dp(8), dp(10));

            empty = new TextView(context);
            empty.setText(tr("Открой настройки Telegram один раз и вернись сюда: пункты появятся в этом списке.",
                    "Open Telegram settings once, then come back here: the items will appear in this list."));
            empty.setTextSize(15);
            empty.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
            empty.setPadding(0, dp(14), dp(12), dp(10));
            card.addView(empty, new LinearLayout.LayoutParams(-1, -2));

            list = new LinearLayout(context);
            list.setOrientation(LinearLayout.VERTICAL);
            card.addView(list, new LinearLayout.LayoutParams(-1, -2));

            reset = new TextView(context);
            reset.setText(tr("Сбросить порядок", "Reset order"));
            reset.setTextSize(16);
            reset.setTypeface(Typeface.DEFAULT_BOLD);
            reset.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
            reset.setGravity(Gravity.CENTER);
            reset.setPadding(0, dp(12), 0, dp(12));
            reset.setOnClickListener(v -> {
                MslConfig.setStr(MslConfig.KEY_ORDER, "");
                loadOrderedKnown();
                bindItems();
            });
            card.addView(reset, new LinearLayout.LayoutParams(-1, -2));

            addView(card, new FrameLayout.LayoutParams(-1, -2));
        }

        private int dp(float v) {
            return AndroidUtilities.dp(v);
        }

        void bindItems() {
            list.removeAllViews();
            rowViews.clear();
            titleViews.clear();
            boolean has = !knownIds.isEmpty();
            empty.setVisibility(has ? GONE : VISIBLE);
            reset.setVisibility(has ? VISIBLE : GONE);
            final int textColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
            final int grayColor = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText);
            for (int i = 0; i < knownIds.size(); i++) {
                final int index = i;
                LinearLayout row = new LinearLayout(getContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);

                TextView tv = new TextView(getContext());
                tv.setText(knownTitles.get(i));
                tv.setTextSize(18);
                tv.setTypeface(Typeface.DEFAULT_BOLD);
                tv.setTextColor(textColor);
                tv.setSingleLine(true);
                row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));

                FrameLayout handle = new FrameLayout(getContext());
                LinearLayout bars = new LinearLayout(getContext());
                bars.setOrientation(LinearLayout.VERTICAL);
                for (int k = 0; k < 4; k++) {
                    View bar = new View(getContext());
                    bar.setBackgroundColor(grayColor);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(26), Math.max(1, dp(2)));
                    if (k > 0) lp.topMargin = dp(3);
                    bars.addView(bar, lp);
                }
                handle.addView(bars, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
                row.addView(handle, new LinearLayout.LayoutParams(dp(64), -1));
                handle.setOnTouchListener((v, ev) -> {
                    switch (ev.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            if (v.getParent() != null) {
                                v.getParent().requestDisallowInterceptTouchEvent(true);
                            }
                            dragStart(index, ev.getRawY());
                            break;
                        case MotionEvent.ACTION_MOVE:
                            dragMove(ev.getRawY());
                            break;
                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL:
                            dragEnd();
                            break;
                    }
                    return true;
                });

                list.addView(row, new LinearLayout.LayoutParams(-1, dp(ROW_DP)));
                rowViews.add(row);
                titleViews.add(tv);
            }
        }

        private void dragStart(int idx, float rawY) {
            if (idx < 0 || idx >= rowViews.size()) return;
            drag = idx;
            target = idx;
            startY = rawY;
            View row = rowViews.get(idx);
            row.setBackgroundColor(0x22808080);
            row.setTranslationZ(dp(6));
        }

        private void dragMove(float rawY) {
            if (drag < 0) return;
            final int n = rowViews.size();
            final int h = dp(ROW_DP);
            float dy = Math.max(-drag * h, Math.min((n - 1 - drag) * h, rawY - startY));
            rowViews.get(drag).setTranslationY(dy);
            target = Math.max(0, Math.min(n - 1, Math.round(drag + dy / h)));
            for (int j = 0; j < n; j++) {
                if (j == drag) continue;
                int shift = 0;
                if (drag < j && j <= target) {
                    shift = -h;
                } else if (target <= j && j < drag) {
                    shift = h;
                }
                rowViews.get(j).setTranslationY(shift);
            }
        }

        private void dragEnd() {
            if (drag < 0) return;
            final int from = drag, to = target;
            drag = -1;
            for (View r : rowViews) {
                r.setTranslationY(0);
                r.setTranslationZ(0);
                r.setBackgroundColor(0);
            }
            if (from != to) {
                Integer id = knownIds.remove(from);
                String title = knownTitles.remove(from);
                knownIds.add(to, id);
                knownTitles.add(to, title);
                for (int j = 0; j < titleViews.size(); j++) {
                    titleViews.get(j).setText(knownTitles.get(j));
                }
                saveOrder();
            }
        }
    }

    // ------------------------------------------------------------------ BaseFragment
    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(tr("Список настроек", "Settings list"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });
        FrameLayout frame = new FrameLayout(context);
        fragmentView = frame;
        frame.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        buildRows();
        listView = new RecyclerListView(context);
        listView.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        listView.setVerticalScrollBarEnabled(false);
        adapter = new Adapter(context);
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((view, position) -> {
            if (position >= 0 && position < rows.size()) {
                onRowClick(view, position);
            }
        });
        frame.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        return fragmentView;
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    private class Adapter extends RecyclerListView.SelectionAdapter {
        private final Context context;

        Adapter(Context context) {
            this.context = context;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int type = holder.getItemViewType();
            return type == T_SWITCH || type == T_VALUE;
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }

        @Override
        public int getItemViewType(int position) {
            return rows.get(position).type;
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            View view;
            switch (viewType) {
                case T_HEADER:
                    view = new HeaderCell(context);
                    view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                    break;
                case T_SWITCH:
                    view = new TextCheckCell(context);
                    view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                    break;
                case T_VALUE:
                    view = new TextSettingsCell(context);
                    view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                    break;
                case T_ORDER:
                    view = new OrderCard(context);
                    break;
                default:
                    view = new TextInfoPrivacyCell(context);
                    break;
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(view);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            Row r = rows.get(position);
            boolean divider = position + 1 < rows.size() && rows.get(position + 1).type != T_INFO
                    && rows.get(position + 1).type != T_HEADER && rows.get(position + 1).type != T_ORDER;
            switch (holder.getItemViewType()) {
                case T_HEADER:
                    ((HeaderCell) holder.itemView).setText(r.title);
                    break;
                case T_SWITCH: {
                    TextCheckCell cell = (TextCheckCell) holder.itemView;
                    if (r.sub != null) {
                        cell.setTextAndValueAndCheck(r.title, r.sub, switchValue(r), true, divider);
                    } else {
                        cell.setTextAndCheck(r.title, switchValue(r), divider);
                    }
                    break;
                }
                case T_VALUE: {
                    TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                    cell.setTextAndValue(r.title, styleValue(), divider);
                    break;
                }
                case T_ORDER: {
                    loadOrderedKnown();
                    ((OrderCard) holder.itemView).bindItems();
                    break;
                }
                default:
                    ((TextInfoPrivacyCell) holder.itemView).setText(r.title);
                    holder.itemView.setBackground(Theme.getThemedDrawable(context, R.drawable.greydivider_bottom,
                            Theme.key_windowBackgroundGrayShadow));
                    break;
            }
        }
    }
}
