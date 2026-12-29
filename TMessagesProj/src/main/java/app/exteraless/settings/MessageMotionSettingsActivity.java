package app.exteraless.settings;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;

import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.features.MessageMotion;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;

/** Настройки анимаций сообщений (бывший плагин message_motion). */
public class MessageMotionSettingsActivity extends MateriallessSectionSettingsActivity {

    @Override
    protected int[] materiallessExtraSectionTypes() {
        return new int[]{TYPE_PREVIEW};
    }

    private static final int HEADER = 0, SWITCH = 1, STYLE = 2, SPEED = 3, SHADOW = 4, PREVIEW = 5, INFO = 6;
    private static final int TYPE_PREVIEW = 100;
    private static final int DEMO_DELAY_MS = 200;
    private static final int DEMO_GAP_MS = 380;

    private static final class Row {
        final int kind;
        final int side;
        final String title;
        final int icon;

        Row(int kind, int side, String title, int icon) {
            this.kind = kind;
            this.side = side;
            this.title = title;
            this.icon = icon;
        }
    }

    private final ArrayList<Row> rows = new ArrayList<>();
    private TextView incoming;
    private TextView outgoing;
    private Runnable pendingDemo;

    private static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }

    private static String[] styles() {
        return new String[]{tr("Без эффекта", "None"), tr("Пружинка", "Spring"), tr("Плавно", "Smooth"),
                tr("Выезд сбоку", "Slide in"), tr("Растворение", "Fade")};
    }

    private static String[] speeds() {
        return new String[]{tr("Быстро", "Fast"), tr("Обычно", "Normal"), tr("Медленно", "Slow")};
    }

    @Override
    protected void updateRows() {
        super.updateRows();
        rows.clear();
        rows.add(new Row(HEADER, 0, tr("Входящие", "Incoming"), 0));
        rows.add(new Row(STYLE, MessageMotion.SIDE_IN, tr("Эффект", "Effect"), R.drawable.msg_message));
        rows.add(new Row(SPEED, MessageMotion.SIDE_IN, tr("Скорость", "Speed"), R.drawable.msg_speed));
        rows.add(new Row(SHADOW, 0, null, 0));

        rows.add(new Row(HEADER, 0, tr("Мои сообщения", "My messages"), 0));
        rows.add(new Row(STYLE, MessageMotion.SIDE_OUT, tr("Эффект", "Effect"), R.drawable.msg_send));
        rows.add(new Row(SPEED, MessageMotion.SIDE_OUT, tr("Скорость", "Speed"), R.drawable.msg_speed));
        rows.add(new Row(SHADOW, 0, null, 0));

        rows.add(new Row(HEADER, 0, tr("Открытие чата", "Opening a chat"), 0));
        rows.add(new Row(SWITCH, 0, tr("Волна при открытии", "Wave on open"), R.drawable.msg_discussion));
        rows.add(new Row(INFO, 0, tr("Сообщения появляются по очереди снизу вверх",
                "Messages appear one by one from the bottom up"), 0));

        rows.add(new Row(HEADER, 0, tr("Прокрутка", "Scrolling"), 0));
        rows.add(new Row(STYLE, MessageMotion.SIDE_SCROLL, tr("Эффект", "Effect"), R.drawable.msg_go_up));
        rows.add(new Row(SPEED, MessageMotion.SIDE_SCROLL, tr("Скорость", "Speed"), R.drawable.msg_speed));
        rows.add(new Row(SHADOW, 0, null, 0));

        rows.add(new Row(HEADER, 0, tr("Как это выглядит", "Preview"), 0));
        rows.add(new Row(PREVIEW, 0, null, 0));
        rows.add(new Row(INFO, 0, tr("Голосовые и стикеры летят как обычно",
                "Voice messages and stickers fly in as usual"), 0));

        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.kind == STYLE || row.kind == SPEED || row.kind == SWITCH) {
                addRow(searchKey(row));
            } else {
                addRow();
            }
        }
    }

    @Override
    protected String getActionBarTitle() {
        return tr("Анимации сообщений", "Message animations");
    }

    @Override
    protected String getKey() {
        return "message_motion";
    }

    private static String searchKey(Row row) {
        return row.kind == SWITCH ? MessageMotion.CASCADE
                : row.kind == STYLE ? MessageMotion.styleKey(row.side) : MessageMotion.speedKey(row.side);
    }

    @Override
    public int getSearchGuid() {
        return 29800;
    }

    @Override
    public int getSearchIcon() {
        return R.drawable.msg_message;
    }

    @Override
    public String getSearchRowTitle(String key) {
        for (Row row : rows) {
            if ((row.kind == STYLE || row.kind == SPEED || row.kind == SWITCH) && key.equals(searchKey(row))) {
                if (row.kind == SWITCH) return row.title;
                String side = row.side == MessageMotion.SIDE_IN ? tr("Входящие", "Incoming")
                        : row.side == MessageMotion.SIDE_OUT ? tr("Мои сообщения", "My messages") : tr("Прокрутка", "Scrolling");
                return side + ": " + row.title;
            }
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
            boolean value = !MessageMotion.cascadeEnabled();
            BuiltInFeatures.setBool(MessageMotion.CASCADE, value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
        } else if ((row.kind == STYLE || row.kind == SPEED) && getParentActivity() != null) {
            final boolean style = row.kind == STYLE;
            AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
            builder.setTitle(row.title);
            builder.setItems(style ? styles() : speeds(), (dialog, which) -> {
                BuiltInFeatures.setInt(style ? MessageMotion.styleKey(row.side) : MessageMotion.speedKey(row.side), which);
                listAdapter.notifyItemChanged(position);
                scheduleDemo(row.side == MessageMotion.SIDE_SCROLL ? MessageMotion.SIDE_SCROLL : -1);
            });
            showDialog(builder.create());
        }
    }

    private void scheduleDemo(int side) {
        cancelDemo();
        pendingDemo = () -> demo(side);
        AndroidUtilities.runOnUIThread(pendingDemo, DEMO_DELAY_MS);
    }

    private void cancelDemo() {
        if (pendingDemo != null) AndroidUtilities.cancelRunOnUIThread(pendingDemo);
        pendingDemo = null;
        if (incoming != null) MessageMotion.stop(incoming);
        if (outgoing != null) MessageMotion.stop(outgoing);
    }

    @Override public void onPause() {
        cancelDemo();
        super.onPause();
    }

    @Override public void onFragmentDestroy() {
        cancelDemo();
        incoming = outgoing = null;
        super.onFragmentDestroy();
    }

    /** Проигрывает эффекты на превью. side = -1: входящее и своё, иначе оба пузыря по этой стороне. */
    private void demo(int side) {
        cancelDemo();
        if (incoming == null || outgoing == null || !incoming.isAttachedToWindow() || !outgoing.isAttachedToWindow()) {
            return;
        }
        final int in = side < 0 ? MessageMotion.SIDE_IN : side;
        final int out = side < 0 ? MessageMotion.SIDE_OUT : side;
        MessageMotion.play(incoming, MessageMotion.style(in), MessageMotion.speed(in), 0, false);
        MessageMotion.play(outgoing, MessageMotion.style(out), MessageMotion.speed(out), DEMO_GAP_MS, true);
    }

    private View buildPreview(Context context) {
        final int dp16 = AndroidUtilities.dp(16);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp16, AndroidUtilities.dp(10), dp16, AndroidUtilities.dp(12));
        root.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));

        LinearLayout stage = new LinearLayout(context);
        stage.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable backdrop = new GradientDrawable();
        backdrop.setCornerRadius(AndroidUtilities.dp(14));
        backdrop.setColor(getThemedColor(Theme.key_windowBackgroundGray));
        stage.setBackground(backdrop);
        final int dp12 = AndroidUtilities.dp(12);
        stage.setPadding(dp12, dp12, dp12, dp12);
        stage.setMinimumHeight(AndroidUtilities.dp(112));
        stage.setClipChildren(false);
        stage.setClipToPadding(false);

        TextView first = bubble(context, tr("привет! как тебе анимация?", "hi! how do you like the animation?"),
                getThemedColor(Theme.key_chat_inBubble), getThemedColor(Theme.key_chat_messageTextIn), false);
        TextView second = bubble(context, tr("очень плавно ✨", "so smooth ✨"),
                getThemedColor(Theme.key_chat_outBubble), getThemedColor(Theme.key_chat_messageTextOut), true);
        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(-2, -2);
        left.gravity = Gravity.LEFT;
        stage.addView(first, left);
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(-2, -2);
        right.gravity = Gravity.RIGHT;
        right.topMargin = AndroidUtilities.dp(8);
        stage.addView(second, right);
        stage.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                cancelDemo();
                incoming = first;
                outgoing = second;
                scheduleDemo(-1);
            }
            @Override public void onViewDetachedFromWindow(View v) {
                if (incoming != first) return;
                cancelDemo();
                incoming = outgoing = null;
            }
        });
        stage.setOnClickListener(v -> demo(-1));
        root.addView(stage, new LinearLayout.LayoutParams(-1, -2));

        TextView hint = new TextView(context);
        hint.setText(tr("Нажми, чтобы посмотреть ещё раз", "Tap to replay"));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hint.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText2));
        hint.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(8), AndroidUtilities.dp(4), 0);
        root.addView(hint, new LinearLayout.LayoutParams(-1, -2));
        return root;
    }

    private static TextView bubble(Context context, String text, int fill, int ink, boolean out) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextColor(ink);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        view.setMaxWidth(AndroidUtilities.dp(250));
        view.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(8), AndroidUtilities.dp(12), AndroidUtilities.dp(8));
        final float big = AndroidUtilities.dp(17);
        final float small = AndroidUtilities.dp(5);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadii(out
                ? new float[]{big, big, big, big, small, small, big, big}
                : new float[]{big, big, big, big, big, big, small, small});
        view.setBackground(shape);
        return view;
    }

    private class ListAdapter extends BaseListAdapter {

        ListAdapter(Context context) {
            super(context);
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == TYPE_PREVIEW) {
                View view = buildPreview(mContext);
                view.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
                return new RecyclerListView.Holder(view);
            }
            return super.onCreateViewHolder(parent, viewType);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, boolean partial) {
            if (position >= rows.size()) {
                return;
            }
            Row row = rows.get(position);
            boolean divider = position + 1 < rows.size() && rows.get(position + 1).kind != SHADOW
                    && rows.get(position + 1).kind != INFO && rows.get(position + 1).kind != HEADER;
            switch (holder.getItemViewType()) {
                case TYPE_HEADER:
                    ((HeaderCell) holder.itemView).setText(row.title);
                    break;
                case TYPE_CHECK: {
                    TextCheckCell cell = (TextCheckCell) holder.itemView;
                    cell.setTextAndCheck(row.title, MessageMotion.cascadeEnabled(), divider);
                    cell.setIcon(row.icon);
                    break;
                }
                case TYPE_SETTINGS: {
                    TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                    String value = row.kind == STYLE
                            ? styles()[MessageMotion.style(row.side)]
                            : speeds()[MessageMotion.speed(row.side)];
                    cell.setTextAndValue(row.title, value, divider);
                    break;
                }
                case TYPE_INFO_PRIVACY:
                    ((TextInfoPrivacyCell) holder.itemView).setText(row.title);
                    break;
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
                case STYLE:
                case SPEED:
                    return TYPE_SETTINGS;
                case INFO:
                    return TYPE_INFO_PRIVACY;
                case PREVIEW:
                    return TYPE_PREVIEW;
                default:
                    return TYPE_SHADOW;
            }
        }
    }
}
