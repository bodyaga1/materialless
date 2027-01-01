package app.exteraless.appearance;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** A Studio sample backed by the native dock, never by a separately painted imitation. */
public final class NativeDockPreview extends LinearLayout {
    private enum Mode { CURRENT, DRAFT, INTERACTIVE_CURRENT }

    private final Theme.ResourcesProvider resourcesProvider;
    private final FrameLayout host;
    private final TextView feedback, searchToggle;
    private Map<String, Object> draft;
    private Map<String, Object> renderedSnapshot;
    private FloatingDockView dock;
    private Mode mode = Mode.CURRENT;
    private Mode renderedMode;
    private boolean previewAttached, renderScheduled, forceRender;

    private final Runnable renderTask = this::renderNow;
    private final Runnable controlsTask = this::updateSearchToggle;
    private final Runnable configurationTask = () -> {
        if (previewAttached) requestRender(true);
    };
    // Configuration notifications need not originate on the UI thread.
    private final Runnable configurationListener = () -> {
        removeCallbacks(configurationTask);
        post(configurationTask);
    };

    public NativeDockPreview(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setOrientation(VERTICAL);
        setClipChildren(false);
        setClipToPadding(false);
        setPadding(dp(6), dp(4), dp(6), dp(4));

        host = new FrameLayout(context);
        host.setClipChildren(false);
        host.setClipToPadding(false);
        host.setPadding(dp(2), 0, dp(2), 0);
        addView(host, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(88)));
        host.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = right - left;
            int oldWidth = oldRight - oldLeft;
            // Thumbnails do not observe live layout changes. Rebuild only after a real
            // resize, not the first layout or a change to the preview's own height.
            if (previewAttached && mode != Mode.INTERACTIVE_CURRENT && width > 0 && oldWidth > 0 && width != oldWidth) {
                requestRender(true);
            }
        });

        feedback = new TextView(context);
        feedback.setTextSize(13);
        feedback.setGravity(Gravity.CENTER);
        feedback.setPadding(dp(8), dp(5), dp(8), dp(5));
        addView(feedback, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        searchToggle = new TextView(context);
        searchToggle.setTextSize(14);
        searchToggle.setGravity(Gravity.CENTER);
        searchToggle.setMinHeight(dp(48));
        searchToggle.setPadding(dp(12), dp(8), dp(12), dp(8));
        searchToggle.setFocusable(true);
        searchToggle.setOnClickListener(v -> {
            // The renderer may have changed since this hint was laid out.
            if (mode == Mode.INTERACTIVE_CURRENT && renderedMode == mode && dock != null && dock.canTogglePreviewSearch()) {
                dock.togglePreviewSearch();
            }
            updateSearchToggle();
        });
        addView(searchToggle, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        requestRender(true);
    }

    /** Pass partial or complete settings. No changes are applied to native preferences. */
    public void setDraft(Map<String, Object> changes) {
        draft = changes == null ? null : new LinkedHashMap<>(changes);
        mode = draft == null ? Mode.CURRENT : Mode.DRAFT;
        requestRender(false);
    }

    public boolean hasDraft() {
        return draft != null;
    }

    /** Show current configuration without discarding a candidate draft. */
    public void showCurrent() {
        mode = Mode.CURRENT;
        requestRender(false);
    }

    public void showDraft() {
        mode = draft == null ? Mode.CURRENT : Mode.DRAFT;
        requestRender(false);
    }

    /** Real animation and menu demo; its host has only local sample selection and counters. */
    public void showInteractiveCurrent() {
        mode = Mode.INTERACTIVE_CURRENT;
        requestRender(false);
    }

    /** Re-resolve the theme, locale and configuration. This does not reset a live selection. */
    public void refresh() {
        requestRender(true);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        previewAttached = true;
        FloatingDockConfig.addChangeListener(configurationListener);
        requestRender(true);
    }

    @Override
    protected void onDetachedFromWindow() {
        previewAttached = false;
        FloatingDockConfig.removeChangeListener(configurationListener);
        removeCallbacks(configurationTask);
        removeCallbacks(renderTask);
        removeCallbacks(controlsTask);
        renderScheduled = false;
        super.onDetachedFromWindow();
    }

    private void requestRender(boolean force) {
        forceRender |= force;
        if (!previewAttached) {
            renderNow();
        } else if (!renderScheduled) {
            renderScheduled = true;
            // A dragged slider can deliver several values before the screen draws again.
            postOnAnimation(renderTask);
        }
    }

    private void renderNow() {
        renderScheduled = false;
        boolean force = forceRender;
        forceRender = false;
        Map<String, Object> snapshot = FloatingDockConfig.merged(
                mode == Mode.DRAFT && draft != null ? draft : Collections.emptyMap());
        final boolean interactive = mode == Mode.INTERACTIVE_CURRENT;
        final boolean sameMode = mode == renderedMode;
        final boolean changed = !snapshot.equals(renderedSnapshot);
        if (!force && sameMode && !changed && dock != null) return;

        applyTheme();
        final int h = (Integer) snapshot.get("height_dp");
        int shadow = (Integer) snapshot.get("elevation");
        if ((Integer) snapshot.get("search_placement") == 1) {
            shadow = Math.max(shadow, (Integer) snapshot.get("search_elevation"));
        }
        // Match the native preview's automatic height and leave enough space for elevation.
        int height = dp(Math.max(64, h < 40 ? FloatingDockConfig.DEF_H : h) + 2 * Math.max(12, shadow));
        ViewGroup.LayoutParams params = host.getLayoutParams();
        if (params.height != height) {
            params.height = height;
            host.setLayoutParams(params);
        }

        // The interactive native renderer already listens to config, tracks actual
        // navigation sample state and handles animation policy itself. Keep that state.
        if (!(interactive && sameMode && dock != null)) {
            host.removeAllViews();
            if (interactive) {
                feedback.setText(FloatingDockConfig.tr("Нажмите или удерживайте кнопку · только пример", "Tap or hold a button · preview only"));
                dock = FloatingDockView.preview(feedback, resourcesProvider);
            } else {
                feedback.setText(mode == Mode.DRAFT
                        ? FloatingDockConfig.tr("Черновик · не применён", "Draft · not applied")
                        : FloatingDockConfig.tr("Текущая панель · предпросмотр", "Current dock · preview"));
                dock = FloatingDockView.thumbnail(getContext(), resourcesProvider, snapshot);
            }
            host.addView(dock, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
            dock.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                if (view == dock && previewAttached) updateSearchToggle();
            });
        } else if (force) {
            dock.onThemeChanged();
        }
        renderedMode = mode;
        renderedSnapshot = new LinkedHashMap<>(snapshot);
        host.setImportantForAccessibility(interactive ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO : View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        host.setContentDescription(interactive ? null : describe(snapshot));
        updateSearchToggle();
        if (previewAttached) {
            removeCallbacks(controlsTask);
            postOnAnimation(controlsTask);
        }
    }

    private void applyTheme() {
        int surface = FloatingDockStyle.opaque(Theme.getColor(Theme.key_windowBackgroundGray, resourcesProvider));
        int textColor = FloatingDockStyle.readable(FloatingDockStyle.opaque(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider)), surface);
        setBackground(FloatingDockStyle.pill(surface, dp(18)));
        feedback.setTextColor(textColor);
        searchToggle.setTextColor(textColor);
        searchToggle.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, resourcesProvider)));
        searchToggle.setText(FloatingDockConfig.tr("Скрыть или показать поиск в примере", "Toggle sample search"));
    }

    private void updateSearchToggle() {
        boolean available = mode == Mode.INTERACTIVE_CURRENT && renderedMode == mode && dock != null && dock.canTogglePreviewSearch();
        searchToggle.setVisibility(available ? View.VISIBLE : View.GONE);
        searchToggle.setEnabled(available);
    }

    private String describe(Map<String, Object> snapshot) {
        ArrayList<String> labels = new ArrayList<>();
        FloatingDockConfig.renderPreview(snapshot, () -> {
            for (String key : FloatingDockConfig.enabledKeys()) {
                labels.add(FloatingDockConfig.label(key));
            }
            if (FloatingDockConfig.num("search_placement") == 1) {
                labels.add(FloatingDockConfig.label("search"));
            }
        });
        return FloatingDockConfig.tr("Предпросмотр, кнопки: ", "Preview, buttons: ") + String.join(", ", labels);
    }

    private int dp(float value) {
        return (int) Math.ceil(getResources().getDisplayMetrics().density * value);
    }
}
