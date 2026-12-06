package app.exteraless.settings;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.R;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextDetailSettingsCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.LaunchActivity;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.appearance.FloatingDockConfig;
import tw.nekomimi.nekogram.helpers.AppRestartHelper;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;

/**
 * Настройки materialless: только то, что добавлено в форке поверх exteraless.
 * Всё родное для exteraless (общие, оформление, чаты, плагины, прочее) лежит в
 * {@link OpenExteraSettingsActivity}, она открывается из «Настройки exteraless».
 */
public class MateriallessSettingsActivity extends BaseNekoSettingsActivity {

    private int floatingDockRow;
    private int floatingDockSettingsRow;
    private int mslSettingsRow;
    private int dividerRow;

    @Override
    protected void updateRows() {
        super.updateRows();

        floatingDockRow = addRow("floatingDock");
        floatingDockSettingsRow = addRow("floatingDockSettings");
        mslSettingsRow = addRow("materialSettingsList");
        dividerRow = addRow();
    }

    @Override
    protected String getActionBarTitle() {
        return getString(R.string.OpenExtera);
    }

    @Override
    public int getSearchGuid() {
        return 29500;
    }

    @Override
    public int getSearchIcon() {
        return R.drawable.msg_settings_old;
    }

    @Override
    public String getSearchPrefix() {
        // «floatingDock» находится по строке OEAppearanceFloatingDock
        return "OEAppearance";
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position == floatingDockRow) {
            boolean value = AppearanceConfig.floatingDock.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            showRestartHint();
        } else if (position == floatingDockSettingsRow) {
            presentFragment(new FloatingDockSettingsActivity(FloatingDockSettingsActivity.PAGE_MAIN));
        } else if (position == mslSettingsRow) {
            presentFragment(new MaterialSettingsListActivity());
        }
    }

    private void showRestartHint() {
        if (getParentActivity() == null) {
            return;
        }
        BulletinFactory.of(this)
                .createSimpleBulletin(R.raw.info, getString(R.string.OEAppearanceNeedRestart),
                        getString(R.string.OEAppearanceRestartNow),
                        () -> {
                            Activity activity = getParentActivity();
                            if (activity != null) {
                                AppRestartHelper.triggerRebirth(activity,
                                        new Intent(activity, LaunchActivity.class));
                            }
                        })
                .show();
    }

    private class ListAdapter extends BaseListAdapter {

        public ListAdapter(Context context) {
            super(context);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, boolean partial) {
            switch (holder.getItemViewType()) {
                case TYPE_CHECK: {
                    TextCheckCell cell = (TextCheckCell) holder.itemView;
                    cell.setTextAndCheck(getString(R.string.OEAppearanceFloatingDock),
                            AppearanceConfig.floatingDock.Bool(), true);
                    break;
                }
                case TYPE_DETAIL_SETTINGS: {
                    TextDetailSettingsCell cell = (TextDetailSettingsCell) holder.itemView;
                    if (position == floatingDockSettingsRow) {
                        cell.setTextAndValueAndIcon(
                                FloatingDockConfig.tr("Настройки дока", "Dock settings"),
                                FloatingDockConfig.tr(
                                        "Кнопки, размеры, цвета, поиск и анимации",
                                        "Buttons, size, colors, search and animation"),
                                R.drawable.msg_settings, true);
                    } else if (position == mslSettingsRow) {
                        cell.setTextAndValueAndIcon(
                                FloatingDockConfig.tr("Список настроек", "Settings list"),
                                FloatingDockConfig.tr(
                                        "Вид, группы, порядок кнопок и разделители главного экрана настроек",
                                        "Style, groups, item order and dividers of the main settings screen"),
                                R.drawable.msg_reorder, false);
                    }
                    break;
                }
            }
        }

        @Override
        public int getItemViewType(int position) {
            if (position == floatingDockRow) {
                return TYPE_CHECK;
            } else if (position == floatingDockSettingsRow || position == mslSettingsRow) {
                return TYPE_DETAIL_SETTINGS;
            }
            return TYPE_SHADOW;
        }
    }
}
