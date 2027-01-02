package app.exteraless.settings;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.SparseIntArray;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ColorPicker;
import org.telegram.ui.Components.SectionsScrollView;

import java.util.ArrayList;
import java.util.Locale;

import app.exteraless.settingslist.ExpressiveStyle;
import tw.nekomimi.nekogram.helpers.MonetHelper;

final class MaterialAccentActivity extends BaseFragment {
    private static final int MAX_PRESETS = 5;
    private static final int APPLY = 1;
    private static final int FOOTER_BUTTON_DP = 52;
    private final EditText[] fields = new EditText[3];
    private final View[] swatches = new View[3];
    private ExpressiveStyle colors;
    private SharedPreferences presets;
    private LinearLayout screen;
    private LinearLayout presetButtons;
    private FrameLayout previewHolder;
    private TextView previewStatus;
    private ImageView expand;
    private SparseIntArray previewColors;
    private String previewSeeds;
    private boolean selecting;
    private int preset, presetCount;
    private final Runnable updatePreview = this::refreshPreview;

    @Override public boolean isSupportEdgeToEdge() { return true; }

    @Override public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(tr("Акценты темы", "Theme accents"));
        actionBar.createMenu().addItem(APPLY, R.drawable.ic_ab_done, getResourceProvider())
                .setContentDescription(tr("Сохранить акценты темы", "Save theme accents"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) finishFragment();
                else if (id == APPLY && !isFinished && fields[0] != null) apply();
            }
        });
        colors = new ExpressiveStyle(getResourceProvider());
        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(colors.canvas | 0xff000000);
        screen = new LinearLayout(context);
        screen.setOrientation(LinearLayout.VERTICAL);
        root.addView(screen, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        // Keep the header outside the content viewport, as in MaterialFontsActivity.
        // On normal phones all controls fit; the viewport only scrolls for unusually
        // short windows, enlarged accessibility fonts or when the keyboard is open.
        applyStandaloneSettingsHeader();
        actionBar.setAddToContainer(false);
        AndroidUtilities.removeFromParent(actionBar);
        screen.addView(actionBar, -1, -2);
        LinearLayout form = new LinearLayout(context);
        SectionsScrollView scroll = new SectionsScrollView(context, form, getResourceProvider());
        scroll.setDrawBackground(false);
        scroll.setDrawSectionSurfaces(false);
        scroll.setDrawSectionCorners(false);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(6), dp(16), dp(8));
        form.setFocusableInTouchMode(true);
        scroll.addView(form, -1, -2);
        onInsets(mSystemInsets.left, mSystemInsets.top, mSystemInsets.right, mSystemInsets.bottom);
        presets = context.getSharedPreferences("materialless_accent_presets", Context.MODE_PRIVATE);
        presetCount = Math.max(1, Math.min(MAX_PRESETS, presets.getInt("count", 1)));
        preset = Math.max(0, Math.min(presetCount - 1, presets.getInt("selected", 0)));
        if (!presets.contains("preset_0")) {
            presets.edit().putString("preset_0", MonetHelper.getCustomAccents()).apply();
        }
        presetButtons = new LinearLayout(context);
        presetButtons.setOrientation(LinearLayout.HORIZONTAL);
        presetButtons.setGravity(Gravity.CENTER_VERTICAL);
        form.addView(presetButtons, ExpressiveStyle.row(-1, -2, 0, 0));

        LinearLayout heading = new LinearLayout(context);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = ExpressiveStyle.label(context, tr("Предпросмотр", "Preview"), 19, colors.text, true);
        heading.addView(title, ExpressiveStyle.row(0, -2, 1, 0));
        expand = MaterialAccentPreview.icon(context, R.drawable.ic_gofullscreen, colors.text, colors.surface);
        expand.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        expand.setContentDescription(tr("Открыть предпросмотр темы", "Open theme preview"));
        expand.setOnClickListener(v -> {
            AndroidUtilities.cancelRunOnUIThread(updatePreview);
            refreshPreview();
            if (expand.isEnabled() && previewColors != null) {
                presentFragment(new ExpandedPreview(currentAccount, previewColors.clone()));
            }
        });
        heading.addView(expand, ExpressiveStyle.row(dp(44), dp(44), 0, 0));
        form.addView(heading, ExpressiveStyle.row(-1, -2, 0, 4));
        previewHolder = new FrameLayout(context);
        form.addView(previewHolder, ExpressiveStyle.row(-1, -2, 0, 4));
        previewStatus = ExpressiveStyle.label(context, "", 12, colors.secondary, false);
        previewStatus.setVisibility(View.GONE);
        form.addView(previewStatus, ExpressiveStyle.row(-1, -2, 0, 4));

        form.addView(ExpressiveStyle.label(context, tr("Цвета палитры", "Palette colors"), 19, colors.text, true),
                ExpressiveStyle.row(-1, -2, 0, 8));
        String[] labels = {tr("Основной", "Primary"), tr("Дополнительный", "Secondary"),
                tr("Третий (необязательно)", "Third (optional)")};
        for (int i = 0; i < fields.length; i++) addColorRow(form, i, labels[i]);

        addButton(form, tr("Цвета обоев", "Use wallpaper colors"), R.drawable.menu_feature_wallpaper,
                colors.surface, () -> setAccents(""));
        selectPreset(preset);
        form.requestFocus();
        return fragmentView = root;
    }

    private void addColorRow(LinearLayout form, int index, String title) {
        Context context = form.getContext();
        LinearLayout card = new LinearLayout(context);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(12), dp(4), dp(8), dp(4));
        card.setMinimumHeight(dp(56));
        card.setBackground(ExpressiveStyle.shape(colors.surface, 22, 22));
        View swatch = swatches[index] = new View(context);
        swatch.setContentDescription(tr("Выбрать цвет: ", "Choose color: ") + title);
        swatch.setOnClickListener(v -> chooseColor(index, title));
        card.addView(swatch, ExpressiveStyle.row(dp(44), dp(44), 0, 0));
        LinearLayout text = new LinearLayout(context);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPaddingRelative(dp(12), 0, dp(4), 0);
        text.addView(ExpressiveStyle.label(context, title, 13, colors.secondary, false),
                ExpressiveStyle.row(-1, -2, 0, 0));
        EditText field = fields[index] = new EditText(context);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7)});
        field.setTextColor(colors.text);
        field.setHintTextColor(colors.secondary);
        field.setHint("#RRGGBB");
        field.setTextSize(17);
        field.setTypeface(AndroidUtilities.bold());
        field.setContentDescription(title);
        field.setPadding(0, 0, 0, 0);
        field.setBackground(null);
        text.addView(field, ExpressiveStyle.row(-1, -2, 0, 1));
        card.addView(text, ExpressiveStyle.row(0, -2, 1, 0));
        ImageView edit = MaterialAccentPreview.icon(context, R.drawable.msg_edit, colors.text, Color.TRANSPARENT);
        edit.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        edit.setContentDescription(tr("Выбрать цвет: ", "Choose color: ") + title);
        edit.setOnClickListener(v -> chooseColor(index, title));
        card.addView(edit, ExpressiveStyle.row(dp(44), dp(44), 0, 0));
        form.addView(card, ExpressiveStyle.row(-1, -2, 0, 4));
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (selecting) return;
                updateSwatch(index);
                AndroidUtilities.cancelRunOnUIThread(updatePreview);
                AndroidUtilities.runOnUIThread(updatePreview, 140);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private void chooseColor(int index, String title) {
        Context context = getParentActivity();
        if (context == null) return;
        String seed = normalizeSeed(fields[index].getText().toString());
        int initial = seed == null ? colors.primary : Color.parseColor(seed);
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), 0, dp(16), 0);
        ColorPicker picker = new ColorPicker(context, false, (color, number, applyNow) -> {});
        picker.setResourcesProvider(getResourceProvider());
        picker.setType(-1, false, 1, 1, false, 0, false);
        picker.setColor(initial, 0);
        body.addView(picker, ExpressiveStyle.row(-1, dp(278), 0, 6));
        AlertDialog dialog = new AlertDialog.Builder(context, getResourceProvider())
                .setTitle(title).setView(body)
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .setPositiveButton(tr("Выбрать", "Choose"), (d, which) ->
                        fields[index].setText(String.format(Locale.ROOT, "#%06X", picker.getColor() & 0xFFFFFF)))
                .create();
        showDialog(dialog);
    }

    private void addButton(LinearLayout form, String text, int icon, int color, Runnable action) {
        LinearLayout button = new LinearLayout(form.getContext());
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        button.setBackground(ExpressiveStyle.button(color, 26, 0));
        if (icon != 0) {
            ImageView image = new ImageView(form.getContext());
            image.setImageDrawable(MaterialAccentPreview.packedIcon(form.getContext(), icon));
            image.setColorFilter(ExpressiveStyle.ink(color));
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams lp = ExpressiveStyle.row(dp(22), dp(22), 0, 0);
            lp.setMarginEnd(dp(8));
            button.addView(image, lp);
        }
        TextView label = ExpressiveStyle.label(form.getContext(), text, 16, ExpressiveStyle.ink(color), true);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine(false);
        button.addView(label, ExpressiveStyle.row(-2, -2, 0, 0));
        button.setContentDescription(text);
        button.setOnClickListener(v -> action.run());
        int height = Math.max(dp(FOOTER_BUTTON_DP), Math.round(label.getTextSize() * 1.5f) + dp(16));
        button.setMinimumHeight(height);
        form.addView(button, ExpressiveStyle.row(-1, -2, 0, 10));
    }

    private void updatePresetButtons() {
        presetButtons.removeAllViews();
        String draft = draftSeeds();
        for (int i = 0; i < presetCount; i++) {
            int index = i;
            String value = i == preset && draft != null ? draft : presets.getString("preset_" + i, "");
            addPresetButton(Integer.toString(i + 1), value, i == preset, () -> selectPreset(index));
        }
        if (presetCount < MAX_PRESETS) {
            addPresetButton("+", "", false, () -> {
                int next = presetCount++;
                presets.edit().putInt("count", presetCount).apply();
                selectPreset(next);
            });
        }
    }

    private void addPresetButton(String title, String value, boolean selected, Runnable action) {
        int fill = selected ? colors.primary : colors.surface;
        LinearLayout button = new LinearLayout(presetButtons.getContext());
        button.setOrientation(LinearLayout.VERTICAL);
        button.setGravity(Gravity.CENTER);
        button.setMinimumWidth(dp(52));
        button.setMinimumHeight(dp(54));
        button.setPadding(dp(4), dp(5), dp(4), dp(5));
        button.setBackground(ExpressiveStyle.button(fill, 18, 0));
        TextView number = ExpressiveStyle.label(button.getContext(), title, 16, ExpressiveStyle.ink(fill), true);
        number.setGravity(Gravity.CENTER);
        button.addView(number, ExpressiveStyle.row(-1, -2, 0, 0));
        if (!value.isEmpty()) {
            LinearLayout dots = new LinearLayout(button.getContext());
            dots.setGravity(Gravity.CENTER);
            for (String part : value.split(" ")) {
                String seed = normalizeSeed(part);
                if (seed == null || dots.getChildCount() == 3) continue;
                View dot = new View(button.getContext());
                GradientDrawable circle = ExpressiveStyle.shape(Color.parseColor(seed), 9, 9);
                circle.setStroke(dp(1), ExpressiveStyle.ink(fill));
                dot.setBackground(circle);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(9), dp(9));
                if (dots.getChildCount() > 0) params.setMarginStart(dp(2));
                dots.addView(dot, params);
            }
            button.addView(dots, ExpressiveStyle.row(-1, -2, 0, 3));
        }
        button.setSelected(selected);
        button.setContentDescription(title.equals("+") ? tr("Добавить пресет", "Add preset") : tr("Пресет ", "Preset ") + title);
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        if (presetButtons.getChildCount() > 0) params.setMarginStart(dp(5));
        presetButtons.addView(button, params);
    }

    private void selectPreset(int index) {
        preset = index;
        presets.edit().putInt("selected", index).apply();
        AndroidUtilities.cancelRunOnUIThread(updatePreview);
        selecting = true;
        String[] seeds = presets.getString("preset_" + index, "").split(" ");
        for (int i = 0; i < fields.length; i++) {
            fields[i].setError(null);
            fields[i].setText(i < seeds.length ? seeds[i] : "");
            updateSwatch(i);
        }
        selecting = false;
        refreshPreview();
        updatePresetButtons();
    }

    private void updateSwatch(int i) {
        String seed = normalizeSeed(fields[i].getText().toString());
        int fill = seed == null ? colors.canvas : Color.parseColor(seed);
        GradientDrawable circle = ExpressiveStyle.shape(fill, 22, 22);
        circle.setStroke(dp(1), colors.outline);
        swatches[i].setBackground(ExpressiveStyle.ripple(circle, ExpressiveStyle.ink(fill)));
    }

    static String normalizeSeed(String text) {
        text = text.trim();
        if (!text.matches("#?[0-9a-fA-F]{6}")) return null;
        return "#" + (text.startsWith("#") ? text.substring(1) : text).toUpperCase(Locale.ROOT);
    }

    private String draftSeeds() {
        ArrayList<String> seeds = new ArrayList<>(3);
        for (int i = 0; i < fields.length; i++) {
            String text = fields[i].getText().toString().trim();
            if (i == 2 && text.isEmpty()) continue;
            String seed = normalizeSeed(text);
            if (seed == null) return null;
            seeds.add(seed);
        }
        return String.join(" ", seeds);
    }

    private void refreshPreview() {
        if (previewHolder == null) return;
        String value = draftSeeds();
        boolean blank = true;
        for (EditText field : fields) blank &= field.getText().toString().trim().isEmpty();
        if (value == null && blank) value = "";
        boolean valid = value != null;
        expand.setEnabled(valid && previewColors != null);
        expand.setAlpha(valid ? 1f : .45f);
        previewStatus.setVisibility(valid ? View.GONE : View.VISIBLE);
        previewStatus.setText(tr("Введите два корректных HEX-цвета", "Enter two valid HEX colors"));
        if (!valid) {
            if (previewColors != null) return;
            value = MonetHelper.getCustomAccents();
        }
        if (value.equals(previewSeeds) && previewColors != null) return;
        SparseIntArray next = Theme.getMonetPreviewColors(value);
        if (next == null) {
            expand.setEnabled(false);
            expand.setAlpha(.45f);
            previewStatus.setText(tr("Предпросмотр недоступен", "Preview unavailable"));
            previewStatus.setVisibility(View.VISIBLE);
            return;
        }
        previewSeeds = value;
        previewColors = next;
        expand.setEnabled(valid);
        previewHolder.removeAllViews();
        previewHolder.addView(new MaterialAccentPreview(previewHolder.getContext(), currentAccount, next),
                new FrameLayout.LayoutParams(-1, -2));
        if (valid) updatePresetButtons();
    }

    private void apply() {
        String value = draftSeeds();
        if (value == null) {
            for (int i = 0; i < fields.length; i++) {
                EditText field = fields[i];
                String text = field.getText().toString().trim();
                if (i == 2 && text.isEmpty()) continue;
                if (normalizeSeed(text) == null) {
                    field.setError(tr("Введите цвет в формате #RRGGBB", "Enter a color in #RRGGBB format"));
                    field.requestFocus();
                    return;
                }
            }
            return;
        }
        presets.edit().putString("preset_" + preset, value).apply();
        setAccents(value);
    }

    private void setAccents(String value) {
        AndroidUtilities.hideKeyboard(fragmentView);
        finishFragment();
        MonetHelper.setCustomAccents(value);
    }

    @Override public void onInsets(int left, int top, int right, int bottom) {
        if (screen != null) screen.setPadding(left, 0, right, bottom);
    }

    @Override public void onFragmentDestroy() {
        AndroidUtilities.cancelRunOnUIThread(updatePreview);
        previewHolder = null;
        super.onFragmentDestroy();
    }

    private static final class ExpandedPreview extends BaseFragment {
        private final SparseIntArray palette;

        ExpandedPreview(int account, SparseIntArray palette) {
            super();
            currentAccount = account;
            this.palette = palette;
        }

        @Override public boolean isSupportEdgeToEdge() { return true; }

        @Override public View createView(Context context) {
            actionBar.setBackButtonImage(R.drawable.ic_ab_back);
            actionBar.setTitle(tr("Предпросмотр темы", "Theme preview"));
            actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
                @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
            });
            LinearLayout body = new LinearLayout(context);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(8), dp(8), dp(8), dp(12));
            SectionsScrollView scroll = new SectionsScrollView(context, body, getResourceProvider());
            scroll.setFillViewport(true);
            scroll.setDrawBackground(false);
            scroll.setDrawSectionSurfaces(false);
            scroll.setDrawSectionCorners(false);
            FrameLayout root = new FrameLayout(context);
            root.setBackgroundColor(palette.get(Theme.key_chat_wallpaper, new ExpressiveStyle(getResourceProvider()).canvas));
            scroll.addView(body);
            // SimpleGlass inserts the action bar alongside the scroll view, not inside it.
            root.addView(scroll, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
            applyStandaloneSettingsHeader(scroll);
            body.addView(new MaterialAccentPreview(context, currentAccount, palette, true),
                    ExpressiveStyle.row(-1, -2, 1, 0));
            return fragmentView = root;
        }
    }
}
