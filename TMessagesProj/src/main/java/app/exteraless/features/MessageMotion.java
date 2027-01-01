package app.exteraless.features;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.graphics.Path;
import android.os.Build;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.ChatActivityEnterView;
import org.telegram.ui.Components.CubicBezierInterpolator;

import app.exteraless.appearance.MaterialMotion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.WeakHashMap;

/**
 * Плавные анимации появления сообщений: новых, при открытии чата и при прокрутке
 * (бывший плагин message_motion от @mishabotov).
 */
public final class MessageMotion {

    public static final String ENABLED = "message_motion";
    public static final String IN_STYLE = "mm_in_style";
    public static final String IN_SPEED = "mm_in_speed";
    public static final String OUT_STYLE = "mm_out_style";
    public static final String OUT_SPEED = "mm_out_speed";
    public static final String CASCADE = "mm_cascade";
    public static final String SCROLL_STYLE = "mm_scroll_style";
    public static final String SCROLL_SPEED = "mm_scroll_speed";

    public static final int OFF = 0, POP = 1, SMOOTH = 2, SLIDE = 3, FADE = 4, STYLE_COUNT = 5;
    public static final int SIDE_IN = 0, SIDE_OUT = 1, SIDE_SCROLL = 2;

    private static final String[] STYLE_KEYS = {IN_STYLE, OUT_STYLE, SCROLL_STYLE};
    private static final String[] SPEED_KEYS = {IN_SPEED, OUT_SPEED, SCROLL_SPEED};
    private static final int[] STYLE_DEFAULTS = {POP, POP, SMOOTH};
    private static final int[] SPEED_DEFAULTS = {1, 1, 0};
    private static final float[] FACTORS = {0.75f, 1.0f, 1.35f};

    private static final double SPRING_DAMPING = 0.55;
    private static final double SPRING_DECAY = 6.2;
    private static final int SPRING_POINTS = 64;

    private static final int CASCADE_STEP_MS = 35;
    private static final int CASCADE_MAX_DELAY_MS = 385;
    private static final int CASCADE_TIMEOUT_MS = 1200;

    private static final int K_SCALE_X = 0, K_SCALE_Y = 1, K_ALPHA = 2, K_OFFSET = 3, K_SHIFT = 4;

    private static final int MODE_NONE = 0, MODE_VOICE = 1, MODE_SWAP = 2;

    private static Interpolator spring;
    private static int mode = MODE_NONE;
    private static boolean nativeTransition;

    private static final WeakHashMap<View, Entry> live = new WeakHashMap<>();
    private static final WeakHashMap<ChatActivity, Tracker> trackers = new WeakHashMap<>();

    private MessageMotion() {
    }

    // ------------------------------------------------------------------ настройки
    public static boolean enabled() {
        return BuiltInFeatures.redesignsEnabled() && BuiltInFeatures.bool(ENABLED, false);
    }

    public static int style(int side) {
        int value = BuiltInFeatures.integer(STYLE_KEYS[side], STYLE_DEFAULTS[side]);
        return value >= 0 && value < STYLE_COUNT ? value : FADE;
    }

    public static int speed(int side) {
        int value = BuiltInFeatures.integer(SPEED_KEYS[side], SPEED_DEFAULTS[side]);
        return Math.max(0, Math.min(FACTORS.length - 1, value));
    }

    public static String styleKey(int side) {
        return STYLE_KEYS[side];
    }

    public static String speedKey(int side) {
        return SPEED_KEYS[side];
    }

    public static boolean cascadeEnabled() {
        return BuiltInFeatures.bool(CASCADE, true);
    }

