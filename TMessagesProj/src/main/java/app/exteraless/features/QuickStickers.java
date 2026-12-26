package app.exteraless.features;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MediaDataController;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.ChatActivityEnterView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.WeakHashMap;

/**
 * Долгое нажатие на кнопку стикеров раскрывает веер из избранных и недавних стикеров:
 * проведи пальцем, у края веер листается, отпусти, чтобы отправить
 * (бывший плагин quick_stickers от @LuPlugins).
 */
public final class QuickStickers {

    public static final String ENABLED = "quick_stickers";
    /** 0 нет, 1 у каждого стикера, 2 общая. */
    public static final String BACKING_MODE = "qs_backing_mode";
    /** 0 медленно, 1 средне, 2 быстро, 3 очень быстро. */
    public static final String SPEED = "qs_speed";

    private static final double X_STIFFNESS = 320.0;
    private static final double X_DAMPING = 0.88;
    private static final double Y_STIFFNESS = 500.0;
    private static final double Y_DAMPING = 0.60;
    private static final double BIRTH_SCALE = 0.42;
    private static final double STAGGER = 0.028;
    private static final double Y_OVERSHOOT_STEP = 0.06;
    private static final long LONG_PRESS_MS = 280;
    private static final int COUNT = 5;
    private static final int MAX_TOTAL = 300;
    private static final double EDGE_ZONE = 64.0;
    private static final double[] SPEEDS = {400.0, 720.0, 1100.0, 1600.0};

    private static final int PHASE_IN = 0, PHASE_FOLD = 1, PHASE_PICK = 2;

    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static Runnable pending;
    private static WeakReference<ChatActivity> pendingChat;
    private static final WeakHashMap<ChatActivity, Boolean> blockedGestures = new WeakHashMap<>();
    private static final WeakHashMap<Activity, Boolean> blockedActivities = new WeakHashMap<>();
    private static float downX, downY;
    private static Fan fan;

    private QuickStickers() {
    }

    public static boolean enabled() {
        return BuiltInFeatures.bool(ENABLED, false);
    }

    public static int backingMode() {
        return Math.max(0, Math.min(2, BuiltInFeatures.integer(BACKING_MODE, 1)));
    }

    public static int speed() {
        return Math.max(0, Math.min(SPEEDS.length - 1, BuiltInFeatures.integer(SPEED, 1)));
    }

    private static double clamp(double x, double lo, double hi) {
        return Math.max(lo, Math.min(hi, x));
    }

    private static double clamp(double x) {
        return clamp(x, 0.0, 1.0);
    }

    private static double spring(double t, double stiffness, double zeta) {
        if (t <= 0) {
            return 0.0;
        }
        final double w0 = Math.sqrt(stiffness);
        if (zeta < 1.0) {
            final double wd = w0 * Math.sqrt(1.0 - zeta * zeta);
            return 1.0 - Math.exp(-zeta * w0 * t) * (Math.cos(wd * t) + zeta * w0 / wd * Math.sin(wd * t));
        }
        return 1.0 - Math.exp(-w0 * t) * (1.0 + w0 * t);
    }

    private static double now() {
        return SystemClock.uptimeMillis() / 1000.0;
    }

    // ------------------------------------------------------------------ подключение к кнопке
    /** ChatActivity.onResume: вешаем долгое нажатие на кнопку стикеров. */
    public static void attach(ChatActivity chat) {
        if (chat == null) {
            return;
        }
        ChatActivityEnterView enter = chat.getChatActivityEnterView();
        if (enter == null) {
            return;
        }
        View button = enter.getEmojiButton();
        if (button == null) {
            return;
        }
        if (!enabled()) {
            if (attached.remove(button) != null) {
                button.setOnTouchListener(null);
            }
            return;
        }
        preload(chat.getCurrentAccount());
        button.setOnTouchListener(new Touch(chat));
        attached.put(button, Boolean.TRUE);
    }

    /** Кнопки, на которые повешен наш обработчик. */
    private static final WeakHashMap<View, Boolean> attached = new WeakHashMap<>();

    private static final class Touch implements View.OnTouchListener {
        private final WeakReference<ChatActivity> chatRef;

