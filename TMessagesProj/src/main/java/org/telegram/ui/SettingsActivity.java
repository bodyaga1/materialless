package org.telegram.ui;

import app.exteraless.settings.MateriallessAboutActivity;

import tw.nekomimi.nekogram.utils.ShareUtil;
import app.exteraless.debug.EnergyProfiler;
import app.exteraless.debug.JankProfiler;
import app.exteraless.debug.PluginToggleTrace;
import app.exteraless.settings.MateriallessSettingsActivity;
import app.exteraless.settings.OpenExteraSettingsActivity;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.replaceSingleTag;
import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.ui.PremiumPreviewFragment.applyNewSpan;
import static org.telegram.ui.PremiumPreviewFragment.applyNewSpanTimed;
import static org.telegram.ui.Stars.StarGiftSheet.replaceUnderstood;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ConfigurationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.collection.LongSparseArray;
import androidx.core.graphics.Insets;
import androidx.core.math.MathUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.common.collect.Lists;

import org.telegram.PhoneFormat.PhoneFormat;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.AuthTokensHelper;
import org.telegram.messenger.BirthdayController;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.ChatThemeController;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.SharedPrefsHelper;
import org.telegram.utils.glass.BaseFragmentSimpleGlass;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Wallet.GramWallet;
import org.telegram.ui.Wallet.WalletActivity;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.SimpleActionBarMenu;
import org.telegram.ui.ActionBar.SimpleActionBarMenuItem;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.ActionBar.SimpleTextView;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Cells.SettingsSearchCell;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.FloatingDebug.FloatingDebugController;
import org.telegram.ui.Components.HintsController;
import org.telegram.ui.Components.IconBackgroundColors;
import org.telegram.ui.Components.ImageUpdater;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.LinkSpanDrawable;
import org.telegram.ui.Components.Paint.PersistColorPalette;
import org.telegram.ui.Gifts.GiftRecipientSheet;
import org.telegram.ui.Components.ProfileGooeyView;
import org.telegram.ui.Components.RadialProgressView;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.Components.ShareAlert;
import org.telegram.ui.Components.SizeNotifierFrameLayout;
import org.telegram.ui.Components.TextHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UndoView;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;
import org.telegram.ui.Components.blur3.GlassOutlineStyle;
import org.telegram.utils.glass.source.GlassSourceRenderNode;
import org.telegram.ui.Components.voip.VoIPHelper;
import org.telegram.ui.Stars.StarsController;
import org.telegram.ui.Stars.StarsIntroActivity;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;
import org.telegram.ui.Stories.recorder.DualCameraView;
import org.telegram.ui.TON.TONIntroActivity;
import org.telegram.ui.bots.BotBiometry;
import org.telegram.ui.bots.BotDownloads;
import org.telegram.ui.QrShare.QrShareActivity;
import org.telegram.ui.bots.BotLocation;
import org.telegram.ui.bots.BotWebViewSheet;
import org.telegram.ui.bots.SetupEmojiStatusSheet;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;
import java.util.HashSet;

import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.helpers.MainTabsHelper;
import tw.nekomimi.nekogram.helpers.MonetHelper;
import tw.nekomimi.nekogram.helpers.PasscodeHelper;
import tw.nekomimi.nekogram.helpers.remote.UpdateHelper;
import tw.nekomimi.nekogram.ui.BottomBuilder;
import tw.nekomimi.nekogram.utils.AndroidUtil;
import xyz.nextalone.nagram.NaConfig;

import kotlin.Unit;

public class SettingsActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate, ImageUpdater.ImageUpdaterDelegate, MainTabsActivity.TabFragmentDelegate, FactorAnimator.Target {

    private static final int ANIMATOR_ID_SEARCH_PAGE_VISIBLE = 0;

    private final BoolAnimator animatorSearchPageVisible = new BoolAnimator(ANIMATOR_ID_SEARCH_PAGE_VISIBLE,
            this, CubicBezierInterpolator.EASE_OUT_QUINT, 350);

    private SizeNotifierFrameLayout contentView;
    private UniversalRecyclerView listView;

    private SimpleActionBarMenuItem searchItem;
    private SimpleActionBarMenuItem otherItem;
    private String query;
    private ProfileActivity.SearchAdapter search;

    private long searchViewGeneration;
    private View searchBoundRoot;
    private UniversalRecyclerView searchBoundList;
    private UniversalAdapter searchBoundAdapter;
    private boolean settingsSearchOpen;
    private boolean settingsContentReady;
    private float settingsIdentityProgress;
    private boolean settingsIdentityTitleBound;
    private SimpleTextView settingsIdentityTitleView;
    private AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable settingsIdentityStatus, settingsIdentitySeal;
    private org.telegram.messenger.NotchInfoUtils.NotchInfo settingsIdentityNotch;

    private void disposeSettingsSearchView() {
        dismissAccountsMenu();
        clearSettingsIdentityTitle();
        settingsIdentityProgress = 0f;
        settingsIdentityNotch = null;
        searchViewGeneration++;
        settingsSearchOpen = false;
        settingsContentReady = false;
        if (search != null) search.dispose();
        searchBoundRoot = null;
        searchBoundList = null;
        searchBoundAdapter = null;
    }

    private boolean isCurrentSettingsSearch(ProfileActivity.SearchAdapter source, long generation) {
        return !isFinished && !isFinishing() && generation == searchViewGeneration && source != null
                && source == search && source.isCurrentOwner();
    }

    private boolean isSettingsSearchViewBound(ProfileActivity.SearchAdapter source, long generation) {
        return isCurrentSettingsSearch(source, generation) && searchBoundRoot != null
                && fragmentView == searchBoundRoot && searchBoundList != null && listView == searchBoundList
                && searchBoundAdapter != null && searchBoundList.adapter == searchBoundAdapter;
    }

    private void notifySettingsSearchChanged(ProfileActivity.SearchAdapter source, long generation) {
        // FAQ belongs to search, not to the normal settings page. In particular a
        // cached result must not queue an animated first-resume update in the pager.
        if (!settingsSearchOpen || !isSettingsSearchViewBound(source, generation)) return;
        if (isPaused()) {
            pendingItemsUpdate = true;
            return;
        }
        searchBoundAdapter.update(true);
    }

    private void loadSettingsFaqOnDemand(ProfileActivity.SearchAdapter source, long generation) {
        // A cache hit can notify synchronously. Run only on a completed, currently
        // open search screen, outside fragment creation and the search expand callback.
        AndroidUtilities.runOnUIThread(() -> {
            if (!settingsSearchOpen || !isSettingsSearchViewBound(source, generation)) return;
            try {
                source.loadFaqWebPage();
            } catch (RuntimeException error) {
                FileLog.e(error);
            }
        });
    }

    private ImageUpdater imageUpdater;
    private AnimatorSet avatarAnimation;
    private RadialProgressView avatarProgressView;
    private TLRPC.FileLocation avatar;
    private TLRPC.FileLocation avatarBig;
    private ImageLocation uploadingImageLocation;

    private FrameLayout topView;
    private FrameLayout avatarContainer;
    private FrameLayout avatarTouchView;
    private ProfileGooeyView avatarGooey;
    private AvatarDrawable avatarDrawable;
    private BackupImageView avatarView;
    private FrameLayout cameraButton;
    private FrameLayout cameraBackground;
    private ImageView cameraImageView;
    private SimpleTextView titleView;
    private app.exteraless.badges.MultiBadgeDrawable classicNameSeals;
    private TextView subtitleView;
    private TextView versionView;
    /** Главный экран в стиле Material 3 Expressive; null, пока переключатель в настройках materialless выключен. */
    private app.exteraless.settingslist.ExpressiveSettings expressive;
    private boolean settingsCardTouchActive, settingsCardUserScroll;
    private app.exteraless.settingslist.AccountsMorphMenu settingsAccountsMenu;
    public boolean hasMainTabs;

    private View navigationBar;
    private View actionBarFadeView;
    /** Подложка под верхней панелью в Expressive-режиме (вместо градиента-затухания). */
    private app.exteraless.appearance.HeaderPlate headerPlate;
    private int plateInsetTop;

    private int versionViewPressCount = 0;

    public SettingsActivity() {
        this(null);
    }

    public SettingsActivity(Bundle args) {
        super(args);
    }

    public static SettingsActivity forSearch() {
        Bundle args = new Bundle();
        args.putBoolean("searchOnly", true);
        return new SettingsActivity(args);
    }

    private boolean searchOnly;

    private boolean pendingItemsUpdate;
    private boolean pendingItemsUpdateAnimated;
    private NotificationCenter.ObserversGroup observersGroup;

    private final app.exteraless.badges.BadgesRepository.Listener supporterBadgesChanged = () -> {
        if (!isFinished && !isPaused() && fragmentView != null) {
            setInfo();
            scheduleItemsUpdate(false);
        }
    };

    @Override
    public boolean onFragmentCreate() {
        if (observersGroup != null) {
            observersGroup.removeAllObservers();
            observersGroup = null;
        }

        observersGroup = getNotificationCenter()
            .createObserversGroup(this)
            .add(NotificationCenter.updateInterfaces)
            .add(NotificationCenter.starBalanceUpdated)
            .add(NotificationCenter.newSuggestionsAvailable);

        if (arguments != null) {
            hasMainTabs = arguments.getBoolean("hasMainTabs", false);
            searchOnly = arguments.getBoolean("searchOnly", false);
        }

        additionNavigationBarHeight = hasMainTabs ? dp(app.exteraless.appearance.MainTabsUiHelper.getTabsViewHeightDp()) : 0;
        boolean created = super.onFragmentCreate();
        if (created) app.exteraless.badges.BadgesRepository.INSTANCE.addListener(supporterBadgesChanged);
        return created;
    }

    @Override
    public void onResume() {
        super.onResume();
        Bulletin.Delegate delegate = new Bulletin.Delegate() {
            @Override
            public int getTopOffset(int tag) {
                return AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight();
            }

            @Override
            public int getBottomOffset(int tag) {
                return navigationBarHeight + additionNavigationBarHeight;
            }
        };
        Bulletin.addDelegate(this, delegate);
        // вкладка настроек живёт вне стека фрагментов, поэтому переключатель Expressive подхватываем здесь
        if (syncExpressive()) {
        } else if (pendingItemsUpdate) {
            boolean animated = pendingItemsUpdateAnimated;
            pendingItemsUpdate = false;
            pendingItemsUpdateAnimated = false;
            setInfo();
            if (listView != null) {
                listView.adapter.update(animated);
            }
        } else if (listView != null && listView.adapter != null) {
            setInfo();
            listView.adapter.update(false);
        }
        if (expressive != null) {
            expressive.setCoverActive(true);
            updateExpressiveCardCollapse();
        }
    }

    @Override
    public void onPause() {
        dismissAccountsMenu();
        super.onPause();
        if (expressive != null) expressive.setCoverActive(false);
        Bulletin.removeDelegate(this);
    }

