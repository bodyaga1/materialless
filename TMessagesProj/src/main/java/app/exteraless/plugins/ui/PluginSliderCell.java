package app.exteraless.plugins.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;

import app.exteraless.plugins.PluginsController;

import java.math.BigDecimal;
import java.math.RoundingMode;

final class PluginSliderCell extends LinearLayout {
    private final TextView title;
    private final TextView subtitle;
    private final SeekBar slider;
    private JSONObject row;
    private PluginsController.SettingsAdmission settingsAdmission;
    private BigDecimal minimum, maximum, step;
    private boolean touching, tracking, cancelled;
    private int committedProgress;
    private String pendingValue;

    PluginSliderCell(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(12), AndroidUtilities.dp(21), AndroidUtilities.dp(6));
        title = new TextView(context);
        title.setTextSize(16);
        addView(title, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        subtitle = new TextView(context);
        subtitle.setTextSize(13);
        addView(subtitle, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        slider = new SeekBar(context) {
            @Override public boolean onTouchEvent(MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) touching = true;
                // After a rebind the old finger can still send MOVE and UP to this child.
                if (!touching) return false;
                cancelled = action == MotionEvent.ACTION_CANCEL;
                if (cancelled || action == MotionEvent.ACTION_UP) touching = false;
                boolean handled = super.onTouchEvent(event);
                if (cancelled) {
                    setProgress(committedProgress);
                    if (isEnabled() && row != null) showValue(valueAt(committedProgress));
                    cancelled = false;
                }
                return handled;
            }
        };
        addView(slider, new LayoutParams(LayoutParams.MATCH_PARENT, AndroidUtilities.dp(48)));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (row == null || !fromUser || cancelled || !bar.isEnabled()) return;
                String json = valueAt(progress);
                showValue(json);
                if (tracking) {
                    pendingValue = json;
                } else {
                    commit(json);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                tracking = true;
                pendingValue = null;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                tracking = false;
                String value = pendingValue;
                pendingValue = null;
                if (row == null || cancelled || value == null) return;
                commit(value);
            }
        });
    }

    private void commit(String value) {
        String owner = row.optString("plugin_id");
        PluginsController controller = PluginsController.getInstance();
        PluginsController.SettingEditResult result = controller.notifyBoundSettingChangedFromUi(
                settingsAdmission, row.optString("key"), value);
        // Keep only authoritative values as committed, including a custom
        // normalized result or a write which raced owner retirement.
        slider.setProgress(committedProgress);
        showValue(valueAt(committedProgress));
        if (result != PluginsController.SettingEditResult.CONFIRMED) {
            android.widget.Toast.makeText(getContext(), LocaleController.getString(R.string.PluginsSettingNotConfirmed), android.widget.Toast.LENGTH_SHORT).show();
        }
        if (result != PluginsController.SettingEditResult.NOT_ADMITTED
                || !controller.isPluginSettingsAdmissionCurrent(settingsAdmission)) {
            controller.reloadSettingsScreen(owner);
        }
    }

    private String valueAt(int progress) {
        BigDecimal value = minimum.add(step.multiply(BigDecimal.valueOf(progress))).min(maximum);
        return row.optBoolean("integral") ? value.setScale(0, RoundingMode.HALF_UP).toPlainString()
                : Double.toString(value.doubleValue());
    }

    private void cancelDrag() {
        if (!touching) return;
        MotionEvent cancel = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, 0, 0, 0);
        slider.onTouchEvent(cancel);
        cancel.recycle();
    }

    @Override protected void onDetachedFromWindow() {
        cancelDrag();
        super.onDetachedFromWindow();
    }

    private void showValue(String value) {
        title.setText(row.optString("text") + " · " + value);
    }

    void bind(JSONObject data, PluginsController.SettingsAdmission admission) {
        cancelDrag();
        row = data;
        settingsAdmission = admission;
        double low = row.optDouble("min", 0), high = row.optDouble("max", 100), interval = row.optDouble("step", 1);
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        subtitle.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        subtitle.setText(row.optString("subtext", ""));
        subtitle.setVisibility(subtitle.length() == 0 ? GONE : VISIBLE);
        ColorStateList tint = ColorStateList.valueOf(Theme.getColor(Theme.key_switchTrackChecked));
        slider.setProgressTintList(tint);
        slider.setThumbTintList(tint);
        int ticks = 0;
        if (Double.isFinite(low) && Double.isFinite(high) && Double.isFinite(interval) && high > low && interval > 0) {
            minimum = BigDecimal.valueOf(low);
            maximum = BigDecimal.valueOf(high);
            step = BigDecimal.valueOf(interval);
            BigDecimal count = maximum.subtract(minimum).divide(step, 0, RoundingMode.CEILING);
            if (count.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) <= 0) ticks = count.intValue();
        }
        slider.setEnabled(ticks > 0);
        slider.setMax(ticks);
        if (ticks == 0) {
            slider.setProgress(committedProgress = 0);
            title.setText(row.optString("text"));
            return;
        }
        double value = row.optDouble("value", low);
        BigDecimal selected = BigDecimal.valueOf(Double.isFinite(value) ? value : low).max(minimum).min(maximum);
        // Include the shorter last interval when choosing the closest thumb position.
        int below = selected.subtract(minimum).divide(step, 0, RoundingMode.FLOOR).intValue();
        BigDecimal lower = minimum.add(step.multiply(BigDecimal.valueOf(below)));
        BigDecimal upper = lower.add(step).min(maximum);
        committedProgress = below < ticks && upper.subtract(selected).compareTo(selected.subtract(lower)) <= 0 ? below + 1 : below;
        slider.setProgress(committedProgress);
        showValue(valueAt(committedProgress));
    }

    public static class Factory extends UItem.UItemFactory<PluginSliderCell> {
        @Override
        public PluginSliderCell createView(Context context, RecyclerListView list, int account, int guid,
                                           Theme.ResourcesProvider provider) {
            return new PluginSliderCell(context);
        }

        @Override
        public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView list) {
            ((PluginSliderCell) view).bind((JSONObject) item.object, (PluginsController.SettingsAdmission) item.object2);
        }

        @Override
        public boolean isClickable() {
            return false;
        }

        @Override
        public boolean equals(UItem first, UItem second) {
            return first.id == second.id;
        }

        @Override
        public boolean contentsEquals(UItem first, UItem second) {
            if (first.id != second.id || first.object2 != second.object2) {
                return false;
            }
            if (first.object == second.object) {
                return true;
            }
            if (!(first.object instanceof JSONObject) || !(second.object instanceof JSONObject)) {
                return false;
            }
            JSONObject a = (JSONObject) first.object;
            JSONObject b = (JSONObject) second.object;
            return a.optDouble("value", 0) == b.optDouble("value", 0)
                    && a.optDouble("min", 0) == b.optDouble("min", 0)
                    && a.optDouble("max", 100) == b.optDouble("max", 100)
                    && a.optDouble("step", 1) == b.optDouble("step", 1)
                    && a.optBoolean("integral") == b.optBoolean("integral")
                    && a.optString("text").equals(b.optString("text"))
                    && a.optString("subtext").equals(b.optString("subtext"))
                    && a.optString("plugin_id").equals(b.optString("plugin_id"))
                    && a.optString("key").equals(b.optString("key"));
        }
    }
}
