package app.exteraless.settingslist;

import android.content.Context;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.appearance.FloatingDockConfig;

/**
 * Содержимое экрана «О приложении» в стиле {@link ExpressiveSettings}.
 * большая карточка-герой с «печенькой», секции «Информация», «Ссылки», сетка 2×2 «Проект» и
 * список авторов. Блоки измеряются по содержимому и добавляются в список через {@link #addTo(ArrayList)}.
 *
 * <pre>
 * ExpressiveAbout about = new ExpressiveAbout(context, url -&gt; Browser.openUrl(getParentActivity(), url),
 *         key -&gt; getThemedColor(key));
 * about.setVersions(appVersion, telegramLayer, pluginsSdk, versionCode);
 * about.addTo(items);
 * </pre>
 */
public final class ExpressiveAbout {

    public interface ColorSource {
        int get(int key);
    }

    public interface Actions {
        void openUrl(String url);
    }

    // ------------------------------------------------------------------ ссылки
    public static final String URL_FAQ = "https://telegram.org/faq";
    public static final String URL_PRIVACY = "https://telegram.org/privacy";
    public static final String URL_SOURCE = "https://github.com/bodyaga1/materialless";
    public static final String URL_CHANNEL = "https://t.me/oppochatt";
    public static final String URL_ISSUES = URL_SOURCE + "/issues";
    public static final String URL_RELEASES = URL_SOURCE + "/releases";

    // ------------------------------------------------------------------ высоты блоков, dp
    private static final int H_ROW = 64;
    private static final int H_ROW_TALL = 72;
    private static final int H_TILES = 112;
    private static final int H_GAP = 24;

    private final Context context;
    private final Actions actions;
    private final ColorSource colors;

    private final ArrayList<FrameLayout> blocks = new ArrayList<>();
    private final ArrayList<Integer> heights = new ArrayList<>();
    private final ArrayList<TextView> headers = new ArrayList<>();
    private final ArrayList<Badge> badges = new ArrayList<>();
    private final ArrayList<Row> rows = new ArrayList<>();
    private final ArrayList<Tile> tiles = new ArrayList<>();
    private boolean firstRowInSection;

    /** @deprecated The title is now in the action bar. Kept for existing plugins. */
    @Deprecated public final FrameLayout titleBlock;

    private final FrameLayout heroBlock;
    private final FrameLayout heroSurface;
    private final TextView heroName;
    private final TextView heroTagline;
    private final TextView heroVersion;
    private final Badge heroBadge;

    private final TextView versionValue;
    private final TextView telegramValue;
    private final TextView pluginsValue;
    private TextView pluginsSub;
    private final TextView buildValue;

