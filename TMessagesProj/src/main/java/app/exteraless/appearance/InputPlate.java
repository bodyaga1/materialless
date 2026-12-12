package app.exteraless.appearance;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.Gravity;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.app.Activity;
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
    /** Зазор между кругами «Ai»/«развернуть» сверху и скрепкой/кнопкой справа снизу (px на 1080). */
    private static final float TOP_BTN_GAP = 24f;
    private static final float FWD_PLATE_UP = 20f;
    private static final float AV_CX = 280f; // 210 (левый край «таблетки») + 48 (радиус) + 22 (= отступ снизу: DIAM/2 - 48)
    private static final float AV_DIAM = 96f;
    private static final float AV_SHIFT = 94f;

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

    /** Бесцветный провайдер: стекло даёт только размытие, заливку и прозрачность рисуем сами. */
    private static final BlurredBackgroundColorProvider PLATE_GLASS_COLORS = new BlurredBackgroundColorProvider() {
        @Override public int getShadowColor() { return 0; }
        @Override public int getBackgroundColor() { return 0; }
        @Override public int getStrokeColorTop() { return 0; }
        @Override public int getStrokeColorBottom() { return 0; }
    };

    private static final class State {
        // найденные виды панели
        boolean bound;
        ImageView att, bell, bot, ai, rich, sug;
        View emo;
        EditText edit;
        FrameLayout cont, tfc, sc, avc;
        LinearLayout al;
        View sel;
        int selTry;

        boolean applied;
        boolean plateTopInit;
        float plateTopAnim;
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
        BlurredBackgroundDrawableViewFactory glassFactory; // фабрика стекла, заданная из ChatActivity

        // «таблетка» текста
        int padBase = Integer.MIN_VALUE, padWant = Integer.MIN_VALUE;
        int clipW = -1, clipH = -1;

        // режим «скрепки нет» (редактирование сообщения с медиа)
        boolean noattActive;
        GradientDrawable noattCircle;
        GradientDrawable bellCircle;
        GradientDrawable aiCircle, richCircle, trashCircle;
        android.graphics.drawable.Drawable trashOrig;
        boolean trashStyled;
        boolean pillTopBtn;
        Drawable emoOrig;

        // раскладка кнопок применена: справа рисуется наш круг
        boolean layoutOk;
        boolean colorsNotified;
        boolean barWatcher;
        float cy;
        boolean pillValid;
        int pillW, pillH, pillTop, pillBottom, pillColor;
        /** Сколько px добавлено сверху к отступу контейнера поля, чтобы круги «Ai»/«развернуть» не наезжали на панель ответа. */
        int topRoom;
        int bigPillAlpha = 255;
        int sendSize = -1;
        int doneSize = -1;
        boolean scaleReset;
        int tintColor;
        PorterDuffColorFilter attFilter, emoFilter;

        ViewTreeObserver.OnPreDrawListener keeper;
    }

    private InputPlate() {
    }

    /** Задаёт фабрику стекла (блюр) для подложки панели ввода; если не задана, берётся родная newVoiceGlassFactory. */
    public static void setGlassFactory(ChatActivityEnterView view, BlurredBackgroundDrawableViewFactory factory) {
        if (view == null) {
            return;
        }
        State st = state(view);
        if (st.glassFactory != factory) {
            st.glassFactory = factory;
            st.plateGlass = null; // пересоздадим стекло из новой фабрики
            view.invalidate();
        }
    }

    /** Цвет поверхности подложки панели ввода (непрозрачный), чтобы шапка и кнопки совпадали с ней по цвету. */
    public static int surfaceColor() {
        return plateColor() | 0xFF000000;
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
        // пока на экране круги «Ai»/«развернуть», они стоят уже на конечном месте, а поле ещё растёт:
        // клип снимаем сверху целиком, иначе круги обрезались по верху растущего поля
        State st = STATES.get(view);
        if (st != null && topButtonsShown(st)) {
            return view.getMeasuredHeight();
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

    /** Цвет значка на круге справа: тёмный оттенок цвета кнопки. */
    public static int onAccentColor(int accent) {
        return blend(accent | 0xFF000000, 0, ON_ACCENT_DARKEN);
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

    /** Центр круглой кнопки слева (скрепка) в экранных координатах: зеркально правому кругу. */
    public static boolean leftCircleCenterOnScreen(ChatActivityEnterView view, float[] out) {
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
        out[0] = a[0] + (1080f - RIGHT_CX) * s;
        out[1] = a[1] + st.cy;
        return true;
    }

    /** Диаметр круглых кнопок панели в px при ширине панели {@code viewWidth}. */
    public static float circleDiameterPx(int viewWidth) {
        return DIAM * (viewWidth / 1080f);
    }

    /** Цвет круглой подложки кнопок (как под скрепкой): затемнённый цвет подложки панели. */
    public static int circleColor() {
        return headerFill();
    }

    /** Цвет подложек как у кругов шапки (ChatHeaderUiHelper.getButtonFillColor): сплошной цвет панели из темы. */
    private static int headerFill() {
        try {
            return Theme.getColor(Theme.key_chat_messagePanelBackground) | 0xFF000000;
        } catch (Throwable e) {
            return 0xFF1C1C1E;
        }
    }

    /** Цвет значков на тёмных кругах (как у скрепки и эмодзи). */
    public static int circleIconColor() {
        return iconTint();
    }

    /** Тёмный цвет значков на «светлых» кнопках записи (смена камеры, вспышка, пауза, «один раз», выбранный зум): тёмный оттенок акцента темы. */
    public static int circleOnLightColor() {
        int send;
        try {
            send = Theme.getColor(Theme.key_chat_messagePanelSend);
        } catch (Throwable e) {
            send = 0xFFEBBD88;
        }
        return onAccentColor(send);
    }

    /** Цвет «светлых» кругов записи (смена камеры, вспышка, пауза, зум) и подписей на тёмных кругах: акцент темы. */
    public static int circleLightIconColor() {
        int send;
        try {
            send = Theme.getColor(Theme.key_chat_messagePanelSend);
        } catch (Throwable e) {
            send = 0xFFEBBD88;
        }
        return send | 0xFF000000;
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

    /** Цвет иконок скрепки и эмодзи. */
    private static int iconTint() {
        int send;
        try {
            send = Theme.getColor(Theme.key_chat_messagePanelSend);
        } catch (Throwable e) {
            send = 0xFFEBBD88;
        }
        return blend(send | 0xFF000000, 0, ICON_DARKEN);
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
        ImageView bell = st.bell;
        if (bell != null && (force || bell.getColorFilter() != st.attFilter)) {
            bell.setColorFilter(st.attFilter);
        }
        ImageView ai = st.ai;
        if (ai != null && (force || ai.getColorFilter() != st.attFilter)) {
            ai.setColorFilter(st.attFilter);
        }
        ImageView rich = st.rich;
        if (rich != null && (force || rich.getColorFilter() != st.attFilter)) {
            rich.setColorFilter(st.attFilter);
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
            st.ai = (ImageView) asType(field(view, "aiButton"), ImageView.class);
            st.rich = (ImageView) asType(field(view, "richButton"), ImageView.class);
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
        if (TRANSLUCENT && BLUR && !blurFailed) {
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
        if (BLUR && !blurFailed) {
            try {
                Object f = st.glassFactory != null ? st.glassFactory : field(view, "newVoiceGlassFactory");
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
                    tint.setColor(st.plateArgb); // цвет темы с альфой OPACITY поверх размытия
                    canvas.drawPaint(tint);
                    canvas.restore();
                    return;
                }
            } catch (Throwable e) {
                blurFailed = true;
                FileLog.e(e);
            }
        }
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
        int dark = headerFill();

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
            int want = AndroidUtilities.dp(1) + Math.round(EXTRA_TOP * s) + st.topRoom;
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
    /** В панели предпросмотр записанного голосового (New Voice): слева мусорка, панель поднята над подложкой. */
    private static boolean voicePreviewActive(ChatActivityEnterView view) {
        return boolField(view, "newVoiceActive") && field(view, "audioToSend") != null;
    }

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
        boolean topBtn = topButtonsShown(st);
        int topY = Math.round(pillTop(st, s, st.cy, contTop));
        int insetTop = topY - contTop;
        int insetBottom = ch - (bottomY - contTop);
        int left = (int) (210 * s);
        int right = Math.max(0, (int) (cw - 870 * s));
        if (st.pillValid && st.pillW == cw && st.pillH == ch && st.pillTop == insetTop
                && st.pillBottom == insetBottom && st.pillColor == st.dark && st.pillTopBtn == topBtn) {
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
        st.pillTopBtn = topBtn;
        st.pillCw = cw;
    }

    /**
     * Запись заблокирована: общая «таблетка» гаснет, вместо неё таймер и «Отмена» рисуют свои маленькие.
     * Прогресс берём у панели ввода (0 — обычная панель или запись удерживается, 1 — запись заблокирована).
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
            p = view.getPlateRecordPillProgress();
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
            float pillTop = pillTop(st, s, cy, contTop);
            top = Math.min(top, pillTop - (PLATE_R * s - D / 2f));
        }
        View tv = (View) asType(field(view, "topView"), View.class);
        if (tv != null && tv.getVisibility() == View.VISIBLE && tv.getHeight() > 0) {
            top = Math.min(top, tv.getTop() + tv.getTranslationY());
        }
        int want = Math.max(0, Math.round(top));
        // верх подложки плавно догоняет цель (раньше прыгал на каждый шаг роста поля)
        if (!st.plateTopInit) {
            st.plateTopInit = true;
            st.plateTopAnim = want;
        } else if (Math.abs(want - st.plateTopAnim) < 1.5f) {
            st.plateTopAnim = want;
        } else {
            st.plateTopAnim += (want - st.plateTopAnim) * 0.35f;
        }
        final int shown = Math.round(st.plateTopAnim);
        final boolean moving = shown != want;
        if (shown == st.plateTopInset && want == st.dynTop && !moving) {
            return;
        }
        st.dynTop = want;
        st.plateTopInset = shown;
        if (st.plateInDraw) {
            view.invalidate();
        } else if (st.plateView != null) {
            st.plateView.setTopInset(shown);
        }
        if (moving) {
            view.invalidate();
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
            placeNoAttach(view, st, s);
            return;
        }
        if (st.noattActive) {
            leaveNoAttach(view, st);
        }

        boolean busy = view.editingMessageObject != null || boolField(view, "recordingAudioVideo");

        // Telegram при наборе текста прячет, сдвигает и гасит контейнер скрепки: возвращаем
        boolean preview = voicePreviewActive(view);
        if (!busy && !preview) {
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
        if (preview && att.getVisibility() != View.INVISIBLE) {
            // в предпросмотре голосового слева мусорка: скрепку прячем
            att.setVisibility(View.INVISIBLE);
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
        adjustTopViewRoom(view, st, s, cy);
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
            // отступы эмодзи до левого и до нижнего края «таблетки» равны: расстояние от центра до низа — D/2 - 1.5,
            // столько же откладываем от левого края (210); так в любой высоте поля
            final float emoGap = D / 2f - 1.5f * s;
            emo.setTranslationX(210f * s + emoGap + shift * s - emo.getWidth() / 2f - emo.getLeft());
            emo.setTranslationY(att.getTranslationY() + 1.5f * s);
        }

        // колокольчик (канал): своя тёмная подложка-круг над подложкой панели, вне «таблетки»
        float rightEdge = 848f;
        ImageView bell = st.bell;
        if (bell != null && !busy) {
            try {
                if (bell.getVisibility() == View.VISIBLE && bell.getWidth() > 0) {
                    bell.setPivotX(bell.getWidth() / 2f);
                    bell.setPivotY(bell.getHeight() / 2f);
                    float bf = D / Math.max(bell.getWidth(), bell.getHeight());
                    if (Math.abs(bell.getScaleX() - bf) > 0.001f) {
                        bell.setScaleX(bf);
                        bell.setScaleY(bf);
                    }
                    if (st.bellCircle == null) {
                        st.bellCircle = new GradientDrawable();
                        st.bellCircle.setShape(GradientDrawable.OVAL);
                    }
                    if (bell.getBackground() != st.bellCircle) {
                        bell.setBackground(st.bellCircle);
                    }
                    st.bellCircle.setColor(st.dark);
                    unclip(bell, view);
                    // над верхом подложки, с тем же зазором, что у кнопок записи;
                    // верх подложки ещё не посчитан — оставляем колокольчик в старом месте
                    float bellCy = st.plateTopInset > 0
                            ? st.plateTopInset - AndroidUtilities.dp(8) - D / 2f
                            : cy;
                    snapCenter(view, bell, 789f * s, bellCy, 0.5f, false);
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
                    float slot = 789f;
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

        // значок «$»: текст не заходит под него
        try {
            ImageView sugV = suggestOf(view, st);
            if (sugV != null && !busy && emo.getWidth() > 0 && sugV.getVisibility() == View.VISIBLE && sugV.getWidth() > 0) {
                float sugLeft = (suggestCenterX(s, emo, sugV) - sugV.getWidth() / 2f) / s;
                rightEdge = Math.min(rightEdge, sugLeft - 8f);
            }
        } catch (Throwable e) {
            FileLog.e(e);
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

        placeTopButton(view, st, st.ai, false, s, cy, busy);
        placeTopButton(view, st, st.rich, true, s, cy, busy);
        placeSuggest(view, st, emo, busy, s);

        // предпросмотр голосового: мусорка на подложке слева, ползунок размером с «таблетку», отправка в баре на том же уровне
        placePreview(view, st, s, cy, preview);
        placeRight(view, st, s, cy);
    }

    /** Насколько подложка выше верха «таблетки» (зазор над кнопками): стрелку вниз и «@» ставят над подложкой. */
    public static float plateOverhangPx(ChatActivityEnterView view) {
        if (view == null || view.getWidth() <= 0) {
            return 0f;
        }
        return (PLATE_R - DIAM / 2f) * view.getWidth() / 1080f;
    }

    /**
     * Предпросмотр голосового (New Voice): мусорка — круглая подложка в колонке скрепки, ползунок с таймером
     * занимает «таблетку» (x 210..870, высота DIAM), кнопка отправки остаётся в баре. Вне предпросмотра возвращает
     * мусорку как была.
     */
    private static void placePreview(ChatActivityEnterView view, State st, float s, float cy, boolean preview) {
        final View trash = (View) asType(field(view, "recordDeleteImageView"), View.class);
        if (trash == null) {
            return;
        }
        if (!preview) {
            if (st.trashStyled) {
                st.trashStyled = false;
                trash.setScaleX(1f);
                trash.setScaleY(1f);
                trash.setTranslationX(0f);
                trash.setTranslationY(0f);
                if (st.trashOrig != null && trash.getBackground() == st.trashCircle) {
                    trash.setBackground(st.trashOrig);
                }
            }
            return;
        }
        final float D = DIAM * s;
        if (trash.getWidth() > 0) {
            if (!st.trashStyled) {
                st.trashStyled = true;
                st.trashOrig = trash.getBackground();
            }
            if (st.trashCircle == null) {
                st.trashCircle = new GradientDrawable();
                st.trashCircle.setShape(GradientDrawable.OVAL);
            }
            st.trashCircle.setColor(st.dark);
            if (trash.getBackground() != st.trashCircle) {
                trash.setBackground(st.trashCircle);
            }
            unclip(trash, view);
            trash.setPivotX(trash.getWidth() / 2f);
            trash.setPivotY(trash.getHeight() / 2f);
            final float f = D / Math.max(trash.getWidth(), trash.getHeight());
            if (Math.abs(trash.getScaleX() - f) > 0.001f) {
                trash.setScaleX(f);
                trash.setScaleY(f);
            }
            try {
                final float[] c = centerInView(view, trash);
                trash.setTranslationX(101.5f * s - c[0]);
                trash.setTranslationY(cy - c[1]);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
        final View track = (View) asType(field(view, "audioTimelineView"), View.class);
        final View panel = view.recordedAudioPanel;
        if (track == null || panel == null || track.getWidth() <= 0 || panel.getWidth() <= 0
                || !(track.getLayoutParams() instanceof FrameLayout.LayoutParams)) {
            return;
        }
        try {
            final Rect pr = posInView(view, panel);
            final int left = Math.round(210f * s - pr.left);
            final int right = Math.round(pr.right - 870f * s);
            final int h = Math.round(D);
            final int bottom = Math.round(pr.bottom - (cy + D / 2f));
            final FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) track.getLayoutParams();
            if (lp.leftMargin != left || lp.rightMargin != right || lp.height != h || lp.bottomMargin != bottom
                    || lp.gravity != (Gravity.BOTTOM | Gravity.LEFT)) {
                lp.gravity = Gravity.BOTTOM | Gravity.LEFT;
                lp.leftMargin = left;
                lp.rightMargin = right;
                lp.height = h;
                lp.bottomMargin = bottom;
                track.setLayoutParams(lp);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /** Верх «таблетки» в координатах view; с кнопками «Ai»/«развернуть» она не ниже двух кругов друг над другом. */
    private static float pillTop(State st, float s, float cy, int contTop) {
        float D = DIAM * s;
        float t = Math.min(cy - D / 2f, contTop + CENTER_DY * s - (D - AndroidUtilities.dp(44)) / 2f);
        if (topButtonsShown(st)) {
            t = Math.min(t, cy + D / 2f - (2f * D + TOP_BTN_GAP * s));
        }
        return t;
    }

    /** Кнопки «Ai» и «развернуть» сейчас на экране (поле выросло больше чем на две строки). */
    private static boolean topButtonsShown(State st) {
        return (st.ai != null && st.ai.getVisibility() == View.VISIBLE)
                || (st.rich != null && st.rich.getVisibility() == View.VISIBLE);
    }

    private static ImageView suggestOf(ChatActivityEnterView view, State st) {
        if (st.sug == null) {
            st.sug = (ImageView) asType(field(view, "suggestButton"), ImageView.class);
        }
        return st.sug;
    }

    /**
     * «Ai» и «развернуть»: круглые подложки как у скрепки (диаметр DIAM), «Ai» в колонке скрепки, «развернуть» в колонке
     * кнопки справа; верх круга на одной линии с верхом «таблетки», отступ до краёв подложки тот же, что у нижних кнопок.
     */
    private static void placeTopButton(ChatActivityEnterView view, State st, ImageView b, boolean right, float s, float cy, boolean busy) {
        if (b == null) {
            return;
        }
        if (b.getVisibility() != View.VISIBLE || b.getWidth() <= 0 || busy) {
            return;
        }
        float D = DIAM * s;
        int contTop;
        try {
            contTop = posInView(view, st.cont).top;
        } catch (Throwable e) {
            contTop = st.cont != null ? st.cont.getTop() : 0;
        }
        float targetY = pillTop(st, s, cy, contTop) + D / 2f;
        float targetX = (right ? RIGHT_CX : 101.5f) * s;

        GradientDrawable circle = right ? st.richCircle : st.aiCircle;
        if (circle == null) {
            circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            if (right) {
                st.richCircle = circle;
            } else {
                st.aiCircle = circle;
            }
        }
        circle.setColor(st.dark);
        if (b.getBackground() != circle) {
            b.setBackground(circle);
        }
        unclip(b, view);
        // у кнопок своя анимация появления (масштаб 0.6..1 вместе с альфой): держим её, но от размера DIAM
        float appear = 0.6f + 0.4f * clamp(b.getAlpha(), 0f, 1f);
        float f = D / Math.max(b.getWidth(), b.getHeight()) * appear;
        b.setPivotX(b.getWidth() / 2f);
        b.setPivotY(b.getHeight() / 2f);
        if (Math.abs(b.getScaleX() - f) > 0.001f) {
            b.setScaleX(f);
            b.setScaleY(f);
        }
        try {
            float[] c = centerInView(view, b);
            b.setTranslationX(targetX - c[0]);
            b.setTranslationY(targetY - c[1]);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /** Значок «$» (платные сообщения): по вертикали на одном уровне с эмодзи, по горизонтали на родном месте. */
    private static void placeSuggest(ChatActivityEnterView view, State st, View emo, boolean busy, float s) {
        ImageView sug = suggestOf(view, st);
        if (sug == null || emo == null || busy || sug.getVisibility() != View.VISIBLE
                || sug.getWidth() <= 0 || emo.getWidth() <= 0) {
            return;
        }
        try {
            float emoY = centerInView(view, emo)[1] + emo.getTranslationY();
            float[] c = centerInView(view, sug);
            sug.setTranslationY(emoY - c[1]);
            // справа от края «таблетки» (870) до значка тот же отступ, что слева до эмодзи
            sug.setTranslationX(suggestCenterX(s, emo, sug) - c[0]);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /**
     * Место сверху для панели ответа/правки (topView) и для кругов «Ai»/«развернуть».
     * <ul>
     * <li>Панель ответа видна: самый верхний круг строки (скрепка или «Ai», «таблетка») стоит ниже круга ↶ / ✕ панели
     * ровно на зазор между кругами (TOP_BTN_GAP), как между «Ai» и скрепкой; и при одной строке, и при выросшем поле.</li>
     * <li>Панели нет, но «Ai» и «развернуть» на экране: верх подложки не меньше 0, чтобы отступ от её верхнего края до кругов
     * оставался равным боковому (32 px), а не обрезался о верх вью.</li>
     * </ul>
     * Нужный отступ добавляем сверху ровно на нехватку, когда нехватки нет — убираем.
     */
    private static void adjustTopViewRoom(ChatActivityEnterView view, State st, float s, float cy) {
        final FrameLayout tfc = st.tfc;
        // пока предыдущее изменение отступа не прошло раскладку, геометрия устарела: ждём
        if (tfc == null || st.cont == null || tfc.isLayoutRequested() || isForwardBar(view, st)) {
            return;
        }
        int want = 0;
        View tv = (View) asType(field(view, "topView"), View.class);
        final boolean tvOn = tv != null && tv.getVisibility() == View.VISIBLE && tv.getHeight() > 0;
        float need = -1f;
        if (tvOn) {
            // круг ↶ / ✕ панели: сверху 32 px от её края, диаметр DIAM (см. ChatActivity.updateReplyCloseGlass)
            final float replyCircleBottom = tv.getTop() + (32f + DIAM) * s;
            need = Math.max(tv.getTop() + tv.getHeight(), replyCircleBottom + TOP_BTN_GAP * s);
        } else if (topButtonsShown(st)) {
            // верх подложки = верх кругов − 32 px; выше верха вью подложка не рисуется
            need = 32f * s;
        }
        if (need >= 0f) {
            try {
                int contTop = posInView(view, st.cont).top;
                float pillTop = pillTop(st, s, cy, contTop);
                want = Math.max(0, Math.round(st.topRoom + need - pillTop));
            } catch (Throwable e) {
                FileLog.e(e);
                return;
            }
        }
        if (want != st.topRoom) {
            st.topRoom = want;
            tfc.setPadding(tfc.getPaddingLeft(), AndroidUtilities.dp(1) + Math.round(EXTRA_TOP * s) + want,
                    tfc.getPaddingRight(), tfc.getPaddingBottom());
        }
    }

    /** Центр значка «$» по X (px): зеркально эмодзи, отступ до правого края «таблетки» (870) как у эмодзи до левого (210). */
    private static float suggestCenterX(float s, View emo, View sug) {
        final float marginEmo = (DIAM / 2f - 1.5f) * s - emo.getWidth() / 2f;
        return 870f * s - marginEmo - sug.getWidth() / 2f;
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
