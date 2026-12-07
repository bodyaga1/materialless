package app.exteraless.appicons;

import static org.telegram.messenger.LocaleController.getString;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.text.TextUtils;
import android.util.TypedValue;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.exteraless.appearance.FloatingDockConfig;
import org.telegram.ui.Components.BulletinFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AppIconBulletinLayout;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Premium.PremiumFeatureBottomSheet;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.utils.glass.source.GlassSourceColor;
import org.telegram.ui.LauncherIconController.LauncherIcon;
import org.telegram.ui.PremiumPreviewFragment;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;

import java.util.ArrayList;

public class AppIconsActivity extends BaseFragment {

    private final ArrayList<LauncherIcon> icons = new ArrayList<>();
    private LauncherIcon appliedIcon;
    private LauncherIcon previewIcon;

    private static final int REQUEST_CUSTOM_ICON = 5217;
    private static final int TYPE_CUSTOM = 1;

    private ContentView contentView;
    private AppIconHeroView heroView;
    private RecyclerListView listView;
    private GridLayoutManager layoutManager;
    private FrameLayout buttonContainer;
    private ButtonWithCounterView button;
    private ButtonWithCounterView resetButton;
    private boolean customSelected;
    private boolean customDirty;

    private int tint;
    private ValueAnimator tintAnimator;
    private GlassSourceColor glassSource;
    private int heroHeight;
    private int bottomInset;
    private float collapse;
    private float topFade;

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public View createView(Context context) {
        icons.clear();
        icons.addAll(AppIcons.available(currentAccount));
        appliedIcon = previewIcon = AppIcons.current();
        customSelected = CustomAppIcon.isApplied(context);
        final Bitmap startCustom = customSelected ? CustomAppIcon.load(context) : null;
        customSelected = startCustom != null;
        tint = AppIcons.tint(customSelected ? AppIcons.accent(startCustom) : AppIcons.accent(context, previewIcon));

        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(false);
        actionBar.setCastShadows(false);
        actionBar.setAddToContainer(false);
        actionBar.setItemsColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText), false);
        actionBar.setItemsBackgroundColor(getThemedColor(Theme.key_listSelector), false);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        contentView = new ContentView(context);

        glassSource = new GlassSourceColor();
        glassSource.setColor(topColor());
        actionBar.setupGlass(new BlurredBackgroundDrawableViewFactory(glassSource),
                BlurredBackgroundProviderImpl.topPanelChatActivity(getResourceProvider()));
        actionBar.setGlassOnlyBack();

        heroView = new AppIconHeroView(context, getResourceProvider());
        if (customSelected) {
            heroView.setCustom(startCustom, customTitle());
        } else {
            heroView.set(previewIcon);
        }
        contentView.addView(heroView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP));

        listView = new RecyclerListView(context, getResourceProvider());
        layoutManager = new GridLayoutManager(context, 4);
        listView.setLayoutManager(layoutManager);
        listView.setAdapter(new Adapter());
        listView.setClipToPadding(false);
        listView.setVerticalScrollBarEnabled(false);
        listView.setSelectorDrawableColor(Color.TRANSPARENT);
        listView.setOnItemClickListener((view, position) -> {
            if (position == 0) {
                // фото уже выбрано: просто выбираем его; выбор нового только после сброса
                if (getParentActivity() != null && CustomAppIcon.exists(getParentActivity())) {
                    selectSavedCustom();
                } else {
                    pickCustomIcon();
                }
            } else if (position > 0 && position <= icons.size()) {
                preview(icons.get(position - 1));
            }
        });
        listView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                updateCollapse();
            }
        });
        contentView.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        button = new ButtonWithCounterView(context, true, getResourceProvider());
        button.setRoundRadius(24);
        button.setOnClickListener(v -> apply());
        // «Сброс» слева на тёмной подложке, «Оставить эту» справа
        resetButton = new ButtonWithCounterView(context, true, getResourceProvider());
        resetButton.setRoundRadius(24);
        resetButton.setColor(getThemedColor(Theme.key_windowBackgroundGray));
        resetButton.setTextColorKey(Theme.key_featuredStickers_addButton);
        resetButton.setText(FloatingDockConfig.tr("Сброс", "Reset"), false);
        resetButton.setOnClickListener(v -> resetCustom());
        final LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.addView(resetButton, LayoutHelper.createLinear(0, 48, 1f, 0, 0, 8, 0));
        buttons.addView(button, LayoutHelper.createLinear(0, 48, 1f, 0, 0, 0, 0));
        updateButton(false);
        buttonContainer = new FrameLayout(context);
        buttonContainer.addView(buttons, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 48, Gravity.BOTTOM, 16, 12, 16, 12));
        buttonContainer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> updateListPadding());
        contentView.addView(buttonContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        contentView.addView(actionBar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP));
        updateButtonFade();
        fragmentView = contentView;
        return contentView;
    }

    @Override
    public void onFragmentDestroy() {
        cancelTintAnimation();
        super.onFragmentDestroy();
    }

    private void cancelTintAnimation() {
        if (tintAnimator != null) {
            tintAnimator.removeAllListeners();
            tintAnimator.removeAllUpdateListeners();
            tintAnimator.cancel();
            tintAnimator = null;
        }
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        bottomInset = bottom;
        if (contentView != null) {
            contentView.requestLayout();
        }
        updateListPadding();
    }

    @Override
    public boolean isLightStatusBar() {
        return AndroidUtilities.computePerceivedBrightness(topColor()) > 0.6f;
    }

    private void preview(LauncherIcon icon) {
        if (icon == previewIcon && !customSelected) {
            return;
        }
        customSelected = false;
        previewIcon = icon;
        heroView.set(icon);
        animateTint(AppIcons.tint(AppIcons.accent(getContext(), icon)));
        updateButton(true);
        for (int i = 0; i < listView.getChildCount(); i++) {
            View child = listView.getChildAt(i);
            if (child instanceof AppIconCell) {
                AppIconCell cell = (AppIconCell) child;
                cell.set(cell.getIcon(), !customSelected && cell.getIcon() == previewIcon, true);
            } else if (child instanceof CustomCell) {
                ((CustomCell) child).bind();
            }
        }
    }

    /** Выбирает уже сохранённую свою иконку, не предлагая выбрать фото заново. */
    private void selectSavedCustom() {
        final Context context = getParentActivity();
        if (context == null || customSelected) {
            return;
        }
        final Bitmap bitmap = CustomAppIcon.load(context);
        if (bitmap == null) {
            pickCustomIcon();
            return;
        }
        customSelected = true;
        customDirty = !CustomAppIcon.isApplied(context);
        heroView.setCustom(bitmap, customTitle());
        animateTint(AppIcons.tint(AppIcons.accent(bitmap)));
        updateButton(true);
        refreshCells();
    }

    private void pickCustomIcon() {
        if (getParentActivity() == null) {
            return;
        }
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        getParentActivity().startActivityForResult(
                Intent.createChooser(intent, FloatingDockConfig.tr("Выберите изображение", "Choose an image")),
                REQUEST_CUSTOM_ICON);
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQUEST_CUSTOM_ICON) {
            super.onActivityResultFragment(requestCode, resultCode, data);
            return;
        }
        if (resultCode != android.app.Activity.RESULT_OK || data == null || data.getData() == null
                || getParentActivity() == null) {
            return;
        }
        final Uri uri = data.getData();
        final Context context = getParentActivity();
        if (!CustomAppIcon.save(context, uri)) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.error,
                    FloatingDockConfig.tr("Не удалось прочитать изображение", "Couldn’t read the image")).show();
            return;
        }
        final Bitmap bitmap = CustomAppIcon.load(context);
        if (bitmap == null) {
            return;
        }
        customSelected = true;
        customDirty = true;
        heroView.setCustom(bitmap, customTitle());
        animateTint(AppIcons.tint(AppIcons.accent(bitmap)));
        updateButton(true);
        refreshCells();
    }

    private CharSequence customTitle() {
        return FloatingDockConfig.tr("Своя иконка", "Custom icon");
    }

    private void refreshCells() {
        if (listView == null) {
            return;
        }
        for (int i = 0; i < listView.getChildCount(); i++) {
            final View child = listView.getChildAt(i);
            if (child instanceof AppIconCell) {
                final AppIconCell cell = (AppIconCell) child;
                cell.set(cell.getIcon(), !customSelected && cell.getIcon() == previewIcon, true);
            } else if (child instanceof CustomCell) {
                ((CustomCell) child).bind();
            }
        }
    }

    private void resetCustom() {
        final Context context = getParentActivity();
        if (context == null) {
            return;
        }
        CustomAppIcon.reset(context);
        customSelected = false;
        customDirty = false;
        previewIcon = appliedIcon;
        heroView.set(previewIcon);
        animateTint(AppIcons.tint(AppIcons.accent(context, previewIcon)));
        updateButton(true);
        refreshCells();
        BulletinFactory.of(this).createSimpleBulletin(R.raw.info,
                FloatingDockConfig.tr("Своя иконка сброшена", "Custom icon reset")).show();
    }

    private void applyCustom() {
        final Context context = getParentActivity();
        if (context == null) {
            return;
        }
        if (!customDirty && CustomAppIcon.isApplied(context)) {
            finishFragment();
            return;
        }
        final CharSequence label = context.getApplicationInfo().loadLabel(context.getPackageManager());
        final CustomAppIcon.Result result = CustomAppIcon.apply(context, label);
        if (result == CustomAppIcon.Result.FAILED) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.error,
                    FloatingDockConfig.tr("Лаунчер не поддерживает смену иконки", "Your launcher can’t change the icon")).show();
            return;
        }
        customDirty = false;
        updateButton(true);
        BulletinFactory.of(this).createSimpleBulletin(R.raw.info, result == CustomAppIcon.Result.UPDATED
                ? FloatingDockConfig.tr("Иконка обновлена", "Icon updated")
                : FloatingDockConfig.tr("Подтвердите смену иконки в лаунчере", "Confirm the icon change in your launcher")).show();
    }

    private void apply() {
        if (customSelected) {
            applyCustom();
            return;
        }
        if (previewIcon == null) {
            return;
        }
        if (previewIcon == appliedIcon) {
            finishFragment();
            return;
        }
        if (AppIcons.locked(previewIcon)) {
            showDialog(new PremiumFeatureBottomSheet(this, PremiumPreviewFragment.PREMIUM_FEATURE_APPLICATION_ICONS, true));
            return;
        }
        // фото своей иконки не удаляем: оно пропадает только по «Сброс»
        if (getParentActivity() != null && CustomAppIcon.isApplied(getParentActivity())) {
            CustomAppIcon.unapply(getParentActivity());
        }
        AppIcons.apply(previewIcon);
        appliedIcon = previewIcon;
        updateButton(true);
        Bulletin.make(this, new AppIconBulletinLayout(getContext(), appliedIcon, getResourceProvider()), Bulletin.DURATION_SHORT).show();
    }

    private void updateButton(boolean animated) {
        if (button != null) {
            if (customSelected) {
                button.setText(FloatingDockConfig.tr("Оставить эту", "Keep this"), animated);
            } else {
                button.setText(getString(previewIcon == appliedIcon ? R.string.AppIconsKeep : R.string.AppIconsSelect), animated);
            }
        }
        if (resetButton != null) {
            resetButton.setVisibility(customSelected ? View.VISIBLE : View.GONE);
        }
    }

    private int baseColor() {
        int gray = getThemedColor(Theme.key_windowBackgroundGray);
        return tint == 0 ? gray : ColorUtils.blendARGB(gray, tint, 0.25f);
    }

    private int topColor() {
        return tint == 0 ? baseColor() : ColorUtils.blendARGB(baseColor(), tint, 0.7f);
    }

    private void animateTint(int to) {
        cancelTintAnimation();
        if (tint == to) {
            return;
        }
        int from = tint;
        if (from == 0 || to == 0) {
            tint = to;
            invalidateTop();
            updateStatusBar();
            return;
        }
        tintAnimator = ValueAnimator.ofFloat(0f, 1f).setDuration(280);
        tintAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        tintAnimator.addUpdateListener(a -> {
            tint = ColorUtils.blendARGB(from, to, (float) a.getAnimatedValue());
            invalidateTop();
        });
        tintAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                tint = to;
                updateStatusBar();
            }
        });
        tintAnimator.start();
    }

    private void invalidateTop() {
        contentView.invalidate();
        if (glassSource != null) {
            glassSource.setColor(topColor());
            actionBar.invalidate();
        }
    }

    private void updateStatusBar() {
        if (getParentActivity() != null) {
            AndroidUtilities.setLightStatusBar(getParentActivity().getWindow(), isLightStatusBar());
        }
    }

    private void updateButtonFade() {
        int color = getThemedColor(Theme.key_windowBackgroundWhite);
        buttonContainer.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{ColorUtils.setAlphaComponent(color, 0), color, color}));
    }

    private void updateListPadding() {
        if (listView == null) {
            return;
        }
        int side = AndroidUtilities.dp(8);
        int top = heroHeight + AndroidUtilities.dp(10);
        int bottom = buttonContainer != null && buttonContainer.getHeight() > 0
                ? buttonContainer.getHeight() : bottomInset + AndroidUtilities.dp(72);
        if (listView.getPaddingTop() != top || listView.getPaddingBottom() != bottom || listView.getPaddingLeft() != side) {
            // список стоял в самом начале (или ещё не разложен): после смены отступа
            // возвращаем его к началу, иначе он открывается прокрученным «с середины»
            final boolean wasAtTop = isListAtTop();
            listView.setPadding(side, top, side, bottom);
            if (wasAtTop) {
                layoutManager.scrollToPositionWithOffset(0, 0);
            }
        }
        updateCollapse();
    }

    private boolean isListAtTop() {
        if (listView.getChildCount() == 0) {
            return true;
        }
        for (int i = 0; i < listView.getChildCount(); i++) {
            View child = listView.getChildAt(i);
            if (listView.getChildAdapterPosition(child) == 0) {
                return child.getTop() >= listView.getPaddingTop() - AndroidUtilities.dp(1);
            }
        }
        return false;
    }

    private int collapseRange() {
        return Math.max(0, heroHeight - ActionBar.getCurrentActionBarHeight() - AndroidUtilities.statusBarHeight);
    }

    private void updateCollapse() {
        if (listView == null || heroView == null) {
            return;
        }
        int scrolled = listView.getChildCount() > 0 ? Integer.MAX_VALUE / 2 : 0;
        for (int i = 0; i < listView.getChildCount(); i++) {
            View child = listView.getChildAt(i);
            if (listView.getChildAdapterPosition(child) == 0) {
                scrolled = listView.getPaddingTop() - child.getTop();
                break;
            }
        }
        scrolled = Math.max(0, scrolled);
        int range = collapseRange();
        float newCollapse = range <= 0 ? 0f : Math.min(1f, scrolled / (float) range);
        float newFade = Math.min(1f, scrolled / (float) AndroidUtilities.dp(16));
        if (Math.abs(newCollapse - collapse) > 0.0005f || Math.abs(newFade - topFade) > 0.0005f) {
            collapse = newCollapse;
            topFade = newFade;
            heroView.setCollapse(collapse);
            contentView.invalidate();
        }
    }

    private int spanCount(int width) {
        float available = width - AndroidUtilities.dp(8) * 2;
        int count = Math.max(3, Math.min(8, Math.round(available / AndroidUtilities.dp(100))));
        return count < 8 && available / count > AndroidUtilities.dp(112) ? count + 1 : count;
    }

    private class ContentView extends FrameLayout {

        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path panelPath = new Path();
        private final float[] radii = new float[8];
        private int glowColor;
        private float glowCy;
        private int glowWidth;
        private GradientDrawable topFadeDrawable;
        private int topFadeColor;

        ContentView(Context context) {
            super(context);
            setWillNotDraw(false);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            heroView.setPadding(0, AndroidUtilities.statusBarHeight + AndroidUtilities.dp(28), 0, AndroidUtilities.dp(40));
            int available = (int) (MeasureSpec.getSize(heightMeasureSpec) * 0.45f) - AndroidUtilities.statusBarHeight
                    - AndroidUtilities.dp(68) - heroView.getTextBlockHeight();
            heroView.setPreviewSizeDp(Math.max(64, Math.min(AppIconHeroView.PREVIEW_DP, (int) (available / AndroidUtilities.density))));
            buttonContainer.setPadding(0, 0, 0, bottomInset);
            int span = spanCount(MeasureSpec.getSize(widthMeasureSpec));
            if (layoutManager.getSpanCount() != span) {
                layoutManager.setSpanCount(span);
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            int height = heroView.getMeasuredHeight();
            if (height > 0 && height != heroHeight) {
                heroHeight = height;
                AndroidUtilities.runOnUIThread(AppIconsActivity.this::updateListPadding);
            }
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            updateCollapse();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawColor(baseColor());
            if (tint == 0 || collapse >= 1f || heroHeight <= 0) {
                return;
            }
            float cy = heroView.previewCenterY();
            if (glowColor != tint || glowWidth != getWidth() || glowCy != cy) {
                glowColor = tint;
                glowWidth = getWidth();
                glowCy = cy;
                float radius = Math.max(getWidth(), heroHeight) * 0.9f;
                glowPaint.setShader(new RadialGradient(getWidth() / 2f, cy, radius,
                        new int[]{ColorUtils.setAlphaComponent(tint, 200), ColorUtils.setAlphaComponent(tint, 0)},
                        new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            }
            glowPaint.setAlpha((int) ((1f - collapse) * 255));
            canvas.drawRect(0, 0, getWidth(), getHeight(), glowPaint);
        }

        @Override
        protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
            if (child != listView) {
                return super.drawChild(canvas, child, drawingTime);
            }
            float radius = AndroidUtilities.dp(20);
            radii[0] = radii[1] = radii[2] = radii[3] = radius;
            float top = listView.getY() + heroHeight - collapseRange() * collapse;
            AndroidUtilities.rectTmp.set(0, top, getWidth(), getHeight());
            panelPath.rewind();
            panelPath.addRoundRect(AndroidUtilities.rectTmp, radii, Path.Direction.CW);
            int white = getThemedColor(Theme.key_windowBackgroundWhite);
            panelPaint.setColor(white);
            canvas.drawPath(panelPath, panelPaint);
            canvas.save();
            canvas.clipPath(panelPath);
            boolean result = super.drawChild(canvas, child, drawingTime);
            if (topFade > 0f) {
                if (topFadeDrawable == null || topFadeColor != white) {
                    topFadeColor = white;
                    topFadeDrawable = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                            new int[]{white, ColorUtils.setAlphaComponent(white, 0)});
                }
                topFadeDrawable.setBounds(0, (int) top, getWidth(), (int) top + AndroidUtilities.dp(24));
                topFadeDrawable.setAlpha((int) (topFade * 255));
                topFadeDrawable.draw(canvas);
            }
            canvas.restore();
            return result;
        }
    }

    private class Adapter extends RecyclerListView.SelectionAdapter {

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return true;
        }

        @Override
        public int getItemCount() {
            return icons.size() + 1;
        }

        @Override
        public int getItemViewType(int position) {
            return position == 0 ? TYPE_CUSTOM : 0;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == TYPE_CUSTOM) {
                CustomCell custom = new CustomCell(parent.getContext());
                custom.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                return new RecyclerListView.Holder(custom);
            }
            AppIconCell cell = new AppIconCell(parent.getContext(), getResourceProvider());
            cell.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(cell);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (holder.itemView instanceof CustomCell) {
                ((CustomCell) holder.itemView).bind();
                return;
            }
            LauncherIcon icon = icons.get(position - 1);
            ((AppIconCell) holder.itemView).set(icon, !customSelected && icon == previewIcon, false);
        }
    }

    /** Первая ячейка: выбор своего изображения; по размеру и отступам как остальные иконки. */
    private class CustomCell extends LinearLayout {

        private final FrameLayout box;
        private final ImageView image;
        private final View plus;
        private final Paint selectionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        CustomCell(Context context) {
            super(context);
            setWillNotDraw(false);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(10), AndroidUtilities.dp(4), AndroidUtilities.dp(12));
            box = new FrameLayout(context);
            // внутри контейнера 68dp кружок отступает на 5dp, как у остальных иконок
            final FrameLayout circleBox = new FrameLayout(context);
            final GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(getThemedColor(Theme.key_windowBackgroundGray));
            circleBox.setBackground(circle);
            circleBox.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setOval(0, 0, view.getWidth(), view.getHeight());
                }
            });
            circleBox.setClipToOutline(true);
            image = new ImageView(context);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            circleBox.addView(image, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            // плюс рисуется линиями ровно по центру кружка (у символа «+» шрифт смещает его вверх)
            final int plusColor = getThemedColor(Theme.key_featuredStickers_addButton);
            plus = new View(context) {
                private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

                @Override
                protected void onDraw(Canvas canvas) {
                    final float cx = getWidth() / 2f, cy = getHeight() / 2f;
                    final float half = Math.min(getWidth(), getHeight()) * 0.2f;
                    paint.setColor(plusColor);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    paint.setStrokeWidth(AndroidUtilities.dp(3.5f));
                    canvas.drawLine(cx - half, cy, cx + half, cy, paint);
                    canvas.drawLine(cx, cy - half, cx, cy + half, paint);
                }
            };
            circleBox.addView(plus, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            box.addView(circleBox, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER, 5, 5, 5, 5));
            addView(box, LayoutHelper.createLinear(68, 68, Gravity.CENTER_HORIZONTAL));
            final TextView title = new TextView(context);
            title.setGravity(Gravity.CENTER);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            title.setLineSpacing(0, 0.95f);
            title.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
            title.setText(FloatingDockConfig.tr("Своя\nиконка", "Custom\nicon"));
            addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                    Gravity.CENTER_HORIZONTAL, 0, 8, 0, 0));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            final int size = Math.max(AndroidUtilities.dp(40), Math.min(AndroidUtilities.dp(68),
                    MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight()));
            final LayoutParams params = (LayoutParams) box.getLayoutParams();
            if (params.width != size) {
                params.width = params.height = size;
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (!customSelected) {
                return;
            }
            selectionPaint.setColor(ColorUtils.blendARGB(getThemedColor(Theme.key_windowBackgroundWhite),
                    getThemedColor(Theme.key_featuredStickers_addButton), 0.07f));
            AndroidUtilities.rectTmp.set(AndroidUtilities.dp(2), AndroidUtilities.dp(2),
                    getWidth() - AndroidUtilities.dp(2), getHeight() - AndroidUtilities.dp(2));
            canvas.drawRoundRect(AndroidUtilities.rectTmp, AndroidUtilities.dp(16), AndroidUtilities.dp(16), selectionPaint);
        }

        void bind() {
            final Bitmap bitmap = CustomAppIcon.load(getContext());
            image.setImageBitmap(bitmap);
            plus.setVisibility(bitmap == null ? VISIBLE : GONE);
            invalidate();
        }
    }
}
