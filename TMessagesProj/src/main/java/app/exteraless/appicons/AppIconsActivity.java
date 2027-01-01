package app.exteraless.appicons;

import static org.telegram.messenger.LocaleController.getString;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.widget.ImageView;
import android.widget.LinearLayout;
import app.exteraless.appearance.FloatingDockConfig;
import org.telegram.ui.Components.BulletinFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearSmoothScroller;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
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
import java.util.List;

public class AppIconsActivity extends BaseFragment {

    private final ArrayList<LauncherIcon> icons = new ArrayList<>();
    private LauncherIcon appliedIcon;
    private LauncherIcon previewIcon;

    private static final int REQUEST_CUSTOM_ICON = 5217;
    private static final int TYPE_CUSTOM = 1;
    private static final int ICON_SECTION = 6100;
    private static final String[] ICON_FAMILIES = {"", "MATERIALLESS", "EXTERALESS", "EXTERAGRAM", "AYUGRAM", "CHERRYGRAM"};
    private int iconSection;

    private void updateIconSection() {
        if (heroView != null) heroView.resetSwipe();
        icons.clear();
        String family = ICON_FAMILIES[iconSection];
        for (LauncherIcon icon : AppIcons.available(currentAccount)) {
            if (icon.name().startsWith(family)) icons.add(icon);
        }
        if (listView != null) {
            listView.getAdapter().notifyDataSetChanged();
            if (!icons.isEmpty() && !customSelected && !icons.contains(previewIcon)) {
                preview(icons.get(0));
            }
            listView.scrollToPosition(currentPreviewPosition());
            updateHeroNeighbors();
        }
    }

    private ContentView contentView;
    private AppIconHeroView heroView;
    private RecyclerListView listView;
    private GridLayoutManager layoutManager;
    private FrameLayout buttonContainer;
    private ButtonWithCounterView button;
    private ButtonWithCounterView resetButton;
    private boolean customSelected;
    private boolean customDirty;
    private boolean changing;

