package app.exteraless.appearance;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.text.Layout;
import android.view.Gravity;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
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

import java.lang.reflect.Field;
import java.util.HashMap;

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
    /** Значок на круглой кнопке справа: тёмный оттенок её цвета. */
    private static final float ON_ACCENT_DARKEN = 0.72f;

    private static final int STATE_TAG = org.telegram.messenger.R.id.materialless_input_plate_state;

    private static State existing(View view) {
        return view == null ? null : (State) view.getTag(STATE_TAG);
    }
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

    private static final class State {
        // найденные виды панели
        boolean bound;
        ImageView att, bell, ai, rich;
        View emo;
        FrameLayout cont, tfc, sc, avc;
        LinearLayout al;
        View sel;
        int selTry;

        boolean applied;
        boolean plateTopInit;
        boolean hasDark;
        int dark;

        // подложка с блюром (рисуется в dispatchDraw)
        boolean plateInDraw;
        GradientDrawable plateDrawable;
        int plateTopInset, plateExtra, plateArgb;
        GradientDrawable plateBase;
        PlateDrawable plateView;
        float[] plateRadii;
        PlateStyle plateGlass;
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
        boolean trashHandoffStyled;
        View previewTrack;
        final Rect previewMargins = new Rect();
        FrameLayout.LayoutParams previewTrackOriginal, previewTrackApplied;

        Drawable emoOrig;

        // раскладка кнопок применена: справа рисуется наш круг
        boolean layoutOk;
        boolean colorsNotified;
        float cy;
        float visiblePillTop;
        int nativeSingleLineHeight, nativeLineHeight;
        PillDrawable pill;
        int actionExtra;
        boolean actionVisible;
        /** Сколько px добавлено сверху к отступу контейнера поля, чтобы круги «Ai»/«развернуть» не наезжали на панель ответа. */
        int topRoom;
        int bigPillAlpha = 255;
        int sendSize = -1;
        int doneSize = -1;
        boolean scaleReset;
        int tintColor;
        PorterDuffColorFilter attFilter, emoFilter;

        ViewTreeObserver.OnPreDrawListener keeper;
        Runnable pending;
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

    private static float scale(int width) {
        return Math.min(Math.max(1, width) / 1080f, AndroidUtilities.dp(46) / DIAM);
    }

    private static float rightX(int width, float scale, float coordinate) {
        return width - (1080f - coordinate) * scale;
    }

    // Story viewers own their reply shape, controls and keyboard animation. Never
    // let the chat plate reposition their native composer or draw a second footer.
    public static boolean supports(ChatActivityEnterView view) {
        return enabled() && view != null && !view.isStories && !view.hasForwardPlateInParent();
    }

    /** Подложка разложила кнопки в этой панели (не панель пересылки). */
    public static boolean styled(ChatActivityEnterView view) {
        if (!supports(view)) {
            return false;
        }
        State st = existing(view);
        return st != null && st.layoutOk;
    }

    /** На сколько px поднять клип контейнера полей: кнопки и «таблетка» выше родной строки ввода. */
    public static int clipExtraTop(ChatActivityEnterView view) {
        if (!styled(view) || view.getWidth() <= 0) {
            return 0;
        }
        // пока на экране круги «Ai»/«развернуть», они стоят уже на конечном месте, а поле ещё растёт:
        // клип снимаем сверху целиком, иначе круги обрезались по верху растущего поля
        State st = existing(view);
        if (st != null && topButtonsShown(st)) {
            return view.getMeasuredHeight();
        }
        return Math.round(48f * scale(view.getWidth()));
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
        return Math.round((EXTRA_TOP - LIST_GAP_TRIM) * scale(view.getWidth()));
    }

    /** Радиус круга кнопки голосовых/отправки в px или -1, если подложка не активна. */
    public static float sendCircleRadius(ChatActivityEnterView view) {
        if (!styled(view) || view.getWidth() <= 0) {
            return -1f;
        }
        return DIAM * scale(view.getWidth()) / 2f;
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
        State st = existing(view);
        if (st == null) {
            return false;
        }
        final float s = scale(view.getWidth());
        final int[] a = new int[2];
        view.getLocationOnScreen(a);
        out[0] = a[0] + rightX(view.getWidth(), s, RIGHT_CX);
        out[1] = a[1] + st.cy;
        return true;
    }

    /** Side controls and composer share a chat root; map into that root, not the scaled media-viewer window. */
    public static boolean sideControlsAnchorIn(ChatActivityEnterView view, View ancestor, float[] out) {
        if (!styled(view) || view.getWidth() <= 0 || ancestor == null) {
            return false;
        }
        State st = existing(view);
        out[0] = rightX(view.getWidth(), scale(view.getWidth()), RIGHT_CX);
        out[1] = st.plateTopInset;
        return mapPointToAncestor(view, ancestor, out);
    }

    private static boolean mapPointToAncestor(View view, View ancestor, float[] point) {
        while (view != ancestor) {
            ViewParent parent = view.getParent();
            if (!(parent instanceof View)) {
                return false;
            }
            View parentView = (View) parent;
            view.getMatrix().mapPoints(point);
            point[0] += view.getLeft() - parentView.getScrollX();
            point[1] += view.getTop() - parentView.getScrollY();
            view = parentView;
        }
        return true;
    }

    /** Центр круглой кнопки слева (скрепка) в экранных координатах: зеркально правому кругу. */
    public static boolean leftCircleCenterOnScreen(ChatActivityEnterView view, float[] out) {
        if (!styled(view) || view.getWidth() <= 0) {
            return false;
        }
        State st = existing(view);
        if (st == null) {
            return false;
        }
        final float s = scale(view.getWidth());
        final int[] a = new int[2];
        view.getLocationOnScreen(a);
        out[0] = a[0] + (1080f - RIGHT_CX) * s;
        out[1] = a[1] + st.cy;
        return true;
    }

    /** Диаметр круглых кнопок панели в px при ширине панели {@code viewWidth}. */
    public static float circleDiameterPx(int viewWidth) {
        return DIAM * scale(viewWidth);
    }

    public static int buttonEdgeInsetPx(int viewWidth) {
        return Math.round((1080f - RIGHT_CX - DIAM / 2f) * scale(viewWidth));
    }

    /** Right inset of the edit media panel row: buttons end at the input pill edge, clear of the close circle. */
    public static int editPanelRightMarginPx(int viewWidth) {
        if (viewWidth <= 0) {
            return AndroidUtilities.dp(48);
        }
        return Math.max(AndroidUtilities.dp(48), Math.round(210f * scale(viewWidth)));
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
        return ChatHeaderUiHelper.getButtonIconColor(null);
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
        State st = existing(view);
        if (st == null) {
            return -1;
        }
        int[] a = new int[2];
        view.getLocationOnScreen(a);
        return a[1] + st.plateTopInset;
    }

    /** Цвет иконок скрепки и эмодзи. */
    /** Вызывается из ChatActivityEnterView.updateColors: родные цвета иконок перекрашиваем обратно. */
    public static void onColorsUpdated(ChatActivityEnterView view) {
        if (!styled(view)) {
            return;
        }
        State st = existing(view);
        if (st != null) {
            if (st.plateGlass != null) st.plateGlass.updateColors();
            st.plateArgb = (st.plateArgb & 0xff000000) | (plateColor(view.getPlateResourcesProvider()) & 0xffffff);
            st.attFilter = null;
            st.emoFilter = null;
            try {
                tintIcons(view, st, true);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
    }

    private static void tintIcons(ChatActivityEnterView view, State st, boolean force) {
        int tint = ChatHeaderUiHelper.getButtonIconColor(view.getPlateResourcesProvider());
        if (tint != st.tintColor) {
            st.tintColor = tint;
            st.attFilter = null;
            st.emoFilter = null;
            force = true;
        }
        if (st.attFilter == null) {
            st.attFilter = new PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN);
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
        if (!supports(view)) {
            return false;
        }
        State st = existing(view);
        return st != null && st.applied;
    }

    /** Вызывается из ChatActivityEnterView в тех же местах, что хуки плагина. */
    public static void onHook(ChatActivityEnterView view) {
        if (!supports(view)) {
            return;
        }
        try {
            State st = state(view);
            if (st.pending != null) return;
            st.pending = () -> {
                st.pending = null;
                if (existing(view) == st) apply(view);
            };
            view.post(st.pending);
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

    private static int plateColor() { return plateColor(null); }

    private static int plateColor(Theme.ResourcesProvider provider) {
        int c;
        try {
            c = Theme.getLocalChatAppearance(provider).palette() == 0
                    ? Theme.getColor(Theme.key_chat_messagePanelBackground)
                    : Theme.getColor(Theme.key_chat_messagePanelBackground, provider);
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

    private static void unwatch(ChatActivityEnterView view, State st) {
        ViewTreeObserver observer = view.getViewTreeObserver();
        if (observer.isAlive()) {
            if (st.keeper != null) observer.removeOnPreDrawListener(st.keeper);
        }
    }

    public static void release(ChatActivityEnterView view) {
        State st = existing(view);
        if (st == null) return;
        unwatch(view, st);
        if (st.pending != null) view.removeCallbacks(st.pending);
        restorePreviewTrack(st);
        view.setTag(STATE_TAG, null);
    }

    private static State state(ChatActivityEnterView view) {
        State st = existing(view);
        if (st == null) {
            st = new State();
            view.setTag(STATE_TAG, st);
            view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) {
                    State attached = existing(v);
                    if (attached == null || !enabled()) return;
                    if (attached.keeper != null) v.getViewTreeObserver().addOnPreDrawListener(attached.keeper);
                }

                @Override public void onViewDetachedFromWindow(View v) {
                    State detached = existing(v);
                    if (detached != null) unwatch(view, detached);
                }
            });
        }
        if (!st.bound) {
            st.att = (ImageView) asType(field(view, "attachButton"), ImageView.class);
            st.emo = (View) asType(field(view, "emojiButton"), View.class);
            st.cont = view.messageEditTextContainer;
            st.tfc = view.textFieldContainer;
            st.sc = view.sendButtonContainer;
            st.avc = (FrameLayout) asType(field(view, "audioVideoButtonContainer"), FrameLayout.class);
            st.al = (LinearLayout) asType(field(view, "attachLayout"), LinearLayout.class);
            st.bell = (ImageView) asType(field(view, "notifyButton"), ImageView.class);
            st.ai = (ImageView) asType(field(view, "aiButton"), ImageView.class);
            st.rich = (ImageView) asType(field(view, "richButton"), ImageView.class);
            if (st.att != null && st.emo != null && st.cont != null) {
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
        if (!supports(view)) {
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
        float s0 = scale(view.getWidth());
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

        int color = plateColor(view.getPlateResourcesProvider());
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
        } else if (st.plateTopInit) {
            topInset = st.plateTopInset;
        }
        st.plateBase = d;
        st.plateExtra = extra;
        if (!BuiltInFeatures.bottomSurface() || (view.getParentFragment() != null && !isForwardBar(view, st))) {
            view.setBackground(null);
            st.plateInDraw = false;
            st.plateView = null;
        } else if (TRANSLUCENT && BLUR && BuiltInFeatures.inputPlateBlur()) {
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
            st.plateView = new PlateDrawable(d, topInset, extra, view.getPlateResourcesProvider());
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
        if (canvas == null || !supports(view)) {
            return;
        }
        State st = existing(view);
        if (st == null || !st.plateInDraw || st.plateDrawable == null) {
            return;
        }
        int w = view.getWidth();
        int h = view.getHeight();
        if (w <= 0) {
            return;
        }
        int l = 0, t = st.plateTopInset, r = w, b = h + st.plateExtra;
        if (BLUR && BuiltInFeatures.inputPlateBlur()) {
            if (st.plateGlass == null) {
                Object f = st.glassFactory != null ? st.glassFactory : field(view, "newVoiceGlassFactory");
                if (f instanceof BlurredBackgroundDrawableViewFactory factory) st.plateGlass = new PlateStyle(view, factory);
            }
            if (st.plateGlass != null) {
                if (BuiltInFeatures.plateStyle() == PlateStyle.CLASSIC && st.plateGlass.canDrawBlur(canvas)) {
                    st.plateGlass.drawEdgeBlur(canvas, l, t, r, b, true, true);
                } else {
                    st.plateGlass.draw(canvas, l, t, r, b, st.plateRadii[0], st.plateRadii[4], st.plateArgb, st.plateArgb >>> 24, true);
                }
                return;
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
        float s = scale(view.getWidth());
        int dark = ChatHeaderUiHelper.getButtonFillColor(view.getPlateResourcesProvider()) | 0xff000000;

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
        if (st.tfc != null) {
            st.tfc.setClipChildren(false);
            // отступ сверху (подложка выше родной) иначе обрезает всё, что рисуется выше него
            st.tfc.setClipToPadding(false);
        }
        cont.setClipChildren(false);
        cont.setClipToPadding(false);
        unclip(cont, view);
        unclip(view.messageEditText, view);

        // круг под скрепкой
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(dark);
        att.setBackground(circle);

        // «таблетка» строится в place(): ей нужен центр строки кнопок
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
        tintIcons(view, st, true);
        if (firstLayout) {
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
        View[] clear = new View[]{att, emo, view.messageEditText, st.sc, st.avc,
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
            if (view.isAttachedToWindow()) obs.addOnPreDrawListener(st.keeper);
        } catch (Throwable e) {
            FileLog.e(e);
        }
        cont.invalidate();
    }

    /** Чат, где скрепки нет (редактирование сообщения с файлом или медиа): эмодзи встаёт на её место. */
    /** В панели предпросмотр записанного голосового (New Voice): слева мусорка, панель поднята над подложкой. */
    private static boolean voicePreviewActive(ChatActivityEnterView view) {
        return view.recordedAudioPanel != null && view.recordedAudioPanel.getVisibility() == View.VISIBLE
                && !boolField(view, "voiceTextMode")
                && (field(view, "audioToSend") != null || field(view, "videoToSendMessageObject") != null);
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

    // Меняем границы фона без setBackground и повторного измерения поля на каждом кадре.
    private static final class PillDrawable extends DrawableWrapper {
        private final Rect pillBounds = new Rect();
        private final GradientDrawable fill;
        private int color;
        private float radius;

        PillDrawable(GradientDrawable fill) {
            super(fill);
            this.fill = fill;
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            // View обновляет границы фона после pre-draw. Сохраняем координаты видимой части.
            if (pillBounds != null) getDrawable().setBounds(pillBounds);
        }

        void update(int left, int top, int right, int bottom, int tint, float corner) {
            if (color != tint || radius != corner) {
                color = tint;
                radius = corner;
                fill.setColor(tint);
                fill.setCornerRadius(corner);
            }
            if (pillBounds.left != left || pillBounds.top != top
                    || pillBounds.right != right || pillBounds.bottom != bottom) {
                pillBounds.set(left, top, right, bottom);
                fill.setBounds(pillBounds);
                invalidateSelf();
            }
        }
    }

    private static void ensurePill(ChatActivityEnterView view, State st, float s) {
        FrameLayout cont = st.cont;
        if (cont == null || cont.getWidth() <= 0 || cont.getHeight() <= 0) return;
        if (st.pill == null) st.pill = new PillDrawable(new GradientDrawable());
        if (cont.getBackground() != st.pill) {
            cont.setBackground(st.pill);
            cont.setPadding(0, 0, 0, 0);
        }
        int contTop = posInView(view, cont).top;
        int left = (int) (210 * s) + st.actionExtra;
        int right = Math.min(cont.getWidth(), Math.round(rightX(view.getWidth(), s, 870)));
        float radius = DIAM * s / 2f;
        st.pill.update(left, Math.round(st.visiblePillTop) - contTop, right,
                Math.round(st.cy + radius) - contTop, st.dark, radius);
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
        ViewParent p = child.getParent();
        while (p instanceof ViewGroup && p != view) {
            ViewGroup g = (ViewGroup) p;
            y += g.getTop() - g.getScrollY();
            p = g.getParent();
        }
        return y;
    }

    private static void alignComposerText(ViewGroup view, EditText edit, View sticker) {
        if (edit.getHeight() == 0 || sticker.getHeight() == 0) return;
        float bottom = nativeCenterY(view, edit) + edit.getScrollY() + edit.getHeight() / 2f;
        float textCenter = bottom - edit.getCompoundPaddingBottom() - edit.getLineHeight() / 2f;
        float stickerCenter = nativeCenterY(view, sticker) + sticker.getTranslationY();
        edit.setTranslationY(stickerCenter - textCenter);
    }

    /** Подложка с изменяемым верхним отступом: смена отступа не вызывает перерасчёт раскладки. */
    private static final class PlateDrawable extends Drawable {
        final GradientDrawable base;
        int top;
        final int bottom;

        private final Theme.ResourcesProvider resourcesProvider;

        PlateDrawable(GradientDrawable base, int top, int bottom, Theme.ResourcesProvider resourcesProvider) {
            this.resourcesProvider = resourcesProvider;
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
            base.setColor(0xFF000000 | plateColor(resourcesProvider));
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
        float D = DIAM * s;
        float top = cy - PLATE_R * s;
        st.visiblePillTop = cy - D / 2f;
        if (st.cont != null && st.cont.getHeight() > 0) {
            float buttons = Math.max(composerButtonAlpha(st, st.ai), composerButtonAlpha(st, st.rich));
            int measured = Math.max(AndroidUtilities.dp(44), st.cont.getHeight());
            float visibleHeight = measured - view.getInputFieldTopOffset();
            st.visiblePillTop = pillTop(s, cy, visibleHeight, singleLineHeight(view, st, measured), buttons);
            top = st.visiblePillTop - (PLATE_R * s - D / 2f);
        }
        if (st.plateBase == null || isForwardBar(view, st)) return;
        View tv = (View) asType(field(view, "topView"), View.class);
        if (tv != null && tv.getVisibility() == View.VISIBLE && tv.getHeight() > 0) {
            top = Math.min(top, tv.getTop() + tv.getTranslationY());
        }
        // При сжатии верх может временно выходить за новые границы панели.
        int inset = Math.round(top);
        if (st.plateTopInit && inset == st.plateTopInset) return;
        st.plateTopInit = true;
        st.plateTopInset = inset;
        if (st.plateInDraw) {
            view.invalidate();
        } else if (st.plateView != null) {
            st.plateView.setTopInset(inset);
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
        float tx = rightX(view.getWidth(), s, RIGHT_CX) - ncx;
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
        if (!supports(view)) {
            return;
        }
        State st = existing(view);
        if (st == null || !st.bound || !st.hasDark) {
            return;
        }
        ImageView att = st.att;
        View emo = st.emo;
        // checkSendButton() runs before the constructor creates the edit field.
        EditText edit = view.messageEditText;
        FrameLayout sc = st.sc, avc = st.avc;
        if (att == null || emo == null || view.getWidth() <= 0) {
            return;
        }
        float s = scale(view.getWidth());
        float D = DIAM * s;

        final boolean editAttachment = view.canShowPlateEditAttachment();
        if (noAttach(view, st) && !editAttachment) {
            st.actionVisible = false;
            st.actionExtra = 0;
            view.updatePlateComposerAction(Math.round(D), false);
            placeNoAttach(view, st, s);
            return;
        }
        if (st.noattActive) {
            leaveNoAttach(view, st);
        }

        boolean busy = view.editingMessageObject != null || boolField(view, "recordingAudioVideo");

        // Telegram при наборе текста прячет, сдвигает и гасит контейнер скрепки: возвращаем
        boolean preview = voicePreviewActive(view);
        final float trashHandoff = view.getPlateTrashHandoff();
        final boolean handingOff = trashHandoff >= 0f;
        final boolean previewExit = handingOff && st.trashStyled
                && view.recordedAudioPanel != null && view.recordedAudioPanel.getVisibility() == View.VISIBLE;
        final boolean showAction = editAttachment || !busy && !preview
                && (!handingOff || trashHandoff > 0f) && view.canShowPlateAction();
        if (showAction && !editAttachment) {
            view.keepPlateBotButtonVisible();
            LinearLayout al = st.al;
            if (al != null && (View) al != view) {
                al.setClipChildren(false);
                al.setClipToPadding(false);
                if (al.getAlpha() != 1f) al.setAlpha(1f);
                if (al.getScaleX() != 1f) al.setScaleX(1f);
                if (al.getScaleY() != 1f) al.setScaleY(1f);
                if (al.getVisibility() != View.VISIBLE) al.setVisibility(View.VISIBLE);
            }
            // The replacement owns the slot. Keep the native view measured,
            // but never expose it for a frame merely to obtain its geometry.
            if (att.getVisibility() == View.GONE) att.setVisibility(View.INVISIBLE);
            if (att.getAlpha() != 1f) att.setAlpha(1f);
        }
        if ((preview || handingOff) && att.getVisibility() != View.INVISIBLE) {
            // Only the bin, then the actual material attachment action, may occupy this slot.
            att.setVisibility(View.INVISIBLE);
        }
        att.setPivotX(att.getWidth() / 2f);
        att.setPivotY(att.getHeight() / 2f);
        float f = D / Math.max(1, Math.max(att.getWidth(), att.getHeight()));
        att.setScaleX(f);
        att.setScaleY(f);
        // общий центр строки: скрепка, «таблетка», эмодзи, текст и круг справа
        final boolean useEmojiAnchor = editAttachment || att.getWidth() <= 0 || att.getHeight() <= 0;
        final float cy = rowCenter(view, useEmojiAnchor ? emo : att, s);
        st.cy = cy;
        adjustTopViewRoom(view, st, s, cy);
        updatePlateTop(view, st, s, cy);
        try {
            float[] c = centerInView(view, att);
            att.setTranslationX((1080f - RIGHT_CX) * s - c[0]);
            att.setTranslationY(cy - c[1]);
        } catch (Throwable e) {
            att.setTranslationX((1080f - RIGHT_CX) * s - att.getWidth() / 2f - att.getLeft());
            att.setTranslationY(CENTER_DY * s);
        }
        final app.exteraless.components.ComposerActionButton action = view.updatePlateComposerAction(Math.round(D), showAction);
        st.actionVisible = showAction && action != null && action.getVisibility() == View.VISIBLE;
        if (action != null && (showAction || handingOff || st.trashHandoffStyled)) {
            final float progress = handingOff ? Math.max(0f, trashHandoff) : 1f;
            action.setPivotX(D / 2f);
            action.setPivotY(D / 2f);
            action.setAlpha(progress);
            action.setScaleX(progress);
            action.setScaleY(progress);
            st.trashHandoffStyled = handingOff;
        }
        st.actionExtra = 0;
        if (st.actionVisible) {
            st.actionExtra = Math.max(0, action.desiredWidth() - Math.round(D));
            ViewGroup.LayoutParams actionParams = action.getLayoutParams();
            if (actionParams.width != action.desiredWidth() || actionParams.height != Math.round(D)) {
                actionParams.width = action.desiredWidth();
                actionParams.height = Math.round(D);
                action.setLayoutParams(actionParams);
            }
            unclip(action, view);
            // Keep the visible and touch bounds together; the native attachment view remains the action target.
            Rect containerBounds = posInView(view, st.cont);
            action.setTranslationX(32f * s - containerBounds.left - action.getLeft());
            action.setTranslationY(cy - D / 2f - containerBounds.top - action.getTop());
            att.setVisibility(View.INVISIBLE);
        }
        ensurePill(view, st, s);
        fadeBigPill(view, st);
        tintIcons(view, st, false);

        // аватарка «от имени»: со скрепки внутрь «таблетки», остальное сдвигаем
        float shift = st.actionExtra / s;
        if (SENDER_AVATAR) {
            try {
                View sel = senderView(view, st);
                if (sel != null && sel.getVisibility() == View.VISIBLE
                        && sel.getWidth() > 0 && sel.getAlpha() > 0.01f) {
                    if (placeAvatar(view, sel, att, s, cy + 1.5f * s)) {
                        shift += AV_SHIFT;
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
            float rowOffset = useEmojiAnchor ? cy - nativeCenterY(view, emo) : att.getTranslationY();
            emo.setTranslationY(rowOffset + 1.5f * s);
        }

        // колокольчик (канал): своя тёмная подложка-круг над подложкой панели, вне «таблетки»
        float rightEdge = rightX(view.getWidth(), s, 848f) / s;
        ImageView bell = st.bell;
        if (bell != null && !busy && !st.actionVisible) {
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
                    snapCenter(view, bell, rightX(view.getWidth(), s, 789f), bellCy, 0.5f, false);
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        if (st.actionVisible) {
            rightEdge = placeTrailingActions(view, st, s, cy);
        }

        if (edit != null) {
            edit.setTranslationX((367f + shift) * s - edit.getLeft());
            alignComposerText(view, edit, emo);
            try {
                fitEdit(st, edit, s, rightEdge, 367f + shift);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        placeTopButton(view, st, st.ai, false, s, cy, busy);
        placeTopButton(view, st, st.rich, true, s, cy, busy);
        placeEditPanelAi(view, st, s);

        // предпросмотр голосового: мусорка на подложке слева, ползунок размером с «таблетку», отправка в баре на том же уровне
        placePreview(view, st, s, cy, preview, previewExit);
        placeRight(view, st, s, cy);
        if (view.editingMessageObject != null) placeDone(view, st, s, cy);
    }

    /** Насколько подложка выше верха «таблетки» (зазор над кнопками): стрелку вниз и «@» ставят над подложкой. */
    public static float plateOverhangPx(ChatActivityEnterView view) {
        if (view == null || view.getWidth() <= 0) {
            return 0f;
        }
        return (PLATE_R - DIAM / 2f) * scale(view.getWidth());
    }

    /**
     * Предпросмотр голосового (New Voice): мусорка — круглая подложка в колонке скрепки, ползунок с таймером
     * занимает «таблетку» (x 210..870, высота DIAM), кнопка отправки остаётся в баре. Вне предпросмотра возвращает
     * мусорку как была.
     */
    private static void placePreview(ChatActivityEnterView view, State st, float s, float cy, boolean preview, boolean previewExit) {
        final View trash = (View) asType(field(view, "recordDeleteImageView"), View.class);
        if (trash == null) {
            return;
        }
        if (!preview && !previewExit) {
            restorePreviewTrack(st);
            if (st.trashStyled) {
                st.trashStyled = false;
                trash.setScaleX(1f);
                trash.setScaleY(1f);
                trash.setTranslationX(0f);
                trash.setTranslationY(0f);
                if (trash.getBackground() == st.trashCircle) {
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
            if (!view.isRecordDeleteTransitionRunning()) {
                trash.setPivotX(trash.getWidth() / 2f);
                trash.setPivotY(trash.getHeight() / 2f);
                final float f = D / Math.max(trash.getWidth(), trash.getHeight());
                if (Math.abs(trash.getScaleX() - f) > 0.001f) {
                    trash.setScaleX(f);
                    trash.setScaleY(f);
                }
            }
            try {
                final int[] parentLoc = new int[2];
                final int[] composerLoc = new int[2];
                ((View) trash.getParent()).getLocationOnScreen(parentLoc);
                view.getLocationOnScreen(composerLoc);
                // No dependence on animated scale/translation or on the panel being a descendant of the composer.
                trash.setTranslationX(composerLoc[0] + (1080f - RIGHT_CX) * s - parentLoc[0]
                        - trash.getLeft() - trash.getWidth() / 2f);
                trash.setTranslationY(composerLoc[1] + cy - parentLoc[1]
                        - trash.getTop() - trash.getHeight() / 2f);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
        // The sender clears its media references before the exit animation. Keep the old track
        // and the bin at their last layout until the panel actually disappears.
        if (previewExit) return;
        final boolean video = field(view, "videoToSendMessageObject") != null;
        final View track = (View) asType(field(view, video ? "videoTimelineView" : "audioTimelineView"), View.class);
        final View panel = view.recordedAudioPanel;
        if (st.previewTrack != track) restorePreviewTrack(st);
        if (track == null || panel == null || track.getWidth() <= 0 || panel.getWidth() <= 0
                || !(track.getLayoutParams() instanceof FrameLayout.LayoutParams)) {
            return;
        }
        try {
            final Rect pr = posInView(view, panel);
            // Same pill bounds as the composer with 4dp interior breathing room.
            final Rect margins = st.previewMargins;
            if (!previewTrackMargins(view.getWidth(), panel.getWidth(), panel.getHeight(),
                    pr.left, pr.right, pr.bottom, s, cy, margins)) return;
            final FrameLayout.LayoutParams current = (FrameLayout.LayoutParams) track.getLayoutParams();
            if (st.previewTrack != track || !samePreviewTrackLayout(current, st.previewTrackApplied)) {
                st.previewTrack = track;
                st.previewTrackOriginal = new FrameLayout.LayoutParams(current);
            }
            if (current.gravity == (Gravity.BOTTOM | Gravity.LEFT) && current.leftMargin == margins.left
                    && current.rightMargin == margins.right && current.height == margins.top
                    && current.bottomMargin == margins.bottom && st.previewTrackApplied != null
                    && samePreviewTrackLayout(current, st.previewTrackApplied)) return;
            final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(current);
            lp.gravity = Gravity.BOTTOM | Gravity.LEFT;
            lp.leftMargin = margins.left;
            lp.rightMargin = margins.right;
            lp.height = margins.top;
            lp.bottomMargin = margins.bottom;
            st.previewTrackApplied = new FrameLayout.LayoutParams(lp);
            if (!samePreviewTrackLayout(current, lp)) track.setLayoutParams(lp);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    // Rect stores the track's left/right margins, height (top), and bottom margin.
    private static boolean previewTrackMargins(int width, int panelWidth, int panelHeight,
            int panelLeft, int panelRight, int panelBottom, float scale, float cy, Rect out) {
        final int left = Math.max(0, Math.round(210f * scale - panelLeft) + AndroidUtilities.dp(4));
        final int right = Math.max(0, Math.round(panelRight - rightX(width, scale, 870f)) + AndroidUtilities.dp(4));
        final int height = Math.min(panelHeight, Math.min(Math.round(DIAM * scale), AndroidUtilities.dp(32)));
        if (left + right >= panelWidth || height <= 0) return false;
        final int bottom = Math.max(0, Math.min(panelHeight - height, Math.round(panelBottom - (cy + height / 2f))));
        out.set(left, height, right, bottom);
        return true;
    }

    private static boolean samePreviewTrackLayout(FrameLayout.LayoutParams a, FrameLayout.LayoutParams b) {
        return a != null && b != null && a.gravity == b.gravity && a.width == b.width && a.height == b.height
                && a.leftMargin == b.leftMargin && a.rightMargin == b.rightMargin
                && a.topMargin == b.topMargin && a.bottomMargin == b.bottomMargin;
    }

    private static void restorePreviewTrack(State st) {
        if (st.previewTrack != null && st.previewTrack.getLayoutParams() instanceof FrameLayout.LayoutParams current
                && samePreviewTrackLayout(current, st.previewTrackApplied) && st.previewTrackOriginal != null) {
            st.previewTrack.setLayoutParams(st.previewTrackOriginal);
        }
        st.previewTrack = null;
        st.previewTrackApplied = null;
        st.previewTrackOriginal = null;
    }

    /** Верх «таблетки» в координатах view; с кнопками «Ai»/«развернуть» она не ниже двух кругов друг над другом. */
    private static float buttonAlpha(View button) {
        return button != null && button.getVisibility() == View.VISIBLE
                ? clamp(button.getAlpha(), 0f, 1f) : 0f;
    }

    private static float composerButtonAlpha(State st, View button) {
        return isComposerTopButton(st, button) ? buttonAlpha(button) : 0f;
    }

    private static int singleLineHeight(ChatActivityEnterView view, State st, int measured) {
        EditText edit = view.getEditField();
        if (edit == null || edit.getVisibility() != View.VISIBLE) {
            return Math.max(AndroidUtilities.dp(44), st.nativeSingleLineHeight);
        }
        int lineHeight = edit.getLineHeight();
        if (edit.getLineCount() <= 1) {
            st.nativeSingleLineHeight = measured;
            st.nativeLineHeight = lineHeight;
        } else if (st.nativeSingleLineHeight <= 0 || st.nativeLineHeight != lineHeight) {
            Layout layout = edit.getLayout();
            int firstLineHeight = layout != null && layout.getLineCount() > 0
                    ? layout.getLineBottom(0) - layout.getLineTop(0) : lineHeight;
            int margins = 0;
            if (edit.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp) {
                margins = lp.topMargin + lp.bottomMargin;
            }
            st.nativeSingleLineHeight = Math.max(AndroidUtilities.dp(44),
                    firstLineHeight + edit.getCompoundPaddingTop() + edit.getCompoundPaddingBottom() + margins);
            st.nativeLineHeight = lineHeight;
        }
        return st.nativeSingleLineHeight;
    }

    private static float pillTop(float s, float cy, float visibleHeight, float singleLineHeight, float buttons) {
        float diameter = DIAM * s;
        float textExtra = Math.max(0, visibleHeight - singleLineHeight);
        float controlsExtra = (diameter + TOP_BTN_GAP * s) * buttons;
        return cy - diameter / 2f - Math.max(textExtra, controlsExtra);
    }

    /** Кнопки «Ai» и «развернуть» сейчас на экране (поле выросло больше чем на две строки). */
    private static boolean isComposerTopButton(State st, View button) {
        return button != null && button.getVisibility() == View.VISIBLE
                && st.tfc != null && button.getParent() == st.tfc;
    }

    private static boolean topButtonsShown(State st) {
        return isComposerTopButton(st, st.ai) || isComposerTopButton(st, st.rich);
    }

    /**
     * «Ai» и «развернуть»: круглые подложки как у скрепки (диаметр DIAM), «Ai» в колонке скрепки, «развернуть» в колонке
     * кнопки справа; верх круга на одной линии с верхом «таблетки», отступ до краёв подложки тот же, что у нижних кнопок.
     */
    private static void placeTopButton(ChatActivityEnterView view, State st, ImageView b, boolean right, float s, float cy, boolean busy) {
        if (b == null) {
            return;
        }
        // The AI button hosted by the media edit panel is laid out by that row, not above the composer pill.
        if (b.getParent() != st.tfc) {
            return;
        }
        if (b.getVisibility() != View.VISIBLE || b.getWidth() <= 0
                || busy && !(right && b == st.rich && view.isEditingMessage())) {
            return;
        }
        float D = DIAM * s;
        // При затухании верхние кнопки не должны съезжать на нижние.
        float targetY = Math.min(st.visiblePillTop + D / 2f, cy - D - TOP_BTN_GAP * s);
        float targetX = right ? rightX(view.getWidth(), s, RIGHT_CX) : 101.5f * s;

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

    /** Keep Telegram's keyboard, gift and paid-message controls inside their parent's touch bounds. */
    private static float placeTrailingActions(ChatActivityEnterView view, State st, float s, float cy) {
        final LinearLayout group = st.al;
        float edge = rightX(view.getWidth(), s, 848f) / s;
        if (group == null || group.getVisibility() != View.VISIBLE) return edge;
        if (group.getWidth() > 0) {
            final float gap = Math.max(0, (DIAM / 2f - 1.5f) * s - st.emo.getWidth() / 2f);
            final float right = rightX(view.getWidth(), s, 870f) - gap;
            final Rect bounds = posInView(view, group);
            group.setTranslationX(right - bounds.right);
            group.setTranslationY(cy - bounds.exactCenterY());
            for (int i = 0; i < group.getChildCount(); i++) {
                final View child = group.getChildAt(i);
                if (child == st.bell || child.getVisibility() != View.VISIBLE || child.getWidth() <= 0) continue;
                if (child instanceof ImageView icon && icon.getColorFilter() != st.emoFilter) icon.setColorFilter(st.emoFilter);
                edge = Math.min(edge, (right - group.getWidth() + child.getX()) / s - 8f);
            }
        }
        return edge;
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
                int measured = Math.max(AndroidUtilities.dp(44), st.cont.getHeight());
                float pillTop = pillTop(s, cy, measured, singleLineHeight(view, st, measured),
                        topButtonsShown(st) ? 1f : 0f);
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
        EditText edit = view.messageEditText;
        FrameLayout cont = st.cont;
        if (emo == null || cont == null || !st.hasDark || emo.getWidth() <= 0) {
            return;
        }
        float D = DIAM * s;
        final float cy = rowCenter(view, emo, s);
        st.cy = cy;
        adjustTopViewRoom(view, st, s, cy);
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
            alignComposerText(view, edit, emo);
            try {
                fitEdit(st, edit, s, rightX(view.getWidth(), s, 848f) / s, 262f);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        placeDone(view, st, s, cy);
        placeRight(view, st, s, cy);
        placeTopButton(view, st, st.rich, true, s, cy, true);
        placeEditPanelAi(view, st, s);
        st.noattActive = true;
    }

    /**
     * The AI button hosted by the media edit panel gets the same circular plate as the floating AI circle
     * and is sized/placed in the left slot of the panel row; the edit buttons are laid out to its right.
     */
    private static void placeEditPanelAi(ChatActivityEnterView view, State st, float s) {
        ImageView b = st.ai;
        if (b == null || b.getParent() == null || b.getParent() == st.tfc) {
            return;
        }
        final float D = DIAM * s;
        final int size = Math.round(D);
        final int left = Math.round(32f * s);
        final int right = Math.round(TOP_BTN_GAP * s);
        final int top = Math.round(32f * s);
        ViewGroup.LayoutParams lp = b.getLayoutParams();
        if (lp instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams llp = (LinearLayout.LayoutParams) lp;
            if (llp.width != size || llp.height != size
                    || llp.leftMargin != left || llp.topMargin != top || llp.rightMargin != right
                    || llp.gravity != Gravity.TOP) {
                llp.width = size;
                llp.height = size;
                llp.setMargins(left, top, right, 0);
                llp.gravity = Gravity.TOP;
                b.setLayoutParams(llp);
            }
        }
        if (st.aiCircle == null) {
            st.aiCircle = new GradientDrawable();
            st.aiCircle.setShape(GradientDrawable.OVAL);
        }
        st.aiCircle.setColor(st.dark);
        if (b.getBackground() != st.aiCircle) {
            b.setBackground(st.aiCircle);
        }
        unclip(b, view);
        if (b.getTranslationX() != 0f) b.setTranslationX(0f);
        if (b.getTranslationY() != 0f) b.setTranslationY(0f);
        float appear = 0.6f + 0.4f * clamp(b.getAlpha(), 0f, 1f);
        if (Math.abs(b.getScaleX() - appear) > 0.001f) {
            b.setPivotX(b.getWidth() / 2f);
            b.setPivotY(b.getHeight() / 2f);
            b.setScaleX(appear);
            b.setScaleY(appear);
        }
    }

    private static void placeDone(ChatActivityEnterView view, State st, float s, float cy) {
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
                done.setTranslationX(rightX(view.getWidth(), s, RIGHT_CX) - ncx);
                done.setTranslationY(cy - ncy);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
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
                if (emo.getBackground() == st.noattCircle) {
                    emo.setBackground(st.emoOrig);
                    st.emoOrig = null;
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
        if (view.senderSelectView != null) return st.sel = view.senderSelectView;
        if (st.sel != null && st.sel.getParent() == null) st.sel = null;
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

}