    private static Interpolator spring() {
        if (spring == null) {
            final double omega = SPRING_DECAY / SPRING_DAMPING;
            final double damped = omega * Math.sqrt(1.0 - SPRING_DAMPING * SPRING_DAMPING);
            final double ratio = SPRING_DAMPING * omega / damped;
            Path path = new Path();
            path.moveTo(0f, 0f);
            for (int i = 1; i < SPRING_POINTS; i++) {
                double t = i / (double) SPRING_POINTS;
                double decay = Math.exp(-SPRING_DAMPING * omega * t);
                path.lineTo((float) t, (float) (1.0 - decay * (Math.cos(damped * t) + ratio * Math.sin(damped * t))));
            }
            path.lineTo(1f, 1f);
            spring = new PathInterpolator(path);
        }
        return spring;
    }

    private static MessageObject message(View view) {
        return view instanceof ChatMessageCell ? ((ChatMessageCell) view).getMessageObject() : null;
    }

    // ------------------------------------------------------------------ новые сообщения
    /** Начало ChatListItemAnimator.animateAddImpl(holder, addedItemsHeight). */
    public static void prepare(View itemView) {
        mode = MODE_NONE;
        nativeTransition = false;
        if (!enabled() || !MaterialMotion.enabled()) {
            return;
        }
        MessageObject message = message(itemView);
        if (message == null || !message.isOutOwner()) {
            return;
        }
        if (message.isVoice()) {
            mode = MODE_VOICE;
        } else if (style(SIDE_OUT) != OFF) {
            mode = MODE_SWAP;
        }
    }

    /**
     * Конец ChatActivityEnterView.canShowMessageTransition(): своё сообщение не «вылетает» из поля ввода,
     * а появляется выбранным эффектом. Голосовые летят как обычно.
     */
    public static boolean onCanShowMessageTransition(ChatActivityEnterView enterView, boolean result) {
        if (mode == MODE_NONE || !result) {
            return result;
        }
        if (mode == MODE_VOICE) {
            nativeTransition = true;
            return true;
        }
        enterView.startMessageTransition();
        return false;
    }

    /** Конец ChatListItemAnimator.animateAddImpl(holder, addedItemsHeight). */
    public static void entered(View itemView) {
        final boolean skip = nativeTransition;
        mode = MODE_NONE;
        nativeTransition = false;
        if (skip || !enabled()) {
            return;
        }
        MessageObject message = message(itemView);
        if (message == null) {
            return;
        }
        final boolean out = message.isOutOwner();
        final int side = out ? SIDE_OUT : SIDE_IN;
        play(itemView, style(side), speed(side), 0, out);
    }

    // ------------------------------------------------------------------ открытие и закрытие чата
    public static void opened(ChatActivity chat) {
        if (chat == null) return;
        RecyclerView list = chat.getChatListView();
        if (list == null || !enabled()) {
            closed(chat);
            return;
        }
        Tracker previous = trackers.get(chat);
        if (previous != null && previous.list == list) return;
        closed(chat);
        Tracker tracker = new Tracker(list);
        trackers.put(chat, tracker);
        list.addOnChildAttachStateChangeListener(tracker);
        if (cascadeEnabled() && MaterialMotion.enabled()) tracker.waiter = new Waiter(list);
    }

    public static void closed(ChatActivity chat) {
        if (chat == null) {
            return;
        }
        Tracker tracker = trackers.remove(chat);
        if (tracker != null) {
            tracker.release();
        }
    }

    private static final class Waiter implements ViewTreeObserver.OnPreDrawListener {
        private RecyclerView list;
        private final Runnable timeout = this::disarm;
        private ViewTreeObserver observer;

        Waiter(RecyclerView list) {
            this.list = list;
            observer = list.getViewTreeObserver();
            observer.addOnPreDrawListener(this);
            AndroidUtilities.runOnUIThread(timeout, CASCADE_TIMEOUT_MS);
        }

        @Override
        public boolean onPreDraw() {
            if (list == null) {
                return true;
            }
            try {
                if (!enabled() || !cascadeEnabled() || !MaterialMotion.enabled() || cascade(list)) {
                    disarm();
                }
            } catch (Throwable e) {
                disarm();
            }
            return true;
        }