    private int tint;
    private ValueAnimator tintAnimator;
    private GlassSourceColor glassSource;
    private int heroHeight;
    private int bottomInset;

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public View createView(Context context) {
        listView = null;
        updateIconSection();
        changing = customDirty = false;
        appliedIcon = previewIcon = AppIcons.current();
        customSelected = CustomAppIcon.isApplied(context);
        final Bitmap startCustom = customSelected ? CustomAppIcon.load(context) : null;
        customSelected = startCustom != null;
        if (!customSelected && !icons.contains(previewIcon) && !icons.isEmpty()) {
            previewIcon = icons.get(0);
        }
        tint = AppIcons.tint(customSelected ? AppIcons.accent(startCustom) : AppIcons.accent(context, previewIcon));

        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(false);
        actionBar.setCastShadows(false);
        actionBar.setAddToContainer(false);
        actionBar.setItemsColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText), false);
        actionBar.setItemsBackgroundColor(getThemedColor(Theme.key_listSelector), false);
        var categories = actionBar.createMenu().addItem(ICON_SECTION, R.drawable.ic_ab_other);
        String[] names = {FloatingDockConfig.tr("Все иконки", "All icons"), "materialless", "exteraless", "exteragram", "ayugram", "cherrygram"};
        for (int i = 0; i < names.length; i++) {
            categories.addSubItem(ICON_SECTION + 1 + i, R.drawable.msg_customize, names[i]);
        }
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id > ICON_SECTION && id <= ICON_SECTION + ICON_FAMILIES.length) {
                    iconSection = id - ICON_SECTION - 1;
                    updateIconSection();
                }
            }
        });

        contentView = new ContentView(context);

        glassSource = new GlassSourceColor();
        glassSource.setColor(topColor());
        actionBar.setupGlass(new BlurredBackgroundDrawableViewFactory(glassSource),
                BlurredBackgroundProviderImpl.topPanelChatActivity(getResourceProvider()));
        if (RecyclerListView.materialSettingsEnabled()) {
            actionBar.setTitle(FloatingDockConfig.tr("Иконка приложения", "App icon"));
            actionBar.setCenterTitleAndGlass(true);
            getBaseSimpleGlass().applyMaterialHeader(actionBar, getResourceProvider());
        } else {
            actionBar.setGlassOnlyBack();
        }

        heroView = new AppIconHeroView(context, getResourceProvider());
        if (customSelected) {
            heroView.setCustom(startCustom, customTitle());
        } else {
            heroView.set(previewIcon);
        }
        contentView.addView(heroView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP));

        listView = new RecyclerListView(context, getResourceProvider());
        layoutManager = new GridLayoutManager(context, 1, RecyclerView.HORIZONTAL, false);
        listView.setLayoutManager(layoutManager);
        listView.setAdapter(new Adapter());
        listView.setClipToPadding(false);
        listView.setVerticalScrollBarEnabled(false);
        listView.setSelectorDrawableColor(Color.TRANSPARENT);
        listView.setOnItemClickListener((view, position) -> {
            if (changing || heroView.isSettling()) return;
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
        contentView.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 58, Gravity.BOTTOM, 0, 0, 0, 82));
        heroView.setOnTouchListener(new View.OnTouchListener() {
            private final int slop = ViewConfiguration.get(context).getScaledTouchSlop();
            private float downX, downY;
            private boolean dragging, cancelled;

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        if (changing || heroView.isSettling()) return false;
                        if (event.getY() < heroView.carouselTop()
                                || event.getY() >= heroView.carouselTop() + heroView.carouselHeight()) return false;
                        view.getParent().requestDisallowInterceptTouchEvent(true);
                        downX = event.getX();
                        downY = event.getY();
                        dragging = false;
                        cancelled = false;
                        heroView.setSwipeOffset(0);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (cancelled) return true;
                        float x = event.getX() - downX;
                        float y = event.getY() - downY;
                        dragging |= Math.abs(x) > slop && Math.abs(x) > Math.abs(y);
                        if (dragging) {
                            heroView.setSwipeOffset(x);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (cancelled) return true;
                        float delta = event.getX() - downX;
                        if (dragging && Math.abs(delta) >= AndroidUtilities.dp(32)) {
                            movePreview(delta < 0 ? 1 : -1);
                        } else if (!dragging && Math.abs(delta) <= slop && Math.abs(event.getY() - downY) <= slop) {
                            movePreview(heroView.neighborDirection(event.getX(), event.getY()));
                        } else {
                            heroView.settleSwipe();
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                    case MotionEvent.ACTION_POINTER_DOWN:
                        cancelled = true;
                        heroView.settleSwipe();
                        return true;
                    default:
                        return true;
                }
            }
        });

        button = new ButtonWithCounterView(context, true, getResourceProvider());
        button.setRoundRadius(24);
        button.setColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        button.setTextColor(getThemedColor(Theme.key_windowBackgroundWhite));
        button.setOnClickListener(v -> {
            if (!heroView.isSettling()) apply();
        });
        resetButton = new ButtonWithCounterView(context, true, getResourceProvider());
        resetButton.setRoundRadius(24);
        resetButton.setColor(getThemedColor(Theme.key_windowBackgroundGray));
        resetButton.setTextColorKey(Theme.key_featuredStickers_addButton);
        resetButton.setText(FloatingDockConfig.tr("Сброс", "Reset"), false);
        resetButton.setOnClickListener(v -> {
            if (!heroView.isSettling()) resetCustom();
        });
        final LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.addView(resetButton, LayoutHelper.createLinear(0, 48, 1f, 0, 0, 8, 0));
        buttons.addView(button, LayoutHelper.createLinear(0, 48, 1f, 0, 0, 0, 0));
        updateButton(false);
        listView.scrollToPosition(currentPreviewPosition());
        buttonContainer = new FrameLayout(context);
        buttonContainer.addView(buttons, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 48, Gravity.BOTTOM, 16, 12, 16, 12));
        buttonContainer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> updateListPadding());
        contentView.addView(buttonContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        contentView.addView(actionBar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP));
        fragmentView = contentView;
        return contentView;
    }

    @Override
    public boolean isSwipeBackEnabled(MotionEvent event) {
        if (heroView != null && inGestureRegion(event, heroView, heroView.carouselTop(), heroView.carouselHeight())) {
            return false;
        }
        if (listView != null && inGestureRegion(event, listView, 0, listView.getHeight())) return false;
        return super.isSwipeBackEnabled(event);
    }

    private static boolean inGestureRegion(MotionEvent event, View view, int top, int height) {
        if (!view.isShown() || height <= 0) return false;
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        float x = event.getRawX() - location[0];
        float y = event.getRawY() - location[1];
        return x >= 0 && x < view.getWidth() && y >= top && y < top + height;
    }

    @Override
    public void onFragmentDestroy() {
        if (heroView != null) heroView.resetSwipe();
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

    private int currentPreviewPosition() {
        return customSelected ? 0 : Math.max(0, icons.indexOf(previewIcon) + 1);
    }

    private void movePreview(int direction) {
        if (changing || heroView.isSettling()) return;
        int position = currentPreviewPosition();
        int next = Math.max(0, Math.min(icons.size(), position + direction));
        if (next == position) {
            heroView.settleSwipe();
            return;
        }
        if (next == 0 && (getParentActivity() == null || !CustomAppIcon.exists(getParentActivity()))) {
            heroView.settleSwipe();
            pickCustomIcon();
            return;
        }
        centerThumbnail(next);
        heroView.settleSwipe(direction, () -> {
            if (next == 0) selectSavedCustom();
            else preview(icons.get(next - 1), false);
        });
    }

    private void centerThumbnail(int position) {
        LinearSmoothScroller scroller = new LinearSmoothScroller(listView.getContext()) {
            @Override public int calculateDtToFit(int start, int end, int boxStart, int boxEnd, int snap) {
                return (boxStart + boxEnd - start - end) / 2;
            }
        };
        scroller.setTargetPosition(position);
        layoutManager.startSmoothScroll(scroller);
    }

    private void updateHeroNeighbors() {
        if (heroView == null || getContext() == null) return;
        int position = currentPreviewPosition();
        LauncherIcon previous = position > 1 ? icons.get(position - 2) : null;
        LauncherIcon next = position < icons.size() ? icons.get(position) : null;
        boolean customOnLeft = position == 1;
        Bitmap bitmap = customOnLeft ? CustomAppIcon.load(getContext()) : null;
        LauncherIcon farPrevious = position > 2 ? icons.get(position - 3) : null;
        LauncherIcon farNext = position + 1 < icons.size() ? icons.get(position + 1) : null;
        heroView.setNeighbors(previous, customOnLeft, bitmap, next, farPrevious, farNext);
        // Keep the images entering on the next swipe ready without decoding during the animation.
        Context context = getContext().getApplicationContext();
        LauncherIcon before = position > 3 ? icons.get(position - 4) : null;
        LauncherIcon after = position + 2 < icons.size() ? icons.get(position + 2) : null;
        Utilities.globalQueue.postRunnable(() -> {
            if (farPrevious != null) AppIcons.accent(context, farPrevious);
            if (farNext != null) AppIcons.accent(context, farNext);
            if (before != null) AppIcons.accent(context, before);
            if (after != null) AppIcons.accent(context, after);
        });
    }

    private void preview(LauncherIcon icon) {
        preview(icon, true);
    }

    private void preview(LauncherIcon icon, boolean fadeIcon) {
        if (icon == previewIcon && !customSelected) {
            return;
        }
        customSelected = false;
        previewIcon = icon;
        heroView.set(icon, fadeIcon);
        if (fadeIcon) {
            animateTint(AppIcons.tint(AppIcons.accent(getContext(), icon)));
        } else {
            Context context = getContext();
            if (context != null) {
                Utilities.globalQueue.postRunnable(() -> {
                    int accent = AppIcons.accent(context.getApplicationContext(), icon);
                    AndroidUtilities.runOnUIThread(() -> {
                        if (!isFinished && previewIcon == icon && !customSelected) {
                            animateTint(AppIcons.tint(accent));
                        }
                    });
                });
            }
        }
        updateButton(true);
        for (int i = 0; i < listView.getChildCount(); i++) {
            View child = listView.getChildAt(i);
            if (child instanceof AppIconCell) {
                AppIconCell cell = (AppIconCell) child;
                cell.set(cell.getIcon(), !customSelected && cell.getIcon() == previewIcon);
            } else if (child instanceof CustomCell) {
                ((CustomCell) child).bindSelection();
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
        final Context context = getParentActivity().getApplicationContext();
        runCustomTask(() -> CustomAppIcon.save(context, uri) ? CustomAppIcon.load(context) : null, bitmap -> {
            if (bitmap == null) {
                BulletinFactory.of(this).createSimpleBulletin(R.raw.error,
                        FloatingDockConfig.tr("Не удалось сохранить изображение", "Couldn’t save the image")).show();
                return;
            }
            customSelected = customDirty = true;
            heroView.setCustom(bitmap, customTitle());
            animateTint(AppIcons.tint(AppIcons.accent(bitmap)));
            updateButton(true);
            refreshCells();
        });
    }

    private CharSequence customTitle() {
        return FloatingDockConfig.tr("Ярлык из фото", "Photo shortcut");
    }

    private void refreshCells() {
        if (listView == null) {
            return;
        }
        for (int i = 0; i < listView.getChildCount(); i++) {
            final View child = listView.getChildAt(i);
            if (child instanceof AppIconCell) {
                final AppIconCell cell = (AppIconCell) child;
                cell.set(cell.getIcon(), !customSelected && cell.getIcon() == previewIcon);
            } else if (child instanceof CustomCell) {
                ((CustomCell) child).bind();
            }
        }
    }

    private void resetCustom() {
        if (getParentActivity() == null) return;
        final Context context = getParentActivity().getApplicationContext();
        runCustomTask(() -> CustomAppIcon.disable(context, true), success -> {
            if (!success) {
                showChangeError();
                return;
            }
            customSelected = customDirty = false;
            previewIcon = appliedIcon = AppIcons.current();
            heroView.set(previewIcon);
            animateTint(AppIcons.tint(AppIcons.accent(getContext(), previewIcon)));
            updateButton(true);
            refreshCells();
            BulletinFactory.of(this).createSimpleBulletin(R.raw.info,
                    FloatingDockConfig.tr("Ярлык сброшен", "Shortcut reset")).show();
        });
    }

    private void applyCustom() {
        final Context context = getParentActivity().getApplicationContext();
        final boolean saved = !customDirty;
        runCustomTask(() -> {
            if (saved && CustomAppIcon.stillApplied(context)) return null;
            CharSequence label = context.getApplicationInfo().loadLabel(context.getPackageManager());
            return CustomAppIcon.apply(context, label);
        }, result -> {
            if (result == null) {
                finishFragment();
            } else if (result == CustomAppIcon.Result.FAILED) {
                showChangeError();
            } else {
                customDirty = false;
                updateButton(true);
                BulletinFactory.of(this).createSimpleBulletin(R.raw.info, result == CustomAppIcon.Result.UPDATED
                        ? FloatingDockConfig.tr("Ярлык обновлён", "Shortcut updated")
                        : FloatingDockConfig.tr("Подтвердите добавление ярлыка на рабочий стол", "Confirm adding the home screen shortcut")).show();
            }
        });
    }

    private void showChangeError() {
        BulletinFactory.of(this).createSimpleBulletin(R.raw.error,
                FloatingDockConfig.tr("Не удалось сменить иконку", "Couldn’t change the icon")).show();
    }

    private void setChanging(boolean busy) {
        changing = busy;
        button.setEnabled(!busy);
        resetButton.setEnabled(!busy);
        button.setLoading(busy);
    }

    private boolean finishChange(View source) {
        if (source != button || isFinished || isFinishing() || getParentActivity() == null) return false;
        setChanging(false);
        return true;
    }

    private <T> void runCustomTask(Utilities.Callback0Return<T> task, Utilities.Callback<T> done) {
        if (changing || button == null || isFinished || isFinishing()) return;
        final View source = button;
        setChanging(true);
        if (!Utilities.globalQueue.postRunnable(() -> {
            try {
                T value = task.run();
                AndroidUtilities.runOnUIThread(() -> {
                    if (finishChange(source)) done.run(value);
                });
            } catch (RuntimeException e) {
                FileLog.e(e);
                AndroidUtilities.runOnUIThread(() -> {
                    if (finishChange(source)) showChangeError();
                });
            }
        }) && finishChange(source)) showChangeError();
    }

    private void apply() {
        if (changing || isFinished || isFinishing() || getParentActivity() == null) return;
        if (customSelected) {
            applyCustom();
            return;
        }
        if (previewIcon == null) {
            return;
        }
        if (previewIcon != appliedIcon && AppIcons.locked(previewIcon)) {
            showDialog(new PremiumFeatureBottomSheet(this, PremiumPreviewFragment.PREMIUM_FEATURE_APPLICATION_ICONS, true));
            return;
        }
        final LauncherIcon selected = previewIcon;
        final boolean keep = selected == appliedIcon && !CustomAppIcon.hasSelection(getParentActivity());
        final View source = button;
        setChanging(true);
        AppIcons.apply(selected, success -> {
            if (!finishChange(source)) return;
            appliedIcon = success ? selected : AppIcons.current();
            updateButton(true);
            if (!success) {
                showChangeError();
            } else if (keep) {
                finishFragment();
            } else {
                Bulletin.make(this, new AppIconBulletinLayout(getContext(), appliedIcon, getResourceProvider()), Bulletin.DURATION_SHORT).show();
            }
        });
    }

    private void updateButton(boolean animated) {
        updateHeroNeighbors();
        if (button != null) {
            if (customSelected) {
                button.setText(customDirty ? FloatingDockConfig.tr("Создать ярлык", "Create shortcut")
                        : FloatingDockConfig.tr("Оставить ярлык", "Keep shortcut"), animated);
            } else {
                button.setText(getString(R.string.AppIconsApply), animated);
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

    private void updateListPadding() {
        if (listView == null) {
            return;
        }
        int side = AndroidUtilities.dp(8);
        int top = AndroidUtilities.dp(4);
        int bottom = AndroidUtilities.dp(4);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) listView.getLayoutParams();
        int margin = bottomInset + AndroidUtilities.dp(82);
        if (lp.bottomMargin != margin) {
            lp.bottomMargin = margin;
            listView.setLayoutParams(lp);
        }
        if (listView.getPaddingTop() != top || listView.getPaddingBottom() != bottom || listView.getPaddingLeft() != side) {
            // список стоял в самом начале (или ещё не разложен): после смены отступа
            // возвращаем его к началу, иначе он открывается прокрученным «с середины»
            final boolean empty = listView.getChildCount() == 0;
            listView.setPadding(side, top, side, bottom);
            if (empty) {
                layoutManager.scrollToPositionWithOffset(currentPreviewPosition(), 0);
            }
        }
    }

    private class ContentView extends FrameLayout {

        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int glowColor;
        private float glowCy, glowCx;
        private int glowWidth;

        ContentView(Context context) {
            super(context);
            setWillNotDraw(false);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            int height = MeasureSpec.getSize(heightMeasureSpec);
            boolean wide = width > height && width >= AndroidUtilities.dp(560);
            int header = AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight();
            int bottomMargin = bottomInset + AndroidUtilities.dp(82);
            int listHeight = AndroidUtilities.dp(58);
            int heroWidth = wide ? width / 2 : width;
            FrameLayout.LayoutParams heroParams = (FrameLayout.LayoutParams) heroView.getLayoutParams();
            heroParams.width = wide ? heroWidth : LayoutHelper.MATCH_PARENT;
            heroParams.gravity = Gravity.TOP | Gravity.LEFT;
            FrameLayout.LayoutParams listParams = (FrameLayout.LayoutParams) listView.getLayoutParams();
            listParams.width = wide ? width - heroWidth : LayoutHelper.MATCH_PARENT;
            listParams.height = listHeight;
            listParams.bottomMargin = bottomMargin;
            listParams.gravity = Gravity.BOTTOM | Gravity.RIGHT;
            int minTop = header + AndroidUtilities.dp(8);
            int textHeight = heroView.getTextBlockHeight();
            int available = height - bottomMargin - (wide ? 0 : listHeight) - minTop - textHeight;
            int widthLimit = (int) (heroWidth * .49f);
            int previewSize = Math.max(AndroidUtilities.dp(32),
                    Math.min(AndroidUtilities.dp(AppIconHeroView.PREVIEW_DP), Math.min(available, widthLimit)));
            int topPadding = minTop + Math.max(0, Math.round((available - previewSize) * .55f));
            heroView.setPadding(0, topPadding, 0, 0);
            heroView.setPreviewSizeDp(Math.round(previewSize / AndroidUtilities.density));
            buttonContainer.setPadding(0, 0, 0, bottomInset);

            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            int measuredHeroHeight = heroView.getMeasuredHeight();
            if (measuredHeroHeight > 0 && measuredHeroHeight != heroHeight) {
                heroHeight = measuredHeroHeight;
                AndroidUtilities.runOnUIThread(AppIconsActivity.this::updateListPadding);
            }
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                int center = Math.round(heroView.previewCenterY());
                int half = Math.min(AndroidUtilities.dp(66), heroView.carouselHeight() / 2);
                setSystemGestureExclusionRects(List.of(
                        new Rect(heroView.getLeft(), center - half, heroView.getRight(), center + half),
                        new Rect(listView.getLeft(), listView.getTop(), listView.getRight(), listView.getBottom())));
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawColor(baseColor());
            if (tint == 0 || heroHeight <= 0) {
                return;
            }
            float cy = heroView.previewCenterY();
            float cx = heroView.getLeft() + heroView.getWidth() * .5f;
            if (glowColor != tint || glowWidth != getWidth() || glowCy != cy || glowCx != cx) {
                glowColor = tint;
                glowWidth = getWidth();
                glowCy = cy;
                glowCx = cx;
                float radius = Math.max(heroView.getWidth(), heroHeight) * 0.9f;
                glowPaint.setShader(new RadialGradient(cx, cy, radius,
                        new int[]{ColorUtils.setAlphaComponent(tint, 200), ColorUtils.setAlphaComponent(tint, 0)},
                        new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            }
            canvas.drawRect(0, 0, getWidth(), getHeight(), glowPaint);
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
                custom.setLayoutParams(new RecyclerView.LayoutParams(AndroidUtilities.dp(58), AndroidUtilities.dp(AppIconCell.SIZE_DP)));
                return new RecyclerListView.Holder(custom);
            }
            AppIconCell cell = new AppIconCell(parent.getContext(), getResourceProvider());
            cell.setLayoutParams(new RecyclerView.LayoutParams(AndroidUtilities.dp(58), AndroidUtilities.dp(AppIconCell.SIZE_DP)));
            return new RecyclerListView.Holder(cell);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (holder.itemView instanceof CustomCell) {
                ((CustomCell) holder.itemView).bind();
                return;
            }
            LauncherIcon icon = icons.get(position - 1);
            ((AppIconCell) holder.itemView).set(icon, !customSelected && icon == previewIcon);
        }
    }

    private class CustomCell extends FrameLayout {
        private final ImageView image;
        private final View plus;
        private long boundImageRevision = -1;
        private final Paint selectionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        CustomCell(Context context) {
            super(context);
            setWillNotDraw(false);
            setContentDescription(FloatingDockConfig.tr("Ярлык из фото", "Photo shortcut"));
            FrameLayout box = new FrameLayout(context);
            GradientDrawable surface = new GradientDrawable();
            surface.setCornerRadius(AndroidUtilities.dp(10));
            surface.setColor(getThemedColor(Theme.key_windowBackgroundGray));
            box.setBackground(surface);
            box.setClipToOutline(true);
            image = new ImageView(context);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            box.addView(image, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            plus = new View(context) {
                private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

                @Override
                protected void onDraw(Canvas canvas) {
                    float cx = getWidth() / 2f;
                    float cy = getHeight() / 2f;
                    float half = AndroidUtilities.dp(7);
                    paint.setColor(getThemedColor(Theme.key_featuredStickers_addButton));
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    paint.setStrokeWidth(AndroidUtilities.dp(3));
                    canvas.drawLine(cx - half, cy, cx + half, cy, paint);
                    canvas.drawLine(cx, cy - half, cx, cy + half, paint);
                }
            };
            box.addView(plus, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            addView(box, LayoutHelper.createFrame(42, 42, Gravity.CENTER));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (isSelected()) {
                AppIconCell.drawSelection(canvas, getWidth(), getHeight(), getResourceProvider(), selectionPaint);
            }
        }

        void bind() {
            long revision = CustomAppIcon.imageRevision();
            Bitmap bitmap = CustomAppIcon.load(getContext());
            image.setImageBitmap(bitmap);
            plus.setVisibility(bitmap == null ? VISIBLE : GONE);
            // Retry an unreadable or concurrently replaced image on the next preview.
            boundImageRevision = (bitmap != null || !CustomAppIcon.exists(getContext()))
                    && revision == CustomAppIcon.imageRevision() ? revision : -1;
            setSelected(customSelected);
            invalidate();
        }

        void bindSelection() {
            if (boundImageRevision != CustomAppIcon.imageRevision()) {
                bind();
            } else if (isSelected() != customSelected) {
                setSelected(customSelected);
                invalidate();
            }
        }
    }
}
