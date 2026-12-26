package app.exteraless.plugins.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;

import java.util.ArrayList;

import app.exteraless.plugins.PluginsConstants;
import app.exteraless.plugins.PluginsController;

/**
 * Экран «Plugins Engine» — то, что у exteraGram открывается кнопкой (i) в шапке
 * списка плагинов. Порт
 * {@code com/exteragram/messenger/plugins/ui/PluginsInfoActivity.java}.
 *
 * Порядок секций и строк повторяет exteraGram: Settings (Developer Mode, Compact
 * View, Compatibility Mode, Safe Mode) → пояснение про safe mode → Python SDK
 * → Links → «Powered by Chaquopy».
 *
 * Расхождения, осознанные:
 *  - у exteraGram SDK докачивается с сервера (авто-обновление, бета-канал,
 *    «проверить обновления»); у нас SDK собран внутрь APK, поэтому вместо трёх
 *    неработающих переключателей — строка с его версией;
 *  - «Установить из файла» перенесено сюда с главного экрана: у exteraGram его нет
 *    вовсе (там ставят только тапом по .plugin), но убирать единственный
 *    надёжный способ установки было бы регрессом.
 */
public class PluginsInfoActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {

    private static final int ID_DEVELOPER_MODE = 1;
    private static final int ID_COMPACT_VIEW = 2;
    private static final int ID_COMPATIBILITY = 3;
    private static final int ID_SAFE_MODE = 4;
    private static final int ID_SDK_VERSION = 5;
    private static final int ID_INSTALL_FROM_FILE = 6;
    private static final int ID_DOCUMENTATION = 7;
    private static final int ID_UNSAFE_MODE = 9;
    private static final int ID_RETRY_HOOKS = 10;

    private static final String DOCS_URL = "https://plugins.exteragram.app";

    private UniversalRecyclerView listView;

