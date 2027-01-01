package app.exteraless.settings;

import app.exteraless.settingslist.ExpressiveStyle;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Layout;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;
import app.exteraless.appearance.MaterialMotion;
import org.telegram.ui.Components.SizeNotifierFrameLayout;
import org.telegram.utils.glass.BaseFragmentSimpleGlass;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;

import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.settingslist.ExpressiveSettings;
import app.exteraless.appearance.HeaderPlate;
import app.exteraless.appearance.ChatHeaderUiHelper;
import app.exteraless.updater.GitHubUpdater;
import app.exteraless.updater.ChangelogSections;

/**
 * Экран «Обновление» в стиле Material 3 Expressive: карточка статуса, сведения о клиенте,
 * выбор частоты автопроверки и кнопки «Проверить» / «Скачать и установить» внизу.
 * Открывается строкой «Обновления» в настройках ({@link ExpressiveSettings}).
 */
public class MateriallessUpdateActivity extends BaseFragment {

    private static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }

    private LinearLayout content;
    private LinearLayout bottomBar;

    private FrameLayout statusCard;
    private Badge statusBadge;
    private TextView statusTitle;
    private TextView statusSub;
    private TextView statusChecked;

    private ChangelogSections notesCard;
    private TextView notesHeader;

    private final Row[] infoRows = new Row[3];
    private TextView infoHeader;

    private TextView autoHeader;
    private LinearLayout autoCard;
    private TextView autoTitle;
    private TextView autoSub;
    private final TextView[] chips = new TextView[GitHubUpdater.AUTO_HOURS.length];
    private LinearLayout betaRow;
    private TextView betaTitle;
    private TextView betaSub;
    private org.telegram.ui.Components.Switch betaSwitch;

    private TextView installButton;
    private TextView checkButton;
    private SizeNotifierFrameLayout contentView;
    private View headerBackdrop;
    private HeaderPlate bottomPlate;
    private UniversalRecyclerView listView;
    private FrameLayout contentHost;
    private int insetTop;
    private int insetBottom;

    private int downloadPercent;
    private boolean destroyed;
    private boolean checkChannelAfterDownload;
    private int lastBottomHeight = -1;
    private final Runnable updaterListener = () -> {
        if (!destroyed) {
            refresh();
            flushPendingChannelCheck();
        }
    };

    /** Верхняя панель в том же стекле, что у экрана настроек: кнопка-пилюля и надпись по центру. */
    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    protected boolean useFadeDrawableForActionBar() {
        return false;
    }

    /** Стекло панели и подложки снимает содержимое именно этого списка (как на экране настроек). */
    @Nullable
    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return listView;
    }

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        lastBottomHeight = -1;
        lastListPad = Integer.MIN_VALUE;

        contentView = new SizeNotifierFrameLayout(context) {
            @Override
            protected void dispatchDraw(Canvas canvas) {
                watchListPadding();
                super.dispatchDraw(canvas);
                glassEngine.invalidate();
            }

            @Override
            public void updateColors() {
                try {
                    super.updateColors();
                    refresh();
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
        };
        fragmentView = contentView;

        simpleActionBar.setBackButtonImage(R.drawable.ic_ab_back);
        simpleActionBar.setSettingsTitlePlate(true);
        simpleActionBar.setTitle(tr("Обновление", "Update"));
        simpleActionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });
        simpleActionBar.setBackground(null);
        simpleActionBar.setTitlesAlpha(1f);
        simpleActionBar.setSolidButtons(true);

        final LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setClipChildren(false);
        contentView.addView(page, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL));

        listView = new UniversalRecyclerView(this, this::fillItems, null, null) {
            @Override
            protected boolean allowSelectChildAtPosition(View child) {
                // All cards share a single recycler host for the glass header.
                // Pressing that host propagates pressed state to every passive
                // descendant. Let only the touched card/control own the press.
                return false;
            }
        };
        listView.setCaptureSectionsDecoratorAllowed(true);
        listView.adapter.setApplyBackground(false);
        listView.setSections();
        listView.setSectionsDrawBackground(true);
        BaseFragmentSimpleGlass.setListViewParams(listView, 0, 0, dp(12), 0);
        listView.setClipToPadding(false);
        page.addView(listView, ll(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f, 0, 0, 0, 0));

        // всё содержимое экрана одним элементом списка: список нужен стеклу панели, чтобы размывать то, что под ней
        contentHost = new FrameLayout(context);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(8), dp(12), dp(12));
        contentHost.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // подложка и панель поверх списка, как на экране настроек
        final org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory plateFactory =
                app.exteraless.appearance.PlateStyle.factory(getBaseSimpleGlass().frostedFactory, getBaseSimpleGlass().factory);
        headerBackdrop = new View(context);
        headerBackdrop.setBackground(getBaseSimpleGlass().createHeaderContinuation(headerBackdrop, dp(24)));
        contentView.addView(headerBackdrop, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 0, Gravity.TOP));
        contentView.addView(simpleActionBar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.FILL_HORIZONTAL | Gravity.TOP));

        // ------------------------------------------------------------ карточка статуса
        statusCard = new FrameLayout(context);
        MaterialMotion.pressCard(statusCard, true);
        content.addView(statusCard, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));
        final LinearLayout statusColumn = new LinearLayout(context);
        statusColumn.setOrientation(LinearLayout.HORIZONTAL);
        statusColumn.setGravity(Gravity.CENTER_VERTICAL);
        statusColumn.setPadding(dp(22), dp(22), dp(22), dp(22));
        statusCard.addView(statusColumn, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        statusBadge = new Badge(context, true);
        statusColumn.addView(statusBadge.view, ll(dp(72), dp(72), 0, 0, 0, dp(18), 0));
        final LinearLayout statusText = new LinearLayout(context);
        statusText.setOrientation(LinearLayout.VERTICAL);
        statusColumn.addView(statusText, ll(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, 0, 0, 0, 0));
        statusTitle = addStatusTitle(context, statusText);
        statusSub = text(context, 15, false, 3);
        statusSub.setLines(3);
        statusSub.setGravity(Gravity.TOP | Gravity.START);
        statusText.addView(statusSub, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(4), 0, 0));
        statusChecked = text(context, 13, false, 2);
        statusChecked.setLines(2);
        statusChecked.setGravity(Gravity.TOP | Gravity.START);
        statusText.addView(statusChecked, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(4), 0, 0));

        // ------------------------------------------------------------ что нового (только при новом релизе)
        notesHeader = header(context, tr("Что нового", "What’s new"));
        content.addView(notesHeader, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, dp(14), dp(22), 0, dp(8)));
        notesCard = new ChangelogSections(context);
        content.addView(notesCard, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));

        // ------------------------------------------------------------ о клиенте
        infoHeader = header(context, tr("О клиенте", "About the client"));
        content.addView(infoHeader, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, dp(14), dp(22), 0, dp(8)));
        infoRows[0] = new Row(context, tr("Версия клиента", "Client version"), null, true);
        infoRows[1] = new Row(context, tr("Версия API", "API version"), tr("Слой Telegram API", "Telegram API layer"), false);
        infoRows[2] = new Row(context, tr("Номер сборки", "Build number"), null, false);
        for (int i = 0; i < infoRows.length; i++) {
            infoRows[i].badge.shapeSeed = new int[]{15, 18, 5}[i];
            content.addView(infoRows[i].view, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, i == 0 ? 0 : dp(2), 0, 0));
        }
        infoRows[0].value.setText(BuildVars.displayVersion());
        infoRows[1].value.setText(String.valueOf(TLRPC.LAYER));
        infoRows[2].value.setText(buildNumber(context));

        // ------------------------------------------------------------ автопроверка
        autoHeader = header(context, tr("Автопроверка", "Auto-check"));
        content.addView(autoHeader, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, dp(14), dp(22), 0, dp(8)));
        autoCard = new LinearLayout(context);
        MaterialMotion.pressCard(autoCard, true);
        autoCard.setOrientation(LinearLayout.VERTICAL);
        autoCard.setPadding(dp(20), dp(16), dp(20), dp(18));
        autoTitle = text(context, 17, true, 3);
        autoTitle.setText(tr("Как часто проверять", "How often to check"));
        autoCard.addView(autoTitle, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));
        autoSub = text(context, 14, false, 3);
        autoCard.addView(autoSub, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(2), 0, 0));
        final AutoCheckChips chipRow = new AutoCheckChips(context);
        chipRow.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        autoCard.addView(chipRow, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(14), 0, 0));
        for (int i = 0; i < chips.length; i++) {
            final int hours = GitHubUpdater.AUTO_HOURS[i];
            final TextView chip = text(context, 15, true, 2);
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(dp(48));
            chip.setMaxLines(Integer.MAX_VALUE);
            chip.setEllipsize(null);
            chip.setPadding(dp(3), dp(4), dp(3), dp(4));
            chip.setText(hours == 0 ? tr("Выкл", "Off") : hours == 24 ? tr("Сутки", "Day") : hours + tr(" ч", " h"));
            chip.setOnClickListener(v -> {
                GitHubUpdater.setAutoHours(hours);
                refresh();
            });
            MaterialMotion.pressCard(chip, false);
            chip.setContentDescription(hours == 0 ? tr("Автопроверка выключена", "Automatic checks off")
                    : hours == 24 ? tr("Раз в сутки", "Every day") : hours + tr(" ч", " h"));
            chips[i] = chip;
            chipRow.addView(chip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        betaRow = new LinearLayout(context) {
            @Override
            public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                info.setClassName("android.widget.Switch");
                info.setCheckable(true);
                info.setChecked(GitHubUpdater.betaUpdates());
            }
        };
        betaRow.setOrientation(LinearLayout.HORIZONTAL);
        betaRow.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        betaRow.setBaselineAligned(false);
        betaRow.setGravity(Gravity.CENTER_VERTICAL);
        betaRow.setClipChildren(false);
        betaRow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        betaRow.setPadding(0, dp(14), 0, 0);
        MaterialMotion.pressCard(betaRow, false);
        betaRow.setClickable(true);
        betaRow.setFocusable(true);
        betaTitle = text(context, 16, true, 2);
        betaTitle.setText(tr("Получать бета-обновления", "Get beta updates"));
        betaSub = text(context, 13, false, 6);
        betaSub.setGravity(Gravity.TOP | Gravity.START);
        final LinearLayout betaCopy = new LinearLayout(context);
        betaCopy.setOrientation(LinearLayout.VERTICAL);
        betaCopy.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        betaCopy.addView(betaTitle, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));
        FrameLayout betaSubtitleSlot = new FrameLayout(context);
        for (boolean enabled : new boolean[]{false, true}) {
            TextView reserve = text(context, 13, false, 6);
            reserve.setText(betaDescription(enabled));
            reserve.setVisibility(View.INVISIBLE);
            betaSubtitleSlot.addView(reserve, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        betaSubtitleSlot.addView(betaSub, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        betaCopy.addView(betaSubtitleSlot, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(2), 0, 0));
        betaRow.addView(betaCopy, ll(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, 0, 0, dp(8), 0));
        betaSwitch = new org.telegram.ui.Components.Switch(context, getResourceProvider());
        // Match ExpressivePreference: the selected switch style can draw beyond
        // its measured width, so it needs the same protected start/end margins.
        betaSwitch.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked,
                Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
        betaSwitch.setCheckedImmediately(GitHubUpdater.betaUpdates());
        betaSwitch.setClickable(false);
        betaSwitch.setFocusable(false);
        betaSwitch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        betaRow.addView(betaSwitch, ll(dp(37), dp(36), 0, dp(8), 0, dp(7), 0));
        betaRow.setOnClickListener(v -> {
            GitHubUpdater.setBetaUpdates(!GitHubUpdater.betaUpdates());
            refresh();
            requestCheckAfterChannelSelection();
        });
        autoCard.addView(betaRow, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));
        content.addView(autoCard, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));

        // ------------------------------------------------------------ кнопки внизу
        bottomPlate = new HeaderPlate(context, plateFactory);
        bottomPlate.setRoundedTop(true);
        bottomPlate.setFillAlpha(0.88f);
        contentView.addView(bottomPlate, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 0, Gravity.BOTTOM));
        bottomBar = new LinearLayout(context);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        contentView.addView(bottomBar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));
        bottomBar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            final int height = b - t;
            if (height != lastBottomHeight) {
                lastBottomHeight = height;
                updateBottomPanel(height);
            }
        });

        installButton = button(context);
        installButton.setOnClickListener(v -> onInstallClick());
        bottomBar.addView(installButton, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));
        checkButton = button(context);
        checkButton.setOnClickListener(v -> onCheckClick());
        bottomBar.addView(checkButton, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(8), 0, 0));

        insetTop = mSystemInsets.top;
        insetBottom = mSystemInsets.bottom;
        applyInsets();
        ViewCompat.setOnApplyWindowInsetsListener(contentView, this::onApplyWindowInsets);
        refresh();
        return fragmentView;
    }

    @Override
    protected void onViewCreated(View view) {
        super.onViewCreated(view);
        // BaseFragment installs glass and resets list padding after createView returns.
        applyInsets();
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        insetTop = top;
        insetBottom = bottom;
        if (bottomBar != null) {
            applyInsets();
        }
    }

    private WindowInsetsCompat onApplyWindowInsets(@NonNull View v, @NonNull WindowInsetsCompat insets) {
        final Insets systemInsets = AndroidUtilities.getDefaultWindowInsets(insets, false);
        insetTop = systemInsets.top;
        insetBottom = systemInsets.bottom;
        applyInsets();
        return WindowInsetsCompat.CONSUMED;
    }

    /** Подложка закрывает статус-бар и панель; список начинается под ней, кнопки не уходят под жесты. */
    private int lastListPad = Integer.MIN_VALUE;

    /** Отступ списка меняется и без нас (стекло панели): пересчитываем место под подложкой и возвращаем начало списка. */
    private void watchListPadding() {
        if (listView == null || content == null || destroyed) {
            return;
        }
        final int pad = listView.getPaddingTop() + listTopMargin();
        if (pad == lastListPad) {
            return;
        }
        lastListPad = pad;
        listView.post(() -> {
            if (!destroyed && listView.adapter != null) {
                updateContentPadding();
                if (!listView.canScrollVertically(-1)) {
                    snapListToTop();
                }
            }
        });
    }

    private void snapListToTop() {
        final androidx.recyclerview.widget.RecyclerView.LayoutManager manager = listView.getLayoutManager();
        if (manager instanceof androidx.recyclerview.widget.LinearLayoutManager) {
            ((androidx.recyclerview.widget.LinearLayoutManager) manager).scrollToPositionWithOffset(0, 0);
        }
    }

    private void applyInsets() {
        if (headerBackdrop == null) {
            return;
        }
        final int headerHeight = plateBottomPx() + dp(24);
        final ViewGroup.LayoutParams params = headerBackdrop.getLayoutParams();
        if (params.height != headerHeight) {
            params.height = headerHeight;
            headerBackdrop.setLayoutParams(params);
        }
        final int edge = ChatHeaderUiHelper.getInputEdgeMargin();
        bottomBar.setPadding(edge, edge, edge, insetBottom + edge);
        updateListInsets();
        updateContentPadding();
        if (listView.adapter != null && listView.adapter.getItemCount() == 0) {
            listView.adapter.update(false);
        }
    }

    private int plateBottomPx() {
        return insetTop + (ActionBar.getCurrentActionBarHeight() + dp(46)) / 2
                + ChatHeaderUiHelper.getEdgeMargin();
    }

    private int listTopMargin() {
        final ViewGroup.LayoutParams params = listView.getLayoutParams();
        return params instanceof ViewGroup.MarginLayoutParams ? ((ViewGroup.MarginLayoutParams) params).topMargin : 0;
    }

    private void updateListInsets() {
        final int bottom = Math.max(0, bottomBar.getMeasuredHeight() - insetBottom);
        BaseFragmentSimpleGlass.setListViewParams(listView, insetTop, insetBottom, 0, bottom + dp(12));
    }

    private void updateContentPadding() {
        final int top = Math.max(0, plateBottomPx() + dp(12) - listTopMargin() - listView.getPaddingTop());
        if (content.getPaddingTop() != top) {
            content.setPadding(dp(12), top, dp(12), dp(12));
        }
    }

    private void updateBottomPanel(int height) {
        final ViewGroup.LayoutParams params = bottomPlate.getLayoutParams();
        if (params.height != height) {
            params.height = height;
            bottomPlate.setLayoutParams(params);
        }
        bottomPlate.setPlateBottom(height);
        updateListInsets();
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public boolean drawEdgeNavigationBar() {
        return false;
    }

    // ---------------------------------------------------------------- действия
    private void requestCheckAfterChannelSelection() {
        if (GitHubUpdater.isDownloading()) {
            checkChannelAfterDownload = true;
            GitHubUpdater.cancelDownload();
            return;
        }
        checkChannelAfterDownload = false;
        if (!GitHubUpdater.isChecking()) {
            GitHubUpdater.checkNow(() -> {
                if (!destroyed) refresh();
            });
            refresh();
        }
    }

    private void flushPendingChannelCheck() {
        if (checkChannelAfterDownload && !GitHubUpdater.isDownloading()) {
            requestCheckAfterChannelSelection();
        }
    }

    private void onCheckClick() {
        if (GitHubUpdater.isChecking() || GitHubUpdater.isDownloading()) {
            return;
        }
        GitHubUpdater.checkNow(() -> {
            if (!destroyed) {
                refresh();
            }
        });
        refresh();
    }

    private void onInstallClick() {
        if (GitHubUpdater.isDownloading()) {
            GitHubUpdater.cancelDownload();
            return;
        }
        final GitHubUpdater.Release release = GitHubUpdater.available();
        final Activity activity = getParentActivity();
        if (activity == null || release == null) {
            return;
        }
        GitHubUpdater.download(activity, release, new GitHubUpdater.DownloadListener() {
            @Override
            public void onProgress(long done, long total) {
            }

            @Override
            public void onFinished(boolean success, boolean canceled) {
            }
        });
        refresh();
    }

    // ---------------------------------------------------------------- состояние
    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        // адаптер заполняется уже в конструкторе списка, когда поля ещё не созданы: тогда ничего не добавляем
        if (listView == null || content == null || contentHost == null) {
            return;
        }
        // верхний отступ: содержимое начинается сразу под подложкой, что бы ни добавил список сверху
        updateContentPadding();
        // Let Android remeasure this row when notes or the download state change.
        items.add(UItem.asCustomShadow(contentHost, LayoutHelper.WRAP_CONTENT));
    }

    private void refresh() {
        if (content == null) {
            return;
        }
        final boolean checking = GitHubUpdater.isChecking();
        final boolean downloading = GitHubUpdater.isDownloading();
        final GitHubUpdater.Release release = GitHubUpdater.available();
        final boolean failed = GitHubUpdater.lastCheckFailed();
        downloadPercent = GitHubUpdater.downloadPercent();
        final String current = BuildVars.displayVersion();
        final boolean dark = Theme.isCurrentThemeDark();

        final int bg = getThemedColor(Theme.key_windowBackgroundGray);
        final int surface = getThemedColor(Theme.key_windowBackgroundWhite);
        final int text = getThemedColor(Theme.key_windowBackgroundWhiteBlackText);
        final int textVar = getThemedColor(Theme.key_windowBackgroundWhiteGrayText);
        final int primary = getThemedColor(Theme.getActiveTheme().isMonetNight()
                ? Theme.key_featuredStickers_unread : Theme.key_featuredStickers_addButton);
        final int tertiary = rotate(primary, 55f);
        final int accent = release != null ? tertiary : primary;

        contentView.setBackgroundColor(bg);
        headerBackdrop.invalidate();
        bottomPlate.updateColors();

        // карточка статуса
        final int heroBg = blend(bg, accent, dark ? 0.45f : 0.22f);
        final int onHero = on(heroBg);
        statusCard.setBackground(round(heroBg, 32));
        statusTitle.setTextColor(onHero);
        statusSub.setTextColor(blend(onHero, heroBg, 0.22f));
        statusChecked.setTextColor(blend(onHero, heroBg, 0.40f));
        final int badgeColor = dark ? blend(heroBg, 0xFFFFFFFF, 0.45f) : accent;
        statusBadge.setColors(badgeColor, on(badgeColor));

        if (downloading) {
            statusBadge.setIcon(R.drawable.msg_download);
            statusTitle.setText(tr("Загрузка обновления", "Downloading update"));
            statusSub.setText(release != null ? release.displayVersion() + " · " + downloadPercent + "%" : downloadPercent + "%");
        } else if (checking) {
            statusBadge.setIcon(R.drawable.msg_info);
            statusTitle.setText(checkingTitle());
            statusSub.setText(tr("Сейчас установлена ", "Currently installed ") + current);
        } else if (failed) {
            statusBadge.setIcon(R.drawable.msg_info);
            statusTitle.setText(tr("Не удалось проверить", "Couldn’t check"));
            statusSub.setText(TextUtils.isEmpty(GitHubUpdater.problem())
                    ? tr("Проверьте подключение и повторите", "Check your connection and try again")
                    : GitHubUpdater.problem());
        } else if (release != null) {
            statusBadge.setIcon(R.drawable.msg_download);
            statusTitle.setText(tr("Доступна версия ", "Version ") + release.displayVersion() + tr("", " available"));
            final String size = release.apkSize > 0 ? " · " + AndroidUtilities.formatFileSize(release.apkSize) : "";
            statusSub.setText(tr("Сейчас установлена ", "Currently installed ") + current + size);
        } else if (!TextUtils.isEmpty(GitHubUpdater.problem())) {
            statusBadge.setIcon(R.drawable.msg_info);
            statusTitle.setText(tr("Обновление недоступно", "Update unavailable"));
            statusSub.setText(GitHubUpdater.problem());
        } else if (!GitHubUpdater.hasChecked()) {
            statusBadge.setIcon(R.drawable.msg_info);
            statusTitle.setText(tr("Проверить обновления", "Check for updates"));
            statusSub.setText(tr("Сейчас установлена ", "Currently installed ") + current);
        } else {
            statusBadge.setCheck();
            statusTitle.setText(currentTitle());
            statusSub.setText(tr("Сейчас установлена ", "Currently installed ") + current);
        }
        final long last = GitHubUpdater.lastCheck();
        statusChecked.setVisibility(last > 0 ? View.VISIBLE : View.INVISIBLE);
        statusChecked.setText(tr("Проверено: ", "Checked: ")
                + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(last > 0 ? new Date(last) : new Date()));

        // что нового
        final boolean showNotes = release != null && !TextUtils.isEmpty(release.notes());
        notesHeader.setVisibility(showNotes ? View.VISIBLE : View.GONE);
        notesCard.setVisibility(showNotes ? View.VISIBLE : View.GONE);
        if (showNotes) {
            notesCard.update(release.displayVersion(), release.notes(), release.localizedRevisionNotes(), getResourceProvider());
        }

        final int headerColor = blend(textVar, primary, dark ? 0.55f : 0.35f);
        notesHeader.setTextColor(headerColor);
        infoHeader.setTextColor(headerColor);
        autoHeader.setTextColor(headerColor);

        // строки «О клиенте»
        final int valueColor = dark ? blend(primary, 0xFFFFFFFF, 0.45f) : primary;
        final ExpressiveStyle palette = new ExpressiveStyle(getResourceProvider());
        for (int i = 0; i < infoRows.length; i++) {
            final int c = palette.settingsAccent(infoRows[i].badge.currentIcon);
            infoRows[i].view.setBackground(ExpressiveStyle.shape(surface, i == 0 ? 24 : 6, i == infoRows.length - 1 ? 24 : 6));
            infoRows[i].badge.setColors(c, on(c));
            infoRows[i].title.setTextColor(text);
            infoRows[i].sub.setTextColor(textVar);
            infoRows[i].value.setTextColor(valueColor);
            infoRows[i].value.setBackground(round(blend(surface, text, .10f), 18));
        }

        // автопроверка
        autoCard.setBackground(round(surface, 24));
        autoTitle.setTextColor(text);
        autoSub.setTextColor(textVar);
        final int hours = GitHubUpdater.autoHours();
        autoSub.setText(hours == 0
                ? tr("Только по кнопке «Проверить»", "Only when you tap “Check”")
                : tr("Проверка при запуске раз в ", "Checked on launch every ") + hours + tr(" ч", " h"));
        final int chipOn = dark ? blend(primary, 0xFFFFFFFF, 0.35f) : primary;
        final int chipOff = blend(surface, text, 0.08f);
        for (int i = 0; i < chips.length; i++) {
            final boolean selected = GitHubUpdater.AUTO_HOURS[i] == hours;
            chips[i].setBackground(round(selected ? chipOn : chipOff, 22));
            chips[i].setTextColor(selected ? on(chipOn) : text);
            chips[i].setSelected(selected);
        }
        final boolean betaEnabled = GitHubUpdater.betaUpdates();
        betaTitle.setTextColor(text);
        betaSub.setTextColor(textVar);
        betaSub.setText(betaDescription(betaEnabled));
        betaSwitch.setChecked(betaEnabled, betaSwitch.isAttachedToWindow() && app.exteraless.appearance.MaterialMotion.enabled());
        betaSwitch.invalidate(); // theme/style can change while the checked state stays the same
        betaRow.setContentDescription(tr("Получать бета-обновления", "Get beta updates") + ", "
                + betaSub.getText());

        // кнопки
        final int buttonMain = dark ? blend(primary, 0xFFFFFFFF, 0.28f) : primary;
        final int buttonTonal = blend(surface, primary, dark ? 0.35f : 0.18f);
        final boolean canInstall = release != null || downloading;
        installButton.setVisibility(canInstall ? View.VISIBLE : View.GONE);
        if (downloading) {
            installButton.setText(tr("Отменить загрузку · ", "Cancel download · ") + downloadPercent + "%");
        } else if (release != null) {
            installButton.setText(tr("Скачать и установить", "Download and install"));
        }
        styleButton(installButton, buttonMain, on(buttonMain), true);

        checkButton.setText(checking ? tr("Проверка…", "Checking…") : tr("Проверить", "Check"));
        checkButton.setVisibility(downloading ? View.GONE : View.VISIBLE);
        // без новой версии «Проверить» главная кнопка внизу, при новой версии — второстепенная
        final int checkBg = canInstall ? buttonTonal : buttonMain;
        styleButton(checkButton, checkBg, canInstall ? text : on(buttonMain), !(checking || downloading));
        checkButton.setAlpha(1f);
        final LinearLayout.LayoutParams checkParams = (LinearLayout.LayoutParams) checkButton.getLayoutParams();
        final int checkGap = canInstall ? dp(8) : 0;
        if (checkParams.topMargin != checkGap) {
            checkParams.topMargin = checkGap;
            checkButton.setLayoutParams(checkParams);
        }

        // Natural measurement follows changed text without rebinding or resetting the scroll position.
        content.requestLayout();
        if (listView != null && listView.adapter != null && listView.adapter.getItemCount() == 0) {
            listView.adapter.update(false);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        GitHubUpdater.addListener(updaterListener);
        refresh();
        flushPendingChannelCheck();
    }

    @Override
    public void onPause() {
        GitHubUpdater.removeListener(updaterListener);
        super.onPause();
    }

    @Override
    public void onFragmentDestroy() {
        destroyed = true;
        GitHubUpdater.removeListener(updaterListener);
        super.onFragmentDestroy();
    }

    /** Номер сборки: versionCode установленного приложения. */
    private static String buildNumber(Context context) {
        try {
            final android.content.pm.PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            final long code = android.os.Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            return String.valueOf(code);
        } catch (Throwable e) {
            return "—";
        }
    }

    // Keep the existing chip views and their focus/actions when the available width changes.
    private static final class AutoCheckChips extends FrameLayout {
        private int rows;

        AutoCheckChips(Context context) {
            super(context);
        }

        private int rowSize(int row, int count) {
            return count / rows + (row < count % rows ? 1 : 0);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            final int count = getChildCount(), gap = dp(6), minSize = dp(48);
            final int horizontalPadding = getPaddingLeft() + getPaddingRight();
            int required = minSize;
            for (int i = 0; i < count; i++) {
                TextView chip = (TextView) getChildAt(i);
                required = Math.max(required, (int) Math.ceil(Layout.getDesiredWidth(chip.getText(), chip.getPaint()))
                        + chip.getCompoundPaddingLeft() + chip.getCompoundPaddingRight());
            }
            int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                    ? horizontalPadding + count * required + Math.max(0, count - 1) * gap : MeasureSpec.getSize(widthSpec);
            int available = Math.max(0, width - horizontalPadding);
            int columns = Math.max(1, (available + gap) / (required + gap));
            // Balance the rows (e.g. 3+2 rather than 4+1), while preserving a single row when it fits.
            rows = (count + columns - 1) / columns;
            int height = getPaddingTop() + getPaddingBottom();
            int start = 0;
            for (int row = 0; row < rows; row++) {
                int size = rowSize(row, count);
                int space = Math.max(0, available - (size - 1) * gap);
                int rowHeight = minSize;
                for (int i = 0; i < size; i++) {
                    View chip = getChildAt(start + i);
                    int cellWidth = space / size + (i < space % size ? 1 : 0);
                    chip.measure(MeasureSpec.makeMeasureSpec(cellWidth, MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                    rowHeight = Math.max(rowHeight, chip.getMeasuredHeight());
                }
                for (int i = 0; i < size; i++) {
                    View chip = getChildAt(start + i);
                    if (chip.getMeasuredHeight() != rowHeight) {
                        chip.measure(MeasureSpec.makeMeasureSpec(chip.getMeasuredWidth(), MeasureSpec.EXACTLY),
                                MeasureSpec.makeMeasureSpec(rowHeight, MeasureSpec.EXACTLY));
                    }
                }
                height += rowHeight + (row == 0 ? 0 : gap);
                start += size;
            }
            setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(height, heightSpec));
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            int start = 0, y = getPaddingTop(), gap = dp(6);
            for (int row = 0; row < rows; row++) {
                int size = rowSize(row, getChildCount());
                int x = rtl ? getWidth() - getPaddingRight() : getPaddingLeft();
                int rowHeight = getChildAt(start).getMeasuredHeight();
                for (int i = 0; i < size; i++) {
                    View chip = getChildAt(start + i);
                    int width = chip.getMeasuredWidth();
                    int childLeft = rtl ? x - width : x;
                    chip.layout(childLeft, y, childLeft + width, y + rowHeight);
                    x += rtl ? -width - gap : width + gap;
                }
                y += rowHeight + gap;
                start += size;
            }
        }
    }

    // ---------------------------------------------------------------- виджеты
    private TextView header(Context context, CharSequence title) {
        final TextView view = text(context, 14, true, 1);
        view.setText(title);
        return view;
    }

    private TextView button(Context context) {
        final TextView view = text(context, 18, true, 1);
        view.setGravity(Gravity.CENTER);
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(android.widget.Button.class.getName());
            }
        });
        view.setMaxLines(2);
        view.setMinHeight(dp(56));
        view.setPadding(dp(16), dp(12), dp(16), dp(12));
        MaterialMotion.pressCard(view, false);
        return view;
    }

    private void styleButton(TextView view, int bg, int fg, boolean enabled) {
        view.setBackground(round(bg, 28));
        view.setTextColor(fg);
        view.setEnabled(enabled);
        view.setFocusable(true);
    }

    private final class Row {
        final LinearLayout view;
        final Badge badge;
        final TextView title;
        final TextView sub;
        final TextView value;

        Row(Context context, String name, String subtitle, boolean fullValue) {
            view = new LinearLayout(context);
            MaterialMotion.pressCard(view, true);
            view.setOrientation(LinearLayout.HORIZONTAL);
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(dp(14), dp(14), dp(18), dp(14));
            badge = new Badge(context);
            badge.setIcon(R.drawable.msg_info);
            view.addView(badge.view, ll(dp(48), dp(48), 0, 0, 0, dp(16), 0));
            final LinearLayout column = new LinearLayout(context);
            column.setOrientation(LinearLayout.VERTICAL);
            view.addView(column, ll(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, 0, 0, 0, 0));
            title = text(context, 17, true, 3);
            title.setText(name);
            column.addView(title, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0, 0));
            sub = text(context, 14, false, 3);
            if (subtitle != null) {
                sub.setText(subtitle);
            } else {
                sub.setVisibility(View.GONE);
            }
            column.addView(sub, ll(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(2), 0, 0));
            value = text(context, 16, true, fullValue ? Integer.MAX_VALUE : 1);
            value.setGravity(fullValue ? Gravity.START : Gravity.CENTER);
            value.setPadding(dp(10), dp(5), dp(10), dp(5));
            if (fullValue) {
                value.setEllipsize(null);
                column.addView(value, ll(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, dp(6), 0, 0));
            } else {
                value.setMaxWidth(dp(104));
                view.addView(value, ll(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, dp(6), 0, 0, 0));
            }
        }
    }

    /** Значок в «печеньке»: иконка или галочка по центру. */
    private final class Badge {
        final FrameLayout view;

        final ImageView icon;
        private final CheckDrawable symbol = new CheckDrawable();
        private int currentIcon = -1;
        private int shapeSeed;

        Badge(Context context) { this(context, false); }

        Badge(Context context, boolean hero) {
            view = hero ? new app.exteraless.settingslist.MorphingBadgeView(context) : new FrameLayout(context);
            if (!hero) view.setDuplicateParentStateEnabled(true);
            icon = new ImageView(context);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            view.addView(icon, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        }

        void setIcon(int res) {
            if (this == statusBadge && res == R.drawable.msg_info) {
                setSymbol(true);
                return;
            }
            if (currentIcon == res) return;
            currentIcon = res;
            int pad = dp(this == statusBadge ? 16 : 10);
            icon.setPadding(pad, pad, pad, pad);
            icon.setImageResource(res);
        }

        void setCheck() {
            setSymbol(false);
        }

        void setSymbol(boolean info) {
            int next = info ? R.drawable.msg_info : 0;
            if (currentIcon == next) return;
            boolean animate = icon.getDrawable() == symbol && view.isShown()
                    && app.exteraless.appearance.MaterialMotion.enabled();
            currentIcon = next;
            icon.setPadding(0, 0, 0, 0);
            icon.setImageDrawable(symbol);
            symbol.change(info, animate);
        }

        void setColors(int background, int iconColor) {
            if (view instanceof app.exteraless.settingslist.MorphingBadgeView morph) {
                morph.setColor(background);
            } else {
                view.setBackground(ExpressiveStyle.settingsBadge(shapeSeed, background));
            }
            icon.setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN));
        }
    }

    private static final class CheckDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private float progress;
        private android.animation.ValueAnimator animator;

        void change(boolean info, boolean animate) {
            if (animator != null) animator.cancel();
            float target = info ? 1f : 0f;
            if (!animate) {
                progress = target;
                invalidateSelf();
                return;
            }
            animator = android.animation.ValueAnimator.ofFloat(progress, target);
            animator.setDuration(260);
            animator.addUpdateListener(a -> {
                progress = (float) a.getAnimatedValue();
                invalidateSelf();
            });
            animator.start();
        }

        CheckDrawable() {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(0xFFFFFFFF);
        }

        private void buildSymbol(Rect b) {
            final float w = b.width();
            final float h = b.height();
            paint.setStrokeWidth(Math.min(w, h) * 0.09f);
            path.reset();
            path.moveTo(b.left + w * (.28f + .22f * progress), b.top + h * (.52f + .16f * progress));
            path.lineTo(b.left + w * (.44f + .06f * progress), b.top + h * .68f);
            path.lineTo(b.left + w * (.73f - .23f * progress), b.top + h * (.34f + .13f * progress));
        }

        @Override
        public int getIntrinsicWidth() {
            return dp(72);
        }

        @Override
        public int getIntrinsicHeight() {
            return dp(72);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            buildSymbol(b);
            canvas.drawPath(path, paint);
            if (progress > 0f) {
                paint.setStrokeWidth(b.width() * .09f * progress);
                canvas.drawPoint(b.exactCenterX(), b.top + b.height() * .31f, paint);
            }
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

    // ---------------------------------------------------------------- утилиты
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
        final GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private static int dp(float value) {
        return AndroidUtilities.dp(value);
    }

    private static LinearLayout.LayoutParams ll(int w, int h, float weight, int l, int t, int r, int b) {
        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h, weight);
        lp.setMargins(l, t, r, b);
        lp.setMarginStart(l);
        lp.setMarginEnd(r);
        return lp;
    }

    private static String betaDescription(boolean enabled) {
        return enabled ? tr("Стабильные и бета-релизы (pre-release)", "Stable and beta releases (pre-release)")
                : tr("Только стабильные релизы", "Stable releases only");
    }

    private static String currentTitle() {
        return tr("Установлена последняя версия", "You’re on the latest version");
    }

    private static String checkingTitle() {
        return tr("Проверяем обновления…", "Checking for updates…");
    }

    private static TextView addStatusTitle(Context context, LinearLayout column) {
        // Every updater state shares the same line budget, including errors and version names.
        TextView title = text(context, 24, true, 3);
        title.setLines(3);
        title.setGravity(Gravity.TOP | Gravity.START);
        column.addView(title, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        return title;
    }

    private static TextView text(Context context, float sp, boolean bold, int lines) {
        final TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTypeface(bold ? AndroidUtilities.bold() : AndroidUtilities.regular());
        view.setMaxLines(lines);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        return view;
    }
}
