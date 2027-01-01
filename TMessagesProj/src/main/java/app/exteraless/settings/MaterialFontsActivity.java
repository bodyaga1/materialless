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
import android.os.Build;
import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.view.ViewGroup;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DispatchQueue;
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
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.Locale;

import app.exteraless.appearance.InterfaceFonts;
import app.exteraless.appearance.InterfaceFontVariants;
import app.exteraless.appearance.GoogleInterfaceFonts;
import app.exteraless.appearance.MaterialMotion;
import app.exteraless.appearance.TapFeedback;
import app.exteraless.settingslist.ExpressiveStyle;

public final class MaterialFontsActivity extends BaseFragment {
    private static final int PICK_FONT = 7931;
    private static final DispatchQueue googleQueue = new DispatchQueue("materialless-google-fonts");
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
    private TextView fontTitle, headline, sample, apply, pick, googleFonts, variants;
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
        googleFonts = button(context, "Google Fonts", colors.surface);
        googleFonts.setOnClickListener(v -> openGoogleFonts());
        categories[LIBRARY].addView(googleFonts, row(MATCH_PARENT, WRAP_CONTENT, 0, 10));
        for (int family = InterfaceFonts.CUSTOM; family <= InterfaceFonts.LAST_CUSTOM; family++) {
            String name = customName(family, family == previewSlot ? preview : null);
            addChoice(context, categories[MY_FONTS], family, name);
        }
        pick = button(context, tr("Добавить шрифт · TTF / OTF", "Add font · TTF / OTF"), colors.surface);
        pick.setOnClickListener(v -> openFile());
        categories[MY_FONTS].addView(pick, row(MATCH_PARENT, WRAP_CONTENT, 0, 8));
        variants = button(context, tr("Оси и запасной шрифт", "Axes & fallback font"), colors.surface);
        variants.setVisibility(Build.VERSION.SDK_INT >= 26 ? View.VISIBLE : View.GONE);
        variants.setOnClickListener(v -> openVariants());
        categories[MY_FONTS].addView(variants, row(MATCH_PARENT, WRAP_CONTENT, 0, 6));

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
                    int selectedFamily = InterfaceFonts.selected();
                    boolean active = selectedFamily == family || InterfaceFonts.fallbackFamily(selectedFamily, null) == family;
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
        googleFonts.setEnabled(!value);
        variants.setEnabled(!value);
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
                choices[slot].setText(customName(slot, preview));
                select(slot, true);
                showCategory(MY_FONTS, true);
            });
        });
    }

    private String customName(int family, InterfaceFonts.Preview imported) {
        String name = InterfaceFonts.localName(family, imported);
        return name.isEmpty() ? tr("Мой шрифт", "My font") + " " + (family - InterfaceFonts.CUSTOM + 1) : name;
    }

    private void openGoogleFonts() {
        if (loading || getParentActivity() == null) return;
        if (emptySlot() < 0) {
            BulletinFactory.of(this).createErrorBulletin(tr("Удалите один из трёх сохранённых шрифтов", "Delete one of the three saved fonts first")).show();
            return;
        }
        final int request = ++generation;
        setLoading(true);
        googleFonts.setText(tr("Загружаем каталог…", "Loading catalog…"));
        googleQueue.postRunnable(() -> {
            List<GoogleInterfaceFonts.Family> result;
            try { result = GoogleInterfaceFonts.catalog(); }
            catch (Exception error) { result = null; }
            final List<GoogleInterfaceFonts.Family> families = result;
            AndroidUtilities.runOnUIThread(() -> {
                if (request != generation || isFinished || isFinishing()) return;
                setLoading(false);
                googleFonts.setText("Google Fonts");
                if (families == null) { googleError(); return; }
                showGoogleCatalog(families);
            });
        });
    }

    private void showGoogleCatalog(List<GoogleInterfaceFonts.Family> families) {
        Context context = getParentActivity();
        if (context == null) return;
        LinearLayout body = new LinearLayout(context);
        body.setPadding(dp(16), 0, dp(16), 0);
        body.setOrientation(LinearLayout.VERTICAL);
        EditText search = new EditText(context);
        search.setSingleLine(true);
        search.setTextColor(colors.text);
        search.setHintTextColor(colors.secondary);
        search.setHint(tr("Поиск шрифтов", "Search fonts"));
        search.setPadding(dp(16), dp(12), dp(16), dp(12));
        search.setBackground(ExpressiveStyle.shape(colors.surface, 22, 22));
        body.addView(search, MATCH_PARENT, WRAP_CONTENT);
        TextView hint = label(context, tr("Загрузка выбранного шрифта из Google. Аа — есть кириллица.", "Downloads the selected font from Google. Аа — supports Cyrillic."), 13, colors.secondary, false);
        body.addView(hint, row(MATCH_PARENT, WRAP_CONTENT, 0, 8));
        ArrayList<GoogleInterfaceFonts.Family> shown = new ArrayList<>(families);
        ListView list = new ListView(context);
        list.setDivider(null);
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int position) { return shown.get(position); }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View convert, ViewGroup parent) {
                TextView text = convert instanceof TextView ? (TextView) convert : label(context, "", 16, colors.text, false);
                text.setText(shown.get(position).toString());
                text.setPadding(dp(16), dp(13), dp(16), dp(13));
                return text;
            }
        };
        list.setAdapter(adapter);
        int height = Math.min(320, Math.max(100, context.getResources().getConfiguration().screenHeightDp / 3));
        body.addView(list, new LinearLayout.LayoutParams(MATCH_PARENT, dp(height)));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence q, int start, int before, int count) {
                String needle = q.toString().trim().toLowerCase(Locale.ROOT);
                shown.clear();
                for (GoogleInterfaceFonts.Family family : families)
                    if (family.name.toLowerCase(Locale.ROOT).contains(needle)) shown.add(family);
                adapter.notifyDataSetChanged();
                list.setSelection(0);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        AlertDialog dialog = new AlertDialog.Builder(context, getResourceProvider()).setTitle("Google Fonts")
                .setView(body).setNegativeButton(tr("Закрыть", "Close"), null).create();
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= shown.size()) return;
            GoogleInterfaceFonts.Family family = shown.get(position);
            dialog.dismiss();
            downloadGoogleFont(family);
        });
        showDialog(dialog);
    }

    private void downloadGoogleFont(GoogleInterfaceFonts.Family family) {
        int slot = emptySlot();
        if (loading || slot < 0) return;
        final int request = ++generation;
        setLoading(true);
        googleFonts.setText(tr("Загружаем…", "Downloading…"));
        googleQueue.postRunnable(() -> {
            InterfaceFonts.Preview loaded;
            try { loaded = GoogleInterfaceFonts.download(family); }
            catch (Exception error) { loaded = null; }
            final InterfaceFonts.Preview result = loaded;
            AndroidUtilities.runOnUIThread(() -> {
                if (request != generation || isFinished || isFinishing()) {
                    if (result != null) result.discard();
                    return;
                }
                setLoading(false);
                googleFonts.setText("Google Fonts");
                if (result == null || InterfaceFonts.hasSavedFont(slot)) {
                    if (result != null) result.discard();
                    googleError();
                    return;
                }
                if (preview != null) preview.discard();
                preview = result;
                previewSlot = slot;
                pendingWeights[slot] = -1;
                choices[slot].setText(customName(slot, preview));
                select(slot, true);
                showCategory(MY_FONTS, true);
            });
        });
    }

    private void googleError() {
        if (!isFinished && getParentActivity() != null) BulletinFactory.of(this)
                .createErrorBulletin(tr("Не удалось загрузить шрифт Google. Проверьте сеть и попробуйте снова.", "Could not download Google font. Check your connection and retry.")).show();
    }

    private void openVariants() {
        final int family = selection;
        if (loading || !InterfaceFonts.isLocalFamily(family) || getParentActivity() == null) {
            if (!loading && getParentActivity() != null) BulletinFactory.of(this).createErrorBulletin(tr("Выберите локальный шрифт", "Select an imported font first")).show();
            return;
        }
        final InterfaceFonts.Preview currentPreview = family == previewSlot ? preview : null;
        final List<InterfaceFontVariants.Axis> axes = InterfaceFonts.editableAxes(family, currentPreview);
        final Map<String, Float> values = InterfaceFonts.axisValues(family, currentPreview);
        Context context = getParentActivity();
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), 0, dp(16), dp(12));
        final int[] fallbackChoice = {Build.VERSION.SDK_INT >= 29 ? InterfaceFonts.fallbackFamily(family, currentPreview) : -1};
        TextView example = label(context, "Hello, мир! · 012345", 24, colors.text, false);
        example.setPadding(dp(16), dp(16), dp(16), dp(16));
        example.setBackground(ExpressiveStyle.shape(colors.hero, 20, 20));
        Runnable refreshExample = () -> example.setTypeface(InterfaceFonts.variantSample(family, currentPreview, values, fallbackChoice[0]));
        refreshExample.run();
        form.addView(example, MATCH_PARENT, WRAP_CONTENT);
        if (axes.isEmpty()) form.addView(label(context, tr("У этого шрифта нет переменных осей", "This font has no variable axes"), 14, colors.secondary, false));
        for (InterfaceFontVariants.Axis axis : axes) {
            if ("ital".equals(axis.tag)) continue; // Italic is selected by the native text role.
            String axisTitle = switch (axis.tag) {
                case "wght" -> tr("Насыщенность", "Weight");
                case "wdth" -> tr("Ширина", "Width");
                case "opsz" -> tr("Оптический размер", "Optical size");
                case "slnt" -> tr("Наклон", "Slant");
                case "GRAD" -> tr("Толщина штриха", "Grade");
                default -> axis.tag;
            };
            TextView value = label(context, "", 15, colors.text, true);
            SeekBar slider = new SeekBar(context);
            slider.setProgressTintList(ColorStateList.valueOf(colors.primary));
            slider.setThumbTintList(ColorStateList.valueOf(colors.primary));
            slider.setMax(1000);
            float initial = Math.max(axis.min, Math.min(axis.max, values.getOrDefault(axis.tag, "wght".equals(axis.tag) ? 400f : axis.def)));
            value.setText(axisTitle + " · " + String.format(Locale.ROOT, "%.1f", initial));
            slider.setProgress(Math.round((initial - axis.min) / (axis.max - axis.min) * 1000));
            slider.setContentDescription(axisTitle);
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onStartTrackingTouch(SeekBar s) {}
                @Override public void onStopTrackingTouch(SeekBar s) {
                    example.removeCallbacks(refreshExample);
                    refreshExample.run();
                }
                @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                    if (!fromUser) return;
                    float selected = axis.min + (axis.max - axis.min) * progress / 1000f;
                    values.put(axis.tag, selected);
                    value.setText(axisTitle + " · " + String.format(Locale.ROOT, "%.1f", selected));
                    example.removeCallbacks(refreshExample);
                    example.postDelayed(refreshExample, 90);
                }
            });
            form.addView(value, row(MATCH_PARENT, WRAP_CONTENT, 0, 10));
            form.addView(slider, row(MATCH_PARENT, WRAP_CONTENT, 0, 0));
        }
        final RadioGroup fallback = new RadioGroup(context);
        fallback.setOrientation(LinearLayout.VERTICAL);
        final int originalFallback = fallbackChoice[0];
        if (Build.VERSION.SDK_INT >= 29) {
            form.addView(label(context, tr("Запасной шрифт для отсутствующих символов", "Fallback for missing characters"), 16, colors.primary, true), row(MATCH_PARENT, WRAP_CONTENT, 0, 12));
            for (int candidate = -1; candidate <= InterfaceFonts.LAST_CUSTOM; candidate++) {
                if (candidate != -1 && (!InterfaceFonts.isLocalFamily(candidate) || candidate == family || !InterfaceFonts.hasSavedFont(candidate))) continue;
                RadioButton item = new RadioButton(context);
                item.setId(100 + candidate);
                item.setTextColor(colors.text);
                item.setButtonTintList(ColorStateList.valueOf(colors.primary));
                item.setText(candidate < 0 ? tr("Системный по умолчанию", "System default") : customName(candidate, null));
                fallback.addView(item);
                if (candidate == originalFallback) fallback.check(item.getId());
            }
            fallback.setOnCheckedChangeListener((group, id) -> {
                fallbackChoice[0] = Math.max(-1, id - 100);
                refreshExample.run();
            });
            form.addView(fallback, MATCH_PARENT, WRAP_CONTENT);
        } else {
            form.addView(label(context, tr("Запасные шрифты доступны с Android 10", "Custom fallback fonts require Android 10"), 13, colors.secondary, false));
        }
        ScrollView scrollForm = new ScrollView(context);
        scrollForm.addView(form);
        showDialog(new AlertDialog.Builder(context, getResourceProvider())
                .setTitle(tr("Параметры шрифта", "Font options"))
                .setView(scrollForm, Math.min(dp(420), context.getResources().getDisplayMetrics().heightPixels / 2))
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .setNeutralButton(tr("Сбросить", "Reset"), (dialog, which) -> applyVariants(family, currentPreview, new java.util.LinkedHashMap<>(), -1))
                .setPositiveButton(tr("Сохранить параметры", "Save options"), (dialog, which) ->
                        applyVariants(family, currentPreview, values, fallbackChoice[0]))
                .create());
    }

    private void applyVariants(int family, InterfaceFonts.Preview currentPreview, Map<String, Float> axes, int fallback) {
        if (isFinished || selection != family || (family == previewSlot ? preview : null) != currentPreview) return;
        if (!InterfaceFonts.saveVariants(family, currentPreview, axes, fallback)) {
            fontApplyError(true);
            return;
        }
        select(family, true);
        if (currentPreview == null && InterfaceFonts.selected() == family && getParentLayout() != null) {
            getParentLayout().rebuildAllFragmentViews(false, false);
        }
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
