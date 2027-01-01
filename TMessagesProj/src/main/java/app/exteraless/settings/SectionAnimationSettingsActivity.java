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
import org.telegram.ui.Components.SectionsScrollView;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.appearance.SectionMotion;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ExpressiveStyle;

public final class SectionAnimationSettingsActivity extends BaseFragment {
    private final TextView[] presets = new TextView[4];
    private ExpressiveStyle colors;
    private AnimationSlider duration, distance;
    private View previewPage;
    private ValueAnimator animator;

    @Override public boolean isSupportEdgeToEdge() { return true; }

    @Override protected int getSettingsHeaderGap() { return 6; }

    @Override
    public View createView(Context context) {
        stopPreview();
        colors = new ExpressiveStyle(getResourceProvider());
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(tr("Переходы экранов", "Screen transitions"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) finishFragment();
            }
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

        FrameLayout stage = new FrameLayout(context);
        stage.setBackground(ExpressiveStyle.shape(colors.surface, 26, 26));
        stage.setClipToOutline(true);
        TextView background = ExpressiveStyle.label(context, tr("Настройки", "Settings"), 16, colors.secondary, true);
        background.setPaddingRelative(dp(24), dp(14), dp(24), 0);
        stage.addView(background, new FrameLayout.LayoutParams(-1, dp(36), Gravity.TOP));
        TextView foreground = ExpressiveStyle.label(context, tr("Выбранный раздел", "Selected section"), 19, colors.text, true);
        foreground.setGravity(Gravity.CENTER);
        foreground.setBackground(ExpressiveStyle.shape(colors.hero, 20, 20));
        FrameLayout.LayoutParams panel = new FrameLayout.LayoutParams(-1, -1);
        panel.setMargins(dp(14), dp(46), dp(14), dp(14));
        stage.addView(foreground, panel);
        previewPage = foreground;
        content.addView(stage, new LinearLayout.LayoutParams(-1, dp(144)));

        TextView replay = button(context, tr("Повторить переход", "Replay transition"));
        replay.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(colors.hero, 20, 20), colors.text));
        replay.setOnClickListener(v -> play());
        content.addView(replay, ExpressiveStyle.row(-1, dp(50), 0, 8));

        TextView heading = ExpressiveStyle.label(context, tr("Пресеты", "Presets"), 14, colors.primary, true);
        heading.setPaddingRelative(dp(8), dp(16), dp(8), dp(8));
        content.addView(heading, -1, -2);
        String[] names = {tr("Мягкий подъём", "Soft rise"), tr("Сдвиг", "Slide"),
                tr("Проявление", "Fade"), tr("Без перехода", "Instant")};
        for (int i = 0; i < names.length; i += 2) {
            LinearLayout row = new LinearLayout(context);
            for (int j = i; j < i + 2; j++) {
                int style = j;
                TextView preset = presets[j] = button(context, names[j]);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(54), 1f);
                if (j != i) lp.setMarginStart(dp(8));
                row.addView(preset, lp);
                preset.setOnClickListener(v -> {
                    BuiltInFeatures.setBool(BuiltInFeatures.SPRING_NAVIGATION, true);
                    SectionMotion.save(SectionMotion.preset(style));
                    refresh();
                    play();
                });
            }
            content.addView(row, ExpressiveStyle.row(-1, -2, 0, i == 0 ? 0 : 6));
        }

        duration = new AnimationSlider(context, colors, tr("Длительность", "Duration"), 120, 480, 20,
                () -> SectionMotion.current().duration(), value -> {
                    SectionMotion.Options settings = SectionMotion.current();
                    SectionMotion.save(new SectionMotion.Options(settings.style(), value, settings.distance()));
                }, value -> value + tr(" мс", " ms"));
        content.addView(duration, ExpressiveStyle.row(-1, -2, 0, 12));
        distance = new AnimationSlider(context, colors, tr("Смещение", "Travel"), 0, 96, 4,
                () -> SectionMotion.current().distance(), value -> {
                    SectionMotion.Options settings = SectionMotion.current();
                    SectionMotion.save(new SectionMotion.Options(settings.style(), settings.duration(), value));
                }, value -> value + " dp");
        content.addView(distance, ExpressiveStyle.row(-1, -2, 0, 8));
        refresh();
        return fragmentView = root;
    }

    private TextView button(Context context, String label) {
        TextView view = ExpressiveStyle.label(context, label, 15, colors.text, true);
        view.setGravity(Gravity.CENTER);
        view.setPaddingRelative(dp(8), 0, dp(8), 0);
        return view;
    }

    private void refresh() {
        int selected = SectionMotion.current().style();
        for (int i = 0; i < presets.length; i++) {
            boolean active = i == selected;
            TextView preset = presets[i];
            preset.setSelected(active);
            int fill = active ? colors.primary : colors.surface;
            int ink = active ? ExpressiveStyle.ink(fill) : colors.text;
            preset.setTextColor(ink);
            preset.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(fill, 18, 18), ink));
        }
        duration.setVisibility(selected == SectionMotion.INSTANT ? View.GONE : View.VISIBLE);
        distance.setVisibility(selected == SectionMotion.RISE || selected == SectionMotion.SLIDE ? View.VISIBLE : View.GONE);
        duration.refresh();
        distance.refresh();
    }

    private void stopPreview() {
        ValueAnimator running = animator;
        animator = null;
        if (running != null) {
            running.removeAllUpdateListeners();
            running.cancel();
        }
        if (previewPage != null) SectionMotion.preset(SectionMotion.INSTANT).apply(previewPage, 1f);
    }

    private void play() {
        stopPreview();
        final View page = previewPage;
        if (page == null || !page.isAttachedToWindow() || isFinished || isFinishing() || isPaused()) return;
        SectionMotion.Options settings = SectionMotion.current();
        if (settings.style() == SectionMotion.INSTANT || !MaterialMotion.enabled()) return;
        settings.apply(page, 0f);
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(settings.duration());
        animator.setInterpolator(MaterialMotion.ROUTE_EASING);
        animator.addUpdateListener(a -> {
            if (animator == a && previewPage == page && page.isAttachedToWindow()) {
                settings.apply(page, (float) a.getAnimatedValue());
            }
        });
        animator.start();
    }

    @Override public void onPause() {
        stopPreview();
        super.onPause();
    }

    @Override public void clearViews() {
        stopPreview();
        previewPage = null;
        super.clearViews();
    }

    @Override
    public void onFragmentDestroy() {
        stopPreview();
        previewPage = null;
        super.onFragmentDestroy();
    }
}
