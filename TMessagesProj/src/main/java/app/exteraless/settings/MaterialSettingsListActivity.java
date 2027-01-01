package app.exteraless.settings;

import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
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
import app.exteraless.features.BuiltInFeatures;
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
    private final app.exteraless.settings.utils.SettingsRowScroll.Route linkedRow
            = new app.exteraless.settings.utils.SettingsRowScroll.Route(this, () -> listView, () -> inTransitionAnimation, () -> isFinished || isFinishing());

    @Override public void onPause() { if (!isPaused()) linkedRow.cancel(); super.onPause(); }
    @Override public void clearViews() { linkedRow.cancel(); super.clearViews(); }
    @Override public void onTransitionAnimationEnd(boolean open, boolean backward) {
        super.onTransitionAnimationEnd(open, backward);
        if (open) linkedRow.resume();
    }

    private Adapter adapter;
    private int pendingSearchRowType = -1;
    private String pendingSearchRowKey;

    public MaterialSettingsListActivity() {
    }

    public MaterialSettingsListActivity(int account) {
        setCurrentAccount(account);
    }

    private MaterialSettingsListActivity(int account, int rowType, String rowKey) {
        this(account);
        pendingSearchRowType = rowType;
        pendingSearchRowKey = rowKey;
    }

    @Override public void onFragmentDestroy() { linkedRow.cancel(); super.onFragmentDestroy(); }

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
        if (!BuiltInFeatures.expressiveSettings()) {
            add(T_SWITCH, MslConfig.KEY_REGROUP, tr("Перегруппировать настройки", "Reorder options"),
                    tr("Пункты собираются в группы по смыслу", "Items are collected into logical groups"));
        }
        add(T_SWITCH, MslConfig.KEY_DIVIDERS, tr("Разделители между пунктами", "Dividers between items"),
                tr("Только в компактном списке без Material-карточек", "Only in the compact list without Material cards"));
        add(T_SWITCH, MslConfig.KEY_DIVIDERS_FROM_TEXT, tr("Разделители от начала текста", "Dividers start at the text"),
                tr("Линия начинается там же, где текст пункта, а не от иконки", "The line starts where the item text starts instead of at the icon"));
        add(T_SWITCH, MslConfig.KEY_CHANGELOG_BUTTON, tr("Кнопка «Лог изменений»", "\"Changelog\" button"),
                tr("Показывать кнопку в самом верху настроек", "Show the button at the very top of settings"));
        add(T_INFO, null, tr("Изменения видны на главном экране настроек.",
                "Changes are visible on the main settings screen."), null);

        add(T_HEADER, null, tr("Порядок кнопок", "Items order"), null);
        add(T_ORDER, null, null, null);
        add(T_INFO, null, tr("Перетащи карточку за ручку или нажми на ручку, чтобы переместить её вверх или вниз. Нажми на карточку, чтобы сменить раздел или скрыть её.",
                "Drag the handle or tap it to move a card up or down. Tap a card to change its section or hide it."), null);

        add(T_HEADER, null, tr("Скрыть отдельные пункты", "Hide settings items"), null);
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
        if (MslConfig.KEY_CHANGELOG_BUTTON.equals(r.key)) {
            return MslConfig.changelogButton();
        }
        return MslConfig.bool(r.key, false);
    }

    public void addSearchResults(ArrayList<tw.nekomimi.nekogram.helpers.SettingsSearchResult> results,
                                 tw.nekomimi.nekogram.helpers.SettingsHelper.Callback callback) {
        final int account = getCurrentAccount();
        buildRows();
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            // Preserve only unambiguous old IDs; new row keys use the reserved 0x8D14 namespace.
            final int guid;
            if (row.type == T_ORDER && row.key == null) {
                guid = 31008;
            } else if (row.type == T_VALUE && "style".equals(row.key)) {
                guid = 31001;
            } else if (row.type == T_SWITCH && row.key != null) {
                guid = switch (row.key) {
                    case MslConfig.KEY_REGROUP -> 0x8D140001;
                    case MslConfig.KEY_DIVIDERS -> 0x8D140002;
                    case MslConfig.KEY_DIVIDERS_FROM_TEXT -> 0x8D140003;
                    case MslConfig.KEY_CHANGELOG_BUTTON -> 31005;
                    case MslConfig.DEBLOAT_PREMIUM -> 31010;
                    case MslConfig.DEBLOAT_STARS -> 0x8D140004;
                    case MslConfig.DEBLOAT_TON -> 0x8D140005;
                    case MslConfig.DEBLOAT_WALLET -> 0x8D140006;
                    case MslConfig.DEBLOAT_BUSINESS -> 0x8D140007;
                    case MslConfig.DEBLOAT_GIFT -> 0x8D140008;
                    case MslConfig.DEBLOAT_HELP -> 31017;
                    default -> Integer.MIN_VALUE;
                };
                if (guid == Integer.MIN_VALUE) continue;
            } else {
                continue;
            }
            final String rowKey = row.key;
            final int rowType = row.type;
            String title = row.type == T_ORDER ? tr("Порядок кнопок", "Items order") : row.title;
            results.add(new tw.nekomimi.nekogram.helpers.SettingsSearchResult(guid,
                    title, "materialless", tr("Список настроек", "Settings list"), R.drawable.msg_reorder,
                    () -> callback.presentFragment(new MaterialSettingsListActivity(account, rowType, rowKey))));
        }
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
            if (r.key.startsWith("debloat_") || MslConfig.KEY_CHANGELOG_BUTTON.equals(r.key)) {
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
            if (RecyclerListView.materialSettingsEnabled() != listView.hasMaterialSettings()) {
                if (listView.hasMaterialSettings()) listView.disableSections();
                else listView.setSettingsSections(true);
                listView.setAdapter(adapter = new Adapter(listView.getContext()));
            }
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
        // «Лог изменений» теперь обычный пункт: показываем его в карточке, пока кнопка включена
        final int changelogAt = ids.indexOf(SettingsListTweaks.ID_CHANGELOG);
        if (!MslConfig.changelogButton()) {
            if (changelogAt >= 0) {
                ids.remove(changelogAt);
                titles.remove(changelogAt);
            }
        } else if (changelogAt < 0) {
            ids.add(0, SettingsListTweaks.ID_CHANGELOG);
            titles.add(0, tr("Лог изменений", "Changelog"));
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
        if (BuiltInFeatures.expressiveSettings()) {
            ArrayList<Integer> positions = new ArrayList<>();
            for (int i = 0; i < outIds.size(); i++) positions.add(i);
            positions.sort(java.util.Comparator.comparingInt(i -> {
                int group = SettingsListTweaks.groupOf(outIds.get(i));
                return group < 0 ? Integer.MAX_VALUE : group;
            }));
            for (int i : positions) {
                knownIds.add(outIds.get(i));
                knownTitles.add(outTitles.get(i));
            }
        } else {
            knownIds.addAll(outIds);
            knownTitles.addAll(outTitles);
        }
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

    // ------------------------------------------------------------------ другие аккаунты (как в «Аккаунты» на экране настроек)
    private final ArrayList<String> accountTitles = new ArrayList<>();

    private void loadAccounts() {
        accountTitles.clear();
        try {
            if (xyz.nextalone.nagram.NaConfig.INSTANCE.getHideAccountsSection().Bool()) {
                return;
            }
            final int current = org.telegram.messenger.UserConfig.selectedAccount;
            ArrayList<Integer> numbers = new ArrayList<>();
            for (int a = 0; a < org.telegram.messenger.UserConfig.MAX_ACCOUNT_COUNT; a++) {
                if (tw.nekomimi.nekogram.helpers.PasscodeHelper.isAccountHidden(a)) continue;
                if (org.telegram.messenger.UserConfig.getInstance(a).isClientActivated() && a != current) {
                    numbers.add(a);
                }
            }
            numbers.sort((o1, o2) -> Long.compare(org.telegram.messenger.UserConfig.getInstance(o1).loginTime,
                    org.telegram.messenger.UserConfig.getInstance(o2).loginTime));
            for (int a : numbers) {
                org.telegram.tgnet.TLRPC.User user = org.telegram.messenger.UserConfig.getInstance(a).getCurrentUser();
                String name = user == null ? null : org.telegram.messenger.UserObject.getUserName(user);
                if (name == null || name.trim().isEmpty()) {
                    name = tr("Аккаунт ", "Account ") + (a + 1);
                }
                accountTitles.add(name);
            }
        } catch (Throwable ignore) {
        }
    }

    // ------------------------------------------------------------------ карточка порядка
    /**
     * Другие аккаунты и пункты настроек (включая «Лог изменений»), разбитые на разделы по 3 пункта.
     * Аккаунты стоят на месте, пункты перетаскиваются через все разделы.
     */
    private final class OrderCard extends FrameLayout {
        private static final int ROW_DP = 56;
        private static final int PER_SECTION = 3;
        private static final int GAP_DP = 10;
        private static final int RADIUS_DP = 28;

        private final LinearLayout list;
        private final TextView empty;
        private final TextView reset;
        private final ArrayList<View> rowViews = new ArrayList<>();
        private int fixedCount;
        private int drag = -1, target = -1;
        private float startY;

        OrderCard(Context context) {
            super(context);
            setPadding(dp(12), dp(6), dp(12), dp(6));

            LinearLayout column = new LinearLayout(context);
            column.setOrientation(LinearLayout.VERTICAL);

            empty = new TextView(context);
            empty.setText(tr("Открой настройки Telegram один раз и вернись сюда: пункты появятся в этом списке.",
                    "Open Telegram settings once, then come back here: the items will appear in this list."));
            empty.setTextSize(15);
            empty.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
            empty.setBackground(sectionBg(true, true, false));
            empty.setPadding(dp(20), dp(16), dp(20), dp(16));
            LinearLayout.LayoutParams emptyLp = new LinearLayout.LayoutParams(-1, -2);
            emptyLp.bottomMargin = dp(GAP_DP);
            column.addView(empty, emptyLp);

            list = new OrderList(context);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setClipChildren(false);
            column.addView(list, new LinearLayout.LayoutParams(-1, -2));

            reset = new TextView(context);
            reset.setText(tr("Сбросить расположение и скрытие", "Reset card layout and visibility"));
            reset.setTextSize(16);
            reset.setTypeface(Typeface.DEFAULT_BOLD);
            reset.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
            reset.setGravity(Gravity.CENTER);
            reset.setPadding(0, dp(12), 0, dp(12));
            reset.setMinHeight(dp(48));
            reset.setOnClickListener(v -> {
                MslConfig.resetItemLayout();
                loadOrderedKnown();
                bindItems();
            });
            column.addView(reset, new LinearLayout.LayoutParams(-1, -2));

            addView(column, new FrameLayout.LayoutParams(-1, -2));
        }

        private final class OrderList extends LinearLayout {
            OrderList(Context context) {
                super(context);
            }

            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                // Use the largest natural label height for every drag slot.
                for (View row : rowViews) {
                    row.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    row.forceLayout();
                }
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                int height = dp(ROW_DP);
                for (View row : rowViews) height = Math.max(height, row.getMeasuredHeight());
                boolean resized = false;
                for (View row : rowViews) {
                    row.getLayoutParams().height = height;
                    if (row.getMeasuredHeight() != height) {
                        row.forceLayout();
                        resized = true;
                    }
                }
                if (resized) super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }
        }

        private int dp(float v) {
            return AndroidUtilities.dp(v);
        }

        private TextView rowTitle(Context context, String text) {
            TextView tv = new TextView(context);
            tv.setText(text);
            tv.setTextSize(18);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            tv.setSingleLine(false);
            tv.setMaxLines(3);
            tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            return tv;
        }

        /** Фон строки раздела: верхние углы скруглены у первой строки, нижние у последней. */
        private GradientDrawable sectionBg(boolean first, boolean last, boolean dragged) {
            GradientDrawable bg = new GradientDrawable();
            if (listView.hasMaterialSettings()) {
                var colors = new app.exteraless.settingslist.ExpressiveStyle(getResourceProvider());
                int outer = AppearanceConfig.sectionRadius();
                int inner = Math.min(6, outer);
                return app.exteraless.settingslist.ExpressiveStyle.shape(dragged ? colors.hero : colors.surface,
                        first ? outer : inner, last ? outer : inner);
            }
            int color = Theme.getColor(Theme.key_windowBackgroundWhite);
            if (dragged) {
                color = androidx.core.graphics.ColorUtils.blendARGB(color,
                        Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), 0.12f);
            }
            bg.setColor(color);
            float t = first ? dp(RADIUS_DP) : 0, b = last ? dp(RADIUS_DP) : 0;
            bg.setCornerRadii(new float[]{t, t, t, t, b, b, b, b});
            return bg;
        }

        void bindItems() {
            list.removeAllViews();
            rowViews.clear();
            fixedCount = accountTitles.size();
            final int total = fixedCount + knownIds.size();
            boolean hasItems = !knownIds.isEmpty();
            empty.setVisibility(hasItems ? GONE : VISIBLE);
            reset.setVisibility(hasItems ? VISIBLE : GONE);
            final int grayColor = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText);
            final boolean expressive = BuiltInFeatures.expressiveSettings();
            for (int k = 0; k < total; k++) {
                final boolean fixed = k < fixedCount;
                final int index = k - fixedCount;
                final int group = fixed ? Integer.MIN_VALUE : SettingsListTweaks.groupOf(knownIds.get(index));
                final int inSection = k % PER_SECTION;
                final boolean first = expressive
                        ? k == 0 || k == fixedCount || (!fixed && SettingsListTweaks.groupOf(knownIds.get(index - 1)) != group)
                        : inSection == 0;
                final boolean last = expressive
                        ? k == total - 1 || k == fixedCount - 1 || (!fixed && SettingsListTweaks.groupOf(knownIds.get(index + 1)) != group)
                        : inSection == PER_SECTION - 1 || k == total - 1;
                if (first && expressive && !fixed) {
                    TextView heading = new TextView(getContext());
                    heading.setText(group < 0 ? tr("Без раздела", "Ungrouped") : SettingsListTweaks.groupTitle(group));
                    heading.setTextSize(15);
                    heading.setTypeface(Typeface.DEFAULT_BOLD);
                    heading.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));
                    heading.setPadding(dp(20), dp(12), dp(20), dp(8));
                    list.addView(heading, new LinearLayout.LayoutParams(-1, -2));
                } else if (first && k > 0) {
                    list.addView(new View(getContext()), new LinearLayout.LayoutParams(-1, dp(GAP_DP)));
                }

                LinearLayout row = new LinearLayout(getContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(sectionBg(first, last, false));
                row.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
                row.setMinimumHeight(dp(ROW_DP));
                row.setPaddingRelative(dp(20), dp(6), fixed ? dp(20) : dp(8), dp(6));
                row.setTag(new boolean[]{first, last});

                TextView tv = rowTitle(getContext(), fixed ? accountTitles.get(k) : knownTitles.get(index));
                if (!fixed && expressive) {
                    final int itemId = knownIds.get(index);
                    LinearLayout labels = new LinearLayout(getContext());
                    labels.setOrientation(LinearLayout.VERTICAL);
                    labels.addView(tv);
                    TextView subtitle = new TextView(getContext());
                    subtitle.setTextSize(12);
                    subtitle.setTextColor(grayColor);
                    subtitle.setText((MslConfig.isItemHidden(itemId) ? tr("Скрыто · ", "Hidden · ") : "")
                            + (group < 0 ? tr("Без раздела", "Ungrouped") : SettingsListTweaks.groupTitle(group)));
                    labels.addView(subtitle);
                    labels.setAlpha(MslConfig.isItemHidden(itemId) ? .55f : 1f);
                    row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));
                    labels.setOnClickListener(v -> showCardOptions(itemId, knownTitles.get(index)));
                } else {
                    row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
                }

                if (fixed) {
                    TextView note = new TextView(getContext());
                    note.setText(tr("аккаунт", "account"));
                    note.setTextSize(14);
                    note.setTextColor(grayColor);
                    row.addView(note, new LinearLayout.LayoutParams(-2, -2));
                } else {
                    final int itemId = knownIds.get(index);
                    final String itemTitle = knownTitles.get(index);
                    FrameLayout handle = new FrameLayout(getContext());
                    handle.setTag(itemId);
                    handle.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
                    handle.setContentDescription(tr("Переместить: ", "Move: ") + itemTitle);
                    handle.setFocusable(true);
                    handle.setMinimumHeight(dp(48));
                    handle.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));
                    handle.setOnClickListener(v -> showMoveOptions(itemId, itemTitle, v));
                    LinearLayout bars = new LinearLayout(getContext());
                    bars.setOrientation(LinearLayout.VERTICAL);
                    for (int b = 0; b < 4; b++) {
                        View bar = new View(getContext());
                        bar.setBackgroundColor(grayColor);
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(26), Math.max(1, dp(2)));
                        if (b > 0) lp.topMargin = dp(3);
                        bars.addView(bar, lp);
                    }
                    handle.addView(bars, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
                    row.addView(handle, new LinearLayout.LayoutParams(dp(64), -1));
                    final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                    handle.setOnTouchListener(new View.OnTouchListener() {
                        float downX, downY;
                        boolean dragStarted, tap;

                        @Override public boolean onTouch(View v, MotionEvent ev) {
                            switch (ev.getActionMasked()) {
                                case MotionEvent.ACTION_DOWN:
                                    if (v.getParent() != null) {
                                        v.getParent().requestDisallowInterceptTouchEvent(true);
                                    }
                                    downX = ev.getRawX();
                                    downY = ev.getRawY();
                                    dragStarted = false;
                                    tap = true;
                                    break;
                                case MotionEvent.ACTION_MOVE:
                                    if (Math.abs(ev.getRawX() - downX) > slop || Math.abs(ev.getRawY() - downY) > slop) tap = false;
                                    if (!dragStarted && Math.abs(ev.getRawY() - downY) > slop) {
                                        dragStart(index, downY);
                                        dragStarted = drag == index;
                                    }
                                    if (dragStarted) dragMove(ev.getRawY());
                                    break;
                                case MotionEvent.ACTION_UP:
                                case MotionEvent.ACTION_CANCEL:
                                    if (v.getParent() != null) {
                                        v.getParent().requestDisallowInterceptTouchEvent(false);
                                    }
                                    if (dragStarted) {
                                        dragEnd(ev.getActionMasked() == MotionEvent.ACTION_UP);
                                    } else if (tap && ev.getActionMasked() == MotionEvent.ACTION_UP
                                            && Math.abs(ev.getRawX() - downX) <= slop
                                            && Math.abs(ev.getRawY() - downY) <= slop) {
                                        v.performClick();
                                    }
                                    break;
                            }
                            return true;
                        }
                    });
                }

                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
                if (!first && listView.hasMaterialSettings()) rowParams.topMargin = dp(2);
                list.addView(row, rowParams);
                rowViews.add(row);
            }
        }

        private void showCardOptions(int itemId, String title) {
            int groups = SettingsListTweaks.groupCount();
            String[] options = new String[groups + 2];
            for (int i = 0; i < groups; i++) options[i] = SettingsListTweaks.groupTitle(i);
            options[groups] = tr("Раздел по умолчанию", "Default section");
            options[groups + 1] = MslConfig.isItemHidden(itemId) ? tr("Показать карточку", "Show card")
                    : tr("Скрыть карточку", "Hide card");
            AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
            builder.setTitle(title);
            builder.setItems(options, (dialog, which) -> {
                if (which == groups + 1) {
                    MslConfig.setItemHidden(itemId, !MslConfig.isItemHidden(itemId));
                } else {
                    MslConfig.setItemGroup(itemId, which == groups ? -1 : which);
                }
                loadOrderedKnown();
                bindItems();
            });
            builder.setNegativeButton(tr("Закрыть", "Close"), null);
            showDialog(builder.create());
        }

        private void showMoveOptions(int itemId, String title, View source) {
            if (!isAttachedToWindow() || getParentActivity() == null || drag >= 0) return;
            int index = knownIds.indexOf(itemId);
            if (index < 0 || knownIds.size() < 2) return;
            ArrayList<String> options = new ArrayList<>();
            ArrayList<Integer> directions = new ArrayList<>();
            if (index > 0) {
                options.add(tr("Переместить выше", "Move up"));
                directions.add(-1);
            }
            if (index < knownIds.size() - 1) {
                options.add(tr("Переместить ниже", "Move down"));
                directions.add(1);
            }

            boolean keyboardFocused = source.isFocused();
            AccessibilityNodeInfo node = source.createAccessibilityNodeInfo();
            boolean accessibilityFocused = node != null && node.isAccessibilityFocused();
            if (node != null) node.recycle();
            Context context = getParentActivity();
            Theme.ResourcesProvider resourcesProvider = getResourceProvider();
            AlertDialog.Builder builder = new AlertDialog.Builder(context, resourcesProvider);
            builder.setTitle(tr("Переместить: ", "Move: ") + title);
            LinearLayout choices = new LinearLayout(context);
            choices.setOrientation(LinearLayout.VERTICAL);
            builder.setView(choices);
            builder.setNegativeButton(tr("Закрыть", "Close"), null);
            AlertDialog dialog = builder.create();
            for (int i = 0; i < options.size(); i++) {
                final int which = i;
                AlertDialog.AlertDialogCell option = new AlertDialog.AlertDialogCell(context, resourcesProvider);
                option.setTextAndIcon(options.get(i), 0);
                option.setContentDescription(options.get(i));
                option.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
                option.setFocusable(true);
                option.setOnClickListener(v -> {
                    if (dialog.isDismissed()) return;
                    dialog.dismiss();
                    if (!isAttachedToWindow() || drag >= 0 || !moveById(itemId, directions.get(which))) return;
                    bindItems();
                    View next = list.findViewWithTag(itemId);
                    if (next != null && (keyboardFocused || accessibilityFocused)) {
                        next.post(() -> {
                            if (!next.isAttachedToWindow()) return;
                            if (keyboardFocused) next.requestFocus();
                            if (accessibilityFocused) next.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                        });
                    }
                });
                choices.addView(option, new LinearLayout.LayoutParams(-1, dp(48)));
            }
            showDialog(dialog);
        }

        private boolean moveById(int itemId, int direction) {
            if (direction != -1 && direction != 1) return false;
            int from = knownIds.indexOf(itemId);
            return commitMove(from, from + direction);
        }

        private boolean commitMove(int from, int to) {
            if (from < 0 || to < 0 || from == to || from >= knownIds.size() || to >= knownIds.size()) return false;
            if (BuiltInFeatures.expressiveSettings()) {
                MslConfig.setItemGroup(knownIds.get(from), SettingsListTweaks.groupOf(knownIds.get(to)));
            }
            Integer id = knownIds.remove(from);
            String title = knownTitles.remove(from);
            knownIds.add(to, id);
            knownTitles.add(to, title);
            saveOrder();
            return true;
        }

        /** Верх строки пункта с номером i (без учёта сдвигов), с учётом промежутков между разделами. */
        private int slotTop(int i) {
            return rowViews.get(fixedCount + i).getTop();
        }

        private void dragStart(int idx, float rawY) {
            if (idx < 0 || idx >= knownIds.size()) return;
            drag = idx;
            target = idx;
            startY = rawY;
            View row = rowViews.get(fixedCount + idx);
            row.setBackground(sectionBg(true, true, true));
            row.setTranslationZ(dp(6));
        }

        private void dragMove(float rawY) {
            if (drag < 0) return;
            final int n = knownIds.size();
            final int base = slotTop(drag);
            float dy = Math.max(slotTop(0) - base, Math.min(slotTop(n - 1) - base, rawY - startY));
            rowViews.get(fixedCount + drag).setTranslationY(dy);
            float pos = base + dy;
            int best = drag;
            float bestDist = Float.MAX_VALUE;
            for (int j = 0; j < n; j++) {
                float dist = Math.abs(slotTop(j) - pos);
                if (dist < bestDist) {
                    bestDist = dist;
                    best = j;
                }
            }
            target = best;
            for (int j = 0; j < n; j++) {
                if (j == drag) continue;
                int to = j;
                if (drag < j && j <= target) {
                    to = j - 1;
                } else if (target <= j && j < drag) {
                    to = j + 1;
                }
                rowViews.get(fixedCount + j).setTranslationY(slotTop(to) - slotTop(j));
            }
        }

        private void dragEnd(boolean commit) {
            if (drag < 0) return;
            final int from = drag, to = target;
            drag = -1;
            if (commit) commitMove(from, to);
            // пересобираем, чтобы углы разделов встали по новым местам
            post(this::bindItems);
        }
    }

    // ------------------------------------------------------------------ BaseFragment
    @Override
    public boolean isSupportEdgeToEdge() { return true; }

    @Override
    protected RecyclerListView getListViewForSimpleGlass() { return listView; }

    @Override
    protected int getSettingsHeaderGap() { return 6; }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(tr("Список настроек", "Settings list"));
        applyStandaloneSettingsHeader(listView);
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
        listView.setSettingsGroupTypes(T_HEADER, T_SWITCH, T_VALUE);
        listView.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        listView.setVerticalScrollBarEnabled(false);
        adapter = new Adapter(context);
        listView.setAdapter(adapter);
        if (RecyclerListView.materialSettingsEnabled()) {
            listView.setSettingsSections(true);
        }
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
        if (pendingSearchRowType != -1) {
            final int rowType = pendingSearchRowType;
            final String rowKey = pendingSearchRowKey;
            pendingSearchRowType = -1;
            pendingSearchRowKey = null;
            linkedRow.request(() -> {
                for (int j = 0; j < rows.size(); j++) {
                    Row candidate = rows.get(j);
                    if (candidate.type == rowType && java.util.Objects.equals(candidate.key, rowKey)) return j;
                }
                return RecyclerView.NO_POSITION;
            }, null);
        }
        linkedRow.resume();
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
                    if (listView.hasMaterialSettings()) ((TextCheckCell) view).setWrapTitle(true);
                    view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                    break;
                case T_VALUE:
                    view = new TextSettingsCell(context);
                    view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                    break;
                case T_ORDER:
                    view = new OrderCard(context);
                    view.setTag(RecyclerListView.TAG_NOT_SECTION);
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
            boolean divider = !listView.hasMaterialSettings() && position + 1 < rows.size() && rows.get(position + 1).type != T_INFO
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
                    loadAccounts();
                    loadOrderedKnown();
                    ((OrderCard) holder.itemView).bindItems();
                    break;
                }
                default:
                    ((TextInfoPrivacyCell) holder.itemView).setText(r.title);
                    holder.itemView.setBackground(listView.hasMaterialSettings() ? null : Theme.getThemedDrawable(context, R.drawable.greydivider_bottom,
                            Theme.key_windowBackgroundGrayShadow));
                    break;
            }
        }
    }
}
