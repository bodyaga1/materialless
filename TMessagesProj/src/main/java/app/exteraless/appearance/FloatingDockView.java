package app.exteraless.appearance;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.MotionEvent;
import android.view.ViewParent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import app.exteraless.player.PlayerColors;
import app.exteraless.settingslist.ExpressiveSettings;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.CallLogActivity;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.ContactsActivity;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.LoginActivity;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.ProfileActivity;
import org.telegram.ui.SettingsActivity;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Нативная панель Floating Dock.
 *
 * <p>Это самостоятельный View: он сидит в обёртке нижней панели {@code MainTabsActivity}, а штатный
 * {@code MainTabsLayout} остаётся источником состояния (какая вкладка выбрана, счётчики, клики).
 * Дока нет в иерархии «поверх» стока — он повторяет только alpha / видимость стока.</p>
 */
public class FloatingDockView extends LinearLayout {

    public interface Host {
        /** Штатная панель (MainTabsLayout): отсюда берутся alpha, видимость и масштаб. */
        View getStockView();

        int getCurrentAccount();

        /** Есть ли видимая штатная вкладка для ключа (chats, contacts, calls, settings, profile, feed). */
        boolean hasStockTab(String key);

        /** Ключ выбранной штатной вкладки; null — выбрано не ровно одна (жест, переход). */
        String getSelectedStockKey();

        /** Нажатие на штатную вкладку (performClick). */
        boolean clickStockTab(String key);

        /** Штатное меню долгого нажатия; anchor — кнопка дока. */
        boolean nativeLongClick(String key, View anchor);

        /** Текст счётчика штатной вкладки (null / пусто — нет). */
        CharSequence getStockCounter(String key);

        void openFolder(int folderId);

        DialogsActivity getDialogsActivity();

        BaseFragment getFragment();

        int getStockWidthDp();

        int getStockHeightDp();
    }

    private static final String TAG = "FloatingDock";
    private static final float STOCK_HIDDEN_ALPHA = 0.000001f;
    private static final float STOCK_ALPHA_EPS = 0.00000001f;
    private static final int NONE = Integer.MIN_VALUE;

    private static final String[][] FAB_FIELDS = {
            {"compose", "floatingButton3", "floatingButtonContainer"},
            {"story", "floatingButtonStories", "storiesButton"},
    };
    private static final String[] STOCK_KEYS = {"chats", "contacts", "calls", "settings", "profile", "feed", "saved"};

    private static final class Slot {
        FrameLayout slot;
        LinearLayout col;
        FrameLayout wrap;
        ImageView img;
        TextView tv;
        FrameLayout labelHolder;
        TextView badge;
        String badgeText;
        int labelW;
        int labelFullW;
    }

    private static final class FabState {
        View view;
        float alpha;
        int accessibility;
        int visibility;
        boolean visibilityOverridden;
        boolean mergePending = true;
        ValueAnimator merge;
    }

    private static final class Entry {
        String id;
        CharSequence label;
        String icon;
        boolean selected;
        boolean addAccount;
        int account = -1;
        Runnable action;
    }

    private final Host host;
    private final Theme.ResourcesProvider resourcesProvider;

    /** A local selection and sample counters keep the actual dock interactive in the editor. */
    private static final class PreviewHost implements Host {
        private final TextView feedback;
        private final View stock;
        private String selected = "chats";
        private boolean hideSearch;

        PreviewHost(TextView feedback) {
            this.feedback = feedback;
            stock = new View(feedback.getContext());
            for (String key : FloatingDockConfig.enabledKeys()) {
                if (!FloatingDockConfig.NO_LABEL_KEYS.contains(key)) { selected = key; break; }
            }
        }

        public View getStockView() { return stock; }
        public int getCurrentAccount() { return 0; }
        public boolean hasStockTab(String key) { return true; }
        public String getSelectedStockKey() { return selected; }
        public boolean clickStockTab(String key) {
            if (!FloatingDockConfig.NO_LABEL_KEYS.contains(key)) selected = key;
            feedback.setText(FloatingDockConfig.label(key));
            return true;
        }
        public boolean nativeLongClick(String key, View anchor) { return false; }
        public CharSequence getStockCounter(String key) { return "chats".equals(key) ? "12" : null; }
        public void openFolder(int id) {}
        public DialogsActivity getDialogsActivity() { return null; }
        public BaseFragment getFragment() { return null; }
        public int getStockWidthDp() { return 340; }
        public int getStockHeightDp() { return 64; }
    }

    public static FloatingDockView preview(TextView feedback, Theme.ResourcesProvider provider) {
        return new FloatingDockView(feedback.getContext(), new PreviewHost(feedback), provider);
    }

    private Map<String, Object> thumbnail;

    /** Read-only sample for imported settings, with the same renderer as the live dock. */
    public static FloatingDockView thumbnail(Context context, Theme.ResourcesProvider provider, Map<String, Object> changes) {
        Map<String, Object> snapshot = FloatingDockConfig.merged(changes);
        FloatingDockView[] result = new FloatingDockView[1];
        FloatingDockConfig.renderPreview(snapshot, () -> result[0] = preview(new TextView(context), provider));
        result[0].thumbnail = snapshot;
        result[0].setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        return result[0];
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (thumbnail != null) syncIndicator();
        if (attached && !fabState.isEmpty()) syncFabs();
    }

    /** True only when the interactive editor preview has a separate search control. */
    public boolean canTogglePreviewSearch() {
        return host instanceof PreviewHost && thumbnail == null && search != null;
    }

    public void togglePreviewSearch() {
        if (canTogglePreviewSearch() && host instanceof PreviewHost preview) {
            preview.hideSearch = searchTarget > .5f;
            setSearchVisible(!preview.hideSearch, false);
        }
    }

    private boolean attached;
    private boolean tickWindowVisible;
    private boolean building;
    private int gen;

    private final ArrayList<String> keys = new ArrayList<>();
    private final ArrayList<Slot> slots = new ArrayList<>();
    private final HashSet<String> stockKeys = new HashSet<>();
    private Map<String, View> fabSources = new HashMap<>();
    private final HashMap<String, FabState> fabState = new HashMap<>();

    private HorizontalScrollView scroller;
    private LinearLayout bar;
    private FrameLayout barHost;
    private GradientDrawable indicator;
    private LayerDrawable indicatorLayer;
    private MaterialSpring indicatorPress;
    private int indicatorRadius;
    private float appliedIndicatorCorner = Float.NaN;
    private boolean indicatorGeometryReady;
    private int indicatorLeft, indicatorTop, indicatorRight, indicatorBottom, indicatorWidth, indicatorHeight;

    private FrameLayout search;
    private ImageView searchImage;
    private FrameLayout searchHolder;
    private int searchSize, searchGap;
    private float searchProgress = 1f, searchTarget = 1f;
    private ValueAnimator searchAnim;
    private Boolean searchInteractive;

    private FloatingDockStyle.Colors colors;
    private FloatingDockStyle.Colors colorPending;
    private String settingsSig;
    private String layoutSig;

    private int sel = -1;
    private int painted = -2;
    private float[] prog = new float[0];
    private float[] applied = new float[0];
    private float[] selW = new float[0];
    private ValueAnimator anim;
    private int iconPx = 24;
    private int labelGap, rowInsets, indicatorStyle, indicatorOpacity, indicatorLength, indicatorWeight;
    private float iconScale, iconLift;
    private int rowInner;
    private int lpWidth;
    private float stockAlpha = 1f;
    private boolean selPending;
    private int tickN;

    private String requestKey;
    private String requestOrigin;
    private long requestDeadline;

    private PopupWindow popup;
    private Object actionToken = new Object();

    private final ViewTreeObserver.OnPreDrawListener preDraw = () -> {
        try {
            sync();
        } catch (Throwable e) {
            Log.w(TAG, "sync error", e);
        }
        return true;
    };
    private ViewTreeObserver observer;

    private final Runnable tickRunnable = this::tick;
    private final Runnable buildRunnable = this::buildLater;
    private final Runnable settingsListener = () -> AndroidUtilities.runOnUIThread(this::onSettingsChanged);

    public FloatingDockView(Context context, Host host, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.host = host;
        this.resourcesProvider = resourcesProvider;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setClipChildren(false);
    }

