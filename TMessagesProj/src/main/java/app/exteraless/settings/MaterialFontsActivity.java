package app.exteraless.settings;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static app.exteraless.appearance.FloatingDockConfig.tr;
import static app.exteraless.settingslist.ExpressiveStyle.label;
import static app.exteraless.settingslist.ExpressiveStyle.row;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.SectionsScrollView;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

import app.exteraless.appearance.InterfaceFonts;
import app.exteraless.appearance.MaterialMotion;
import app.exteraless.appearance.TapFeedback;
import app.exteraless.settingslist.ExpressiveStyle;

public final class MaterialFontsActivity extends BaseFragment {
    private static final int PICK_FONT = 7931;
    private final TextView[] choices = new TextView[InterfaceFonts.LAST_FAMILY + 1];
    private final LinearLayout[] customRows = new LinearLayout[3];
    private final ImageView[] deleteButtons = new ImageView[3];
    private ExpressiveStyle colors;
    private SectionsScrollView scroll;
    private LinearLayout footer;
    private TextView headline, sample, apply, pick, weightLabel;
    private SeekBar weightSlider;
    private final int[] pendingWeights = new int[InterfaceFonts.LAST_FAMILY + 1];
    {
        Arrays.fill(pendingWeights, -1);
    }
    private InterfaceFonts.Preview preview;
    private int selection = -1, generation, previewSlot = -1;
    private boolean loading;

    @Override public boolean isSupportEdgeToEdge() { return true; }

    @Override protected boolean drawSimpleGlassNavigationBar() { return false; }

    @Override protected int getSimpleGlassBottomInset() { return 0; }

