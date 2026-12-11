package app.exteraless.settingslist;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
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
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.Components.UItem;

import java.util.ArrayList;

import app.exteraless.appearance.FloatingDockConfig;

/**
 * Экран «О приложении» в том же языке, что и {@link ExpressiveSettings}: заголовок в контенте,
 * большая карточка-герой с «печенькой», секции «Информация», «Ссылки», сетка 2×2 «Проект» и
 * список людей. Как и ExpressiveSettings, отдаёт себя в список блоками фиксированной высоты
 * через {@link #addTo(ArrayList)}, поэтому вставляется в любой экран на UItem.
 *
 * <pre>
 * ExpressiveAbout about = new ExpressiveAbout(context, url -&gt; Browser.openUrl(getParentActivity(), url),
 *         key -&gt; getThemedColor(key));
 * about.setVersions(AndroidUtil.getVersionText(), tdlib, pluginsApi, build);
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
    /** Замени на свои. */
    public static final String URL_FAQ = "https://telegram.org/faq";
    public static final String URL_PRIVACY = "https://telegram.org/privacy";
    public static final String URL_SOURCE = "https://github.com/julfy-0/yougram";
    public static final String URL_CHANNEL = "https://t.me/yougramclient";
    public static final String URL_DISCORD = "https://discord.gg/xzd2mpJWU";
    public static final String URL_TIKTOK = "https://www.tiktok.com/@julfiy0";

    // ------------------------------------------------------------------ высоты блоков, dp
    private static final int H_HERO = 176;
    private static final int H_HEADER = 46;
    private static final int H_ROW = 76;
    private static final int H_ROW_TALL = 92;
    private static final int H_TILES = 138;
    private static final int H_GAP = 24;

    private final Context context;
    private final Actions actions;
    private final ColorSource colors;

    private final ArrayList<FrameLayout> blocks = new ArrayList<>();
    private final ArrayList<Integer> heights = new ArrayList<>();
    private final ArrayList<TextView> headers = new ArrayList<>();
    private final ArrayList<Badge> badges = new ArrayList<>();
    private final ArrayList<Integer> tones = new ArrayList<>();
    private final ArrayList<Row> rows = new ArrayList<>();
    private final ArrayList<Tile> tiles = new ArrayList<>();

    public final FrameLayout titleBlock;
    private final TextView titleText;

    private final FrameLayout heroBlock;
    private final FrameLayout heroSurface;
    private final TextView heroName;
    private final TextView heroTagline;
    private final TextView pillVersion;
    private final TextView pillTdlib;
    private final TextView pillApi;
    private final Badge heroBadge;

    private final TextView versionValue;
    private final TextView tdlibValue;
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

        final int actionBarDp = Math.round(ActionBar.getCurrentActionBarHeight() / AndroidUtilities.density);
        final int titleHeightDp = actionBarDp + 44;

        // ------------------------------------------------------------ заголовок
        titleBlock = new FrameLayout(context);
        titleText = text(32, true, 1);
        titleText.setText(tr("О приложении", "About"));
        titleBlock.addView(titleText, fl(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.LEFT, dp(24), ActionBar.getCurrentActionBarHeight(), dp(24), 0));
        add(titleBlock, titleHeightDp);

        // ------------------------------------------------------------ карточка-герой
        heroBlock = new FrameLayout(context);
        heroSurface = new FrameLayout(context);
        heroBlock.addView(heroSurface, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.TOP, dp(12), dp(4), dp(12), dp(4)));

        heroBadge = badge(R.drawable.msg_info, 8, 0.06f, 0);
        heroSurface.addView(heroBadge.view, fl(dp(72), dp(72), Gravity.LEFT | Gravity.TOP, dp(20), dp(20), 0, 0));

        heroName = text(26, true, 1);
        heroName.setText("Yougram");
        heroSurface.addView(heroName, fl(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.LEFT | Gravity.TOP, dp(108), dp(22), dp(20), 0));

        heroTagline = text(14, false, 3);
        heroTagline.setText(tr("Современный и быстрый клиент Telegram для Android",
                "A modern, fast Telegram client for Android"));
        heroSurface.addView(heroTagline, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.LEFT | Gravity.TOP, dp(108), dp(60), dp(20), 0));

        final LinearLayout pills = new LinearLayout(context);
        pills.setOrientation(LinearLayout.HORIZONTAL);
        heroSurface.addView(pills, fl(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.LEFT | Gravity.BOTTOM, dp(20), 0, dp(20), dp(18)));

        pillVersion = pill(15, true);
        pillVersion.setText("v0");
        pills.addView(pillVersion, ll(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, dp(8), 0));
        pillTdlib = pill(14, false);
        pillTdlib.setText("TDLib");
        pills.addView(pillTdlib, ll(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, dp(8), 0));
        pillApi = pill(14, false);
        pillApi.setText("API");
        pills.addView(pillApi, ll(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));

        add(heroBlock, H_HERO);

        // ------------------------------------------------------------ информация
        header(tr("Информация", "Information"));

        final Row versionRow = row(R.drawable.msg_info, 6, 0.10f, 0,
                tr("Версия Yougram", "Yougram version"), tr("Текущий релиз", "Current release"),
                null, H_ROW, -1);
        versionValue = versionRow.value;

        final Row tdlibRow = row(R.drawable.msg_info, 6, 0.10f, 1,
                tr("Версия API", "API version"), "Telegram API (TDLib)",
                null, H_ROW, -1);
        tdlibValue = tdlibRow.value;

        final Row pluginsRow = row(R.drawable.msg_plugins, 4, 0.12f, 0,
                tr("Версия API плагинов", "Plugins API version"),
                tr("Поддерживаются плагины 2.1-2.4", "Plugins 2.1-2.4 supported"),
                null, H_ROW_TALL, 22);
        pluginsValue = pluginsRow.value;
        pluginsSub = pluginsRow.sub;

        final Row buildRow = row(R.drawable.msg_settings, 8, 0.07f, 0,
                tr("Сборка", "Build"), tr("Код версии", "Version code"),
                null, H_ROW, -1);
        buildValue = buildRow.value;

        // ------------------------------------------------------------ ссылки
        header(tr("Ссылки", "Links"));
        row(R.drawable.msg_link, 6, 0.10f, 0,
                tr("Вопросы о Telegram", "Telegram FAQ"), null, URL_FAQ, H_ROW, -1);
        row(R.drawable.msg_info, 6, 0.10f, 1,
                tr("Политика конфиденциальности", "Privacy Policy"), null, URL_PRIVACY, H_ROW_TALL, -1);

        // ------------------------------------------------------------ проект
        header(tr("Проект", "Project"));
        tilesRow(
                tile(R.drawable.msg_link, 6, 0.10f, 0,
                        tr("Исходный код", "Source code"), tr("Открытый код на GitHub", "Open source on GitHub"), URL_SOURCE),
                tile(R.drawable.msg_share, 8, 0.07f, 1,
                        tr("Официальный канал", "Official channel"), tr("Новости, опросы и релизы", "News, polls and releases"), URL_CHANNEL));
        tilesRow(
                tile(R.drawable.settings_folders, 5, 0.12f, 2,
                        "Discord", tr("Сообщество и поддержка", "Community and support"), URL_DISCORD),
                tile(R.drawable.msg_language, 6, 0.10f, 0,
                        "TikTok", tr("Видео и новости проекта", "Videos and project news"), URL_TIKTOK));

        // ------------------------------------------------------------ разработчики
        header(tr("Разработчики и благодарности", "Developers and credits"));
        row(R.drawable.msg_openprofile, 6, 0.10f, 0, "julfy", tr("Разработка", "Development"), null, H_ROW, -1);
        row(R.drawable.msg_edit, 8, 0.07f, 1, tr("Дизайнер", "Designer"), tr("Дизайн интерфейса", "Interface design"), null, H_ROW, -1);
        row(R.drawable.msg_language, 6, 0.10f, 2, tr("Переводчик", "Translator"), tr("Локализация", "Localization"), null, H_ROW, -1);
        row(R.drawable.msg_info, 8, 0.06f, 0, "TDLib", "Telegram Database Library", null, H_ROW, -1);

        add(new FrameLayout(context), H_GAP);

        applyColors();
    }

    // ---------------------------------------------------------------- список
    public void addTo(ArrayList<UItem> items) {
        for (int i = 0; i < blocks.size(); i++) {
            items.add(UItem.asCustomShadow(blocks.get(i), heights.get(i)));
        }
    }

    public void setVersions(CharSequence appVersion, CharSequence tdlibVersion, CharSequence pluginsApi, CharSequence build) {
        pillVersion.setText(appVersion);
        versionValue.setText(appVersion);
        tdlibValue.setText(tdlibVersion);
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
        final int tertiary = rotate(primary, 55f);
        final int valueColor = dark ? blend(primary, 0xFFFFFFFF, 0.45f) : primary;

        titleText.setTextColor(text);

        // герой
        final int heroBg = blend(bg, primary, dark ? 0.45f : 0.22f);
        final int onHero = on(heroBg);
        heroSurface.setBackground(round(heroBg, 32));
        heroName.setTextColor(onHero);
        heroTagline.setTextColor(blend(onHero, heroBg, 0.22f));
        final int heroBadgeColor = dark ? blend(heroBg, 0xFFFFFFFF, 0.45f) : primary;
        heroBadge.setColors(heroBadgeColor, on(heroBadgeColor));

        final int pillMain = dark ? blend(primary, 0xFFFFFFFF, 0.35f) : primary;
        pillVersion.setBackground(round(pillMain, 20));
        pillVersion.setTextColor(on(pillMain));
        final int pillRest = blend(heroBg, 0xFF000000, 0.20f);
        pillTdlib.setBackground(round(pillRest, 20));
        pillTdlib.setTextColor(on(pillRest));
        pillApi.setBackground(round(pillRest, 20));
        pillApi.setTextColor(on(pillRest));

        // заголовки секций
        final int headerColor = blend(textVar, primary, dark ? 0.55f : 0.35f);
        for (TextView header : headers) {
            header.setTextColor(headerColor);
        }

        // строки
        for (Row row : rows) {
            row.surface.setBackground(round(surface, 24));
            row.title.setTextColor(text);
            row.sub.setTextColor(textVar);
            row.value.setTextColor(valueColor);
        }

        // плитки
        for (Tile tile : tiles) {
            tile.surface.setBackground(round(surface, 24));
            tile.title.setTextColor(text);
            tile.sub.setTextColor(textVar);
        }

        // «печеньки»
        for (int i = 0; i < badges.size(); i++) {
            final int tone = tones.get(i);
            final int base = tone == 1 ? tertiary : primary;
            final int badgeColor = blend(surface, base, dark ? 0.45f : 0.25f);
            badges.get(i).setColors(badgeColor, on(badgeColor));
        }
    }

    // ---------------------------------------------------------------- построение
    private void add(FrameLayout block, int heightDp) {
        blocks.add(block);
        heights.add(heightDp);
    }

    private void header(CharSequence title) {
        final FrameLayout block = new FrameLayout(context);
        final TextView view = text(14, true, 1);
        view.setText(title);
        block.addView(view, fl(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.LEFT | Gravity.BOTTOM, dp(26), 0, dp(24), dp(10)));
        headers.add(view);
        add(block, H_HEADER);
    }

    private Row row(int iconRes, int lobes, float amp, int tone, CharSequence title, CharSequence sub,
                    String url, int heightDp, int valueTopDp) {
        final Row row = new Row();
        final FrameLayout block = new FrameLayout(context);
        row.surface = new FrameLayout(context);
        block.addView(row.surface, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.TOP, dp(12), dp(4), dp(12), dp(4)));

        final LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(14), 0, dp(14), 0);
        row.surface.addView(line, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.TOP, 0, 0, 0, 0));

        row.badge = badge(iconRes, lobes, amp, tone);
        line.addView(row.badge.view, ll(dp(48), dp(48), 0, 0, 0, dp(16), 0));

        final LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        line.addView(column, ll(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, 0, 0, 0, 0));

        row.title = text(17, true, 1);
        row.title.setText(title);
        column.addView(row.title, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));

        row.sub = text(14, false, 2);
        if (sub != null && sub.length() > 0) {
            row.sub.setText(sub);
        } else {
            row.sub.setVisibility(View.GONE);
        }
        column.addView(row.sub, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(2), 0, 0));

        row.value = text(15, true, 1);
        final LinearLayout.LayoutParams valueParams = ll(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, dp(10), 0, 0, 0);
        if (valueTopDp >= 0) {
            valueParams.gravity = Gravity.TOP;
            valueParams.topMargin = dp(valueTopDp);
        }
        line.addView(row.value, valueParams);

        if (url != null) {
            row.surface.setOnClickListener(v -> actions.openUrl(url));
        }
        ScaleStateListAnimator.apply(row.surface);

        rows.add(row);
        add(block, heightDp);
        return row;
    }

    private Tile tile(int iconRes, int lobes, float amp, int tone, CharSequence title, CharSequence sub, String url) {
        final Tile tile = new Tile();
        tile.surface = new FrameLayout(context);

        final LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(16), dp(16), dp(16), dp(16));
        tile.surface.addView(column, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.TOP, 0, 0, 0, 0));

        tile.badge = badge(iconRes, lobes, amp, tone);
        column.addView(tile.badge.view, ll(dp(48), dp(48), 0, 0, 0, 0, 0));
        column.addView(new View(context), ll(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f, 0, 0, 0, 0));

        tile.title = text(18, true, 2);
        tile.title.setText(title);
        column.addView(tile.title, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));

        tile.sub = text(13, false, 2);
        tile.sub.setText(sub);
        column.addView(tile.sub, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(2), 0, 0));

        if (url != null) {
            tile.surface.setOnClickListener(v -> actions.openUrl(url));
        }
        ScaleStateListAnimator.apply(tile.surface);

        tiles.add(tile);
        return tile;
    }

    private void tilesRow(Tile left, Tile right) {
        final FrameLayout block = new FrameLayout(context);
        final LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.HORIZONTAL);
        block.addView(line, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.TOP, 0, 0, 0, 0));
        line.addView(left.surface, ll(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f, dp(12), dp(4), dp(4), dp(4)));
        line.addView(right.surface, ll(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f, dp(4), dp(4), dp(12), dp(4)));
        add(block, H_TILES);
    }

    private TextView pill(float sp, boolean bold) {
        final TextView view = text(sp, bold, 1);
        view.setPadding(dp(14), dp(7), dp(14), dp(7));
        return view;
    }

    private Badge badge(int iconRes, int lobes, float amp, int tone) {
        final Badge badge = new Badge(iconRes, lobes, amp);
        badges.add(badge);
        tones.add(tone);
        return badge;
    }

    // ---------------------------------------------------------------- утилиты
    private static int blend(int a, int b, float t) {
        return ColorUtils.blendARGB(a, b, t);
    }

    private static int on(int color) {
        return ColorUtils.calculateLuminance(color) > 0.5 ? 0xFF10151C : 0xFFFFFFFF;
    }

    private static int rotate(int color, float degrees) {
        final float[] hsl = new float[3];
        ColorUtils.colorToHSL(color, hsl);
        hsl[0] = (hsl[0] + degrees) % 360f;
        if (hsl[0] < 0) {
            hsl[0] += 360f;
        }
        return ColorUtils.HSLToColor(hsl);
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
        return lp;
    }

    private static LinearLayout.LayoutParams ll(int w, int h, float weight, int l, int t, int r, int b) {
        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h, weight);
        lp.setMargins(l, t, r, b);
        return lp;
    }

    private TextView text(float sp, boolean bold, int lines) {
        final TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sp);
        view.setTypeface(bold ? AndroidUtilities.bold() : AndroidUtilities.regular());
        view.setMaxLines(lines);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        return view;
    }

    private ImageView icon(int res) {
        final ImageView view = new ImageView(context);
        view.setImageResource(res);
        view.setScaleType(ImageView.ScaleType.CENTER);
        return view;
    }

    /** Значок в волнистой «печеньке» с иконкой по центру. */
    private final class Badge {
        final FrameLayout view;
        final CookieDrawable shape;
        final ImageView icon;

        Badge(int iconRes, int lobes, float amp) {
            view = new FrameLayout(context);
            shape = new CookieDrawable(lobes, amp);
            view.setBackground(shape);
            icon = ExpressiveAbout.this.icon(iconRes);
            view.addView(icon, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER, 0, 0, 0, 0));
        }

        void setColors(int background, int iconColor) {
            shape.setColor(background);
            tint(icon, iconColor);
        }
    }

    private static final class Row {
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

    private static final class CookieDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final int lobes;
        private final float amp;

        CookieDrawable(int lobes, float amp) {
            this.lobes = lobes;
            this.amp = amp;
        }

        void setColor(int color) {
            paint.setColor(color);
            invalidateSelf();
        }

        @Override
        protected void onBoundsChange(@NonNull Rect bounds) {
            cookie(path, bounds.exactCenterX(), bounds.exactCenterY(),
                    Math.min(bounds.width(), bounds.height()) / 2f, lobes, amp);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            canvas.drawPath(path, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
