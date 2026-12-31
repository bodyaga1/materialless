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
import android.graphics.Typeface;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.ImageView;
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
    private static final int SYSTEM = 0, LIBRARY = 1, MY_FONTS = 2;
    private final TextView[] choices = new TextView[InterfaceFonts.LAST_FAMILY + 1];
    private final TextView[] specimens = new TextView[choices.length];
    private final LinearLayout[] choiceCards = new LinearLayout[choices.length];
    private final TextView[] weights = new TextView[InterfaceFonts.BOLD + 1];
    private final TextView[] tabs = new TextView[3];
    private final LinearLayout[] categories = new LinearLayout[3];
    private final TextView[] counts = new TextView[3];
    private final LinearLayout[] customRows = new LinearLayout[3];
    private final ImageView[] deleteButtons = new ImageView[3];
    private ExpressiveStyle colors;
    private SectionsScrollView scroll;
    private LinearLayout screen, footer;
    private TextView fontTitle, headline, sample, apply, pick;
    private int category = -1;
    private final int[] pendingWeights = new int[InterfaceFonts.LAST_FAMILY + 1];
    {
        Arrays.fill(pendingWeights, -1);
    }
    private InterfaceFonts.Preview preview;
    private int selection = -1, generation, previewSlot = -1;
    private boolean loading;

    @Override public boolean isSupportEdgeToEdge() { return true; }

    // This screen owns its header and background; a navigation crossfade must
    // not draw the preceding settings header (or its search button) above it.
    @Override public boolean isActionBarCrossfadeEnabled() { return false; }

    @Override public int getSwipeBackStatusBarColor() {
        return colors != null ? colors.canvas | 0xff000000 : super.getSwipeBackStatusBarColor();
    }

    @Override protected boolean drawSimpleGlassNavigationBar() { return false; }

    @Override protected int getSimpleGlassBottomInset() { return 0; }

    @Override public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(tr("Шрифты", "Fonts"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        colors = new ExpressiveStyle(getResourceProvider());
        FrameLayout frame = new FrameLayout(context);
        frame.setBackgroundColor(colors.canvas | 0xff000000);
        screen = new LinearLayout(context);
        screen.setOrientation(LinearLayout.VERTICAL);
        frame.addView(screen, MATCH_PARENT, MATCH_PARENT);
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        scroll = new SectionsScrollView(context, column, getResourceProvider());
        scroll.setDrawBackground(false);
        scroll.setDrawSectionSurfaces(false);
        scroll.setDrawSectionCorners(false);
        scroll.addView(column, MATCH_PARENT, WRAP_CONTENT);
        // Keep the native pills, but put the bar inside our opaque root. When
        // the bar is a separate navigation-container child, that container
        // offsets the content below it and the transparent header exposes the
        // previous screen. The layout now measures the bar above the pinned
        // preview itself; the scrolling list must not request another inset.
        applyStandaloneSettingsHeader();
        actionBar.setAddToContainer(false);
        AndroidUtilities.removeFromParent(actionBar);
        screen.addView(actionBar, MATCH_PARENT, WRAP_CONTENT);
        final android.content.res.Configuration config = context.getResources().getConfiguration();
        final float fontScale = Math.max(1f, config.fontScale);
        final boolean singleColumn = config.screenWidthDp / fontScale < 310;
        final boolean pinned = !singleColumn && config.screenHeightDp / fontScale >= 560;
        LinearLayout previewBlock = new LinearLayout(context);
        previewBlock.setOrientation(LinearLayout.VERTICAL);
        if (pinned) {
            previewBlock.setPadding(dp(12), dp(6), dp(12), 0);
            screen.addView(previewBlock, MATCH_PARENT, WRAP_CONTENT);
        } else {
            // On short screens or enlarged fonts the preview scrolls too, so no
            // control is stranded below an oversized fixed header.
            column.addView(previewBlock, MATCH_PARENT, WRAP_CONTENT);
        }
        screen.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        LinearLayout hero = new LinearLayout(context);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(18), dp(18), dp(18), dp(18));
        hero.setBackground(ExpressiveStyle.shape(colors.hero, 32, 32));
        LinearLayout titleRow = new LinearLayout(context);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        fontTitle = label(context, "", 22, colors.text, true);
        titleRow.addView(fontTitle, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        TextView tag = label(context, tr("Превью", "Preview"), 12, colors.secondary, true);
        tag.setPadding(dp(12), dp(6), dp(12), dp(6));
        tag.setBackground(ExpressiveStyle.shape(ExpressiveStyle.mix(colors.hero, colors.text, .10f), 18, 18));
        titleRow.addView(tag, WRAP_CONTENT, WRAP_CONTENT);
        hero.addView(titleRow, row(MATCH_PARENT, WRAP_CONTENT, 0, 0));
        headline = label(context, tr("Hello, мир!", "Hello, world!"), 32, colors.text, true);
        hero.addView(headline, row(MATCH_PARENT, WRAP_CONTENT, 0, 16));
        sample = label(context, "Аа Бб Вв · Aa Bb Cc · 012345", 15, colors.secondary, false);
        hero.addView(sample, row(MATCH_PARENT, WRAP_CONTENT, 0, 8));
        LinearLayout weightRow = new LinearLayout(context);
        weightRow.setOrientation(singleColumn ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        String[] weightNames = {tr("Обычная", "Regular"), tr("Полужирная", "Semibold"), tr("Жирная", "Bold")};
        for (int w = 0; w < weights.length; w++) {
            final int weight = w;
            TextView option = weights[w] = label(context, weightNames[w], 13, colors.text, true);
            option.setGravity(Gravity.CENTER);
            option.setMinHeight(dp(48));
            option.setPadding(dp(6), dp(8), dp(6), dp(8));
            LinearLayout.LayoutParams lp = singleColumn ? row(MATCH_PARENT, WRAP_CONTENT, 0, w == 0 ? 0 : 4)
                    : new LinearLayout.LayoutParams(0, MATCH_PARENT, 1);
            if (!singleColumn && w > 0) lp.setMarginStart(dp(4));
            weightRow.addView(option, lp);
            MaterialMotion.applyPress(option, .06f, 1.4f);
            option.setOnClickListener(v -> {
                if (loading || selection < 0 || weightFor(selection) == weight) return;
                pendingWeights[selection] = weight;
                updatePreview();
                Typeface face = faceFor(selection);
                specimens[selection].setTypeface(face);
                choices[selection].setTypeface(titleFaceFor(selection));
                TapFeedback.perform(v);
            });
        }
        hero.addView(weightRow, row(MATCH_PARENT, WRAP_CONTENT, 0, 16));
        previewBlock.addView(hero, row(MATCH_PARENT, WRAP_CONTENT, 0, 0));

        LinearLayout tabBar = new LinearLayout(context);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setPadding(dp(4), dp(4), dp(4), dp(4));
        tabBar.setBackground(ExpressiveStyle.shape(colors.surface, 28, 28));
        String[] tabNames = {tr("Системные", "System"), tr("Коллекция", "Library"), tr("Мои", "My fonts")};
        for (int i = 0; i < tabs.length; i++) {
            final int tab = i;
            TextView option = tabs[i] = label(context, tabNames[i], 14, colors.secondary, true);
            option.setGravity(Gravity.CENTER);
            option.setMinHeight(dp(44));
            option.setPadding(dp(5), dp(8), dp(5), dp(8));
            tabBar.addView(option, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
            option.setOnClickListener(v -> showCategory(tab, true));
        }
        previewBlock.addView(tabBar, row(MATCH_PARENT, WRAP_CONTENT, 0, 12));

        for (int i = 0; i < categories.length; i++) {
            LinearLayout group = categories[i] = new LinearLayout(context);
            group.setOrientation(LinearLayout.VERTICAL);
            column.addView(group, row(MATCH_PARENT, WRAP_CONTENT, 0, 0));
            section(context, group, i, tabNames[i]);
        }
        String[] names = {tr("По умолчанию", "Default"), "Roboto", tr("Узкий", "Condensed"),
                tr("С засечками", "Serif"), tr("Системный", "System")};
        for (int family = 0; family < names.length; family++) {
            addChoice(context, categories[SYSTEM], family, names[family]);
        }
        counts[SYSTEM].setText(String.valueOf(names.length));
        for (InterfaceFonts.BundledFont font : InterfaceFonts.BundledFont.values()) {
            addChoice(context, categories[LIBRARY], font.id(), font.label);
        }
        counts[LIBRARY].setText(String.valueOf(InterfaceFonts.BundledFont.values().length));
        for (int family = InterfaceFonts.CUSTOM; family <= InterfaceFonts.LAST_CUSTOM; family++) {
            String name = tr("Мой шрифт", "My font") + " " + (family - InterfaceFonts.CUSTOM + 1);
            addChoice(context, categories[MY_FONTS], family, name);
        }
        pick = button(context, tr("Добавить шрифт · TTF / OTF", "Add font · TTF / OTF"), colors.surface);
        pick.setOnClickListener(v -> openFile());
        categories[MY_FONTS].addView(pick, row(MATCH_PARENT, WRAP_CONTENT, 0, 8));

        footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.VERTICAL);
        onInsets(mSystemInsets.left, mSystemInsets.top, mSystemInsets.right, mSystemInsets.bottom);
        screen.addView(footer, MATCH_PARENT, WRAP_CONTENT);
        apply = button(context, tr("Применить", "Apply"), colors.primary);
        apply.setOnClickListener(v -> applySelectedFont());
        footer.addView(apply, row(MATCH_PARENT, WRAP_CONTENT, 0, 0));
        if (selection < 0) selection = InterfaceFonts.selected();
        select(faceFor(selection) == null ? InterfaceFonts.DEFAULT : selection, false);
        showCategory(category < 0 ? categoryForFamily(selection) : category, false);
        setLoading(loading);
        return fragmentView = frame;
    }

    private static int categoryForFamily(int family) {
        return InterfaceFonts.isLocalFamily(family) ? MY_FONTS
                : family <= InterfaceFonts.SYSTEM ? SYSTEM : LIBRARY;
    }

    private void showCategory(int tab, boolean scrollTop) {
        if (tab < 0 || tab >= tabs.length) return;
        category = tab;
        for (int i = 0; i < tabs.length; i++) {
            boolean active = i == tab;
            tabs[i].setSelected(active);
            tabs[i].setTextColor(active ? ExpressiveStyle.ink(colors.primary) : colors.secondary);
            tabs[i].setBackground(active ? ExpressiveStyle.button(colors.primary, 24, 0)
                    : ExpressiveStyle.button(colors.surface, 12, 0));
            categories[i].setVisibility(active ? View.VISIBLE : View.GONE);
        }
        if (scrollTop) scroll.scrollTo(0, 0);
    }

    private void section(Context context, LinearLayout column, int index, String title) {
        LinearLayout heading = new LinearLayout(context);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPaddingRelative(dp(8), dp(4), dp(8), dp(6));
        heading.addView(label(context, title, 15, colors.primary, true),
                new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        TextView count = counts[index] = label(context, "", 14, colors.secondary, true);
        heading.addView(count, WRAP_CONTENT, WRAP_CONTENT);
        column.addView(heading, row(MATCH_PARENT, WRAP_CONTENT, 0, 4));
    }

    private void addChoice(Context context, LinearLayout parent, int family, String name) {
        boolean local = InterfaceFonts.isLocalFamily(family);
        LinearLayout card = choiceCards[family] = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPaddingRelative(dp(16), dp(10), dp(16), dp(10));
        card.setMinimumHeight(dp(60));
        card.setOnClickListener(v -> select(family, true));
        card.setContentDescription(name);
        MaterialMotion.applyPress(card, .06f, 1.4f);
        TextView choice = choices[family] = label(context, name, 19, colors.text, true);
        choice.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(choice, row(MATCH_PARENT, WRAP_CONTENT, 0, 0));
        TextView specimen = specimens[family] = label(context,
                tr("Привет, как дела? · 0123", "Hello, how are you? · 0123"), 13, colors.secondary, false);
        specimen.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(specimen, row(MATCH_PARENT, WRAP_CONTENT, 0, 4));
        if (!local) {
            parent.addView(card, row(MATCH_PARENT, WRAP_CONTENT, 0, 4));
            return;
        }

        int slot = family - InterfaceFonts.CUSTOM;
        LinearLayout customRow = customRows[slot] = new LinearLayout(context);
        customRow.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(customRow, row(MATCH_PARENT, WRAP_CONTENT, 0, 6));
        customRow.addView(card, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        ImageView delete = deleteButtons[slot] = new ImageView(context);
        delete.setImageResource(R.drawable.msg_delete);
        delete.setColorFilter(colors.text);
        delete.setScaleType(ImageView.ScaleType.CENTER);
        delete.setBackground(ExpressiveStyle.button(colors.surface, 24, 0));
        delete.setContentDescription(tr("Удалить шрифт", "Delete font") + " " + (slot + 1));
        delete.setOnClickListener(v -> confirmDelete(family));
        LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        deleteParams.setMarginStart(dp(6));
        customRow.addView(delete, deleteParams);
    }

    private TextView button(Context context, String name, int bg) {
        TextView button = label(context, name, 16, ExpressiveStyle.ink(bg), true);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(52));
        button.setPadding(dp(14), dp(12), dp(14), dp(12));
        button.setBackground(ExpressiveStyle.button(bg, 26, 0));
        MaterialMotion.applyPress(button, .06f, 1.4f);
        return button;
    }

    private void select(int family, boolean animate) {
        selection = family;
        Typeface selectedFace = faceFor(family);
        int localCount = 0;
        for (int i = 0; i < choices.length; i++) {
            TextView option = choices[i];
            LinearLayout card = choiceCards[i];
            boolean active = i == family;
            Typeface face = active ? selectedFace : faceFor(i);
            boolean local = InterfaceFonts.isLocalFamily(i);
            if (local) {
                int slot = i - InterfaceFonts.CUSTOM;
                customRows[slot].setVisibility(face == null ? View.GONE : View.VISIBLE);
                deleteButtons[slot].setVisibility(i == previewSlot ? View.GONE : View.VISIBLE);
                if (face == null) continue;
                localCount++;
            }
            card.setSelected(active);
            option.setTypeface(titleFaceFor(i));
            specimens[i].setTypeface(face);
            int background = active ? colors.primary : colors.surface;
            int ink = active ? ExpressiveStyle.ink(background) : colors.text;
            option.setTextColor(ink);
            specimens[i].setTextColor(active ? ink : colors.secondary);
            int top = active || local || i == InterfaceFonts.DEFAULT || i == InterfaceFonts.LAST_CUSTOM + 1 ? 24 : 7;
            int bottom = active || local || i == InterfaceFonts.SYSTEM || i == InterfaceFonts.LAST_FAMILY ? 24 : 7;
            card.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(background, top, bottom), ink));
        }
        counts[MY_FONTS].setText(localCount + "/" + customRows.length);
        updatePreview();
        if (animate) {
            MaterialMotion.changed(headline, 5);
            MaterialMotion.changed(sample, 3);
        }
    }

    private int weightFor(int family) {
        int pending = pendingWeights[family];
        return pending >= 0 ? pending : InterfaceFonts.weight(family);
    }

    private Typeface faceFor(int family) {
        return InterfaceFonts.sample(family, weightFor(family), false, family == previewSlot ? preview : null);
    }

    private Typeface titleFaceFor(int family) {
        return InterfaceFonts.sample(family, weightFor(family), true, family == previewSlot ? preview : null);
    }

    private void updatePreview() {
        int weight = weightFor(selection);
        InterfaceFonts.Preview selectedPreview = selection == previewSlot ? preview : null;
        sample.setTypeface(InterfaceFonts.sample(selection, weight, false, selectedPreview));
        headline.setTypeface(InterfaceFonts.sample(selection, weight, true, selectedPreview));
        fontTitle.setText(choices[selection].getText());
        fontTitle.setTypeface(titleFaceFor(selection));
        for (int i = 0; i < weights.length; i++) {
            TextView option = weights[i];
            boolean active = weight == i;
            int bg = active ? colors.primary : colors.surface;
            option.setSelected(active);
            option.setTextColor(active ? ExpressiveStyle.ink(bg) : colors.text);
            option.setTypeface(InterfaceFonts.sample(selection, i, false, selectedPreview));
            option.setBackground(ExpressiveStyle.button(bg, active ? 22 : 12, 0));
        }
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
        pick.setText(value ? tr("Читаем шрифт…", "Loading font…") : tr("Добавить шрифт · TTF / OTF", "Add font · TTF / OTF"));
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
                showCategory(MY_FONTS, true);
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
        if (screen != null) screen.setPadding(left, 0, right, 0);
        if (footer != null) footer.setPadding(dp(16), dp(6), dp(16), dp(6) + bottom);
    }


}