        void disarm() {
            RecyclerView l = list;
            list = null;
            if (l == null) {
                return;
            }
            AndroidUtilities.cancelRunOnUIThread(timeout);
            // An observer created before attachment may have been merged into the window's observer.
            if (!observer.isAlive()) observer = l.getViewTreeObserver();
            if (observer.isAlive()) observer.removeOnPreDrawListener(this);
            observer = null;
        }
    }

    private static final class Tracker implements RecyclerView.OnChildAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
        private final RecyclerView list;
        private final HashSet<View> pending = new HashSet<>();
        private ViewTreeObserver observer;
        private Waiter waiter;

        Tracker(RecyclerView list) {
            this.list = list;
        }

        @Override
        public void onChildViewAttachedToWindow(View view) {
            if (!(view instanceof ChatMessageCell) || list.getScrollState() == RecyclerView.SCROLL_STATE_IDLE) {
                return;
            }
            if (!enabled() || style(SIDE_SCROLL) == OFF || !MaterialMotion.enabled()) {
                return;
            }
            pending.add(view);
            arm();
        }

        @Override
        public void onChildViewDetachedFromWindow(View view) {
            if (pending.remove(view) && pending.isEmpty()) disarm();
            if (live.containsKey(view)) {
                stop(view);
            }
        }

        @Override
        public boolean onPreDraw() {
            try {
                reveal();
            } catch (Throwable e) {
                pending.clear();
                disarm();
            }
            return true;
        }

        private void reveal() {
            if (!enabled() || !MaterialMotion.enabled()) {
                pending.clear();
                disarm();
                return;
            }
            final int height = list.getHeight();
            final boolean idle = list.getScrollState() == RecyclerView.SCROLL_STATE_IDLE;
            final int style = style(SIDE_SCROLL);
            final int speed = speed(SIDE_SCROLL);
            Iterator<View> it = pending.iterator();
            while (it.hasNext()) {
                View view = it.next();
                if (view.getBottom() > 0 && view.getTop() < height) {
                    it.remove();
                    MessageObject message = message(view);
                    if (message != null && view.getParent() == list && !live.containsKey(view)) {
                        play(view, style, speed, 0, message.isOutOwner());
                    }
                } else if (idle) {
                    it.remove();
                }
            }
            if (pending.isEmpty()) {
                disarm();
            }
        }

        void arm() {
            if (observer != null) {
                return;
            }
            observer = list.getViewTreeObserver();
            observer.addOnPreDrawListener(this);
        }

        void disarm() {
            ViewTreeObserver o = observer;
            observer = null;
            if (o == null) {
                return;
            }
            if (!o.isAlive()) o = list.getViewTreeObserver();
            if (o.isAlive()) o.removeOnPreDrawListener(this);
        }

