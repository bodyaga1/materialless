package app.exteraless.settings;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.SectionsScrollView;

import java.util.ArrayList;
import java.util.function.IntSupplier;
import java.util.function.IntFunction;

import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ExpressiveStyle;

/** A real scrollable preview uses the same appearance motion as the chat and settings lists. */
public final class ScrollAnimationSettingsActivity extends BaseFragment {
    private final ArrayList<AnimationSlider> refreshControls = new ArrayList<>();
    private ExpressiveStyle colors;
    private SectionsScrollView scroll;

    private static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }

    @Override public boolean isSupportEdgeToEdge() { return true; }

    @Override protected SectionsScrollView getScrollViewForSimpleGlass() { return scroll; }

    @Override protected int getSettingsHeaderGap() { return 6; }

    @Override
    public View createView(Context context) {
        refreshControls.clear();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(tr("Анимации списков", "List animations"));
        applyStandaloneSettingsHeader();
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) finishFragment();
            }
        });

        colors = new ExpressiveStyle(getResourceProvider());
        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(colors.canvas);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll = new SectionsScrollView(context, content, getResourceProvider());
        scroll.setDrawBackground(false);
        scroll.setDrawSectionCorners(false);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        content.setPadding(dp(14), dp(12), dp(14), dp(20));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));

        TextView heading = ExpressiveStyle.label(context, tr("Прокрутите для предпросмотра", "Scroll to preview"), 16, colors.primary, true);
        heading.setPadding(dp(8), 0, dp(8), dp(8));
        content.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        content.addView(createPreview(context), new LinearLayout.LayoutParams(-1, dp(196)));

        addSlider(content, tr("Скорость", "Speed"), 50, 150, BuiltInFeatures.SCROLL_APPEAR_SPEED,
                BuiltInFeatures::scrollAppearSpeed);
        addSlider(content, tr("Смещение", "Travel"), 0, 150, BuiltInFeatures.SCROLL_APPEAR_DISTANCE,
                BuiltInFeatures::scrollAppearDistance);
        addSlider(content, tr("Масштаб", "Scale"), 0, 150, BuiltInFeatures.SCROLL_APPEAR_SCALE,
                BuiltInFeatures::scrollAppearScale);
        addSlider(content, tr("Пружина", "Spring"), 0, 100, BuiltInFeatures.SCROLL_APPEAR_BOUNCE,
                BuiltInFeatures::scrollAppearBounce);
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            String[] strengths = {tr("Мягкое", "Soft"), tr("Обычное", "Normal"), tr("Сильное", "Strong")};
            addSlider(content, tr("Размытие в движении", "Motion blur"), 0, 2, BuiltInFeatures.SCROLL_BLUR_STRENGTH,
                    BuiltInFeatures::scrollBlurStrength, index -> strengths[index]);
        }

        TextView reset = ExpressiveStyle.label(context, tr("Сбросить параметры анимации", "Reset animation controls"),
                16, ExpressiveStyle.ink(colors.primary), true);
        reset.setGravity(Gravity.CENTER);
        reset.setMinHeight(dp(52));
        reset.setBackground(ExpressiveStyle.button(colors.primary, 28, 0));
        reset.setOnClickListener(v -> {
            BuiltInFeatures.setInt(BuiltInFeatures.SCROLL_APPEAR_SPEED, 100);
            BuiltInFeatures.setInt(BuiltInFeatures.SCROLL_APPEAR_DISTANCE, 100);
            BuiltInFeatures.setInt(BuiltInFeatures.SCROLL_APPEAR_SCALE, 100);
            BuiltInFeatures.setInt(BuiltInFeatures.SCROLL_APPEAR_BOUNCE, 50);
            BuiltInFeatures.setInt(BuiltInFeatures.SCROLL_BLUR_STRENGTH, 1);
            for (AnimationSlider slider : refreshControls) slider.refresh();
        });
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(-1, -2);
        resetParams.topMargin = dp(12);
        content.addView(reset, resetParams);
        return fragmentView = root;
    }

    private RecyclerListView createPreview(Context context) {
        RecyclerListView preview = new RecyclerListView(context) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                return super.dispatchTouchEvent(event);
            }
        };
        preview.setLayoutManager(new LinearLayoutManager(context));
        preview.setVerticalScrollBarEnabled(false);
        preview.setPadding(dp(6), dp(6), dp(6), dp(6));
        preview.setBackground(ExpressiveStyle.shape(colors.surface, 24, 24));
        String[] names = {tr("Избранное", "Saved Messages"), tr("Друзья", "Friends"), tr("Обсуждения", "Discussions"),
                tr("Музыка", "Music"), tr("Фотографии", "Photos"), tr("Новые сообщения", "New messages"),
                tr("Профиль", "Profile"), tr("Настройки", "Settings"), tr("Архив", "Archive"), tr("Контакты", "Contacts"),
                tr("Каналы", "Channels"), tr("Группы", "Groups")};
        preview.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @Override
            public int getItemCount() { return names.length; }

            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                TextView label = ExpressiveStyle.label(context, "", 17, colors.text, true);
                label.setGravity(Gravity.CENTER_VERTICAL);
                label.setPadding(dp(18), dp(4), dp(18), dp(4));
                label.setMinHeight(dp(54));
                label.setBackground(ExpressiveStyle.shape(colors.hero, 16, 16));
                RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(-1, -2);
                params.topMargin = params.bottomMargin = dp(3);
                label.setLayoutParams(params);
                return new RecyclerListView.Holder(label);
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
                TextView label = (TextView) holder.itemView;
                label.setText(names[position]);
                int accent = colors.settingsAccent(names[position].hashCode());
                label.setBackground(ExpressiveStyle.shape(ExpressiveStyle.mix(colors.surface, accent, .22f), 16, 16));
            }
        });
        return preview;
    }

    private void addSlider(LinearLayout content, String label, int min, int max,
                           String key, IntSupplier current) {
        addSlider(content, label, min, max, key, current, value -> value + "%");
    }

    private void addSlider(LinearLayout content, String label, int min, int max,
                           String key, IntSupplier current, IntFunction<String> format) {
        AnimationSlider slider = new AnimationSlider(content.getContext(), colors, label, min, max,
                max - min <= 10 ? 1 : 5, current, value -> BuiltInFeatures.setInt(key, value), format);
        content.addView(slider, ExpressiveStyle.row(-1, -2, 0, 8));
        refreshControls.add(slider);
    }
}
