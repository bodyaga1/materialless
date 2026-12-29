package app.exteraless.badges;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.AnimatedEmojiDrawable;

/**
 * До трёх бейджей в чатах и до четырёх печатей в профиле в одну строку. Рисуется как один Drawable, поэтому подходит везде,
 * где справа от имени стоит один значок: шапка профиля и шапка чата.
 */
public class MultiBadgeDrawable extends Drawable {

    public static final int MAX = BadgesRepository.MAX_BADGES;

    public static final int PROFILE_MAX = BadgesRepository.MAX_PROFILE_SEALS;

    private final AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable[] items;
    private final View parent;
    private final int size;
    private final int gap;
    private int count;
    private boolean attached;
    private int pressedIndex = -1;
    private float downX, downY;
    private boolean tracking;

    public interface Tap { void onBadge(int index); }

    public void cancelTap() {
        tracking = false;
        pressedIndex = -1;
    }

    /** Keep a drag off the row from opening the profile or selecting a neighbouring badge. */
    public boolean handleTouch(MotionEvent event, float x, float y, Tap tap) {
        int action = event.getActionMasked();
        if (!tracking && action != MotionEvent.ACTION_DOWN) return false;
        android.graphics.Rect b = getBounds();
        boolean hit = count > 0 && !b.isEmpty() && x >= b.left && x < b.right
                && y >= b.top - AndroidUtilities.dp(6) && y < b.bottom + AndroidUtilities.dp(6);
        int index = hit ? indexAtX(x) : -1;
        if (action == MotionEvent.ACTION_DOWN) {
            downX = x;
            downY = y;
            pressedIndex = index;
            return tracking = index >= 0;
        }
        if (event.getPointerCount() != 1 || index != pressedIndex
                || Math.abs(x - downX) >= AndroidUtilities.touchSlop || Math.abs(y - downY) >= AndroidUtilities.touchSlop) {
            pressedIndex = -1;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            int selected = pressedIndex;
            cancelTap();
            if (selected >= 0 && action == MotionEvent.ACTION_UP) tap.onBadge(selected);
        }
        return true;
    }

    public MultiBadgeDrawable(View parent, int sizePx, int cacheType) {
        this(parent, sizePx, cacheType, false);
    }

    public MultiBadgeDrawable(View parent, int sizePx, int cacheType, boolean profile) {
        items = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable[profile ? PROFILE_MAX : MAX];
        this.parent = parent;
        this.size = sizePx;
        this.gap = AndroidUtilities.dp(1);
        for (int i = 0; i < items.length; i++) {
            items[i] = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(parent, sizePx, cacheType);
        }
    }

    public MultiBadgeDrawable(View parent, int sizePx) {
        this(parent, sizePx, AnimatedEmojiDrawable.CACHE_TYPE_KEYBOARD);
    }

    public void setCurrentAccount(int account) {
        for (AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable item : items) {
            item.setCurrentAccount(account);
        }
    }

    /** Задаёт id эмодзи бейджей; лишние отбрасываются в соответствии с лимитом поверхности. */
    public void set(long[] documentIds, boolean animated) {
        cancelTap();
        int n = documentIds == null ? 0 : Math.min(items.length, documentIds.length);
        for (int i = 0; i < items.length; i++) {
            if (i < n) {
                SupporterSealDrawable.set(parent, items[i], documentIds[i], animated);
                items[i].setParticles(false, animated);
                if (attached) {
                    items[i].attach();
                }
            } else if (i < count) {
                items[i].detach();
            }
        }
        if (count != n) {
            count = n;
            if (getCallback() instanceof View) {
                ((View) getCallback()).requestLayout();
            }
        }
        invalidateSelf();
    }

    /** Номер бейджа под координатой x (в координатах вью, где нарисован Drawable), -1 если бейджей нет. */
    public int indexAtX(float x) {
        if (count <= 0) {
            return -1;
        }
        int index = (int) ((x - getBounds().left) / (size + gap));
        return Math.max(0, Math.min(count - 1, index));
    }

    public int count() {
        return count;
    }

    public void setParticles(boolean show, boolean animated) {
    }

    public void setColor(Integer color) {
        for (AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable item : items) {
            item.setColor(color);
        }
    }

    public void attach() {
        attached = true;
        for (int i = 0; i < count; i++) {
            items[i].attach();
        }
    }

    public void detach() {
        cancelTap();
        attached = false;
        for (AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable item : items) {
            item.detach();
        }
    }

    @Override
    public int getIntrinsicWidth() {
        return count <= 0 ? size : count * size + (count - 1) * gap;
    }

    @Override
    public int getIntrinsicHeight() {
        return size;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        final android.graphics.Rect b = getBounds();
        int x = b.left;
        for (int i = 0; i < count; i++) {
            items[i].setBounds(x, b.top, x + size, b.top + size);
            items[i].draw(canvas);
            x += size + gap;
        }
    }

    @Override
    public void setAlpha(int alpha) {
        for (AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable item : items) {
            item.setAlpha(alpha);
        }
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSPARENT;
    }
}
