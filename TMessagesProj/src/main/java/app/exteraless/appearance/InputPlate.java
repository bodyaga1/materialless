package app.exteraless.appearance;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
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

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.WeakHashMap;

import app.exteraless.features.BuiltInFeatures;

/**
 * Общая подложка под панелью ввода: бывший плагин input_plate (@letzlarp).
 * Подложка от края до края с дугой к низу, круглые кнопки по бокам и «таблетка» поля ввода.
 * Координаты рассчитаны на экран шириной 1080 px и масштабируются.
 * Настройки плагина зафиксированы на его значениях по умолчанию, включается одним переключателем.
 * Панель пересылки (выбор чата) получает только подложку, без перекладки кнопок.
 */
public final class InputPlate {

    // значения по умолчанию из плагина
    private static final boolean FULL_WIDTH = true;
    private static final boolean TOP_LIKE_BUTTONS = true;
    private static final float TOP_RADIUS_DP = 18f;
    private static final boolean TRANSLUCENT = false;
    private static final float OPACITY = 78f;
    private static final boolean BLUR = true;
    private static final boolean CUSTOM_LAYOUT = true;
    private static final boolean SENDER_AVATAR = true;
    private static final boolean HIDE_BOT_BUTTON = true;
    private static final float BUTTON_DARKEN = 55f;
    private static final float LIGHTEN = 10f;

    private static final float DIAM = 140f;
    private static final float DONE_DIAM = 128f;
    private static final float FWD_PLATE_UP = 20f;
    private static final float AV_CX = 270f;
    private static final float AV_DIAM = 96f;
    private static final float AV_SHIFT = 84f;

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
        float[] plateRadii;

        // «таблетка» текста
        int padBase = Integer.MIN_VALUE, padWant = Integer.MIN_VALUE;
        int clipW = -1, clipH = -1;

        // режим «скрепки нет» (редактирование сообщения с медиа)
        boolean noattActive;
        GradientDrawable noattCircle;
        Drawable emoOrig;

        // круг под голосовой/видео кнопкой
        InsetDrawable avcBack;
        String avcKey;