        void release() {
            if (waiter != null) waiter.disarm();
            disarm();
            pending.clear();
            list.removeOnChildAttachStateChangeListener(this);
            for (int i = 0; i < list.getChildCount(); i++) stop(list.getChildAt(i));
        }
    }

    private static boolean cascade(RecyclerView list) {
        final int height = list.getHeight();
        ArrayList<ChatMessageCell> cells = new ArrayList<>();
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (!(child instanceof ChatMessageCell) || child.getVisibility() != View.VISIBLE) {
                continue;
            }
            if (child.getBottom() <= 0 || child.getTop() >= height) {
                continue;
            }
            if (((ChatMessageCell) child).getMessageObject() != null) {
                cells.add((ChatMessageCell) child);
            }
        }
        if (cells.isEmpty()) {
            return false;
        }
        Collections.sort(cells, (a, b) -> Integer.compare(b.getBottom(), a.getBottom()));
        // Keep the original wave duration, but include every visible message on dense screens.
        final int gaps = Math.max(1, cells.size() - 1);
        final long waveDelay = Math.min((long) gaps * CASCADE_STEP_MS, CASCADE_MAX_DELAY_MS);
        for (int i = 0; i < cells.size(); i++) {
            ChatMessageCell cell = cells.get(i);
            final boolean out = cell.getMessageObject().isOutOwner();
            final int side = out ? SIDE_OUT : SIDE_IN;
            play(cell, style(side), speed(side), waveDelay * i / gaps, out);
        }
        return true;
    }

    // ------------------------------------------------------------------ анимация
    private static final class Track {
        final int kind;
        final ObjectAnimator animator;
        final float start;

        Track(int kind, ObjectAnimator animator, float start) {
            this.kind = kind;
            this.animator = animator;
            this.start = start;
        }
    }

    private static final class Entry {
        AnimatorSet group;
        final ArrayList<Track> tracks = new ArrayList<>();
        boolean done;
    }

    private static void set(View view, int kind, float value) {
        switch (kind) {
            case K_SCALE_X:
                view.setScaleX(value);
                break;
            case K_SCALE_Y:
                view.setScaleY(value);
                break;
            case K_ALPHA:
                view.setAlpha(value);
                break;
            case K_OFFSET:
                ((ChatMessageCell) view).setAnimationOffsetX(value);
                break;
            default:
                view.setTranslationX(value);
                break;
        }
    }

    private static ObjectAnimator animator(View view, int kind, float from, float to) {
        switch (kind) {
            case K_SCALE_X:
                return ObjectAnimator.ofFloat(view, View.SCALE_X, from, to);
            case K_SCALE_Y:
                return ObjectAnimator.ofFloat(view, View.SCALE_Y, from, to);
            case K_ALPHA:
                return ObjectAnimator.ofFloat(view, View.ALPHA, from, to);
            case K_OFFSET: {
                ChatMessageCell cell = (ChatMessageCell) view;
                return ObjectAnimator.ofFloat(cell, cell.ANIMATION_OFFSET_X, from, to);
            }
            default:
                return ObjectAnimator.ofFloat(view, View.TRANSLATION_X, from, to);
        }
    }

    private static void settle(View view) {
        view.setAlpha(1f);
        view.setScaleX(1f);
        view.setScaleY(1f);
        if (view instanceof ChatMessageCell) {
            ((ChatMessageCell) view).setAnimationOffsetX(0f);
        } else {
            view.setTranslationX(0f);
        }
        if (Build.VERSION.SDK_INT >= 28) {
            view.resetPivot();
        }
        invalidateMessageLayers(view);
    }

    private static void invalidateMessageLayers(View view) {
        view.invalidate();
        if (view instanceof ChatMessageCell && view.getParent() instanceof View parent) {
            parent.invalidate();
        }
    }

    /** Проигрывает эффект на ячейке сообщения или на любом View (превью в настройках). */
    private static void play(View view, int style, int speed, long delay, boolean out, boolean preview) {
        stop(view);
        if (style == OFF || !(preview ? MaterialMotion.previewAllowed() : MaterialMotion.enabled())) {
            return;
        }
        final boolean cell = view instanceof ChatMessageCell;
        final int height = view.getHeight();
        float left, right, bottom;
        boolean middle;
        if (cell) {
            ChatMessageCell c = (ChatMessageCell) view;
            if (c.getTransitionParams().ignoreAlpha) {
                return;
            }
            if (c.getCurrentMessagesGroup() != null) {
                style = FADE;
            }
            left = c.getBackgroundDrawableLeft();
            right = c.getBackgroundDrawableRight();
            bottom = c.getBackgroundDrawableBottom();
            middle = c.drawBackgroundInParent();
        } else {
            left = 0;
            right = view.getWidth();
            bottom = height;
            middle = false;
        }
        if (right <= left) {
            left = 0;
            right = view.getWidth();
        }
        final float width = Math.max(1f, right - left);
        final float pivotY = middle || bottom <= 0 ? height / 2f : bottom;
        final float factor = speed >= 0 && speed < FACTORS.length ? FACTORS[speed] : 1f;
        final Interpolator ease = CubicBezierInterpolator.EASE_OUT;
        final Interpolator quint = CubicBezierInterpolator.EASE_OUT_QUINT;

        // kind, from, to, длительность, интерполятор
        final ArrayList<Object[]> tracks = new ArrayList<>();
        if (style == POP) {
            view.setPivotX(out ? right : left);
            view.setPivotY(pivotY);
            tracks.add(new Object[]{K_SCALE_X, 0.55f, 1f, 420, spring()});
            tracks.add(new Object[]{K_SCALE_Y, 0.55f, 1f, 420, spring()});
            tracks.add(new Object[]{K_ALPHA, 0f, 1f, 160, ease});
        } else if (style == SMOOTH) {
            view.setPivotX(left + width / 2f);
            view.setPivotY(pivotY);
            tracks.add(new Object[]{K_SCALE_X, 0.92f, 1f, 320, quint});
            tracks.add(new Object[]{K_SCALE_Y, 0.92f, 1f, 320, quint});
            tracks.add(new Object[]{K_ALPHA, 0f, 1f, 240, ease});
        } else if (style == SLIDE) {
            final float shift = Math.min(AndroidUtilities.dp(48), width * 0.35f);
            tracks.add(new Object[]{cell ? K_OFFSET : K_SHIFT, out ? shift : -shift, 0f, 340, quint});
            tracks.add(new Object[]{K_ALPHA, 0f, 1f, 200, ease});
        } else {
            tracks.add(new Object[]{K_ALPHA, 0f, 1f, 260, ease});
        }

        final Entry entry = new Entry();
        ArrayList<Animator> animators = new ArrayList<>();
        for (Object[] t : tracks) {
            final int kind = (Integer) t[0];
            final float from = (Float) t[1];
            final float to = (Float) t[2];
            final int duration = (Integer) t[3];
            set(view, kind, from);
            ObjectAnimator a = animator(view, kind, from, to);
            a.setDuration((long) (duration * factor));
            a.setInterpolator((Interpolator) t[4]);
            if (cell) a.addUpdateListener(animation -> invalidateMessageLayers(view));
            entry.tracks.add(new Track(kind, a, from));
            animators.add(a);
        }
        AnimatorSet group = new AnimatorSet();
        group.playTogether(animators);
        group.setStartDelay(delay);
        group.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (entry.done) {
                    return;
                }
                entry.done = true;
                if (live.get(view) == entry) {
                    live.remove(view);
                    settle(view);
                }
            }
        });
        entry.group = group;
        live.put(view, entry);
        invalidateMessageLayers(view);
        group.start();
    }

    public static void play(View view, int style, int speed, long delay, boolean out) {
        play(view, style, speed, delay, out, false);
    }

    /** Demo views only: use the real renderer and staged choices, without changing preferences. */
    public static void playPreview(View view, int style, int speed, long delay, boolean out) {
        if (!(view instanceof ChatMessageCell)) play(view, style, speed, delay, out, true);
    }

    public static void stop(View view) {
        Entry entry = live.remove(view);
        if (entry == null) {
            return;
        }
        entry.done = true;
        try {
            entry.group.cancel();
        } finally {
            settle(view);
        }
    }

    /**
     * Аниматор списка сбрасывает масштаб и прозрачность ячейки (restoreTransitionParams):
     * возвращаем текущие значения нашей анимации, чтобы она не дёргалась.
     */
    public static void resume(View view) {
        if (live.isEmpty()) {
            return;
        }
        Entry entry = live.get(view);
        if (entry == null) {
            return;
        }
        if (view.getParent() == null) {
            stop(view);
            return;
        }
        for (Track track : entry.tracks) {
            Object value = track.animator.getAnimatedValue();
            set(view, track.kind, value instanceof Float ? (Float) value : track.start);
        }
    }

    public static void resumeAll() {
        if (live.isEmpty()) {
            return;
        }
        for (View view : new ArrayList<>(live.keySet())) {
            if (view != null) {
                resume(view);
            }
        }
    }
}
