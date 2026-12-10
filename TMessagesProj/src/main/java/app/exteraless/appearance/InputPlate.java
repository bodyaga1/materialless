package app.exteraless.appearance;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.app.Activity;
import android.animation.ValueAnimator;
import org.telegram.ui.Components.CubicBezierInterpolator;
import android.content.Context;
import android.content.ContextWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ChatActivityEnterView;
import org.telegram.ui.Components.SizeNotifierFrameLayout;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.WeakHashMap;

import app.exteraless.features.BuiltInFeatures;

/**
 * Общая подложка под панелью ввода: бывший плагин input_plate (@letzlarp).
 * Подложка от края до края с дугой к низу, круглые кнопки по бокам и «таблетка» поля ввода.
 * Координаты рассчитаны на экран шириной 1080 px и масштабируются: скрепка x 32..172, «таблетка»
 * x 210..870, кнопка справа x 908..1048, все три высотой DIAM (140) на одной линии.
 * Круг справа рисует ChatActivityEnterView (см. {@link #sendCircleRadius}), значок на нём родного размера.
 * Настройки плагина зафиксированы на его значениях по умолчанию, включается одним переключателем.
 * Панель пересылки (выбор чата) получает только подложку, без перекладки кнопок.
 */
public final class InputPlate {

    // значения по умолчанию из плагина
    private static final boolean FULL_WIDTH = true;
    private static final boolean TOP_LIKE_BUTTONS = true;
    private static final float TOP_RADIUS_DP = 18f;
    private static final boolean TRANSLUCENT = true;
    private static final float OPACITY = 78f;
    private static final boolean BLUR = true;
    private static final boolean CUSTOM_LAYOUT = true;
    private static final boolean SENDER_AVATAR = true;
    private static final boolean HIDE_BOT_BUTTON = true;
    private static final float BUTTON_DARKEN = 55f;
    private static final float LIGHTEN = 10f;

    private static final float DIAM = 140f;
    private static final float DONE_DIAM = DIAM;
    private static final float FWD_PLATE_UP = 20f;
    private static final float AV_CX = 270f;
    private static final float AV_DIAM = 96f;
    private static final float AV_SHIFT = 84f;

    /** Насколько панель выше родной (px на 1080): подложка начинается выше, кнопкам хватает места. */
    private static final float EXTRA_TOP = 48f;
    private static final float LIST_GAP_TRIM = 15f;
    /** Радиус верхних углов подложки: центр дуги в центре кнопки (102 px от края), зазор до кнопок везде 32 px. */
    private static final float PLATE_R = 102f;
    /** Сдвиг центра строки кнопок относительно родного центра скрепки (px на 1080, вверх). */
    private static final float CENTER_DY = -9f;
    /** Центр круглой кнопки справа: симметрично скрепке (32 px от края). */
    private static final float RIGHT_CX = 978f;
    /** Иконки скрепки и эмодзи: цвет кнопки отправки, чуть темнее. */
    private static final float ICON_DARKEN = 0.16f;
    /** Значок на круглой кнопке справа: тёмный оттенок её цвета. */
    private static final float ON_ACCENT_DARKEN = 0.72f;
    /** Центр круга скрепки по x (на 1080). */
    private static final float ATT_CX = 101.5f;
    /** Кнопки записи на тёмной теме: бежевый оттенок акцента (к белому лишь наполовину, иначе кнопки белые). */
    private static final float BUTTON_LIGHTEN = 0.5f;

    private static final WeakHashMap<View, State> STATES = new WeakHashMap<>();
    private static final HashMap<String, Field> FIELDS = new HashMap<>();
    private static final Field NO_FIELD;

    static {
        Field f = null;
        try {
            f = InputPlate.class.getDeclaredField("DIAM");
        } catch (Throwable ignore) {
        }
        NO_FIELD = f;
    }

    private static boolean blurFailed = false;

    /** Бесцветный провайдер: стекло даёт только размытие, заливку с прозрачностью рисуем сами. */
    private static final BlurredBackgroundColorProvider PLATE_GLASS_COLORS = new BlurredBackgroundColorProvider() {
        @Override public int getShadowColor() { return 0; }
        @Override public int getBackgroundColor() { return 0; }
        @Override public int getStrokeColorTop() { return 0; }
        @Override public int getStrokeColorBottom() { return 0; }
    };

    /** Цвет подложки с прозрачностью OPACITY (цвет темы берём заново, чтобы смена темы подхватывалась). */
    private static int plateArgbNow() {
        int color = plateColor();
        if (!TRANSLUCENT) {
            return color;
        }
        int a = (int) (clamp(OPACITY, 10f, 100f) * 2.55f);
        return (a << 24) | (color & 0xFFFFFF);
    }

    private static final class State {
        // найденные виды панели
        boolean bound;
        ImageView att, bell, bot;
        View emo;
        EditText edit;
        FrameLayout cont, tfc, sc, avc;
        LinearLayout al;
        View sel;
        int selTry;

        boolean applied;
        boolean hasDark;
        int dark;
        int pillCw = -1;

        // подложка с блюром (рисуется в dispatchDraw)
        boolean plateInDraw;
        GradientDrawable plateDrawable;
        int plateTopInset, plateExtra, plateArgb;
        int dynTop = -1;
        GradientDrawable plateBase;
        PlateDrawable plateView;
        float[] plateRadii;
        BlurredBackgroundDrawable plateGlass; // blur3-стекло под подложкой

        // «таблетка» текста
        int padBase = Integer.MIN_VALUE, padWant = Integer.MIN_VALUE;
        int clipW = -1, clipH = -1;

        // режим «скрепки нет» (редактирование сообщения с медиа)
        boolean noattActive;
        GradientDrawable noattCircle;
        Drawable emoOrig;

        // раскладка кнопок применена: справа рисуется наш круг
        boolean layoutOk;
        boolean colorsNotified;
        boolean barWatcher;
        float cy;
        boolean pillValid;
        int pillW, pillH, pillTop, pillBottom, pillColor;
        int bigPillAlpha = 255;
        int sendSize = -1;
        int doneSize = -1;
        boolean scaleReset;
        int tintColor;
        PorterDuffColorFilter attFilter, emoFilter;

        ViewTreeObserver.OnPreDrawListener keeper;

        // колокольчик канала вынесен над подложку (живёт в контейнере поверх чата)
        ViewGroup bellHost, bellParent;
        int bellIndex;
        ViewGroup.LayoutParams bellLp;
        GradientDrawable bellCircle;
        int bellCircleColor, bellTint;
        PorterDuffColorFilter bellFilter;
        boolean trashMoved, timelineStyled;

        // колокольчик по долгому нажатию на скрепку: появляется над скрепкой, палец можно отпустить на нём
        boolean bellGesture, bellMode, bellHot;
        float bellShow;
        ValueAnimator bellAnim;
    }

    private InputPlate() {
    }

    public static boolean enabled() {
        return BuiltInFeatures.inputPlate();
    }

    /** Подложка разложила кнопки в этой панели (не панель пересылки). */
    public static boolean styled(ChatActivityEnterView view) {
        if (!enabled() || view == null) {
            return false;
        }
        State st = STATES.get(view);
        return st != null && st.layoutOk;
    }

    /** На сколько px поднять клип контейнера полей: кнопки и «таблетка» выше родной строки ввода. */
    public static int clipExtraTop(ChatActivityEnterView view) {
        if (!styled(view) || view.getWidth() <= 0) {
            return 0;
        }
        return Math.round(48f * view.getWidth() / 1080f);
    }

    /**
     * На сколько px поднять нижнюю границу списка сообщений: подложка выше родной панели,
     * и без этого последние сообщения оказываются под ней.
     */
    public static int listBottomExtra(ChatActivityEnterView view) {
        if (!styled(view) || view.getWidth() <= 0) {
            return 0;
        }
        // зазор до последнего сообщения как между сообщениями: на 15 (из 1080) меньше высоты подложки
        return Math.round((EXTRA_TOP - LIST_GAP_TRIM) * view.getWidth() / 1080f);
    }

