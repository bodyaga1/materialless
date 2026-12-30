package app.exteraless.settings;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.SectionsScrollView;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.appearance.MotionPreset;
import app.exteraless.settingslist.ExpressiveStyle;

/** A preview of the same motion tokens used in Materialless UI. */
public final class AnimationStudioActivity extends BaseFragment {
    private final TextView[] choices = new TextView[MotionPreset.values().length];
    private ExpressiveStyle colors;
    private FrameLayout stage;
    private View previewPage;
    private TextView previewHeader, previewPress, status;
    private ValueAnimator animator;
    private boolean expanded = true;

    public static String title() { return tr("Студия анимаций", "Animation studio"); }

    public static String name(MotionPreset preset) {
        return switch (preset) {
            case SPRING -> tr("Пружинистый", "Springy");
            case SMOOTH -> tr("Плавный", "Smooth");
            case FAST -> tr("Быстрый", "Fast");
            case MINIMAL -> tr("Минималистичный", "Minimal");
        };
    }

    private static String detail(MotionPreset preset) {
        return switch (preset) {
            case SPRING -> tr("Упругие плашки и выразительные переходы", "Elastic presses and expressive transitions");
            case SMOOTH -> tr("Мягкое торможение без отскока", "Gentle easing without rebound");
            case FAST -> tr("Короткие, отзывчивые движения", "Short, responsive movements");
            case MINIMAL -> tr("Меньше движения и мягкое нажатие", "Less movement and subtle presses");
        };
    }

    @Override public boolean isSupportEdgeToEdge() { return true; }
    @Override protected int getSettingsHeaderGap() { return 6; }

    @Override
    public View createView(Context context) {
        colors = new ExpressiveStyle(getResourceProvider());
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(title());
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(12), dp(14), dp(20));
        SectionsScrollView scroll = new SectionsScrollView(context, content, getResourceProvider());
        scroll.setDrawBackground(false);
        scroll.setDrawSectionCorners(false);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(colors.canvas);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        scroll.addView(content, -1, -2);
        applyStandaloneSettingsHeader(scroll);

        content.addView(heading(context, tr("Живой предпросмотр", "Live preview")), -1, -2);
        stage = new FrameLayout(context);
        stage.setBackground(ExpressiveStyle.shape(colors.surface, 26, 26));
        stage.setClipToOutline(true);
        LinearLayout scene = new LinearLayout(context);
        scene.setOrientation(LinearLayout.VERTICAL);
        scene.setPadding(dp(12), dp(12), dp(12), dp(12));
        stage.addView(scene, new FrameLayout.LayoutParams(-1, -2));