    @Override public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(tr("Шрифт интерфейса", "Interface font"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        colors = new ExpressiveStyle(getResourceProvider());
        FrameLayout frame = new FrameLayout(context);
        frame.setBackgroundColor(colors.canvas);
        LinearLayout screen = new LinearLayout(context);
        screen.setOrientation(LinearLayout.VERTICAL);
        frame.addView(screen, MATCH_PARENT, MATCH_PARENT);
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        scroll = new SectionsScrollView(context, column, getResourceProvider());
        scroll.setDrawBackground(false);
        scroll.setDrawSectionSurfaces(false);
        scroll.setDrawSectionCorners(false);
        scroll.addView(column, MATCH_PARENT, WRAP_CONTENT);
        screen.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        applyStandaloneSettingsHeader(scroll);

        LinearLayout hero = new LinearLayout(context);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(22), dp(20), dp(22), dp(22));
        hero.setBackground(ExpressiveStyle.shape(colors.hero, 32, 32));
        headline = label(context, "Аа Бб  ·  Aa Bb", 30, colors.text, true);
        sample = label(context, "Встретимся у метро в 18:30?\nSee you at the café!", 17, colors.text, false);
        hero.addView(headline, row(MATCH_PARENT, WRAP_CONTENT, 0, 0));
        hero.addView(sample, row(MATCH_PARENT, WRAP_CONTENT, 0, 10));
        LinearLayout weightRow = new LinearLayout(context);
        weightRow.setGravity(Gravity.CENTER_VERTICAL);
        weightLabel = label(context, "", 13, colors.text, false);
        weightRow.addView(weightLabel, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        weightSlider = new SeekBar(context);
        weightSlider.setMax(InterfaceFonts.BOLD);
        weightSlider.setProgressTintList(ColorStateList.valueOf(colors.text));
        weightSlider.setThumbTintList(ColorStateList.valueOf(colors.text));
        weightRow.addView(weightSlider, new LinearLayout.LayoutParams(dp(112), dp(44)));
        hero.addView(weightRow, row(MATCH_PARENT, WRAP_CONTENT, 0, 8));
        weightSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser || selection < 0) return;
                pendingWeights[selection] = progress;
                updatePreview();
                choices[selection].setTypeface(faceFor(selection));
                TapFeedback.perform(bar);
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        column.addView(hero, row(MATCH_PARENT, WRAP_CONTENT, 0, 4));

        String[] names = {tr("По умолчанию", "Default"), "Roboto", tr("Узкий", "Condensed"),
                tr("С засечками", "Serif"), tr("Системный", "System")};
        for (int family = 0; family < names.length; family++) {
            addChoice(context, column, family, names[family]);
        }
        for (InterfaceFonts.BundledFont font : InterfaceFonts.BundledFont.values()) {
            addChoice(context, column, font.id(), font.label);
        }
        for (int family = InterfaceFonts.CUSTOM; family <= InterfaceFonts.LAST_CUSTOM; family++) {
            String name = tr("Мой шрифт", "My font") + " " + (family - InterfaceFonts.CUSTOM + 1);
            addChoice(context, column, family, name);
        }
        footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.VERTICAL);
        onInsets(mSystemInsets.left, mSystemInsets.top, mSystemInsets.right, mSystemInsets.bottom);
        screen.addView(footer, MATCH_PARENT, WRAP_CONTENT);
        pick = button(context, tr("Выбрать шрифт", "Choose font"), colors.surface);
        pick.setOnClickListener(v -> openFile());
        footer.addView(pick, row(MATCH_PARENT, WRAP_CONTENT, 0, 0));
        apply = button(context, tr("Применить", "Apply"), colors.primary);
        apply.setOnClickListener(v -> applySelectedFont());
        footer.addView(apply, row(MATCH_PARENT, WRAP_CONTENT, 0, 8));
        if (selection < 0) selection = InterfaceFonts.selected();
        select(faceFor(selection) == null ? InterfaceFonts.DEFAULT : selection, false);
        setLoading(loading);
        return fragmentView = frame;
    }

    private void addChoice(Context context, LinearLayout column, int family, String name) {
        TextView choice = choices[family] = label(context, name, 17, colors.text, false);
        choice.setTag(name);
        choice.setPaddingRelative(dp(20), dp(12), dp(20), dp(12));
        choice.setMinHeight(dp(52));
        choice.setOnClickListener(v -> select(family, true));
        if (!InterfaceFonts.isLocalFamily(family)) {
            column.addView(choice, row(MATCH_PARENT, WRAP_CONTENT, 0, family == InterfaceFonts.DEFAULT ? 14 : 3));
            return;
        }

        int slot = family - InterfaceFonts.CUSTOM;
        LinearLayout customRow = customRows[slot] = new LinearLayout(context);
        customRow.setGravity(Gravity.CENTER_VERTICAL);
        column.addView(customRow, row(MATCH_PARENT, WRAP_CONTENT, 0, 3));
        customRow.addView(choice, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        ImageView delete = deleteButtons[slot] = new ImageView(context);
        delete.setImageResource(R.drawable.msg_delete);
        delete.setColorFilter(colors.text);
        delete.setScaleType(ImageView.ScaleType.CENTER);
        delete.setBackground(ExpressiveStyle.button(colors.surface, 24, 0));
        delete.setContentDescription(tr("Удалить шрифт", "Delete font") + " " + (slot + 1));
        delete.setOnClickListener(v -> confirmDelete(family));
        customRow.addView(delete, new LinearLayout.LayoutParams(dp(48), dp(48)));
    }

    private TextView button(Context context, String name, int bg) {
        TextView button = label(context, name, 16, ExpressiveStyle.ink(bg), true);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(52));
        button.setPadding(dp(14), dp(12), dp(14), dp(12));
        button.setBackground(ExpressiveStyle.button(bg, 26, 0));
        return button;
    }

    private void select(int family, boolean animate) {
        selection = family;
        Typeface selectedFace = faceFor(family);
        for (int i = 0; i < choices.length; i++) {
            TextView option = choices[i];
            boolean active = i == family;
            Typeface face = i == family ? selectedFace : faceFor(i);
            boolean local = InterfaceFonts.isLocalFamily(i);
            if (local) {
                int slot = i - InterfaceFonts.CUSTOM;
                customRows[slot].setVisibility(face == null ? View.GONE : View.VISIBLE);
                deleteButtons[slot].setVisibility(i == previewSlot ? View.GONE : View.VISIBLE);
                if (face == null) continue;
            }
            option.setSelected(active);
            option.setText((active ? "✓  " : "") + option.getTag());
            option.setTypeface(face);
            option.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(active ? colors.hero : colors.surface,
                    i == InterfaceFonts.DEFAULT ? 24 : 6, local || i == InterfaceFonts.LAST_FAMILY ? 24 : 6), colors.text));
        }
        weightSlider.setProgress(weightFor(family));
        updatePreview();
        if (animate) {
            MaterialMotion.changed(headline, 5);
            MaterialMotion.changed(sample, 3);
            if (MaterialMotion.enabled()) scroll.smoothScrollTo(0, 0); else scroll.scrollTo(0, 0);
        }
    }

    private int weightFor(int family) {
        int pending = pendingWeights[family];
        return pending >= 0 ? pending : InterfaceFonts.weight(family);
    }

    private Typeface faceFor(int family) {
        return InterfaceFonts.sample(family, weightFor(family), false, family == previewSlot ? preview : null);
    }

    private void updatePreview() {
        int weight = weightFor(selection);
        InterfaceFonts.Preview selectedPreview = selection == previewSlot ? preview : null;
        sample.setTypeface(InterfaceFonts.sample(selection, weight, false, selectedPreview));
        headline.setTypeface(InterfaceFonts.sample(selection, weight, true, selectedPreview));
        String value = switch (weight) {
            case InterfaceFonts.BOLD -> tr("Жирная", "Bold");
            case InterfaceFonts.SEMIBOLD -> tr("Полужирная", "Semibold");
            default -> tr("Обычная", "Regular");
        };
        weightLabel.setText(tr("Жирность", "Weight") + " · " + value);
        weightSlider.setContentDescription(tr("Жирность шрифта", "Font weight") + " · " + value);
    }

    private int emptySlot() {
        for (int slot = InterfaceFonts.CUSTOM; slot <= InterfaceFonts.LAST_CUSTOM; slot++) {
            if (!InterfaceFonts.hasSavedFont(slot)) return slot;
        }
        return -1;
    }

    private void confirmDelete(int family) {
        if (getParentActivity() == null) return;
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(tr("Удалить шрифт?", "Delete this font?"))
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .setPositiveButton(tr("Удалить", "Delete"), (dialog, which) -> {
                    boolean active = InterfaceFonts.selected() == family;
                    if (!InterfaceFonts.delete(family)) return;
                    pendingWeights[family] = -1;
                    if (selection == family) selection = InterfaceFonts.selected();
                    if (active && getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
                    select(selection, false);
                }).create());
    }

    private void openFile() {
        if (emptySlot() < 0) {
            BulletinFactory.of(this).createErrorBulletin(tr("Удалите один из трёх сохранённых шрифтов", "Delete one of the three saved fonts first")).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try { startActivityForResult(intent, PICK_FONT); }
        catch (RuntimeException e) { error(); }
    }

    private void setLoading(boolean value) {
        loading = value;
        pick.setEnabled(!value);
        apply.setEnabled(!value);
        apply.setAlpha(value ? .5f : 1f);
        pick.setText(value ? tr("Читаем шрифт…", "Loading font…") : tr("Выбрать шрифт", "Choose font"));
    }

    @Override public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode != PICK_FONT) { super.onActivityResultFragment(requestCode, resultCode, data); return; }
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null || isFinished) return;
        Uri uri = data.getData();
        int slot = emptySlot();
        if (slot < 0) return;
        int request = ++generation;
        setLoading(true);
        Utilities.globalQueue.postRunnable(() -> {
            InterfaceFonts.Preview loaded = null;
            try (InputStream in = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri)) {
                loaded = InterfaceFonts.prepare(in);
            } catch (RuntimeException | IOException ignored) {
                if (loaded != null) loaded.discard();
                loaded = null;
            }
            InterfaceFonts.Preview result = loaded;
            AndroidUtilities.runOnUIThread(() -> {
                if (request != generation || isFinished || isFinishing()) {
                    if (result != null) result.discard();
                    return;
                }
                setLoading(false);
                if (result == null) { error(); return; }
                if (preview != null) preview.discard();
                preview = result;
                previewSlot = slot;
                pendingWeights[slot] = -1;
                select(slot, true);
            });
        });
    }

    private void applySelectedFont() {
        if (loading || isFinished) return;
        final int selected = selection;
        if (selected < InterfaceFonts.DEFAULT || selected > InterfaceFonts.LAST_FAMILY) {
            fontApplyError(false);
            return;
        }
        final InterfaceFonts.Preview selectedPreview = selected == previewSlot ? preview : null;
        InterfaceFonts.ApplyResult result;
        try {
            result = InterfaceFonts.applyChecked(selected, weightFor(selected), selectedPreview);
        } catch (RuntimeException ignored) {
            // A write or refresh may already have changed the font. Keep the
            // editor and its preview available rather than reporting failure
            // as an invalid file or closing as if saving succeeded.
            result = InterfaceFonts.ApplyResult.UNCONFIRMED;
        }
        if (result != InterfaceFonts.ApplyResult.APPLIED) {
            fontApplyError(result != InterfaceFonts.ApplyResult.REJECTED);
            return;
        }
        if (selected == previewSlot && preview == selectedPreview) preview = null;
        if (isFinished) return;
        if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
        finishFragment();
    }

    private void fontApplyError(boolean unconfirmed) {
        if (isFinished || getParentActivity() == null) return;
        BulletinFactory.of(this).createErrorBulletin(unconfirmed
                ? tr("Не удалось подтвердить сохранение шрифта. Часть изменений может не сохраниться. Попробуйте снова.",
                    "Could not confirm saving the font. Some changes may not persist. Try again.")
                : tr("Не удалось применить выбранный шрифт", "Could not apply the selected font")).show();
    }

    private void error() {
        BulletinFactory.of(this).createErrorBulletin(tr("Выберите файл TTF или OTF до 16 МБ", "Choose a TTF or OTF file up to 16 MB")).show();
    }

    @Override public void onFragmentDestroy() {
        generation++;
        if (preview != null) preview.discard();
        super.onFragmentDestroy();
    }

    @Override public void onInsets(int left, int top, int right, int bottom) {
        if (footer != null) footer.setPadding(dp(16) + left, dp(6), dp(16) + right, dp(6) + bottom);
    }


}
