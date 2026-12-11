package app.exteraless.settings;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;

import java.util.ArrayList;

import app.exteraless.settingslist.ExpressiveAbout;
import tw.nekomimi.nekogram.utils.AndroidUtil;

/**
 * Экран «О приложении» для materialless. Тело списка целиком отдаёт {@link ExpressiveAbout}:
 * карточка-герой с печенькой, «Информация», «Ссылки», сетка 2×2 «Проект» и «Разработчики».
 * Шапка и разметка повторяют {@link MateriallessSettingsActivity}.
 *
 * <p>Подключение: в {@link SettingsActivity} заменить {@code showVersionMenu()} на
 * {@code presentFragment(new MateriallessAboutActivity())} - строки 526 (клик по версии)
 * и 620 (пункт «О приложении» в «Other»).
 */
public class MateriallessAboutActivity extends BaseFragment {

    /** TODO: подставь PluginApiVersion.CURRENT своего форка. */
    private static final String PLUGINS_API = "2.4";
    private static final String PLUGINS_API_RANGE = "2.1-2.4";

    private UniversalRecyclerView listView;
    private ExpressiveAbout about;

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("О приложении");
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
        frameLayout.addView(actionBar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT, Gravity.TOP));

        about = new ExpressiveAbout(context,
                url -> Browser.openUrl(getParentActivity(), url),
                this::getThemedColor);
        about.setHeroTexts("Yougram", "Современный и быстрый клиент Telegram для Android");
        about.setPluginsApi(PLUGINS_API, PLUGINS_API_RANGE);
        refreshVersions();

        listView = new UniversalRecyclerView(this, this::fillItems, (item, view, position, x, y) -> {
        }, (item, view, position, x, y) -> false);
        listView.setSections();
        listView.setSectionsDrawBackground(true);
        listView.setClipToPadding(false);
        listView.setPadding(0, ActionBar.getCurrentActionBarHeight() + AndroidUtilities.statusBarHeight, 0,
                AndroidUtilities.navigationBarHeight);
        frameLayout.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT,
                LayoutHelper.MATCH_PARENT, Gravity.FILL));

        return fragmentView;
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        about.addTo(items);
        items.add(UItem.asShadow(null));
    }

    /** Версии пересобираем в onResume: TDLib отвечает только после старта ядра. */
    private void refreshVersions() {
        if (about == null) {
            return;
        }
        final String tdlib;
        try {
            tdlib = AndroidUtil.getVersionText();
        } catch (Exception e) {
            FileLog.e(e);
            return;
        }
        about.setVersions("v" + BuildConfig.VERSION_NAME, tdlib, PLUGINS_API,
                "v" + BuildConfig.VERSION_NAME);
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshVersions();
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
}