    @Override
    public boolean onFragmentCreate() {
        if (!super.onFragmentCreate()) return false;
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.pluginsUpdated);
        return true;
    }

    @Override
    public void onFragmentDestroy() {
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.pluginsUpdated);
        super.onFragmentDestroy();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.pluginsUpdated && !isFinished && fragmentView != null && listView != null) {
            listView.adapter.update(true);
        }
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.PluginsEngineTitle));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        FrameLayout contentView = new FrameLayout(context);
        contentView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));

        listView = new UniversalRecyclerView(this, this::fillItems, this::onItemClick, null);
        listView.setSettingsSections();
        listView.adapter.setApplyBackground(false);
        contentView.addView(listView,
                LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        if (!applyStandaloneSettingsHeader(listView)) actionBar.setAdaptiveBackground(listView);

        fragmentView = contentView;
        return fragmentView;
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        PluginsController controller = PluginsController.getInstance();
        boolean ready = !controller.isReplacementRecoveryUnavailable();
        boolean engineOn = ready && controller.isEngineEnabled();
        boolean safeMode = controller.isSafeMode();

        if (app.exteraless.plugins.xposed.XposedHooks.isNativeHooksBroken()) {
            items.add(UItem.asButton(ID_RETRY_HOOKS, R.drawable.msg_retry, getString(R.string.PluginsRetryHooks)).red().setEnabled(ready));
            items.add(UItem.asShadow(getString(R.string.PluginsHooksBrokenInfo)));
        }
        items.add(UItem.asHeader(getString(R.string.Settings)));
        if (!ready) {
            items.add(UItem.asShadow(getString(controller.isReplacementRecoveryPending()
                    ? R.string.PluginsRecoveryInProgress : R.string.PluginsRecoveryRequired)));
        }
        items.add(PluginUiItem.check(ID_DEVELOPER_MODE,
                        getString(R.string.PluginsDeveloperMode),
                        R.drawable.msg_settings)
                .setChecked(controller.isDeveloperMode())
                .setEnabled(engineOn && !safeMode));
        items.add(PluginUiItem.check(ID_COMPACT_VIEW,
                        getString(R.string.PluginsCompactView),
                        R.drawable.msg_topics)
                .setChecked(controller.isCompactView())
                .setEnabled(engineOn));
        items.add(PluginUiItem.check(ID_COMPATIBILITY,
                        getString(R.string.PluginsCompatibilityMode),
                        R.drawable.msg_link2)
                .setChecked(controller.isCompatibilityMode())
                .setValue(getString(R.string.PluginsCompatibilityModeInfo))
                .setMultiline(true)
                .setEnabled(engineOn));
        items.add(PluginUiItem.check(ID_SAFE_MODE, getString(R.string.PluginsSafeMode),
                        R.drawable.msg_secret)
                .setChecked(safeMode)
                .setEnabled(ready));
        items.add(UItem.asShadow(getString(R.string.PluginsSafeModeSummary)));

        items.add(PluginUiItem.check(ID_UNSAFE_MODE, getString(R.string.PluginsUnsafeMode),
                        R.drawable.msg_warning)
                .setChecked(controller.isUnsafeMode())
                .setValue(getString(R.string.PluginsUnsafeModeInfo))
                .setMultiline(true)
                .setEnabled(engineOn && !safeMode));
        items.add(UItem.asShadow(getString(R.string.PluginsUnsafeModeSummary)));

        items.add(UItem.asHeader("Python SDK"));
        items.add(UItem.asButton(ID_SDK_VERSION, getString(R.string.PluginsPythonSdk))
                .setValue("v" + PluginsConstants.SDK_VERSION));
        items.add(UItem.asButton(ID_INSTALL_FROM_FILE, getString(R.string.PluginsInstallFromFile))
                .accent()
                .setIcon(R.drawable.msg_add)
                .setEnabled(ready));
        items.add(UItem.asShadow(getString(R.string.PluginsPythonSdkInfo)));

        items.add(UItem.asHeader(getString(R.string.PluginsLinks)));
        items.add(UItem.asButton(ID_DOCUMENTATION, getString(R.string.PluginsDocumentation))
                .setIcon(R.drawable.menu_intro));
        items.add(UItem.asShadow(getString(R.string.PluginsPoweredBy)));
    }

    private boolean matchesCheckedSetting(UItem item, View view, boolean current, boolean available) {
        if (!available || !item.enabled || !(view instanceof TextCheckCell) || !view.isEnabled()
                || ((TextCheckCell) view).itemId != item.id || ((TextCheckCell) view).isChecked() != item.checked
                || item.checked != current) {
            if (listView != null) listView.adapter.update(true);
            return false;
        }
        return true;
    }

    private void onItemClick(UItem item, View view, int position, float x, float y) {
        if (!item.enabled) {
            return;
        }
        PluginsController controller = PluginsController.getInstance();
        boolean ready = !controller.isReplacementRecoveryUnavailable();
        boolean engineOn = ready && controller.isEngineEnabled();
        boolean safeMode = controller.isSafeMode();
        if (item.id == ID_DEVELOPER_MODE) {
            if (!matchesCheckedSetting(item, view, controller.isDeveloperMode(), engineOn && !safeMode)) return;
            controller.setDeveloperMode(!item.checked);
        } else if (item.id == ID_COMPACT_VIEW) {
            if (!matchesCheckedSetting(item, view, controller.isCompactView(), engineOn)) return;
            controller.setCompactView(!item.checked);
        } else if (item.id == ID_COMPATIBILITY) {
            if (!matchesCheckedSetting(item, view, controller.isCompatibilityMode(), engineOn)) return;
            controller.setCompatibilityMode(!item.checked);
            BulletinFactory.of(this)
                    .createSimpleBulletin(R.raw.contact_check, getString(R.string.RestartRequired))
                    .show();
        } else if (item.id == ID_SAFE_MODE) {
            // Watchdog may have enabled Safe Mode while this settings screen
            // was showing the pre-recovery row. Do not undo that decision on a stale tap.
            if (!matchesCheckedSetting(item, view, safeMode, ready)) return;
            controller.setSafeMode(!item.checked);
            BulletinFactory.of(this)
                    .createSimpleBulletin(R.raw.contact_check, getString(R.string.RestartRequired))
                    .show();
        } else if (item.id == ID_UNSAFE_MODE) {
            if (!matchesCheckedSetting(item, view, controller.isUnsafeMode(), engineOn && !safeMode)) return;
            if (item.checked) {
                controller.setUnsafeMode(false);
            } else {
                confirmUnsafeMode();
                return;
            }
        } else if (item.id == ID_RETRY_HOOKS) {
            if (!ready) return;
            app.exteraless.plugins.xposed.XposedHooks.resetNativeHooksBroken();
            BulletinFactory.of(this)
                    .createSimpleBulletin(R.raw.contact_check, getString(R.string.RestartRequired))
                    .show();
        } else if (item.id == ID_INSTALL_FROM_FILE) {
            if (!ready) return;
            PluginsActivity.openPluginPicker(this);
            return;
        } else if (item.id == ID_DOCUMENTATION) {
            openUrl(DOCS_URL);
            return;
        } else {
            return;
        }
        if (listView != null) {
            listView.adapter.update(true);
        }
    }

    private void confirmUnsafeMode() {
        if (getParentActivity() == null) {
            return;
        }
        new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity())
                .setTitle(getString(R.string.PluginsUnsafeMode))
                .setMessage(getString(R.string.PluginsUnsafeModeConfirm))
                .setPositiveButton(getString(R.string.PluginsUnsafeModeEnable), (dialog, which) -> {
                    PluginsController controller = PluginsController.getInstance();
                    if (controller.isReplacementRecoveryUnavailable() || !controller.isEngineEnabled()
                            || controller.isSafeMode() || controller.isUnsafeMode()) {
                        if (listView != null) listView.adapter.update(true);
                        return;
                    }
                    controller.setUnsafeMode(true);
                    if (listView != null) {
                        listView.adapter.update(true);
                    }
                    BulletinFactory.of(this)
                            .createSimpleBulletin(R.raw.chats_infotip,
                                    getString(R.string.PluginsUnsafeModeOn))
                            .show();
                })
                .setNegativeButton(getString(R.string.Cancel), null)
                .makeRed(org.telegram.ui.ActionBar.AlertDialog.BUTTON_POSITIVE)
                .show();
    }

    private void openUrl(String url) {
        try {
            Browser.openUrl(getParentActivity(), url);
        } catch (Throwable t) {
            FileLog.e("PluginsInfoActivity: cannot open " + url, t);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (listView != null) {
            listView.adapter.update(false);
        }
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        if (listView != null) {
            listView.setPadding(0, 0, 0, bottom);
            listView.setClipToPadding(false);
        }
    }
}
