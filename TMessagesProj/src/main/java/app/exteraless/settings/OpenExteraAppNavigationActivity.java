package app.exteraless.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.appearance.AvatarCornersSeekBar;
import app.exteraless.drawer.MainMenuHelper;
import app.exteraless.drawer.MainMenuItem;
import app.exteraless.drawer.MainMenuLayout;
import app.exteraless.drawer.MainMenuReorder;
import app.exteraless.settings.utils.SettingsRowMenu;
import app.exteraless.utils.UtilsConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.MainTabsLayout;

import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.config.ConfigItem;
import tw.nekomimi.nekogram.helpers.SettingsHelper;
import xyz.nextalone.nagram.NaConfig;

/**
 * Экран «App Navigation».
 *
 * Собран на {@link UniversalRecyclerView}, а не на {@code BaseNekoSettingsActivity}:
 * только здесь есть перетаскивание строк, без которого редактор порядка пунктов
 * бокового меню не собрать.
 *
 * Режим нижней панели трёхпозиционный, как в exteraGram: «Показать», «Скрыть»,
 * «Плавающая». Хранит его {@link MainTabsLayout}.
 */
public class OpenExteraAppNavigationActivity extends BaseFragment {

    // id строк-настроек. Отрицательные, чтобы не пересечься с id пунктов меню,
    // которые совпадают с id самих MainMenuItem.
    private static final int ID_TABLET_MODE = -101;
    private static final int ID_BACK_ANIMATION = -102;
    private static final int ID_BOTTOM_NAVIGATION_BAR = -106;
    private static final int ID_PREDICTIVE_INTENSITY = -103;
    private static final int ID_DRAWER = -104;
    private static final int ID_IMMERSIVE = -105;
    private static final int ID_HIDE_TAB_TITLES = -107;
    private static final int ID_HIDE_CONTACTS_TAB = -108;
    private static final int ID_HIDE_CALLS_TAB = -109;
    private static final int ID_HIDE_PROFILE_TAB = -110;
    private static final int ID_ALWAYS_DOWNLOADS = -111;

    /** Кнопка «добавить разделитель». */
    private static final int ID_ADD_DIVIDER = -200;

    /**
     * Разделителей в списке может быть несколько, а id у них общий (-1), поэтому адаптеру
     * нужны различимые: раздаём стабильные id от -2000 вниз.
     */
    private static final int DIVIDER_ID_BASE = MainMenuReorder.DIVIDER_ID_BASE;

    private UniversalRecyclerView listView;
    private final app.exteraless.settings.utils.SettingsRowScroll.Route linkedRow
            = new app.exteraless.settings.utils.SettingsRowScroll.Route(this, () -> listView, () -> inTransitionAnimation, () -> isFinished || isFinishing());

    @Override public void onResume() { super.onResume(); linkedRow.resume(); }
    @Override public void onPause() { if (!isPaused()) linkedRow.cancel(); super.onPause(); }
    @Override public void clearViews() { linkedRow.cancel(); super.clearViews(); }
    @Override public void onFragmentDestroy() { linkedRow.cancel(); super.onFragmentDestroy(); }
    @Override public void onTransitionAnimationEnd(boolean open, boolean backward) {
        super.onTransitionAnimationEnd(open, backward);
        if (open) linkedRow.resume();
    }

    private ActionBarMenuItem resetItem;

    private final ArrayList<Integer> stableDividerIds = new ArrayList<>();
    private int nextDividerId = DIVIDER_ID_BASE;
    private MenuRenderSnapshot menuRenderSnapshot;
    private MenuRenderSnapshot dragRenderSnapshot;
    private int dragSectionId = -1;
    private boolean reorderRefreshPending;
    private Object menuViewOwner;

