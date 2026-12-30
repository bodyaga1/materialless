package app.exteraless.settings.utils;

import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSmoothScroller;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.messenger.UserConfig;

import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.function.BooleanSupplier;

import app.exteraless.appearance.MaterialMotion;

/** A single, cancellable navigation to a setting; its row ID is resolved throughout the scroll. */
public final class SettingsRowScroll {
    /** Shared lifecycle adapter for settings screens with a bespoke RecyclerView/row resolver. */
    public static final class Route {
        private final BaseFragment owner;
        private final Supplier<RecyclerListView> list;
        private final BooleanSupplier blocked, finished;
        private SettingsRowScroll scroll;
        private IntSupplier position;
        private Runnable unknown;
        private int request, account, selectedAccount;
        private UserConfig.AccountSession session;

        public Route(BaseFragment owner, Supplier<RecyclerListView> list, BooleanSupplier blocked, BooleanSupplier finished) {
            this.owner = owner;
            this.list = list;
            this.blocked = blocked;
            this.finished = finished;
        }

        public void request(IntSupplier row, Runnable unknown) {
            cancel();
            if (finished.getAsBoolean()) return;
            position = row;
            this.unknown = unknown;
            account = owner.getCurrentAccount();
            selectedAccount = UserConfig.selectedAccount;
            session = owner.getUserConfig().getAccountSession();
            resume();
        }

        private boolean current(int generation) {
            if (generation != request || finished.getAsBoolean() || owner.getCurrentAccount() != account
                    || selectedAccount != UserConfig.selectedAccount) return false;
            UserConfig config = owner.getUserConfig();
            return session != null && session.userId > 0 ? config.matchesAccountSession(session)
                    : session == config.getAccountSession() && config.getClientUserId() == 0;
        }

        public void resume() {
            if (position == null || blocked.getAsBoolean() || owner.isPaused()) return;
            final int generation = request;
            if (!current(generation)) { cancel(); return; }
            final RecyclerListView target = list.get();
            if (target == null) return;
            target.post(() -> {
                if (!current(generation) || position == null || target != list.get()
                        || owner.getFragmentView() == null || blocked.getAsBoolean() || owner.isPaused()) return;
                if (!(target.getLayoutManager() instanceof LinearLayoutManager manager)) return;
                IntSupplier resolver = position;
                position = null;
                int row = resolver.getAsInt();
                if (row < 0 || target.getAdapter() == null || row >= target.getAdapter().getItemCount()) {
                    if (unknown != null) unknown.run();
                    unknown = null;
                    return;
                }
                unknown = null;
                scroll = new SettingsRowScroll(target, manager, () -> current(generation) && target == list.get()
                        && owner.getFragmentView() != null && !owner.isPaused() ? resolver.getAsInt() : RecyclerView.NO_POSITION);
            });
        }

        public void cancel() {
            request++;
            position = null;
            unknown = null;
            if (scroll != null) {
                scroll.cancel();
                scroll = null;
            }
        }
    }

    private final RecyclerListView list;
    private final LinearLayoutManager manager;
    private final RecyclerView.Adapter<?> adapter;
    private final IntSupplier position;
    private final Rect bounds = new Rect();
    private final Runnable advance = this::advance;
    private boolean active = true;
    private boolean driving;
    private int target = RecyclerView.NO_POSITION;
    private int attempts, waitingFrames;