        previewHeader = button(context, tr("Шапка", "Header"));
        previewHeader.setMinHeight(dp(44));
        previewHeader.setBackground(ExpressiveStyle.shape(colors.hero, 22, 22));
        LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(-1, -2);
        headerLp.gravity = Gravity.CENTER_HORIZONTAL;
        scene.addView(previewHeader, headerLp);
        stage.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft) {
                if (animator != null) {
                    animator.cancel();
                    animator = null;
                }
                expanded = true;
                setHeaderWidth(-1);
                if (previewPage != null) {
                    previewPage.setAlpha(1f);
                    previewPage.setTranslationY(0);
                }
            }
        });
        TextView panel = button(context, tr("Раздел настроек", "Settings panel"));
        panel.setMinHeight(dp(52));
        panel.setBackground(ExpressiveStyle.shape(colors.hero, 16, 16));
        previewPage = panel;
        scene.addView(panel, ExpressiveStyle.row(-1, -2, 0, 6));

        previewPress = button(context, tr("Нажми и удерживай", "Press and hold"));
        previewPress.setMinHeight(dp(48));
        previewPress.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(colors.primary, 20, 20), ExpressiveStyle.ink(colors.primary)));
        previewPress.setTextColor(ExpressiveStyle.ink(colors.primary));
        previewPress.setOnClickListener(v -> play());
        scene.addView(previewPress, ExpressiveStyle.row(-1, -2, 0, 6));
        content.addView(stage, new LinearLayout.LayoutParams(-1, -2));

        TextView replay = button(context, tr("Проверить переход", "Try transition"));
        replay.setMinHeight(dp(48));
        replay.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(colors.surface, 20, 20), colors.text));
        replay.setOnClickListener(v -> play());
        content.addView(replay, ExpressiveStyle.row(-1, -2, 0, 8));

        status = ExpressiveStyle.label(context, "", 13, colors.secondary, false);
        status.setPaddingRelative(dp(8), dp(8), dp(8), dp(4));
        content.addView(status, -1, -2);

        content.addView(heading(context, tr("Характер движения", "Motion character")), -1, -2);
        for (MotionPreset preset : MotionPreset.values()) {
            TextView choice = choices[preset.ordinal()] = button(context, "");
            choice.setMinHeight(dp(68));
            choice.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            choice.setPaddingRelative(dp(16), dp(12), dp(16), dp(12));
            choice.setOnClickListener(v -> {
                MaterialMotion.savePreset(preset);
                refresh();
                play();
            });
            content.addView(choice, ExpressiveStyle.row(-1, -2, 0, 4));
        }

        TextView reset = button(context, tr("Сбросить к стандартному", "Reset to default"));
        reset.setMinHeight(dp(48));
        reset.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(colors.hero, 20, 20), colors.text));
        reset.setOnClickListener(v -> {
            MaterialMotion.savePreset(MotionPreset.SPRING);
            refresh();
            play();
        });
        content.addView(reset, ExpressiveStyle.row(-1, -2, 0, 12));

        TextView info = ExpressiveStyle.label(context, tr(
                "Пресет применяется к плашкам, анимации шапок, вкладок, профиля и поддерживаемым переходам Materialless. Индивидуальные настройки списков и сообщений не меняются.",
                "Applies to Materialless card presses, headers, tabs, profile and supported transitions. Custom list and message animations are unchanged."), 13, colors.secondary, false);
        info.setPaddingRelative(dp(8), dp(12), dp(8), 0);
        content.addView(info, -1, -2);
        refresh();
        return fragmentView = root;
    }

    private TextView heading(Context context, String label) {
        TextView view = ExpressiveStyle.label(context, label, 14, colors.primary, true);
        view.setPaddingRelative(dp(8), dp(12), dp(8), dp(8));
        return view;
    }

    private TextView button(Context context, String label) {
        TextView view = ExpressiveStyle.label(context, label, 15, colors.text, true);
        view.setGravity(Gravity.CENTER);
        view.setPaddingRelative(dp(12), dp(8), dp(12), dp(8));
        return view;
    }

    private void refresh() {
        MotionPreset selected = MaterialMotion.preset();
        for (MotionPreset candidate : MotionPreset.values()) {
            TextView view = choices[candidate.ordinal()];
            boolean active = candidate == selected;
            view.setSelected(active);
            int fill = active ? colors.primary : colors.surface;
            int ink = active ? ExpressiveStyle.ink(fill) : colors.text;
            view.setText(name(candidate) + "\n" + detail(candidate));
            view.setTextColor(ink);
            view.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(fill, 22, 22), ink));
            // Selection is conveyed by accessibility as well as color.
            view.setContentDescription(name(candidate) + ". " + detail(candidate)
                    + (active ? tr(". Выбран", ". Selected") : ""));
        }
        MaterialMotion.applyPress(previewPress, .06f, .9f);
        status.setText(MaterialMotion.enabled()
                ? tr("Применён: ", "Applied: ") + name(selected)
                : tr("Пресет сохранён. Сейчас анимации ограничены настройками приложения или системы.",
                "Preset saved. Motion is currently reduced by app or system settings."));
    }

    private void play() {
        if (stage == null || previewPage == null || !stage.isAttachedToWindow()) return;
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        expanded = !expanded;
        int available = stage.getWidth() - dp(24);
        if (available <= 0) return;
        int target = expanded ? available : Math.max(1, (int) (available * .72f));
        int from = previewHeader.getWidth();
        if (!MaterialMotion.enabled() || from <= 0) {
            setHeaderWidth(target);
            previewPage.setAlpha(1f);
            previewPage.setTranslationY(0);
            return;
        }
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(MaterialMotion.duration(MaterialMotion.EMPHASIS));
        animator.setInterpolator(MaterialMotion.easing(CubicBezierInterpolator.EASE_OUT_QUINT));
        float distance = dp(12) * MaterialMotion.preset().pressDepth(1f);
        animator.addUpdateListener(a -> {
            float progress = (float) a.getAnimatedValue();
            setHeaderWidth(Math.round(from + (target - from) * progress));
            previewPage.setAlpha(.45f + .55f * progress);
            previewPage.setTranslationY(distance * (1f - progress));
        });
        animator.start();
    }

    private void setHeaderWidth(int width) {
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) previewHeader.getLayoutParams();
        if (params.width != width) {
            params.width = width;
            previewHeader.setLayoutParams(params);
        }
    }

    @Override public void onResume() {
        super.onResume();
        if (status != null) refresh();
    }

    @Override public void onPause() {
        if (animator != null) {
            animator.end();
            animator = null;
        }
        super.onPause();
    }

    @Override public void onFragmentDestroy() {
        if (animator != null) animator.cancel();
        super.onFragmentDestroy();
    }
}