    private static Activity activityOf(View view) {
        Context c = view.getContext();
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) {
                return (Activity) c;
            }
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /** Системная панель навигации скрыта, пока в чате работает подложка (показывается жестом от края). */
    private static void setSystemBarHidden(ChatActivityEnterView view, boolean hidden) {
        try {
            Activity activity = activityOf(view);
            if (activity == null || activity.getWindow() == null) {
                return;
            }
            androidx.core.view.WindowInsetsControllerCompat controller =
                    androidx.core.view.WindowCompat.getInsetsController(activity.getWindow(), activity.getWindow().getDecorView());
            if (controller == null) {
                return;
            }
            if (hidden) {
                controller.setSystemBarsBehavior(
                        androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(androidx.core.view.WindowInsetsCompat.Type.navigationBars());
            } else {
                controller.show(androidx.core.view.WindowInsetsCompat.Type.navigationBars());
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /** Один раз за панель: прячет системную панель при показе и возвращает при уходе из чата. */
    private static void watchSystemBar(ChatActivityEnterView view, State st) {
        if (st.barWatcher || isForwardBar(view, st)) {
            return;
        }
        st.barWatcher = true;
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                if (styled(view)) {
                    setSystemBarHidden(view, true);
                }
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                setSystemBarHidden(view, false);
            }
        });
        // после диалогов и шторки окно получает фокус заново, а панель могла вернуться
        view.getViewTreeObserver().addOnWindowFocusChangeListener(hasFocus -> {
            if (hasFocus && styled(view)) {
                setSystemBarHidden(view, true);
            }
        });
        setSystemBarHidden(view, true);
    }

    /** Радиус круга кнопки голосовых/отправки в px или -1, если подложка не активна. */
    public static float sendCircleRadius(ChatActivityEnterView view) {
        if (!styled(view) || view.getWidth() <= 0) {
            return -1f;
        }
        return DIAM * (view.getWidth() / 1080f) / 2f;
    }

    /** Цвет значка на круге справа: читаемый на цвете кнопки (тёмный оттенок на светлой кнопке, светлый на тёмной). */
    public static int onAccentColor(int accent) {
        return contrastOn(accent | 0xFF000000);
    }

    /** Читаемый цвет значка на заливке: тёмный оттенок самой заливки на светлой, почти белый на тёмной. */
    private static int contrastOn(int fill) {
        fill |= 0xFF000000;
        if (AndroidUtilities.computePerceivedBrightness(fill) >= 0.5f) {
            return blend(fill, 0, ON_ACCENT_DARKEN);
        }
        return blend(fill, 255, 0.9f);
    }

    private static int accentColor() {
        try {
            return Theme.getColor(Theme.key_chat_messagePanelSend) | 0xFF000000;
        } catch (Throwable e) {
            return 0xFFEBBD88;
        }
    }

    /** Панель ввода тёмная в текущей теме. */
    private static boolean darkPanel() {
        int c;
        try {
            c = Theme.getColor(Theme.key_chat_messagePanelBackground);
        } catch (Throwable e) {
            c = 0xFF1C1C1E;
        }
        return AndroidUtilities.computePerceivedBrightness(c | 0xFF000000) < 0.5f;
    }

    /**
     * Центр круглой кнопки справа в экранных координатах (out[0], out[1]); false, если подложка в панели не работает.
     * Заблокированная запись рисует на этом месте обычную кнопку отправки.
     */
    public static boolean sendCircleCenterOnScreen(ChatActivityEnterView view, float[] out) {
        if (!styled(view) || view.getWidth() <= 0) {
            return false;
        }
        State st = STATES.get(view);
        if (st == null) {
            return false;
        }
        final float s = view.getWidth() / 1080f;
        final int[] a = new int[2];
        view.getLocationOnScreen(a);
        out[0] = a[0] + RIGHT_CX * s;
        out[1] = a[1] + st.cy;
        return true;
    }

    /**
     * Цвет круглой подложки кнопок (как под скрепкой). Целиком от темы: в тёмной теме затемнённый цвет панели,
     * в светлой цвет панели с лёгким оттенком акцента.
     */
    public static int circleColor() {
        if (darkPanel()) {
            return blend(plateColor(), 0, clamp(BUTTON_DARKEN, 0f, 95f) / 100f);
        }
        return blend(plateColor(), accentColor(), 0.14f);
    }

    /** Цвет значков на кругах-подложках (как у скрепки и эмодзи). */
    public static int circleIconColor() {
        return iconTint();
    }

    /** Цвет значков на кнопках записи (смена камеры, вспышка, пауза, «один раз», выбранный зум): читаемый на цвете кнопки. */
    public static int circleOnLightColor() {
        return contrastOn(circleLightIconColor());
    }

    /**
     * Цвет самих кнопок записи (смена камеры, вспышка, пауза, замок, выбранный зум) и подписей на подложках.
     * От акцента темы: в тёмной теме светлый оттенок акцента, в светлой сам акцент.
     */
    public static int circleLightIconColor() {
        final int accent = accentColor();
        return darkPanel() ? blend(accent, 255, BUTTON_LIGHTEN) : accent;
    }

    /**
     * Верх подложки в экранных координатах или -1, если подложка в этой панели не работает.
     * Кнопки вспышки и смены камеры при записи кружка встают над этой границей.
     */
    public static int plateTopOnScreen(ChatActivityEnterView view) {
        if (!styled(view) || view.getWidth() <= 0) {
            return -1;
        }
        State st = STATES.get(view);
        if (st == null) {
            return -1;
        }
        int[] a = new int[2];
        view.getLocationOnScreen(a);
        return a[1] + st.plateTopInset;
    }

    /** Цвет иконок скрепки и эмодзи: акцент темы, на светлой подложке темнее, на тёмной светлее. */
    private static int iconTint() {
        final int accent = accentColor();
        return darkPanel() ? blend(accent, 0, ICON_DARKEN) : blend(accent, 0, 0.25f);
    }

    /** Вызывается из ChatActivityEnterView.updateColors: родные цвета иконок перекрашиваем обратно. */
    public static void onColorsUpdated(ChatActivityEnterView view) {
        if (!styled(view)) {
            return;
        }
        State st = STATES.get(view);
        if (st != null) {
            st.attFilter = null;
            st.emoFilter = null;
            try {
                tintIcons(st, true);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
    }

    private static void tintIcons(State st, boolean force) {
        int tint = iconTint();
        if (tint != st.tintColor) {
            st.tintColor = tint;
            st.attFilter = null;
            st.emoFilter = null;
            force = true;
        }
        if (st.attFilter == null) {
            st.attFilter = new PorterDuffColorFilter(tint, PorterDuff.Mode.MULTIPLY);
        }
        if (st.emoFilter == null) {
            st.emoFilter = new PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN);
        }
        ImageView att = st.att;
        if (att != null && (force || att.getColorFilter() != st.attFilter)) {
            att.setColorFilter(st.attFilter);
        }
        View emo = st.emo;
        if (emo instanceof ImageView) {
            if (force || ((ImageView) emo).getColorFilter() != st.emoFilter) {
                ((ImageView) emo).setColorFilter(st.emoFilter);
            }
        } else if (emo instanceof app.exteraless.components.ChatActivityEnterViewStaticIconView && force) {
            ((app.exteraless.components.ChatActivityEnterViewStaticIconView) emo).setColorFilter(st.emoFilter);
        }
    }

    /** Снимает клиппинг у всех родителей child вплоть до view: увеличенные кнопки не обрезаются. */
    private static void unclip(View child, ViewGroup view) {
        ViewParent p = child == null ? null : child.getParent();
        int guard = 0;
        while (p instanceof ViewGroup && guard++ < 8) {
            ViewGroup g = (ViewGroup) p;
            if (g.getClipChildren()) {
                g.setClipChildren(false);
            }
            if (g.getClipToPadding()) {
                g.setClipToPadding(false);
            }
            if (g == view) {
                break;
            }
            p = g.getParent();
        }
    }

    /** Положение левого верхнего угла child в координатах view (без учёта translation). */
    private static Rect posInView(ViewGroup view, View child) {
        Rect r = new Rect(0, 0, child.getWidth(), child.getHeight());
        view.offsetDescendantRectToMyCoords(child, r);
        return r;
    }

    /** Родную заливку панели не рисуем, пока работает подложка: иначе она перекроет подложку. */
    public static boolean skipNativeBackground(ChatActivityEnterView view) {
        if (!enabled()) {
            return false;
        }
        State st = STATES.get(view);
        return st != null && st.applied;
    }

    /** Вызывается из ChatActivityEnterView в тех же местах, что хуки плагина. */
    public static void onHook(ChatActivityEnterView view) {
        if (!enabled() || view == null) {
            return;
        }
        try {
            AndroidUtilities.runOnUIThread(() -> apply(view));
            view.post(() -> apply(view));
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    // ------------------------------------------------------------------ утилиты

    private static Object field(Object obj, String name) {
        if (obj == null) {
            return null;
        }
        Class<?> c = obj.getClass();
        while (c != null && c != Object.class) {
            String key = c.getName() + "#" + name;
            Field f = FIELDS.get(key);
            if (f == null) {
                try {
                    f = c.getDeclaredField(name);
                    f.setAccessible(true);
                } catch (NoSuchFieldException e) {
                    f = NO_FIELD;
                } catch (Throwable t) {
                    return null;
                }
                FIELDS.put(key, f);
            }
            if (f != NO_FIELD) {
                try {
                    return f.get(obj);
                } catch (Throwable t) {
                    return null;
                }
            }
            c = c.getSuperclass();
        }
        return null;
    }

    private static boolean boolField(Object obj, String name) {
        Object o = field(obj, name);
        return o instanceof Boolean && (Boolean) o;
    }

    private static int blend(int color, int target, float k) {
        int r = (color >> 16) & 255;
        int g = (color >> 8) & 255;
        int b = color & 255;
        r = (int) (r + (target - r) * k);
        g = (int) (g + (target - g) * k);
        b = (int) (b + (target - b) * k);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(v, hi));
    }

    /** Цвет общей подложки (тот же, что у панели ввода), от темы. */
    public static int surfaceColor() {
        return plateColor();
    }

    private static int plateColor() {
        int c;
        try {
            c = Theme.getColor(Theme.key_chat_messagePanelBackground);
        } catch (Throwable e) {
            c = 0xFF1C1C1E;
        }
        float k = clamp(LIGHTEN, 0f, 60f) / 100f;
        return blend(c, 255, k);
    }

    private static int bottomExtra(View view) {
        int extra = 0;
        try {
            WindowInsets insets = view.getRootWindowInsets();
            if (insets != null) {
                extra = insets.getStableInsetBottom();
            }
        } catch (Throwable ignore) {
        }
        if (extra <= 0) {
            try {
                extra = AndroidUtilities.navigationBarHeight;
            } catch (Throwable ignore) {
                extra = 0;
            }
        }
        if (extra <= 0) {
            extra = AndroidUtilities.dp(26);
        }
        return Math.min(Math.max(extra, AndroidUtilities.dp(40)), AndroidUtilities.dp(64));
    }

    private static State state(ChatActivityEnterView view) {
        State st = STATES.get(view);
        if (st == null) {
            st = new State();
            STATES.put(view, st);
        }
        if (!st.bound) {
            st.att = (ImageView) asType(field(view, "attachButton"), ImageView.class);
            st.emo = (View) asType(field(view, "emojiButton"), View.class);
            st.edit = view.messageEditText;
            st.cont = view.messageEditTextContainer;
            st.tfc = view.textFieldContainer;
            st.sc = view.sendButtonContainer;
            st.avc = (FrameLayout) asType(field(view, "audioVideoButtonContainer"), FrameLayout.class);
            st.al = (LinearLayout) asType(field(view, "attachLayout"), LinearLayout.class);
            st.bell = (ImageView) asType(field(view, "notifyButton"), ImageView.class);
            st.bot = (ImageView) asType(field(view, "botButton"), ImageView.class);
            if (st.att != null || st.emo != null) {
                st.bound = true;
            }
        }
        return st;
    }

    private static Object asType(Object o, Class<?> cls) {
        return cls.isInstance(o) ? o : null;
    }

    /** Центр child в координатах view с учётом трансформаций родителей. */
    private static float[] centerInView(ViewGroup view, View child) {
        Rect r = new Rect(0, 0, child.getWidth(), child.getHeight());
        view.offsetDescendantRectToMyCoords(child, r);
        return new float[]{(r.left + r.right) / 2f, (r.top + r.bottom) / 2f};
    }

    /** Центр child в координатах view через экранные координаты. */
    private static float[] centerScreen(View view, View child) {
        int[] a = new int[2];
        int[] b = new int[2];
        child.getLocationOnScreen(a);
        view.getLocationOnScreen(b);
        float w = child.getWidth() * child.getScaleX();
        float h = child.getHeight() * child.getScaleY();
        return new float[]{a[0] - b[0] + w / 2f, a[1] - b[1] + h / 2f};
    }

    private static boolean isForwardBar(ChatActivityEnterView view, State st) {
        try {
            if (field(view, "parentFragment") != null) {
                return false;
            }
            ImageView att = st.att;
            return att == null || att.getVisibility() == View.GONE || att.getWidth() <= 0;
        } catch (Throwable e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ подложка

    public static void apply(ChatActivityEnterView view) {
        if (!enabled() || view == null) {
            return;
        }
        try {
            applyInternal(view);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    private static void applyInternal(ChatActivityEnterView view) {
        State st = state(view);
        float s0 = Math.max(view.getWidth(), 1) / 1080f;
        float top = TOP_LIKE_BUTTONS ? 102f * s0 : AndroidUtilities.dp(TOP_RADIUS_DP);
        float bottom = 0f;

        if (FULL_WIDTH) {
            ViewGroup.LayoutParams lp = view.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mp = (ViewGroup.MarginLayoutParams) lp;
                if (mp.leftMargin != 0 || mp.rightMargin != 0) {
                    mp.leftMargin = 0;
                    mp.rightMargin = 0;
                    view.setLayoutParams(mp);
                }
            }
        }

        int color = plateColor();
        int plateArgb = color;
        if (TRANSLUCENT) {
            int a = (int) (clamp(OPACITY, 10f, 100f) * 2.55f);
            plateArgb = (a << 24) | (color & 0xFFFFFF);
        }

        GradientDrawable d = new GradientDrawable();
        d.setColor(plateArgb);
        float[] radii = new float[]{top, top, top, top, bottom, bottom, bottom, bottom};
        d.setCornerRadii(radii);

        int extra = bottomExtra(view);
        int topInset = (int) (4 * s0);
        if (isForwardBar(view, st)) {
            topInset -= (int) (FWD_PLATE_UP * s0);
        } else if (st.dynTop >= 0) {
            topInset = st.dynTop;
        }
        st.plateBase = d;
        st.plateExtra = extra;
        if (TRANSLUCENT) {
            view.setBackground(null);
            st.plateInDraw = true;
            st.plateView = null;
            st.plateDrawable = d;
            st.plateTopInset = topInset;
            st.plateExtra = extra;
            st.plateRadii = radii;
            st.plateArgb = plateArgb;
            view.setWillNotDraw(false);
        } else {
            st.plateInDraw = false;
            st.plateView = new PlateDrawable(d, topInset, extra);
            view.setBackground(st.plateView);
        }
        view.setPadding(0, 0, 0, 0);
        view.setClipChildren(false);
        view.setClipToOutline(false);
        st.applied = true;

        if (CUSTOM_LAYOUT) {
            try {
                applyLayout(view, st, color);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
    }

    /** Подложка с блюром рисуется перед детьми; вызывается из начала dispatchDraw. */
    public static void drawPlate(ChatActivityEnterView view, Canvas canvas) {
        if (!enabled() || canvas == null) {
            return;
        }
        State st = STATES.get(view);
        if (st == null || !st.plateInDraw || st.plateDrawable == null) {
            return;
        }
        int w = view.getWidth();
        int h = view.getHeight();
        if (w <= 0) {
            return;
        }
        int l = 0, t = st.plateTopInset, r = w, b = h + st.plateExtra;
        final int argb = plateArgbNow();
        st.plateArgb = argb;
        st.plateDrawable.setColor(argb);
        if (BLUR && !blurFailed && BuiltInFeatures.inputPlateBlur()) {
            try {
                // blur3-«стекло», как у родной панели: размытие фона, обрезанное контуром подложки
                Object f = field(view, "newVoiceGlassFactory");
                if (f instanceof BlurredBackgroundDrawableViewFactory) {
                    if (st.plateGlass == null) {
                        st.plateGlass = ((BlurredBackgroundDrawableViewFactory) f).create(view, PLATE_GLASS_COLORS);
                        st.plateGlass.setRadius(0);
                        st.plateGlass.setShadowAlpha(0f);
                    }
                    Path path = new Path();
                    path.addRoundRect(new RectF(l, t, r, b), st.plateRadii, Path.Direction.CW);
                    canvas.save();
                    canvas.clipPath(path);
                    st.plateGlass.setBounds(l, t, r, b);
                    st.plateGlass.draw(canvas);
                    Paint tint = new Paint();
                    tint.setColor(argb);
                    canvas.drawPaint(tint);
                    canvas.restore();
                    return;
                }
            } catch (Throwable e) {
                blurFailed = true;
                FileLog.e(e);
            }
        }
        // без блюра: просто полупрозрачная заливка
        st.plateDrawable.setBounds(l, t, r, b);
        st.plateDrawable.draw(canvas);
    }

    // ------------------------------------------------------------------ раскладка

    private static void applyLayout(ChatActivityEnterView view, State st, int plateColor) {
        FrameLayout cont = st.cont;
        View emo = st.emo;
        if (cont == null || emo == null) {
            return;
        }
        float s = view.getWidth() / 1080f;
        float k = clamp(BUTTON_DARKEN, 0f, 95f) / 100f;
        int dark = blend(plateColor, 0, k);

        // панель выбора чата для пересылки: только подложка, кнопки не трогаем
        if (isForwardBar(view, st)) {
            return;
        }

        st.dark = dark;
        st.hasDark = true;
        ImageView att = st.att;
        if (att == null || emo.getWidth() <= 0 || cont.getWidth() <= 0) {
            return;
        }
        if (att.getWidth() <= 0 && !noAttach(view, st)) {
            return;
        }

        if (st.tfc != null) {
            st.tfc.setClipChildren(false);
            // отступ сверху (подложка выше родной) иначе обрезает всё, что рисуется выше него
            st.tfc.setClipToPadding(false);
        }
        cont.setClipChildren(false);
        cont.setClipToPadding(false);
        unclip(cont, view);
        unclip(st.edit, view);

        // круг под скрепкой
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(dark);
        att.setBackground(circle);

        // «таблетка» строится в place(): ей нужен центр строки кнопок
        st.pillValid = false;
        cont.setPadding(0, 0, 0, 0);

        // панель чуть выше родной: кнопки диаметром DIAM помещаются целиком
        if (st.tfc != null) {
            int want = AndroidUtilities.dp(1) + Math.round(EXTRA_TOP * s);
            if (st.tfc.getPaddingTop() != want) {
                st.tfc.setPadding(st.tfc.getPaddingLeft(), want, st.tfc.getPaddingRight(), st.tfc.getPaddingBottom());
            }
        }
        unclip(att, view);
        unclip(emo, view);
        if (st.sc != null) {
            st.sc.setClipChildren(false);
            st.sc.setClipToPadding(false);
            unclip(st.sc, view);
        }
        if (st.avc != null) {
            st.avc.setClipChildren(false);
            st.avc.setClipToPadding(false);
        }
        boolean firstLayout = !st.layoutOk;
        st.layoutOk = true;
        tintIcons(st, true);
        if (firstLayout) {
            watchSystemBar(view, st);
            try {
                if (view.getParentFragment() != null) {
                    view.getParentFragment().refreshInputPlateInset();
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
        if (!st.colorsNotified) {
            st.colorsNotified = true;
            // значок и прозрачность кнопки справа зависят от styled()
            view.onInputPlateApplied();
        }

        // убираем возможные наложения поверх кнопок
        View[] clear = new View[]{att, emo, st.edit, st.sc, st.avc,
                (View) asType(field(view, "audioVideoSendButton"), View.class),
                (View) asType(field(view, "sendButton"), View.class)};
        for (View c : clear) {
            if (c == null) {
                continue;
            }
            try {
                c.setForeground(null);
            } catch (Throwable ignore) {
            }
        }
        if (st.sc != null) {
            st.sc.setBackground(null);
        }
        if (st.avc != null) {
            st.avc.setBackground(null);
        }

        place(view);

        // держим раскладку каждый кадр: анимации Telegram сбрасывают сдвиги
        try {
            ViewTreeObserver obs = view.getViewTreeObserver();
            if (st.keeper == null) {
                st.keeper = () -> {
                    try {
                        place(view);
                    } catch (Throwable ignore) {
                    }
                    return true;
                };
            }
            obs.removeOnPreDrawListener(st.keeper);
            obs.addOnPreDrawListener(st.keeper);
        } catch (Throwable e) {
            FileLog.e(e);
        }
        cont.invalidate();
    }

    /** Чат, где скрепки нет (редактирование сообщения с файлом или медиа): эмодзи встаёт на её место. */
    private static boolean noAttach(ChatActivityEnterView view, State st) {
        try {
            ImageView att = st.att;
            if (att == null || field(view, "parentFragment") == null) {
                return false;
            }
            if (view.editingMessageObject == null) {
                return false;
            }
            if (boolField(view, "recordingAudioVideo")) {
                return false;
            }
            LinearLayout al = st.al;
            if (att.getVisibility() == View.GONE) {
                return true;
            }
            return al != null && (View) al != view && al.getVisibility() == View.GONE;
        } catch (Throwable e) {
            return false;
        }
    }

    /**
     * «Таблетка»: x 210..870, высота DIAM по центру строки кнопок. Когда текст в несколько строк,
     * верх растёт вместе с полем, низ остаётся на месте.
     */
    private static void ensurePill(ChatActivityEnterView view, State st, float s) {
        FrameLayout cont = st.cont;
        if (cont == null) {
            return;
        }
        int cw = cont.getWidth();
        int ch = cont.getHeight();
        if (cw <= 0 || ch <= 0) {
            return;
        }
        float D = DIAM * s;
        int contTop;
        try {
            contTop = posInView(view, cont).top;
        } catch (Throwable e) {
            contTop = cont.getTop();
        }
        int bottomY = Math.round(st.cy + D / 2f);
        int topY = Math.round(Math.min(st.cy - D / 2f,
                contTop + CENTER_DY * s - (D - AndroidUtilities.dp(44)) / 2f));
        int insetTop = topY - contTop;
        int insetBottom = ch - (bottomY - contTop);
        int left = (int) (210 * s);
        int right = Math.max(0, (int) (cw - 870 * s));
        if (st.pillValid && st.pillW == cw && st.pillH == ch && st.pillTop == insetTop
                && st.pillBottom == insetBottom && st.pillColor == st.dark) {
            return;
        }
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(st.dark);
        pill.setCornerRadius(D / 2f);
        cont.setBackground(new InsetDrawable(pill, left, insetTop, right, insetBottom));
        cont.setPadding(0, 0, 0, 0);
        st.pillValid = true;
        st.pillW = cw;
        st.pillH = ch;
        st.pillTop = insetTop;
        st.pillBottom = insetBottom;
        st.pillColor = st.dark;
        st.pillCw = cw;
    }

    /**
     * Идёт запись (удержание или блокировка): общая «таблетка» гаснет, вместо неё таймер, подсказка и «Отмена» рисуют свои маленькие.
     * Прогресс берём у панели ввода (0 — обычная панель, 1 — идёт запись).
     */
    private static void fadeBigPill(ChatActivityEnterView view, State st) {
        FrameLayout cont = st.cont;
        if (cont == null) {
            return;
        }
        Drawable bg = cont.getBackground();
        if (bg == null) {
            return;
        }
        float p;
        try {
            p = view.getPlateRecordActive();
        } catch (Throwable e) {
            p = 0f;
        }
        int a = Math.round(255f * (1f - Math.max(0f, Math.min(1f, p))));
        bg.setAlpha(a);
        if (a != st.bigPillAlpha) {
            st.bigPillAlpha = a;
            cont.invalidate();
        }
    }

    /** Вертикальный центр child в координатах view: только layout-позиции, без матриц и translation. */
    private static float nativeCenterY(ViewGroup view, View child) {
        int y = child.getTop() + child.getHeight() / 2 - child.getScrollY();
        View cur = child;
        ViewParent p = child.getParent();
        while (p instanceof ViewGroup && cur != view) {
            ViewGroup g = (ViewGroup) p;
            y += g.getTop() - g.getScrollY();
            cur = g;
            p = g.getParent();
        }
        return y;
    }

    /** Подложка с изменяемым верхним отступом: смена отступа не вызывает перерасчёт раскладки. */
    private static final class PlateDrawable extends Drawable {
        final GradientDrawable base;
        int top;
        final int bottom;

        PlateDrawable(GradientDrawable base, int top, int bottom) {
            this.base = base;
            this.top = top;
            this.bottom = bottom;
        }

        void setTopInset(int t) {
            if (top != t) {
                top = t;
                invalidateSelf();
            }
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            // подложка плотная и всегда в цвет текущей темы: цвет берём заново при каждой отрисовке,
            // а внешняя альфа (анимации записи, затухание родителя) её не просвечивает
            base.setColor(0xFF000000 | plateColor());
            base.setAlpha(255);
            base.setBounds(b.left, b.top + top, b.right, b.bottom + bottom);
            base.draw(canvas);
        }

        @Override
        public void setAlpha(int alpha) {
            // намеренно игнорируем: подложка не бывает прозрачной
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
            base.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Верх подложки считается от реальной геометрии, а не от высоты вью: в одну строку ровно на PLATE_R над
     * центром кнопок (дуга углов концентрична кнопкам, зазор везде 32 px), выросшее поле поднимает верх на тот
     * же зазор над «таблеткой», панель ответа или правки (topView) поднимает его над своей верхней кромкой.
     */
    private static void updatePlateTop(ChatActivityEnterView view, State st, float s, float cy) {
        if (st.plateBase == null || isForwardBar(view, st)) {
            return;
        }
        float D = DIAM * s;
        float top = cy - PLATE_R * s;
        FrameLayout cont = st.cont;
        if (cont != null && cont.getHeight() > 0) {
            int contTop;
            try {
                contTop = posInView(view, cont).top;
            } catch (Throwable e) {
                contTop = cont.getTop();
            }
            float pillTop = Math.min(cy - D / 2f,
                    contTop + CENTER_DY * s - (D - AndroidUtilities.dp(44)) / 2f);
            top = Math.min(top, pillTop - (PLATE_R * s - D / 2f));
        }
        View tv = (View) asType(field(view, "topView"), View.class);
        if (tv != null && tv.getVisibility() == View.VISIBLE && tv.getHeight() > 0) {
            top = Math.min(top, tv.getTop() + tv.getTranslationY() - 12f * s);
        }
        int want = Math.max(0, Math.round(top));
        if (want == st.plateTopInset && want == st.dynTop) {
            return;
        }
        st.dynTop = want;
        st.plateTopInset = want;
        if (st.plateInDraw) {
            view.invalidate();
        } else if (st.plateView != null) {
            st.plateView.setTopInset(want);
        }
    }

    /** Центр строки кнопок по вертикали (в координатах view) по родному центру ref, без выхода за низ. */
    private static float rowCenter(ChatActivityEnterView view, View ref, float s) {
        float D = DIAM * s;
        float cy;
        try {
            cy = nativeCenterY(view, ref) + CENTER_DY * s;
        } catch (Throwable e) {
            cy = view.getHeight() - AndroidUtilities.dp(22) + CENTER_DY * s;
        }
        float max = view.getHeight() - D / 2f - 1f;
        float min = D / 2f + 1f;
        if (max > min) {
            cy = clamp(cy, min, max);
        }
        return cy;
    }

    /**
     * Кнопка справа (голосовые/отправка): контейнер не масштабируем, значок остаётся родного
     * размера. Круг диаметром DIAM рисует сам ChatActivityEnterView (см. sendCircleRadius),
     * центр родного круга (w - 22dp, h - 22dp) ставим в (RIGHT_CX, cy).
     */
    private static void placeRight(ChatActivityEnterView view, State st, float s, float cy) {
        FrameLayout sc = st.sc;
        if (sc == null || sc.getWidth() <= 0) {
            return;
        }
        float D = DIAM * s;
        Rect r;
        try {
            r = posInView(view, sc);
        } catch (Throwable e) {
            return;
        }
        float ncx = r.left + sc.getWidth() - AndroidUtilities.dp(22);
        float ncy = r.top + sc.getHeight() - AndroidUtilities.dp(22);
        float tx = RIGHT_CX * s - ncx;
        float ty = cy - ncy;
        if (Math.abs(sc.getTranslationX() - tx) > 0.1f) {
            sc.setTranslationX(tx);
        }
        if (Math.abs(sc.getTranslationY() - ty) > 0.1f) {
            sc.setTranslationY(ty);
        }
        // старая раскладка масштабировала контейнер целиком вместе со значком
        if (!st.scaleReset) {
            st.scaleReset = true;
            sc.setScaleX(1f);
            sc.setScaleY(1f);
        }
        // круг кнопки отправки того же размера и с тем же центром
        Object sb = field(view, "sendButton");
        if (sb instanceof ChatActivityEnterView.SendButton) {
            int size = Math.round(D);
            if (st.sendSize != size) {
                float pad = AndroidUtilities.dp(18) - size / 2f;
                ChatActivityEnterView.SendButton b = (ChatActivityEnterView.SendButton) sb;
                b.setCircleSize(size);
                b.setCirclePadding(pad, pad);
                b.invalidate();
                st.sendSize = size;
            }
            // подложка кнопки отправки: круг того же диаметра и цвета, что у кнопки голосовых справа
            // (без setPlate круг рисовался родным размером 38dp и был меньше скрепки)
            int accent;
            try {
                accent = Theme.getColor(Theme.key_chat_messagePanelSend);
            } catch (Throwable e) {
                accent = 0xFFEBBD88;
            }
            ((ChatActivityEnterView.SendButton) sb).setPlate(Math.round(D), onAccentColor(accent));
        }
        if (st.avc != null) {
            st.avc.invalidate();
        }
    }

    /** Только геометрия (сдвиги и масштаб). Дёшево, вызывается каждый кадр. */
    public static void place(ChatActivityEnterView view) {
        if (!enabled()) {
            State off = STATES.get(view);
            if (off != null) {
                unfloatBell(off);
            }
            return;
        }
        State st = STATES.get(view);
        if (st == null || !st.bound || !st.hasDark) {
            return;
        }
        ImageView att = st.att;
        View emo = st.emo;
        EditText edit = st.edit;
        FrameLayout sc = st.sc, avc = st.avc;
        if (att == null || emo == null || view.getWidth() <= 0) {
            return;
        }
        float s = view.getWidth() / 1080f;
        float D = DIAM * s;

        if (noAttach(view, st)) {
            hideBell(st);
            placeNoAttach(view, st, s);
            return;
        }
        if (st.noattActive) {
            leaveNoAttach(view, st);
        }

        boolean busy = view.editingMessageObject != null || boolField(view, "recordingAudioVideo");

        // Telegram при наборе текста прячет, сдвигает и гасит контейнер скрепки: возвращаем
        if (!busy) {
            LinearLayout al = st.al;
            if (al != null && (View) al != view) {
                al.setClipChildren(false);
                al.setClipToPadding(false);
                if (al.getAlpha() != 1f) al.setAlpha(1f);
                if (al.getScaleX() != 1f) al.setScaleX(1f);
                if (al.getScaleY() != 1f) al.setScaleY(1f);
                if (al.getTranslationX() != 0f) al.setTranslationX(0f);
                if (al.getTranslationY() != 0f) al.setTranslationY(0f);
                if (al.getVisibility() != View.VISIBLE) al.setVisibility(View.VISIBLE);
            }
            if (att.getVisibility() != View.VISIBLE) att.setVisibility(View.VISIBLE);
            if (att.getAlpha() != 1f) att.setAlpha(1f);
        }
        if (att.getWidth() <= 0) {
            return;
        }

        att.setPivotX(att.getWidth() / 2f);
        att.setPivotY(att.getHeight() / 2f);
        float f = D / Math.max(att.getWidth(), att.getHeight());
        att.setScaleX(f);
        att.setScaleY(f);
        // общий центр строки: скрепка, «таблетка», эмодзи, текст и круг справа
        final float cy = rowCenter(view, att, s);
        st.cy = cy;
        updatePlateTop(view, st, s, cy);
        try {
            float[] c = centerInView(view, att);
            att.setTranslationX(101.5f * s - c[0]);
            att.setTranslationY(cy - c[1]);
        } catch (Throwable e) {
            att.setTranslationX(101.5f * s - att.getWidth() / 2f - att.getLeft());
            att.setTranslationY(CENTER_DY * s);
        }
        ensurePill(view, st, s);
        fadeBigPill(view, st);
        tintIcons(st, false);

        // аватарка «от имени»: со скрепки внутрь «таблетки», остальное сдвигаем
        float shift = 0f;
        if (SENDER_AVATAR) {
            try {
                View sel = senderView(view, st);
                if (sel != null && sel.getVisibility() == View.VISIBLE
                        && sel.getWidth() > 0 && sel.getAlpha() > 0.01f) {
                    if (placeAvatar(view, sel, att, s, cy + 1.5f * s)) {
                        shift = AV_SHIFT;
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        if (emo.getWidth() > 0) {
            emo.setTranslationX((291f + shift) * s - emo.getWidth() / 2f - emo.getLeft());
            emo.setTranslationY(att.getTranslationY() + 1.5f * s);
        }

        // просмотр записи: мусорка стоит на круге скрепки, самой скрепки не видно
        try {
            View panel = (View) asType(field(view, "recordedAudioPanel"), View.class);
            View trash = (View) asType(field(view, "recordDeleteImageView"), View.class);
            boolean rec = panel != null && trash != null && panel.getVisibility() == View.VISIBLE
                    && panel.getAlpha() > 0.01f && trash.getVisibility() == View.VISIBLE && trash.getWidth() > 0;
            att.setImageAlpha(rec ? 0 : 255);
            if (rec) {
                trash.setTranslationX(0f);
                trash.setTranslationY(0f);
                snapOnScreen(view, trash, 101.5f * s, cy);
                st.trashMoved = true;
            } else if (st.trashMoved && trash != null) {
                trash.setTranslationX(0f);
                trash.setTranslationY(0f);
                st.trashMoved = false;
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }

        // полоса перемотки кружка: по размеру подложки (x 210..870, высота круга) вместо родной узкой
        try {
            View tl = (View) asType(field(view, "videoTimelineView"), View.class);
            View panel2 = (View) asType(field(view, "recordedAudioPanel"), View.class);
            if (tl instanceof org.telegram.ui.Components.VideoTimelineView && panel2 != null) {
                ViewGroup.LayoutParams lp = tl.getLayoutParams();
                boolean show = tl.getVisibility() == View.VISIBLE && panel2.getVisibility() == View.VISIBLE
                        && lp instanceof ViewGroup.MarginLayoutParams && panel2.getWidth() > 0;
                if (show) {
                    final ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) lp;
                    final int w = Math.round((870f - 210f) * s);
                    final int h = Math.round(DIAM * s);
                    final int[] vl = new int[2];
                    final int[] pl = new int[2];
                    view.getLocationOnScreen(vl);
                    panel2.getLocationOnScreen(pl);
                    final int left = Math.round(vl[0] + 210f * s - pl[0]);
                    ((org.telegram.ui.Components.VideoTimelineView) tl).setStripHeight(h);
                    if (m.width != w || m.height != h || m.leftMargin != left || m.rightMargin != 0) {
                        m.width = w;
                        m.height = h;
                        m.leftMargin = left;
                        m.rightMargin = 0;
                        tl.setLayoutParams(m);
                    }
                    snapOnScreen(view, tl, 540f * s, cy);
                    st.timelineStyled = true;
                } else if (st.timelineStyled) {
                    final ViewGroup.MarginLayoutParams m = lp instanceof ViewGroup.MarginLayoutParams ? (ViewGroup.MarginLayoutParams) lp : null;
                    ((org.telegram.ui.Components.VideoTimelineView) tl).setStripHeight(-1);
                    if (m != null) {
                        m.width = ViewGroup.LayoutParams.MATCH_PARENT;
                        m.height = ViewGroup.LayoutParams.MATCH_PARENT;
                        m.leftMargin = AndroidUtilities.dp(56);
                        m.rightMargin = AndroidUtilities.dp(8);
                        tl.setLayoutParams(m);
                    }
                    tl.setTranslationX(0f);
                    tl.setTranslationY(0f);
                    st.timelineStyled = false;
                }
            }
            // подложки таймера и «Отмены» выше родной строки: клиппинг родителей снимаем
            View slide = (View) asType(field(view, "slideText"), View.class);
            if (slide != null && slide.getParent() instanceof ViewGroup && slide.getVisibility() == View.VISIBLE) {
                unclip(slide, view);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }

        // колокольчик (канал): над подложкой, на своей круглой подложке; если места для него нет, уезжает в правую часть таблетки
        float rightEdge = 848f;
        boolean bellShown = false;
        ImageView bell = st.bell;
        if (bell != null) {
            ensureBellGesture(view, st, att);
            if (st.bellMode && (busy || !bellReady(st) && bell.getVisibility() != View.VISIBLE)) {
                endBellMode(view, st, false);
            }
        }
        if (bell != null && busy) {
            hideBell(st);
        }
        if (bell != null && !busy) {
            try {
                if (floatBell(view, st, bell, s)) {
                    // колокольчик вне панели: поле ввода занимает всё место до правого края
                } else if (bell.getVisibility() == View.VISIBLE && bell.getWidth() > 0) {
                    bell.setScaleX(1f);
                    bell.setScaleY(1f);
                    bell.setTranslationX(0f);
                    bell.setTranslationY(0f);
                    float cyT = cy;
                    snapCenter(view, bell, 789f * s, cyT, 0.5f, false);
                    rightEdge = 745f;
                    bellShown = true;
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        // кнопка команд «</>»
        ImageView bot = st.bot;
        if (HIDE_BOT_BUTTON) {
            try {
                if (bot != null && bot.getVisibility() != View.GONE) {
                    bot.setVisibility(View.GONE);
                }
                hideBotIcons(st, att);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        } else if (bot != null && !busy) {
            try {
                if (bot.getVisibility() == View.VISIBLE && bot.getWidth() > 0 && bot.getAlpha() > 0.01f) {
                    float slot = bellShown ? 689f : 789f;
                    bot.setTranslationX(0f);
                    bot.setTranslationY(0f);
                    float cyT = cy;
                    snapCenter(view, bot, slot * s, cyT, 0.5f, false);
                    rightEdge = Math.min(rightEdge, slot - 44f);
                    ViewParent par = bot.getParent();
                    if (par instanceof ViewGroup && par != view) {
                        ((ViewGroup) par).setClipChildren(false);
                        ((ViewGroup) par).setClipToPadding(false);
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        if (edit != null) {
            edit.setTranslationX((367f + shift) * s - edit.getLeft());
            edit.setTranslationY(att.getTranslationY() - 2.5f * s);
            try {
                fitEdit(st, edit, s, rightEdge, 367f + shift);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        placeRight(view, st, s, cy);
    }

    /** Контейнер поверх чата, где колокольчик может стоять выше панели (у панели без него колокольчик остаётся внутри). */
    private static ViewGroup findBellHost(ChatActivityEnterView view) {
        ViewParent p = view.getParent();
        while (p instanceof ViewGroup) {
            if (p instanceof org.telegram.ui.Components.chat.ChatInputViewsContainer) {
                return (ViewGroup) p;
            }
            p = p.getParent();
        }
        return null;
    }

    /**
     * Колокольчик канала над подложкой: тот же круг, что скрепка, на подложке цвета темы, над правой кнопкой.
     * Сама кнопка и её обработчик те же, меняется только родитель. false, если контейнера для него нет.
     */
    private static boolean floatBell(ChatActivityEnterView view, State st, ImageView bell, float s) {
        ViewGroup host = st.bellHost != null ? st.bellHost : findBellHost(view);
        if (host == null || !host.isAttachedToWindow()) {
            return false;
        }
        st.bellHost = host;
        final int size = Math.round(DIAM * s);
        if (bell.getParent() != host) {
            if (bell.getParent() instanceof ViewGroup) {
                if (st.bellParent == null) {
                    st.bellParent = (ViewGroup) bell.getParent();
                    st.bellIndex = st.bellParent.indexOfChild(bell);
                    st.bellLp = bell.getLayoutParams();
                }
                st.bellParent.removeView(bell);
            }
            host.addView(bell, new android.widget.FrameLayout.LayoutParams(size, size,
                    android.view.Gravity.TOP | android.view.Gravity.LEFT));
        } else {
            ViewGroup.LayoutParams lp = bell.getLayoutParams();
            if (lp != null && (lp.width != size || lp.height != size)) {
                lp.width = size;
                lp.height = size;
                bell.setLayoutParams(lp);
            }
        }
        // подложка и значок только от темы
        final int circle = st.bellHot ? blend(circleColor(), accentColor(), 0.35f) : circleColor();
        if (st.bellCircle == null) {
            st.bellCircle = new GradientDrawable();
            st.bellCircle.setShape(GradientDrawable.OVAL);
        }
        if (st.bellCircleColor != circle || bell.getBackground() != st.bellCircle) {
            st.bellCircleColor = circle;
            st.bellCircle.setColor(circle);
            bell.setBackground(st.bellCircle);
        }
        final int tint = iconTint();
        if (st.bellFilter == null || st.bellTint != tint) {
            st.bellTint = tint;
            st.bellFilter = new PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN);
        }
        if (bell.getColorFilter() != st.bellFilter) {
            bell.setColorFilter(st.bellFilter);
        }
        // место: над верхом подложки с зазором, по центру правой кнопки
        final int plateTop = plateTopOnScreen(view);
        if (plateTop < 0) {
            hideBell(st);
            return true;
        }
        final int[] vl = new int[2];
        final int[] hl = new int[2];
        view.getLocationOnScreen(vl);
        host.getLocationOnScreen(hl);
        final float D = DIAM * s;
        final float show = st.bellShow;
        final float sc = (0.6f + 0.4f * show) * (st.bellHot ? 1.12f : 1f);
        // над скрепкой, как другие круги над подложкой; при появлении выезжает снизу
        bell.setTranslationX(vl[0] + ATT_CX * s - hl[0] - D / 2f);
        bell.setTranslationY(plateTop - hl[1] - AndroidUtilities.dp(10) - D + (1f - show) * AndroidUtilities.dp(14));
        bell.setScaleX(sc);
        bell.setScaleY(sc);
        final float a = view.getVisibility() == View.VISIBLE ? view.getAlpha() * show : 0f;
        bell.setAlpha(a);
        // нажатия на сам колокольчик не нужны: переключение запускается жестом от скрепки через performClick()
        bell.setClickable(false);
        return true;
    }

    private static boolean bellReady(State st) {
        final ImageView bell = st.bell;
        return bell != null && st.bellHost != null && bell.getParent() == st.bellHost && bell.getVisibility() == View.VISIBLE;
    }

    /** Палец (экранные координаты) над колокольчиком; зона чуть шире самого круга. */
    private static boolean overBell(State st, float rawX, float rawY) {
        if (!bellReady(st) || st.bell.getWidth() <= 0) {
            return false;
        }
        final ImageView bell = st.bell;
        final int[] a = new int[2];
        bell.getLocationOnScreen(a);
        final float w = bell.getWidth() * bell.getScaleX();
        final float h = bell.getHeight() * bell.getScaleY();
        final float cx = a[0] + w / 2f;
        final float cy = a[1] + h / 2f;
        final float r = Math.max(w, h) / 2f * 1.35f + AndroidUtilities.dp(8);
        return Math.hypot(rawX - cx, rawY - cy) <= r;
    }

    private static void animateBell(ChatActivityEnterView view, State st, float to, long duration) {
        if (st.bellAnim != null) {
            st.bellAnim.cancel();
        }
        final ValueAnimator anim = ValueAnimator.ofFloat(st.bellShow, to);
        anim.setDuration(duration);
        anim.setInterpolator(to > 0f ? CubicBezierInterpolator.EASE_OUT_QUINT : CubicBezierInterpolator.EASE_IN);
        anim.addUpdateListener(a -> {
            st.bellShow = (float) a.getAnimatedValue();
            try {
                place(view);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
        st.bellAnim = anim;
        anim.start();
    }

    private static void endBellMode(ChatActivityEnterView view, State st, boolean toggle) {
        if (!st.bellMode) {
            return;
        }
        st.bellMode = false;
        st.bellHot = false;
        if (toggle && st.bell != null) {
            st.bell.performClick();
        }
        animateBell(view, st, 0f, toggle ? 300 : 200);
    }

    /**
     * Долгое нажатие на скрепку (в канале, где есть колокольчик): над ней плавно появляется колокольчик.
     * Палец можно отпустить на нём: режим уведомлений переключится, а колокольчик плавно спрячется.
     * Отпустили где-то ещё: колокольчик просто прячется.
     */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private static void ensureBellGesture(ChatActivityEnterView view, State st, ImageView att) {
        if (st.bellGesture || att == null || st.bell == null) {
            return;
        }
        st.bellGesture = true;
        att.setOnLongClickListener(v -> {
            if (!bellReady(st)) {
                return false;
            }
            st.bellMode = true;
            st.bellHot = false;
            if (v.getParent() != null) {
                v.getParent().requestDisallowInterceptTouchEvent(true);
            }
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            animateBell(view, st, 1f, 260);
            return true;
        });
        att.setOnTouchListener((v, e) -> {
            if (!st.bellMode) {
                return false;
            }
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_MOVE: {
                    final boolean hot = overBell(st, e.getRawX(), e.getRawY());
                    if (hot != st.bellHot) {
                        st.bellHot = hot;
                        if (hot) {
                            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                        }
                        place(view);
                    }
                    return true;
                }
                case android.view.MotionEvent.ACTION_UP:
                    endBellMode(view, st, overBell(st, e.getRawX(), e.getRawY()));
                    return false;
                case android.view.MotionEvent.ACTION_CANCEL:
                    endBellMode(view, st, false);
                    return false;
                default:
                    return true;
            }
        });
    }

    private static void hideBell(State st) {
        ImageView bell = st.bell;
        if (bell != null && st.bellHost != null && bell.getParent() == st.bellHost) {
            bell.setAlpha(0f);
            bell.setClickable(false);
        }
    }

    /** Возвращает колокольчик в панель, если подложку выключили. */
    private static void unfloatBell(State st) {
        ImageView bell = st.bell;
        if (bell == null || st.bellHost == null || bell.getParent() != st.bellHost || st.bellParent == null) {
            return;
        }
        try {
            st.bellHost.removeView(bell);
            bell.setTranslationX(0f);
            bell.setTranslationY(0f);
            bell.setAlpha(1f);
            bell.setClickable(true);
            bell.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector)));
            bell.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_glass_defaultIcon), PorterDuff.Mode.MULTIPLY));
            int index = Math.max(0, Math.min(st.bellIndex, st.bellParent.getChildCount()));
            st.bellParent.addView(bell, index, st.bellLp);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /** Ставит центр target в точку (x, y) координат view по экранным координатам: сдвиг считается от реального положения. */
    private static void snapOnScreen(ChatActivityEnterView view, View target, float x, float y) {
        final int[] vl = new int[2];
        view.getLocationOnScreen(vl);
        for (int i = 0; i < 4; i++) {
            final int[] a = new int[2];
            target.getLocationOnScreen(a);
            final float cx = a[0] + target.getWidth() * target.getScaleX() / 2f;
            final float cy = a[1] + target.getHeight() * target.getScaleY() / 2f;
            final float dx = vl[0] + x - cx;
            final float dy = vl[1] + y - cy;
            if (Math.abs(dx) < 0.5f && Math.abs(dy) < 0.5f) {
                break;
            }
            target.setTranslationX(target.getTranslationX() + dx);
            target.setTranslationY(target.getTranslationY() + dy);
        }
        // мусорка стоит на круге вне строки ввода: клиппинг родителей снимаем
        unclip(target, view);
    }

    /** Итеративно подгоняет центр кнопки в точку (x, y) через translation. */
    private static void snapCenter(ViewGroup view, View target, float x, float y, float eps, boolean screen) {
        float tx = 0f, ty = 0f;
        for (int i = 0; i < 4; i++) {
            float[] c = screen ? centerScreen(view, target) : centerInView(view, target);
            float dx = x - c[0];
            float dy = y - c[1];
            if (Math.abs(dx) < eps && Math.abs(dy) < eps) {
                break;
            }
            tx += dx;
            ty += dy;
            target.setTranslationX(tx);
            target.setTranslationY(ty);
        }
    }

    private static void placeNoAttach(ChatActivityEnterView view, State st, float s) {
        View emo = st.emo;
        EditText edit = st.edit;
        FrameLayout cont = st.cont;
        if (emo == null || cont == null || !st.hasDark || emo.getWidth() <= 0) {
            return;
        }
        float D = DIAM * s;
        final float cy = rowCenter(view, emo, s);
        st.cy = cy;
        updatePlateTop(view, st, s, cy);
        ensurePill(view, st, s);

        // эмодзи: тёмный круг на месте скрепки (центр 101.5)
        if (st.noattCircle == null) {
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(st.dark);
            st.noattCircle = circle;
        }
        try {
            Drawable cur = emo.getBackground();
            if (cur != st.noattCircle) {
                if (st.emoOrig == null) {
                    st.emoOrig = cur;
                }
                emo.setBackground(st.noattCircle);
            }
        } catch (Throwable ignore) {
        }
        emo.setPivotX(emo.getWidth() / 2f);
        emo.setPivotY(emo.getHeight() / 2f);
        float f = D / Math.max(emo.getWidth(), emo.getHeight());
        emo.setScaleX(f);
        emo.setScaleY(f);
        try {
            float[] c = centerInView(view, emo);
            emo.setTranslationX(101.5f * s - c[0]);
            emo.setTranslationY(cy - c[1]);
        } catch (Throwable e) {
            emo.setTranslationX(101.5f * s - emo.getWidth() / 2f - emo.getLeft());
            emo.setTranslationY(CENTER_DY * s);
        }

        // текст внутри «таблетки», без эмодзи слева
        if (edit != null && edit.getWidth() > 0) {
            edit.setTranslationX(262f * s - edit.getLeft());
            edit.setTranslationY(emo.getTranslationY() - 4f * s);
            try {
                fitEdit(st, edit, s, 848f, 262f);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        // «галочка» редактирования: круг DONE_DIAM с центром (RIGHT_CX, cy),
        // тот же механизм, что у кнопки справа; масштаб не трогаем (у неё своя анимация входа)
        View done = (View) asType(field(view, "doneButton"), View.class);
        if (done != null && done.getVisibility() == View.VISIBLE && done.getWidth() > 0) {
            try {
                // круг рисуется за пределы родных 44dp кнопки: родители не должны его обрезать
                ViewParent doneParent = done.getParent();
                while (doneParent instanceof ViewGroup && doneParent != view) {
                    ((ViewGroup) doneParent).setClipChildren(false);
                    ((ViewGroup) doneParent).setClipToPadding(false);
                    doneParent = doneParent.getParent();
                }
                if (done instanceof ChatActivityEnterView.SendButton) {
                    ChatActivityEnterView.SendButton b = (ChatActivityEnterView.SendButton) done;
                    int size = Math.round(DONE_DIAM * s);
                    if (st.doneSize != size) {
                        b.setCircleSize(size);
                        float pad = AndroidUtilities.dp(18) - size / 2f;
                        b.setCirclePadding(pad, pad);
                        st.doneSize = size;
                    }
                    // как у кнопки справа в обычном режиме: круг того же диаметра, что эмодзи, тёмный значок
                    int accent;
                    try {
                        accent = Theme.getColor(Theme.key_chat_messagePanelSend);
                    } catch (Throwable e) {
                        accent = 0xFFEBBD88;
                    }
                    b.setPlate(size, onAccentColor(accent));
                }
                Rect r = posInView(view, done);
                float ncx = r.left + done.getWidth() - AndroidUtilities.dp(22);
                float ncy = r.top + done.getHeight() - AndroidUtilities.dp(22);
                done.setTranslationX(RIGHT_CX * s - ncx);
                done.setTranslationY(cy - ncy);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        placeRight(view, st, s, cy);
        st.noattActive = true;
    }

    private static void leaveNoAttach(ChatActivityEnterView view, State st) {
        st.noattActive = false;
        // «галочка» редактирования возвращается к родному виду
        View done = (View) asType(field(view, "doneButton"), View.class);
        if (done != null) {
            try {
                if (done instanceof ChatActivityEnterView.SendButton) {
                    ChatActivityEnterView.SendButton b = (ChatActivityEnterView.SendButton) done;
                    b.setPlate(0, 0);
                    b.setCircleSize(-1);
                    b.setCirclePadding(0f, 0f);
                    st.doneSize = -1;
                }
                done.setScaleX(1f);
                done.setScaleY(1f);
                done.setTranslationX(0f);
                done.setTranslationY(0f);
            } catch (Throwable ignore) {
            }
        }
        View emo = st.emo;
        try {
            if (emo != null) {
                emo.setScaleX(1f);
                emo.setScaleY(1f);
                if (st.emoOrig != null && emo.getBackground() == st.noattCircle) {
                    emo.setBackground(st.emoOrig);
                }
            }
        } catch (Throwable ignore) {
        }
    }

    /** Текст переносится строго внутри «таблетки», а не уходит под кнопки. */
    private static void fitEdit(State st, EditText edit, float s, float right, float left) {
        int visible = (int) ((right - left) * s);
        int w = edit.getWidth();
        int h = edit.getHeight();
        if (w <= 0 || h <= 0 || visible <= 0) {
            return;
        }
        int cur = edit.getPaddingRight();
        int base = (st.padBase != Integer.MIN_VALUE && st.padWant == cur) ? st.padBase : cur;
        int want = Math.max(base, w - visible);
        if (want != cur) {
            edit.setPadding(edit.getPaddingLeft(), edit.getPaddingTop(), want, edit.getPaddingBottom());
        }
        st.padBase = base;
        st.padWant = want;
        int cw = Math.min(w, visible);
        if (st.clipW != cw || st.clipH != h) {
            edit.setClipBounds(new Rect(0, 0, cw, h));
            st.clipW = cw;
            st.clipH = h;
        }
    }

    // ------------------------------------------------------------------ аватарка «от имени»

    private static View findSender(ViewGroup root, int depth) {
        int n = root.getChildCount();
        for (int i = 0; i < n; i++) {
            View ch = root.getChildAt(i);
            if (ch.getClass().getName().contains("SenderSelect")) {
                return ch;
            }
            if (depth < 6 && ch instanceof ViewGroup) {
                View r = findSender((ViewGroup) ch, depth + 1);
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    private static View senderView(ChatActivityEnterView view, State st) {
        if (st.sel != null) {
            return st.sel;
        }
        if (st.selTry > 400) {
            return null;
        }
        st.selTry++;
        if ((st.selTry - 1) % 15 != 0) {
            return null;  // не сканируем дерево каждый кадр
        }
        View sel = view.senderSelectView;
        if (sel == null) {
            ViewParent parent = view.getParent();
            sel = findSender(view, 0);
            if (sel == null && parent instanceof ViewGroup) {
                sel = findSender((ViewGroup) parent, 0);
            }
        }
        if (sel != null) {
            st.sel = sel;
        }
        return sel;
    }

    private static boolean placeAvatar(ChatActivityEnterView view, View sel, View att, float s, Float attCy) {
        sel.setPivotX(sel.getWidth() / 2f);
        sel.setPivotY(sel.getHeight() / 2f);
        float big = Math.max(sel.getWidth(), sel.getHeight());
        float target = AV_DIAM * s;
        float f = big > target ? target / big : 1f;
        sel.setScaleX(f);
        sel.setScaleY(f);
        sel.setTranslationX(0f);
        sel.setTranslationY(0f);
        float cyT = attCy != null ? attCy - 1.5f * s : centerScreen(view, att)[1];
        float tx = 0f, ty = 0f;
        boolean ok = false;
        for (int i = 0; i < 5; i++) {
            float[] b = centerScreen(view, sel);
            float dx = AV_CX * s - b[0];
            float dy = cyT - b[1];
            if (Math.abs(dx) < 1f && Math.abs(dy) < 1f) {
                ok = true;
                break;
            }
            tx += dx;
            ty += dy;
            sel.setTranslationX(tx);
            sel.setTranslationY(ty);
        }
        if (!ok) {
            float[] b = centerScreen(view, sel);
            ok = Math.abs(AV_CX * s - b[0]) < 3f && Math.abs(cyT - b[1]) < 3f;
        }
        return ok;
    }

    // ------------------------------------------------------------------ прочее

    private static boolean isBotIcon(View ch) {
        try {
            if (ch instanceof ImageView) {
                Drawable d = ((ImageView) ch).getDrawable();
                if (d != null && d.getClass().getName().contains("ReplaceableIcon")) {
                    return true;
                }
            }
        } catch (Throwable ignore) {
        }
        try {
            CharSequence cd = ch.getContentDescription();
            if (cd != null) {
                String t = cd.toString().toLowerCase();
                for (String w : new String[]{"команд", "command", "бот", "bot "}) {
                    if (t.contains(w)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignore) {
        }
        return false;
    }

    /** Иконка «</>» лежит только в attachLayout; остальные контейнеры не трогаем. */
    private static void hideBotIcons(State st, View att) {
        LinearLayout al = st.al;
        if (al == null) {
            return;
        }
        int n = al.getChildCount();
        for (int i = 0; i < n; i++) {
            View ch = al.getChildAt(i);
            if (ch == att || ch == st.bell || ch == st.emo || ch.getVisibility() == View.GONE) {
                continue;
            }
            boolean hide = isBotIcon(ch);
            if (!hide) {
                String name = ch.getClass().getName();
                String simple = ch.getClass().getSimpleName();
                if (name.contains("ChatActivityEnterView$") && !simple.equals("ImageView")) {
                    hide = true;
                }
            }
            if (hide) {
                ch.setVisibility(View.GONE);
            }
        }
    }
}