    // Capture full canonical storage, not merely rows available for display.
    private static final class MenuState {
        final List<Integer> visible = new ArrayList<>(MainMenuLayout.getLayout());
        final List<Integer> hidden = new ArrayList<>(MainMenuLayout.getHiddenItems());
        final boolean customized = MainMenuLayout.isCustomized();
        final String raw = AppearanceConfig.mainMenuLayout.String();
        final boolean bottomHidden = MainTabsLayout.isBottomNavigationHidden();
        final int account;
        final int selectedAccount = UserConfig.selectedAccount;
        final UserConfig.AccountSession accountSession;
        final UserConfig.AccountSession selectedSession;

        MenuState(int account) {
            this.account = account;
            accountSession = session(account);
            selectedSession = session(selectedAccount);
        }

        private static UserConfig.AccountSession session(int account) {
            return account >= 0 && account < UserConfig.MAX_ACCOUNT_COUNT
                    ? UserConfig.getInstance(account).getAccountSession() : null;
        }

        boolean sameContext(MenuState other) {
            return account == other.account && selectedAccount == other.selectedAccount
                    && accountSession == other.accountSession && selectedSession == other.selectedSession
                    && bottomHidden == other.bottomHidden;
        }

        boolean sameState(MenuState other) {
            return sameContext(other) && customized == other.customized && Objects.equals(raw, other.raw)
                    && visible.equals(other.visible) && hidden.equals(other.hidden);
        }
    }

    private static final class MenuSectionSnapshot {
        final int sectionId;
        final List<Integer> fullRowIds;
        final List<Integer> renderedRowIds = new ArrayList<>();
        final IdentityHashMap<UItem, Integer> renderedRows = new IdentityHashMap<>();

        MenuSectionSnapshot(int sectionId, List<Integer> fullRowIds, List<UItem> rows) {
            this.sectionId = sectionId;
            this.fullRowIds = new ArrayList<>(fullRowIds);
            for (UItem row : rows) {
                renderedRowIds.add(row.id);
                renderedRows.put(row, row.id);
            }
        }
    }

    private static final class MenuRenderSnapshot {
        final MenuState state;
        final MenuSectionSnapshot visible, hidden;

        MenuRenderSnapshot(MenuState state, MenuSectionSnapshot visible, MenuSectionSnapshot hidden) {
            this.state = state;
            this.visible = visible;
            this.hidden = hidden;
        }

        MenuSectionSnapshot section(int id) {
            if (visible.sectionId == id) return visible;
            if (hidden != null && hidden.sectionId == id) return hidden;
            return null;
        }
    }