    private final RecyclerView.OnScrollListener scrollListener = new RecyclerView.OnScrollListener() {
        @Override public void onScrollStateChanged(@NonNull RecyclerView view, int state) {
            if (!active) return;
            if (state == RecyclerView.SCROLL_STATE_DRAGGING) cancel(false, true);
            else if (state == RecyclerView.SCROLL_STATE_IDLE) schedule();
        }
        @Override public void onScrolled(@NonNull RecyclerView view, int dx, int dy) {
            if (active && target != RecyclerView.NO_POSITION && position.getAsInt() != target) schedule();
        }
    };
    private final RecyclerView.OnItemTouchListener touchListener = new RecyclerView.SimpleOnItemTouchListener() {
        @Override public boolean onInterceptTouchEvent(@NonNull RecyclerView view, @NonNull MotionEvent event) {
            // Never intercept the gesture itself. RecyclerView takes over its own active scroll.
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) cancel(true, true);
            return false;
        }
    };
    private final View.OnAttachStateChangeListener attachListener = new View.OnAttachStateChangeListener() {
        @Override public void onViewAttachedToWindow(@NonNull View view) { if (active) schedule(); }
        @Override public void onViewDetachedFromWindow(@NonNull View view) { cancel(false, false); }
    };

    public SettingsRowScroll(RecyclerListView list, LinearLayoutManager manager, IntSupplier position) {
        this.list = list;
        this.manager = manager;
        this.adapter = list.getAdapter();
        this.position = position;
        list.removeHighlightRow();
        list.addOnScrollListener(scrollListener);
        list.addOnItemTouchListener(touchListener);
        list.addOnAttachStateChangeListener(attachListener);
        schedule();
    }

    /** Native viewport center: includes status/toolbar padding and the real bottom inset/overscan. */
    static int centerDelta(int childTop, int childBottom, int viewportTop, int viewportBottom) {
        return Math.round((childTop + (float) childBottom - viewportTop - viewportBottom) / 2f);
    }

    private void schedule() {
        if (!active) return;
        list.removeCallbacks(advance);
        list.postOnAnimation(advance);
    }

    public void cancel() {
        cancel(true, false);
        list.removeHighlightRow();
    }

    private void removeListeners() {
        list.removeOnScrollListener(scrollListener);
        list.removeOnItemTouchListener(touchListener);
        list.removeOnAttachStateChangeListener(attachListener);
    }

    private void cancel(boolean stop, boolean insideListener) {
        if (!active) return;
        active = false;
        list.removeCallbacks(advance);
        // Item touch dispatch iterates its listeners. Do not remove one from the iterator.
        if (insideListener) list.post(this::removeListeners);
        else removeListeners();
        if (stop && driving) list.stopScroll();
    }

    private int validPosition() {
        if (!active || adapter == null || list.getAdapter() != adapter || list.getLayoutManager() != manager) return RecyclerView.NO_POSITION;
        int row = position.getAsInt();
        return row >= 0 && row < adapter.getItemCount() ? row : RecyclerView.NO_POSITION;
    }

    private void advance() {
        int row = validPosition();
        if (row == RecyclerView.NO_POSITION) { cancel(); return; }
        if (!list.isAttachedToWindow() || !list.isLaidOut() || list.isLayoutRequested()
                || list.isComputingLayout() || list.hasPendingAdapterUpdates() || list.getHeight() <= list.getPaddingTop() + list.getPaddingBottom()) {
            if (++waitingFrames < 120) schedule(); else cancel();
            return;
        }
        waitingFrames = 0;
        if (target != row) {
            if (driving) list.stopScroll();
            target = row;
            attempts = 0;
        }
        if (list.getScrollState() == RecyclerView.SCROLL_STATE_DRAGGING) { cancel(false, false); return; }
        if (list.getScrollState() != RecyclerView.SCROLL_STATE_IDLE) return;
        View child = manager.findViewByPosition(row);
        final int top = list.getPaddingTop(), bottom = list.getHeight() - list.getPaddingBottom();
        final boolean attached = child != null && list.getChildAdapterPosition(child) == row;
        if (attached) {
            manager.getDecoratedBoundsWithMargins(child, bounds);
            int delta = centerDelta(bounds.top, bounds.bottom, top, bottom);
            if (Math.abs(delta) <= 1 || !list.canScrollVertically(Integer.signum(delta))) {
                highlight(row);
                return;
            }
        }
        if (++attempts > 3) { cancel(); return; }
        driving = true;
        if (!MaterialMotion.enabled() || !MaterialMotion.previewAllowed()) {
            // Off-screen rows first lay out around the viewport midpoint, then use their measured
            // height for a precise non-animated adjustment. No synthetic padding or spacer remains.
            if (!attached) manager.scrollToPositionWithOffset(row, (bottom - top) / 2);
            else list.scrollBy(0, centerDelta(bounds.top, bounds.bottom, top, bottom));
            schedule();
            return;
        }
        final LinearSmoothScroller scroller = new LinearSmoothScroller(list.getContext()) {
            @Override public int calculateDtToFit(int viewStart, int viewEnd, int boxStart, int boxEnd, int snapPreference) {
                return -centerDelta(viewStart, viewEnd, boxStart, boxEnd);
            }
            @Override protected float calculateSpeedPerPixel(DisplayMetrics metrics) {
                return 38f / Math.max(1, metrics.densityDpi);
            }
            @Override protected int calculateTimeForScrolling(int dx) {
                return Math.min(650, super.calculateTimeForScrolling(dx));
            }
            @Override protected void onStop() {
                super.onStop();
                // onStop also runs when the final deceleration is queued, not just after it.
                // advance waits for the RecyclerView's actual idle state before highlighting.
                schedule();
            }
        };
        scroller.setTargetPosition(row);
        manager.startSmoothScroll(scroller);
    }

    private void highlight(int row) {
        // No callback that can scroll/restart from RecyclerListView's drawing/layout path.
        if (validPosition() != row) { cancel(); return; }
        View child = manager.findViewByPosition(row);
        if (child == null || list.getChildAdapterPosition(child) != row) { cancel(); return; }
        cancel(false, false);
        list.highlightRow(() -> position.getAsInt() == row && list.getChildAdapterPosition(child) == row
                ? row : RecyclerView.NO_POSITION, 1400);
    }
}