    private boolean ignoreClearViews;
    @Override
    public void clearViews() {
        if (ignoreClearViews) return;
        disposeSettingsSearchView();
        super.clearViews();
    }

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    public View createView(Context context) {
        disposeSettingsSearchView();
        final long viewGeneration = searchViewGeneration;
        setHasOwnBackground(true);
        additionNavigationBarHeight = hasMainTabs ? dp(app.exteraless.appearance.MainTabsUiHelper.getTabsViewHeightDp()) : 0;

        contentView = new SizeNotifierFrameLayout(context) {
            @Override
            protected void dispatchDraw(Canvas canvas) {
                // the place of the avatar in the list also changes without scroll: item animations, adapter updates
                updateAvatarHide();
                watchListPadding();
                // Re-read the actual card geometry even after adapter and inset
                // changes, not just when RecyclerView reports a scroll event.
                updateExpressiveCardCollapse();
                super.dispatchDraw(canvas);
                drawSettingsIdentity(canvas);
                glassEngine.invalidate();
                if (!hasMainTabs) {
                    AndroidUtilities.drawNavigationBarProtection(canvas, this, getThemedColor(Theme.key_windowBackgroundWhite), navigationBarHeight);
                }
            }

            @Override
            public void updateColors() {
                try {
                    super.updateColors();
                    SettingsActivity.this.updateColors();
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
        };

        simpleActionBar.setBackButtonImage(R.drawable.ic_ab_back);
        leftButtonIsBack = true; // the view may be rebuilt (theme, language): checkUi_menuItems swaps it to QR again
        simpleActionBar.setTitle(getString(R.string.Settings));
        simpleActionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    if (hasMainTabs) {
                        // no back on the main tab: the left button opens the QR code (with the search open, the action bar closes it instead)
                        openOwnQrCode();
                    } else {
                        finishFragment();
                    }
                } else if (id == 3) {
                    openOwnQrCode();
                } else if (id == 2) {
                    presentSettingFragment(new LogoutActivity());
                }
            }
        });
        simpleActionBar.setBackground(null);

        final SimpleActionBarMenu menu = simpleActionBar.createMenu();
        searchItem = menu.addItem(0, R.drawable.outline_header_search, resourceProvider);
        searchItem.setIsSearchField(true).setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {

            @Override
            public void onSearchCollapse() {
                if (!isSettingsSearchViewBound(search, viewGeneration)) return;
                settingsSearchOpen = false;
                if (searchOnly) {
                    finishFragment();
                    return;
                }
                animatorSearchPageVisible.setValue(false, true);
                updateSettingsBottomPadding();
                updateExpressiveCardCollapse();
                updateActionBarVisible();
                if (isSettingsSearchViewBound(search, viewGeneration)) searchBoundAdapter.update(false);
            }

            @Override
            public void onSearchExpand() {
                if (!isSettingsSearchViewBound(search, viewGeneration)) return;
                settingsSearchOpen = true;
                animatorSearchPageVisible.setValue(true, true);
                updateSettingsBottomPadding();
                search.search(query = "");
                loadSettingsFaqOnDemand(search, viewGeneration);
                updateExpressiveCardCollapse();
                updateActionBarVisible();
                if (isSettingsSearchViewBound(search, viewGeneration)) searchBoundAdapter.update(false);
            }

            @Override
            public void onTextChanged(EditText editText) {
                if (!isSettingsSearchViewBound(search, viewGeneration)) return;
                search.search(query = editText.getText().toString());
            }
        });
        searchItem.setSearchFieldHint(getString(R.string.Search));

        otherItem = menu.addItem(1, R.drawable.ic_ab_other);
        otherItem.setContentDescription(getString(R.string.AccDescrMoreOptions));
        if (!hasMainTabs) {
            otherItem.addSubItem(3, R.drawable.msg_qrcode, getString(R.string.QrCode));
        }
        otherItem.addSubItem(2, R.drawable.msg_leave, getString(R.string.LogOut));

        search = new ProfileActivity.SearchAdapter(this, context) {
            @Override
            public void notifyDataSetChanged() {
                notifySettingsSearchChanged(this, viewGeneration);
            }
        };

        final ProfileActivity.SearchAdapter viewSearch = search;
        listView = new UniversalRecyclerView(this, this::fillItems, (item, view, position, x, y) -> {
            if (isSettingsSearchViewBound(viewSearch, viewGeneration)) onClick(item, view, position, x, y);
        }, (item, view, position, x, y) -> isSettingsSearchViewBound(viewSearch, viewGeneration)
                && onLongClick(item, view, position, x, y)) {
            @Override
            protected void dispatchDraw(Canvas canvas) {
                // A hardware-accelerated scroll may reuse the outer frame's display list.
                updateExpressiveCardCollapse();
                super.dispatchDraw(canvas);
            }

            private VelocityTracker collapseTracker;
            private int collapsePointer = -1;

            @Override
            public boolean dispatchTouchEvent(MotionEvent event) {
                final int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    if (collapseTracker != null) collapseTracker.recycle();
                    collapseTracker = expressive != null ? VelocityTracker.obtain() : null;
                    collapsePointer = event.getPointerId(0);
                    settingsCardTouchActive = collapseTracker != null;
                    settingsCardUserScroll = false;
                }
                float velocity = 0f;
                final boolean finished = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
                if (collapseTracker != null) {
                    collapseTracker.addMovement(event);
                    if (action == MotionEvent.ACTION_POINTER_UP
                            && event.getPointerId(event.getActionIndex()) == collapsePointer) {
                        int index = event.getActionIndex() == 0 ? 1 : 0;
                        collapsePointer = event.getPointerId(index);
                    }
                    if (finished && action == MotionEvent.ACTION_UP) {
                        collapseTracker.computeCurrentVelocity(1000);
                        velocity = collapseTracker.getYVelocity(collapsePointer);
                    }
                }
                // RecyclerView may report IDLE synchronously during ACTION_UP:
                // settle only once we have its actual release velocity.
                boolean result = super.dispatchTouchEvent(event);
                if (finished) {
                    if (collapseTracker != null) {
                        collapseTracker.recycle();
                        collapseTracker = null;
                    }
                    collapsePointer = -1;
                    settingsCardTouchActive = false;
                    if (settingsCardUserScroll) settleExpressiveCard(velocity);
                }
                return result;
            }

            @Override
            protected void onDetachedFromWindow() {
                if (collapseTracker != null) {
                    collapseTracker.recycle();
                    collapseTracker = null;
                }
                settingsCardTouchActive = settingsCardUserScroll = false;
                super.onDetachedFromWindow();
            }

            @Override
            protected int getSettingsRowSurface(View child, int surface) {
                return child instanceof SettingCell cell ? cell.tintSurface(surface) : surface;
            }
        };
        listView.setCaptureSectionsDecoratorAllowed(true);
        listView.adapter.setApplyBackground(false);
        listView.setSettingsSections();
        listView.setSectionsDrawBackground(true);
        listView.addItemDecoration(app.exteraless.settingslist.SettingsListTweaks.dividers());
        BaseFragmentSimpleGlass.setListViewParams(listView, 0, 0, dp(12), additionNavigationBarHeight + miniPlayerPadding);
        listView.setClipToPadding(false);
        listView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                updateActionBarVisible();
                updateAvatarHide();
                updateExpressiveCardCollapse();
                if (listView.scrollingByUser) {
                    AndroidUtilities.hideKeyboard(fragmentView);
                }
            }

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING && settingsCardTouchActive) {
                    settingsCardUserScroll = true;
                }
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    if (expressive == null) snapAvatarHide();
                    else if (!settingsCardTouchActive && settingsCardUserScroll) settleExpressiveCard(0f);
                }
            }
        });
        contentView.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));

        actionBarFadeView = new View(context);
        if (!app.exteraless.features.BuiltInFeatures.headerRedesignsEnabled()
                || app.exteraless.features.BuiltInFeatures.headerPlateBlur()) {
            actionBarFadeView.setBackground(getBaseSimpleGlass().createActionBarFadeDrawable(actionBarFadeView));
        }
        contentView.addView(actionBarFadeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 0, Gravity.TOP));
        // матовое стекло экрана (как подложка под шапкой чата): сильнее размывает карточку профиля под собой
        headerPlate = new app.exteraless.appearance.HeaderPlate(context,
                app.exteraless.appearance.PlateStyle.factory(getBaseSimpleGlass().frostedFactory, getBaseSimpleGlass().factory));
        headerPlate.setEdgeOnly(true);
        contentView.addView(headerPlate, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 0, Gravity.TOP));
        contentView.addView(simpleActionBar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.FILL_HORIZONTAL | Gravity.TOP));

        imageUpdater = new ImageUpdater(true, ImageUpdater.FOR_TYPE_USER, true);
        imageUpdater.setOpenWithFrontfaceCamera(true);
        imageUpdater.parentFragment = this;
        imageUpdater.setDelegate(this);

        topView = new FrameLayout(context);

        // the avatar is drawn above the list, where it can hide into the camera cutout as in the profile;
        // this view in the list takes its touches, its place and its press scale
        avatarTouchView = new FrameLayout(context) {
            @Override
            public void setScaleX(float scaleX) {
                super.setScaleX(scaleX);
                updateAvatarHide();
            }
        };
        topView.addView(avatarTouchView, LayoutHelper.createFrame(120, 120, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 23 - 12, 0, 0));
        avatarTouchView.setOnClickListener(v -> openAvatarMenu());
        ScaleStateListAnimator.apply(avatarTouchView);
        topView.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> updateAvatarHide());

        avatarGooey = new ProfileGooeyView(context) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                return false;
            }
        };
        avatarContainer = new FrameLayout(context);
        avatarContainer.setPivotX(0);
        avatarContainer.setPivotY(0);
        avatarGooey.addView(avatarContainer, LayoutHelper.createFrame(90, 90, Gravity.TOP | Gravity.LEFT));
        contentView.addView(avatarGooey, contentView.indexOfChild(listView) + 1, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        avatarDrawable = new AvatarDrawable();
        avatarView = new BackupImageView(context);
        avatarView.setRoundRadius(dp(90));
        avatarContainer.addView(avatarView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        avatarProgressView = new RadialProgressView(context) {
            private Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            {
                paint.setColor(0x55000000);
            }

            @Override
            protected void onDraw(Canvas canvas) {
                if (avatarView != null && avatarView.getImageReceiver().hasNotThumb()) {
                    paint.setAlpha((int) (0x55 * avatarView.getImageReceiver().getCurrentAlpha()));
                    canvas.drawCircle(getMeasuredWidth() / 2.0f, getMeasuredHeight() / 2.0f, getMeasuredWidth() / 2.0f, paint);
                }
                super.onDraw(canvas);
            }
        };
        avatarProgressView.setSize(AndroidUtilities.dp(26));
        avatarProgressView.setProgressColor(0xffffffff);
        avatarProgressView.setNoProgress(false);
        avatarContainer.addView(avatarProgressView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        showAvatarProgress(false, false);

        cameraButton = new FrameLayout(context);
        ThemeBind.fillBackground(cameraButton, Theme.createCircleDrawable(dp(32), getThemedColor(Theme.key_windowBackgroundGray)), ThemeBind.of(Theme.key_windowBackgroundGray), getResourceProvider());
        cameraBackground = new FrameLayout(context);
        final int cameraBackgroundColorKey = Theme.getActiveTheme().isMonetNight() ? Theme.key_featuredStickers_unread : Theme.key_featuredStickers_addButton;
        ThemeBind.fillBackground(cameraBackground, Theme.createCircleDrawable(dp(30), getThemedColor(cameraBackgroundColorKey)), ThemeBind.of(cameraBackgroundColorKey), getResourceProvider());
        cameraImageView = new ImageView(context);
        cameraImageView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        cameraImageView.setImageResource(R.drawable.filled_premium_camera);
        cameraBackground.addView(cameraImageView, LayoutHelper.createFrame(22, 22, Gravity.CENTER));
        cameraButton.addView(cameraBackground, LayoutHelper.createFrame(30, 30, Gravity.CENTER));
        // over the avatar, so it scales and hides with it; its touches go to the place of the avatar in the list
        // over the avatar layer, not in it: the goo is made of the avatar only. It follows the avatar
        // (at its bottom right, past its edge), its touches go to the place of the avatar in the list
        cameraButton.setPivotX(0);
        cameraButton.setPivotY(0);
        contentView.addView(cameraButton, contentView.indexOfChild(avatarGooey) + 1, LayoutHelper.createFrame(34, 34, Gravity.LEFT | Gravity.TOP));

        if (classicNameSeals != null) classicNameSeals.detach();
        titleView = new SimpleTextView(context) {
            @Override
            protected void onAttachedToWindow() {
                super.onAttachedToWindow();
                if (this == titleView && classicNameSeals != null) classicNameSeals.attach();
            }

            @Override
            protected void onDetachedFromWindow() {
                if (this == titleView && classicNameSeals != null) classicNameSeals.detach();
                super.onDetachedFromWindow();
            }
        };
        classicNameSeals = new app.exteraless.badges.MultiBadgeDrawable(titleView, dp(24), AnimatedEmojiDrawable.CACHE_TYPE_KEYBOARD, true);
        titleView.setTextSize(22);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setGravity(Gravity.CENTER);
        titleView.setMaxLines(1);
        titleView.setDrawablePadding(dp(5));
        topView.addView(titleView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 16, 138.333f - 12, 16, 0));

        subtitleView = new TextView(context);
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        subtitleView.setTypeface(AndroidUtilities.regular());
        subtitleView.setGravity(Gravity.CENTER);
        subtitleView.setSingleLine();
        subtitleView.setEllipsize(TextUtils.TruncateAt.END);
        topView.addView(subtitleView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 168 - 12, 0, 0));

        versionView = new TextView(context);
        versionView.setTypeface(AndroidUtilities.regular());
        versionView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        ThemeBind.textColor(versionView, Theme.key_windowBackgroundWhiteGrayText4, getResourceProvider());
        versionView.setPadding(dp(21), dp(10), dp(21), dp(10));
        versionView.setGravity(Gravity.CENTER);
        ThemeBind.selectorBackground(versionView, Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL), null, ThemeBind.of(Theme.key_listSelector), getResourceProvider());
        versionView.setOnClickListener(v -> presentFragment(new MateriallessAboutActivity()));
        versionView.setOnLongClickListener(v -> {
            versionViewPressCount++;
            if (versionViewPressCount < 2 && !BuildVars.DEBUG_PRIVATE_VERSION) {
                try {
                    Toast.makeText(getParentActivity(), getString(R.string.DebugMenuLongPress), Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    FileLog.e(e);
                }
                return true;
            }
            presentFragment(new DebugSettingsActivity());
            return true;
        });


        navigationBar = new View(context);
//        fragmentView.addView(navigationBar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 0, Gravity.BOTTOM | Gravity.FILL_HORIZONTAL));

        // отступ под подложкой считается при заполнении списка: высоту статус-бара нужно знать уже тогда
        plateInsetTop = mSystemInsets.top;
        setupExpressive(context);

        updateActionBarVisible(true, false);
        // UniversalAdapter calls fillItems from its constructor, before listView
        // is assigned. Only now are the list, header and profile card ready.
        settingsContentReady = true;
        listView.adapter.update(false);
        setInfo();
        updateColors();
        checkUi_menuItems();

        simpleActionBar.setBackground(null);
        updateActionBarFadeHeight(mSystemInsets.top);
        updateActionBarVisible(true, false);

        ViewCompat.setOnApplyWindowInsetsListener(contentView, this::onApplyWindowInsets);
        fragmentView = contentView;
        searchBoundRoot = contentView;
        searchBoundList = listView;
        searchBoundAdapter = listView.adapter;
        // Normal settings navigation never starts an optional FAQ request.
        // The search expand listener starts it after the view is bound.
        if (searchOnly) {
            simpleActionBar.openSearchField(false, false);
        }
        return fragmentView;
    }

    @Override
    public void onTransitionAnimationEnd(boolean isOpen, boolean backward) {
        super.onTransitionAnimationEnd(isOpen, backward);
        if (searchOnly && isOpen && !backward && simpleActionBar != null && searchItem.isSearchFieldVisible2()) {
            AndroidUtilities.showKeyboard(simpleActionBar.getSearchField());
        }
    }

    @Override
    protected void onViewCreated(View view) {
        super.onViewCreated(view);
        // The base class reapplies its default padding after createView; reserve our header after it.
        updateSettingsInsets(mSystemInsets.top, mSystemInsets.bottom);
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        if (listView != null) {
            updateSettingsInsets(top, bottom);
        }
    }

    /** Приводит экран в соответствие с переключателем Expressive; true, если пришлось пересобрать. */
    private boolean syncExpressive() {
        if (listView == null || listView.adapter == null) return false;
        boolean sectionsChanged = listView.hasMaterialSettings() != RecyclerListView.materialSettingsEnabled();
        if (!sectionsChanged && (app.exteraless.features.BuiltInFeatures.expressiveSettings() == (expressive != null)
                && (expressive == null || expressive.largeCards == app.exteraless.features.BuiltInFeatures.largeCards()))) {
            if (expressive != null) expressive.syncAvatarPosition();
            return false;
        }
        if (sectionsChanged) listView.setSettingsSections();
        setupExpressive(listView.getContext());
        setInfo();
        updateColors();
        listView.adapter.update(false);
        return true;
    }

    @Override
    public void onParentTabAppear() {
        syncExpressive();
        if (expressive != null) expressive.setCoverActive(!isPaused());
    }

    @Override
    public void onParentBecomeFullyVisible() {
        // плитки и строка обновлений зависят от настроек клиентов и найденного релиза: обновляем при возврате
        if (!syncExpressive() && expressive != null) {
            scheduleItemsUpdate(true);
        }
        if (expressive != null) expressive.setCoverActive(!isPaused());
        updateExpressiveCardCollapse();
    }

    /** Создаёт или убирает Expressive-шапку по переключателю в настройках materialless. */
    private void setupExpressive(Context context) {
        dismissAccountsMenu();
        if (expressive != null) {
            expressive.setIdentityOverlay(false);
            expressive.setCoverActive(false);
        }
        clearSettingsIdentityTitle();
        settingsIdentityProgress = 0f;
        settingsIdentityNotch = org.telegram.messenger.NotchInfoUtils.getInfo(context);
        if (settingsIdentityNotch != null && settingsIdentityNotch.gravity != Gravity.CENTER) settingsIdentityNotch = null;
        expressive = null;
        if (app.exteraless.features.BuiltInFeatures.expressiveSettings()) {
            expressive = new app.exteraless.settingslist.ExpressiveSettings(context, new app.exteraless.settingslist.ExpressiveSettings.Actions() {
                @Override
                public void openAvatarMenu() {
                    SettingsActivity.this.openAvatarMenu();
                }

                @Override
                public app.exteraless.settingslist.AccountsMorphMenu showAccounts(View anchor, int fill, int ink,
                                                                                   CharSequence label, boolean centered) {
                    return showAccountsMenu(anchor, fill, ink, label, centered);
                }

                @Override
                public void editProfile() {
                    presentSettingFragment(new UserInfoActivity());
                }

                @Override
                public void openMaterialless() {
                    presentFragment(new MateriallessSettingsActivity());
                }

                @Override
                public void openPlugins() {
                    presentFragment(new app.exteraless.plugins.ui.PluginsActivity());
                }

                @Override
                public void openUpdate() {
                    presentFragment(new app.exteraless.settings.MateriallessUpdateActivity());
                }

                @Override
                public void openAbout() {
                    presentFragment(new MateriallessAboutActivity());
                }

                @Override
                public void openSupporter(int account, long userId, long displayId) {
                    if (currentAccount == account && getUserConfig().getClientUserId() == userId
                            && app.exteraless.badges.BadgesRepository.INSTANCE.collectibleOf(userId, displayId) != null) {
                        app.exteraless.badges.SupporterSheet.showOwned(SettingsActivity.this, displayId);
                    }
                }

                @Override
                public boolean aboutLongPress() {
                    return versionView.performLongClick();
                }
            }, key -> getThemedColor(key));
            expressive.setCoverActive(!isPaused());
            // аватар живёт в карточке профиля, а не над списком
            avatarGooey.setVisibility(View.GONE);
            cameraButton.setVisibility(View.GONE);
            app.exteraless.updater.GitHubUpdater.refreshAvailable(() -> scheduleItemsUpdate(true));
        } else {
            // обычный режим: возвращаем аватар над списком
            avatarGooey.setVisibility(View.VISIBLE);
            cameraButton.setVisibility(View.VISIBLE);
            updateAvatarHide();
        }
        if (headerPlate != null) {
            headerPlate.setVisibility(expressive != null && app.exteraless.features.BuiltInFeatures.headerRedesignsEnabled() ? View.VISIBLE : View.GONE);
            headerPlate.updateColors();
        }
        // как в шапке чата: у каждой кнопки своя сплошная подложка, отступы по краям одинаковые
        simpleActionBar.setSolidButtons(expressive != null);
        simpleActionBar.setSettingsTitlePlate(RecyclerListView.materialSettingsEnabled());
        simpleActionBar.setFitTitlePlateToButtons(expressive != null);
        searchItem.setShown(true, false);
        otherItem.setShown(expressive == null, false);
        updateSettingsBottomPadding();
        if (searchItem != null && listView != null) {
            updateActionBarVisible(true, false);
        }
    }

    @Override
    public void onFragmentDestroy() {
        disposeSettingsSearchView();
        app.exteraless.badges.BadgesRepository.INSTANCE.removeListener(supporterBadgesChanged);
        super.onFragmentDestroy();
        if (observersGroup != null) {
            observersGroup.removeAllObservers();
            observersGroup = null;
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.starBalanceUpdated) {
            setInfo();
            scheduleItemsUpdate(true);
        } else if (id == NotificationCenter.updateInterfaces) {
            final int mask = (Integer) args[0];
            if (isPaused()) {
                scheduleItemsUpdate(false);
            } else if ((mask & (MessagesController.UPDATE_MASK_NAME | MessagesController.UPDATE_MASK_AVATAR | MessagesController.UPDATE_MASK_PHONE | MessagesController.UPDATE_MASK_USER_PHONE | MessagesController.UPDATE_MASK_EMOJI_STATUS)) != 0) {
                setInfo();
                scheduleItemsUpdate(false);
            }
        } else if (id == NotificationCenter.newSuggestionsAvailable) {
            scheduleItemsUpdate(true);
        }
    }

    private void scheduleItemsUpdate(boolean animated) {
        if (!settingsContentReady || isFinished || fragmentView == null || listView == null || listView.adapter == null) {
            return;
        }
        if (isPaused()) {
            pendingItemsUpdate = true;
            pendingItemsUpdateAnimated |= animated;
            return;
        }
        listView.adapter.update(animated);
    }

    public void setInfo() {
        setInfo(getUserConfig().getCurrentUser());
    }

    public void setInfo(TLRPC.User user) {
        if (avatarView == null) return;
        if (avatarUploadingRequest != -1) return;

        avatarDrawable.setInfo(currentAccount, user);
        avatarView.getImageReceiver().setCurrentAccount(currentAccount);
        avatarView.setImage(null, null, ImageLocation.getForUserOrChat(currentAccount, user, ImageLocation.TYPE_BIG), "90_90", ImageLocation.getForUserOrChat(currentAccount, user, ImageLocation.TYPE_SMALL), "50_50", avatarDrawable, user);
        titleView.setText(UserObject.getUserName(user));
        bindClassicNameSeals(user);
        final StringBuilder sb = new StringBuilder();
        if (!NekoConfig.hidePhone.Bool() && user != null) {
            sb.append(PhoneFormat.getInstance().format("+" + user.phone));
        }
        final String username = UserObject.getPublicUsername(user);
        if (username != null) {
            sb.append(NekoConfig.hidePhone.Bool() ? "@" : " • @").append(username);
        }
        subtitleView.setText(sb);

        versionView.setText(getVersionName());

        if (expressive != null) {
            expressive.avatarDrawable.setInfo(currentAccount, user);
            expressive.avatarView.getImageReceiver().setCurrentAccount(currentAccount);
            expressive.avatarView.setImage(null, null, ImageLocation.getForUserOrChat(currentAccount, user, ImageLocation.TYPE_BIG), "90_90", ImageLocation.getForUserOrChat(currentAccount, user, ImageLocation.TYPE_SMALL), "50_50", expressive.avatarDrawable, user);
            expressive.setProfile(currentAccount, user, sb, getVersionName());
            if (settingsIdentityTitleBound) bindSettingsIdentityTitle(user);
        }
    }


    private void bindClassicNameSeals(TLRPC.User user) {
        if (classicNameSeals == null || titleView == null) return;
        final int account = currentAccount;
        final long owner = user == null ? 0 : user.id;
        java.util.List<app.exteraless.badges.SupporterBadge> selected =
                owner <= 0 || getUserConfig().getClientUserId() != owner || user.scam || user.fake || user.verified || expressive != null
                        ? java.util.Collections.emptyList()
                        : app.exteraless.badges.BadgesRepository.INSTANCE.profileCollectionOf(owner);
        long[] ids = new long[selected.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = selected.get(i).kind.displayId;
        classicNameSeals.setCurrentAccount(account);
        classicNameSeals.set(ids, false);
        titleView.setRightDrawable2(ids.length == 0 ? null : classicNameSeals);
        titleView.setRightDrawable2OnClick(ids.length == 0 ? null : v -> {
            int index = classicNameSeals.indexAtX(titleView.getLastRightDrawable2TapX());
            if (!isFinished && currentAccount == account && getUserConfig().getClientUserId() == owner
                    && index >= 0 && index < ids.length) {
                app.exteraless.badges.SupporterSheet.showOwned(this, ids[index]);
            }
        });
    }

    private int lastNavigationBarColor;

    public void updateColors() {
        titleView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        subtitleView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        searchItem.updateColor();

        final int navigationBarColor = getThemedColor(Theme.key_windowBackgroundWhite);
        if (navigationBar.getBackground() == null || navigationBarColor != lastNavigationBarColor) {
            lastNavigationBarColor = navigationBarColor;
            navigationBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { Theme.multAlpha(navigationBarColor, 0.0f), navigationBarColor }));
        }

        if (expressive != null) {
            expressive.applyColors();
            if (settingsIdentityStatus != null) settingsIdentityStatus.setColor(expressive.getIdentityStatusTint());
        }
        if (headerPlate != null) {
            headerPlate.updateColors();
        }

        listView.invalidate();
    }

    private boolean actionBarVisible;
    private ValueAnimator actionBarVisibleAnimator;
    private float top() {
        if (listView.getChildCount() > 0) {
            final View firstChild = listView.getChildAt(0);
            if (listView.getChildAdapterPosition(firstChild) > 0)
                return 0;
            return Math.max(0, firstChild.getY() + firstChild.getHeight());
        }
        return 0;
    }
    private void updateActionBarVisible() {
        updateActionBarVisible(false, true);
    }
    private void updateActionBarVisible(boolean force, boolean animated) {
        final boolean visible;
        if (searchItem.isSearchFieldVisible2()) {
            visible = true;
        } else if (listView.getChildCount() > 0) {
            final View firstChild = listView.getChildAt(0);
            visible = (
                listView.getChildAdapterPosition(firstChild) > 0 ||
                firstChild.getY() + firstChild.getHeight() < simpleActionBar.getHeight()
            );
        } else {
            visible = false;
        }
        if (actionBarVisible == visible && !force) return;

        actionBarVisible = visible;
        if (actionBarVisibleAnimator != null) {
            actionBarVisibleAnimator.cancel();
            actionBarVisibleAnimator = null;
        }
        if (!animated) {
            setActionBarVisibilityFactor(visible ? 1f : 0f);
        } else {
            actionBarVisibleAnimator = ValueAnimator.ofFloat(simpleActionBar.getTitlesAlpha(), visible ? 1.0f : 0.0f);
            actionBarVisibleAnimator.addUpdateListener(a -> {
                final float t = (float) a.getAnimatedValue();
                setActionBarVisibilityFactor(t);
            });
            actionBarVisibleAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            actionBarVisibleAnimator.setDuration(420);
            actionBarVisibleAnimator.start();
        }
    }

    private ArrayList<Integer> accountNumbers = new ArrayList<>();

    // exteraGram 12.9.0, SettingsActivity.java:984-987 — число активных сессий
    // показывается значением справа от строки «Devices».
    private String getDevicesCount() {
        final int count = getMessagesController().lastKnownSessionsCount;
        return count > 0 ? String.format(LocaleController.getInstance().getCurrentLocale(), "%d", count) : "";
    }

    private void setActionBarVisibilityFactor(float factor) {
        final boolean plate = expressive != null && app.exteraless.features.BuiltInFeatures.headerRedesignsEnabled();
        final float titleFactor = expressive != null
                ? app.exteraless.settingslist.ProfileHeaderCollapse.settingsTitleAlpha(settingsIdentityProgress) : factor;
        simpleActionBar.setTitlesAlpha(titleFactor);
        if (actionBarFadeView != null) {
            actionBarFadeView.setAlpha(plate ? 0f : expressive != null ? 1f : titleFactor);
        }
    }

    /**
     * Moves the avatar after its place in the list and hides it into the camera cutout while the list
     * scrolls it up, as the profile does with its collapsing header.
     */
    private void updateAvatarHide() {
        if (expressive != null || avatarGooey == null || avatarContainer == null) {
            return;
        }
        float y = avatarTouchView.getHeight() / 2f;
        float alpha = 1f;
        View view = avatarTouchView;
        while (view != null && view != fragmentView && view.getParent() instanceof View) {
            y += view.getY();
            alpha *= view.getAlpha();
            view = (View) view.getParent();
        }
        if (view != fragmentView || !avatarTouchView.isAttachedToWindow() || avatarTouchView.getHeight() == 0) {
            if (avatarHideShown != 0) {
                avatarHideShown = 0;
                avatarGooey.setHideProgress(1f);
                cameraButton.setAlpha(0f);
            }
            return;
        }
        // the center of the avatar: with the list at its top, and in the cutout
        final float shownY = y - getListItemTop(topView) + listView.getPaddingTop();
        final float hiddenY = avatarGooey.getHiddenAvatarCenterY(-dp(16));
        // the avatar goes with the list, it must not run into the name below it
        final float shown = MathUtils.clamp((y - hiddenY) / Math.max(1, shownY - hiddenY), 0f, 1f);
        final float centerY = Math.max(y, hiddenY);
        avatarListY = y;
        avatarShownY = shownY;
        avatarHiddenY = hiddenY;

        final float size = dp(90);
        final float scale = AndroidUtilities.lerp(dp(avatarGooey.getHiddenAvatarSizeDp()), size, shown) / size * avatarTouchView.getScaleX();
        final float translationX = avatarGooey.getWidth() / 2f - size * scale / 2f;
        if (centerY == avatarHideCenterY && scale == avatarHideScale && shown == avatarHideShown && alpha == avatarGooey.getAlpha() && translationX == avatarContainer.getTranslationX()) {
            return; // called on each draw: no invalidation without changes
        }
        avatarHideCenterY = centerY;
        avatarHideScale = scale;
        avatarHideShown = shown;
        avatarGooey.setAlpha(alpha);
        avatarContainer.setScaleX(scale);
        avatarContainer.setScaleY(scale);
        avatarContainer.setTranslationX(translationX);
        avatarContainer.setTranslationY(centerY - size * scale / 2f);
        cameraButton.setAlpha(alpha * MathUtils.clamp(AndroidUtilities.ilerp(shown, 0.75f, 1f), 0f, 1f));
        cameraButton.setScaleX(scale);
        cameraButton.setScaleY(scale);
        cameraButton.setTranslationX(translationX + dp(60) * scale);
        cameraButton.setTranslationY(centerY - size * scale / 2f + dp(60) * scale);
        avatarGooey.setHideProgress(1f - shown);
    }

    /** Follow the actual list position, including insets and adapter/layout changes, not accumulated dy. */
    private void updateExpressiveCardCollapse() {
        if (expressive == null || listView == null || searchItem == null) return;
        View card = expressive.profileBlock;
        // Direct scroll transform; explicit preference remains authoritative
        // in Lite Mode. Search and original Telegram header mode stay native.
        if (!app.exteraless.features.BuiltInFeatures.settingsCardCollapse()
                || searchItem.isSearchFieldVisible2()) {
            expressive.setCollapseOffset(0f);
            updateSettingsIdentityHeader(0f);
            return;
        }
        if (!card.isAttachedToWindow() || listView.findContainingItemView(card) == null) {
            expressive.setCollapseOffset(0f);
            // The card is item 1, just after the header spacer. A recycled
            // card below the visible scroll range must not reset the title.
            boolean pastCard = listView.getChildCount() > 0
                    && listView.getChildAdapterPosition(listView.getChildAt(0)) > 1;
            updateSettingsIdentityHeader(pastCard ? 1f : 0f);
            return;
        }
        // Both positions are in list coordinates. Insets, overscan and tab translations cancel out.
        expressive.setCollapseOffset(listView.getPaddingTop() + expressive.getTopSpaceHeight() - getListItemTop(card));
        updateSettingsIdentityHeader(expressive.getIdentityCollapse());
    }

    private void updateSettingsIdentityHeader(float progress) {
        if (!app.exteraless.features.BuiltInFeatures.headerRedesignsEnabled()) progress = 0f;
        if (expressive == null) progress = 0f;
        if (expressive != null) expressive.setIdentityOverlay(progress > 0f && progress < 1f);
        boolean bound = progress >= .5f;
        if (settingsIdentityTitleBound != bound) {
            if (bound) bindSettingsIdentityTitle(getUserConfig().getCurrentUser());
            else clearSettingsIdentityTitle();
        }
        if (settingsIdentityProgress != progress) {
            settingsIdentityProgress = progress;
            setActionBarVisibilityFactor(actionBarVisible ? 1f : 0f);
            if (contentView != null) contentView.invalidate();
        }
    }

    private void drawSettingsIdentity(Canvas canvas) {
        if (expressive == null || settingsIdentityProgress <= 0f || settingsIdentityProgress >= 1f
                || searchItem == null || searchItem.isSearchFieldVisible2()) return;
        // Match ProfileGooeyView's actual hidden portrait size/center.
        float hiddenX = contentView.getWidth() / 2f, hiddenY = -dp(16), hiddenSize = dp(24);
        if (settingsIdentityNotch != null && settingsIdentityNotch.isLikelyCircle
                && contentView.getWidth() <= contentView.getHeight()) {
            hiddenX = settingsIdentityNotch.bounds.centerX();
            hiddenY = settingsIdentityNotch.bounds.centerY();
            hiddenSize = settingsIdentityNotch.bounds.width() * .5f;
        }
        expressive.drawCollapsingIdentity(canvas, contentView, simpleActionBar.getBackButton(),
                settingsIdentityTitleBound ? simpleActionBar.getTitleTextView() : null,
                settingsIdentityTitleBound ? simpleActionBar.getSubtitleTextView() : null, hiddenX, hiddenY, hiddenSize);
    }

    private void bindSettingsIdentityTitle(TLRPC.User user) {
        if (expressive == null || simpleActionBar == null || user == null) {
            clearSettingsIdentityTitle();
            return;
        }
        settingsIdentityTitleBound = true;
        simpleActionBar.setTitle(expressive.getProfileName());
        simpleActionBar.setSubtitle(expressive.getProfileSubtitle());
        SimpleTextView title = simpleActionBar.getTitleTextView();
        if (title == null) return;
        if (settingsIdentityTitleView != title || settingsIdentityStatus == null || settingsIdentitySeal == null) {
            clearSettingsIdentityDrawables();
            settingsIdentityTitleView = title;
            settingsIdentityStatus = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(title, dp(22), AnimatedEmojiDrawable.CACHE_TYPE_KEYBOARD);
            settingsIdentitySeal = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(title, dp(22), AnimatedEmojiDrawable.CACHE_TYPE_KEYBOARD);
            settingsIdentityStatus.attach();
            settingsIdentitySeal.attach();
        }
        settingsIdentityStatus.setCurrentAccount(currentAccount);
        TLRPC.EmojiStatus status = app.exteraless.premium.SharedLocalPremium.nameStatus(user);
        long documentId = DialogObject.getEmojiStatusDocumentId(status);
        settingsIdentityStatus.setParticles(documentId != 0 && status instanceof TLRPC.TL_emojiStatusCollectible, false);
        if (documentId != 0) settingsIdentityStatus.set(documentId, false);
        else if (app.exteraless.premium.SharedLocalPremium.showNameStar(user)) {
            settingsIdentityStatus.set(contentView.getContext().getDrawable(R.drawable.msg_premium_prolfilestar).mutate(), false);
        } else settingsIdentityStatus.set((Drawable) null, false);
        settingsIdentityStatus.setColor(expressive.getIdentityStatusTint());
        title.setRightDrawable(settingsIdentityStatus.isEmpty() ? null : settingsIdentityStatus);
        settingsIdentitySeal.setCurrentAccount(currentAccount);
        app.exteraless.badges.SupporterBadge seal = user.scam || user.fake || user.verified ? null
                : app.exteraless.badges.BadgesRepository.INSTANCE.firstCollectible(user.id);
        if (seal != null) {
            app.exteraless.badges.SupporterSealDrawable.set(title, settingsIdentitySeal, seal.kind.displayId, false);
            title.setRightDrawable2(settingsIdentitySeal);
        } else {
            settingsIdentitySeal.set((Drawable) null, false);
            title.setRightDrawable2(null);
        }
    }

    private void clearSettingsIdentityDrawables() {
        if (settingsIdentityTitleView != null) {
            settingsIdentityTitleView.setRightDrawable(null);
            settingsIdentityTitleView.setRightDrawable2(null);
        }
        if (settingsIdentityStatus != null) settingsIdentityStatus.detach();
        if (settingsIdentitySeal != null) settingsIdentitySeal.detach();
        settingsIdentityTitleView = null;
        settingsIdentityStatus = settingsIdentitySeal = null;
    }

    private void clearSettingsIdentityTitle() {
        clearSettingsIdentityDrawables();
        if (settingsIdentityTitleBound && simpleActionBar != null) {
            simpleActionBar.setTitle(getString(R.string.Settings));
            simpleActionBar.setSubtitle(null);
        }
        settingsIdentityTitleBound = false;
    }

    /** Same three stable positions as ProfileActivity, only for a user scroll.
     * Adapter updates, search and menu opening never reposition the account card. */
    private void settleExpressiveCard(float velocityY) {
        settingsCardUserScroll = false;
        if (expressive == null || listView == null || searchItem == null
                || !app.exteraless.features.BuiltInFeatures.settingsCardCollapse()
                || searchItem.isSearchFieldVisible2() || expressive.isAvatarDragging()
                || otherItem != null && otherItem.isSubMenuShowing()
                || visibleDialog != null && visibleDialog.isShowing()
                || settingsAccountsMenu != null && settingsAccountsMenu.isShown()) return;
        final boolean fling = listView.getScrollState() == RecyclerView.SCROLL_STATE_SETTLING;
        if (!expressive.profileBlock.isAttachedToWindow()
                || listView.findContainingItemView(expressive.profileBlock) == null) {
            settingsCardUserScroll = fling;
            return;
        }
        final float full = expressive.getCollapseHeight();
        if (full <= 0f) return;
        final float offset = Math.max(0f, Math.min(full,
                listView.getPaddingTop() + expressive.getTopSpaceHeight() - getListItemTop(expressive.profileBlock)));
        final float visible = full - offset;
        if (visible <= 0f || offset <= 0f) {
            settingsCardUserScroll = fling;
            return;
        }
        final float target = app.exteraless.settingslist.ProfileHeaderCollapse.target(
                visible, full, expressive.getCollapsedActionsHeight(), velocityY);
        final int delta = Math.round(visible - target);
        if (Math.abs(delta) > 1) {
            listView.smoothScrollBy(0, delta, CubicBezierInterpolator.EASE_OUT_QUINT);
        } else {
            settingsCardUserScroll = fling;
        }
    }

    private float avatarHideCenterY, avatarHideScale, avatarHideShown = -1;
    /** The center of the avatar in the list, at the top of the list and in the cutout, from the last update. */
    private float avatarListY, avatarShownY, avatarHiddenY;

    /** The list does not stop with the avatar half hidden: it scrolls on to the shown or the hidden avatar. */
    private void snapAvatarHide() {
        if (avatarGooey == null || searchItem != null && searchItem.isSearchFieldVisible2() || avatarHideShown <= 0 || avatarHideShown >= 1 || !listView.canScrollVertically(1)) {
            return;
        }
        if (avatarHideShown >= 0.5f) {
            listView.smoothScrollBy(0, (int) -(avatarShownY - avatarListY), CubicBezierInterpolator.EASE_OUT_QUINT);
        } else {
            listView.smoothScrollBy(0, (int) Math.ceil(avatarListY - avatarHiddenY), CubicBezierInterpolator.EASE_OUT_QUINT);
        }
    }

    /** Top of the list item holding {@code view}, in the list. */
    private float getListItemTop(View view) {
        float top = 0;
        while (view != null && view != listView && view.getParent() instanceof View) {
            top += view.getY();
            view = (View) view.getParent();
        }
        return top;
    }


    private int lastListPad = Integer.MIN_VALUE;
    private int lastListWidth = -1;

    /**
     * Верхний отступ списка меняет не только наш код (его ставит и само стекло панели), а RecyclerView
     * после этого оставляет первый элемент на старом месте. Следим за отступом на каждом кадре:
     * как только он изменился, пересчитываем место под подложкой и возвращаем начало списка на место.
     */
    private void watchListPadding() {
        if (expressive == null || listView == null) {
            return;
        }
        final ViewGroup.LayoutParams params = listView.getLayoutParams();
        final int margin = params instanceof ViewGroup.MarginLayoutParams ? ((ViewGroup.MarginLayoutParams) params).topMargin : 0;
        final int pad = listView.getPaddingTop() + margin;
        final int width = listView.getWidth();
        if (pad == lastListPad && width == lastListWidth) {
            return;
        }
        lastListPad = pad;
        lastListWidth = width;
        final boolean atTop = !listView.canScrollVertically(-1);
        listView.post(() -> {
            scheduleItemsUpdate(false);
            if (atTop) {
                snapListToTop();
            }
        });
    }

    /**
     * После смены отступов списка (статус-бар, подложка) первый элемент остаётся там, где стоял до этого:
     * RecyclerView не сдвигает уже выложенные элементы. Возвращаем начало списка на новый верхний отступ.
     */
    private void snapListToTop() {
        if (listView == null || listView.getChildCount() == 0) {
            return;
        }
        final androidx.recyclerview.widget.RecyclerView.LayoutManager manager = listView.getLayoutManager();
        if (!(manager instanceof androidx.recyclerview.widget.LinearLayoutManager)) {
            return;
        }
        if (listView.getChildAdapterPosition(listView.getChildAt(0)) != 0) {
            return;
        }
        ((androidx.recyclerview.widget.LinearLayoutManager) manager).scrollToPositionWithOffset(0, 0);
    }

    /**
     * Низ подложки: от нижнего края кругов кнопок до низа подложки тот же отступ, что от кругов до краёв экрана
     * (getEdgeMargin()), как в шапке чата. Круг 46dp стоит по центру панели.
     */
    private int plateBottomPx() {
        final int buttonsBottom = plateInsetTop + (ActionBar.getCurrentActionBarHeight() + dp(46)) / 2;
        return buttonsBottom + app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin();
    }

    private void updateActionBarFadeHeight(int insetTop) {
        plateInsetTop = insetTop;
        if (headerPlate != null) {
            final int plateHeight = plateBottomPx();
            final ViewGroup.LayoutParams plateParams = headerPlate.getLayoutParams();
            if (plateParams != null && plateParams.height != plateHeight) {
                plateParams.height = plateHeight;
                headerPlate.setLayoutParams(plateParams);
            }
            headerPlate.setPlateBottom(plateHeight);
        }
        if (actionBarFadeView == null) return;
        int height = insetTop + ActionBar.getCurrentActionBarHeight();
        ViewGroup.LayoutParams params = actionBarFadeView.getLayoutParams();
        if (params.height != height) {
            params.height = height;
            actionBarFadeView.setLayoutParams(params);
        }
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        if (!settingsContentReady) return;
        if (searchItem.isSearchFieldVisible2()) {
            items.add(UItem.asSpace(ActionBar.getCurrentActionBarHeight()));
            search.fillItems(items);
            return;
        }

        if (expressive != null) {
            // карточка профиля начинается сразу под подложкой: отступ считаем от реального отступа списка
            // список выступает за верх экрана (отрицательный верхний margin, см. setListViewParams), поэтому
            // карточка стоит на paddingTop + topMargin ниже верха экрана: без этого она заезжает под подложку
            final ViewGroup.LayoutParams listParams = listView.getLayoutParams();
            final int listTopMargin = listParams instanceof ViewGroup.MarginLayoutParams ? ((ViewGroup.MarginLayoutParams) listParams).topMargin : 0;
            expressive.setTopSpacePx(plateBottomPx() + dp(6) - listTopMargin - listView.getPaddingTop());
            expressive.addTo(items);
        } else {
            items.add(UItem.asCustomShadow(topView, 200 - 12));
        }

        // «Лог изменений»: обычный пункт, его можно переставлять в «Списке настроек»
        if (app.exteraless.settingslist.MslConfig.changelogButton()) {
            items.add(SettingCell.Factory.of(app.exteraless.settingslist.SettingsListTweaks.ID_CHANGELOG, 0xFF993C38, 0xFF993C38, R.drawable.msg_log,
                    app.exteraless.appearance.FloatingDockConfig.tr("Лог изменений", "Changelog")));
            items.add(UItem.asShadow(null));
        }

        accountNumbers.clear();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (PasscodeHelper.isAccountHidden(a)) continue;
            if (UserConfig.getInstance(a).isClientActivated() && currentAccount != a) {
                accountNumbers.add(a);
            }
        }
        Collections.sort(accountNumbers, (o1, o2) -> {
            long l1 = UserConfig.getInstance(o1).loginTime;
            long l2 = UserConfig.getInstance(o2).loginTime;
            if (l1 > l2) {
                return 1;
            } else if (l1 < l2) {
                return -1;
            }
            return 0;
        });

        final Set<String> suggestions = getMessagesController().pendingSuggestions;
        if (suggestions.contains("PREMIUM_GRACE")) {
            items.add(SuggestionCell.Factory.of(
                getString(R.string.GraceSuggestionTitle),
                getString(R.string.GraceSuggestionMessage),
                null, null,
                getString(R.string.GraceSuggestionButton), v -> {
                    Browser.openUrl(getContext(), getMessagesController().config.premiumManageSubscriptionUrl.get());
                    getMessagesController().removeSuggestion(0, "PREMIUM_GRACE");
                }
            ));
            items.add(UItem.asShadow(null));
        } else if (suggestions.contains("VALIDATE_PHONE_NUMBER") && getUserConfig().getCurrentUser() != null) {
            items.add(SuggestionCell.Factory.of(
                formatString(R.string.CheckPhoneNumber, PhoneFormat.getInstance().format("+" + getUserConfig().getCurrentUser().phone)),
                replaceSingleTag(getString(R.string.CheckPhoneNumberInfo), () -> {
                    Browser.openUrl(getContext(), getString(R.string.CheckPhoneNumberLearnMoreUrl));
                }),
                getString(R.string.CheckPhoneNumberNo), v -> {
                    presentFragment(new ActionIntroActivity(ActionIntroActivity.ACTION_TYPE_CHANGE_PHONE_NUMBER));
                },
                replaceUnderstood(getString(R.string.CheckPhoneNumberYes2)), v -> {
                    getMessagesController().removeSuggestion(0, "VALIDATE_PHONE_NUMBER");
                }
            ));
            items.add(UItem.asShadow(null));
        } else if (suggestions.contains("VALIDATE_PASSWORD")) {
            items.add(SuggestionCell.Factory.of(
                getString(R.string.YourPasswordHeader),
                getString(R.string.YourPasswordRemember),
                getString(R.string.YourPasswordRememberNo), v -> {
                    presentFragment(new TwoStepVerificationSetupActivity(TwoStepVerificationSetupActivity.TYPE_VERIFY, null));
                },
                getString(R.string.YourPasswordRememberYes), v -> {
                    getMessagesController().removeSuggestion(0, "VALIDATE_PASSWORD");
                }
            ));
            items.add(UItem.asShadow(null));
        }

        // в Expressive-режиме аккаунты переключает кнопка «Аккаунты» в карточке профиля
        if (accountNumbers.size() > 0 && !NaConfig.INSTANCE.getHideAccountsSection().Bool() && expressive == null) {
            items.add(UItem.asHeader(getString(R.string.SettingsAccounts)));
            for (int i = 0; i < accountNumbers.size(); ++i) {
                items.add(AccountCell.Factory.of(i, accountNumbers.get(i)));
            }
            items.add(UItem.asShadow(null));
        }

        // Настройки NagramX по умолчанию спрятаны: у форка свои экраны, а второй
        // набор тех же настроек рядом только путает. Строку включают на экране
        // «Other» (GeneralConfig.showNagramSettings).
        if (app.exteraless.general.GeneralConfig.showNagramSettings()) {
            items.add(SettingCell.Factory.of(100, 0xFF3CCFFF, 0xFF007AFF, R.drawable.filled_profile_settings, getString(R.string.NekoSettings)));
        }
        // Как в exteraGram 12.9.0 (SettingsActivity.java:899): знак приложения вместо
        // шестерёнки, акцент фирменного цвета на обе точки градиента.
        // в Expressive-режиме вместо этой строки плитка «materialless» наверху
        if (expressive == null) {
            items.add(SettingCell.Factory.of(-1, 0xFF993C38, 0xFF993C38, R.drawable.ml_tile_materialless, getString(R.string.OpenExteraPreferences), getString(R.string.OpenExteraInfo)));
        }
        items.add(UItem.asShadow(null));
        final boolean walletAbove = getConnectionsManager().getCurrentTime() - 1791538462 < 4 * 7 * 24 * 60 * 60;
        if (walletAbove && getMessagesController().config.walletAvailable.get()) {
            final GramWallet wallet = GramWallet.getInstance(currentAccount);
            items.add(SettingCell.Factory.of(25, 0, 0, Theme.isCurrentThemeDark() ? R.drawable.settings_wallet_dark : R.drawable.settings_wallet, TextCell.applyNewSpanTimed(getString(R.string.WalletAttachMoney), 1790679020), null, wallet.getBalance() > 0 ? GramWallet.formatGrams(wallet.getBalance()) : null));
            items.add(UItem.asShadow(null));
        }

        items.add(SettingCell.Factory.of(1, IconBackgroundColors.BLUE.top, IconBackgroundColors.BLUE.bottom, R.drawable.settings_account, getString(R.string.SettingsAccount), getString(R.string.SettingsAccountInfo)));
        items.add(SettingCell.Factory.of(2, IconBackgroundColors.ORANGE.top, IconBackgroundColors.ORANGE.bottom, R.drawable.settings_chat, getString(R.string.SettingsChat), getString(R.string.SettingsChatInfo)));
        if (expressive != null || NaConfig.INSTANCE.getShowStickersRowToplevel().Bool()) {
            items.add(SettingCell.Factory.of(101, 0xFFF38B31, 0xFFE26314, R.drawable.msg_premium_stickers, getString(R.string.StickersName), getString(R.string.StickersNameInfo2)));
        }
        items.add(SettingCell.Factory.of(3, IconBackgroundColors.GREEN.top, IconBackgroundColors.GREEN.bottom, R.drawable.settings_privacy, getString(R.string.SettingsPrivacySecurity), getString(R.string.SettingsPrivacySecurityInfo)));
        items.add(SettingCell.Factory.of(5, IconBackgroundColors.RED.top, IconBackgroundColors.RED.bottom, R.drawable.settings_sounds, getString(R.string.SettingsNotifications), getString(R.string.SettingsNotificationsInfo)));
        items.add(SettingCell.Factory.of(6, IconBackgroundColors.BLUE_DEEP.top, IconBackgroundColors.BLUE_DEEP.bottom, R.drawable.settings_data, getString(R.string.SettingsData), getString(R.string.SettingsDataInfo)));
        items.add(SettingCell.Factory.of(7, IconBackgroundColors.BLUE_ALT.top, IconBackgroundColors.BLUE_ALT.bottom, R.drawable.settings_folders, getString(R.string.SettingsFolders), getString(R.string.SettingsFoldersInfo)));
        items.add(SettingCell.Factory.of(8, IconBackgroundColors.CYAN.top, IconBackgroundColors.CYAN.bottom, R.drawable.settings_devices, getString(R.string.SettingsDevices), getString(R.string.SettingsDevicesInfo), getDevicesCount()));
        items.add(SettingCell.Factory.of(9, IconBackgroundColors.ORANGE_DEEP.top, IconBackgroundColors.ORANGE_DEEP.bottom, R.drawable.settings_power, getString(R.string.SettingsPowerSaving), getString(R.string.SettingsPowerSavingInfo)));
        items.add(SettingCell.Factory.of(10, IconBackgroundColors.PURPLE.top, IconBackgroundColors.PURPLE.bottom, R.drawable.settings_language, getString(R.string.SettingsLanguage), null, LocaleController.getCurrentLanguageName()));

        boolean hidePremium = NaConfig.INSTANCE.getHidePremiumSection().Bool();
        boolean hideHelp = NaConfig.INSTANCE.getHideHelpSection().Bool();
        final boolean walletBelow = !walletAbove && getMessagesController().config.walletAvailable.get();

        if (walletBelow || !(hidePremium && hideHelp)) {
            items.add(UItem.asShadow(null));
        }
        if (walletBelow) {
            final GramWallet wallet = GramWallet.getInstance(currentAccount);
            items.add(SettingCell.Factory.of(25, 0, 0, Theme.isCurrentThemeDark() ? R.drawable.settings_wallet_dark : R.drawable.settings_wallet, TextCell.applyNewSpanTimed(getString(R.string.WalletAttachMoney), 1790679020), null, wallet.getBalance() > 0 ? GramWallet.formatGrams(wallet.getBalance()) : null));
            if (!(hidePremium && hideHelp)) {
                items.add(UItem.asShadow(null));
            }
        }

        if (!hidePremium) {
            if (!getMessagesController().premiumFeaturesBlocked()) {
                items.add(SettingCell.Factory.of(11, 0xFFB659FF, 0xFF617CFF, R.drawable.settings_premium, getString(R.string.TelegramPremium)));
            }
            if (getMessagesController().starsPurchaseAvailable()) {
                StarsController c = StarsController.getInstance(currentAccount);
                long balance = c.getBalance().amount;
                items.add(SettingCell.Factory.of(12, 0xFFEFA612, 0xFFE77512, R.drawable.settings_stars, getString(R.string.TelegramStars), null, c.balanceAvailable() && balance > 0 ? StarsIntroActivity.formatStarsAmount(c.getBalance(), 0.85f, ' ') : ""));
            }
            final StarsController tonEarnings = StarsController.getTonInstance(currentAccount);
            final TL_stars.StarsAmount tonBalance = tonEarnings.getBalance();
            if (tonEarnings.balanceAvailable() && tonBalance.positive()) {
                items.add(SettingCell.Factory.of(13, 0xFF1BA4ED, 0xFF1488E1, R.drawable.filled_gram_earnings, getString(R.string.GramEarnings), null, StarsIntroActivity.formatStarsAmount(tonBalance, 0.85f, ' ')));
            }


            if (!getMessagesController().premiumFeaturesBlocked()) {
                items.add(SettingCell.Factory.of(15, 0xFFF45255, 0xFFDF3955, R.drawable.settings_business, getString(R.string.TelegramBusiness)));
            }
            if (!getMessagesController().premiumPurchaseBlocked()) {
                items.add(SettingCell.Factory.of(16, 0xFFF38B31, 0xFFE26314, R.drawable.settings_gift, getString(R.string.SendAGift)));
            }
            if (items.get(items.size() - 1).viewType != UniversalAdapter.VIEW_TYPE_SHADOW && !hideHelp) {
                items.add(UItem.asShadow(null));
            }
        }

        if (!hideHelp) {
            if (items.get(items.size() - 1).viewType != UniversalAdapter.VIEW_TYPE_SHADOW) {
                items.add(UItem.asShadow(null));
            }
            items.add(UItem.asHeader(getString(R.string.SettingsHelp)));
            items.add(SettingCell.Factory.of(17, IconBackgroundColors.ORANGE.top, IconBackgroundColors.ORANGE.bottom, R.drawable.settings_ask, getString(R.string.AskAQuestion)));
            items.add(SettingCell.Factory.of(18, IconBackgroundColors.BLUE_LIGHT.top, IconBackgroundColors.BLUE_LIGHT.bottom, R.drawable.settings_faq, getString(R.string.TelegramFAQ)));
            items.add(SettingCell.Factory.of(23, IconBackgroundColors.PURPLE.top, IconBackgroundColors.PURPLE.bottom, R.drawable.settings_features, getString(R.string.TelegramFeatures)));
            items.add(SettingCell.Factory.of(19, IconBackgroundColors.GREEN.top, IconBackgroundColors.GREEN.bottom, R.drawable.settings_policy, getString(R.string.PrivacyPolicy)));
        }

        if (BuildVars.LOGS_ENABLED || BuildVars.DEBUG_PRIVATE_VERSION) {
            items.add(UItem.asShadow(null));
            items.add(UItem.asHeader(getString(R.string.SettingsDebug)));
            items.add(SettingCell.Factory.of(20, 0xFF55CA47, 0xFF27B434, 0, getString(R.string.DebugSendLogs)));
            items.add(SettingCell.Factory.of(21, 0xFF55CA47, 0xFF27B434, 0, getString(R.string.DebugSendLastLogs)));
            items.add(SettingCell.Factory.of(22, 0xFFF45255, 0xFFDF3955, 0, getString(R.string.DebugClearLogs)));
        }

        items.add(UItem.asCustomShadow(versionView));
        app.exteraless.settingslist.SettingsListTweaks.apply(items);
    }

    private void presentSettingFragment(BaseFragment fragment) {
        if (AndroidUtilities.isTablet() && LaunchActivity.instance != null && LaunchActivity.instance.getRightActionBarLayout() != null) {
            final INavigationLayout layout = LaunchActivity.instance.getRightActionBarLayout();
            if (!layout.getFragmentStack().isEmpty()) {
                for (int a = 0; a < layout.getFragmentStack().size() - 1; a++) {
                    layout.removeFragmentFromStack(layout.getFragmentStack().get(0));
                    a--;
                }
                layout.closeLastFragment(false);
            }
            layout.presentFragment(new INavigationLayout.NavigationParams(fragment).setNoAnimation(true).forceRightLayout());
        } else {
            presentFragment(fragment);
        }
    }

    private void onClick(UItem item, View view, int position, float x, float y) {
        if (item.object instanceof TLRPC.TL_attachMenuBot) {
            TLRPC.TL_attachMenuBot attachMenuBot = (TLRPC.TL_attachMenuBot) item.object;
            if (attachMenuBot.inactive || attachMenuBot.side_menu_disclaimer_needed) {
                WebAppDisclaimerAlert.show(getContext(), (allowSendMessage) -> {
                    TLRPC.TL_messages_toggleBotInAttachMenu botRequest = new TLRPC.TL_messages_toggleBotInAttachMenu();
                    botRequest.bot = MessagesController.getInstance(currentAccount).getInputUser(attachMenuBot.bot_id);
                    botRequest.enabled = true;
                    botRequest.write_allowed = true;
                    ConnectionsManager.getInstance(currentAccount).sendRequest(botRequest, (response2, error2) -> AndroidUtilities.runOnUIThread(() -> {
                        attachMenuBot.inactive = attachMenuBot.side_menu_disclaimer_needed = false;
                        LaunchActivity.showAttachMenuBot(LaunchActivity.instance, currentAccount, attachMenuBot, null, true);
                        MediaDataController.getInstance(currentAccount).updateAttachMenuBotsInCache();
                    }), ConnectionsManager.RequestFlagInvokeAfter | ConnectionsManager.RequestFlagFailOnServerErrors);
                }, null, null);
            } else {
                LaunchActivity.showAttachMenuBot(LaunchActivity.instance, currentAccount, attachMenuBot, null, true);
            }
            return;
        }
        if (item.instanceOf(AccountCell.Factory.class)) {
            final int account = item.intValue;
            if (LaunchActivity.instance != null) {
                LaunchActivity.instance.switchToAccount(account, true);
            }
            return;
        } else if (item.instanceOf(SettingsSearchCell.Factory.class)) {
            final ProfileActivity.SearchAdapter clickedSearch = search;
            if (!isSettingsSearchViewBound(clickedSearch, searchViewGeneration)) return;
            if (item.object instanceof ProfileActivity.SearchAdapter.SearchResult r) {
                clickedSearch.addRecent(r);
                r.open(getParentLayout());
            } else if (item.object instanceof MessagesController.FaqSearchResult r) {
                clickedSearch.addRecent(r);
                NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.openArticle, clickedSearch.faqWebPage, r.url);
            }
            return;
        }
        switch (item.id) {
            case 1:
                presentSettingFragment(new UserInfoActivity());
                break;
            case 2:
                presentSettingFragment(new ThemeActivity(ThemeActivity.THEME_TYPE_BASIC));
                break;
            case 3:
                presentSettingFragment(new PrivacySettingsActivity());
                break;
            case 5:
                presentSettingFragment(new NotificationsSettingsActivity());
                break;
            case 6:
                presentSettingFragment(new DataSettingsActivity());
                break;
            case 7:
                presentSettingFragment(new FiltersSetupActivity());
                break;
            case 8:
                presentSettingFragment(new SessionsActivity(0));
                break;
            case 9:
                presentSettingFragment(new LiteModeSettingsActivity());
                break;
            case 10:
                presentSettingFragment(new LanguageSelectActivity());
                break;

            case 11:
                presentSettingFragment(new PremiumPreviewFragment("settings"));
                break;
            case 12:
                presentSettingFragment(new StarsIntroActivity());
                break;
            case 13:
                presentSettingFragment(new TONIntroActivity());
                break;
            case 25:
                presentSettingFragment(new WalletActivity());
                break;
            case 15:
                presentSettingFragment(new PremiumPreviewFragment(PremiumPreviewFragment.FEATURES_BUSINESS, "settings"));
                break;
            case 16:
                GiftRecipientSheet.open(BirthdayController.getInstance(UserConfig.selectedAccount).getState());
                break;

            case 17:
                showDialog(AlertsCreator.createSupportAlert(this, resourceProvider));
                break;
            case 18:
                Browser.openUrl(getParentActivity(), LocaleController.getString(R.string.TelegramFaqUrl));
                break;
            case 19:
                Browser.openUrl(getParentActivity(), LocaleController.getString(R.string.PrivacyPolicyUrl));
                break;

            case 20:
                ProfileActivity.sendLogs(getParentActivity(), false);
                break;
            case 21:
                ProfileActivity.sendLogs(getParentActivity(), true);
                break;
            case 22:
                FileLog.cleanupLogs();
                break;
            case 23: {
                if (MessagesController.getInstance(currentAccount).isFrozen()) {
                    AccountFrozenAlert.show(currentAccount);
                } else {
                    Browser.openUrl(getContext(), LocaleController.getString(R.string.TelegramFeaturesUrl));
                }
                break;
            }
            case 100: {
                if (app.exteraless.general.GeneralConfig.showNagramSettings()) {
                    presentFragment(new tw.nekomimi.nekogram.settings.NekoSettingsActivity());
                }
                break;
            }
            case 101: {
                presentFragment(new StickersActivity(MediaDataController.TYPE_IMAGE, null));
                break;
            }
            case -1: {
                // Все настройки клиента собраны в materialless.
                presentFragment(new MateriallessSettingsActivity());
                break;
            }
            case -3: {
                presentFragment(new app.exteraless.settings.OpenExteraAyuMomentsActivity());
                break;
            }
            case app.exteraless.settingslist.SettingsListTweaks.ID_PLUGINS: {
                presentFragment(new app.exteraless.plugins.ui.PluginsActivity());
                break;
            }
            case app.exteraless.settingslist.SettingsListTweaks.ID_CHANGELOG: {
                if (getParentActivity() != null) {
                    app.exteraless.updater.ChangelogHelper.showAll(getParentActivity());
                }
                break;
            }
            case -2: {
                // «Настройки exteraless»: родные разделы exteraless
                presentFragment(new OpenExteraSettingsActivity());
                break;
            }
        }
    }

    private boolean onLongClick(UItem item, View view, int position, float x, float y) {
        if (item.object instanceof TLRPC.TL_attachMenuBot) {
            TLRPC.TL_attachMenuBot attachMenuBot = (TLRPC.TL_attachMenuBot) item.object;
            BotWebViewSheet.deleteBot(currentAccount, attachMenuBot.bot_id, () -> listView.adapter.update(true));
            return true;
        }

        if (item.instanceOf(SettingsSearchCell.Factory.class)) {
            boolean hasRecentSearches = !search.isSearchWas() && search.hasRecentSearches();
            String link = null;
            if (item.object instanceof ProfileActivity.SearchAdapter.SearchResult) {
                final ProfileActivity.SearchAdapter.SearchResult r = (ProfileActivity.SearchAdapter.SearchResult) item.object;
                link = r.link;
            } else if (item.object instanceof MessagesController.FaqSearchResult) {
                final MessagesController.FaqSearchResult r = (MessagesController.FaqSearchResult) item.object;
                link = r.url;
            }
            boolean hasLink = !TextUtils.isEmpty(link);
            if (hasRecentSearches || hasLink) {
                ItemOptions options = ItemOptions.makeOptions(this, view)
                    .setScrimViewBackground(listView.getClipBackground(view));
                if (hasLink) {
                    final String finalLink = link;
                    options.add(R.drawable.msg_link2, getString(R.string.CopyLink), () -> {
                        AndroidUtilities.addToClipboard(finalLink);
                        BulletinFactory.of(this).createCopyLinkBulletin().show();
                    });
                }
                if (hasRecentSearches && hasLink) {
                    options.addGap();
                }
                if (hasRecentSearches) {
                    options.add(R.drawable.msg_delete, getString(R.string.ClearButton), true, this::showClearSearchHistoryDialog);
                }
                options.show();
                return true;
            }
        }
        return false;
    }

    private void openAvatarMenu() {
        TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(UserConfig.getInstance(currentAccount).getClientUserId());
        if (user == null) {
            user = UserConfig.getInstance(currentAccount).getCurrentUser();
        }
        if (user == null) {
            return;
        }
        imageUpdater.openMenu(user.photo != null && user.photo.photo_big != null && !(user.photo instanceof TLRPC.TL_userProfilePhotoEmpty), () -> {
            MessagesController.getInstance(currentAccount).deleteUserPhoto(null);
        }, dialog -> {

        }, 0);
    }

    private void dismissAccountsMenu() {
        if (settingsAccountsMenu != null) settingsAccountsMenu.dismiss(false);
        settingsAccountsMenu = null;
    }

    private app.exteraless.settingslist.AccountsMorphMenu showAccountsMenu(View anchor, int fill, int ink,
                                                                           CharSequence label, boolean centered) {
        if (settingsAccountsMenu != null && settingsAccountsMenu.isShown()) return settingsAccountsMenu;
        final ArrayList<app.exteraless.settingslist.AccountsMorphMenu.Row> rows = new ArrayList<>();
        for (int i = 0; i < accountNumbers.size(); i++) {
            final int account = accountNumbers.get(i);
            if (PasscodeHelper.isAccountHidden(account) || !UserConfig.getInstance(account).isClientActivated()) continue;
            final TLRPC.User accountUser = UserConfig.getInstance(account).getCurrentUser();
            final String name = accountUser != null ? UserObject.getUserName(accountUser) : String.valueOf(account + 1);
            rows.add(new app.exteraless.settingslist.AccountsMorphMenu.Row(R.drawable.msg_openprofile, name, false, () -> {
                if (!isPaused() && !isFinished && LaunchActivity.instance != null
                        && !PasscodeHelper.isAccountHidden(account) && UserConfig.getInstance(account).isClientActivated()) {
                    LaunchActivity.instance.switchToAccount(account, true);
                }
            }));
        }
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (!UserConfig.getInstance(account).isClientActivated()) {
                final int free = account;
                rows.add(new app.exteraless.settingslist.AccountsMorphMenu.Row(R.drawable.msg_contact_add,
                        getString(R.string.AddAnotherAccount), false, () -> {
                    if (!isPaused() && !isFinished && !UserConfig.getInstance(free).isClientActivated()) {
                        presentFragment(new LoginActivity(free));
                    }
                }));
                break;
            }
        }
        // Selection only opens the existing logout screen. Its separate confirmation is mandatory.
        rows.add(new app.exteraless.settingslist.AccountsMorphMenu.Row(R.drawable.msg_leave, getString(R.string.LogOut),
                true, () -> { if (!isPaused() && !isFinished) presentSettingFragment(new LogoutActivity()); }));
        settingsAccountsMenu = app.exteraless.settingslist.AccountsMorphMenu.show(getParentActivity(), anchor,
                fill, ink, label, centered, rows, () -> settingsAccountsMenu = null);
        // Split-screen, very large text or a clipped anchor can leave no safe morph geometry.
        // Use the same guarded actions in a scrollable sheet instead of a dead button.
        if (settingsAccountsMenu == null && !isFinished && !isPaused() && getParentActivity() != null) {
            app.exteraless.settingslist.ExpressiveActionSheet fallback = new app.exteraless.settingslist.ExpressiveActionSheet(
                    getParentActivity(), resourceProvider, label);
            fallback.prioritizeContentScrollingWhenOverflowing();
            for (app.exteraless.settingslist.AccountsMorphMenu.Row row : rows) {
                fallback.addAction(row.text(), row.icon(), row.destructive(), row.action());
            }
            showDialog(fallback);
        }
        return settingsAccountsMenu;
    }

    private void showClearSearchHistoryDialog() {
        final ProfileActivity.SearchAdapter source = search;
        final long generation = searchViewGeneration;
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), resourceProvider);
        builder.setTitle(LocaleController.getString(R.string.ClearSearchAlertTitle));
        builder.setMessage(LocaleController.getString(R.string.ClearSearchAlert));
        builder.setPositiveButton(LocaleController.getString(R.string.ClearButton), (dialogInterface, i) -> {
            if (isSettingsSearchViewBound(source, generation)) source.clearRecent();
        });
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        AlertDialog dialog = builder.create();
        showDialog(dialog);
        TextView button = (TextView) dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        if (button != null) {
            button.setTextColor(Theme.getColor(Theme.key_text_RedBold));
        }
    }

    public String getVersionName() {
        return AndroidUtil.getVersionText();
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }
    @Override
    public boolean drawEdgeNavigationBar() {
        return false;
    }

    private int navigationBarHeight;
    private int additionNavigationBarHeight;

    @NonNull
    private WindowInsetsCompat onApplyWindowInsets(@NonNull View v, @NonNull WindowInsetsCompat insets) {
        final Insets systemInsets = AndroidUtilities.getDefaultWindowInsets(insets, false);
        updateSettingsInsets(systemInsets.top, systemInsets.bottom);
        return WindowInsetsCompat.CONSUMED;
    }

    private void updateSettingsInsets(int top, int bottom) {
        final boolean atTop = !listView.canScrollVertically(-1);
        navigationBarHeight = bottom;
        updateActionBarFadeHeight(top);
        BaseFragmentSimpleGlass.setListViewParams(listView, top, bottom, dp(12), settingsBottomPadding());
        updateSettingsBottomPadding();
        if (expressive != null) {
            scheduleItemsUpdate(false);
            if (atTop) {
                listView.post(this::snapListToTop);
            }
        }
    }

    private int miniPlayerPadding;

    @Override
    public void setMiniPlayerInset(float inset, int padding) {
        if (miniPlayerPadding == padding) {
            return;
        }
        miniPlayerPadding = padding;
        if (listView != null) {
            updateSettingsBottomPadding();
        }
    }

    private int settingsBottomPadding() {
        return additionNavigationBarHeight + miniPlayerPadding;
    }

    private void updateSettingsBottomPadding() {
        if (listView == null) return;
        int padding = navigationBarHeight + settingsBottomPadding()
                + BaseFragmentSimpleGlass.getOverscan(navigationBarHeight);
        if (padding != listView.getPaddingBottom()) {
            listView.setPadding(listView.getPaddingLeft(), listView.getPaddingTop(), listView.getPaddingRight(), padding);
        }
    }

    public static class AccountCell extends LinearLayout implements Theme.Colorable {

        private final Theme.ResourcesProvider resourcesProvider;
        private AvatarDrawable avatarDrawable;
        private BackupImageView avatarView;
        private SimpleTextView textView;
        private TextView counterView;
        private ImageView arrowView;

        private final AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable botDrawable;
        private final AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable emojiStatusDrawable;

        public AccountCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;

            setOrientation(HORIZONTAL);

            avatarDrawable = new AvatarDrawable();
            avatarView = new BackupImageView(context);
            avatarView.setRoundRadius(dp(14));

            textView = new SimpleTextView(context);
            textView.setTextSize(15);
            textView.setTypeface(AndroidUtilities.bold());
            ThemeBind.textColor(textView, Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);

            botDrawable = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(textView, dp(24), AnimatedEmojiDrawable.CACHE_TYPE_EMOJI_STATUS);
            emojiStatusDrawable = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(textView, dp(24), AnimatedEmojiDrawable.CACHE_TYPE_EMOJI_STATUS);
            textView.addOnAttachStateChangeListener(new OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(@NonNull View v) {
                    botDrawable.attach();
                    emojiStatusDrawable.attach();
                }

                @Override
                public void onViewDetachedFromWindow(@NonNull View v) {
                    botDrawable.detach();
                    emojiStatusDrawable.detach();
                }
            });

            counterView = new TextView(context);
            counterView.setPadding(dp(6.66f), 0, dp(6.66f), 0);
            counterView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
            counterView.setTypeface(AndroidUtilities.bold());
            counterView.setGravity(Gravity.CENTER);
            ThemeBind.textColor(counterView, Theme.key_featuredStickers_buttonText, resourcesProvider);
            ThemeBind.fillBackground(counterView, Theme.createRoundRectDrawable(dp(10), Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider)), ThemeBind.of(Theme.key_featuredStickers_addButton), resourcesProvider);

            arrowView = new ImageView(context);
            arrowView.setImageResource(R.drawable.msg_arrowright);
            arrowView.setScaleType(ImageView.ScaleType.CENTER);
            ThemeBind.colorFilter(arrowView, Theme.key_windowBackgroundWhiteGrayIcon, resourcesProvider, PorterDuff.Mode.SRC_IN);

            if (LocaleController.isRTL) {
                textView.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
                arrowView.setScaleX(-1);

                addView(arrowView, LayoutHelper.createLinear(24, 24, 0, Gravity.CENTER_VERTICAL | Gravity.LEFT, 12, 0, 0, 0));
                addView(counterView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 20, 0, Gravity.CENTER_VERTICAL, 0, 0, 0, 0));
                addView(textView, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f, Gravity.FILL, 18, 0, 0, 0));
                addView(avatarView, LayoutHelper.createLinear(28, 28, Gravity.CENTER_VERTICAL | Gravity.RIGHT, 18, 0, 18, 0));

            } else {
                textView.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);

                addView(avatarView, LayoutHelper.createLinear(28, 28, Gravity.CENTER_VERTICAL | Gravity.LEFT, 18, 0, 18, 0));
                addView(textView, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f, Gravity.FILL, 0, 0, 18, 0));
                addView(counterView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 20, 0, Gravity.CENTER_VERTICAL, 0, 0, 0, 0));
                addView(arrowView, LayoutHelper.createLinear(24, 24, 0, Gravity.CENTER_VERTICAL | Gravity.RIGHT, 0, 0, 12, 0));
            }
        }

        private int lastArrowColor;

        @Override
        public void updateColors() {
            textView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
            Theme.setDrawableColor(counterView.getBackground(), Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider));
            counterView.invalidate();
            final int arrowColor = Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, resourcesProvider);
            if (arrowColor != lastArrowColor || arrowView.getColorFilter() == null) {
                lastArrowColor = arrowColor;
                arrowView.setColorFilter(new PorterDuffColorFilter(arrowColor, PorterDuff.Mode.SRC_IN));
            }
            emojiStatusDrawable.setColor(Theme.getColor(Theme.key_profile_verifiedBackground, resourcesProvider));
            updateBotDrawableColor();
        }

        private void updateBotDrawableColor() {
            try {
                if (botDrawable != null) {
                    botDrawable.setColor(Theme.getColor(Theme.key_profile_verifiedBackground, resourcesProvider));
                    if (textView != null) {
                        textView.invalidate();
                    }
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        }

        @Override
        public void addColorKeys(HashSet<Integer> colors) {
            colors.add(Theme.key_profile_verifiedBackground);
        }

        public void set(int account) {
            final TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();

            avatarDrawable.setInfo(account, user);
            avatarView.getImageReceiver().setCurrentAccount(account);
            avatarView.setForUserOrChat(user, avatarDrawable);
            textView.setText(UserObject.getUserName(user));

            botDrawable.setCurrentAccount(account);
            emojiStatusDrawable.setCurrentAccount(account);

            botDrawable.setColor(Theme.getColor(Theme.key_profile_verifiedBackground, resourcesProvider));
            if (user != null && user.bot_verification_icon != 0) {
                botDrawable.set(user.bot_verification_icon, false);
            } else {
                botDrawable.set((Drawable) null, false);
            }
            final long emojiStatusId = DialogObject.getEmojiStatusDocumentId(app.exteraless.premium.SharedLocalPremium.nameStatus(user));
            emojiStatusDrawable.setColor(Theme.getColor(Theme.key_profile_verifiedBackground, resourcesProvider));
            if (emojiStatusId != 0) {
                emojiStatusDrawable.set(emojiStatusId, false);
            } else if (app.exteraless.premium.SharedLocalPremium.showNameStar(user)) {
                emojiStatusDrawable.set(getContext().getResources().getDrawable(R.drawable.msg_premium_liststar).mutate(), false);
            } else {
                emojiStatusDrawable.set((Drawable) null, false);
            }
            textView.setLeftDrawable(!botDrawable.isEmpty() ? botDrawable : null);
            textView.setRightDrawable(!emojiStatusDrawable.isEmpty() ? emojiStatusDrawable : null);

            int counter = MessagesStorage.getInstance(account).getMainUnreadCount();
            counterView.setVisibility(counter > 0 ? View.VISIBLE : View.GONE);
            counterView.setText(LocaleController.formatNumber(counter, ','));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(
                MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(dp(48), MeasureSpec.EXACTLY)
            );
        }

        public static class Factory extends UItem.UItemFactory<AccountCell> {
            static { setup(new Factory()); }

            @Override
            public AccountCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new AccountCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                ((AccountCell) view).set(item.intValue);
            }

            public static UItem of(int id, int account) {
                final UItem item = UItem.ofFactory(AccountCell.Factory.class);
                item.id = id;
                item.intValue = account;
                return item;
            }

            @Override
            public boolean equals(UItem a, UItem b) {
                return a.id == b.id;
            }

            @Override
            public boolean contentsEquals(UItem a, UItem b) {
                return a.intValue == b.intValue;
            }
        }
    }

    @Override
    public boolean onBackPressed(boolean invoked) {
        if (settingsAccountsMenu != null && settingsAccountsMenu.isShown()) {
            if (invoked) settingsAccountsMenu.dismiss(true);
            return false;
        }
        if (simpleActionBar.isSearchFieldVisible()) {
            if (invoked) simpleActionBar.closeSearchField();
            return false;
        }
        return super.onBackPressed(invoked);
    }

    public static class SettingCell extends LinearLayout implements Theme.Colorable {

        private final Theme.ResourcesProvider resourcesProvider;
        private final Background iconBackground;
        private final FrameLayout iconLayout;
        private final ImageView iconView;
        private final LinearLayout textLayout;
        private final TextView titleView;
        private final TextView subtitleView;
        private final TextView valueView;
        private final boolean mini;
        private boolean hasBackground = true;

        public SettingCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            this(context, resourcesProvider, false);
        }

        public ImageView getIconView() {
            return iconView;
        }

        /** Левый край текста пункта относительно ячейки (для разделителей «от текста»). */
        public int getTextStart() {
            return textLayout.getLeft();
        }

        /** Правый край текста относительно ячейки (RTL). */
        public int getTextEnd() {
            return textLayout.getRight();
        }

        public SettingCell(Context context, Theme.ResourcesProvider resourcesProvider, boolean mini) {
            super(context);

            this.resourcesProvider = resourcesProvider;
            this.mini = mini;
            setOrientation(HORIZONTAL);

            iconLayout = new FrameLayout(context);
            iconLayout.setBackground(iconBackground = new Background());

            iconView = new ImageView(context);
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconLayout.addView(iconView, LayoutHelper.createFrame(24, 24, Gravity.CENTER));

            textLayout = new LinearLayout(context);
            textLayout.setOrientation(VERTICAL);

            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            titleView.setTypeface(AndroidUtilities.regular());
            textLayout.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 0));

            subtitleView = new TextView(context);
            subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            subtitleView.setTypeface(AndroidUtilities.regular());
            textLayout.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

            valueView = new TextView(context);
            valueView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            if (LocaleController.isRTL) {
                addView(valueView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 20, 0, 0, 0));
                addView(textLayout, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1, Gravity.CENTER_VERTICAL | Gravity.FILL_HORIZONTAL, 20, 0, mini ? 12 : 18, 0));
                addView(iconLayout, LayoutHelper.createLinear(28, 28, Gravity.CENTER_VERTICAL | Gravity.RIGHT, 0, 0, mini ? 9 : 18, 0));
            } else {
                addView(iconLayout, LayoutHelper.createLinear(28, 28, Gravity.CENTER_VERTICAL | Gravity.LEFT, mini ? 9 : 18, 0, 0, 0));
                addView(textLayout, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1, Gravity.CENTER_VERTICAL | Gravity.FILL_HORIZONTAL,  mini ? 12 : 18, 0, 20, 0));
                addView(valueView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, 0, 0, 20, 0));
            }
            updateColors();
        }

        @Override
        public void updateColors() {
            titleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
            subtitleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
            valueView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText, resourcesProvider));
            iconBackground.setDrawBorder(hasBackground && (resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark()));
            // Only rows bound by the main settings section pass receive a group style.
            if (expressiveOn() && expressiveMode && groupStyle > 0) {
                app.exteraless.settingslist.ExpressiveStyle palette = new app.exteraless.settingslist.ExpressiveStyle(resourcesProvider);
                int seed = groupStyle - 1;
                int accent = palette.settingsAccent(seed);
                groupSurface = app.exteraless.settingslist.ExpressiveStyle.mix(palette.surface, accent, palette.dark ? .21f : .34f) | 0xff000000;
                titleView.setTextColor(app.exteraless.settingslist.ExpressiveStyle.readableInk(titleView.getCurrentTextColor(), groupSurface));
                subtitleView.setTextColor(app.exteraless.settingslist.ExpressiveStyle.readableInk(subtitleView.getCurrentTextColor(), groupSurface));
                valueView.setTextColor(app.exteraless.settingslist.ExpressiveStyle.readableInk(valueView.getCurrentTextColor(), groupSurface));
                iconLayout.setBackground(app.exteraless.settingslist.ExpressiveStyle.settingsBadge(seed, accent));
                iconView.setColorFilter(app.exteraless.settingslist.ExpressiveStyle.ink(accent), PorterDuff.Mode.SRC_IN);
            } else if (iconLayout.getBackground() != iconBackground) {
                iconLayout.setBackground(iconBackground);
                applyIconColors(iconView, iconBackground, boundIconTop, boundIconBottom, resourcesProvider);
                if (!mini && isClientTile(boundIcon)) {
                    applyLightGlyph(iconView, iconBackground, boundIconTop, boundIconBottom, resourcesProvider);
                }
            }
        }
        @Override
        public void addColorKeys(HashSet<Integer> colors) {
            colors.add(Theme.key_windowBackgroundWhiteBlackText);
            colors.add(Theme.key_windowBackgroundWhiteGrayText);
            colors.add(Theme.key_windowBackgroundWhiteBlueText);
        }

        private boolean twoLines;
        private boolean large;
        /** Карточка в стиле Material 3 Expressive: большая «печенька», жирный заголовок, подпись до 2 строк. */
        private boolean expressiveMode;
        private int surfaceAccent;
        private int groupStyle, groupSurface;
        private int boundIconTop, boundIconBottom, boundIcon;

        private int tintSurface(int surface) {
            if (!expressiveOn() || !expressiveMode) return surface;
            if (groupStyle > 0) return groupSurface;
            if (surfaceAccent == 0) return surface;
            boolean dark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
            return app.exteraless.settingslist.ExpressiveStyle.mix(surface, surfaceAccent, dark ? .19f : .26f);
        }

        private static boolean expressiveOn() {
            return app.exteraless.features.BuiltInFeatures.expressiveSettings();
        }

        private static boolean tonalItems() {
            return app.exteraless.appearance.M3ListItems.enabled() || expressiveOn();
        }

        private static void setLeftMargin(View view, int px) {
            final ViewGroup.LayoutParams lp = view.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) lp).leftMargin = px;
                view.setLayoutParams(lp);
            }
        }

        private static boolean isClientTile(int icon) {
            return icon == R.drawable.ml_tile_materialless
                    || icon == R.drawable.ml_tile_exteraless
                    || icon == R.drawable.ml_tile_ayu_settings;
        }

        public void set(
            int iconColorTop, int iconColorBottom, int icon,
            CharSequence title,
            CharSequence subtitle,
            CharSequence value
        ) {
            expressiveMode = !mini && tonalItems();
            boundIconTop = iconColorTop;
            boundIconBottom = iconColorBottom;
            boundIcon = icon;
            hasBackground = iconColorTop != 0 || iconColorBottom != 0;
            surfaceAccent = hasBackground ? app.exteraless.appearance.M3ListItems.tonalBackground(iconColorTop, iconColorBottom) : 0;
            iconLayout.setVisibility(icon != 0 ? View.VISIBLE : View.GONE);
            titleView.setTranslationX(icon == 0 ? dp(2) : 0);
            subtitleView.setTranslationX(icon == 0 ? dp(2) : 0);

            iconView.setImageResource(icon);
            applyIconColors(iconView, iconBackground, iconColorTop, iconColorBottom, resourcesProvider);
            if (!mini && (icon == R.drawable.ml_tile_materialless || icon == R.drawable.ml_tile_exteraless || icon == R.drawable.ml_tile_ayu_settings)) {
                applyLightGlyph(iconView, iconBackground, iconColorTop, iconColorBottom, resourcesProvider);
            }
            // строки «Настройки materialless / exteraless / ayugram»: плитка обычного размера,
            // увеличена только печенька с самолётиком внутри неё
            large = expressiveMode && app.exteraless.features.BuiltInFeatures.largeCards();
            final boolean clientTile = !mini && isClientTile(icon);
            final boolean circleTile = iconBackground.isCircle() && !mini;
            final int tileDp = large ? 50 : expressiveMode ? 40 : circleTile ? 36 : 28;
            final int iconSize = dp(tileDp);
            final ViewGroup.LayoutParams iconParams = iconLayout.getLayoutParams();
            if (iconParams != null && iconParams.width != iconSize) {
                iconParams.width = iconSize;
                iconParams.height = iconSize;
                iconLayout.setLayoutParams(iconParams);
            }
            final int glyph = dp(large ? (clientTile ? 34 : 28) : expressiveMode ? (clientTile ? 28 : 24) : clientTile ? (circleTile ? 32 : 27) : 24);
            final ViewGroup.LayoutParams glyphParams = iconView.getLayoutParams();
            if (glyphParams != null && glyphParams.width != glyph) {
                glyphParams.width = glyph;
                glyphParams.height = glyph;
                iconView.setLayoutParams(glyphParams);
            }
            // стиль Expressive: печенька вместо круга, крупный жирный заголовок, подпись в 2 строки
            iconBackground.setSectionShape(expressiveMode
                    ? Math.floorMod(icon, app.exteraless.settingslist.ExpressiveSettings.SECTION_ICON_SHAPE_COUNT) : -1);
            titleView.setTextSize(expressiveMode ? TypedValue.COMPLEX_UNIT_SP : TypedValue.COMPLEX_UNIT_DIP, large ? 18 : 16);
            titleView.setTypeface(expressiveMode ? AndroidUtilities.bold() : AndroidUtilities.regular());
            subtitleView.setTextSize(expressiveMode ? TypedValue.COMPLEX_UNIT_SP : TypedValue.COMPLEX_UNIT_DIP, large ? 14 : 13);
            subtitleView.setMaxLines(large ? 3 : expressiveMode ? 2 : 1);
            subtitleView.setEllipsize(TextUtils.TruncateAt.END);
            int vertical = large ? dp(15) : expressiveMode ? dp(10) : 0;
            setPadding(0, vertical, 0, vertical);
            if (!LocaleController.isRTL) {
                setLeftMargin(iconLayout, dp(expressiveMode ? 20 : 18));
                setLeftMargin(textLayout, dp(expressiveMode ? 16 : 18));
            }
            titleView.setText(title);
            subtitleView.setVisibility((twoLines = !TextUtils.isEmpty(subtitle)) ? View.VISIBLE : View.GONE);
            subtitleView.setText(subtitle);
            setValue(value);
            updateColors();
        }

        /** Значки «Настройки exteraless» и «Настройки ayugram»: светлая печенька на тёмной плитке (тональные режимы). */
        private static void applyLightGlyph(
                ImageView iconView,
                Background iconBackground,
                int iconColorTop,
                int iconColorBottom,
                Theme.ResourcesProvider resourcesProvider
        ) {
            final boolean dark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
            if (tonalItems()) {
                iconBackground.setMonetColor(app.exteraless.appearance.M3ListItems.tonalForeground(iconColorTop, iconColorBottom));
                iconView.setColorFilter(app.exteraless.appearance.M3ListItems.tonalBackground(iconColorTop, iconColorBottom), PorterDuff.Mode.SRC_IN);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && Theme.getActiveTheme().isMonet()) {
                iconBackground.setMonetColor(MonetHelper.getColor(dark ? "a1_800" : "a1_600"));
                iconView.setColorFilter(MonetHelper.getColor("a1_100"), PorterDuff.Mode.SRC_IN);
            }
        }

        public static void applyIconColors(
                ImageView iconView,
                Background iconBackground,
                int iconColorTop,
                int iconColorBottom,
                Theme.ResourcesProvider resourcesProvider
        ) {
            final boolean dark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
            final boolean m3 = tonalItems();
            iconBackground.setCircle(m3);
            if (m3) {
                iconBackground.setMonetColor(app.exteraless.appearance.M3ListItems.tonalBackground(iconColorTop, iconColorBottom));
                iconView.setColorFilter(app.exteraless.appearance.M3ListItems.tonalForeground(iconColorTop, iconColorBottom), PorterDuff.Mode.SRC_IN);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && Theme.getActiveTheme().isMonet()) {
                iconBackground.setMonetColor(MonetHelper.getColor(dark ? "a1_200" : "a1_600"));
                iconView.setColorFilter(MonetHelper.getColor(dark ? "a1_800" : "a1_100"), PorterDuff.Mode.SRC_IN);
            } else {
                iconBackground.setColor(iconColorTop, iconColorBottom);
                iconView.clearColorFilter();
            }
            iconBackground.setDrawBorder(dark);
        }

        public void setValue(CharSequence value) {
            valueView.setVisibility(!TextUtils.isEmpty(value) ? View.VISIBLE : View.GONE);
            valueView.setText(value);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            if (expressiveMode) {
                super.onMeasure(
                    MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                );
                setMeasuredDimension(getMeasuredWidth(), Math.max(dp(large ? 82 : 64), getMeasuredHeight()));
                return;
            }
            super.onMeasure(
                MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(dp(mini ? 44 : large ? 62 : twoLines ? (iconBackground.isCircle() ? 64 : 60) : (iconBackground.isCircle() ? 52 : 50)), MeasureSpec.EXACTLY)
            );
        }

        public static class Background extends Drawable implements GlassOutlineStyle.Listener {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private LinearGradient gradient, strokeGradient;
            private final Matrix matrix = new Matrix();

            public Background() {
                strokePaint.setStyle(Paint.Style.STROKE);
                strokeGradient = new LinearGradient(0, 0, 0, dp(28), new int[] { 0x4dffffff, 0, 0x1affffff }, new float[] { 0, 0.5f, 1 }, Shader.TileMode.CLAMP);
                strokePaint.setShader(strokeGradient);
                GlassOutlineStyle.addListener(this);
            }

            public void setColor(int topColor, int bottomColor) {
                monet = false;
                gradient = new LinearGradient(0, 0, 0, dp(28), new int[] { topColor, bottomColor }, new float[] { 0, 1 }, Shader.TileMode.CLAMP);
                paint.setShader(gradient);
            }

            private boolean monet;
            public void setMonetColor(int color) {
                monet = true;
                gradient = null;
                paint.setShader(null);
                paint.setColor(color);
            }

            private boolean border;
            public void setDrawBorder(boolean drawBorder) {
                this.border = drawBorder;
            }

            private int sectionShape = -1;
            private boolean sectionShapeDirty = true;
            private final android.graphics.Path cookiePath = new android.graphics.Path();

            public void setSectionShape(int shape) {
                if (sectionShape != shape) {
                    sectionShape = shape;
                    sectionShapeDirty = true;
                    invalidateSelf();
                }
            }

            @Override
            protected void onBoundsChange(Rect bounds) {
                super.onBoundsChange(bounds);
                sectionShapeDirty = true;
            }

            private boolean circle;
            public void setCircle(boolean circle) {
                if (this.circle != circle) {
                    this.circle = circle;
                    invalidateSelf();
                }
            }

            public boolean isCircle() {
                return circle;
            }

            @Override
            public void draw(@NonNull Canvas canvas) {
                if (sectionShape >= 0) {
                    final Rect b = getBounds();
                    if (sectionShapeDirty) {
                        sectionShapeDirty = false;
                        app.exteraless.settingslist.ExpressiveSettings.sectionIconShape(cookiePath, b.exactCenterX(), b.exactCenterY(),
                                Math.min(b.width(), b.height()) / 2f, sectionShape);
                    }
                    canvas.drawPath(cookiePath, paint);
                    return;
                }
                if (circle) {
                    final Rect bounds = getBounds();
                    canvas.drawCircle(bounds.exactCenterX(), bounds.exactCenterY(), Math.min(bounds.width(), bounds.height()) / 2f, paint);
                    return;
                }
                final float r = dp(10);
                AndroidUtilities.rectTmp.set(getBounds());
                matrix.reset();
                matrix.postTranslate(AndroidUtilities.rectTmp.left, AndroidUtilities.rectTmp.top);
                canvas.drawRoundRect(AndroidUtilities.rectTmp, r, r, paint);

                if (!monet && GlassOutlineStyle.current() == GlassOutlineStyle.GLARE && border) {
                    final float sw = dp(1);
                    strokePaint.setStrokeWidth(sw);
                    matrix.reset();
                    matrix.postTranslate(AndroidUtilities.rectTmp.left, AndroidUtilities.rectTmp.top);
                    AndroidUtilities.rectTmp.inset(sw / 2.0f, sw / 2.0f);
                    canvas.drawRoundRect(AndroidUtilities.rectTmp, r, r, strokePaint);
                }
            }

            @Override
            public void onGlassOutlineStyleChanged() {
                invalidateSelf();
            }

            @Override
            public void setAlpha(int alpha) {}
            @Override
            public void setColorFilter(@Nullable ColorFilter colorFilter) {}
            @Override
            public int getOpacity() {
                return PixelFormat.TRANSPARENT;
            }
        }

        public static class Factory extends UItem.UItemFactory<SettingCell> {
            static { setup(new Factory()); }

            @Override
            public SettingCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new SettingCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                int iconColorTop    = (int) item.longValue;
                int iconColorBottom = (int) (item.longValue >>> 32);
                SettingCell cell = (SettingCell) view;
                cell.groupStyle = item.intValue;
                cell.set(
                    iconColorTop, iconColorBottom, item.iconResId,
                    item.text,
                    item.subtext,
                    item.textValue
                );
            }

            @Override
            public boolean contentsEquals(UItem a, UItem b) {
                return a.intValue == b.intValue && super.contentsEquals(a, b);
            }

            public static UItem of(int id, int iconColorTop, int iconColorBottom, int icon, CharSequence title) {
                return of(id, iconColorTop, iconColorBottom, icon, title, null, null);
            }
            public static UItem of(int id, int iconColorTop, int iconColorBottom, int icon, CharSequence title, CharSequence subtitle) {
                return of(id, iconColorTop, iconColorBottom, icon, title, subtitle, null);
            }
            public static UItem of(int id, int iconColorTop, int iconColorBottom, int icon, CharSequence title, CharSequence subtitle, CharSequence value) {
                final UItem item = UItem.ofFactory(Factory.class);
                item.id = id;
                item.iconResId = icon;
                item.text = title;
                if (tonalItems()) {
                    item.subtext = subtitle;
                }
                // Подпись намеренно отбрасывается — так же, как в exteraGram 12.9.0
                // (SettingsActivity.java:539-560: subtext не присваивается вовсе).
                // Из-за этого twoLines остаётся false и строка меряется в dp(50), а не dp(60).
                // Параметр оставлен в сигнатуре, чтобы не трогать 11 мест вызова.
                item.textValue = value;
                item.longValue = ((long) iconColorBottom << 32) | (iconColorTop & 0xFFFFFFFFL);
                return item;
            }

            public static UItem ofBot(TLRPC.TL_attachMenuBot attachMenuBot, int iconColorTop, int iconColorBottom, int icon) {
                final UItem item = UItem.ofFactory(Factory.class);
                item.id = Long.hashCode(attachMenuBot.bot_id);
                item.object = attachMenuBot;
                item.iconResId = icon;
                item.text = attachMenuBot.short_name;
                item.longValue = ((long) iconColorBottom << 32) | (iconColorTop & 0xFFFFFFFFL);
                return item;
            }
        }
    }

    public static class SuggestionCell extends LinearLayout implements Theme.Colorable {

        private final Theme.ResourcesProvider resourcesProvider;
        private LinkSpanDrawable.LinksTextView titleView;
        private LinkSpanDrawable.LinksTextView textView;
        private ButtonWithCounterView no, yes;

        public SuggestionCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;

            setOrientation(VERTICAL);

            titleView = TextHelper.makeLinkTextView(context, 15, Theme.key_windowBackgroundWhiteBlackText, true, resourcesProvider);
            titleView.setGravity(Gravity.CENTER);
            addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.FILL_HORIZONTAL | Gravity.TOP, 32, 20, 32, 0));

            textView = TextHelper.makeLinkTextView(context, 13, Theme.key_windowBackgroundWhiteBlackText, false, resourcesProvider);
            textView.setGravity(Gravity.CENTER);
            addView(textView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.FILL_HORIZONTAL | Gravity.TOP, 32, 9.33f, 32, 0));

            final LinearLayout buttons = new LinearLayout(context);
            buttons.setOrientation(HORIZONTAL);

            no = new ButtonWithCounterView(context, resourcesProvider).setRound();
            yes = new ButtonWithCounterView(context, resourcesProvider).setRound();
            buttons.addView(no, LayoutHelper.createLinear(0, 42, 1f, Gravity.FILL_VERTICAL, 0, 0, 12, 0));
            buttons.addView(yes, LayoutHelper.createLinear(0, 42, 1f, Gravity.FILL_VERTICAL, 0, 0, 0, 0));

            addView(buttons, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.FILL_HORIZONTAL | Gravity.TOP, 24, 18, 24, 16));
        }

        public void updateColors() {
            titleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
            textView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        }
        @Override
        public void addColorKeys(HashSet<Integer> colors) {
            colors.add(Theme.key_windowBackgroundWhiteBlackText);
        }

        public void set(
            CharSequence title,
            CharSequence text,
            CharSequence noText, View.OnClickListener noListener,
            CharSequence yesText, View.OnClickListener yesListener
        ) {
            titleView.setText(Emoji.replaceEmoji(title, titleView.getPaint().getFontMetricsInt(), false));
            textView.setText(Emoji.replaceEmoji(text, textView.getPaint().getFontMetricsInt(), false));
            no.setVisibility(TextUtils.isEmpty(noText) ? View.GONE : View.VISIBLE);
            no.setText(noText);
            no.setOnClickListener(noListener);
            yes.setText(yesText);
            yes.setOnClickListener(yesListener);
        }

        public static class Factory extends UItem.UItemFactory<SuggestionCell> {
            static { setup(new Factory()); }

            @Override
            public SuggestionCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new SuggestionCell(context, resourcesProvider);
            }

            @Override
            public boolean isClickable() {
                return false;
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                ((SuggestionCell) view).set(
                    item.text, item.subtext,
                    item.textValue, item.clickCallback,
                    item.animatedText, item.clickCallback2
                );
            }

            public static UItem of(
                CharSequence title,
                CharSequence text,
                CharSequence noText, View.OnClickListener noListener,
                CharSequence yesText, View.OnClickListener yesListener
            ) {
                final UItem item = UItem.ofFactory(Factory.class);
                item.text = title;
                item.subtext = text;
                item.textValue = noText;
                item.clickCallback = noListener;
                item.animatedText = yesText;
                item.clickCallback2 = yesListener;
                return item;
            }
        }
    }

    private void showVersionMenu() {
        String message = versionView.getText().toString();
        BottomBuilder builder = new BottomBuilder(getParentActivity(), false);
        builder.addTitle(message);

        builder.addItem(getString(R.string.Copy), R.drawable.msg_copy_solar, (it) -> {
            if (AndroidUtilities.addToClipboard(message)) {
                BulletinFactory.of(SettingsActivity.this).createCopyLinkBulletin().show();
            }
            return Unit.INSTANCE;
        });

        builder.addItem(BuildVars.LOGS_ENABLED ? getString(R.string.DebugMenuDisableLogs) : getString(R.string.DebugMenuEnableLogs), R.drawable.bug_solar, (it) -> {
            AndroidUtil.toggleLogs();
            listView.adapter.update(true);
            return Unit.INSTANCE;
        });

        if (BuildConfig.DEBUG_TOOLS) {
            builder.addItem(getString(JankProfiler.isRunning() ? R.string.OEProfilerStop : R.string.OEProfilerStart), R.drawable.msg_speed, (it) -> {
                final Activity activity = getParentActivity();
                if (JankProfiler.isRunning()) {
                    JankProfiler.stop(file -> shareProfilerReport(activity, file));
                } else if (activity != null) {
                    JankProfiler.start(activity);
                    BulletinFactory.of(SettingsActivity.this).createSimpleBulletin(R.raw.info, getString(R.string.OEProfilerStarted)).show();
                }
                return Unit.INSTANCE;
            });

            if (!JankProfiler.isRunning() && JankProfiler.getLastReport() != null) {
                builder.addItem(getString(R.string.OEProfilerShareLast), R.drawable.msg_share, (it) -> {
                    shareProfilerReport(getParentActivity(), JankProfiler.getLastReport());
                    return Unit.INSTANCE;
                });
            }

            builder.addItem(getString(EnergyProfiler.isRunning() ? R.string.OEEnergyProfilerStop : R.string.OEEnergyProfilerStart), R.drawable.msg_speed, (it) -> {
                final Activity activity = getParentActivity();
                if (EnergyProfiler.isRunning()) {
                    EnergyProfiler.stop(file -> shareProfilerReport(activity, file));
                } else if (activity != null) {
                    EnergyProfiler.start(activity);
                    BulletinFactory.of(SettingsActivity.this).createSimpleBulletin(R.raw.info, getString(R.string.OEEnergyProfilerStarted)).show();
                }
                return Unit.INSTANCE;
            });

            if (EnergyProfiler.isRunning()) {
                builder.addItem(getString(R.string.OEEnergyProfilerShareCurrent), R.drawable.msg_share, (it) -> {
                    final Activity activity = getParentActivity();
                    EnergyProfiler.shareCurrent(file -> shareProfilerReport(activity, file));
                    return Unit.INSTANCE;
                });
            } else if (EnergyProfiler.getLastReport() != null) {
                builder.addItem(getString(R.string.OEEnergyProfilerShareLast), R.drawable.msg_share, (it) -> {
                    shareProfilerReport(getParentActivity(), EnergyProfiler.getLastReport());
                    return Unit.INSTANCE;
                });
            }

            if (PluginToggleTrace.getLog() != null) {
                builder.addItem(getString(R.string.OEPluginToggleLogShare), R.drawable.msg_share, (it) -> {
                    shareProfilerReport(getParentActivity(), PluginToggleTrace.getLog());
                    return Unit.INSTANCE;
                });
            }
        }

        {
        builder.addItem(getString(R.string.CheckUpdate), R.drawable.msg_search_solar, (it) -> {
            Browser.openUrl(getContext(), "tg://update");
            return Unit.INSTANCE;
        });

        String currentChannel = " - ";
        switch (NaConfig.INSTANCE.getAutoUpdateChannel().Int()) {
            case UpdateHelper.UPDATE_OFF:
                currentChannel += getString(R.string.AutoCheckUpdateOFF);
                break;
            case UpdateHelper.UPDATE_CHANNEL_RELEASE:
                currentChannel += app.exteraless.updater.GitHubUpdater.betaUpdates()
                        ? getString(R.string.AutoCheckUpdateBeta) : getString(R.string.AutoCheckUpdateRelease);
                break;
            case UpdateHelper.UPDATE_CHANNEL_BETA:
                currentChannel += getString(R.string.AutoCheckUpdateBeta);
                break;
        }

        builder.addItem(getString(R.string.AutoCheckUpdateSwitch) + currentChannel, R.drawable.sync_outline_28, (it) -> {
            BottomBuilder switchBuilder = new BottomBuilder(getParentActivity());
            switchBuilder.addTitle(getString(R.string.AutoCheckUpdateSwitch));
            switchBuilder.addRadioItem(getString(R.string.AutoCheckUpdateOFF), NaConfig.INSTANCE.getAutoUpdateChannel().Int() == UpdateHelper.UPDATE_OFF, (radioButtonCell) -> {
                app.exteraless.updater.GitHubUpdater.setUpdateChannel(UpdateHelper.UPDATE_OFF, false);
                switchBuilder.doRadioCheck(radioButtonCell);
                AndroidUtilities.runOnUIThread(() -> {
                    switchBuilder.dismiss();
                    UpdateHelper.cleanAppUpdate();
                }, 500);
                return Unit.INSTANCE;
            });
            switchBuilder.addRadioItem(getString(R.string.AutoCheckUpdateRelease), NaConfig.INSTANCE.getAutoUpdateChannel().Int() == UpdateHelper.UPDATE_CHANNEL_RELEASE && !app.exteraless.updater.GitHubUpdater.betaUpdates(), (radioButtonCell) -> {
                final long selection = app.exteraless.updater.GitHubUpdater.setUpdateChannel(UpdateHelper.UPDATE_CHANNEL_RELEASE, false);
                switchBuilder.doRadioCheck(radioButtonCell);
                AndroidUtilities.runOnUIThread(() -> {
                    switchBuilder.dismiss();
                    if (app.exteraless.updater.GitHubUpdater.isEnabledChannelSelection(selection)) {
                        if (tw.nekomimi.nekogram.helpers.remote.BaseRemoteHelper.hasMetadataChannel()) {
                            Browser.openUrl(getContext(), "tg://update");
                        } else {
                            app.exteraless.updater.GitHubUpdater.checkSelectedChannel(selection);
                        }
                    }
                }, 500);
                return Unit.INSTANCE;
            });
            switchBuilder.addRadioItem(getString(R.string.AutoCheckUpdateBeta), NaConfig.INSTANCE.getAutoUpdateChannel().Int() != UpdateHelper.UPDATE_OFF && app.exteraless.updater.GitHubUpdater.betaUpdates(), (radioButtonCell) -> {
                final long selection = app.exteraless.updater.GitHubUpdater.setUpdateChannel(UpdateHelper.UPDATE_CHANNEL_RELEASE, true);
                switchBuilder.doRadioCheck(radioButtonCell);
                AndroidUtilities.runOnUIThread(() -> {
                    switchBuilder.dismiss();
                    if (app.exteraless.updater.GitHubUpdater.isEnabledChannelSelection(selection)) {
                        if (tw.nekomimi.nekogram.helpers.remote.BaseRemoteHelper.hasMetadataChannel()) {
                            Browser.openUrl(getContext(), "tg://update");
                        } else {
                            app.exteraless.updater.GitHubUpdater.checkSelectedChannel(selection);
                        }
                    }
                }, 500);
                return Unit.INSTANCE;
            });
            showDialog(switchBuilder.create());
            return Unit.INSTANCE;
        });
        }
        builder.show();
    }

    private static void shareProfilerReport(Activity activity, File file) {
        if (activity == null || activity.isFinishing() || file == null || !file.exists()) {
            return;
        }
        ShareUtil.shareFile(activity, file);
    }

    // avatar image updater

    int avatarUploadingRequest = -1;

    @Override
    public void didUploadPhoto(final TLRPC.InputFile photo, final TLRPC.InputFile video, double videoStartTimestamp, String videoPath, TLRPC.PhotoSize bigSize, final TLRPC.PhotoSize smallSize, boolean isVideo, TLRPC.VideoSize emojiMarkup) {
        AndroidUtilities.runOnUIThread(() -> {
            if (photo != null || video != null || emojiMarkup != null) {
                if (avatar == null) {
                    return;
                }
                final TLRPC.TL_photos_uploadProfilePhoto req = new TLRPC.TL_photos_uploadProfilePhoto();
                if (photo != null) {
                    req.file = photo;
                    req.flags |= 1;
                }
                if (video != null) {
                    req.video = video;
                    req.flags |= 2;
                    req.video_start_ts = videoStartTimestamp;
                    req.flags |= 4;
                }
                if (emojiMarkup != null) {
                    req.video_emoji_markup = emojiMarkup;
                    req.flags |= 16;
                }
                avatarUploadingRequest = getConnectionsManager().sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
                    avatarUploadingRequest = -1;
                    if (error == null) {
                        TLRPC.User user = getMessagesController().getUser(getUserConfig().getClientUserId());
                        if (user == null) {
                            user = getUserConfig().getCurrentUser();
                            if (user == null) {
                                return;
                            }
                            getMessagesController().putUser(user, false);
                        } else {
                            getUserConfig().setCurrentUser(user);
                        }

                        final TLRPC.TL_photos_photo photos_photo = (TLRPC.TL_photos_photo) response;
                        final ArrayList<TLRPC.PhotoSize> sizes = photos_photo.photo.sizes;
                        final TLRPC.PhotoSize small = FileLoader.getClosestPhotoSizeWithSize(sizes, 150);
                        final TLRPC.PhotoSize big = FileLoader.getClosestPhotoSizeWithSize(sizes, 800);
                        final TLRPC.VideoSize videoSize = photos_photo.photo.video_sizes.isEmpty() ? null : FileLoader.getClosestVideoSizeWithSize(photos_photo.photo.video_sizes, 1000);
                        user.photo = new TLRPC.TL_userProfilePhoto();
                        user.photo.photo_id = photos_photo.photo.id;
                        if (small != null) {
                            user.photo.photo_small = small.location;
                        }
                        if (big != null) {
                            user.photo.photo_big = big.location;
                        }

                        if (small != null && avatar != null) {
                            final File destFile = FileLoader.getInstance(currentAccount).getPathToAttach(small, true);
                            final File src = FileLoader.getInstance(currentAccount).getPathToAttach(avatar, true);
                            src.renameTo(destFile);
                            final String oldKey = avatar.volume_id + "_" + avatar.local_id + "@90_90";
                            final String newKey = small.location.volume_id + "_" + small.location.local_id + "@90_90";
                            ImageLoader.getInstance().replaceImageInCache(oldKey, newKey, ImageLocation.getForUserOrChat(currentAccount, user, ImageLocation.TYPE_SMALL), false);
                        }

                        if (videoSize != null && videoPath != null) {
                            final File destFile = FileLoader.getInstance(currentAccount).getPathToAttach(videoSize, "mp4", true);
                            final File src = new File(videoPath);
                            src.renameTo(destFile);
                        } else if (big != null && avatarBig != null) {
                            final File destFile = FileLoader.getInstance(currentAccount).getPathToAttach(big, true);
                            final File src = FileLoader.getInstance(currentAccount).getPathToAttach(avatarBig, true);
                            src.renameTo(destFile);
                        }
                        getMessagesController().getDialogPhotos(user.id).addPhotoAtStart(((TLRPC.TL_photos_photo) response).photo);
                        final ArrayList<TLRPC.User> users = new ArrayList<>();
                        users.add(user);
                        getMessagesStorage().putUsersAndChats(users, null, false, true);
                        final TLRPC.UserFull userFull = getMessagesController().getUserFull(getUserConfig().getClientUserId());
                        if (userFull != null) {
                            userFull.profile_photo = photos_photo.photo;
                            getMessagesStorage().updateUserInfo(userFull, false);
                        }

                        setInfo(user);
                    }

                    avatar = null;
                    avatarBig = null;
                    showAvatarProgress(false, true);
                    getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_ALL);
                    getNotificationCenter().postNotificationName(NotificationCenter.mainUserInfoChanged);
                    getUserConfig().saveConfig(true);
                }));
            } else {
                avatar = smallSize.location;
                avatarBig = bigSize.location;
                avatarView.setImage(ImageLocation.getForLocal(avatar), "90_90", avatarDrawable, null);
                if (expressive != null) {
                    expressive.avatarView.setImage(ImageLocation.getForLocal(avatar), "90_90", expressive.avatarDrawable, null);
                }
                showAvatarProgress(true, false);
            }
            simpleActionBar.createMenu().requestLayout();
        });
    }

    private void showAvatarProgress(boolean show, boolean animated) {
        if (avatarProgressView == null) {
            return;
        }
        if (avatarAnimation != null) {
            avatarAnimation.cancel();
            avatarAnimation = null;
        }
        if (animated) {
            avatarAnimation = new AnimatorSet();
            if (show) {
                avatarProgressView.setVisibility(View.VISIBLE);
                avatarAnimation.playTogether(ObjectAnimator.ofFloat(avatarProgressView, View.ALPHA, 1.0f));
            } else {
                avatarAnimation.playTogether(ObjectAnimator.ofFloat(avatarProgressView, View.ALPHA, 0.0f));
            }
            avatarAnimation.setDuration(180);
            avatarAnimation.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (avatarAnimation == null || avatarProgressView == null) {
                        return;
                    }
                    if (!show) {
                        avatarProgressView.setVisibility(View.INVISIBLE);
                    }
                    avatarAnimation = null;
                }

                @Override
                public void onAnimationCancel(Animator animation) {
                    avatarAnimation = null;
                }
            });
            avatarAnimation.start();
        } else {
            if (show) {
                avatarProgressView.setAlpha(1.0f);
                avatarProgressView.setVisibility(View.VISIBLE);
            } else {
                avatarProgressView.setAlpha(0.0f);
                avatarProgressView.setVisibility(View.INVISIBLE);
            }
        }
    }

    @Override
    public void onUploadProgressChanged(float progress) {
        if (avatarProgressView == null) {
            return;
        }
        avatarProgressView.setProgress(progress);
//        avatarsViewPager.setUploadProgress(uploadingImageLocation, progress);
    }

    @Override
    public void didStartUpload(boolean fromAvatarConstructor, boolean isVideo) {
        if (avatarProgressView == null) {
            return;
        }
        avatarProgressView.setProgress(0.0f);
    }



    @Override
    public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
        if (id == ANIMATOR_ID_SEARCH_PAGE_VISIBLE) {
            checkUi_menuItems();
        }
    }

    private boolean leftButtonIsBack = true;

    private void openOwnQrCode() {
        final Bundle args = new Bundle();
        args.putLong("user_id", getUserConfig().getClientUserId());
        args.putBoolean(QrShareActivity.ARG_IMMEDIATE, true);
        presentFragment(new QrShareActivity(args));
    }

    private void checkUi_menuItems() {
        if (!hasMainTabs) {
            return;
        }
        // the main tab has no back: the left button is the QR code, turning into back while the search is open
        // (the bar swaps the icons inside the glass circle, so the title does not move)
        final boolean back = simpleActionBar.isSearchFieldVisible();
        if (back != leftButtonIsBack) {
            leftButtonIsBack = back;
            simpleActionBar.setBackButtonImageAnimated(back ? R.drawable.ic_ab_back : R.drawable.outline_header_qr_24);
            simpleActionBar.setBackButtonContentDescription(getString(back ? R.string.AccDescrGoBack : R.string.QrCode));
        }
    }


    /* Blur */

    @Override
    public GlassSourceRenderNode getGlassSource() {
        return getBaseSimpleGlass().getGlassSource();
    }

    @Override
    public GlassSourceRenderNode getFrostedGlassSource() {
        return getBaseSimpleGlass().getFrostedGlassSource();
    }

    @Override
    public void onParentScrollToTop() {
        listView.smoothScrollToPosition(0);
    }

    @Override
    public boolean isSwipeBackEnabled(MotionEvent event) {
        return (settingsAccountsMenu == null || !settingsAccountsMenu.isShown())
                && !animatorSearchPageVisible.getValue();
    }

    @Override
    public boolean canParentTabsSlide(MotionEvent ev, boolean forward) {
        return isSwipeBackEnabled(ev);
    }

    @Override
    protected boolean useFadeDrawableForActionBar() {
        return false;
    }

    @Nullable
    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return listView;
    }

    private interface ChoiceHandler {
        void onChoice(int index);
    }

    private void showChoice(String title, CharSequence[] choices, ChoiceHandler handler) {
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle(title);
        builder.setItems(choices, (dialog, index) -> {
            handler.onChoice(index);
            listView.adapter.update(true);
        });
        showDialog(builder.create());
    }
}
