package app.exteraless.settings;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;

import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.features.QuickStickers;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;

/** Настройки быстрых стикеров (бывший плагин quick_stickers). */
public class QuickStickersSettingsActivity extends MateriallessSectionSettingsActivity {

    private int backingRow;
    private int speedRow;
    private int infoRow;

    private static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }

    private static String[] backings() {
        return new String[]{tr("Нет", "None"), tr("У каждого стикера", "Behind each sticker"), tr("Общая", "Shared")};
    }

    private static String[] speeds() {
        return new String[]{tr("Медленно", "Slow"), tr("Средне", "Medium"), tr("Быстро", "Fast"), tr("Очень быстро", "Very fast")};
    }

    @Override
    protected void updateRows() {
        super.updateRows();
        backingRow = addRow("qsBacking");
        speedRow = addRow("qsSpeed");
        infoRow = addRow();
    }

    @Override
    protected String getActionBarTitle() {
        return tr("Быстрые стикеры", "Quick stickers");
    }

    @Override
    protected String getKey() {
        return "quick_stickers";
    }

    @Override
    public int getSearchGuid() {
        return 29700;
    }

    @Override
    public int getSearchIcon() {
        return org.telegram.messenger.R.drawable.msg_sticker;
    }

    @Override
    public String getSearchRowTitle(String key) {
        if ("qsBacking".equals(key)) return tr("Подложка", "Backing");
        if ("qsSpeed".equals(key)) return tr("Скорость листания веера", "Fan scroll speed");
        return null;
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (getParentActivity() == null || (position != backingRow && position != speedRow)) {
            return;
        }
        final boolean backing = position == backingRow;
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle(backing ? tr("Подложка", "Backing") : tr("Скорость листания веера", "Fan scroll speed"));
        builder.setItems(backing ? backings() : speeds(), (dialog, which) -> {
            BuiltInFeatures.setInt(backing ? QuickStickers.BACKING_MODE : QuickStickers.SPEED, which);
            listAdapter.notifyItemChanged(position);
        });
        showDialog(builder.create());
    }

    private class ListAdapter extends BaseListAdapter {

        ListAdapter(Context context) {
            super(context);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, boolean partial) {
            if (position == backingRow) {
                ((TextSettingsCell) holder.itemView).setTextAndValue(tr("Подложка", "Backing"),
                        backings()[QuickStickers.backingMode()], true);
            } else if (position == speedRow) {
                ((TextSettingsCell) holder.itemView).setTextAndValue(tr("Скорость листания веера", "Fan scroll speed"),
                        speeds()[QuickStickers.speed()], false);
            } else if (position == infoRow) {
                ((TextInfoPrivacyCell) holder.itemView).setText(tr(
                        "Зажми кнопку стикеров в чате: раскроется веер из избранных и недавних стикеров. Проведи пальцем, у края веер листается, отпусти, чтобы отправить. На основе QuickStickers от @LuPlugins.",
                        "Hold the sticker button in a chat to open a fan of favorite and recent stickers. Slide your finger, the fan scrolls at the edge, release to send. Based on QuickStickers by @LuPlugins."));
            }
        }

        @Override
        public int getItemViewType(int position) {
            if (position == backingRow || position == speedRow) {
                return TYPE_SETTINGS;
            }
            if (position == infoRow) {
                return TYPE_INFO_PRIVACY;
            }
            return TYPE_SHADOW;
        }
    }
}