        ViewTreeObserver.OnPreDrawListener keeper;
    }

    private InputPlate() {
    }

    public static boolean enabled() {
        return BuiltInFeatures.inputPlate();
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
        }
        if (TRANSLUCENT && BLUR && !blurFailed) {
            view.setBackground(null);
            st.plateInDraw = true;
            st.plateDrawable = d;
            st.plateTopInset = topInset;
            st.plateExtra = extra;
            st.plateRadii = radii;
            st.plateArgb = plateArgb;
            view.setWillNotDraw(false);
        } else {
            st.plateInDraw = false;
            view.setBackground(new InsetDrawable(d, 0, topInset, 0, -extra));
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
            boolean saved = false;
            try {
                SizeNotifierFrameLayout layout = (SizeNotifierFrameLayout) asType(field(view, "sizeNotifierLayout"), SizeNotifierFrameLayout.class);
                Path path = new Path();
                path.addRoundRect(new RectF(l, t, r, b), st.plateRadii, Path.Direction.CW);
                Paint paint = new Paint();
                paint.setColor(st.plateArgb);
                int[] a1 = new int[2];
                int[] a2 = new int[2];
                view.getLocationOnScreen(a1);
                layout.getLocationOnScreen(a2);
                float y = a1[1] - a2[1];
                canvas.save();
                saved = true;
                canvas.clipPath(path);
                layout.drawBlurRect(canvas, y, new Rect(l, t, r, b), paint, false);
                canvas.restore();
                return;
            } catch (Throwable e) {
                if (saved) {
                    try {
                        canvas.restore();
                    } catch (Throwable ignore) {
                    }
                }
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
        }
        cont.setClipChildren(false);

        // круг под скрепкой
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(dark);
        att.setBackground(circle);

        // «таблетка»: x 210..870, высота DIAM, по центру строки
        int left = (int) (210 * s);
        int right = Math.max(0, (int) (cont.getWidth() - 870 * s));
        int bottomInset = (int) (7f * s);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(dark);
        pill.setCornerRadius(DIAM * s / 2f);
        cont.setBackground(new InsetDrawable(pill, left, 0, right, bottomInset));
        cont.setPadding(0, 0, 0, 0);
        st.pillCw = cont.getWidth();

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

    private static void ensurePill(State st, float s) {
        FrameLayout cont = st.cont;
        if (cont == null) {
            return;
        }
        int cw = cont.getWidth();
        if (cw <= 0 || st.pillCw == cw) {
            return;
        }
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(st.dark);
        pill.setCornerRadius(DIAM * s / 2f);
        cont.setBackground(new InsetDrawable(pill, (int) (210 * s), 0,
                Math.max(0, (int) (cw - 870 * s)), (int) (7f * s)));
        cont.setPadding(0, 0, 0, 0);
        st.pillCw = cw;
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
        ensurePill(st, s);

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
        float f = D / att.getWidth();
        att.setScaleX(f);
        att.setScaleY(f);
        att.setTranslationX(0f);
        att.setTranslationY(0f);
        Float attCy = null;
        try {
            float[] c = centerInView(view, att);
            attCy = c[1];
            att.setTranslationX(101.5f * s - c[0]);
            att.setTranslationY(-1.5f * s);
        } catch (Throwable e) {
            att.setTranslationX(101.5f * s - att.getWidth() / 2f - att.getLeft());
            att.setTranslationY(-1.5f * s);
        }

        // аватарка «от имени»: со скрепки внутрь «таблетки», остальное сдвигаем
        float shift = 0f;
        if (SENDER_AVATAR) {
            try {
                View sel = senderView(view, st);
                if (sel != null && sel.getVisibility() == View.VISIBLE
                        && sel.getWidth() > 0 && sel.getAlpha() > 0.01f) {
                    if (placeAvatar(view, sel, att, s, attCy)) {
                        shift = AV_SHIFT;
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        if (emo.getWidth() > 0) {
            emo.setTranslationX((291f + shift) * s - emo.getWidth() / 2f - emo.getLeft());
            emo.setTranslationY(-1.5f * s);
        }

        // колокольчик (канал) уезжает в правую часть таблетки
        float rightEdge = 848f;
        boolean bellShown = false;
        ImageView bell = st.bell;
        if (bell != null && !busy) {
            try {
                if (bell.getVisibility() == View.VISIBLE && bell.getWidth() > 0) {
                    bell.setScaleX(1f);
                    bell.setScaleY(1f);
                    bell.setTranslationX(0f);
                    bell.setTranslationY(0f);
                    float cyT = attCy != null ? attCy - 1.5f * s : centerInView(view, bell)[1];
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
                    float cyT = attCy != null ? attCy - 1.5f * s : centerInView(view, bot)[1];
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
            edit.setTranslationY(-5.5f * s);
            try {
                fitEdit(st, edit, s, rightEdge, 367f + shift);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        if (sc != null && avc != null && avc.getWidth() > 0) {
            float px = avc.getLeft() + avc.getWidth() / 2f;
            float py = avc.getTop() + avc.getHeight() / 2f;
            float fr = D / (120f * s);
            sc.setPivotX(px);
            sc.setPivotY(py);
            sc.setScaleX(fr);
            sc.setScaleY(fr);
            float off = 11.6f * s * fr;
            sc.setTranslationX(977.5f * s - (sc.getLeft() + px) - off);
            sc.setTranslationY(-1.5f * s);
            try {
                if (busy) {
                    if (st.avcBack != null && avc.getBackground() == st.avcBack) {
                        avc.setBackground(null);
                    }
                } else {
                    avcBacking(st, s);
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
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
        ensurePill(st, s);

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
        emo.setTranslationX(0f);
        emo.setTranslationY(0f);
        try {
            float[] c = centerInView(view, emo);
            emo.setTranslationX(101.5f * s - c[0]);
        } catch (Throwable e) {
            emo.setTranslationX(101.5f * s - emo.getWidth() / 2f - emo.getLeft());
        }
        emo.setTranslationY(-1.5f * s);

        // текст внутри «таблетки», без эмодзи слева
        if (edit != null && edit.getWidth() > 0) {
            edit.setTranslationX(262f * s - edit.getLeft());
            edit.setTranslationY(-5.5f * s);
            try {
                fitEdit(st, edit, s, 848f, 262f);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        // кнопки «галочка» и отправки: круг с центром 977.5
        View[] buttons = new View[]{
                (View) asType(field(view, "doneButton"), View.class), st.sc};
        for (int i = 0; i < buttons.length; i++) {
            View c = buttons[i];
            if (c == null) {
                continue;
            }
            try {
                if (c.getVisibility() != View.VISIBLE || c.getWidth() <= 0) {
                    continue;
                }
                float px = c.getWidth() - 60f * s;
                float py = c.getHeight() / 2f;
                float dd = c != st.sc ? DONE_DIAM : DIAM;
                float fr = dd * s / (120f * s);
                c.setPivotX(px);
                c.setPivotY(py);
                c.setScaleX(fr);
                c.setScaleY(fr);
                c.setTranslationX(977.5f * s - (c.getLeft() + px));
                c.setTranslationY(-1.5f * s);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
        st.noattActive = true;
    }

    private static void leaveNoAttach(ChatActivityEnterView view, State st) {
        st.noattActive = false;
        // «галочка» редактирования возвращается к родному виду
        View done = (View) asType(field(view, "doneButton"), View.class);
        if (done != null) {
            try {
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

    /**
     * Круглая подложка под кнопкой голосовых и видео: в чатах, где их нельзя отправлять,
     * родной круг не рисуется. В обычном состоянии наш круг чуть меньше родного.
     */
    private static void avcBacking(State st, float s) {
        FrameLayout avc = st.avc;
        if (avc == null || avc.getWidth() <= 0) {
            return;
        }
        boolean restricted = Math.abs(avc.getAlpha() - 0.5f) < 0.08f;
        String key = avc.getWidth() + "," + avc.getHeight() + "," + restricted;
        if (st.avcBack == null || !key.equals(st.avcKey)) {
            int tan;
            try {
                tan = Theme.getColor(Theme.key_chat_messagePanelSend);
            } catch (Throwable e) {
                tan = 0xFFEBBD88;
            }
            tan = (tan & 0xFFFFFF) | 0xFF000000;
            GradientDrawable oval = new GradientDrawable();
            oval.setShape(GradientDrawable.OVAL);
            oval.setColor(tan);
            float dd = restricted ? 120f * s : 116f * s;
            float shift = restricted ? 0f : 11.6f * s;
            int l = (int) (avc.getWidth() / 2f + shift - dd / 2f);
            int t = (int) ((avc.getHeight() - dd) / 2f);
            int r = (int) (avc.getWidth() - (l + dd));
            st.avcBack = new InsetDrawable(oval, l, t, r, t);
            st.avcKey = key;
        }
        if (avc.getBackground() != st.avcBack) {
            avc.setBackground(st.avcBack);
        }
        // InsetDrawable подставляет отступы как padding и сдвигает значок
        if (avc.getPaddingLeft() != 0 || avc.getPaddingTop() != 0
                || avc.getPaddingRight() != 0 || avc.getPaddingBottom() != 0) {
            avc.setPadding(0, 0, 0, 0);
        }
        float wantTx = restricted ? 11.6f * s : 0f;
        if (Math.abs(avc.getTranslationX() - wantTx) > 0.1f) {
            avc.setTranslationX(wantTx);
        }
    }
}