    @Override
    public View createView(Context context) {
        final Object ownerToken = new Object();
        menuViewOwner = ownerToken;
        listView = null;
        menuRenderSnapshot = null;
        dragRenderSnapshot = null;
        dragSectionId = -1;
        reorderRefreshPending = false;
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.OEAppNavigation));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        final FrameLayout contentView = new FrameLayout(context);
        contentView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));

        listView = new UniversalRecyclerView(this, (items, adapter) -> {
            // Its adapter can post a refill before this view is replaced; an
            // old refill must not overwrite the new editor's render snapshot.
            if (menuViewOwner == ownerToken && !isFinished) fillItems(items, adapter);
        }, this::onItemClick, this::onItemLongClick) {
            @Override
            protected void onReorderStart(RecyclerView.ViewHolder holder) {
                if (listView == this) beginMenuReorder(adapter.getReorderSectionId(holder.getAdapterPosition()));
            }

            @Override
            protected void onReorderEnd(RecyclerView.ViewHolder holder) {
                if (listView == this) finishMenuReorder();
            }
        };
        listView.setSettingsSections();
        listView.setUniversalSettingsGroupStyles();
        listView.adapter.setApplyBackground(false);
        listView.allowReorder(true);
        // Именно на списке, а не на адаптере: ItemTouchHelper создаётся и цепляется
        // только здесь, у адаптера одноимённый метод лишь запоминает колбэк.
        final UniversalRecyclerView reorderOwner = listView;
        listView.listenReorder((section, rows) -> {
            if (listView == reorderOwner) onReordered(section, rows);
        });
        listView.setReorderClampToSection(true);
        contentView.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        if (!applyStandaloneSettingsHeader(listView)) actionBar.setAdaptiveBackground(listView);

        // Сброс доступен для любой явно сохранённой раскладки, даже если
        // порядок видимых пунктов совпадает с дефолтом.
        resetItem = actionBar.createMenu().addItem(0, R.drawable.msg_reset);
        resetItem.setContentDescription(getString(R.string.Reset));
        resetItem.setOnClickListener(v -> resetMenuLayout());
        updateResetButtonVisibility(false);

        fragmentView = contentView;
        return fragmentView;
    }

    private void resetMenuLayout() {
        MainMenuLayout.reset();
        stableDividerIds.clear();
        nextDividerId = DIVIDER_ID_BASE;
        update();
    }

    private void updateResetButtonVisibility(boolean animated) {
        if (resetItem == null) {
            return;
        }
        final boolean show = MainMenuLayout.isCustomized();
        if (show && resetItem.getVisibility() != View.VISIBLE) {
            AndroidUtilities.updateViewVisibilityAnimated(resetItem, true, 0.5f, animated);
        } else if (!show && resetItem.getVisibility() == View.VISIBLE) {
            AndroidUtilities.updateViewVisibilityAnimated(resetItem, false, 0.5f, animated);
        }
    }

    // ---- содержимое ----

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asHeader(getString(R.string.OEGeneral)));
        items.add(UItem.asButton(ID_TABLET_MODE, getString(R.string.OETabletMode),
                tabletModes()[clamp(NekoConfig.tabletMode.Int(), 3)]));
        // Вместо переключателя Spring Animations здесь трёхпозиционный
        // NaConfig.backAnimationStyle: он покрывает и Spring, и Classic.
        int backAnimation = clamp(NaConfig.INSTANCE.getBackAnimationStyle().Int(), backAnimations().length);
        items.add(UItem.asButton(ID_BACK_ANIMATION, getString(R.string.OEBackAnimation),
                backAnimations()[backAnimation]));
        if (android.os.Build.VERSION.SDK_INT >= 34 && backAnimation == BACK_ANIMATION_PREDICTIVE) {
            items.add(UItem.asCustom(ID_PREDICTIVE_INTENSITY, createIntensitySlider()));
        }
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(getString(R.string.OEBottomNavigationBar)));
        items.add(UItem.asButton(ID_BOTTOM_NAVIGATION_BAR, getString(R.string.OEBottomNavigationBarMode),
                bottomNavigationModes()[MainTabsLayout.getBottomNavigationMode()]));
        if (hasBottomTabs()) {
            items.add(UItem.asCheck(ID_HIDE_TAB_TITLES, getString(R.string.MainTabsHideTitles))
                    .setChecked(NaConfig.INSTANCE.getMainTabsHideTitles().Bool()));
            items.add(UItem.asCheck(ID_HIDE_CONTACTS_TAB, getString(R.string.MainTabsHideContacts))
                    .setChecked(NaConfig.INSTANCE.getMainTabsHideContacts().Bool()));
            items.add(UItem.asCheck(ID_HIDE_CALLS_TAB, getString(R.string.MainTabsHideCallsSettings))
                    .setChecked(NaConfig.INSTANCE.getMainTabsHideCallsSettings().Bool()));
            items.add(UItem.asCheck(ID_HIDE_PROFILE_TAB, getString(R.string.MainTabsHideProfile))
                    .setChecked(NaConfig.INSTANCE.getMainTabsHideProfile().Bool()));
        }
        items.add(UItem.asCheck(ID_ALWAYS_DOWNLOADS, getString(R.string.AlwaysShowDownloadIcon))
                .setChecked(NaConfig.INSTANCE.getAlwaysShowDownloadIcon().Bool()));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(getString(R.string.OENavigationDrawerHeader)));
        items.add(UItem.asCheck(ID_DRAWER, getString(R.string.OENavigationDrawer))
                .setChecked(AppearanceConfig.navigationDrawer()));
        if (AppearanceConfig.navigationDrawer()) {
            items.add(UItem.asCheck(ID_IMMERSIVE, getString(R.string.OENavigationDrawerImmersive))
                    .setChecked(AppearanceConfig.immersiveDrawerAnimation()));
        }
        items.add(UItem.asShadow(getString(R.string.OENavigationDrawerInfo)));

        addMenuSections(items, adapter);
    }

    private void addMenuSections(ArrayList<UItem> items, UniversalAdapter adapter) {
        final MenuState state = new MenuState(getCurrentAccount());
        final MenuSectionSnapshot visible = addMenuSection(items, adapter,
                getString(R.string.OEMainMenuItems), state.visible, true);
        items.add(UItem.asShadow(getString(R.string.OEMainMenuItemsInfo)));

        MenuSectionSnapshot hidden = null;
        if (!state.hidden.isEmpty()) {
            hidden = addMenuSection(items, adapter, getString(R.string.OEMainMenuHiddenItems), state.hidden, false);
            items.add(UItem.asShadow(null));
        }
        // A refill during a drag replaces this object, invalidating that drag.
        menuRenderSnapshot = new MenuRenderSnapshot(state, visible, hidden);
    }

    /**
     * Секция пунктов меню.
     *
     * @param reorderable для видимых пунктов true — им раздаются стабильные id разделителей
     *                    и добавляется кнопка «добавить разделитель»
     */
    private MenuSectionSnapshot addMenuSection(ArrayList<UItem> items, UniversalAdapter adapter,
                                String title, List<Integer> ids, boolean reorderable) {
        adapter.whiteSectionStart();
        items.add(UItem.asHeader(title));
        final int sectionId = adapter.reorderSectionStart();
        final ArrayList<Integer> fullRowIds = new ArrayList<>();
        final ArrayList<UItem> renderedRows = new ArrayList<>();

        int dividerIndex = 0;
        for (int id : ids) {
            if (id == MainMenuItem.DIVIDER.getId()) {
                if (!reorderable) continue; // Canonical hidden section has no dividers.
                while (stableDividerIds.size() <= dividerIndex) {
                    stableDividerIds.add(nextDividerId--);
                }
                final int dividerId = stableDividerIds.get(dividerIndex++);
                fullRowIds.add(dividerId);
                final UItem row = createMenuItem(dividerId, null);
                renderedRows.add(row);
                items.add(row);
                continue;
            }
            fullRowIds.add(id);
            final MainMenuHelper.MenuItemInfo info = MainMenuHelper.describeItem(id);
            if (info != null) {
                final UItem row = createMenuItem(id, info);
                renderedRows.add(row);
                items.add(row);
            }
        }
        if (reorderable) {
            while (stableDividerIds.size() > dividerIndex) {
                stableDividerIds.remove(stableDividerIds.size() - 1);
            }
        }

        adapter.reorderSectionEnd();
        if (reorderable) {
            items.add(UItem.asButton(ID_ADD_DIVIDER, R.drawable.msg_add,
                    getString(R.string.OEMainMenuAddDivider)).accent());
        }
        adapter.whiteSectionEnd();
        return new MenuSectionSnapshot(sectionId, fullRowIds, renderedRows);
    }

    /**
     * Иконку-ремешок повесить некуда: {@code uItem.object2} у нашего UniversalAdapter
     * занят под кнопку «открыть» у ботов. Перетаскивание при этом работает — его даёт
     * allowReorder(true) по долгому нажатию, — поэтому строки оставлены без ремешка.
     */
    private UItem createMenuItem(int id, MainMenuHelper.MenuItemInfo info) {
        if (info == null) {
            return UItem.asButton(id, R.drawable.msg_block, getString(R.string.OEMainMenuDivider));
        }
        return UItem.asButton(id, info.iconRes(), info.text());
    }

    private View createIntensitySlider() {
        final AvatarCornersSeekBar slider = new AvatarCornersSeekBar(getContext(),
                value -> UtilsConfig.predictiveBackIntensity.setConfigInt(value),
                0, 200,
                getString(R.string.OEPredictiveBackIntensity),
                getString(R.string.OEPredictiveBackOff),
                getString(R.string.OEPredictiveBackMax));
        slider.setValueSuffix("%");
        slider.setValue(UtilsConfig.predictiveBackIntensity.Int());
        return slider;
    }

    // ---- обработка ----

    private static final int[] LINK_IDS = {
            ID_TABLET_MODE, ID_BACK_ANIMATION, ID_PREDICTIVE_INTENSITY, ID_BOTTOM_NAVIGATION_BAR,
            ID_HIDE_TAB_TITLES, ID_HIDE_CONTACTS_TAB, ID_HIDE_CALLS_TAB, ID_HIDE_PROFILE_TAB,
            ID_DRAWER, ID_IMMERSIVE, ID_ALWAYS_DOWNLOADS
    };
    private static final String[] LINK_KEYS = {
            "tabletMode", "backAnimation", "predictiveBackIntensity", "bottomNavigationBar",
            "MainTabsHideTitles", "MainTabsHideContacts", "MainTabsHideCallsSettings", "MainTabsHideProfile",
            "navigationDrawer", "immersiveDrawerAnimation", "AlwaysShowDownloadIcon"
    };

    private static String linkKey(int id) {
        for (int i = 0; i < LINK_IDS.length; i++) {
            if (LINK_IDS[i] == id) {
                return LINK_KEYS[i];
            }
        }
        return null;
    }

    private static int linkId(String key) {
        for (int i = 0; i < LINK_KEYS.length; i++) {
            if (LINK_KEYS[i].equalsIgnoreCase(key)) {
                return LINK_IDS[i];
            }
        }
        return 0;
    }

    private boolean onItemLongClick(UItem item, View view, int position, float x, float y) {
        final String key = item == null ? null : linkKey(item.id);
        if (key == null) {
            return false;
        }
        SettingsRowMenu.show(this, view, String.format(Locale.US, "https://%s/%s?r=%s",
                getMessagesController().linkPrefix, SettingsHelper.linkPathFor("exteraless_navigation"), key));
        return true;
    }

    public void scrollToRow(String key, Runnable unknown) {
        final int id = key == null ? 0 : linkId(key);
        linkedRow.request(() -> id == 0 || listView == null ? RecyclerView.NO_POSITION
                : listView.findPositionByItemId(id), unknown);
    }

    private void onItemClick(UItem item, View view, int position, float x, float y) {
        final int id = item.id;

        if (id == ID_TABLET_MODE) {
            showChoice(getString(R.string.OETabletMode), tabletModes(),
                    NekoConfig.tabletMode.Int(), which -> {
                        NekoConfig.tabletMode.setConfigInt(which);
                        update();
                    });
            return;
        }
        if (id == ID_BOTTOM_NAVIGATION_BAR) {
            showChoice(getString(R.string.OEBottomNavigationBarMode), bottomNavigationModes(),
                    MainTabsLayout.getBottomNavigationMode(), which -> {
                        MainTabsLayout.setBottomNavigationMode(which);
                        if (which == MainTabsLayout.BOTTOM_NAVIGATION_MODE_FLOATING) {
                            AppearanceConfig.newNavigationBarStyle.setConfigBool(false);
                        }
                        // Со скрытой панелью «Настройки» доступны только из меню; следить за этим
                        // умеет сама раскладка (MainMenuLayout.ensureSettingsVisibility), поэтому
                        // достаточно перечитать список и пересобрать вьюхи.
                        update();
                        if (getParentLayout() != null) {
                            getParentLayout().rebuildAllFragmentViews(false, false);
                        }
                    });
            return;
        }
        if (id == ID_BACK_ANIMATION) {
            showChoice(getString(R.string.OEBackAnimation), backAnimations(),
                    NaConfig.INSTANCE.getBackAnimationStyle().Int(), which -> {
                        NaConfig.INSTANCE.getBackAnimationStyle().setConfigInt(which);
                        update();
                    });
            return;
        }
        if (id == ID_DRAWER) {
            AppearanceConfig.navigationDrawer.setConfigBool(!AppearanceConfig.navigationDrawer());
            // Шторка создаётся один раз при старте активити, поэтому её надо пересобрать,
            // иначе флаг применится только после перезапуска приложения.
            if (getParentActivity() instanceof LaunchActivity launchActivity) {
                launchActivity.syncDrawerContainerEnabled();
            }
            getNotificationCenter().postNotificationName(NotificationCenter.mainUserInfoChanged);
            update();
            if (getParentLayout() != null) {
                getParentLayout().rebuildFragments(0);
            }
            return;
        }
        if (id == ID_IMMERSIVE) {
            AppearanceConfig.immersiveDrawerAnimation.setConfigBool(!AppearanceConfig.immersiveDrawerAnimation());
            update();
            return;
        }
        if (id == ID_HIDE_TAB_TITLES || id == ID_HIDE_CONTACTS_TAB
                || id == ID_HIDE_CALLS_TAB || id == ID_HIDE_PROFILE_TAB) {
            toggleMainTab(mainTabConfig(id));
            return;
        }
        if (id == ID_ALWAYS_DOWNLOADS) {
            ConfigItem downloads = NaConfig.INSTANCE.getAlwaysShowDownloadIcon();
            downloads.setConfigBool(!downloads.Bool());
            update();
            getNotificationCenter().postNotificationName(NotificationCenter.onDownloadingFilesChanged);
            return;
        }
        if (id == ID_ADD_DIVIDER) {
            stableDividerIds.add(nextDividerId--);
            final ArrayList<Integer> layout = MainMenuLayout.getLayoutMutable();
            layout.add(MainMenuItem.DIVIDER.getId());
            MainMenuLayout.save(layout, MainMenuLayout.getHiddenItems());
            update();
            return;
        }

        // Разделитель из видимой секции: у него стабильный отрицательный id, надо найти,
        // какой по счёту разделитель в раскладке ему соответствует.
        if (id <= DIVIDER_ID_BASE) {
            final int index = stableDividerIds.indexOf(id);
            if (index < 0) {
                return;
            }
            final ArrayList<Integer> layout = MainMenuLayout.getLayoutMutable();
            int seen = 0;
            for (int i = 0; i < layout.size(); i++) {
                if (layout.get(i) == MainMenuItem.DIVIDER.getId()) {
                    if (seen == index) {
                        stableDividerIds.remove(index);
                        layout.remove(i);
                        MainMenuLayout.save(layout, MainMenuLayout.getHiddenItems());
                        update();
                        return;
                    }
                    seen++;
                }
            }
            return;
        }

        toggleMenuItem(id);
    }

    /** Перенос пункта между «видимыми» и «скрытыми». */
    private void toggleMenuItem(int id) {
        final ArrayList<Integer> layout = MainMenuLayout.getLayoutMutable();
        final ArrayList<Integer> hidden = MainMenuLayout.getHiddenItemsMutable();

        if (id == MainMenuItem.DIVIDER.getId()) {
            hidden.remove(Integer.valueOf(id));
            MainMenuLayout.save(layout, hidden);
            update();
            return;
        }

        // «Настройки» нельзя убрать, если их неоткуда больше открыть.
        if (id == MainMenuItem.SETTINGS.getId() && layout.contains(id) && !hasBottomTabs()) {
            BulletinFactory.of(this)
                    .createErrorBulletin(getString(R.string.OEMainMenuRemoveSettingsInfo))
                    .show();
            return;
        }

        if (layout.contains(Integer.valueOf(id))) {
            layout.remove(Integer.valueOf(id));
            if (!hidden.contains(Integer.valueOf(id))) {
                hidden.add(0, id);
            }
        } else if (hidden.contains(Integer.valueOf(id))) {
            hidden.remove(Integer.valueOf(id));
            layout.add(id);
        }
        MainMenuLayout.save(layout, hidden);
        update();
    }

    private void beginMenuReorder(int section) {
        dragRenderSnapshot = menuRenderSnapshot;
        dragSectionId = section;
    }

    private void finishMenuReorder() {
        dragRenderSnapshot = null;
        dragSectionId = -1;
        if (!reorderRefreshPending) return;
        reorderRefreshPending = false;
        final UniversalRecyclerView target = listView;
        if (target != null) {
            // reorderDone() invokes the callback before onReorderEnd(). Do not
            // refill the adapter inside its in-progress callback or drag.
            AndroidUtilities.runOnUIThread(() -> {
                if (isFinished || listView != target || target.adapter == null) return;
                if (target.isReordering()) {
                    // A newer drag started before the posted refresh ran.
                    // Let its end drain the refresh; never refill active rows.
                    reorderRefreshPending = true;
                    return;
                }
                if (getParentActivity() == null) return;
                target.adapter.update(true);
                updateResetButtonVisibility(true);
            });
        }
    }

    private void rejectMenuReorder() {
        // The adapter may already show the rejected permutation. A second
        // drag before the refresh must not treat that order as a fresh render.
        menuRenderSnapshot = null;
        dragRenderSnapshot = null;
        dragSectionId = -1;
        reorderRefreshPending = true;
        if (listView == null || !listView.isReordering()) finishMenuReorder();
    }

    /** The callback contains only the rows actually rendered inside its reorder section. */
    private void onReordered(int section, ArrayList<UItem> reordered) {
        final MenuRenderSnapshot snapshot = dragRenderSnapshot;
        final int expectedSection = dragSectionId;
        dragRenderSnapshot = null;
        dragSectionId = -1;
        final Activity activity = getParentActivity();
        if (isFinished || isPaused() || !isLastFragment() || activity == null
                || activity.isFinishing() || activity.isDestroyed()
                || snapshot == null || snapshot != menuRenderSnapshot || expectedSection != section || reordered == null) {
            rejectMenuReorder();
            return;
        }
        final MenuSectionSnapshot oldSection = snapshot.section(section);
        final MenuState current = new MenuState(getCurrentAccount());
        if (oldSection == null || !snapshot.state.sameState(current)) {
            rejectMenuReorder();
            return;
        }

        final ArrayList<Integer> reorderedIds = new ArrayList<>(reordered.size());
        for (UItem row : reordered) {
            final Integer renderedId = oldSection.renderedRows.get(row);
            if (renderedId == null || renderedId != row.id) {
                rejectMenuReorder();
                return;
            }
            reorderedIds.add(renderedId);
        }
        final List<Integer> merged = MainMenuReorder.merge(oldSection.fullRowIds, oldSection.renderedRowIds, reorderedIds);
        if (merged == null) {
            rejectMenuReorder();
            return;
        }

        final boolean visibleSection = oldSection == snapshot.visible;
        final ArrayList<Integer> storedIds = new ArrayList<>(merged.size());
        final ArrayList<Integer> dividerIds = new ArrayList<>();
        for (int id : merged) {
            if (id <= DIVIDER_ID_BASE) {
                if (!visibleSection) {
                    rejectMenuReorder();
                    return;
                }
                storedIds.add(MainMenuItem.DIVIDER.getId());
                dividerIds.add(id);
            } else {
                storedIds.add(id);
            }
        }
        final List<Integer> visible = visibleSection ? storedIds : current.visible;
        final List<Integer> hidden = visibleSection ? current.hidden : storedIds;
        final boolean changed = !visible.equals(current.visible) || !hidden.equals(current.hidden);
        MenuState next = current;
        if (changed) {
            try {
                MainMenuLayout.save(visible, hidden);
            } catch (RuntimeException failure) {
                rejectMenuReorder();
                return;
            }
            next = new MenuState(getCurrentAccount());
            if (menuRenderSnapshot != snapshot || !current.sameContext(next)
                    || !visible.equals(next.visible) || !hidden.equals(next.hidden)) {
                rejectMenuReorder();
                updateResetButtonVisibility(true);
                getNotificationCenter().postNotificationName(NotificationCenter.mainUserInfoChanged);
                return;
            }
        }

        // Commit divider identities only after a valid full permutation. A
        // swap of identical divider tokens is a logical storage no-op, but
        // the adapter has still moved their distinct rows.
        if (visibleSection) {
            stableDividerIds.clear();
            stableDividerIds.addAll(dividerIds);
        }
        final MenuSectionSnapshot newSection = new MenuSectionSnapshot(section, merged, reordered);
        menuRenderSnapshot = new MenuRenderSnapshot(next,
                visibleSection ? newSection : snapshot.visible,
                visibleSection ? snapshot.hidden : newSection);
        if (changed) {
            updateResetButtonVisibility(true);
            getNotificationCenter().postNotificationName(NotificationCenter.mainUserInfoChanged);
        }
    }

    // ---- мелочи ----

    private void update() {
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
        updateResetButtonVisibility(true);
        getNotificationCenter().postNotificationName(NotificationCenter.mainUserInfoChanged);
    }

    private void showChoice(String title, CharSequence[] options, int selected,
                            Utilities.Callback<Integer> onSelected) {
        if (getParentActivity() == null) {
            return;
        }
        final org.telegram.ui.ActionBar.AlertDialog.Builder builder =
                new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity());
        builder.setTitle(title);
        builder.setItems(options, (dialog, which) -> onSelected.run(which));
        builder.setNegativeButton(getString(R.string.Cancel), null);
        showDialog(builder.create());
    }

    private static ConfigItem mainTabConfig(int id) {
        if (id == ID_HIDE_TAB_TITLES) {
            return NaConfig.INSTANCE.getMainTabsHideTitles();
        } else if (id == ID_HIDE_CONTACTS_TAB) {
            return NaConfig.INSTANCE.getMainTabsHideContacts();
        } else if (id == ID_HIDE_CALLS_TAB) {
            return NaConfig.INSTANCE.getMainTabsHideCallsSettings();
        }
        return NaConfig.INSTANCE.getMainTabsHideProfile();
    }

    private void toggleMainTab(ConfigItem item) {
        item.setConfigBool(!item.Bool());
        update();
        if (getParentLayout() != null) {
            getParentLayout().rebuildFragments(0);
        }
    }

    private boolean hasBottomTabs() {
        // Со скрытой нижней панелью «Настройки» — единственный вход в настройки,
        // и прятать их нельзя.
        return MainTabsLayout.isBottomNavigationVisible();
    }

    private CharSequence[] tabletModes() {
        return new CharSequence[]{
                getString(R.string.OETabletModeAuto),
                getString(R.string.OETabletModeOn),
                getString(R.string.OETabletModeOff),
        };
    }

    /**
     * Порядок совпадает с константами {@code MainTabsLayout.BOTTOM_NAVIGATION_MODE_*}:
     * индекс выбранного пункта и есть режим.
     */
    private CharSequence[] bottomNavigationModes() {
        return new CharSequence[]{
                getString(R.string.OEBottomNavigationModeShow),
                getString(R.string.OEBottomNavigationModeHide),
                getString(R.string.OEBottomNavigationModeFloating),
        };
    }

    /** Значение NaConfig.backAnimationStyle, соответствующее пружинным переходам. */
    private static final int BACK_ANIMATION_SPRING = 1;
    private static final int BACK_ANIMATION_PREDICTIVE = 2;

    private CharSequence[] backAnimations() {
        if (android.os.Build.VERSION.SDK_INT < 34) {
            return new CharSequence[]{
                    getString(R.string.OEBackAnimationClassic),
                    getString(R.string.OEBackAnimationSpring),
                    getString(R.string.OEBackAnimationPredictive),
            };
        }
        return new CharSequence[]{
                getString(R.string.OEBackAnimationClassic),
                getString(R.string.OEBackAnimationSpring),
                getString(R.string.OEBackAnimationPredictive),
                getString(R.string.OEBackAnimationSlide),
        };
    }

    private static int clamp(int value, int size) {
        return value < 0 || value >= size ? 0 : value;
    }
}
