package app.exteraless.settingslist;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.transition.ChangeBounds;
import android.transition.TransitionManager;
import android.util.TypedValue;
import android.util.StateSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewOutlineProvider;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.SimpleTextView;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.PeerColorActivity;
import org.telegram.ui.Stars.StarGiftPatterns;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.UItem;

import java.util.ArrayList;

import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.appearance.MaterialMotion;
import app.exteraless.premium.SharedLocalPremium;
import app.exteraless.premium.ProfileDesignSync;
import app.exteraless.updater.GitHubUpdater;

/**
 * Главный экран настроек в стиле Material 3 Expressive: заголовок, карточка профиля
 * (аватар с выбранной формой, «Аккаунты» и карандаш), строка «Обновления», компактные
 * плитки materialless и плагинов и карточка «О приложении». Включается переключателем в настройках materialless
 * ({@link app.exteraless.features.BuiltInFeatures#expressiveSettings()}).
 * Высота блоков зависит от содержимого.
 */
public final class ExpressiveSettings {

    public interface ColorSource {
        int get(int key);
    }

    public interface Actions {
        void openAvatarMenu();

        AccountsMorphMenu showAccounts(View anchor, int fill, int ink, CharSequence label, boolean centered);

        void editProfile();

        void openMaterialless();

        void openPlugins();

        void openUpdate();

        void openAbout();

        boolean aboutLongPress();

        default void openSupporter(int account, long userId, long displayId) {}
    }

    private static final int H_CARD = 112;

    private final Context context;
    private final Actions actions;
    private final ColorSource colors;
    private final int titleHeightDp;
    public final boolean largeCards;
    private final int centerAvatarSize;
    private final int sideAvatarSize;
    private int avatarPosition = -1;
    private final boolean stacked;

    public final FrameLayout titleBlock;
    public final FrameLayout profileBlock;
    public final FrameLayout bannerBlock;
    /** Компактный ряд настроек клиента и плагинов. */
    public final FrameLayout tilesBlock;
    public final FrameLayout aboutBlock;

    public final AvatarDrawable avatarDrawable = new AvatarDrawable();
    public final ProfileShapeAvatarView avatarView;

    private final TextView titleText;

    private final FrameLayout cardSurface;
    private final LinearLayout column;
    private final LinearLayout buttons;
    private final View actionsGap;
    private final SimpleTextView nameView;
    private final View profilePattern;
    private final LiveCoverView liveCover;
    private int studioStyle = ProfileStudioStyle.DEFAULT;
    private int profileAccount = -1;
    private long profileOwner;
    private boolean coverPersonalized;
    private final AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable patternEmoji;
    private final AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable statusEmoji;
    private final AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable supporterSeal;
    private MessagesController.PeerColor profileColor;
    private int avatarPaletteSeed, avatarPaletteGeneration;
    private final AvatarPalette avatarPalette;
    private int profilePatternColor;
    private final TextView subView;
    private final FrameLayout cameraButton;
    private final ImageView cameraIcon;
    private final LinearLayout accountsButton;
    private final ImageView accountsIcon;
    private final TextView accountsText;
    private int accountsMenuFill, accountsMenuInk;
    private final FrameLayout editButton;
    private final ImageView editIcon;

    private final LinearLayout bannerSurface;
    private final Badge bannerBadge;
    private final TextView bannerTitle;
    private final TextView bannerSub;

    private final TextView bannerAction;
    private boolean bannerHasRelease;

    private final Tile tileMl;
    private final Tile tilePlugins;
    private final FrameLayout[] slots = new FrameLayout[2];
    private int topSpacePx;
    private int collapseTop;
    private float identityCollapse;
    private boolean identityOverlay;
    private final int[] overlayLocation = new int[2];
    private final int[] cardLocation = new int[2];
    private final int[] toolbarLocation = new int[2];
    private AvatarPositionDrag avatarPositionDrag;

    private final LinearLayout aboutSurface;
    private final Badge aboutBadge;
    private final TextView aboutTitle;
    private final TextView aboutSub;
    private final FrameLayout chevronButton;
    private final ImageView chevronIcon;