        Touch(ChatActivity chat) {
            chatRef = new WeakReference<>(chat);
        }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            final int a = e.getActionMasked();
            // The fan sends on release, so a second pointer must cancel the gesture.
            final boolean cancelled = a == MotionEvent.ACTION_CANCEL
                    || a == MotionEvent.ACTION_POINTER_DOWN || a == MotionEvent.ACTION_POINTER_UP;
            final Fan f = fan;
            if (f != null && f.phase == PHASE_IN && f.source == v) {
                try {
                    if (a == MotionEvent.ACTION_MOVE) {
                        move(e);
                    } else if (a == MotionEvent.ACTION_UP) {
                        finish(e, true);
                    } else if (cancelled) {
                        finish(e, false);
                    }
                } catch (Throwable t) {
                    close();
                }
                return true;
            }
            if (!enabled()) {
                return false;
            }
            if (a == MotionEvent.ACTION_DOWN) {
                final ChatActivity chat = chatRef.get();
                // A split child ACTION_DOWN can belong to the second pointer in the root stream.
                if (chat == null || isBlocked(chat)) {
                    return false;
                }
                cancelPending();
                pendingChat = chatRef;
                downX = e.getRawX();
                downY = e.getRawY();
                pending = () -> {
                    pending = null;
                    pendingChat = null;
                    try {
                        final ChatActivity target = chatRef.get();
                        if (target != null && !isBlocked(target)) {
                            begin(target, v);
                        }
                    } catch (Throwable t) {
                        close();
                    }
                };
                handler.postDelayed(pending, LONG_PRESS_MS);
            } else if (a == MotionEvent.ACTION_MOVE) {
                if (pending != null) {
                    final float slop = 10f * AndroidUtilities.density;
                    if (Math.abs(e.getRawX() - downX) + Math.abs(e.getRawY() - downY) > slop) {
                        cancelPending();
                    }
                }
            } else if (a == MotionEvent.ACTION_UP || cancelled) {
                cancelPending();
            }
            return false;
        }
    }

    /** Observe the complete chat gesture before ViewGroup splits pointers between children. */
    private static boolean isBlocked(ChatActivity chat) {
        return blockedGestures.containsKey(chat) || blockedActivities.containsKey(chat.getParentActivity());
    }

    /** Activity-level observation also catches split panes where the first finger is outside the chat. */
    public static void onActivityTouchEvent(Activity activity, MotionEvent e) {
        final int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            blockedActivities.remove(activity);
        }
        if (!isMultiPointerOrCancel(e)) {
            return;
        }
        if (!enabled() && pendingChat == null && fan == null) {
            return;
        }
        blockedActivities.put(activity, Boolean.TRUE);
        final ChatActivity owner = pendingChat == null ? null : pendingChat.get();
        if (owner != null && owner.getParentActivity() == activity) {
            cancelPending();
        }
        final Fan f = fan;
        if (f != null && f.activity == activity && f.phase == PHASE_IN) {
            try {
                finish(e, false);
            } catch (Throwable t) {
                close();
            }
        }
    }

    private static boolean isMultiPointerOrCancel(MotionEvent e) {
        final int action = e.getActionMasked();
        return action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN
                || action == MotionEvent.ACTION_POINTER_UP || e.getPointerCount() > 1;
    }

    public static void onChatTouchEvent(ChatActivity chat, MotionEvent e) {
        final int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            blockedGestures.remove(chat);
        }
        if (!isMultiPointerOrCancel(e)) {
            return;
        }
        blockedGestures.put(chat, Boolean.TRUE);
        if (pendingChat != null && pendingChat.get() == chat) {
            cancelPending();
        }
        final Fan f = fan;
        if (f != null && f.chat == chat && f.phase == PHASE_IN) {
            try {
                finish(e, false);
            } catch (Throwable t) {
                close();
            }
        }
        // Keep the stream blocked until the next real root ACTION_DOWN.
    }

    private static void cancelPending() {
        pendingChat = null;
        if (pending != null) {
            handler.removeCallbacks(pending);
            pending = null;
        }
    }

    // ------------------------------------------------------------------ стикеры
    private static void preload(int account) {
        MediaDataController controller = MediaDataController.getInstance(account);
        for (int kind : new int[]{MediaDataController.TYPE_FAVE, MediaDataController.TYPE_IMAGE}) {
            try {
                ArrayList<TLRPC.Document> list = controller.getRecentStickersNoCopy(kind);
                if (list == null || list.isEmpty()) {
                    controller.loadRecents(kind, false, true, false);
                }
            } catch (Throwable ignore) {
            }
        }
    }

    /** Сначала избранные, потом недавние, без повторов. */
    private static ArrayList<TLRPC.Document> loadDocs(int account) {
        MediaDataController controller = MediaDataController.getInstance(account);
        ArrayList<TLRPC.Document> docs = new ArrayList<>();
        HashSet<Long> seen = new HashSet<>();
        for (int kind : new int[]{MediaDataController.TYPE_FAVE, MediaDataController.TYPE_IMAGE}) {
            ArrayList<TLRPC.Document> list = controller.getRecentStickersNoCopy(kind);
            if (list == null) {
                continue;
            }
            for (int i = 0; i < list.size(); i++) {
                TLRPC.Document d = list.get(i);
                if (d == null || !seen.add(d.id)) {
                    continue;
                }
                docs.add(d);
                if (docs.size() >= MAX_TOTAL) {
                    return docs;
                }
            }
        }
        return docs;
    }

    private static double ratio(TLRPC.Document doc) {
        try {
            for (int i = 0; i < doc.attributes.size(); i++) {
                TLRPC.DocumentAttribute a = doc.attributes.get(i);
                if ((a instanceof TLRPC.TL_documentAttributeImageSize || a instanceof TLRPC.TL_documentAttributeVideo)
                        && a.w > 0 && a.h > 0) {
                    return (double) a.w / (double) a.h;
                }
            }
        } catch (Throwable ignore) {
        }
        return 1.0;
    }

    // ------------------------------------------------------------------ веер
    private static final class Card {
        View view;
        final TLRPC.Document doc;
        final double w, h, dx, dy;
        double cx, cy, sc = 1.0, al, hl = 1.0, ha = 1.0, fx, fy, fs = 1.0, fa = 1.0, pad, radius;
        boolean hasLast;
        double lx, ly, ls, la;

        Card(TLRPC.Document doc, double left, double top, double w, double h) {
            this.doc = doc;
            this.w = w;
            this.h = h;
            this.dx = left + w / 2.0;
            this.dy = top + h / 2.0;
        }

        void apply() {
            View v = view;
            if (v == null) {
                return;
            }
            final double x = Math.round(cx * 10.0) / 10.0;
            final double y = Math.round(cy * 10.0) / 10.0;
            final double s = Math.round(sc * 1000.0) / 1000.0;
            final double a = Math.round(clamp(al) * 1000.0) / 1000.0;
            if (hasLast && x == lx && y == ly && s == ls && a == la) {
                return;
            }
            hasLast = true;
            lx = x;
            ly = y;
            ls = s;
            la = a;
            v.setTranslationX((float) (cx - w / 2.0));
            v.setTranslationY((float) (cy - h / 2.0));
            v.setScaleX((float) sc);
            v.setScaleY((float) sc);
            v.setAlpha((float) a);
            v.setVisibility(a > 0.01 ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private static final class Fan {
        FrameLayout overlay;
        View dim;
        ViewGroup decor;
        Activity activity;
        ChatActivity chat;
        View source;
        int mode;
        int color;
        float elevation;
        Card panel;
        double pl, pr;
        ArrayList<Card> cards;
        double[] dxs;
        double maxW;
        final HashSet<Integer> live = new HashSet<>();
        double density, width, sx, sy, ox, oy, sl, sr, maxScroll, scroll, vel, speed, px, py;
        int hi = -1, sel = -1;
        int phase = PHASE_IN;
        double t0, tf, last, tx, ty, ts = 1.0;
        ValueAnimator anim;
    }

    private static void begin(ChatActivity chat, View v) {
        if (fan != null || chat == null || !enabled() || !v.isAttachedToWindow() || !v.isShown()) {
            return;
        }
        final Activity activity = chat.getParentActivity();
        if (activity == null) {
            return;
        }
        final int account = chat.getCurrentAccount();
        final ArrayList<TLRPC.Document> docs = loadDocs(account);
        if (docs.isEmpty()) {
            preload(account);
            return;
        }

        final double density = activity.getResources().getDisplayMetrics().density;
        final ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        final int[] decorLoc = new int[2];
        final int[] viewLoc = new int[2];
        decor.getLocationOnScreen(decorLoc);
        v.getLocationOnScreen(viewLoc);
        final double width = decor.getWidth();
        final double sx = viewLoc[0] - decorLoc[0] + v.getWidth() / 2.0;
        final double sy = viewLoc[1] - decorLoc[1] + v.getHeight() / 2.0;
        final double sourceTop = viewLoc[1] - decorLoc[1];
        final double topInset = AndroidUtilities.statusBarHeight;

        final int mode = backingMode();
        final double pad = mode == 1 ? 8.0 * density : 0.0;
        final double margin = (mode == 2 ? 16.0 : 8.0) * density;
        final double maxEdge = 80.0 * density;
        final double spacing = 5.0 * density;
        final int n = docs.size();
        final double[] sw = new double[n];
        final double[] sh = new double[n];
        for (int i = 0; i < n; i++) {
            final double r = Math.max(0.2, ratio(docs.get(i)));
            final double w = r >= 1 ? maxEdge : maxEdge * r;
            final double h = r >= 1 ? maxEdge / r : maxEdge;
            sw[i] = w + 2.0 * pad;
            sh[i] = h + 2.0 * pad;
        }
        final int visible = Math.min(n, COUNT);
        final double available = width - 2.0 * margin - spacing * (visible - 1);
        double unscaled = 0;
        for (int i = 0; i < visible; i++) {
            unscaled += sw[i];
        }
        final double k = Math.min(1.0, available / Math.max(1.0, unscaled));
        double strip = spacing * (visible - 1);
        double content = spacing * (n - 1);
        double maxH = 0;
        for (int i = 0; i < n; i++) {
            sw[i] *= k;
            sh[i] *= k;
            if (i < visible) {
                strip += sw[i];
            }
            content += sw[i];
            maxH = Math.max(maxH, sh[i]);
        }
        final double lastW = sw[visible - 1];
        final double x = Math.max(margin, Math.min(sx - strip + lastW / 2.0, width - margin - strip));
        final double y = Math.max(topInset + 8.0 * density, sourceTop - 16.0 * density - maxH);

        final FrameLayout overlay = new FrameLayout(activity);
        overlay.setClipChildren(false);
        final View dim = new View(activity);
        dim.setBackgroundColor(0x0A000000);
        dim.setAlpha(0f);
        overlay.addView(dim, new FrameLayout.LayoutParams(-1, -1));

        final ArrayList<Card> cards = new ArrayList<>(n);
        double nextX = x;
        double maxW = 0;
        for (int i = 0; i < n; i++) {
            Card card = new Card(docs.get(i), nextX, y + (maxH - sh[i]) / 2.0, sw[i], sh[i]);
            card.pad = pad * k;
            card.radius = 20.0 * density * k;
            nextX += sw[i] + spacing;
            card.cx = sx;
            card.cy = sy;
            card.sc = BIRTH_SCALE;
            cards.add(card);
            maxW = Math.max(maxW, sw[i]);
        }

        decor.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

        final Fan f = new Fan();
        f.overlay = overlay;
        f.dim = dim;
        f.decor = decor;
        f.activity = activity;
        f.chat = chat;
        f.mode = mode;
        f.color = Theme.getColor(Theme.key_chat_messagePanelBackground, chat.getResourceProvider());
        f.elevation = (float) (2.0 * density);
        f.pl = x - 8.0 * density;
        f.pr = x + strip + 8.0 * density;
        f.cards = cards;
        f.dxs = new double[n];
        for (int i = 0; i < n; i++) {
            f.dxs[i] = cards.get(i).dx;
        }
        f.maxW = maxW;
        f.source = v;
        f.density = density;
        f.width = width;
        f.sx = sx;
        f.sy = sy;
        f.ox = decorLoc[0];
        f.oy = decorLoc[1];
        f.sl = x;
        f.sr = x + strip;
        f.maxScroll = Math.max(0.0, content - strip);
        f.speed = SPEEDS[speed()];
        f.px = downX - f.ox;
        f.py = downY - f.oy;
        f.t0 = now();
        f.last = f.t0;
        fan = f;

        if (mode == 2) {
            final View panelView = new View(activity);
            final GradientDrawable background = new GradientDrawable();
            background.setColor(f.color);
            background.setCornerRadius((float) (24.0 * density));
            panelView.setBackground(background);
            panelView.setElevation(f.elevation);
            final double pw = strip + 16.0 * density;
            final double ph = maxH + 16.0 * density;
            overlay.addView(panelView, 1, new FrameLayout.LayoutParams((int) pw, (int) ph));
            final Card panel = new Card(null, x - 8.0 * density, y - 8.0 * density, pw, ph);
            panel.view = panelView;
            panel.cx = sx;
            panel.cy = sy;
            panel.sc = BIRTH_SCALE;
            panel.apply();
            f.panel = panel;
        }

        for (int i = 0; i < visible; i++) {
            realize(cards.get(i));
            f.live.add(i);
            cards.get(i).apply();
        }

        final long t = SystemClock.uptimeMillis();
        final MotionEvent cancel = MotionEvent.obtain(t, t, MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
        v.onTouchEvent(cancel);
        cancel.recycle();
        final ViewParent parent = v.getParent();
        if (parent != null) {
            parent.requestDisallowInterceptTouchEvent(true);
        }
        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);

        f.anim = ValueAnimator.ofFloat(0f, 1f);
        f.anim.setDuration(600000);
        f.anim.setInterpolator(new LinearInterpolator());
        f.anim.addUpdateListener(animation -> render());
        f.anim.start();
    }

    private static void realize(Card c) {
        final Fan f = fan;
        final BackupImageView image = new BackupImageView(f.activity);
        final View view;
        if (f.mode == 1) {
            final FrameLayout frame = new FrameLayout(f.activity);
            final GradientDrawable background = new GradientDrawable();
            background.setColor(f.color);
            background.setCornerRadius((float) c.radius);
            frame.setBackground(background);
            frame.setElevation(f.elevation);
            frame.addView(image, new FrameLayout.LayoutParams((int) (c.w - 2.0 * c.pad), (int) (c.h - 2.0 * c.pad), Gravity.CENTER));
            view = frame;
        } else {
            view = image;
            if (f.mode == 2) {
                view.setElevation(f.elevation * 2f);
            }
        }
        f.overlay.addView(view, new FrameLayout.LayoutParams((int) c.w, (int) c.h));
        c.view = view;
        c.hasLast = false;
        final ImageReceiver receiver = image.getImageReceiver();
        receiver.setAspectFit(true);
        final ImageLocation location = ImageLocation.getForDocument(c.doc);
        final TLRPC.PhotoSize thumb = FileLoader.getClosestPhotoSizeWithSize(c.doc.thumbs, 90);
        final ImageLocation thumbLocation = thumb != null ? ImageLocation.getForDocument(thumb, c.doc) : null;
        receiver.setImage(location, "80_80", thumbLocation, "80_80", 0, null, c.doc, 1);
    }

    private static void release(Card c) {
        try {
            fan.overlay.removeView(c.view);
        } catch (Throwable ignore) {
        }
        c.view = null;
        c.hasLast = false;
    }

    /** Первая карточка, чей центр не левее value (как bisect_left). */
    private static int lowerBound(double[] a, double value) {
        int lo = 0, hi = a.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (a[mid] < value) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    /** Как bisect_right. */
    private static int upperBound(double[] a, double value) {
        int lo = 0, hi = a.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (a[mid] <= value) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    private static int hit(double x, double y) {
        final Fan f = fan;
        final double slop = 12.0 * f.density;
        final int n = f.cards.size();
        int i = lowerBound(f.dxs, f.scroll + f.sl - slop);
        final double limit = f.scroll + f.sr + slop;
        while (i < n) {
            Card c = f.cards.get(i);
            if (c.dx > limit) {
                break;
            }
            final double left = c.dx - f.scroll - c.w / 2.0;
            final double top = c.dy - c.h / 2.0;
            if (left - slop <= x && x <= left + c.w + slop && top - slop * 2 <= y && y <= top + c.h + slop * 2) {
                return i;
            }
            i++;
        }
        return -1;
    }

    private static void move(MotionEvent e) {
        fan.px = e.getRawX() - fan.ox;
        fan.py = e.getRawY() - fan.oy;
    }

    private static void finish(MotionEvent e, boolean ok) {
        final Fan f = fan;
        move(e);
        final int idx = ok ? hit(f.px, f.py) : -1;
        ArrayList<Card> snapped = new ArrayList<>();
        for (int i : f.live) {
            snapped.add(f.cards.get(i));
        }
        if (f.panel != null) {
            snapped.add(f.panel);
        }
        for (Card c : snapped) {
            c.fx = c.cx;
            c.fy = c.cy;
            c.fs = c.sc;
            c.fa = c.al;
        }
        f.tf = now();
        if (idx >= 0 && f.live.contains(idx)) {
            f.sel = idx;
            final Card c = f.cards.get(idx);
            f.ts = (150.0 * f.density) / Math.max(c.w, c.h);
            f.tx = f.width - 16.0 * f.density - c.w * f.ts / 2.0;
            f.ty = f.sy - 28.0 * f.density - c.h * f.ts / 2.0;
            if (c.view != null) {
                c.view.bringToFront();
            }
            f.phase = PHASE_PICK;
            send(f.chat, c.doc);
        } else {
            f.phase = PHASE_FOLD;
        }
    }

    /** Отправка как из панели стикеров: с ответом, темой, медленным режимом и платными сообщениями. */
    private static void send(ChatActivity chat, TLRPC.Document doc) {
        if (chat == null || doc == null) {
            return;
        }
        ChatActivityEnterView enter = chat.getChatActivityEnterView();
        if (enter == null) {
            return;
        }
        try {
            enter.onStickerSelected(doc, null, null, null, false, true, 0, 0);
        } catch (Throwable ignore) {
        }
    }

    public static void close() {
        cancelPending();
        final Fan f = fan;
        fan = null;
        if (f == null) {
            return;
        }
        if (f.source != null && f.source.getParent() != null) {
            f.source.getParent().requestDisallowInterceptTouchEvent(false);
        }
        try {
            if (f.anim != null) {
                f.anim.removeAllUpdateListeners();
                f.anim.cancel();
            }
        } catch (Throwable ignore) {
        }
        try {
            f.overlay.removeAllViews();
            f.decor.removeView(f.overlay);
        } catch (Throwable ignore) {
        }
        f.cards.clear();
        f.live.clear();
    }

    private static void updateScroll(double dt) {
        final Fan f = fan;
        final double zone = EDGE_ZONE * f.density;
        final double x = f.px;
        double k;
        if (x > f.sr - zone) {
            k = clamp((x - (f.sr - zone)) / zone, 0.0, 1.5);
        } else if (x < f.sl + zone) {
            k = -clamp(((f.sl + zone) - x) / zone, 0.0, 1.5);
        } else {
            k = 0.0;
        }
        f.vel += (k * f.speed * f.density - f.vel) * Math.min(1.0, dt * 10.0);
        f.scroll = clamp(f.scroll + f.vel * dt, 0.0, f.maxScroll);
    }

    private static double edge(Card c) {
        final Fan f = fan;
        if (f.mode == 2) {
            final double over = Math.max(f.pl - (c.cx - c.w / 2.0), (c.cx + c.w / 2.0) - f.pr);
            return over > 0 ? clamp(1.0 - over / (c.w * 0.6)) : 1.0;
        }
        if (c.cx < f.sl) {
            return clamp(1.0 - (f.sl - c.cx) / (c.w * 0.8));
        }
        if (c.cx > f.sr) {
            return clamp(1.0 - (c.cx - f.sr) / (c.w * 0.8));
        }
        return 1.0;
    }

    private static void render() {
        try {
            step();
        } catch (Throwable t) {
            close();
        }
    }

    private static void step() {
        final Fan f = fan;
        if (f == null) {
            return;
        }
        final double now = now();
        final double dt = Math.min(0.05, now - f.last);
        f.last = now;
        final ArrayList<Card> cards = f.cards;

        if (f.phase == PHASE_IN) {
            final double t = now - f.t0;
            f.dim.setAlpha((float) clamp(t / 0.12));
            updateScroll(dt);
            final int idx = hit(f.px, f.py);
            if (idx != f.hi) {
                if (idx >= 0) {
                    f.source.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                f.hi = idx;
            }
            if (f.panel != null) {
                final Card c = f.panel;
                final double ps = spring(t, X_STIFFNESS, X_DAMPING);
                final double py = spring(t, Y_STIFFNESS, Y_DAMPING);
                c.cx = f.sx + (c.dx - f.sx) * ps;
                c.cy = f.sy + (c.dy - f.sy) * py;
                c.sc = BIRTH_SCALE + (1.0 - BIRTH_SCALE) * ps;
                c.al = clamp(t / 0.15);
                c.apply();
            }
            final double reach = 2.5 * f.maxW;
            final int lo = lowerBound(f.dxs, f.scroll + f.sl - reach);
            final int hi = upperBound(f.dxs, f.scroll + f.sr + reach);
            for (Integer i : new ArrayList<>(f.live)) {
                if (i >= COUNT && (i < lo || i >= hi)) {
                    release(cards.get(i));
                    f.live.remove(i);
                }
            }
            for (int i = lo; i < hi; i++) {
                if (!f.live.contains(i)) {
                    realize(cards.get(i));
                    f.live.add(i);
                }
            }
            for (int i : f.live) {
                final Card c = cards.get(i);
                final double targetX = c.dx - f.scroll;
                final double ti;
                final double ps;
                if (i < COUNT) {
                    ti = t - i * STAGGER;
                    ps = spring(ti, X_STIFFNESS, X_DAMPING);
                    final double py = spring(ti, Y_STIFFNESS, Math.max(0.2, Y_DAMPING - i * Y_OVERSHOOT_STEP));
                    c.cx = f.sx + (targetX - f.sx) * ps;
                    c.cy = f.sy + (c.dy - f.sy) * py;
                } else {
                    ti = t;
                    ps = 1.0;
                    c.cx = targetX;
                    c.cy = c.dy;
                }
                c.hl += ((f.hi == i ? 1.18 : 1.0) - c.hl) * Math.min(1.0, dt * 16.0);
                c.sc = (BIRTH_SCALE + (1.0 - BIRTH_SCALE) * ps) * c.hl;
                c.ha += (((f.hi < 0 || f.hi == i) ? 1.0 : 0.8) - c.ha) * Math.min(1.0, dt * 16.0);
                c.al = clamp(ti / 0.15) * c.ha * edge(c);
                c.apply();
            }
            return;
        }

        final double t = now - f.tf;
        f.dim.setAlpha((float) (1.0 - clamp(t / 0.18)));

        if (f.phase == PHASE_FOLD) {
            if (f.panel != null) {
                final Card c = f.panel;
                final double ti = t - (COUNT - 1) * STAGGER;
                final double px = spring(ti, Y_STIFFNESS, Y_DAMPING);
                final double py = spring(ti, X_STIFFNESS, X_DAMPING);
                c.cx = c.fx + (f.sx - c.fx) * px;
                c.cy = c.fy + (f.sy - c.fy) * py;
                c.sc = c.fs + (BIRTH_SCALE - c.fs) * py;
                c.al = c.fa * (1.0 - clamp(ti / 0.10));
                c.apply();
            }
            for (int i : f.live) {
                final Card c = cards.get(i);
                final int j = Math.min(i, COUNT - 1);
                final double ti = t - (COUNT - 1 - j) * STAGGER;
                final double px = spring(ti, Y_STIFFNESS, Math.max(0.2, Y_DAMPING - j * Y_OVERSHOOT_STEP));
                final double py = spring(ti, X_STIFFNESS, X_DAMPING);
                c.cx = c.fx + (f.sx - c.fx) * px;
                c.cy = c.fy + (f.sy - c.fy) * py;
                c.sc = c.fs + (BIRTH_SCALE - c.fs) * py;
                c.al = c.fa * (1.0 - clamp(ti / 0.10));
                c.apply();
            }
            if (t > 0.55) {
                close();
            }
            return;
        }

        final double q = clamp(t / 0.12);
        if (f.panel != null) {
            final Card c = f.panel;
            c.sc = c.fs * (1.0 - 0.05 * q);
            c.al = c.fa * (1.0 - q);
            c.apply();
        }
        for (int i : f.live) {
            final Card c = cards.get(i);
            if (i == f.sel) {
                final double p = spring(t, 500.0, 0.82);
                c.cx = c.fx + (f.tx - c.fx) * p;
                c.cy = c.fy + (f.ty - c.fy) * p;
                c.sc = c.fs + (f.ts - c.fs) * p;
                c.al = c.fa * (1.0 - clamp((t - 0.30) / 0.12));
            } else {
                c.sc = c.fs * (1.0 - 0.2 * q);
                c.al = c.fa * (1.0 - q);
            }
            c.apply();
        }
        if (t > 0.46) {
            close();
        }
    }
}