    private static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }

    public ExpressiveAbout(Context context, Actions actions, ColorSource colors) {
        this.context = context;
        this.actions = actions;
        this.colors = colors;

        titleBlock = new FrameLayout(context);

        // ------------------------------------------------------------ карточка-герой
        heroBlock = new FrameLayout(context);
        heroSurface = new FrameLayout(context);
        heroBlock.addView(heroSurface, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                 Gravity.TOP, dp(12), dp(1), dp(12), dp(1)));

        final LinearLayout heroContent = new LinearLayout(context);
        heroContent.setOrientation(LinearLayout.VERTICAL);
        heroContent.setPadding(dp(22), dp(22), dp(22), dp(22));
        heroContent.setMinimumHeight(dp(144));
        heroContent.setGravity(Gravity.CENTER_VERTICAL);
        heroSurface.addView(heroContent, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP, 0, 0, 0, 0));
        final LinearLayout heroHeader = new LinearLayout(context);
        heroHeader.setOrientation(LinearLayout.HORIZONTAL);
        heroHeader.setGravity(Gravity.CENTER_VERTICAL);
        heroContent.addView(heroHeader, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));

        heroBadge = badge(R.drawable.msg_info, 0);
        heroHeader.addView(heroBadge.view, ll(dp(72), dp(72), 0, 0, 0, dp(18), 0));
        final LinearLayout heroText = new LinearLayout(context);
        heroText.setOrientation(LinearLayout.VERTICAL);
        heroHeader.addView(heroText, ll(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, 0, 0, 0, 0));

        heroName = text(24, true, 2);
        heroName.setText("materialless");
        heroText.addView(heroName, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));

        heroTagline = text(15, false, 4);
        heroTagline.setText(tr("Современный и быстрый клиент Telegram для Android",
                "A modern, fast Telegram client for Android"));
        heroText.addView(heroTagline, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(4), 0, 0));

        heroVersion = text(13, false, 2);
        heroText.addView(heroVersion, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(4), 0, 0));

        add(heroBlock, LayoutHelper.WRAP_CONTENT);

        // ------------------------------------------------------------ информация
        header(tr("Информация", "Information"));

        final Row versionRow = row(R.drawable.msg_info, 0,
                tr("Версия materialless", "materialless version"), tr("Текущий релиз", "Current release"),
                null, H_ROW, -1);
        versionValue = versionRow.value;

        final Row telegramRow = row(R.drawable.msg_info, 1,
                tr("Версия API", "API version"), tr("Слой Telegram API", "Telegram API layer"),
                null, H_ROW, -1);
        telegramValue = telegramRow.value;

        final Row pluginsRow = row(R.drawable.msg_plugins, 0,
                tr("Версия API плагинов", "Plugins API version"),
                tr("Python SDK exteraless", "exteraless Python SDK"),
                null, H_ROW_TALL, 22);
        pluginsValue = pluginsRow.value;
        pluginsSub = pluginsRow.sub;

        final Row buildRow = row(R.drawable.msg_settings, 0,
                tr("Сборка", "Build"), tr("Код версии", "Version code"),
                null, H_ROW, -1);
        buildValue = buildRow.value;

        // ------------------------------------------------------------ ссылки
        header(tr("Ссылки", "Links"));
        row(R.drawable.msg_link, 0,
                tr("Вопросы о Telegram", "Telegram FAQ"), null, URL_FAQ, H_ROW, -1);
        row(R.drawable.msg_info, 1,
                tr("Политика конфиденциальности", "Privacy Policy"), null, URL_PRIVACY, H_ROW_TALL, -1);

        // ------------------------------------------------------------ проект
        header(tr("Проект", "Project"));
        tilesRow(
                tile(R.drawable.msg_link, 0,
                        tr("Исходный код", "Source code"), tr("Открытый код на GitHub", "Open source on GitHub"), URL_SOURCE),
                tile(R.drawable.msg_share, 1,
                        tr("Официальный канал", "Official channel"), tr("Новости, опросы и релизы", "News, polls and releases"), URL_CHANNEL));
        tilesRow(
                tile(R.drawable.settings_folders, 2,
                         tr("Сообщить об ошибке", "Report a bug"), "GitHub Issues", URL_ISSUES),
                tile(R.drawable.msg_language, 0,
                         tr("Обновления", "Releases"), tr("APK и заметки к версиям", "APKs and release notes"), URL_RELEASES));

        // ------------------------------------------------------------ разработчики
        header(tr("Разработчики и благодарности", "Developers and credits"));
        row(R.drawable.msg_openprofile, 0, "bodyaga1", "materialless", "https://github.com/bodyaga1", H_ROW, -1);
        row(R.drawable.msg_info, 1, "exteraless", tr("Основа форка и плагины", "Fork base and plugins"),
                "https://github.com/exteraless/exteraless", H_ROW, -1);
        row(R.drawable.msg_link, 1, "exteraGram", tr("На основе exteraGram", "Based on exteraGram"),
                "https://github.com/exteraSquad/exteraGram", H_ROW, -1);
        row(R.drawable.msg_edit, 1, "@the8055u · @BlueprintDsgn", tr("Дизайн exteraGram", "exteraGram design"),
                URL_SOURCE + "#credits", H_ROW, -1);
        row(R.drawable.msg_info, 0, "Telegram", "Telegram for Android",
                "https://github.com/DrKLO/Telegram", H_ROW, -1);

        add(new FrameLayout(context), H_GAP);

        applyColors();
    }

    // ---------------------------------------------------------------- список
    public void addTo(ArrayList<UItem> items) {
        for (int i = 0; i < blocks.size(); i++) {
            items.add(UItem.asCustomShadow(blocks.get(i), heights.get(i)));
        }
    }

    public void setVersions(CharSequence appVersion, CharSequence telegramLayer, CharSequence pluginsApi, CharSequence build) {
        heroVersion.setText(appVersion);
        versionValue.setText(appVersion);
        telegramValue.setText(telegramLayer);
        pluginsValue.setText(pluginsApi);
        buildValue.setText(build);
    }

    /** «Версия API плагинов»: текущее значение и поддерживаемый диапазон в подписи строки. */
    public void setPluginsApi(CharSequence current, CharSequence range) {
        pluginsValue.setText(current);
        if (pluginsSub != null) {
            pluginsSub.setText(tr("Поддерживаются плагины ", "Plugins ") + range + tr("", " supported"));
        }
    }

    public void setHeroTexts(CharSequence name, CharSequence tagline) {
        heroName.setText(name);
        heroTagline.setText(tagline);
    }

    // ---------------------------------------------------------------- цвета
    public void applyColors() {
        final boolean dark = Theme.isCurrentThemeDark();
        final int bg = colors.get(Theme.key_windowBackgroundGray);
        final int surface = colors.get(Theme.key_windowBackgroundWhite);
        final int text = colors.get(Theme.key_windowBackgroundWhiteBlackText);
        final int textVar = colors.get(Theme.key_windowBackgroundWhiteGrayText);
        final int primary = colors.get(Theme.getActiveTheme().isMonetNight()
                ? Theme.key_featuredStickers_unread : Theme.key_featuredStickers_addButton);
        final ExpressiveStyle palette = new ExpressiveStyle(bg, primary);
        final int valueColor = dark ? blend(primary, 0xFFFFFFFF, 0.45f) : primary;

        // герой
        final int heroBg = blend(bg, primary, dark ? 0.45f : 0.22f);
        final int onHero = on(heroBg);
        heroSurface.setBackground(round(heroBg, 32));
        heroName.setTextColor(onHero);
        heroTagline.setTextColor(blend(onHero, heroBg, 0.22f));
        heroVersion.setTextColor(blend(onHero, heroBg, 0.40f));
        final int heroBadgeColor = dark ? blend(heroBg, 0xFFFFFFFF, 0.45f) : primary;
        heroBadge.setColors(heroBadgeColor, on(heroBadgeColor));

        // заголовки секций
        final int headerColor = blend(textVar, primary, dark ? 0.55f : 0.35f);
        for (TextView header : headers) {
            header.setTextColor(headerColor);
        }

        // строки
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            boolean last = i + 1 == rows.size() || rows.get(i + 1).first;
            GradientDrawable shape = ExpressiveStyle.shape(surface, row.first ? 24 : 6, last ? 24 : 6);
            row.surface.setBackground(row.arrow == null ? shape : ExpressiveStyle.ripple(shape, text));
            if (row.arrow != null) tint(row.arrow, textVar);
            row.value.setBackground(round(ExpressiveStyle.mix(surface, text, .10f), 18));
            row.title.setTextColor(text);
            row.sub.setTextColor(textVar);
            row.value.setTextColor(valueColor);
        }

        // плитки
        for (Tile tile : tiles) {
            tile.surface.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(surface, 24, 24), text));
            tile.title.setTextColor(text);
            tile.sub.setTextColor(textVar);
        }

        // «печеньки»
        for (int i = 0; i < badges.size(); i++) {
            if (badges.get(i) == heroBadge) continue;
            final int badgeColor = palette.settingsAccent(badges.get(i).seed);
            badges.get(i).setColors(badgeColor, on(badgeColor));
        }
    }

    // ---------------------------------------------------------------- построение
    private void add(FrameLayout block, int heightDp) {
        blocks.add(block);
        heights.add(heightDp);
    }

    private void header(CharSequence title) {
        firstRowInSection = true;
        final FrameLayout block = new FrameLayout(context);
        final TextView view = text(14, true, 2);
        block.setMinimumHeight(dp(46));
        view.setPadding(0, dp(16), 0, 0);
        view.setText(title);
        block.addView(view, fl(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.LEFT | Gravity.BOTTOM, dp(26), 0, dp(24), dp(10)));
        headers.add(view);
        add(block, LayoutHelper.WRAP_CONTENT);
    }

    private Row row(int iconRes, int tone, CharSequence title, CharSequence sub,
                    String url, int heightDp, int valueTopDp) {
        final Row row = new Row();
        row.first = firstRowInSection;
        firstRowInSection = false;
        final FrameLayout block = new FrameLayout(context);
        row.surface = new FrameLayout(context);
        block.addView(row.surface, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP, dp(12), dp(1), dp(12), dp(1)));

        final LinearLayout line = new LinearLayout(context);
        line.setDuplicateParentStateEnabled(true);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(12), dp(12), dp(12), dp(12));
        line.setMinimumHeight(dp(heightDp - 8));
        row.surface.addView(line, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP, 0, 0, 0, 0));

        row.badge = badge(iconRes, tone);
        line.addView(row.badge.view, ll(dp(48), dp(48), 0, 0, 0, dp(12), 0));

        final LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        line.addView(column, ll(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, 0, 0, 0, 0));

        row.title = text(16, true, 3);
        row.title.setText(title);
        column.addView(row.title, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));

        row.sub = text(13, false, 3);
        if (sub != null && sub.length() > 0) {
            row.sub.setText(sub);
        } else {
            row.sub.setVisibility(View.GONE);
        }
        column.addView(row.sub, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(2), 0, 0));

        row.value = text(15, true, 1);
        if (url == null) {
            row.value.setMaxWidth(dp(104));
            row.value.setGravity(Gravity.CENTER);
            row.value.setPadding(dp(10), dp(5), dp(10), dp(5));
            line.addView(row.value, ll(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, dp(6), 0, 0, 0));
        } else {
            row.value.setVisibility(View.GONE);
            row.arrow = new ImageView(context);
            row.arrow.setImageResource(R.drawable.msg_arrowright);
            row.arrow.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            row.arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.arrow.setScaleX(LocaleController.isRTL ? -1f : 1f);
            line.setPaddingRelative(dp(12), dp(12), dp(44), dp(12));
            row.surface.addView(row.arrow, fl(dp(24), dp(24), Gravity.END | Gravity.CENTER_VERTICAL,
                    0, 0, dp(12), 0));
        }

        if (url != null) {
            row.surface.setOnClickListener(v -> actions.openUrl(url));
        }
        MaterialMotion.applyPress(row.surface, .1f, 1.5f);

        rows.add(row);
        add(block, LayoutHelper.WRAP_CONTENT);
        return row;
    }

    private Tile tile(int iconRes, int tone, CharSequence title, CharSequence sub, String url) {
        final Tile tile = new Tile();
        tile.surface = new FrameLayout(context);

        final LinearLayout column = new LinearLayout(context);
        column.setDuplicateParentStateEnabled(true);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(16), dp(16), dp(16), dp(16));
        column.setMinimumHeight(dp(H_TILES - 8));
        tile.surface.addView(column, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP, 0, 0, 0, 0));

        tile.badge = badge(iconRes, tone);
        column.addView(tile.badge.view, ll(dp(48), dp(48), 0, 0, 0, 0, 0));
        column.addView(new View(context), ll(ViewGroup.LayoutParams.MATCH_PARENT, dp(8), 0, 0, 0, 0, 0));

        tile.title = text(16, true, 3);
        tile.title.setText(title);
        column.addView(tile.title, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));

        tile.sub = text(13, false, 4);
        tile.sub.setText(sub);
        column.addView(tile.sub, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(2), 0, 0));

        if (url != null) {
            tile.surface.setOnClickListener(v -> actions.openUrl(url));
        }
        MaterialMotion.applyPress(tile.surface, .1f, 1.5f);

        tiles.add(tile);
        return tile;
    }

    private void tilesRow(Tile left, Tile right) {
        final FrameLayout block = new FrameLayout(context);
        final LinearLayout line = new LinearLayout(context);
        line.setDuplicateParentStateEnabled(true);
        line.setOrientation(LinearLayout.HORIZONTAL);
        block.addView(line, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP, 0, 0, 0, 0));
        line.addView(left.surface, ll(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f, dp(12), dp(1), dp(1), dp(1)));
        line.addView(right.surface, ll(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f, dp(1), dp(1), dp(12), dp(1)));
        add(block, LayoutHelper.WRAP_CONTENT);
    }

    private Badge badge(int iconRes, int tone) {
        final Badge badge = new Badge(iconRes, tone);
        badges.add(badge);
        return badge;
    }

    // ---------------------------------------------------------------- утилиты
    private static int blend(int a, int b, float t) {
        return ColorUtils.blendARGB(a, b, t);
    }

    private static int on(int color) {
        final int background = color | 0xFF000000;
        final double light = ColorUtils.calculateContrast(0xFFFFFFFF, background);
        final double dark = ColorUtils.calculateContrast(0xFF10151C, background);
        if (dark >= 4.5 && dark >= light) return 0xFF10151C;
        return light >= 4.5 ? 0xFFFFFFFF : 0xFF000000;
    }

    private static GradientDrawable round(int color, float radiusDp) {
        final GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private static void tint(ImageView view, int color) {
        view.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
    }

    private static int dp(float value) {
        return AndroidUtilities.dp(value);
    }

    private static FrameLayout.LayoutParams fl(int w, int h, int gravity, int l, int t, int r, int b) {
        final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, gravity);
        lp.setMargins(l, t, r, b);
        lp.setMarginStart(l);
        lp.setMarginEnd(r);
        return lp;
    }

    private static LinearLayout.LayoutParams ll(int w, int h, float weight, int l, int t, int r, int b) {
        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h, weight);
        lp.setMargins(l, t, r, b);
        lp.setMarginStart(l);
        lp.setMarginEnd(r);
        return lp;
    }

    private TextView text(float sp, boolean bold, int lines) {
        final TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTypeface(bold ? AndroidUtilities.bold() : AndroidUtilities.regular());
        view.setMaxLines(lines);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        return view;
    }

    private ImageView icon(int res) {
        final ImageView view = new ImageView(context);
        view.setImageResource(res);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setPadding(dp(10), dp(10), dp(10), dp(10));
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    /** Значок в волнистой «печеньке» с иконкой по центру. */
    private final class Badge {
        final FrameLayout view;
        final int seed;
        final ImageView icon;

        Badge(int iconRes, int tone) {
            if (badges.isEmpty()) {
                view = new MorphingBadgeView(context);
            } else {
                view = new FrameLayout(context);
                view.setDuplicateParentStateEnabled(true);
            }
            seed = iconRes + tone * 31;
            icon = ExpressiveAbout.this.icon(iconRes);
            if (view instanceof MorphingBadgeView) icon.setPadding(dp(17), dp(17), dp(17), dp(17));
            view.addView(icon, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER, 0, 0, 0, 0));
        }

        void setColors(int background, int iconColor) {
            if (this == heroBadge) ((MorphingBadgeView) view).setColor(background);
            else view.setBackground(ExpressiveStyle.settingsBadge(seed, background));
            tint(icon, iconColor);
        }
    }

    private static final class Row {
        boolean first;
        ImageView arrow;
        FrameLayout surface;
        Badge badge;
        TextView title;
        TextView sub;
        TextView value;
    }

    private static final class Tile {
        FrameLayout surface;
        Badge badge;
        TextView title;
        TextView sub;
    }

    // ---------------------------------------------------------------- фигуры
    public static void cookie(Path path, float cx, float cy, float r, int lobes, float amp) {
        path.reset();
        final int steps = 240;
        for (int i = 0; i <= steps; i++) {
            final double t = 2 * Math.PI * i / steps;
            final float rr = (float) (r * (1 - amp + amp * Math.cos(lobes * t)));
            final float x = cx + (float) (rr * Math.cos(t));
            final float y = cy + (float) (rr * Math.sin(t));
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.close();
    }

}