    // ---------------------------------------------------------------- жизненный цикл
    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        tickWindowVisible = getWindowVisibility() == VISIBLE;
        attempt = 0;
        if (thumbnail != null) {
            scheduleBuild(0);
            return;
        }
        FloatingDockConfig.addChangeListener(settingsListener);
        ensureObserver();
        scheduleBuild(0);
        scheduleTick(500);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        attached = false;
        tickWindowVisible = false;
        // Invalidate queued actions and callbacks even if this View is reattached
        // before the next layout/build, and stop the sole outstanding retry.
        gen++;
        actionToken = new Object();
        requestKey = null;
        requestOrigin = null;
        pressedDockButton = null;
        FloatingDockConfig.removeChangeListener(settingsListener);
        AndroidUtilities.cancelRunOnUIThread(tickRunnable);
        AndroidUtilities.cancelRunOnUIThread(buildRunnable);
        removeObserver();
        dismissPopup();
        restoreAllFabs();
        cancelAnimators();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (!attached || thumbnail != null) return;
        boolean visible = visibility == VISIBLE;
        if (tickWindowVisible == visible) return;
        tickWindowVisible = visible;
        if (visible) {
            scheduleTick(0);
        } else {
            AndroidUtilities.cancelRunOnUIThread(tickRunnable);
        }
    }

    private void ensureObserver() {
        ViewTreeObserver vto = getViewTreeObserver();
        if (observer == vto && vto.isAlive()) {
            return;
        }
        removeObserver();
        if (vto.isAlive()) {
            vto.addOnPreDrawListener(preDraw);
            observer = vto;
        }
    }

    private void removeObserver() {
        if (observer != null && observer.isAlive()) {
            observer.removeOnPreDrawListener(preDraw);
        }
        observer = null;
    }

    private void cancelAnimators() {
        if (indicatorPress != null) indicatorPress.snapTo(0f);
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        if (searchAnim != null) {
            searchAnim.cancel();
            searchAnim = null;
        }
    }

    private int attempt;

    private void scheduleBuild(long delay) {
        if (!attached) return;
        AndroidUtilities.cancelRunOnUIThread(buildRunnable);
        AndroidUtilities.runOnUIThread(buildRunnable, delay);
    }

    private void buildLater() {
        if (!attached) {
            return;
        }
        if (!build()) {
            if (attempt++ < 200) {
                scheduleBuild(50);
            }
        } else {
            AndroidUtilities.cancelRunOnUIThread(buildRunnable);
            attempt = 0;
        }
    }

    private void onSettingsChanged() {
        if (!attached) {
            return;
        }
        if (!FloatingDockConfig.signature().equals(settingsSig)) {
            if (!build()) {
                buildLater();
            }
        }
    }

    /** Тема сменилась — перекрасить без пересборки. */
    public void onThemeChanged() {
        if (!attached || slots.isEmpty()) {
            return;
        }
        applyColors(FloatingDockStyle.compute(resourcesProvider));
    }

    /** Состав или выбор штатных вкладок изменился. */
    public void onStockChanged() {
        if (!attached) {
            return;
        }
        refreshFabSources();
        syncFabs();
        checkSelectionAsync();
        syncBadges();
    }

    // ---------------------------------------------------------------- вспомогательное
    private static void log(String msg) {
        Log.d(TAG, msg);
    }

    private static Object fieldValue(Object obj, String name) {
        if (obj == null) {
            return null;
        }
        Class<?> cls = obj.getClass();
        while (cls != null) {
            try {
                Field f = cls.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(obj);
            } catch (Throwable ignore) {
                cls = cls.getSuperclass();
            }
        }
        return null;
    }

    private static boolean fieldBool(Object obj, String name, boolean def) {
        Object v = fieldValue(obj, name);
        return v instanceof Boolean ? (Boolean) v : def;
    }

    private static int fieldInt(Object obj, String name, int def) {
        Object v = fieldValue(obj, name);
        return v instanceof Number ? ((Number) v).intValue() : def;
    }

    private String labelOf(String key) {
        return FloatingDockConfig.label(key);
    }

    private boolean noLabel(String key) {
        return FloatingDockConfig.NO_LABEL_KEYS.contains(key);
    }

    private void haptic(View v) {
        if (v != null && FloatingDockConfig.bool("haptic")) {
            TapFeedback.perform(v);
        }
    }

    // ---------------------------------------------------------------- плавающие кнопки стока
    private Map<String, View> discoverFabs() {
        LinkedHashMap<String, View> result = new LinkedHashMap<>();
        DialogsActivity da = host.getDialogsActivity();
        if (da == null || fieldBool(da, "onlySelect", false) || fieldInt(da, "folderId", 0) != 0) {
            return result;
        }
        for (String[] spec : FAB_FIELDS) {
            String key = spec[0];
            if (key.equals("story") && !fieldBool(da, "storiesEnabled", true)) {
                continue;
            }
            for (int i = 1; i < spec.length; i++) {
                Object v = fieldValue(da, spec[i]);
                if (v instanceof View) {
                    result.put(key, (View) v);
                    break;
                }
            }
        }
        return result;
    }

    private static boolean isFabKey(String key) {
        for (String[] spec : FAB_FIELDS) {
            if (spec[0].equals(key)) {
                return true;
            }
        }
        return false;
    }

    private void restoreFab(FabState s) {
        if (s.merge != null) s.merge.cancel();
        View v = s.view;
        try {
            if (s.visibilityOverridden && v.getVisibility() == INVISIBLE) {
                v.setVisibility(s.visibility);
            }
            if (Math.abs(v.getAlpha() - STOCK_HIDDEN_ALPHA) <= STOCK_ALPHA_EPS) {
                v.setAlpha(s.alpha);
            }
            if (v.getImportantForAccessibility() == IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS) {
                v.setImportantForAccessibility(s.accessibility);
            }
        } catch (Throwable ignore) {
        }
    }

    private void restoreAllFabs() {
        if (fabState.isEmpty()) return;
        for (FabState s : new ArrayList<>(fabState.values())) {
            restoreFab(s);
        }
        fabState.clear();
    }

    private void refreshFabSources() {
        // A recreated dialogs page can expose exactly the same keys with new
        // View instances. Hold only the current native controls, never stale ones.
        Map<String, View> current = discoverFabs();
        if (!current.equals(fabSources)) fabSources = current;
    }

    private void syncFabs() {
        if (!attached || !isShown() || !isEnabled() || stockAlpha <= .01f || getVisibility() != VISIBLE) {
            restoreAllFabs();
            return;
        }
        // A pre-draw can run for every scroll frame. The possible FAB keys are fixed;
        // restore former owners before suppressing the current ones, without a temporary map.
        for (String[] spec : FAB_FIELDS) {
            String key = spec[0];
            FabState state = fabState.get(key);
            if (state != null && (!keys.contains(key) || fabSources.get(key) != state.view)) {
                restoreFab(state);
                fabState.remove(key);
            }
        }
        for (String[] spec : FAB_FIELDS) {
            String key = spec[0];
            View view = fabSources.get(key);
            if (view == null || !keys.contains(key)) continue;
            try {
                FabState s = fabState.get(key);
                if (s == null) {
                    s = new FabState();
                    s.view = view;
                    s.alpha = view.getAlpha();
                    s.visibility = view.getVisibility();
                    s.accessibility = view.getImportantForAccessibility();
                    fabState.put(key, s);
                }
                float alpha = view.getAlpha();
                if (Math.abs(alpha - STOCK_HIDDEN_ALPHA) > STOCK_ALPHA_EPS) {
                    s.alpha = alpha;
                    view.setAlpha(STOCK_HIDDEN_ALPHA);
                }
                int visibility = view.getVisibility();
                if (visibility != INVISIBLE || !s.visibilityOverridden) {
                    s.visibility = visibility;
                }
                if (s.mergePending) startFabMerge(key, s);
                s.visibilityOverridden = s.visibility == VISIBLE;
                if (s.visibilityOverridden && visibility != INVISIBLE) view.setVisibility(INVISIBLE);
                // INVISIBLE already prevents touch delivery; the native FAB's
                // animator remains the owner of its enabled/clickable state.
                if (view.getImportantForAccessibility() != IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)
                    view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            } catch (Throwable ex) {
                FabState s = fabState.remove(key);
                if (s != null) {
                    restoreFab(s);
                }
            }
        }
    }

    private void startFabMerge(String key, FabState state) {
        if (durationFor("merge") == 0) {
            state.mergePending = false;
            return;
        }
        int index = keys.indexOf(key);
        if (index < 0 || index >= slots.size()) return;
        View target = slots.get(index).slot;
        View source = state.view;
        View root = target.getRootView();
        int size = Math.min(source.getWidth(), source.getHeight());
        if (size <= 0 || target.getWidth() == 0 || state.alpha <= .01f || state.visibility != VISIBLE
                || !(source.getParent() instanceof View parent) || !parent.isShown() || !target.isShown()
                || !source.isAttachedToWindow() || source.getRootView() != root || colors == null) return;
        state.mergePending = false;
        int[] origin = new int[2], rootPosition = new int[2], destination = new int[2];
        source.getLocationOnScreen(origin);
        root.getLocationOnScreen(rootPosition);
        float startX = origin[0] - rootPosition[0] + source.getWidth() / 2f;
        float startY = origin[1] - rootPosition[1] + source.getHeight() / 2f;
        Drawable icon = FloatingDockIcons.icon(getContext(), key, colors.sel, false, dp(24));
        LayerDrawable ghost = new LayerDrawable(new Drawable[]{FloatingDockStyle.pill(colors.indicator, 0), icon});
        root.getOverlay().add(ghost);
        ValueAnimator animation = ValueAnimator.ofFloat(0f, 1f);
        state.merge = animation;
        configureAnimation(animation, "merge");
        animation.addUpdateListener(value -> {
            if (state.visibility != VISIBLE || !source.isAttachedToWindow() || !parent.isShown()
                    || !target.isShown() || !target.isAttachedToWindow()) {
                value.cancel();
                return;
            }
            float progress = (float) value.getAnimatedValue();
            target.getLocationOnScreen(destination);
            float endX = destination[0] - rootPosition[0] + target.getWidth() / 2f;
            float endY = destination[1] - rootPosition[1] + target.getHeight() / 2f;
            int side = Math.max(2, Math.round(size * (1f - .65f * progress)));
            int left = Math.round(startX + (endX - startX) * progress - side / 2f);
            int top = Math.round(startY + (endY - startY) * progress - side / 2f);
            int inset = Math.round(side * .27f);
            ghost.setLayerInset(1, inset, inset, inset, inset);
            ghost.setBounds(left, top, left + side, top + side);
            ghost.setAlpha(Math.round(255f * state.alpha * (1f - progress)));
        });
        animation.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animator) {
                root.getOverlay().remove(ghost);
                state.merge = null;
            }
        });
        animation.start();
    }

    // ---------------------------------------------------------------- состав кнопок
    private List<String> layoutKeys(Map<String, View> sources) {
        ArrayList<String> out = new ArrayList<>();
        for (String k : FloatingDockConfig.enabledKeys()) {
            if (host instanceof PreviewHost || !isFabKey(k) || sources.containsKey(k)) {
                out.add(k);
            }
        }
        int placement = FloatingDockConfig.num("search_placement");
        if (placement != 0) {
            out.remove("search");
        } else if (!out.contains("search")) {
            out.add("search");
        }
        if (out.size() < 2) {
            for (String k : FloatingDockConfig.DEFAULT_KEYS) {
                if (!out.contains(k)) {
                    out.add(k);
                }
            }
            while (out.size() > 2) {
                out.remove(out.size() - 1);
            }
        }
        return out;
    }

    private HashSet<String> detectStockKeys() {
        HashSet<String> set = new HashSet<>();
        for (String k : STOCK_KEYS) {
            if (host.hasStockTab(k)) {
                set.add(k);
            }
        }
        return set;
    }

    private String layoutSignature(ViewGroup container) {
        StringBuilder sb = new StringBuilder();
        sb.append(container.getWidth()).append('|').append(container.getPaddingLeft()).append('|')
                .append(container.getPaddingRight()).append('|')
                .append(getResources().getDisplayMetrics().density).append('|')
                .append(getResources().getConfiguration().fontScale).append('|')
                .append(FloatingDockConfig.isRu()).append('|')
                .append(detectStockKeys()).append('|');
        ArrayList<String> fabs = new ArrayList<>(discoverFabs().keySet());
        Collections.sort(fabs);
        sb.append(fabs);
        return sb.toString();
    }

    // ---------------------------------------------------------------- построение
    private boolean build() {
        if (!attached || building) {
            return false;
        }
        building = true;
        try {
            if (thumbnail != null) {
                boolean[] built = {false};
                FloatingDockConfig.renderPreview(thumbnail, () -> built[0] = buildInternal());
                return built[0];
            }
            return buildInternal();
        } catch (Throwable e) {
            Log.w(TAG, "build error", e);
            return false;
        } finally {
            building = false;
        }
    }

    private boolean buildInternal() {
        ViewGroup container = (ViewGroup) getParent();
        if (container == null || container.getWidth() == 0) {
            return false;
        }
        final Context ctx = getContext();

        // размеры
        int widthSetting = FloatingDockConfig.num("width_dp");
        int heightSetting = FloatingDockConfig.num("height_dp");
        int availableW = Math.max(1, container.getWidth() - container.getPaddingLeft() - container.getPaddingRight());
        int stockWidth = host.getStockWidthDp();
        int desiredWidth = widthSetting < 120 ? (stockWidth > 0 ? dp(stockWidth) : availableW) : dp(widthSetting);
        int w = Math.max(1, Math.min(desiredWidth, availableW));
        int h = Math.max(dp(40), heightSetting < 40 ? dp(host.getStockHeightDp()) : dp(heightSetting));
        boolean preview = host instanceof PreviewHost;
        int bottomOffset = preview ? 0 : dp(FloatingDockConfig.num("bottom_offset"));
        int sSize = FloatingDockConfig.num("search_placement") == 1 ? Math.min(dp(FloatingDockConfig.num("search_size")), h) : 0;
        int sGap = sSize > 0 ? dp(FloatingDockConfig.num("search_gap")) : 0;
        // в очень узком окне оставляем не менее одной полноценной кнопки в капсуле
        if (sSize + sGap + dp(56) > w) {
            sSize = Math.max(0, Math.min(sSize, w - sGap - dp(56)));
            if (sSize < dp(40)) {
                sSize = 0;
                sGap = 0;
            }
        }
        int barW = w - sSize - sGap;

        HashSet<String> newStock = detectStockKeys();
        Map<String, View> newFabs = discoverFabs();
        ArrayList<String> newKeys = new ArrayList<>(layoutKeys(newFabs));

        String previousKey = sel >= 0 && sel < keys.size() ? keys.get(sel) : null;
        float previousSearchTarget = searchTarget;
        boolean showLabels = FloatingDockConfig.bool("show_labels");

        FloatingDockStyle.Colors newColors = FloatingDockStyle.compute(resourcesProvider);

        // контейнеры
        HorizontalScrollView newScroller = new HorizontalScrollView(ctx);
        newScroller.setHorizontalScrollBarEnabled(false);
        newScroller.setFillViewport(true);
        newScroller.setOverScrollMode(OVER_SCROLL_NEVER);
        newScroller.setBackground(FloatingDockStyle.barBackground(newColors));
        newScroller.setElevation(dp(FloatingDockConfig.num("elevation")));
        newScroller.setClipToOutline(true);

        LinearLayout newBar = new LinearLayout(ctx);
        newBar.setOrientation(HORIZONTAL);
        newBar.setGravity(Gravity.CENTER);
        int edge = dp(FloatingDockConfig.num("bar_padding"));
        int gap = dp(FloatingDockConfig.num("button_gap"));
        newBar.setPadding(edge, 0, edge, 0);

        FrameLayout newHost = new FrameLayout(ctx);
        newHost.setClickable(false);
        newHost.setFocusable(false);
        newHost.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        final int newIndicatorRadius = dp(FloatingDockConfig.num("indicator_radius"));
        GradientDrawable newIndicator = FloatingDockStyle.pill(newColors.indicator, newIndicatorRadius);
        indicatorStyle = FloatingDockConfig.num("indicator_style");
        indicatorOpacity = FloatingDockConfig.num("indicator_opacity");
        indicatorLength = dp(FloatingDockConfig.num("indicator_length"));
        indicatorWeight = dp(FloatingDockConfig.num("indicator_weight"));
        updateIndicatorPaint(newIndicator, newColors);
        newIndicator.setAlpha(0);
        LayerDrawable newLayer = new LayerDrawable(new Drawable[]{newIndicator});
        newHost.setBackground(newLayer);

        // поиск справа
        FrameLayout newSearchHolder = null, newSearch = null;
        ImageView newSearchImage = null;
        int iconSizePx = dp(FloatingDockConfig.num("icon_size"));
        if (sSize > 0) {
            newSearchHolder = new FrameLayout(ctx);
            newSearchHolder.setClipChildren(false);
            newSearch = new FrameLayout(ctx);
            newSearch.setContentDescription(labelOf("search"));
            newSearch.setFocusable(true);
            newSearch.setBackground(FloatingDockStyle.searchBackground(newColors, sSize, -1));
            int shadow = FloatingDockConfig.num("search_elevation");
            newSearch.setElevation(dp(shadow < 0 ? FloatingDockConfig.num("elevation") : shadow));
            int foreground = FloatingDockStyle.searchPalette(newColors)[1];
            FloatingDockStyle.searchFeedback(newSearch, newColors, sSize, -1);
            newSearchImage = new ImageView(ctx);
            newSearchImage.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            int sis = FloatingDockStyle.searchIconSize(sSize, -1);
            newSearchImage.setImageDrawable(FloatingDockIcons.icon(ctx, "search", foreground, false, sis));
            newSearch.addView(newSearchImage, new FrameLayout.LayoutParams(sis, sis, Gravity.CENTER));
            if (thumbnail == null) {
                newSearch.setOnTouchListener(this::onDockTouch);
                newSearch.setOnClickListener(v -> onSearchClick(v));
                newSearch.setOnLongClickListener(v -> onSearchLongClick(v));
            }
            newSearchHolder.addView(newSearch, new FrameLayout.LayoutParams(sSize, sSize, Gravity.RIGHT | Gravity.CENTER_VERTICAL));
        } else if (FloatingDockConfig.num("search_placement") == 1 && !newKeys.contains("search")) {
            // если отдельный поиск не помещается, доступ к нему остаётся внутри
            newKeys.add("search");
        }

        // кнопки
        ArrayList<Slot> newSlots = new ArrayList<>();
        final int newIconPx = iconSizePx;
        final float newIconScale = Math.min(FloatingDockConfig.num("icon_scale") / 100f, h / (float) newIconPx);
        final float newIconLift = Math.min(dp(FloatingDockConfig.num("icon_lift")), Math.max(0f, (h - newIconPx * newIconScale) / 2f));
        for (int i = 0; i < newKeys.size(); i++) {
            final String key = newKeys.get(i);
            final int index = i;
            Slot s = new Slot();
            s.slot = new FrameLayout(ctx);
            s.slot.setContentDescription(labelOf(key));
            s.slot.setFocusable(true);
            // у разделов общий движущийся фон заменяет подсветку нажатия
            int ir = dp(FloatingDockConfig.num("indicator_radius"));
            FloatingDockStyle.touchFeedback(s.slot, newColors.unsel, ir > 0 ? ir : 5000f, noLabel(key) && (!MaterialMotion.enabled() || !FloatingDockConfig.bool("animations")
                    || FloatingDockConfig.num("animation_ms") == 0));
            if (thumbnail == null) s.slot.setOnTouchListener(this::onDockTouch);

            s.col = new LinearLayout(ctx);
            s.col.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            s.col.setOrientation(HORIZONTAL);
            s.col.setGravity(Gravity.CENTER);
            s.col.setPadding(dp(12), 0, dp(12), 0);
            s.col.setBackground(null);

            s.wrap = new FrameLayout(ctx);
            s.wrap.setClipChildren(false);
            s.col.setClipChildren(false);
            s.img = new ImageView(ctx);
            s.wrap.addView(s.img, new FrameLayout.LayoutParams(newIconPx, newIconPx, Gravity.CENTER));
            s.col.addView(s.wrap, new LinearLayout.LayoutParams(newIconPx, newIconPx));

            s.tv = new TextView(ctx);
            s.tv.setText(labelOf(key));
            s.tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, FloatingDockConfig.num("label_size"));
            s.tv.setSingleLine(true);
            s.tv.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            int font = FloatingDockConfig.num("label_font"), weight = FloatingDockConfig.num("label_weight");
            String family = font == 2 ? "monospace" : font == 1 ? "sans-serif-rounded" : weight == 1 ? "sans-serif-medium" : "sans-serif";
            s.tv.setTypeface(Typeface.create(family, weight == 2 ? Typeface.BOLD : Typeface.NORMAL));
            s.tv.setLetterSpacing(FloatingDockConfig.num("label_tracking") / 100f);
            s.tv.setAlpha(0f);
            s.tv.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            boolean hasLabel = showLabels && !noLabel(key);
            int lw = hasLabel ? s.tv.getMeasuredWidth() + dp(2) : 0;
            int maxLabel = dp(FloatingDockConfig.num("label_max_width"));
            if (maxLabel > 0) lw = Math.min(lw, maxLabel);
            if (!hasLabel) {
                s.tv.setVisibility(GONE);
            }
            s.tv.setEllipsize(TextUtils.TruncateAt.END);
            s.labelHolder = new FrameLayout(ctx);
            s.labelHolder.setClipChildren(true);
            s.labelHolder.addView(s.tv, new FrameLayout.LayoutParams(lw, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.LEFT | Gravity.CENTER_VERTICAL));
            s.col.addView(s.labelHolder, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));

            FrameLayout.LayoutParams colLp = new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER);
            int minimumContentHeight = Math.max((int) Math.ceil(newIconPx * newIconScale + 2f * newIconLift),
                    hasLabel ? s.tv.getMeasuredHeight() : 0);
            int inset = Math.min(dp(FloatingDockConfig.num("indicator_inset")), Math.max(0, (h - minimumContentHeight) / 2));
            colLp.setMargins(dp(2), inset, dp(2), inset);
            s.slot.addView(s.col, colLp);

            s.badge = new TextView(ctx);
            s.badge.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 10f);
            s.badge.setGravity(Gravity.CENTER);
            s.badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            s.badge.setPadding(dp(4), 0, dp(4), 0);
            s.badge.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            s.badge.setTextColor(FloatingDockStyle.opaque(newColors.badgeText));
            s.badge.setBackground(FloatingDockStyle.pill(newColors.badge, 0));
            s.badge.setVisibility(GONE);
            s.badge.setMinHeight(dp(16));
            FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.RIGHT);
            if (FloatingDockConfig.num("badge_style") == 1) bLp.width = bLp.height = dp(9);
            bLp.setMargins(0, dp(4), dp(2), 0);
            s.slot.addView(s.badge, bLp);
            s.badgeText = null;

            if (thumbnail == null) {
                s.slot.setOnClickListener(v -> onTabClick(index, v));
                s.slot.setOnLongClickListener(v -> onTabLongClick(index, v));
            }
            LinearLayout.LayoutParams slotParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) slotParams.setMarginStart(gap);
            newBar.addView(s.slot, slotParams);
            s.labelW = lw;
            s.labelFullW = lw;
            newSlots.add(s);
        }

        // ---- коммит: с этого места старое состояние заменяется новым
        cancelAnimators();
        dismissPopup();
        pressedDockButton = null;
        restoreAllFabs();
        removeAllViews();

        gen++;
        stockKeys.clear();
        stockKeys.addAll(newStock);
        fabSources = newFabs;
        keys.clear();
        keys.addAll(newKeys);
        slots.clear();
        slots.addAll(newSlots);
        colors = newColors;
        colorPending = null;
        settingsSig = FloatingDockConfig.signature();
        scroller = newScroller;
        bar = newBar;
        barHost = newHost;
        indicator = newIndicator;
        indicatorLayer = newLayer;
        indicatorRadius = newIndicatorRadius;
        appliedIndicatorCorner = Float.NaN;
        indicatorGeometryReady = false;
        search = newSearch;
        searchImage = newSearchImage;
        searchHolder = newSearchHolder;
        searchSize = sSize;
        searchGap = sGap;
        searchProgress = searchTarget = sSize > 0 ? previousSearchTarget : 1f;
        searchInteractive = null;
        iconPx = newIconPx;
        labelGap = dp(FloatingDockConfig.num("label_gap"));
        rowInsets = 2 * edge + gap * Math.max(0, slots.size() - 1);
        iconScale = newIconScale;
        iconLift = newIconLift;
        painted = -2;
        applied = new float[0];
        prog = new float[0];

        int rowW = Math.max(barW, dp(48) * slots.size() + rowInsets);
        rowInner = rowW - rowInsets;
        newBar.setMinimumWidth(rowW);
        newHost.setMinimumWidth(rowW);
        newHost.addView(newBar, new FrameLayout.LayoutParams(rowW, ViewGroup.LayoutParams.MATCH_PARENT));
        newScroller.addView(newHost, new FrameLayout.LayoutParams(rowW, ViewGroup.LayoutParams.MATCH_PARENT));
        addView(newScroller, new LinearLayout.LayoutParams(barW, ViewGroup.LayoutParams.MATCH_PARENT));
        if (newSearchHolder != null) {
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(sSize + sGap, sSize);
            slp.gravity = Gravity.CENTER_VERTICAL;
            addView(newSearchHolder, slp);
        }

        // положение в обёртке: по центру внизу, над штатным баром на bottom_offset
        lpWidth = w;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, preview ? Gravity.CENTER : Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = bottomOffset;
        setLayoutParams(lp);

        rowW = Math.max(barW, minimumRowWidth());
        setBarWidth(rowW);
        rowInner = rowW - rowInsets;
        layoutWeights(rowInner, -1);
        String selected = navigationSelection();
        float target = searchVisibilityTarget(selected);
        if (!Float.isNaN(target)) {
            setSearchVisible(target > 0.5f, true);
        }
        sel = selected != null && keys.contains(selected) && !noLabel(selected) ? keys.indexOf(selected) : -1;
        if (selected == null && previousKey != null && keys.contains(previousKey) && !noLabel(previousKey)) {
            sel = keys.indexOf(previousKey);
        }
        refreshSelection(true, NONE, false);
        syncBadges();
        layoutSig = layoutSignature(container);
        sync();
        syncFabs();
        if (sel >= 0) {
            scrollToSelection();
        }
        return true;
    }

    // ---------------------------------------------------------------- ширины и индикатор
    private void setBarWidth(int width) {
        for (View view : new View[]{bar, barHost}) {
            if (view == null) {
                continue;
            }
            view.setMinimumWidth(width);
            ViewGroup.LayoutParams lp = view.getLayoutParams();
            if (lp != null && lp.width != width) {
                lp.width = width;
                view.setLayoutParams(lp);
            }
        }
    }

    private int minimumRowWidth() {
        int maxLabel = 0;
        for (Slot s : slots) {
            maxLabel = Math.max(maxLabel, s.labelFullW);
        }
        // Allow long translations to ellipsize before expanding the scrollable row.
        int label = Math.min(maxLabel, dp(32));
        return dp(48) * slots.size() + rowInsets + (label > 0 ? labelGap + label : 0);
    }

    private void updateIndicatorPaint(GradientDrawable shape, FloatingDockStyle.Colors palette) {
        int accent = FloatingDockConfig.parseHex(FloatingDockConfig.str("indicator_color")) != null ? palette.indicator : palette.sel;
        shape.setColor(indicatorStyle == 0 ? FloatingDockStyle.opaque(palette.indicator)
                : indicatorStyle == 1 ? 0 : FloatingDockStyle.opaque(accent));
        if (indicatorStyle == 1) shape.setStroke(indicatorWeight, FloatingDockStyle.opaque(accent));
    }

    /** Default filled indicator becomes a rounded square on press/selection transit.
     * Custom corner radii and line/outline indicators keep their exact configured geometry. */
    private void syncIndicatorShape(int height, float total) {
        if (indicatorStyle != 0 || indicatorRadius != 0 || height <= 0 || total <= 0f) return;
        float strongest = 0f;
        for (float progress : prog) strongest = Math.max(strongest, Math.min(1f, progress));
        final float transit = Math.min(1f, Math.max(0f, (1f - strongest / total) * 2f));
        final float pressed = indicatorPress == null ? 0f : indicatorPress.value();
        final float corner = indicatorCorner(height / 2f, dp(14), Math.max(transit, pressed));
        if (Float.isNaN(appliedIndicatorCorner) || Math.abs(corner - appliedIndicatorCorner) > .05f) {
            appliedIndicatorCorner = corner;
            indicator.setCornerRadius(corner);
            if (barHost != null) barHost.invalidate();
        }
    }

    static float indicatorCorner(float full, float pressed, float factor) {
        return full + (Math.min(full, pressed) - full) * Math.max(0f, Math.min(1f, factor));
    }

    private void syncIndicator() {
        if (barHost == null || indicator == null || bar == null || prog.length != slots.size()) {
            return;
        }
        float total = 0;
        for (float progress : prog) total += Math.max(0f, Math.min(1f, progress));
        int alpha = Math.round(255 * Math.min(1f, total) * indicatorOpacity / 100f);
        if (indicator.getAlpha() != alpha) indicator.setAlpha(alpha);
        int width = barHost.getWidth(), height = barHost.getHeight();
        if (total < 0.000001f || width <= 0 || height <= 0) {
            return;
        }
        float leftWeighted = 0, topWeighted = 0, rightWeighted = 0, bottomWeighted = 0;
        for (int i = 0; i < prog.length; i++) {
            float progress = Math.max(0f, Math.min(1f, prog[i]));
            if (progress <= 0) continue;
            Slot s = slots.get(i);
            View col = s.col;
            int left = bar.getLeft() + s.slot.getLeft() + col.getLeft();
            int top = bar.getTop() + s.slot.getTop() + col.getTop();
            leftWeighted += left * progress / total;
            topWeighted += top * progress / total;
            rightWeighted += (left + col.getWidth()) * progress / total;
            bottomWeighted += (top + col.getHeight()) * progress / total;
        }
        int left = Math.max(0, Math.min(width - 1, Math.round(leftWeighted)));
        int top = Math.max(0, Math.min(height - 1, Math.round(topWeighted)));
        int right = Math.max(left + 1, Math.min(width, Math.round(rightWeighted)));
        int bottom = Math.max(top + 1, Math.min(height, Math.round(bottomWeighted)));
        syncIndicatorShape(bottom - top, total);
        if (indicatorStyle >= 2) {
            int midX = (left + right) / 2, midY = (top + bottom) / 2;
            if (indicatorStyle == 5) {
                int length = Math.min(bottom - top, indicatorLength);
                top = midY - length / 2;
                bottom = top + length;
                if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) left = right - indicatorWeight;
                else right = left + indicatorWeight;
            } else {
                int extent = Math.min(right - left, indicatorStyle == 3 ? indicatorWeight * 2 : indicatorLength);
                left = midX - extent / 2;
                right = left + extent;
                if (indicatorStyle == 4) bottom = top + indicatorWeight;
                else top = bottom - (indicatorStyle == 3 ? extent : indicatorWeight);
            }
        }
        if (!indicatorGeometryReady || left != indicatorLeft || top != indicatorTop
                || right != indicatorRight || bottom != indicatorBottom
                || width != indicatorWidth || height != indicatorHeight) {
            // LayerDrawable меняет границы без нового измерения; применяем сразу, до отрисовки кадра
            indicatorLayer.setLayerInset(0, left, top, width - right, height - bottom);
            indicator.setBounds(left, top, right, bottom);
            barHost.invalidate();
            indicatorGeometryReady = true;
            indicatorLeft = left;
            indicatorTop = top;
            indicatorRight = right;
            indicatorBottom = bottom;
            indicatorWidth = width;
            indicatorHeight = height;
        }
    }

    /** Конечная ширина выбранной вкладки вмещает иконку и доступную часть подписи. */
    private void layoutWeights(int inner, int labelInnerArg) {
        int n = slots.size();
        if (n == 0) {
            if (selW.length != 0) selW = new float[0];
            return;
        }
        inner = Math.max(1, inner);
        float minOther = Math.min((float) dp(48), inner / (float) n);
        int padding = Math.max(0, Math.min(dp(12), (int) ((minOther - iconPx - dp(4)) / 2)));
        int base = iconPx + dp(4) + padding * 2;
        int labelInner = labelInnerArg < 0 ? inner : Math.max(1, labelInnerArg);
        float finalOther = Math.min((float) dp(48), labelInner / (float) n);
        int finalPadding = Math.max(0, Math.min(dp(12), (int) ((finalOther - iconPx - dp(4)) / 2)));
        int finalBase = iconPx + dp(4) + finalPadding * 2;
        // Width of the inner row may exceed the scroller on narrow displays.
        // Expanding a label to the row's spare width must not hide the selected
        // icon beyond the visible portion of the dock.
        int occupied = searchSize + searchGap;
        int viewport = Math.max(1, lpWidth - Math.round(occupied * searchProgress));
        int finalViewport = Math.max(1, lpWidth - Math.round(occupied * searchTarget));
        int finalRoom = Math.max(0, Math.min(finalViewport - finalBase - labelGap,
                (int) (labelInner - (n - 1) * finalOther - finalBase - labelGap)));
        if (selW.length != n) selW = new float[n];
        for (int i = 0; i < n; i++) {
            Slot s = slots.get(i);
            s.col.setPadding(padding, 0, padding, 0);
            int room = Math.max(0, Math.min(viewport - base - labelGap,
                    (int) (inner - (n - 1) * minOther - base - labelGap)));
            int finalLw = Math.min(s.labelFullW, finalRoom);
            ViewGroup.LayoutParams tlp = s.tv.getLayoutParams();
            if (tlp.width != finalLw) {
                tlp.width = finalLw;
                s.tv.setLayoutParams(tlp);
            }
            int lw = Math.min(finalLw, room);
            s.labelW = lw;
            float c = base + (lw > 0 ? labelGap + lw : 0);
            selW[i] = Math.min(Math.max(minOther, viewport), Math.max((float) inner / n, c));
        }
    }

    // ---------------------------------------------------------------- отдельная кнопка поиска
    /**
     * Only the real, laid-out dock may replace the native search controls.
     * A separate search button can become unavailable during its visibility
     * animation; the capsule slot remains available when the scroller can reveal it.
     */
    public boolean hasUsableSearch() {
        if (!attached || building || thumbnail != null || host instanceof PreviewHost
                || FloatingDockConfig.num("search_placement") == 2
                || !isAttachedToWindow() || !isShown() || !isEnabled()
                || getWindowVisibility() != VISIBLE || getVisibility() != VISIBLE
                || getWidth() <= 0 || getHeight() <= 0 || getAlpha() <= .5f) return false;
        View stock = host.getStockView();
        if (stock == null || stock.getVisibility() != VISIBLE || stock.getAlpha() <= .5f) return false;
        if (search != null && Boolean.TRUE.equals(searchInteractive) && searchTarget > .5f
                && searchProgress >= .98f && usableSearchView(search)) return true;
        int index = keys.indexOf("search");
        return index >= 0 && index < slots.size() && usableSearchView(slots.get(index).slot);
    }

    private static boolean usableSearchView(View view) {
        return view != null && view.isAttachedToWindow() && view.isShown()
                && view.getVisibility() == VISIBLE && view.isEnabled() && view.isClickable()
                && view.getWidth() > 0 && view.getHeight() > 0 && view.getAlpha() > .5f;
    }

    private void syncSearchInteraction() {
        if (search == null) {
            return;
        }
        boolean enabled = thumbnail == null && searchTarget > 0.5f && searchProgress >= 0.98f && stockAlpha > 0.01f
                && getVisibility() == VISIBLE && isEnabled();
        if (searchInteractive == null || enabled != searchInteractive) {
            searchInteractive = enabled;
            search.setEnabled(enabled);
            search.setClickable(enabled);
            search.setFocusable(enabled);
            search.setImportantForAccessibility(enabled ? IMPORTANT_FOR_ACCESSIBILITY_AUTO
                    : IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
    }

    private void applySearchProgress(float progress, boolean relayout) {
        if (search == null || searchHolder == null || scroller == null) {
            return;
        }
        float p = searchProgress = Math.max(0f, Math.min(1f, progress));
        int total = searchSize + searchGap;
        int occupied = Math.round(total * p);
        ViewGroup.LayoutParams hlp = searchHolder.getLayoutParams();
        if (hlp.width != occupied) {
            hlp.width = occupied;
            searchHolder.setLayoutParams(hlp);
        }
        searchHolder.setVisibility(p > 0f ? VISIBLE : INVISIBLE);
        search.setAlpha(p * p * (3f - 2f * p));
        int motion = FloatingDockConfig.num("search_motion");
        search.setTranslationX(motion == 0 ? -searchSize * 0.45f * (1f - p) : 0f);
        search.setScaleX(motion == 1 ? .65f + .35f * p : 1f);
        search.setScaleY(search.getScaleX());
        syncSearchInteraction();

        int width = lpWidth - occupied;
        ViewGroup.LayoutParams slp = scroller.getLayoutParams();
        boolean viewportChanged = slp.width != width;
        if (viewportChanged) {
            slp.width = width;
            scroller.setLayoutParams(slp);
        }
        int rowW = Math.max(width, minimumRowWidth());
        ViewGroup.LayoutParams blp = bar.getLayoutParams();
        if (blp.width != rowW) {
            setBarWidth(rowW);
        }
        int inner = rowW - rowInsets;
        // A scrollable row can keep its minimum width while the visible viewport changes.
        if (inner != rowInner || viewportChanged || relayout) {
            rowInner = inner;
            int finalWidth = lpWidth - Math.round(total * searchTarget);
            int finalInner = Math.max(finalWidth, minimumRowWidth()) - rowInsets;
            layoutWeights(inner, finalInner);
            // Geometry changed even if selection progress did not: refresh every label stamp.
            if (applied.length != slots.size()) applied = new float[slots.size()];
            Arrays.fill(applied, Float.NaN);
            applyProgress();
        }
    }

    private void setSearchVisible(boolean visible, boolean force) {
        if (search == null) {
            return;
        }
        final float target = visible ? 1f : 0f;
        if (!force && target == searchTarget) {
            return;
        }
        if (searchAnim != null) {
            searchAnim.cancel();
            searchAnim = null;
        }
        searchTarget = target;
        final float start = searchProgress;
        String part = visible ? "search" : "merge";
        if (force || durationFor(part) == 0) {
            applySearchProgress(target, true);
            return;
        }
        applySearchProgress(start, true);
        final int myGen = gen;
        final ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        configureAnimation(a, part);
        a.addUpdateListener(va -> {
            if (!attached || myGen != gen || searchAnim != a) {
                return;
            }
            float f = (float) va.getAnimatedValue();
            applySearchProgress(start + (target - start) * f, false);
            if (f >= 1f && sel >= 0) {
                scrollToSelection();
            }
        });
        searchAnim = a;
        a.start();
    }

    /** NaN — отдельного поиска нет. Используем тот же снимок вкладки, что и для индикатора. */
    private float searchVisibilityTarget(String selected) {
        if (search == null) return Float.NaN;
        if (host instanceof PreviewHost preview && preview.hideSearch) return 0f;
        if (!FloatingDockConfig.bool("search_chats_only")) return 1f;
        // при промежуточном состоянии штатных вкладок сохраняем последнее решение
        if (selected == null) return searchTarget;
        // любой другой раздел скрывает поиск, включая новые/неизвестные вкладки
        return selected.equals("chats") ? 1f : 0f;
    }

    private float stockSearchTarget(String selected) {
        float target = searchVisibilityTarget(selected);
        return target == searchTarget ? Float.NaN : target;
    }

    // ---------------------------------------------------------------- анимация выбора
    private void applyProgress() {
        if (prog.length != slots.size()) {
            return;
        }
        int n = prog.length;
        if (n == 0) {
            return;
        }
        if (applied.length != n) {
            applied = new float[n];
            Arrays.fill(applied, Float.NaN);
        }
        float minimum = Math.min((float) dp(48), (float) rowInner / n);
        float sum = 0, widthsSum = 0;
        for (int i = 0; i < n; i++) {
            float p = Math.max(0f, Math.min(1f, prog[i]));
            float selected = i < selW.length ? selW[i] : minimum;
            sum += p;
            widthsSum += minimum + (selected - minimum) * p;
        }
        float spare = Math.max(0f, rowInner - widthsSum) / Math.max(0.000001f, n - sum);
        for (int i = 0; i < n; i++) {
            Slot s = slots.get(i);
            float p = Math.max(0f, Math.min(1f, prog[i]));
            float selected = i < selW.length ? selW[i] : minimum;
            // сначала резервируем место обеим раскрытым подписям, остаток отдаём другим кнопкам
            float weight = minimum + (selected - minimum) * p + spare * (1f - p);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) s.slot.getLayoutParams();
            if (Math.abs(lp.weight - weight) >= 0.0005f) {
                lp.weight = weight;
                s.slot.setLayoutParams(lp);
            }
            // подписи обновляем только у меняющихся вкладок
            if (!Float.isNaN(applied[i]) && Math.abs(applied[i] - p) < 0.0005f) {
                continue;
            }
            applied[i] = p;
            LinearLayout.LayoutParams tlp = (LinearLayout.LayoutParams) s.labelHolder.getLayoutParams();
            int labelWidth = (int) (s.labelW * p);
            int margin = s.labelW > 0 ? (int) (labelGap * p) : 0;
            if (tlp.width != labelWidth || tlp.leftMargin != margin) {
                tlp.width = labelWidth;
                tlp.leftMargin = margin;
                s.labelHolder.setLayoutParams(tlp);
            }
            // TextView сохраняет конечную ширину: ellipsis не пересчитывается на каждом кадре
            float a = Math.max(0f, Math.min(1f, (p - 0.15f) / 0.85f));
            s.tv.setAlpha(a * a * (3f - 2f * a));
            s.tv.setTranslationX(-labelGap * (1f - p));
            s.img.setScaleX(1f + (iconScale - 1f) * p);
            s.img.setScaleY(s.img.getScaleX());
            s.img.setTranslationY(-iconLift * p);
        }
        syncIndicator();
    }

    private static int durationFor(String part) {
        if (!MaterialMotion.enabled() || !FloatingDockConfig.bool("animations") || !FloatingDockConfig.bool("animate_" + part)) return 0;
        if (FloatingDockConfig.num("animation_ms") == 0) return 0;
        int custom = FloatingDockConfig.num(part + "_ms");
        return custom > 0 ? custom : FloatingDockConfig.num("animation_ms");
    }

    private void configureAnimation(ValueAnimator a, String part) {
        a.setDuration(durationFor(part));
        int curve = FloatingDockConfig.num("animation_curve");
        try {
            if (curve == 0) {
                a.setInterpolator(new PathInterpolator(0.4f, 0f, 0.2f, 1f));
            } else if (curve == 1) {
                a.setInterpolator(new DecelerateInterpolator(1.6f));
            } else if (curve == 3 || curve == 4) {
                a.setInterpolator(curve == 3 ? new PathInterpolator(.25f, .1f, .25f, 1f) : new PathInterpolator(.1f, .7f, .15f, 1f));
            } else {
                a.setInterpolator(new LinearInterpolator());
            }
        } catch (Throwable e) {
            a.setInterpolator(new DecelerateInterpolator(1.6f));
        }
    }

    private void animateTo(final float[] targets) {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        final float[] start = prog.clone();
        final int myGen = gen;
        int duration = durationFor("selection");
        if (!FloatingDockConfig.bool("animations") || duration == 0) {
            prog = targets;
            applyProgress();
            return;
        }
        boolean same = start.length == targets.length;
        if (same) {
            for (int i = 0; i < start.length; i++) {
                if (Math.abs(start[i] - targets[i]) >= 0.001f) {
                    same = false;
                    break;
                }
            }
        }
        if (same) {
            return;
        }
        final ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        configureAnimation(a, "selection");
        a.addUpdateListener(va -> {
            if (!attached || myGen != gen || anim != a || start.length != targets.length || prog.length != start.length) {
                return;
            }
            float f = (float) va.getAnimatedValue();
            for (int i = 0; i < prog.length; i++) {
                prog[i] = start[i] + (targets[i] - start[i]) * f;
            }
            applyProgress();
            if (f >= 1f && sel >= 0) {
                scrollToSelection();
            }
        });
        anim = a;
        a.start();
    }

    private void refreshSelection(boolean force, int idx, boolean repaintOnly) {
        if (slots.isEmpty() || colors == null) {
            return;
        }
        if (force && anim != null) {
            anim.cancel();
            anim = null;
        }
        // кнопки из NO_LABEL_KEYS не получают выделение и подпись — остаются на прежней вкладке
        if (idx != NONE && idx >= 0 && idx < keys.size() && noLabel(keys.get(idx))) {
            idx = NONE;
        }
        if (idx != NONE) {
            if (idx < -1 || idx >= keys.size()) {
                return;
            }
            sel = idx;
        }
        int prev = painted;
        ArrayList<Integer> todo = new ArrayList<>();
        if (force || repaintOnly || prev == -2) {
            for (int i = 0; i < slots.size(); i++) {
                todo.add(i);
            }
        } else {
            if (prev >= 0 && prev < slots.size()) {
                todo.add(prev);
            }
            if (sel >= 0 && sel < slots.size() && sel != prev) {
                todo.add(sel);
            }
        }
        for (int i : todo) {
            Slot s = slots.get(i);
            boolean selected = i == sel;
            s.slot.setSelected(selected);
            int rgb = selected ? colors.sel : colors.unsel;
            Integer customColor = FloatingDockConfig.parseHex(FloatingDockConfig.str("button_color_" + keys.get(i)));
            if (!selected && customColor != null) rgb = FloatingDockConfig.bool("auto_contrast")
                    ? FloatingDockStyle.readable(customColor, colors.bar, colors.barEnd) : customColor;
            s.img.setImageDrawable(FloatingDockIcons.icon(getContext(), keys.get(i), rgb, selected, iconPx));
            s.tv.setTextColor(FloatingDockStyle.opaque(rgb));
        }
        painted = sel;
        if (repaintOnly) {
            return;
        }
        float[] targets = new float[slots.size()];
        for (int i = 0; i < targets.length; i++) {
            targets[i] = i == sel ? 1f : 0f;
        }
        if (force || prog.length != targets.length) {
            prog = targets;
            applied = new float[0];
            applyProgress();
        } else {
            animateTo(targets);
        }
        if (prev != sel && sel >= 0) {
            scrollToSelection();
        }
    }

    private void scrollToSelection() {
        final int myGen = gen;
        AndroidUtilities.runOnUIThread(() -> {
            if (!attached || myGen != gen || sel < 0 || sel >= slots.size() || scroller == null) {
                return;
            }
            View slot = slots.get(sel).slot;
            int left = slot.getLeft();
            int right = left + slot.getWidth();
            int scroll = scroller.getScrollX();
            int viewport = scroller.getWidth();
            if (viewport <= 0) return;
            if (right - left > viewport) {
                // On an extremely small window choose a stable leading edge.
                // Trying to reveal both ends would oscillate on consecutive frames.
                if (left != scroll) scroller.smoothScrollTo(left, 0);
            } else if (left < scroll) {
                scroller.smoothScrollTo(left, 0);
            } else if (right > scroll + viewport) {
                scroller.smoothScrollTo(Math.max(0, right - viewport), 0);
            }
        }, 32);
    }

    // ---------------------------------------------------------------- выбор штатной вкладки
    private String navigationSelection() {
        String selected = host.getSelectedStockKey();
        if (requestKey != null) {
            // ждём только старую вкладку конкретного перехода; подтверждение цели
            // сразу разрешает последующие свайпы, даже в том же кадре
            boolean waiting = !requestKey.equals(selected)
                    && (selected == null || selected.equals(requestOrigin))
                    && System.currentTimeMillis() < requestDeadline;
            if (waiting) {
                return null;
            }
            requestKey = null;
        }
        return selected;
    }

    /** Индекс нашей кнопки, соответствующей выбранной штатной вкладке, или NONE. */
    private int stockSelTarget(String selected) {
        if (selected == null) {
            return NONE;
        }
        if (noLabel(selected) && stockKeys.contains(selected)) {
            return NONE;
        }
        int mine = -1;
        for (int i = 0; i < keys.size(); i++) {
            if (keys.get(i).equals(selected) && !noLabel(selected)) {
                mine = i;
                break;
            }
        }
        return mine != sel ? mine : NONE;
    }

    private void checkSelectionAsync() {
        if (selPending || slots.isEmpty()) {
            return;
        }
        String selected = navigationSelection();
        if (stockSelTarget(selected) == NONE && Float.isNaN(stockSearchTarget(selected))) {
            return;
        }
        selPending = true;
        final int myGen = gen;
        AndroidUtilities.runOnUIThread(() -> {
            selPending = false;
            if (!attached || myGen != gen) {
                return;
            }
            try {
                String actual = navigationSelection();
                int target = stockSelTarget(actual);
                if (target != NONE) {
                    refreshSelection(false, target, false);
                }
                float st = stockSearchTarget(actual);
                if (!Float.isNaN(st)) {
                    setSearchVisible(st > 0.5f, false);
                }
            } catch (Throwable e) {
                Log.w(TAG, "selection error", e);
            }
        }, 16);
    }

    // ---------------------------------------------------------------- синхронизация со стоком
    private void sync() {
        View stock = host.getStockView();
        if (stock == null || slots.isEmpty()) {
            return;
        }
        stockAlpha = Math.max(0f, Math.min(1f, stock.getAlpha()));
        setAlpha(stockAlpha);
        setTranslationX(stock.getTranslationX());
        setTranslationY(stock.getTranslationY());
        setScaleX(stock.getScaleX());
        setScaleY(stock.getScaleY());
        int visibility = stock.getVisibility();
        if (getVisibility() != visibility) {
            setVisibility(visibility);
        }
        boolean enabled = stockAlpha > 0.01f && visibility == VISIBLE;
        if (isEnabled() != enabled) {
            setEnabled(enabled);
            for (Slot s : slots) {
                s.slot.setEnabled(enabled);
            }
        }
        syncSearchInteraction();
        if (!enabled) {
            dismissPopup();
        }
        if (!building) {
            syncFabs();
        }
        syncIndicator();
        checkSelectionAsync();
    }

    private void syncBadges() {
        boolean show = FloatingDockConfig.bool("show_badges");
        for (int i = 0; i < slots.size() && i < keys.size(); i++) {
            Slot s = slots.get(i);
            String text = "";
            if (show && stockKeys.contains(keys.get(i))) {
                CharSequence value = host.getStockCounter(keys.get(i));
                if (value != null) {
                    text = value.toString().trim();
                    if (text.length() > 6) {
                        text = text.substring(0, 6);
                    }
                }
            }
            if (text.equals(s.badgeText)) {
                continue;
            }
            s.badgeText = text;
            s.badge.setText(FloatingDockConfig.num("badge_style") == 1 ? "" : text);
            s.badge.setVisibility(text.isEmpty() ? GONE : VISIBLE);
            s.slot.setContentDescription(labelOf(keys.get(i)) + (text.isEmpty() ? "" : ", " + text));
        }
    }

    private void applyColors(FloatingDockStyle.Colors fresh) {
        colors = fresh;
        scroller.setBackground(FloatingDockStyle.barBackground(fresh));
        if (search != null) {
            int fg = FloatingDockStyle.searchPalette(fresh)[1];
            search.setBackground(FloatingDockStyle.searchBackground(fresh, searchSize, -1));
            int sis = FloatingDockStyle.searchIconSize(searchSize, -1);
            searchImage.setImageDrawable(FloatingDockIcons.icon(getContext(), "search", fg, false, sis));
            FloatingDockStyle.searchFeedback(search, fresh, searchSize, -1);
        }
        for (Slot s : slots) {
            Drawable bg = s.badge.getBackground();
            if (bg instanceof GradientDrawable) {
                ((GradientDrawable) bg).setColor(FloatingDockStyle.opaque(fresh.badge));
            }
            s.badge.setTextColor(FloatingDockStyle.opaque(fresh.badgeText));
        }
        updateIndicatorPaint(indicator, fresh);
        refreshSelection(false, NONE, true);
    }

    private boolean canScheduleTick() {
        // A hidden dock may need to mirror the stock bar again. Only stop for
        // its window, not the dock's own (or an ancestor View's) visibility.
        return attached && thumbnail == null && tickWindowVisible && getWindowVisibility() == VISIBLE;
    }

    private void scheduleTick(long delay) {
        if (!canScheduleTick()) {
            return;
        }
        AndroidUtilities.cancelRunOnUIThread(tickRunnable);
        AndroidUtilities.runOnUIThread(tickRunnable, delay);
    }

    private void tick() {
        if (!canScheduleTick()) {
            return;
        }
        try {
            tickN++;
            if (slots.isEmpty()) {
                buildLater();
                scheduleTick(500);
                return;
            }
            ensureObserver();
            refreshFabSources();
            sync();
            syncBadges();
            String selected = navigationSelection();
            int target = stockSelTarget(selected);
            if (target != NONE) {
                refreshSelection(false, target, false);
            }
            float st = stockSearchTarget(selected);
            if (!Float.isNaN(st)) {
                setSearchVisible(st > 0.5f, false);
            }
            // размеры и состав требуют пересборки; устойчивые цвета применяем к существующим drawable
            boolean rebuild = false;
            ViewGroup container = (ViewGroup) getParent();
            if (!FloatingDockConfig.signature().equals(settingsSig)) {
                rebuild = true;
            } else if (container != null && container.getWidth() > 0 && !layoutSignature(container).equals(layoutSig)) {
                rebuild = true;
            }
            if (tickN % 2 == 0) {
                FloatingDockStyle.Colors fresh = FloatingDockStyle.compute(resourcesProvider);
                if (!fresh.equals(colors)) {
                    if (fresh.equals(colorPending)) {
                        applyColors(fresh);
                        colorPending = null;
                        dismissPopup();
                    } else {
                        colorPending = fresh;
                    }
                } else {
                    colorPending = null;
                }
            }
            if (rebuild) {
                build();
            }
        } catch (Throwable e) {
            Log.w(TAG, "tick error", e);
        }
        scheduleTick(500);
    }

    // ---------------------------------------------------------------- нажатия
    private boolean isCurrentSearch(View source) {
        return attached && !building && source != null && source == search && isEnabled()
                && source.isAttachedToWindow() && source.isEnabled() && source.isShown()
                && Boolean.TRUE.equals(searchInteractive);
    }

    private boolean isCurrentSlot(int idx, View source) {
        return attached && !building && isEnabled() && idx >= 0 && idx < keys.size() && idx < slots.size()
                && source != null && source == slots.get(idx).slot && source.isAttachedToWindow()
                && source.isEnabled() && source.isShown();
    }

    private void onSearchClick(View source) {
        if (isCurrentSearch(source)) {
            haptic(search);
            performKey("search");
        }
    }

    private boolean onSearchLongClick(View source) {
        if (!isCurrentSearch(source)) {
            return false;
        }
        if (host instanceof PreviewHost) return showTabMenu("search", search);
        int mode = FloatingDockConfig.num("long_press");
        if (mode == 0) {
            return showTabMenu("search", search);
        }
        if (mode == 1) {
            openEditor();
            return true;
        }
        return mode == 2;
    }

    private void onTabClick(int idx, View source) {
        if (!isCurrentSlot(idx, source)) {
            return;
        }
        try {
            haptic(slots.get(idx).slot);
            performKey(keys.get(idx));
        } catch (Throwable e) {
            Log.w(TAG, "click error", e);
        }
    }

    private boolean onTabLongClick(int idx, View source) {
        try {
            if (!isCurrentSlot(idx, source)) {
                return false;
            }
            String key = keys.get(idx);
            if (host instanceof PreviewHost) return showTabMenu(key, slots.get(idx).slot);
            int mode = FloatingDockConfig.num("long_press");
            if (mode == 0) {
                return showTabMenu(key, slots.get(idx).slot);
            }
            if (mode == 1) {
                openEditor();
                return true;
            }
            if (mode == 2) {
                return true; // удержание не превращается в обычный клик
            }
            if (!stockKeys.contains(key)) {
                return false;
            }
            return host.nativeLongClick(key, slots.get(idx).slot);
        } catch (Throwable e) {
            Log.w(TAG, "long click error", e);
            return false;
        }
    }

    private void performKey(String key) {
        if (!attached) {
            return;
        }
        dismissPopup();
        actionToken = new Object();
        if (host instanceof PreviewHost preview) {
            preview.hideSearch = false;
            preview.clickStockTab(key);
            checkSelectionAsync();
            return;
        }
        if (stockKeys.contains(key)) {
            if ("settings".equals(key)) {
                // The dock is also the only Settings entry on some layouts. Keep
                // a native fragment route if its pager cannot accept navigation.
                try {
                    if (requestStockTab(key)) return;
                } catch (RuntimeException error) {
                    org.telegram.messenger.FileLog.e(error);
                }
                if (!"settings".equals(host.getSelectedStockKey())) openSettingsScreen();
            } else {
                requestStockTab(key);
            }
        } else {
            runAction(key);
        }
    }

    private void openSettingsScreen() {
        if (!attached) return;
        BaseFragment fragment = host.getFragment();
        if (fragment == null || fragment.isFinished) return;
        actionToken = new Object();
        SettingsActivity settings = new SettingsActivity();
        settings.setCurrentAccount(host.getCurrentAccount());
        try {
            fragment.presentFragment(settings);
        } catch (RuntimeException error) {
            org.telegram.messenger.FileLog.e(error);
        }
    }

    private boolean requestStockTab(String key) {
        if (!stockKeys.contains(key)) {
            return false;
        }
        if (noLabel(key)) {
            return host.clickStockTab(key);
        }
        requestKey = key;
        requestOrigin = host.getSelectedStockKey();
        requestDeadline = System.currentTimeMillis() + 600;
        float st = searchVisibilityTarget(key);
        if (!Float.isNaN(st)) {
            setSearchVisible(st > 0.5f, false);
        }
        if (keys.contains(key)) {
            refreshSelection(false, keys.indexOf(key), false);
        }
        boolean accepted;
        try {
            accepted = host.clickStockTab(key);
        } catch (Throwable e) {
            requestKey = null;
            checkSelectionAsync();
            throw e;
        }
        if (!accepted) {
            requestKey = null;
            checkSelectionAsync();
        }
        navigationSelection();
        return accepted;
    }

    // ---------------------------------------------------------------- действия, которых нет в штатном баре
    private void runAction(String key) {
        if (isFabKey(key)) {
            final View view = discoverFabs().get(key);
            if (view == null) {
                log("native action unavailable: " + key);
                return;
            }
            withDialogs(da -> {
                if (discoverFabs().get(key) == view) {
                    view.performClick();
                }
            });
            return;
        }
        BaseFragment frag = host.getFragment();
        if (frag == null) {
            return;
        }
        int account = host.getCurrentAccount();
        UserConfig uc = UserConfig.getInstance(account);
        switch (key) {
            case "saved": {
                Bundle b = new Bundle();
                b.putLong("user_id", uc.getClientUserId());
                frag.presentFragment(new ChatActivity(b));
                break;
            }
            case "chats":
                frag.presentFragment(new DialogsActivity(new Bundle()));
                break;
            case "archive": {
                Bundle b = new Bundle();
                b.putInt("folderId", 1);
                frag.presentFragment(new DialogsActivity(b));
                break;
            }
            case "contacts":
                frag.presentFragment(new ContactsActivity(new Bundle()));
                break;
            case "settings":
                openSettingsScreen();
                break;
            case "profile": {
                Bundle b = new Bundle();
                b.putLong("user_id", uc.getClientUserId());
                b.putBoolean("my_profile", true);
                frag.presentFragment(new ProfileActivity(b));
                break;
            }
            case "plugins":
                openPlugins(frag);
                break;
            case "calls":
                frag.presentFragment(new CallLogActivity());
                break;
            case "search":
                withDialogs(this::openSearch);
                break;
            default:
                break;
        }
    }

    private interface DialogsAction {
        void run(DialogsActivity da);
    }

    /** Дожидаемся вкладки чатов; отложенное действие отменяется следующим нажатием. */
    private void withDialogs(final DialogsAction action) {
        DialogsActivity da = host.getDialogsActivity();
        boolean chatsSelected = "chats".equals(host.getSelectedStockKey());
        if (da != null && (chatsSelected || !stockKeys.contains("chats"))) {
            action.run(da);
            return;
        }
        final Object token = actionToken;
        final int account = host.getCurrentAccount();
        if (stockKeys.contains("chats")) {
            requestStockTab("chats");
        } else {
            runAction("chats");
        }
        final int[] attemptCounter = {0};
        final Runnable[] retry = new Runnable[1];
        retry[0] = () -> {
            if (!attached || token != actionToken || account != host.getCurrentAccount()) {
                return;
            }
            DialogsActivity current = host.getDialogsActivity();
            boolean selected = "chats".equals(host.getSelectedStockKey());
            if (selected && selected(current)) {
                action.run(current);
            } else if (attemptCounter[0]++ < 12) {
                AndroidUtilities.runOnUIThread(retry[0], 40);
            } else {
                log("action: chats did not become visible");
            }
        };
        AndroidUtilities.runOnUIThread(retry[0], 200);
    }

    private static boolean selected(DialogsActivity da) {
        return da != null;
    }

    private void openSearch(DialogsActivity da) {
        if (da == null) {
            return;
        }
        try {
            // публичный метод также включает watcher поля поиска
            Method m = da.getClass().getMethod("search", String.class, boolean.class);
            m.invoke(da, "", true);
            return;
        } catch (Throwable ignore) {
        }
        Class<?> cls = da.getClass();
        while (cls != null) {
            Method[] methods = cls.getDeclaredMethods();
            Arrays.sort(methods, (a, b) -> a.getParameterTypes().length - b.getParameterTypes().length);
            for (Method m : methods) {
                if (!"showSearch".equals(m.getName())) {
                    continue;
                }
                Class<?>[] types = m.getParameterTypes();
                if (types.length < 1 || types.length > 4) {
                    continue;
                }
                boolean allBool = true;
                for (Class<?> t : types) {
                    if (t != boolean.class) {
                        allBool = false;
                        break;
                    }
                }
                if (!allBool) {
                    continue;
                }
                Object[] args = new Object[types.length];
                boolean[] defaults = {true, false, true, false};
                for (int i = 0; i < args.length; i++) {
                    args[i] = defaults[i];
                }
                try {
                    m.setAccessible(true);
                    m.invoke(da, args);
                    return;
                } catch (Throwable e) {
                    log("showSearch failed: " + e);
                }
            }
            cls = cls.getSuperclass();
        }
        log("search: no usable showSearch method");
    }

    private static final String[] PLUGINS_CLASSES = {
            "app.exteraless.plugins.ui.PluginsActivity",
            "app.exteraless.plugins.PluginsActivity",
            "com.exteragram.messenger.plugins.ui.PluginsActivity",
            "com.exteragram.messenger.plugins.PluginsActivity",
            "com.exteragram.messenger.preferences.PluginsActivity",
            "com.exteragram.messenger.plugins.ui.PluginsPreferencesActivity",
    };

    private void openPlugins(BaseFragment frag) {
        for (String name : PLUGINS_CLASSES) {
            Class<?> cls;
            try {
                cls = Class.forName(name);
            } catch (Throwable e) {
                continue;
            }
            try {
                Object o = cls.getConstructor().newInstance();
                frag.presentFragment((BaseFragment) o);
                return;
            } catch (Throwable ignore) {
            }
            try {
                Object o = cls.getConstructor(Bundle.class).newInstance(new Bundle());
                frag.presentFragment((BaseFragment) o);
                return;
            } catch (Throwable ignore) {
            }
        }
        try {
            Toast.makeText(getContext(), FloatingDockConfig.tr("Экран плагинов не найден", "Plugins screen not found"),
                    Toast.LENGTH_SHORT).show();
        } catch (Throwable ignore) {
        }
    }

    private void openEditor() {
        BaseFragment fragment = host.getFragment();
        if (!attached || fragment == null || fragment.isFinished || host instanceof PreviewHost) return;
        dismissPopup();
        FloatingDockEditor.ButtonsActivity settings = new FloatingDockEditor.ButtonsActivity();
        settings.setCurrentAccount(host.getCurrentAccount());
        fragment.presentFragment(settings);
    }

    // ---------------------------------------------------------------- меню по долгому нажатию
    private void dismissPopup() {
        if (menuGesture != null) {
            menuGesture.finish();
            menuGesture = null;
        }
        PopupWindow p = popup;
        popup = null;
        if (p != null) {
            try {
                p.dismiss();
            } catch (Throwable ignore) {
            }
        }
    }

    private List<Entry> accountEntries() {
        ArrayList<long[]> order = new ArrayList<>();
        final int current = host.getCurrentAccount();
        ArrayList<Entry> entries = new ArrayList<>();
        HashMap<Integer, Entry> byAccount = new HashMap<>();
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (tw.nekomimi.nekogram.helpers.PasscodeHelper.isAccountHidden(account)) {
                continue;
            }
            UserConfig config = UserConfig.getInstance(account);
            if (!config.isClientActivated()) {
                continue;
            }
            TLRPC.User user = config.getCurrentUser();
            String name = user == null ? "" : UserObject.getUserName(user);
            if (name == null || name.trim().isEmpty()) {
                name = FloatingDockConfig.tr("Аккаунт", "Account");
            }
            final int acc = account;
            Entry e = new Entry();
            e.id = "account_" + account;
            e.label = name.trim();
            e.account = account;
            e.selected = account == current;
            e.action = () -> switchAccount(acc);
            byAccount.put(account, e);
            order.add(new long[]{config.loginTime, account});
        }
        Collections.sort(order, (a, b) -> Long.compare(a[0], b[0]));
        for (long[] o : order) {
            entries.add(byAccount.get((int) o[1]));
        }
        return entries;
    }

    private void switchAccount(int account) {
        if (attached && account != host.getCurrentAccount() && UserConfig.getInstance(account).isClientActivated()
                && !tw.nekomimi.nekogram.helpers.PasscodeHelper.isAccountHidden(account)) {
            dismissPopup();
            LaunchActivity.instance.switchToAccount(account, true);
        }
    }

    private List<Entry> folderEntries(TextView measure) {
        ArrayList<Entry> result = new ArrayList<>();
        try {
            int account = host.getCurrentAccount();
            ArrayList<MessagesController.DialogFilter> filters = MessagesController.getInstance(account).getDialogFilters();
            if (filters == null) {
                return result;
            }
            for (MessagesController.DialogFilter folder : filters) {
                final int folderId = folder.id;
                CharSequence label = folder.isDefault() ? FloatingDockConfig.tr("Все чаты", "All chats") : folder.name;
                if (!folder.isDefault() && label != null && measure != null) {
                    label = Emoji.replaceEmoji(label, measure.getPaint().getFontMetricsInt(), false);
                }
                int count = folder.isDefault() ? MessagesStorage.getInstance(account).getMainUnreadCount() : folder.unreadCount;
                if (count > 0) {
                    label = TextUtils.concat(label == null ? "" : label, " · " + count);
                }
                Entry e = new Entry();
                e.id = "folder_" + folderId;
                e.label = label;
                e.icon = "chats";
                e.action = () -> host.openFolder(folderId);
                result.add(e);
            }
        } catch (Throwable e) {
            log("folders unavailable: " + e);
        }
        return result;
    }

    private Entry entry(String actionKey, String label) {
        final String k = actionKey;
        Entry e = new Entry();
        e.id = actionKey;
        e.label = label != null ? label : labelOf(actionKey);
        e.icon = actionKey;
        // Long-press Settings is an independent way into the same screen when
        // the embedded pager is unavailable (e.g. the drawer hides Settings).
        e.action = "settings".equals(k) && !(host instanceof PreviewHost)
                ? this::openSettingsScreen : () -> performKey(k);
        return e;
    }

    private List<Entry> menuEntries(String key, TextView measure) {
        ArrayList<Entry> entries = new ArrayList<>();
        if (host instanceof PreviewHost) {
            entries.add(entry(key, null));
            for (String other : new String[]{"chats", "saved", "search"}) {
                if (!other.equals(key)) entries.add(entry(other, null));
            }
            return entries;
        }
        switch (key) {
            case "profile":
                try {
                    entries.addAll(accountEntries());
                    int limit = UserConfig.hasPremiumOnAccounts()
                            ? UserConfig.MAX_ACCOUNT_COUNT : UserConfig.MAX_ACCOUNT_DEFAULT_COUNT;
                    if (UserConfig.getActivatedAccountsCount() < limit) {
                        Entry add = new Entry();
                        add.addAccount = true;
                        add.label = LocaleController.getString(R.string.AddAccount);
                        add.action = () -> {
                            if (LaunchActivity.instance == null || UserConfig.getActivatedAccountsCount() >= limit) return;
                            for (int slot = UserConfig.MAX_ACCOUNT_COUNT - 1; slot >= 0; slot--) {
                                if (!UserConfig.getInstance(slot).isClientActivated()) {
                                    LaunchActivity.instance.presentFragment(new LoginActivity(slot));
                                    return;
                                }
                            }
                        };
                        entries.add(add);
                    }
                } catch (Throwable e) {
                    log("account list unavailable: " + e);
                }
                entries.add(entry("profile", FloatingDockConfig.tr("Открыть профиль", "Open profile")));
                entries.add(entry("saved", null));
                entries.add(entry("settings", null));
                break;
            case "chats":
                if (fabSources.containsKey("compose")) {
                    entries.add(entry("compose", null));
                }
                entries.addAll(folderEntries(measure));
                entries.add(entry("archive", null));
                entries.add(entry("saved", null));
                entries.add(entry("search", null));
                break;
            case "compose":
            case "story":
                for (String k : new String[]{"compose", "story"}) {
                    if (fabSources.containsKey(k)) {
                        entries.add(entry(k, null));
                    }
                }
                break;
            case "search":
                entries.add(entry("search", null));
                entries.add(entry("archive", null));
                entries.add(entry("saved", null));
                break;
            default:
                entries.add(entry(key, null));
                entries.add(entry("saved", null));
                break;
        }
        Entry editor = new Entry();
        editor.id = "editor";
        editor.label = FloatingDockConfig.tr("Настроить панель", "Customize the dock");
        editor.icon = "settings";
        editor.action = this::openEditor;
        entries.add(editor);
        return entries;
    }

    private View pressedDockButton;
    private DockMenuGesture menuGesture;

    private boolean onDockTouch(View view, MotionEvent event) {
        int action = event.getActionMasked();
        boolean release = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                || action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP;
        if (action == MotionEvent.ACTION_DOWN || release) {
            float restingScale = view == search && FloatingDockConfig.num("search_motion") == 1
                    ? .65f + .35f * searchProgress : 1f;
            view.animate().cancel();
            if (MaterialMotion.enabled() && FloatingDockConfig.bool("animations") && FloatingDockConfig.num("animation_ms") > 0) {
                float scale = action == MotionEvent.ACTION_DOWN ? restingScale * .96f : restingScale;
                view.animate().scaleX(scale).scaleY(scale).setDuration(release ? 120 : 90).start();
            } else {
                // System/power-saving motion may turn off between DOWN and UP.
                view.setScaleX(restingScale);
                view.setScaleY(restingScale);
            }
        }
        if (action == MotionEvent.ACTION_DOWN || release) {
            final boolean ownsIndicator = action == MotionEvent.ACTION_DOWN && sel >= 0 && sel < slots.size()
                    && view == slots.get(sel).slot && indicatorStyle == 0 && indicatorRadius == 0;
            if (ownsIndicator && indicatorPress == null) {
                indicatorPress = new MaterialSpring(this, MaterialSpring.Speed.FAST, false, 0f, ignored -> syncIndicator());
            }
            if (indicatorPress != null) {
                if (MaterialMotion.enabled() && FloatingDockConfig.bool("animations") && FloatingDockConfig.num("animation_ms") > 0) {
                    indicatorPress.animateTo(ownsIndicator ? 1f : 0f);
                } else {
                    indicatorPress.snapTo(0f);
                }
            }
        }
        if (action == MotionEvent.ACTION_DOWN) pressedDockButton = view;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                || action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP) pressedDockButton = null;
        return menuGesture != null && menuGesture.anchor == view && menuGesture.handle(event);
    }

    private final class DockMenuGesture {
        final PopupWindow window;
        final View anchor;
        final ScrollView scroll;
        final LinearLayout rows;
        final Rect bounds = new Rect();
        final int[] location = new int[2];
        View hovered;
        boolean leftAnchor;
        boolean finished;

        SpringAnimation revealSpring;

        DockMenuGesture(PopupWindow window, View anchor, ScrollView scroll, LinearLayout rows) {
            this.window = window;
            this.anchor = anchor;
            this.scroll = scroll;
            this.rows = rows;
        }

        boolean contains(View view, float x, float y) {
            view.getLocationOnScreen(location);
            bounds.set(location[0], location[1], location[0] + view.getWidth(), location[1] + view.getHeight());
            return bounds.contains((int) x, (int) y);
        }

        boolean handle(MotionEvent event) {
            if (finished) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_CANCEL || event.getPointerCount() != 1) {
                dismissPopup();
                return true;
            }
            float x = event.getRawX(), y = event.getRawY();
            leftAnchor |= !contains(anchor, x, y);
            View row = null;
            if (leftAnchor) {
                if (revealSpring != null) revealSpring.cancel();
                scroll.animate().cancel();
                scroll.setAlpha(1f);
                scroll.setScaleY(1f);
                scroll.setTranslationY(0f);
                if (contains(scroll, x, y)) {
                    // Hit-test layout bounds, not the animated (pressed) row bounds.
                    // The finger must retain its selection even as the row shrinks.
                    rows.getLocationOnScreen(location);
                    float rowX = x - location[0], rowY = y - location[1];
                    for (int i = 1; i < rows.getChildCount(); i++) {
                        View candidate = rows.getChildAt(i);
                        if (candidate.isClickable() && rowX >= candidate.getLeft() && rowX < candidate.getRight()
                                && rowY >= candidate.getTop() && rowY < candidate.getBottom()) {
                            row = candidate;
                            break;
                        }
                    }
                }
            }
            if (hovered != row) {
                if (hovered != null) hovered.setPressed(false);
                hovered = row;
                if (row != null) {
                    row.setPressed(true);
                    haptic(row);
                }
            }
            if (action == MotionEvent.ACTION_UP) {
                finish();
                if (row != null) row.performClick();
                else if (leftAnchor) dismissPopup();
                else {
                    window.setFocusable(true);
                    window.update();
                }
            }
            return true;
        }

        void finish() {
            finished = true;
            if (hovered != null) hovered.setPressed(false);
            anchor.setPressed(false);
            anchor.cancelLongPress();
            ViewParent parent = anchor.getParent();
            if (parent != null) parent.requestDisallowInterceptTouchEvent(false);
        }
    }

    private View accountAvatar(Context context, Entry entry, PlayerColors palette) {
        final TLRPC.User user = UserConfig.getInstance(entry.account).getCurrentUser();
        BackupImageView avatar = new BackupImageView(context) {
            private final Path outer = new Path();
            private final Path inner = new Path();

            @Override
            protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                super.onSizeChanged(w, h, oldw, oldh);
                float r = Math.min(w, h) / 2f;
                outer.rewind();
                inner.rewind();
                if (entry.selected) {
                    ExpressiveSettings.cookie(outer, w / 2f, h / 2f, r, 8, .079f);
                    ExpressiveSettings.cookie(inner, w / 2f, h / 2f, r - dp(2), 8, .079f);
                } else {
                    inner.addCircle(w / 2f, h / 2f, r - dp(2), Path.Direction.CW);
                }
            }

            @Override
            protected void onDraw(Canvas canvas) {
                int save = canvas.save();
                if (entry.selected) {
                    canvas.clipPath(outer);
                    canvas.drawColor(palette.primary);
                }
                canvas.clipPath(inner);
                super.onDraw(canvas);
                canvas.restoreToCount(save);
            }
        };
        AvatarDrawable fallback = new AvatarDrawable();
        if (user != null) fallback.setInfo(entry.account, user);
        avatar.getImageReceiver().setCurrentAccount(entry.account);
        avatar.setForUserOrChat(user, fallback);
        return avatar;
    }

    private boolean showTabMenu(String key, View anchor) {
        if (!attached || anchor == null || !anchor.isAttachedToWindow()) {
            return false;
        }
        dismissPopup();
        final Context ctx = anchor.getContext();
        final FloatingDockStyle.Colors c = colors != null ? colors : FloatingDockStyle.compute(resourcesProvider);
        final PlayerColors palette = "profile".equals(key) && !(host instanceof PreviewHost)
                ? PlayerColors.fromTheme(resourcesProvider) : null;
        final int textColor = palette == null ? FloatingDockStyle.readable(c.unsel, c.bar) : palette.onSurface;

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(VERTICAL);
        card.setPadding(dp(8), dp(8), dp(8), dp(8));
        int radius = dp(FloatingDockConfig.num("menu_radius"));
        GradientDrawable background = FloatingDockStyle.pill(palette == null ? c.bar : palette.surfaceContainer, radius);
        background.setCornerRadius(radius);
        background.setStroke(dp(FloatingDockConfig.num("border_width")), palette == null ? FloatingDockStyle.opaque(c.border) : palette.outlineVariant);

        TextView heading = new TextView(ctx);
        heading.setText(labelOf(key));
        heading.setTextSize(13f);
        heading.setTextColor(FloatingDockStyle.opaque(textColor));
        heading.setPadding(dp(12), dp(8), dp(12), dp(8));
        card.addView(heading, new LinearLayout.LayoutParams(-1, -2));

        List<Entry> entries = menuEntries(key, heading);
        final PopupWindow window = new PopupWindow(ctx);
        final Object myActionToken = actionToken;
        final int account = host.getCurrentAccount();

        for (final Entry entry : entries) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(4), dp(12), dp(4));
            row.setMinimumHeight(dp(FloatingDockConfig.num("menu_row_height")));
            row.setFocusable(true);
            boolean isAccount = entry.account >= 0;
            int rgb = entry.selected && palette != null ? palette.onSecondaryContainer : textColor;
            if (entry.selected) {
                row.setBackground(FloatingDockStyle.pill(palette.secondaryContainer, dp(18)));
                row.setSelected(true);
            }
            if (isAccount || entry.addAccount) {
                row.setMinimumHeight(dp(54));
            }
            // Every actionable row uses the same press/release motion as account rows,
            // including the pressed state supplied by the long-press drag gesture.
            if (durationFor("menu") > 0) ScaleStateListAnimator.apply(row, .035f, 1.15f);
            FloatingDockStyle.touchFeedback(row, rgb, dp(18), true);
            int menuIcons = FloatingDockConfig.num("menu_icon_style");
            View icon;
            if (isAccount) {
                icon = accountAvatar(ctx, entry, palette);
            } else {
                ImageView image = new ImageView(ctx);
                if (entry.addAccount) {
                    image.setImageResource(R.drawable.msg_addbot);
                    image.setColorFilter(palette.primary);
                } else {
                    image.setImageDrawable(FloatingDockIcons.icon(ctx, entry.icon, rgb, false, dp(22)));
                }
                if (menuIcons == 0 || entry.addAccount) {
                    image.setPadding(dp(6), dp(6), dp(6), dp(6));
                    image.setBackground(FloatingDockStyle.pill(palette == null ? c.indicator : palette.surfaceHigh, dp(16)));
                }
                icon = image;
            }
            icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            int menuIconSize = dp(palette != null ? 40 : menuIcons == 0 ? 32 : 24);
            boolean showIcon = palette != null || menuIcons != 2;
            if (showIcon) row.addView(icon, new LinearLayout.LayoutParams(menuIconSize, menuIconSize));
            TextView label = new TextView(ctx);
            label.setText(entry.label);
            label.setTextColor(FloatingDockStyle.opaque(rgb));
            label.setTextSize(15f);
            label.setMaxLines(2);
            label.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (showIcon) lp.setMarginStart(dp(12));
            row.addView(label, lp);
            if (isAccount) {
                TextView check = new TextView(ctx);
                check.setText("✓");
                check.setGravity(Gravity.CENTER);
                check.setTextColor(palette.primary);
                check.setVisibility(entry.selected ? VISIBLE : INVISIBLE);
                check.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.addView(check, new LinearLayout.LayoutParams(dp(26), -2));
            }
            row.setContentDescription(label.getText());
            row.setOnClickListener(v -> {
                if (window != popup || !attached) {
                    return;
                }
                if (isAccount || entry.addAccount) haptic(v);
                Runnable action = () -> {
                    if (window != popup) return;
                    dismissPopup();
                    if (attached && host.getCurrentAccount() == account && actionToken == myActionToken) entry.action.run();
                };
                if (palette != null && window.getContentView().isEnabled() && durationFor("menu") > 0) {
                    View content = window.getContentView();
                    content.setEnabled(false);
                    content.animate().cancel();
                    content.animate().alpha(0f).scaleY(.95f).setDuration(Math.min(MaterialMotion.PRESS, durationFor("menu")))
                            .withEndAction(action).start();
                } else if (window.getContentView().isEnabled()) {
                    action.run();
                }
            });
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            if (entry.addAccount) {
                View divider = new View(ctx);
                divider.setBackgroundColor(palette.outlineVariant);
                LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, dp(1));
                dividerParams.setMargins(dp(12), dp(6), dp(12), dp(6));
                card.addView(divider, dividerParams);
            }
            card.addView(row, rowParams);
        }

        ScrollView scroll = new ScrollView(ctx);
        scroll.setBackground(background);
        scroll.setClipToOutline(true);
        scroll.addView(card);
        int[] position = new int[2], windowPosition = new int[2];
        anchor.getLocationOnScreen(position);
        anchor.getLocationInWindow(windowPosition);
        Rect bounds = new Rect();
        anchor.getWindowVisibleDisplayFrame(bounds);
        int sideMargin = dp(12), verticalMargin = dp(8);
        int width = Math.min(dp(FloatingDockConfig.num("menu_width")), bounds.width() - 2 * sideMargin);
        int availableHeight = bounds.height() - 2 * verticalMargin;
        if (width < dp(48) || availableHeight < dp(48)) return false;
        // During rotation or IME transitions the anchor can be partly outside the visible frame.
        int anchorTop = Math.max(bounds.top, Math.min(bounds.bottom, position[1]));
        int anchorBottom = Math.max(bounds.top, Math.min(bounds.bottom, position[1] + anchor.getHeight()));
        int above = anchorTop - bounds.top - 2 * verticalMargin;
        int below = bounds.bottom - anchorBottom - 2 * verticalMargin;
        boolean down = below > above && above < dp(220);
        int heightLimit = Math.min(availableHeight, Math.max(dp(48), down ? below : above));
        scroll.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(heightLimit, View.MeasureSpec.AT_MOST));
        int height = Math.min(heightLimit, scroll.getMeasuredHeight());
        if (height <= 0) return false;
        int x = Math.max(bounds.left + sideMargin, Math.min(position[0] + anchor.getWidth() / 2 - width / 2,
                bounds.right - width - sideMargin));
        int y = Math.max(bounds.top + verticalMargin, Math.min(bounds.bottom - height - verticalMargin,
                down ? anchorBottom + verticalMargin : anchorTop - height - verticalMargin));
        window.setContentView(scroll);
        window.setWidth(width);
        window.setHeight(height);
        DockMenuGesture gesture = pressedDockButton == anchor ? new DockMenuGesture(window, anchor, scroll, card) : null;
        window.setFocusable(gesture == null);
        window.setOutsideTouchable(true);
        window.setBackgroundDrawable(new ColorDrawable(0));
        window.setElevation(dp(FloatingDockConfig.num("elevation")));
        window.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        window.setOnDismissListener(() -> {
            if (menuGesture == gesture && gesture != null) {
                gesture.finish();
                menuGesture = null;
            }
            if (popup == window) {
                popup = null;
            }
            window.setOnDismissListener(null);
            window.setContentView(null);
        });
        popup = window;
        try {
            // Popup offsets are relative to the app window, not the physical screen.
            window.showAtLocation(anchor, Gravity.TOP | Gravity.LEFT,
                    x - position[0] + windowPosition[0], y - position[1] + windowPosition[1]);
            if (gesture != null) {
                menuGesture = gesture;
                ViewParent parent = anchor.getParent();
                if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
            }
            View root = scroll.getRootView();
            if (root.getLayoutParams() instanceof WindowManager.LayoutParams params) {
                params.dimAmount = FloatingDockConfig.num("menu_dim") / 100f;
                if (params.dimAmount > 0) params.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
                if (android.os.Build.VERSION.SDK_INT >= 31 && FloatingDockConfig.bool("menu_blur")) {
                    params.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                    params.setBlurBehindRadius(dp(12));
                }
                WindowManager manager = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
                if (manager != null) manager.updateViewLayout(root, params);
            }
            int duration = durationFor("menu");
            int reveal = FloatingDockConfig.num("menu_reveal");
            if (palette != null && duration > 0 && reveal == 0) {
                scroll.setPivotY(down ? 0 : height);
                scroll.setScaleY(.94f);
                scroll.setAlpha(0f);
                scroll.animate().alpha(1f).setDuration(duration).start();
                SpringAnimation spring = new SpringAnimation(scroll, SpringAnimation.SCALE_Y, 1f);
                spring.getSpring().setStiffness(SpringForce.STIFFNESS_MEDIUM)
                        .setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY);
                if (gesture != null) gesture.revealSpring = spring;
                spring.start();
            } else if (duration > 0) {
                scroll.setPivotX(position[0] + anchor.getWidth() / 2f - x);
                scroll.setPivotY(down ? 0 : height);
                scroll.setAlpha(0f);
                if (reveal == 0) scroll.setScaleY(.74f);
                if (reveal != 2) scroll.setTranslationY(dp(down ? -12 : 12));
                scroll.animate().alpha(1f).scaleY(1f).translationY(0).setDuration(duration).start();
            }
            return true;
        } catch (Throwable e) {
            dismissPopup();
            return false;
        }
    }
}
