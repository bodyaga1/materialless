package app.exteraless.settings;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import java.util.ArrayList;

import app.exteraless.appearance.AvatarCornersSeekBar;
import app.exteraless.utils.UtilsConfig;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;

/**
 * «Внешний вид → Всегда показывать снежинки → Частицы».
 * Вид частиц, количество, прозрачность, скорость падения и вращения.
 */
public class SnowParticlesActivity extends BaseFragment {

    private static final int ID_MODE = -301;
    private static final int ID_COUNT = -302;
    private static final int ID_ALPHA = -303;
    private static final int ID_SPEED = -304;
    private static final int ID_ROTATION = -305;

    private UniversalRecyclerView listView;
    private AvatarCornersSeekBar countSlider, alphaSlider, speedSlider, rotationSlider;

    private CharSequence[] modes() {
        return new CharSequence[]{
                getString(R.string.OESnowModeSnowflakes),
                getString(R.string.OESnowModeSakura),
                getString(R.string.OESnowModeMatrix),
                getString(R.string.OESnowModeRain),
                getString(R.string.OESnowModeLeaves)
        };
    }

    private AvatarCornersSeekBar makeSlider(Context context, int min, int max, int title, int value,
                                            String suffix, AvatarCornersSeekBar.OnDrag onDrag) {
        AvatarCornersSeekBar bar = new AvatarCornersSeekBar(context, v -> {
            onDrag.run(v);
            applyChanges(false);
        }, min, max, getString(title), String.valueOf(min) + suffix, String.valueOf(max) + suffix);
        bar.setValueSuffix(suffix);
        bar.setValue(value);
        if (!org.telegram.ui.Components.RecyclerListView.materialSettingsEnabled()) {
            bar.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        }
        return bar;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.OESnowParticles));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });
        ActionBarMenuItem reset = actionBar.createMenu().addItem(0, R.drawable.msg_reset);
        reset.setContentDescription(getString(R.string.Reset));
        reset.setOnClickListener(v -> {
            UtilsConfig.resetSnow();
            countSlider.setValue(UtilsConfig.snowCount.Int());
            alphaSlider.setValue(UtilsConfig.snowAlpha.Int());
            speedSlider.setValue(UtilsConfig.snowSpeed.Int());
            rotationSlider.setValue(UtilsConfig.snowRotation.Int());
            applyChanges(true);
        });

        countSlider = makeSlider(context, 20, 300, R.string.OESnowCount, UtilsConfig.snowCount.Int(), "",
                v -> UtilsConfig.snowCount.setConfigInt(v));
        alphaSlider = makeSlider(context, 10, 100, R.string.OESnowAlpha, UtilsConfig.snowAlpha.Int(), "%",
                v -> UtilsConfig.snowAlpha.setConfigInt(v));
        speedSlider = makeSlider(context, 20, 300, R.string.OESnowSpeed, UtilsConfig.snowSpeed.Int(), "%",
                v -> UtilsConfig.snowSpeed.setConfigInt(v));
        rotationSlider = makeSlider(context, 20, 300, R.string.OESnowRotation, UtilsConfig.snowRotation.Int(), "%",
                v -> UtilsConfig.snowRotation.setConfigInt(v));

        final FrameLayout content = new FrameLayout(context);
        content.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        listView = new UniversalRecyclerView(this, this::fillItems, this::onItemClick, (item, view, position, x, y) -> false);
        listView.setSettingsSections();
        listView.setUniversalSettingsGroupStyles();
        content.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        if (!applyStandaloneSettingsHeader(listView)) actionBar.setAdaptiveBackground(listView);
        fragmentView = content;
        return fragmentView;
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        final CharSequence[] modes = modes();
        final int mode = Math.max(0, Math.min(modes.length - 1, UtilsConfig.snowMode.Int()));
        items.add(UItem.asHeader(getString(R.string.OESnowParticles)));
        items.add(UItem.asButton(ID_MODE, getString(R.string.OESnowMode), modes[mode]));
        items.add(UItem.asShadow(null));
        items.add(UItem.asCustom(ID_COUNT, countSlider));
        items.add(UItem.asCustom(ID_ALPHA, alphaSlider));
        items.add(UItem.asCustom(ID_SPEED, speedSlider));
        if (mode != UtilsConfig.SNOW_MODE_SNOWFLAKES) {
            items.add(UItem.asCustom(ID_ROTATION, rotationSlider));
        }
        items.add(UItem.asShadow(getString(mode == UtilsConfig.SNOW_MODE_SNOWFLAKES
                ? R.string.OESnowParticlesInfoSnow : R.string.OESnowParticlesInfo)));
    }

    private void onItemClick(UItem item, View view, int position, float x, float y) {
        if (item.id != ID_MODE || getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle(getString(R.string.OESnowMode));
        builder.setItems(modes(), (dialog, which) -> {
            UtilsConfig.snowMode.setConfigInt(which);
            applyChanges(true);
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        showDialog(builder.create());
    }

    /** Эффект сам читает значения на каждом кадре; пересобираем список только при смене структуры. */
    private void applyChanges(boolean rebuildList) {
        if (rebuildList && listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
    }
}
