package app.exteraless.settings;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;

import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.features.BuiltInFeatures;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;

/** Настройки встроенных уведомлений в приложении (бывший плагин in_app_notifications). */
public class InAppNotificationsSettingsActivity extends MateriallessSectionSettingsActivity {

    private static final int HEADER = 0;
    private static final int SWITCH = 1;
    private static final int SELECT = 2;
    private static final int SHADOW = 3;

    private static final class Row {
        final int kind;
        final String key;
        final String title;
        final String[] options;
        final int icon;

        Row(int kind, String key, String title, String[] options, int icon) {
            this.kind = kind;
            this.key = key;
            this.title = title;
            this.options = options;
            this.icon = icon;
        }
    }

    private final ArrayList<Row> rows = new ArrayList<>();

    private static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }

    private static boolean on(String key) {
        return BuiltInFeatures.boolDefaultTrue(key);
    }

    @Override
    protected void updateRows() {
        super.updateRows();
        rows.clear();

        final boolean all = BuiltInFeatures.bool(BuiltInFeatures.NOTIFY_ALL, false);
        final boolean privateOn = on(BuiltInFeatures.SOURCE_PRIVATE);

        rows.add(new Row(HEADER, null, tr("Когда показывать", "When to show"), null, 0));
        rows.add(sw(BuiltInFeatures.NOTIFY_ALL, tr("Все сообщения", "All messages"), R.drawable.msg_notifications));
        if (!all) {
            rows.add(sw(BuiltInFeatures.NOTIFY_MENTIONS, tr("Упоминания и ответы", "Mentions and replies"), R.drawable.msg_mention));
            rows.add(sw(BuiltInFeatures.NOTIFY_UNMUTED, tr("Чаты со звуком", "Unmuted chats"), R.drawable.msg_unmute));
            if (privateOn) {
                rows.add(sw(BuiltInFeatures.NOTIFY_ONLY_PRIVATE, tr("Личные сообщения", "Private messages"), R.drawable.msg_contacts));
                rows.add(sw(BuiltInFeatures.NOTIFY_ARCHIVE, tr("Архив", "Archive"), R.drawable.msg_archive));
            }
        }
        rows.add(new Row(SHADOW, null, null, null, 0));

        rows.add(new Row(HEADER, null, tr("Типы чатов", "Chat types"), null, 0));
        rows.add(sw(BuiltInFeatures.SOURCE_GROUPS, tr("Группы", "Groups"), R.drawable.msg_groups));
        rows.add(sw(BuiltInFeatures.SOURCE_CHANNELS, tr("Каналы", "Channels"), R.drawable.msg_channel));
        rows.add(sw(BuiltInFeatures.SOURCE_PRIVATE, tr("Личные чаты", "Private chats"), R.drawable.msg_contacts));
        rows.add(sw(BuiltInFeatures.SOURCE_BOTS, tr("Боты", "Bots"), R.drawable.msg_bot));
        rows.add(new Row(SHADOW, null, null, null, 0));

        rows.add(new Row(HEADER, null, tr("Оформление", "Appearance"), null, 0));
        rows.add(sw(BuiltInFeatures.POSITION_TOP, tr("Показывать сверху", "Show on top"), R.drawable.msg_background));
        rows.add(new Row(SELECT, BuiltInFeatures.DURATION, tr("Длительность", "Duration"),
                new String[]{tr("Короткая (1,5 с)", "Short (1.5 s)"), tr("Средняя (2,75 с)", "Medium (2.75 s)"),
                        tr("Длинная (5 с)", "Long (5 s)")}, R.drawable.msg_stories_timer));
        rows.add(new Row(SELECT, BuiltInFeatures.MAX_LINES, tr("Строк текста", "Text lines"),
                new String[]{"1", "2", "3", "4", "5"}, R.drawable.menu_intro));
        rows.add(new Row(SELECT, BuiltInFeatures.BUTTON_ACTION, tr("Действие кнопки", "Button action"),
                new String[]{tr("Открыть чат", "Open chat"), tr("Прочитать", "Mark as read")}, R.drawable.msg_actions));
        rows.add(sw(BuiltInFeatures.SHOW_TOPICS, tr("Показывать темы", "Show topics"), R.drawable.msg_topics));
        rows.add(sw(BuiltInFeatures.BLUR, tr("Размытие при появлении", "Blur animation"), R.drawable.msg2_animations));
        rows.add(new Row(SHADOW, null, null, null, 0));

        rows.add(new Row(HEADER, null, tr("Прочее", "Other"), null, 0));
        rows.add(sw(BuiltInFeatures.VIBRATION, tr("Вибрация", "Vibration"), R.drawable.msg2_call_earpiece));
        if (on(BuiltInFeatures.VIBRATION)) {
            rows.add(new Row(SELECT, BuiltInFeatures.VIBRATION_POWER, tr("Сила вибрации", "Vibration power"),
                    new String[]{tr("Слабая", "Light"), tr("Средняя", "Medium"), tr("Сильная", "Strong")},
                    R.drawable.msg_settings));
        }
        rows.add(sw(BuiltInFeatures.IGNORE_SYSTEM, tr("Скрывать системные уведомления", "Hide system notifications"),
                R.drawable.msg_notifications));
        rows.add(sw(BuiltInFeatures.CURRENT_ACCOUNT_ONLY, tr("Только текущий аккаунт", "Current account only"),
                R.drawable.msg_report_personal));
        rows.add(new Row(SHADOW, null, null, null, 0));

        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.key != null) {
                addRow(row.key);
            } else {
                addRow();
            }
        }
    }

    private static Row sw(String key, String title, int icon) {
        return new Row(SWITCH, key, title, null, icon);
    }

    @Override
    protected String getActionBarTitle() {
        return tr("Уведомления в приложении", "In-app notifications");
    }

    @Override
    protected String getKey() {
        return "in_app_notifications";
    }

    @Override
    public int getSearchGuid() {
        return 29600;
    }

    @Override
    public int getSearchIcon() {
        return R.drawable.msg_notifications;
    }

    @Override
    public String getSearchRowTitle(String key) {
        for (Row row : rows) {
            if (key.equals(row.key)) return row.title;
        }
        return null;
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position < 0 || position >= rows.size()) {
            return;
        }
        final Row row = rows.get(position);
        if (row.kind == SWITCH) {
            boolean value = !on(row.key);
            BuiltInFeatures.setBool(row.key, value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            if (BuiltInFeatures.NOTIFY_ALL.equals(row.key) || BuiltInFeatures.SOURCE_PRIVATE.equals(row.key)
                    || BuiltInFeatures.VIBRATION.equals(row.key)) {
                updateRows();
                listAdapter.notifyDataSetChanged();
            }
        } else if (row.kind == SELECT && getParentActivity() != null) {
            AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
            builder.setTitle(row.title);
            builder.setItems(row.options, (dialog, which) -> {
                BuiltInFeatures.setInt(row.key, BuiltInFeatures.MAX_LINES.equals(row.key) ? which + 1 : which);
                listAdapter.notifyItemChanged(position);
            });
            showDialog(builder.create());
        }
    }

    private int selectedIndex(Row row) {
        int def = BuiltInFeatures.MAX_LINES.equals(row.key) ? 2 : 0;
        int value = BuiltInFeatures.integer(row.key, def);
        int index = BuiltInFeatures.MAX_LINES.equals(row.key) ? value - 1 : value;
        return Math.max(0, Math.min(row.options.length - 1, index));
    }

    private class ListAdapter extends BaseListAdapter {

        ListAdapter(Context context) {
            super(context);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position, boolean partial) {
            if (position >= rows.size()) {
                return;
            }
            Row row = rows.get(position);
            boolean divider = position + 1 < rows.size() && rows.get(position + 1).kind != SHADOW;
            switch (holder.getItemViewType()) {
                case TYPE_HEADER:
                    ((HeaderCell) holder.itemView).setText(row.title);
                    break;
                case TYPE_CHECK: {
                    TextCheckCell cell = (TextCheckCell) holder.itemView;
                    cell.setTextAndCheck(row.title, on(row.key), divider);
                    cell.setIcon(row.icon);
                    break;
                }
                case TYPE_SETTINGS: {
                    TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                    cell.setTextAndValue(row.title, row.options[selectedIndex(row)], divider);
                    break;
                }
            }
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int type = holder.getItemViewType();
            return type == TYPE_CHECK || type == TYPE_SETTINGS;
        }

        @Override
        public int getItemViewType(int position) {
            if (position >= rows.size()) {
                return TYPE_SHADOW;
            }
            switch (rows.get(position).kind) {
                case HEADER:
                    return TYPE_HEADER;
                case SWITCH:
                    return TYPE_CHECK;
                case SELECT:
                    return TYPE_SETTINGS;
                default:
                    return TYPE_SHADOW;
            }
        }
    }
}