    private static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }

    public ExpressiveSettings(Context context, Actions actions, ColorSource colors) {
        this.context = context;
        this.actions = actions;
        this.colors = colors;
        largeCards = BuiltInFeatures.largeCards();
        final android.content.res.Configuration config = context.getResources().getConfiguration();
        stacked = config.screenWidthDp / Math.max(1f, config.fontScale) < (largeCards ? 310 : 286);
        final boolean narrow = config.screenWidthDp < 360 || config.fontScale > 1.25f;
        centerAvatarSize = dp(narrow ? 94 : 120);
        sideAvatarSize = dp(narrow ? 62 : largeCards ? 88 : 72);

        final int actionBarDp = Math.round(ActionBar.getCurrentActionBarHeight() / AndroidUtilities.density);
        titleHeightDp = actionBarDp + 10;

        // ------------------------------------------------------------ заголовок
        titleBlock = new FrameLayout(context);
        // заголовок «Настройки» живёт в верхней панели, здесь только отступ под подложку
        titleText = text(32, true, 1);
        titleText.setText(LocaleController.getString(R.string.Settings));

        // ------------------------------------------------------------ карточка профиля
        profileBlock = new FrameLayout(context);
        cardSurface = new FrameLayout(context) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent event) {
                // A clipped-out control must not react underneath the fixed header.
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    if (event.getY() < collapseTop) return false;
                    if (identityOverlay && column != null && buttons != null
                            && event.getY() < column.getTop() + buttons.getTop()) {
                        // Side-aligned cards still have an independent, visible camera button.
                        boolean sideCamera = cameraButton != null && cameraButton.getParent() == this
                                && event.getX() >= cameraButton.getX() && event.getX() <= cameraButton.getX() + cameraButton.getWidth()
                                && event.getY() >= cameraButton.getY() && event.getY() <= cameraButton.getY() + cameraButton.getHeight();
                        if (!sideCamera) return false;
                    }
                }
                return super.dispatchTouchEvent(event);
            }
        };
        cardSurface.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                int bottom = view.getHeight();
                if (collapseTop >= bottom || view.getWidth() == 0) {
                    outline.setEmpty();
                    return;
                }
                outline.setRoundRect(0, collapseTop, view.getWidth(), bottom,
                        Math.min(dp(32), Math.min(view.getWidth(), bottom - collapseTop) * .5f));
            }
        });
        profileBlock.addView(cardSurface, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP, dp(12), dp(4), dp(12), dp(4)));
        cardSurface.setMinimumHeight(dp(largeCards ? 148 : H_CARD - 8));
        cardSurface.setClipToOutline(true);
        liveCover = new LiveCoverView(context);
        cardSurface.addView(liveCover, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.TOP, 0, 0, 0, 0));
        profilePattern = new View(context) {
            private final RectF portrait = new RectF();

            @Override
            protected void onDraw(Canvas canvas) {
                if (patternEmoji.isEmpty() || avatarView == null || avatarView.getWidth() == 0) return;
                float sx = avatarView.getScaleX(), sy = avatarView.getScaleY();
                float x = avatarView.getX() + avatarView.getPivotX() * (1f - sx);
                float y = avatarView.getY() + avatarView.getPivotY() * (1f - sy);
                portrait.set(x, y, x + avatarView.getWidth() * sx, y + avatarView.getHeight() * sy);
                StarGiftPatterns.drawProfileAnimatedPattern(canvas, patternEmoji, getWidth(),
                        getHeight() * .66f, 1f - identityCollapse, portrait, 1f);
            }

            @Override
            protected void onAttachedToWindow() {
                super.onAttachedToWindow();
                patternEmoji.attach();
            }

            @Override
            protected void onDetachedFromWindow() {
                patternEmoji.detach();
                super.onDetachedFromWindow();
            }
        };
        patternEmoji = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(profilePattern, false, dp(20),
                AnimatedEmojiDrawable.CACHE_TYPE_ALERT_PREVIEW_STATIC);
        cardSurface.addView(profilePattern, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.TOP, 0, 0, 0, 0));

        avatarDrawable.setBackgroundClippedByParent(true);
        avatarView = new ProfileShapeAvatarView(context, BuiltInFeatures.profileAvatarShape(),
                colors.get(Theme.key_featuredStickers_addButton));
        avatarView.useMeasuredProfileFrame();
        avatarPalette = new AvatarPalette(seed -> {
            avatarPaletteSeed = seed;
            final int generation = ++avatarPaletteGeneration;
            AndroidUtilities.runOnUIThread(() -> {
                if (generation == avatarPaletteGeneration && avatarView.isAttachedToWindow()) applyColors();
            });
        });
        avatarView.observeImage(receiver -> syncAvatarPalette(), avatarPalette::suspend);
        avatarView.setContentDescription(LocaleController.getString(R.string.SetProfilePhoto));
        avatarView.setOnClickListener(v -> actions.openAvatarMenu());
        avatarView.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> profilePattern.invalidate());
        press(avatarView);

        cameraButton = new FrameLayout(context);
        cameraIcon = icon(R.drawable.filled_premium_camera);
        cameraButton.addView(cameraIcon, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER, 0, 0, 0, 0));
        cameraButton.setContentDescription(LocaleController.getString(R.string.SetProfilePhoto));
        cameraButton.setOnClickListener(v -> actions.openAvatarMenu());

        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        cardSurface.addView(column);
        cardSurface.addView(avatarView);

        nameView = new SimpleTextView(context) {
            @Override
            protected void onAttachedToWindow() {
                super.onAttachedToWindow();
                statusEmoji.attach();
                supporterSeal.attach();
            }

            @Override
            protected void onDetachedFromWindow() {
                statusEmoji.detach();
                supporterSeal.detach();
                super.onDetachedFromWindow();
            }
        };
        nameView.setTextSize(largeCards ? 22 : 20);
        nameView.setTypeface(AndroidUtilities.bold());
        nameView.setMaxLines(largeCards ? 2 : 1);
        nameView.setDrawablePadding(dp(5));
        statusEmoji = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(nameView, dp(24), AnimatedEmojiDrawable.CACHE_TYPE_KEYBOARD);
        supporterSeal = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(nameView, dp(24), AnimatedEmojiDrawable.CACHE_TYPE_KEYBOARD);
        column.addView(nameView, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));
        subView = text(13, false, 1);
        column.addView(subView, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(2), 0, 0));

        actionsGap = new View(context);
        column.addView(actionsGap);

        buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        buttons.setClipChildren(false);
        column.setClipChildren(false);
        column.addView(buttons, ll(ViewGroup.LayoutParams.MATCH_PARENT, dp(largeCards ? 52 : 48), 0, 0, 0, 0, 0));

        accountsButton = new LinearLayout(context);
        accountsButton.setOrientation(LinearLayout.HORIZONTAL);
        accountsButton.setGravity(Gravity.CENTER);
        accountsButton.setPadding(dp(8), 0, dp(8), 0);
        accountsIcon = icon(R.drawable.msg_openprofile);
        if (narrow) accountsIcon.setVisibility(View.GONE);
        accountsButton.addView(accountsIcon, ll(dp(20), dp(20), 0, 0, 0, dp(4), 0));
        accountsText = text(14, true, 1);
        accountsText.setText(tr("Аккаунты", "Accounts"));
        accountsButton.setContentDescription(accountsText.getText());
        if (android.os.Build.VERSION.SDK_INT >= 26) accountsText.setAutoSizeTextTypeUniformWithConfiguration(11, 14, 1, TypedValue.COMPLEX_UNIT_SP);
        accountsButton.addView(accountsText, ll(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));
        buttons.addView(accountsButton, ll(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f, 0, 0, 0, 0));
        AccountsMorphMenu.bind(accountsButton, () -> actions.showAccounts(accountsButton,
                accountsMenuFill, accountsMenuInk, accountsText.getText(),
                avatarPosition == BuiltInFeatures.AVATAR_CENTER));

        editButton = new FrameLayout(context);
        editIcon = icon(R.drawable.msg_edit);
        editButton.addView(editIcon, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER, 0, 0, 0, 0));
        buttons.addView(editButton);
        editButton.setOnClickListener(v -> actions.editProfile());
        editButton.setContentDescription(LocaleController.getString(R.string.Edit));

        // ------------------------------------------------------------ баннер обновления
        bannerBlock = new FrameLayout(context);
        bannerSurface = new LinearLayout(context);
        bannerSurface.setOrientation(LinearLayout.HORIZONTAL);
        bannerSurface.setGravity(Gravity.CENTER_VERTICAL);
        final int badgeSize = dp(largeCards ? 54 : 36);
        final int badgeInset = dp(largeCards ? 18 : 14);
        bannerSurface.setPadding(badgeInset, dp(largeCards ? 18 : 12), badgeInset, dp(largeCards ? 18 : 12));
        bannerBlock.addView(bannerSurface, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP, dp(12), dp(4), dp(12), dp(4)));
        bannerBadge = new Badge(R.drawable.msg_download, 3);
        bannerSurface.addView(bannerBadge.view, ll(badgeSize, badgeSize, 0, 0, 0, dp(12), 0));
        final LinearLayout bannerColumn = new LinearLayout(context);
        bannerColumn.setOrientation(LinearLayout.VERTICAL);
        bannerSurface.addView(bannerColumn, ll(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, 0, 0, 0, 0));
        bannerTitle = text(16, true, 2);
        bannerColumn.addView(bannerTitle, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));
        bannerSub = text(13, false, 2);
        bannerSub.setText(tr("Нажмите, чтобы посмотреть изменения", "Tap to see what’s new"));
        bannerColumn.addView(bannerSub, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(2), 0, 0));
        bannerAction = text(16, true, 1);
        bannerAction.setText(tr("Открыть", "Open"));
        bannerAction.setVisibility(View.GONE);
        bannerAction.setPadding(dp(8), dp(8), dp(4), dp(8));
        bannerSurface.addView(bannerAction, ll(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, dp(8), 0, 0, 0));
        bannerSurface.setOnClickListener(v -> actions.openUpdate());
        press(bannerSurface);

        // ------------------------------------------------------------ плитки (квадратные 1:1)
        tileMl = new Tile(R.drawable.ml_tile_materialless_light, 7, "materialless",
                 tr("Все настройки клиента", "All client settings"), actions::openMaterialless);
        tilePlugins = new Tile(R.drawable.msg_plugins, 4, tr("Плагины", "Plugins"),
                 tr("Установка и разрешения", "Install and permissions"), actions::openPlugins);

        tilesBlock = new FrameLayout(context);
        buildRow(tilesBlock, 0);

        // ------------------------------------------------------------ «О приложении»
        aboutBlock = new FrameLayout(context);
        aboutSurface = new LinearLayout(context);
        aboutSurface.setOrientation(LinearLayout.HORIZONTAL);
        aboutSurface.setGravity(Gravity.CENTER_VERTICAL);
        aboutSurface.setPadding(badgeInset, dp(largeCards ? 18 : 12), badgeInset, dp(largeCards ? 18 : 12));
        aboutBlock.addView(aboutSurface, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP, dp(12), dp(4), dp(12), dp(12)));
        aboutBadge = new Badge(R.drawable.msg_info, 1);
        aboutSurface.addView(aboutBadge.view, ll(badgeSize, badgeSize, 0, 0, 0, dp(12), 0));
        final LinearLayout aboutColumn = new LinearLayout(context);
        aboutColumn.setOrientation(LinearLayout.VERTICAL);
        aboutSurface.addView(aboutColumn, ll(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, 0, 0, 0, 0));
        aboutTitle = text(17, true, 2);
        aboutTitle.setText(tr("О приложении", "About"));
        aboutColumn.addView(aboutTitle, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));
        aboutSub = text(15, false, 2);
        aboutSub.setTextDirection(View.TEXT_DIRECTION_LTR);
        aboutColumn.addView(aboutSub, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(2), 0, 0));
        chevronButton = new FrameLayout(context);
        chevronIcon = icon(R.drawable.msg_arrowright);
        if (LocaleController.isRTL) chevronIcon.setScaleX(-1);
        chevronButton.addView(chevronIcon, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER, 0, 0, 0, 0));
        aboutSurface.addView(chevronButton, ll(dp(32), dp(32), 0, dp(8), 0, 0, 0));
        aboutSurface.setOnClickListener(v -> actions.openAbout());
        aboutSurface.setOnLongClickListener(v -> actions.aboutLongPress());
        press(aboutSurface);

        layoutAvatar(BuiltInFeatures.profileAvatarPosition(), false);
        avatarPositionDrag = AvatarPositionDrag.attach(avatarView, cardSurface, () -> identityCollapse == 0f && avatarView.isShown(),
                () -> avatarPosition, this::avatarTargetCenterX, position -> {
                    if (profileAccount < 0 || profileOwner <= 0 || org.telegram.messenger.UserConfig.getInstance(profileAccount).getClientUserId() != profileOwner) return;
                    BuiltInFeatures.setProfileAvatarPosition(position);
                    ProfileDesignSync.editOwn(profileAccount, profileOwner,
                            design -> design.withStyle(ProfileStudioStyle.withPosition(design.style(), position + 1)));
                    studioStyle = ProfileStudioSettings.read(profileAccount, profileOwner);
                    layoutAvatar(position, true);
                });
        avatarPositionDrag.setOnDragFrame(profilePattern::postInvalidateOnAnimation);
        applyColors();
    }

    public void syncAvatarPosition() {
        PublicProfileDesign own = ownDesign();
        if (own != null) {
            studioStyle = own.style();
            avatarView.setDraftAppearance(own.shape(), own.frame(), AvatarPhotoCropValues.decode(own.crop()));
            layoutAvatar(ProfileStudioStyle.effectivePosition(studioStyle, BuiltInFeatures.profileAvatarPosition()), false);
        } else {
            avatarView.clearDraftAppearance();
            layoutAvatar(BuiltInFeatures.profileAvatarPosition(), false);
            avatarView.selectShape(BuiltInFeatures.profileAvatarShape());
        }
        syncAvatarPalette();
        applyColors();
    }

    private PublicProfileDesign ownDesign() {
        return profileAccount >= 0 && profileOwner > 0 && org.telegram.messenger.UserConfig.getInstance(profileAccount).getClientUserId() == profileOwner
                ? ProfileDesignSync.ownSnapshot(profileOwner) : null;
    }

    private boolean avatarPaletteEnabled() {
        PublicProfileDesign design = ownDesign();
        return design == null ? BuiltInFeatures.profileAvatarPalette() : design.palette();
    }

    private void syncAvatarPalette() {
        // Settings card actions always follow the photo; the Studio option still controls its cover.
        if (avatarView.isAttachedToWindow()) avatarPalette.update(avatarView.getImageReceiver(), true);
    }

    private boolean useAvatarPalette() {
        return avatarPaletteEnabled() && profileColor == null && avatarPaletteSeed != 0;
    }

    private float avatarTargetCenterX(int position) {
        final float half = cardSurface.getWidth() / 2f;
        final float edge = Math.min(half, Math.max(dp(16) + sideAvatarSize / 2f, avatarView.getWidth() / 2f));
        return position == BuiltInFeatures.AVATAR_CENTER ? half
                : position == BuiltInFeatures.AVATAR_LEFT ? edge : cardSurface.getWidth() - edge;
    }

    private void layoutAvatar(int position, boolean fromDrag) {
        if (avatarPosition == position) return;
        final boolean firstLayout = avatarPosition == -1;
        if (fromDrag && profileBlock.isAttachedToWindow() && profileBlock.isLaidOut() && MaterialMotion.enabled()) {
            TransitionManager.endTransitions(profileBlock);
            // Start the bounds morph where the horizontal snap ended, not at the previous slot.
            int x = Math.round(avatarTargetCenterX(position) - avatarView.getWidth() / 2f);
            avatarView.layout(x, avatarView.getTop(), x + avatarView.getWidth(), avatarView.getBottom());
            TransitionManager.beginDelayedTransition(profileBlock, new ChangeBounds()
                    .setDuration(MaterialMotion.ENTER).setInterpolator(MaterialMotion.ROUTE_EASING));
        }
        avatarPosition = position;
        final boolean centered = position == BuiltInFeatures.AVATAR_CENTER;
        final boolean left = position == BuiltInFeatures.AVATAR_LEFT;
        final int size = centered ? centerAvatarSize : sideAvatarSize;
        final int side = left ? Gravity.LEFT : Gravity.RIGHT;
        final int inset = dp(16);

        avatarView.setLayoutParams(physicalFrame(size, size,
                centered ? Gravity.TOP | Gravity.CENTER_HORIZONTAL : Gravity.CENTER_VERTICAL | side,
                left ? inset : 0, centered ? dp(18) : 0, !centered && !left ? inset : 0, 0));
        column.setLayoutParams(physicalFrame(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                (centered ? Gravity.TOP : Gravity.CENTER_VERTICAL) | Gravity.LEFT,
                centered ? inset : left ? size + dp(32) : dp(12),
                centered ? dp(18) + size + dp(12) : dp(12),
                centered ? inset : left ? dp(12) : size + dp(32),
                centered ? inset : dp(12)));
        nameView.setGravity(centered ? Gravity.CENTER : Gravity.START);
        nameView.requestLayout();
        subView.setGravity(centered ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
        actionsGap.setLayoutParams(ll(ViewGroup.LayoutParams.MATCH_PARENT, dp(centered ? 14 : 8), 0, 0, 0, 0, 0));
        editButton.setLayoutParams(ll(dp(largeCards ? 52 : 48), ViewGroup.LayoutParams.MATCH_PARENT,
                0, dp(ProfileActionGroup.GAP_DP), 0, 0, 0));
        ViewGroup cameraParent = centered ? buttons : cardSurface;
        final int cameraInset = size - dp(18);
        ViewGroup.LayoutParams cameraParams = centered
                ? ll(dp(largeCards ? 52 : 48), ViewGroup.LayoutParams.MATCH_PARENT, 0, 0, 0, dp(ProfileActionGroup.GAP_DP), 0)
                : physicalFrame(dp(44), dp(44), side | Gravity.BOTTOM,
                        left ? cameraInset : 0, 0, left ? 0 : cameraInset, dp(6));
        if (cameraButton.getParent() == cameraParent) {
            cameraButton.setLayoutParams(cameraParams);
        } else {
            if (cameraButton.getParent() instanceof ViewGroup parent) parent.removeView(cameraButton);
            cameraParent.addView(cameraButton, centered ? 0 : -1, cameraParams);
        }
        if (!firstLayout) applyProfileActionColors();
        profilePattern.invalidate();
    }

    /**
     * Match the profile's collapsing rounded card: its top stays below the toolbar,
     * its bottom follows the list. The contents travel through that moving clip.
     * Do not change the measured row height or fade the whole background.
     */
    public void setCollapseOffset(float offset) {
        final int height = cardSurface.getHeight();
        if (height <= 0) return;
        final int hidden = Math.max(0, Math.min(height, Math.round(offset)));
        final boolean clipMoved = collapseTop != hidden;
        if (clipMoved) {
            collapseTop = hidden;
            cardSurface.invalidateOutline();
        }
        final int actionsTop = column.getTop() + buttons.getTop();
        float identity = 1f - ProfileHeaderCollapse.identity(height - hidden, height, getCollapsedActionsHeight());
        if (identityCollapse != identity || clipMoved && identity > 0f) {
            boolean wasExpanded = identityCollapse == 0f;
            identityCollapse = identity;
            if (wasExpanded && identity > 0f) avatarView.setStateListAnimator(null);
            final float progress = 1f - identity;
            final float size = Math.max(1f, avatarView.getWidth());
            final float scale = (dp(24) + (size - dp(24)) * progress) / size;
            avatarView.setScaleX(scale);
            avatarView.setScaleY(scale);
            avatarView.setProfileCollapseProgress(identity);
            // The profile portrait interpolates in pinned-header coordinates,
            // not along the moving row. Translate its local coordinates back into the list.
            float dy = hidden + (-dp(24) + (avatarView.getTop() + dp(24)) * progress)
                    - avatarView.getTop() - avatarView.getHeight() * (1f - scale) * .5f;
            avatarView.setTranslationY(identity > 0f ? dy : 0f);
            float dx = (cardSurface.getWidth() * .5f - avatarView.getLeft() - size * .5f)
                    * identity * identity * identity;
            if (!isAvatarDragging()) avatarView.setTranslationX(dx);
            if (identity == 0f && !wasExpanded) press(avatarView);
            profilePattern.invalidate();
        }
        // As in the original profile, the action-only endpoint keeps the whole
        // padded button row opaque; only its own clipped content fades/scales.
        float visible = 1f - collapseStage(hidden, actionsTop, actionsTop + buttons.getHeight());
        buttons.setAlpha(visible);
        buttons.setPivotY(buttons.getHeight());
        buttons.setScaleY(MaterialMotion.enabled() ? .93f + .07f * visible : 1f);
        buttons.setVisibility(visible > 0f ? View.VISIBLE : View.INVISIBLE);
        if (cameraButton.getParent() == cardSurface) {
            float cameraVisible = 1f - collapseStage(hidden, cameraButton.getTop(), cameraButton.getBottom());
            cameraButton.setAlpha(cameraVisible);
            cameraButton.setVisibility(cameraVisible > 0f ? View.VISIBLE : View.INVISIBLE);
        } else {
            cameraButton.setAlpha(1f);
            cameraButton.setVisibility(View.VISIBLE);
        }
        // A shrinking portrait and its labels must not accept touches behind the clip.
        avatarView.setVisibility(identity < 1f ? View.VISIBLE : View.INVISIBLE);
        nameView.setVisibility(hidden < column.getTop() + nameView.getBottom() ? View.VISIBLE : View.INVISIBLE);
        subView.setVisibility(hidden < column.getTop() + subView.getBottom() ? View.VISIBLE : View.INVISIBLE);
        cardSurface.setVisibility(hidden < height ? View.VISIBLE : View.INVISIBLE);
    }

    public float getIdentityCollapse() {
        return identityCollapse;
    }

    public CharSequence getProfileName() { return nameView.getText(); }
    public CharSequence getProfileSubtitle() { return subView.getText(); }

    /** While the identity travels outside the clipped card, draw the same
     * views once in the fragment overlay. Layout/touch bounds stay in the card. */
    public void setIdentityOverlay(boolean active) {
        if (identityOverlay == active) return;
        identityOverlay = active;
        float alpha = active ? 0f : 1f;
        avatarView.setAlpha(alpha);
        avatarView.setClickable(!active);
        nameView.setAlpha(alpha);
        subView.setAlpha(alpha);
        int importance = active ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO;
        avatarView.setImportantForAccessibility(importance);
        nameView.setImportantForAccessibility(importance);
        subView.setImportantForAccessibility(importance);
    }

    public void drawCollapsingIdentity(Canvas canvas, View host, View toolbarButton,
                                       View toolbarName, View toolbarSubtitle, float hiddenX, float hiddenY, float hiddenSize) {
        final float t = identityCollapse;
        if (!identityOverlay || t <= 0f || t >= 1f || !cardSurface.isAttachedToWindow()
                || avatarView.getWidth() == 0 || toolbarButton.getHeight() == 0) return;
        host.getLocationInWindow(overlayLocation);
        cardSurface.getLocationInWindow(cardLocation);
        toolbarButton.getLocationInWindow(toolbarLocation);
        float cardX = cardLocation[0] - overlayLocation[0];
        float cardTop = cardLocation[1] - overlayLocation[1] + collapseTop;
        // The avatar goes to the same status-bar/cutout coordinate used by
        // ProfileActivity, not the top of the clipped scrolling card.
        float avatarSize = avatarView.getWidth();
        float avatarX = cardX + avatarView.getLeft() + avatarSize / 2f;
        float avatarY = cardTop + avatarView.getTop() + avatarView.getHeight() / 2f;
        float scale = AndroidUtilities.lerp(1f, hiddenSize / Math.max(1f, avatarSize), t);
        float x = AndroidUtilities.lerp(avatarX, hiddenX, t * t * t);
        float y = AndroidUtilities.lerp(avatarY, hiddenY, t);
        drawMovingView(canvas, avatarView, x, y, avatarSize / 2f, scale,
                Math.min(1f, (1f - t) / .4f));

        // The name and subtitle converge on the two lines of the pinned
        // header, at the same progress as the portrait. The real toolbar
        // titles take over only at the end, for correct accessibility.
        final float centerX = host.getWidth() / 2f;
        final float centerY = toolbarLocation[1] - overlayLocation[1] + toolbarButton.getHeight() / 2f;
        float nameTargetX = centerX, nameTargetY = centerY - dp(9);
        float subTargetX = centerX, subTargetY = centerY + dp(11);
        // When the real two-line title has been measured, converge on its
        // actual coordinates (asymmetric search/header styles included).
        // Ease the small correction in rather than jump when the title is rebound.
        float targetBlend = Math.max(0f, Math.min(1f, (t - .5f) / .3f));
        float targetProgress = targetBlend * targetBlend * (3f - 2f * targetBlend);
        if (toolbarName != null && toolbarName.getWidth() > 0) {
            toolbarName.getLocationInWindow(toolbarLocation);
            nameTargetX = AndroidUtilities.lerp(nameTargetX, toolbarLocation[0] - overlayLocation[0] + toolbarName.getWidth() / 2f, targetProgress);
            nameTargetY = AndroidUtilities.lerp(nameTargetY, toolbarLocation[1] - overlayLocation[1] + toolbarName.getHeight() / 2f, targetProgress);
        }
        if (toolbarSubtitle != null && toolbarSubtitle.getWidth() > 0) {
            toolbarSubtitle.getLocationInWindow(toolbarLocation);
            subTargetX = AndroidUtilities.lerp(subTargetX, toolbarLocation[0] - overlayLocation[0] + toolbarSubtitle.getWidth() / 2f, targetProgress);
            subTargetY = AndroidUtilities.lerp(subTargetY, toolbarLocation[1] - overlayLocation[1] + toolbarSubtitle.getHeight() / 2f, targetProgress);
        }
        final float nameWidth = Math.min(nameView.getWidth(), nameView.getExactWidth());
        final float subWidth = Math.min(subView.getWidth(), subView.getPaint().measureText(subView.getText().toString()));
        float nameLocal = identityTextCenter(nameView, nameWidth);
        float subLocal = identityTextCenter(subView, subWidth);
        float alpha = ProfileHeaderCollapse.movingTitleAlpha(t);
        float columnX = cardX + column.getLeft();
        float columnY = cardTop + column.getTop();
        float maxTitleWidth = Math.max(dp(40), host.getWidth() - dp(138));
        drawMovingView(canvas, nameView,
                AndroidUtilities.lerp(columnX + nameView.getLeft() + nameLocal, nameTargetX, t),
                AndroidUtilities.lerp(columnY + nameView.getTop() + nameView.getHeight() / 2f, nameTargetY, t),
                nameLocal, AndroidUtilities.lerp(1f, Math.min(.95f, maxTitleWidth / Math.max(1f, nameWidth)), t), alpha);
        drawMovingView(canvas, subView,
                AndroidUtilities.lerp(columnX + subView.getLeft() + subLocal, subTargetX, t),
                AndroidUtilities.lerp(columnY + subView.getTop() + subView.getHeight() / 2f, subTargetY, t),
                subLocal, AndroidUtilities.lerp(1f, Math.min(1f, maxTitleWidth / Math.max(1f, subWidth)), t), alpha);
    }

    private float identityTextCenter(View view, float textWidth) {
        if (avatarPosition == BuiltInFeatures.AVATAR_CENTER) return view.getWidth() / 2f;
        return LocaleController.isRTL ? view.getWidth() - textWidth / 2f : textWidth / 2f;
    }

    private static void drawMovingView(Canvas canvas, View view, float centerX, float centerY,
                                       float localCenterX, float scale, float alpha) {
        if (alpha <= 0f || view.getWidth() == 0 || view.getHeight() == 0) return;
        int save = canvas.save();
        canvas.translate(centerX - localCenterX * scale, centerY - view.getHeight() * scale / 2f);
        canvas.scale(scale, scale);
        if (alpha < 1f) {
            canvas.saveLayerAlpha(0, 0, view.getWidth(), view.getHeight(), Math.round(255f * alpha));
        }
        // View.draw renders the original masked avatar/text without the
        // parent's alpha/outline, which applies only to its normal child pass.
        view.draw(canvas);
        canvas.restoreToCount(save);
    }

    public int getCollapseHeight() {
        return cardSurface.getHeight();
    }

    public int getCollapsedActionsHeight() {
        // Profile's stable middle state includes a small gap above its actual buttons.
        final int actionsTop = column.getTop() + buttons.getTop();
        return Math.max(0, Math.min(getCollapseHeight(), getCollapseHeight() - actionsTop + dp(8)));
    }

    public boolean isAvatarDragging() {
        return avatarPositionDrag != null && avatarPositionDrag.isDragging();
    }

    static float collapseStage(float offset, float start, float end) {
        float t = Math.max(0f, Math.min(1f, (offset - start) / Math.max(1f, end - start)));
        return t * t * (3f - 2f * t);
    }

    private static void press(View v) {
        MaterialMotion.applyPress(v, .1f, 1.5f);
    }

    // ---------------------------------------------------------------- элементы списка
    /** Отступ над карточкой профиля в пикселях: экран считает его по низу подложки и отступу списка. */
    public void setTopSpacePx(int px) {
        topSpacePx = px;
    }

    private int getTopSpaceDp() {
        return topSpacePx > 0 ? Math.max(4, Math.round(topSpacePx / AndroidUtilities.density)) : titleHeightDp;
    }

    public int getTopSpaceHeight() {
        return dp(getTopSpaceDp());
    }

    public void addTo(ArrayList<UItem> items) {
        final int topDp = getTopSpaceDp();
        items.add(UItem.asCustomShadow(titleBlock, topDp));
        items.add(UItem.asCustomShadow(profileBlock, ViewGroup.LayoutParams.WRAP_CONTENT));

        // строка обновлений есть всегда: при новом релизе она заметнее и пишет версию
        final GitHubUpdater.Release release = GitHubUpdater.available();
        bannerHasRelease = release != null;
        if (release != null) {
            bannerTitle.setText(tr("Доступна версия ", "Version ") + release.displayVersion() + tr("", " available"));
            bannerSub.setText(tr("Нажмите, чтобы обновить", "Tap to update"));
            bannerSub.setVisibility(View.VISIBLE);
        } else {
            bannerTitle.setText(tr("Обновления", "Updates"));
            bannerSub.setVisibility(View.GONE);
        }
        applyBannerColors();
        items.add(UItem.asCustomShadow(bannerBlock, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Один вход в настройки клиента; плагины доступны рядом.
        final ArrayList<Tile> visible = new ArrayList<>();
        visible.add(tileMl);
        visible.add(tilePlugins);
        for (Tile tile : new Tile[]{tileMl, tilePlugins}) {
            if (tile.view.getParent() instanceof ViewGroup) {
                ((ViewGroup) tile.view.getParent()).removeView(tile.view);
            }
        }
        for (int i = 0; i < slots.length; i++) {
            slots[i].removeAllViews();
            if (i < visible.size()) {
                slots[i].addView(visible.get(i).view, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER, 0, 0, 0, 0));
            }
        }
        items.add(UItem.asCustomShadow(tilesBlock, ViewGroup.LayoutParams.WRAP_CONTENT));
        items.add(UItem.asCustomShadow(aboutBlock, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void buildRow(FrameLayout block, int firstSlot) {
        final LinearLayout row = new LinearLayout(context);
        row.setOrientation(stacked ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        block.addView(row, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP, dp(8), dp(4), dp(8), dp(4)));
        for (int i = 0; i < 2; i++) {
            final FrameLayout slot = new FrameLayout(context);
            slots[firstSlot + i] = slot;
            row.addView(slot, stacked
                    ? ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, dp(4), i == 0 ? 0 : dp(5), dp(4), 0)
                    : ll(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f, dp(4), 0, dp(4), 0));
        }
    }

    void setTexts(CharSequence name, CharSequence subtitle, String version) {
        nameView.setText(name);
        subView.setText(subtitle);
        aboutSub.setText(version);
    }

    public void setProfile(int account, TLRPC.User user, CharSequence subtitle, String version) {
        setTexts(UserObject.getUserName(user), subtitle, version);
        final long owner = user == null ? 0 : user.id;
        if (profileAccount != account || profileOwner != owner) {
            avatarPalette.clear();
            syncAvatarPalette();
        }
        profileAccount = account;
        profileOwner = owner;

        profileColor = ExpressiveProfile.userColor(account, user, null);
        studioStyle = user == null ? ProfileStudioStyle.DEFAULT : ProfileStudioSettings.read(account, user.id);
        final long pattern = UserObject.getProfileEmojiId(user);
        coverPersonalized = profileColor != null || pattern != 0 && pattern != -1;
        syncAvatarPosition();
        patternEmoji.setCurrentAccount(account);
        if (pattern != 0 && pattern != -1) patternEmoji.set(pattern, false);
        else patternEmoji.set((Drawable) null, false);
        profilePattern.invalidate();

        statusEmoji.setCurrentAccount(account);
        final TLRPC.EmojiStatus nameStatus = SharedLocalPremium.nameStatus(user);
        final long status = DialogObject.getEmojiStatusDocumentId(nameStatus);
        statusEmoji.setParticles(status != 0
                && nameStatus instanceof TLRPC.TL_emojiStatusCollectible, false);
        if (status != 0) {
            statusEmoji.set(status, false);
        } else if (SharedLocalPremium.showNameStar(user)) {
            statusEmoji.set(context.getDrawable(R.drawable.msg_premium_prolfilestar).mutate(), false);
        } else {
            statusEmoji.set((Drawable) null, false);
        }
        applyStatusEmojiColor();
        nameView.setRightDrawable(statusEmoji.isEmpty() ? null : statusEmoji);

        supporterSeal.setCurrentAccount(account);
        app.exteraless.badges.SupporterBadge seal = user == null || user.scam || user.fake || user.verified
                ? null : app.exteraless.badges.BadgesRepository.INSTANCE.firstCollectible(user.id);
        if (seal != null) {
            app.exteraless.badges.SupporterSealDrawable.set(nameView, supporterSeal,
                    seal.kind.displayId, false);
            nameView.setRightDrawable2(supporterSeal);
            long supporterUserId = user.id;
            nameView.setRightDrawable2OnClick(v -> actions.openSupporter(account, supporterUserId, seal.kind.displayId));
        } else {
            supporterSeal.set((Drawable) null, false);
            nameView.setRightDrawable2(null);
            nameView.setRightDrawable2OnClick(null);
        }
    }

    // Use the collapsed profile name's status tint, not the cover-pattern ink.
    // AnimatedEmojiDrawable applies this only to colorable/text-color emoji; artwork retains its colors.
    public int getIdentityStatusTint() {
        return profileColor == null ? colors.get(Theme.key_profile_verifiedBackground)
                : ColorUtils.blendARGB(profileColor.getStoryColor1(Theme.isCurrentThemeDark()), 0xffffffff, .25f);
    }

    private void applyStatusEmojiColor() {
        statusEmoji.setColor(getIdentityStatusTint());
        nameView.invalidate();
    }

    // ---------------------------------------------------------------- цвета
    public void applyColors() {
        final boolean dark = Theme.isCurrentThemeDark();
        final int bg = colors.get(Theme.key_windowBackgroundGray);
        final int surface = colors.get(Theme.key_windowBackgroundWhite);
        final int text = colors.get(Theme.key_windowBackgroundWhiteBlackText);
        final int textVar = colors.get(Theme.key_windowBackgroundWhiteGrayText);
        final int primary = colors.get(Theme.getActiveTheme().isMonetNight()
                ? Theme.key_featuredStickers_unread : Theme.key_featuredStickers_addButton);
        final int tertiary = rotate(primary, 55f);

        titleText.setTextColor(text);

        // карточка профиля
        final int studioAccent = ProfileStudioStyle.accentSeed(studioStyle);
        final int cardBg = profileColor == null
                ? new ExpressiveStyle(bg, studioAccent != 0 ? studioAccent : useAvatarPalette() ? avatarPaletteSeed : colors.get(Theme.key_featuredStickers_addButton)).hero
                : profileColor.getBgColor1(dark);
        final int onCard = on(cardBg);
        final GradientDrawable backdrop = round(cardBg, 32);
        if (profileColor != null) {
            backdrop.setColors(new int[]{profileColor.getBgColor2(dark), cardBg});
            backdrop.setGradientType(GradientDrawable.RADIAL_GRADIENT);
            backdrop.setGradientCenter(.5f, .34f);
            backdrop.setGradientRadius(dp(192));
        }
        cardSurface.setBackground(backdrop);
        liveCover.bind(studioStyle, cardBg, onCard, coverPersonalized, profileColor != null,
                useAvatarPalette() ? avatarPaletteSeed : 0);
        profilePatternColor = profileColor != null && profileColor.patternColor != 0
                ? profileColor.patternColor : PeerColorActivity.adaptProfileEmojiColor(cardBg);
        patternEmoji.setColor(profilePatternColor);
        applyStatusEmojiColor();
        nameView.setTextColor(onCard);
        subView.setTextColor(onCard);
        avatarView.setFrameThemeAccent(colors.get(Theme.key_featuredStickers_addButton));
        applyProfileActionColors();

        // строка обновлений
        applyBannerColors();

        // плитки
        final int[] bases = {primary, tertiary, rotate(primary, -55f), rotate(primary, 110f)};
        final Tile[] all = {tileMl, tilePlugins};
        for (int i = 0; i < all.length; i++) {
            final int badgeColor = blend(surface, bases[i], dark ? 0.50f : 0.28f);
            final int tileSurface = ExpressiveStyle.actionSurface(surface, bases[i], text);
            GradientDrawable shape = stacked ? ExpressiveStyle.shape(tileSurface, i == 0 ? 28 : 8, i == 0 ? 8 : 28)
                    : i == 0 ? round(tileSurface, 28, 28, 10, 10) : round(tileSurface, 10, 10, 28, 28);
            all[i].view.setBackground(ExpressiveStyle.ripple(shape, text));
            all[i].badge.setColors(badgeColor, on(badgeColor));
            all[i].title.setTextColor(text);
            all[i].sub.setTextColor(textVar);
        }

        // «О приложении»
        final int aboutBadgeColor = blend(surface, primary, dark ? 0.35f : 0.20f);
        aboutSurface.setBackground(ExpressiveStyle.button(blend(surface, rotate(primary, -55), dark ? .15f : .19f), 28, 0));
        aboutBadge.setColors(aboutBadgeColor, on(aboutBadgeColor));
        aboutTitle.setTextColor(text);
        aboutSub.setTextColor(textVar);
        chevronButton.setBackground(round(blend(surface, text, 0.08f), 24));
        tint(chevronIcon, text);
    }

    public void setCoverActive(boolean active) { liveCover.setActive(active); }

    /** Settings owns its existing peer gradient and emoji; live art is a separate layer beneath them. */
    private static final class LiveCoverView extends View {
        private final LiveProfileCover art = new LiveProfileCover();
        private final ExpressiveProfile renderer;
        private final LiveProfileCover.Motion motion = new LiveProfileCover.Motion(this);
        private int style, base, ink;
        private boolean peer, nativeColor, active;

        LiveCoverView(Context context) {
            super(context);
            renderer = new ExpressiveProfile(context, null, false, (key, anchor) -> {});
            setVisibility(GONE);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void bind(int style, int base, int ink, boolean peer, boolean nativeColor, int avatarSeed) {
            this.style = style;
            this.base = base;
            this.ink = ink;
            this.peer = peer;
            this.nativeColor = nativeColor;
            renderer.setAvatarPaletteSeed(avatarSeed);
            renderer.setStudioStyle(style);
            renderer.theme(null);
            // The original Settings card is flat even when the profile uses its
            // default Material ornament. Preserve that default; explicit cover
            // combinations and non-default covers use the shared renderer.
            boolean show = ProfileStudioStyle.coverMask(style) != (1 << ProfileStudioStyle.COVER_DEFAULT)
                    && (renderer.coverArtVisible(peer)
                    || ProfileStudioStyle.hasCover(style, ProfileStudioStyle.COVER_AURORA));
            setVisibility(show ? VISIBLE : GONE);
            if (!show) motion.stop();
            else invalidate();
        }

        void setActive(boolean active) {
            this.active = active;
            if (active) invalidate(); else motion.stop();
        }

        @Override protected void onDraw(Canvas canvas) {
            boolean decorations = renderer.coverArtVisible(peer);
            motion.setEnabled(active && decorations, ProfileStudioStyle.hasLiveCover(style));
            renderer.drawWash(canvas, getWidth(), 0, getHeight(), nativeColor, base, ink);
            if (decorations) {
                art.drawStyle(canvas, style, getWidth(), getHeight(), base, ink, peer,
                        motion.time(), motion.x(), motion.y());
                renderer.drawOrnament(canvas, getWidth(), getHeight(), nativeColor, motion.time());
            }
        }

        @Override public void onWindowFocusChanged(boolean focused) {
            super.onWindowFocusChanged(focused);
            if (focused) invalidate(); else motion.stop();
        }

        @Override protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility == VISIBLE) invalidate(); else motion.stop();
        }

        @Override protected void onVisibilityChanged(View changed, int visibility) {
            super.onVisibilityChanged(changed, visibility);
            if (motion != null) {
                if (visibility == VISIBLE) invalidate(); else motion.stop();
            }
        }

        @Override protected void onDetachedFromWindow() {
            motion.stop();
            super.onDetachedFromWindow();
        }
    }

    private void applyProfileActionColors() {
        final boolean centered = avatarPosition == BuiltInFeatures.AVATAR_CENTER;
        final int seed = avatarPaletteSeed != 0 ? avatarPaletteSeed
                : colors.get(Theme.getActiveTheme().isMonetNight()
                        ? Theme.key_featuredStickers_unread : Theme.key_featuredStickers_addButton);
        final ExpressiveStyle actionColors = new ExpressiveStyle(colors.get(Theme.key_windowBackgroundGray), seed);
        final int primary = avatarPaletteSeed != 0 ? actionColors.primary : seed;
        // Same dark surface and icon contrast as ExpressiveProfile's icon-only pills.
        final int buttonBg = actionColors.surface;
        final int onButton = actionColors.text;
        // A centered card retains its accent primary; side-aligned layouts still
        // use their compact neutral actions. Both have a single connected silhouette.
        final int accountsFill = centered ? primary | 0xff000000 : buttonBg;
        final int accountsInk = centered ? ExpressiveStyle.ink(accountsFill) : onButton;
        accountsMenuFill = accountsFill;
        accountsMenuInk = accountsInk;
        final float outer = largeCards ? 26f : 24f;
        applyProfileActionSurface(accountsButton, accountsFill, accountsInk, !centered, false, outer);
        accountsText.setTextColor(accountsInk);
        tint(accountsIcon, accountsInk);
        applyProfileActionSurface(editButton, buttonBg, onButton, false, true, outer);
        tint(editIcon, onButton);
        // A side camera lives on the portrait instead of in the connected row.
        applyProfileActionSurface(cameraButton, buttonBg, onButton, true, !centered, centered ? outer : 22f);
        tint(cameraIcon, onButton);
    }

    private static void applyProfileActionSurface(View view, int fill, int ink, boolean first, boolean last, float outer) {
        Drawable surface = ProfileActionGroup.surface(view, fill, ink, first, last, outer);
        if (view.getBackground() != surface) view.setBackground(surface);
    }

    /** Строка «Обновления»: обычная плашка, а при новом релизе яркая, с версией. */
    private void applyBannerColors() {
        final boolean dark = Theme.isCurrentThemeDark();
        final int bg = colors.get(Theme.key_windowBackgroundGray);
        final int surface = colors.get(Theme.key_windowBackgroundWhite);
        final int text = colors.get(Theme.key_windowBackgroundWhiteBlackText);
        final int textVar = colors.get(Theme.key_windowBackgroundWhiteGrayText);
        final int primary = colors.get(Theme.getActiveTheme().isMonetNight()
                ? Theme.key_featuredStickers_unread : Theme.key_featuredStickers_addButton);
        final int tertiary = rotate(primary, 55f);
        if (bannerHasRelease) {
            final int bannerBg = blend(bg, tertiary, dark ? 0.42f : 0.20f);
            final int badgeColor = dark ? blend(tertiary, 0xFFFFFFFF, 0.38f) : tertiary;
            bannerSurface.setBackground(ExpressiveStyle.button(bannerBg, 28, 0));
            bannerTitle.setTextColor(on(bannerBg));
            bannerSub.setTextColor(on(bannerBg));
            bannerAction.setTextColor(on(bannerBg));
            bannerBadge.setColors(badgeColor, on(badgeColor));
        } else {
            final int badgeColor = blend(surface, primary, dark ? 0.35f : 0.20f);
            bannerSurface.setBackground(ExpressiveStyle.button(blend(surface, tertiary, dark ? .16f : .20f), 28, 0));
            bannerTitle.setTextColor(text);
            bannerSub.setTextColor(textVar);
            bannerAction.setTextColor(dark ? blend(primary, 0xFFFFFFFF, 0.45f) : primary);
            bannerBadge.setColors(badgeColor, on(badgeColor));
        }
    }

    /** Квадратная плитка: значок-«печенька», название и подпись. */
    private final class Tile {
        final LinearLayout view;
        final Badge badge;
        final TextView title;
        final TextView sub;

        Tile(int iconRes, int outline, String name, String subtitle, Runnable click) {
            view = new LinearLayout(context);
            view.setOrientation(LinearLayout.VERTICAL);
            int pad = dp(largeCards ? 18 : 14);
            view.setPadding(pad, pad, pad, pad);
            view.setMinimumHeight(dp(largeCards ? 184 : 126));
            badge = new Badge(iconRes, outline);
            int size = dp(largeCards ? 54 : 36);
            view.addView(badge.view, ll(size, size, 0, 0, 0, 0, 0));
            view.addView(new View(context), ll(ViewGroup.LayoutParams.MATCH_PARENT, dp(largeCards ? 18 : 8), 0, 0, 0, 0, 0));
            title = text(largeCards ? 18 : 16, true, 2);
            title.setText(name);
            view.addView(title, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));
            sub = text(largeCards ? 14 : 13, false, 4);
            sub.setText(subtitle);
            view.addView(sub, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(2), 0, 0));
            view.setOnClickListener(v -> click.run());
            press(view);
        }
    }

    private static int blend(int a, int b, float t) {
        return ColorUtils.blendARGB(a, b, t);
    }

    private static int on(int color) {
        final int background = color | 0xFF000000;
        final double light = ColorUtils.calculateContrast(0xFFFFFFFF, background);
        final double dark = ColorUtils.calculateContrast(0xFF10151C, background);
        if (dark >= 4.5 && dark >= light) return 0xFF10151C;
        return light >= 4.5 ? 0xFFFFFFFF : 0xFF000000;
    }

    private static int rotate(int color, float degrees) {
        final float[] hsl = new float[3];
        ColorUtils.colorToHSL(color, hsl);
        hsl[0] = (hsl[0] + degrees) % 360f;
        if (hsl[0] < 0) {
            hsl[0] += 360f;
        }
        return ColorUtils.HSLToColor(hsl);
    }

    private static GradientDrawable round(int color, float radiusDp) {
        final GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    /** Скругление по углам: слева-сверху/снизу и справа-сверху/снизу заданы отдельно (в dp). */
    private static GradientDrawable round(int color, float leftDp, float leftDp2, float rightDp, float rightDp2) {
        final GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        final float tl = dp(leftDp), bl = dp(leftDp2), tr = dp(rightDp), br = dp(rightDp2);
        d.setCornerRadii(LocaleController.isRTL ? new float[]{tr,tr,tl,tl,bl,bl,br,br} : new float[]{tl,tl,tr,tr,br,br,bl,bl});
        return d;
    }

    private static void tint(ImageView view, int color) {
        view.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
    }

    // ---------------------------------------------------------------- построение вьюх
    private static int dp(float value) {
        return AndroidUtilities.dp(value);
    }

    private static FrameLayout.LayoutParams fl(int w, int h, int gravity, int l, int t, int r, int b) {
        final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, gravity);
        lp.setMargins(0, t, 0, b);
        lp.setMarginStart(l);
        lp.setMarginEnd(r);
        return lp;
    }

    private static FrameLayout.LayoutParams physicalFrame(int w, int h, int gravity, int l, int t, int r, int b) {
        final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, gravity);
        lp.setMargins(l, t, r, b);
        return lp;
    }

    private static LinearLayout.LayoutParams ll(int w, int h, float weight, int l, int t, int r, int b) {
        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h, weight);
        lp.setMargins(0, t, 0, b);
        lp.setMarginStart(l);
        lp.setMarginEnd(r);
        return lp;
    }

    private TextView text(float sp, boolean bold, int lines) {
        final TextView v = new TextView(context);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTypeface(bold ? AndroidUtilities.bold() : AndroidUtilities.regular());
        v.setMaxLines(lines);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        return v;
    }

    private ImageView icon(int res) {
        final ImageView v = new ImageView(context);
        v.setImageResource(res);
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        return v;
    }

    /** Значок в «печеньке» (волнистой фигуре) с иконкой по центру. */
    private final class Badge {
        final FrameLayout view;
        final SectionShapeDrawable shape;
        final ImageView icon;

        Badge(int iconRes, int outline) {
            view = new FrameLayout(context);
            view.setDuplicateParentStateEnabled(true);
            shape = new SectionShapeDrawable(outline);
            view.setBackground(shape);
            icon = ExpressiveSettings.this.icon(iconRes);
            if (iconRes == R.drawable.ml_tile_materialless_light) icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            if (iconRes == R.drawable.msg_download || iconRes == R.drawable.msg_info) {
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                icon.setPadding(dp(8), dp(8), dp(8), dp(8));
            }
            view.addView(icon, fl(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER, 0, 0, 0, 0));
        }

        void setColors(int background, int iconColor) {
            shape.setColor(background);
            tint(icon, iconColor);
        }
    }

    // ---------------------------------------------------------------- фигуры
    public static void cookie(Path path, float cx, float cy, float r, int lobes, float amp) {
        path.reset();
        final int steps = 240;
        for (int i = 0; i <= steps; i++) {
            final double t = 2 * Math.PI * i / steps;
            final float rr = (float) (r * (1 - amp + amp * Math.cos(lobes * t)));
            final float x = cx + (float) (rr * Math.cos(t));
            final float y = cy + (float) (rr * Math.sin(t));
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.close();
    }

    public static final int SECTION_ICON_SHAPE_COUNT = 30;

    public static void sectionIconShape(Path path, float cx, float cy, float radius, int shape) {
        path.rewind();
        // Retired silhouettes retain their saved IDs but resolve to cookies.
        if (shape == 24) shape = 15;
        if (shape == 26) shape = 6;
        if (MaterialSvgShapes.contains(shape)) {
            MaterialSvgShapes.append(path, cx, cy, radius, shape);
            return;
        }
        if (shape == 0) {
            path.addCircle(cx, cy, radius * .94f, Path.Direction.CW);
        } else if (shape == 1) {
            float r = radius * .92f;
            path.addRoundRect(cx - r, cy - r, cx + r, cy + r, .42f * r, .42f * r, Path.Direction.CW);
        } else if (shape == 8 || shape == 9) {
            float r = radius * .92f, wide = r * .78f, tight = r * .29f;
            if (shape == 9) {
                float swap = wide;
                wide = tight;
                tight = swap;
            }
            path.addRoundRect(cx - r, cy - r, cx + r, cy + r,
                    new float[]{wide, wide, tight, tight, wide, wide, tight, tight}, Path.Direction.CW);
        } else if (shape == 12) {
            path.addOval(cx - radius, cy - radius * .76f, cx + radius, cy + radius * .76f, Path.Direction.CW);
        } else if (shape == 14) {
            float r = radius * .92f, wide = r * .98f, tight = r * .22f;
            path.addRoundRect(cx - r, cy - r, cx + r, cy + r,
                    new float[]{wide, wide, tight, tight, tight, tight, wide, wide}, Path.Direction.CW);
        } else if (shape >= 5 && shape != 13) {
            int lobes = switch (shape) { case 5 -> 5; case 6 -> 8; case 10 -> 4; case 11 -> 6; case 15 -> 12; default -> 10; };
            cookie(path, cx, cy, radius, lobes, shape == 10 ? .14f : shape == 5 || shape == 11 ? .115f : .07f);
        } else {
            int sides = switch (shape) { case 2 -> 4; case 3 -> 6; case 13 -> 3; default -> 5; };
            double step = 2 * Math.PI / sides;
            float corner = shape == 13 ? .30f : .22f;
            for (int i = 0; i < sides; i++) {
                double angle = -Math.PI / 2 + step * i;
                float x = cx + radius * (float) Math.cos(angle);
                float y = cy + radius * (float) Math.sin(angle);
                float inX = cx + radius * (float) Math.cos(angle - step);
                float inY = cy + radius * (float) Math.sin(angle - step);
                float outX = cx + radius * (float) Math.cos(angle + step);
                float outY = cy + radius * (float) Math.sin(angle + step);
                if (i == 0) path.moveTo(x + (inX - x) * corner, y + (inY - y) * corner);
                else path.lineTo(x + (inX - x) * corner, y + (inY - y) * corner);
                path.quadTo(x, y, x + (outX - x) * corner, y + (outY - y) * corner);
            }
            path.close();
        }
    }

    static final class SectionShapeDrawable extends Drawable {
        private static final int[] PRESSED_ENABLED = {android.R.attr.state_pressed, android.R.attr.state_enabled};
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final int outline;
        private final Matrix rotationMatrix = new Matrix();
        private final Path rotatedPath = new Path();
        private final RectF rotatedBounds = new RectF();
        private float rotation, targetRotation;
        private ValueAnimator rotationAnimator;

        SectionShapeDrawable(int outline) {
            this.outline = outline;
        }

        void setColor(int color) {
            paint.setColor(color);
            invalidateSelf();
        }

        @Override
        protected void onBoundsChange(@NonNull Rect bounds) {
            sectionIconShape(path, bounds.exactCenterX(), bounds.exactCenterY(), Math.min(bounds.width(), bounds.height()) / 2f, outline);
        }

        // The reference turns the decorative fill while a row is held; its glyph stays upright.
        private float pressedAngle() {
            return switch (outline) {
                case 0 -> 0f;
                case 5 -> 36f;
                case 3, 11 -> 30f;
                case 6, 18, 26, 27 -> 22.5f;
                case 7 -> 18f;
                case 19 -> 20f;
                case 15, 24 -> 15f;
                default -> 40f;
            };
        }

        @Override public boolean isStateful() { return true; }

        private boolean canTurn() {
            return isVisible() && getCallback() instanceof View v && v.isAttachedToWindow()
                    && MaterialMotion.enabled();
        }

        @Override protected boolean onStateChange(int[] state) {
            boolean pressed = StateSet.stateSetMatches(PRESSED_ENABLED, state);
            if (!canTurn()) {
                resetRotation();
                return true;
            }
            float target = pressed ? MaterialMotion.preset().pressDepth(pressedAngle()) : 0f;
            if (target == targetRotation) return false;
            if (rotationAnimator != null) rotationAnimator.cancel();
            targetRotation = target;
            rotationAnimator = ValueAnimator.ofFloat(rotation, target);
            rotationAnimator.setDuration(MaterialMotion.duration(pressed ? 180 : 260));
            rotationAnimator.setInterpolator(MaterialMotion.easing(MaterialMotion.ROUTE_EASING));
            rotationAnimator.addUpdateListener(a -> {
                if (!canTurn()) {
                    resetRotation();
                    return;
                }
                rotation = (float) a.getAnimatedValue();
                invalidateSelf();
            });
            rotationAnimator.start();
            return true;
        }

        private void resetRotation() {
            if (rotationAnimator != null) {
                rotationAnimator.cancel();
                rotationAnimator = null;
            }
            if (rotation != 0f || targetRotation != 0f) {
                rotation = targetRotation = 0f;
                invalidateSelf();
            }
        }

        @Override public void jumpToCurrentState() {
            super.jumpToCurrentState();
            resetRotation();
        }

        @Override public boolean setVisible(boolean visible, boolean restart) {
            boolean changed = super.setVisible(visible, restart);
            if (!visible) resetRotation();
            return changed;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (rotation != 0f && !canTurn()) resetRotation();
            if (rotation == 0f) {
                canvas.drawPath(path, paint);
                return;
            }
            Rect b = getBounds();
            float cx = b.exactCenterX(), cy = b.exactCenterY();
            rotationMatrix.setRotate(rotation, cx, cy);
            path.transform(rotationMatrix, rotatedPath);
            rotatedPath.computeBounds(rotatedBounds, true);
            // Rounded polygons can exceed their square viewport when turned: fit only
            // if necessary, without shrinking circular cookies or clipping corners.
            float half = Math.min(b.width(), b.height()) / 2f;
            float extent = Math.max(Math.max(cx - rotatedBounds.left, rotatedBounds.right - cx),
                    Math.max(cy - rotatedBounds.top, rotatedBounds.bottom - cy));
            int save = canvas.save();
            if (extent > half) canvas.scale(half / extent, half / extent, cx, cy);
            canvas.drawPath(rotatedPath, paint);
            canvas.restoreToCount(save);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

}
