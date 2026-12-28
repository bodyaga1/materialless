package app.exteraless.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;
import org.telegram.utils.glass.BaseFragmentSimpleGlass;

import java.util.ArrayList;

import app.exteraless.settingslist.ExpressiveAbout;
import app.exteraless.settingslist.ExpressiveStyle;
import app.exteraless.stats.ActiveInstallStats;
import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.plugins.PluginsConstants;
import app.exteraless.features.BuiltInFeatures;

/**
 * Экран «О приложении» для materialless. Тело списка целиком отдаёт {@link ExpressiveAbout}:
 * сведения о сборке, Telegram API, SDK плагинов и ссылки проекта.
 */
public class MateriallessAboutActivity extends BaseFragment {

    private UniversalRecyclerView listView;
    private ExpressiveAbout about;
    private View headerBackdrop;
    private FrameLayout statsCard;
    private TextView monthlyCount;

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(FloatingDockConfig.tr("О приложении", "About"));
        actionBar.setOccupyStatusBar(!AndroidUtilities.isTablet());
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        final FrameLayout frameLayout = new FrameLayout(context);
        frameLayout.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundGray));
        fragmentView = frameLayout;
        if (BuiltInFeatures.expressiveSettings()) {
            about = new ExpressiveAbout(context,
                    url -> Browser.openUrl(getParentActivity(), url), this::getThemedColor);
            about.setHeroTexts("materialless", FloatingDockConfig.tr(
                    "Telegram с оформлением Material и плагинами exteraless",
                    "Telegram with Material styling and exteraless plugins"));
            refreshVersions();
        } else {
            about = null;
        }

        statsCard = createStatsCard(context);
        listView = new UniversalRecyclerView(this, this::fillItems, (item, view, position, x, y) -> {
            if (item.id == 1) Browser.openUrl(getParentActivity(), ExpressiveAbout.URL_SOURCE);
            else if (item.id == 2) Browser.openUrl(getParentActivity(), ExpressiveAbout.URL_CHANNEL);
            else if (item.id == 3) Browser.openUrl(getParentActivity(), ExpressiveAbout.URL_ISSUES);
            else if (item.id == 4) presentFragment(new MateriallessUpdateActivity());
            else if (item.id == 5) Browser.openUrl(getParentActivity(), ExpressiveAbout.URL_FAQ);
            else if (item.id == 6) Browser.openUrl(getParentActivity(), ExpressiveAbout.URL_PRIVACY);
            else if (item.id == 7) Browser.openUrl(getParentActivity(), "https://github.com/exteraSquad/exteraGram");
        }, (item, view, position, x, y) -> false);
        if (about == null) listView.setSettingsSections();
        else listView.setSections();
        listView.setSectionsDrawBackground(true);
        listView.setClipToPadding(false);
        frameLayout.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT,
                LayoutHelper.MATCH_PARENT, Gravity.FILL));
        headerBackdrop = null;
        if (about != null) {
            final BaseFragmentSimpleGlass glass = getBaseSimpleGlass();
            headerBackdrop = new View(context);
            headerBackdrop.setBackground(glass.createHeaderContinuation(headerBackdrop, dp(24)));
            frameLayout.addView(headerBackdrop, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 0, Gravity.TOP));
            glass.setViews(frameLayout, listView, actionBar, getResourceProvider());
            actionBar.setSymmetricTitlePill(true);
            glass.applyMaterialHeader(actionBar, getResourceProvider());
            actionBar.setTransparentHeaderSurface(true);
        }
        onInsets(mSystemInsets.left, mSystemInsets.top, mSystemInsets.right, mSystemInsets.bottom);

        return fragmentView;
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        if (about != null) {
            about.addTo(items);
        } else {
            items.add(UItem.asHeader("materialless"));
            items.add(UItem.asButton(-101, FloatingDockConfig.tr("Версия", "Version"), BuildVars.displayVersion()).setEnabled(false));
            items.add(UItem.asButton(-102, FloatingDockConfig.tr("Сборка", "Build"), String.valueOf(BuildConfig.VERSION_CODE)).setEnabled(false));
            items.add(UItem.asButton(-103, "Telegram API", String.valueOf(TLRPC.LAYER)).setEnabled(false));
            items.add(UItem.asButton(-104, FloatingDockConfig.tr("API плагинов", "Plugins API"), PluginsConstants.SDK_VERSION).setEnabled(false));
            items.add(UItem.asShadow(null));
            items.add(UItem.asButton(1, R.drawable.msg_link, FloatingDockConfig.tr("Исходный код", "Source code")));
            items.add(UItem.asButton(2, R.drawable.msg_channel, FloatingDockConfig.tr("Канал проекта", "Project channel"), "@oppochatt"));
            items.add(UItem.asButton(3, R.drawable.msg_info, FloatingDockConfig.tr("Сообщить об ошибке", "Report a bug")));
            items.add(UItem.asButton(4, R.drawable.msg_download, FloatingDockConfig.tr("Обновления", "Updates")));
            items.add(UItem.asShadow(null));
            items.add(UItem.asButton(5, FloatingDockConfig.tr("Вопросы о Telegram", "Telegram FAQ")));
            items.add(UItem.asButton(6, FloatingDockConfig.tr("Политика конфиденциальности Telegram", "Telegram Privacy Policy")));
            items.add(UItem.asShadow(FloatingDockConfig.tr(
                    "Основан на exteraless, NagramX и Telegram. Дизайн exteraGram: @the8055u и @BlueprintDsgn.",
                    "Based on exteraless, NagramX and Telegram. exteraGram design: @the8055u and @BlueprintDsgn.")));
            items.add(UItem.asButton(7, R.drawable.msg_link, FloatingDockConfig.tr(
                    "На основе exteraGram", "Based on exteraGram")));
        }
        if (statsCard != null) items.add(UItem.asCustomShadow(statsCard, LayoutHelper.WRAP_CONTENT));
        items.add(UItem.asShadow(null));
    }

    private FrameLayout createStatsCard(Context context) {
        ExpressiveStyle colors = new ExpressiveStyle(getResourceProvider());
        FrameLayout outer = new FrameLayout(context);
        outer.setPadding(dp(12), dp(12), dp(12), dp(8));
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(18), dp(20), dp(18));
        card.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(colors.hero, 32, 32), colors.text));
        card.addView(ExpressiveStyle.label(context, FloatingDockConfig.tr("Активные за месяц", "Active in 30 days"),
                16, colors.text, true));
        monthlyCount = ExpressiveStyle.label(context, "—", 36, colors.text, true);
        card.addView(monthlyCount, ExpressiveStyle.row(-1, -2, 0, 6));
        card.addView(ExpressiveStyle.label(context, FloatingDockConfig.tr(
                "Уникальные установки · статистика и приватность", "Unique installations · statistics and privacy"),
                14, colors.secondary, false), ExpressiveStyle.row(-1, -2, 0, 6));
        card.setContentDescription(FloatingDockConfig.tr("Активные установки, открыть статистику", "Active installations, open statistics"));
        card.setOnClickListener(v -> presentFragment(new MateriallessStatsActivity()));
        outer.addView(card, LayoutHelper.createFrame(-1, -2));
        return outer;
    }

    private void refreshStatsCard() {
        if (monthlyCount == null) return;
        // Never initiate a request from About before the installation has opted in.
        // Anyone can explicitly open the statistics page and request only public counts.
        if (!ActiveInstallStats.isAvailable() || ActiveInstallStats.consentState() != 1) {
            monthlyCount.setText("—");
            return;
        }
        final TextView label = monthlyCount;
        ActiveInstallStats.fetchCounts(value -> {
            if (isFinished || label != monthlyCount || ActiveInstallStats.consentState() != 1) return;
            label.setText(value == null ? "—" : java.text.NumberFormat.getIntegerInstance().format(value.active30d));
        });
    }

    private void refreshVersions() {
        if (about == null) {
            return;
        }
        about.setVersions(BuildVars.displayVersion(), String.valueOf(TLRPC.LAYER),
                PluginsConstants.SDK_VERSION, String.valueOf(BuildConfig.VERSION_CODE));
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshVersions();
        refreshStatsCard();
        if (about != null) {
            about.applyColors();
        }
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        if (listView == null) return;
        if (headerBackdrop == null) {
            listView.setPadding(left, 0, right, bottom);
            return;
        }
        final int toolbarInset = actionBar.getOccupyStatusBar() ? top : 0;
        final int toolbarHeight = ActionBar.getCurrentActionBarHeight() + actionBar.getExtraHeight();
        BaseFragmentSimpleGlass.setListViewParams(listView, toolbarInset, bottom, toolbarHeight + dp(8), 0);
        listView.setPadding(left, listView.getPaddingTop(), right, listView.getPaddingBottom());
        final int backdropHeight = toolbarInset + toolbarHeight + dp(24);
        final var params = headerBackdrop.getLayoutParams();
        if (params.height != backdropHeight) {
            params.height = backdropHeight;
            headerBackdrop.setLayoutParams(params);
        }
    }
}
