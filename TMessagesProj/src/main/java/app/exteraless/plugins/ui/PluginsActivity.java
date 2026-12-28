package app.exteraless.plugins.ui;


import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.PopupSwipeBackLayout;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.exteraless.plugins.Plugin;
import app.exteraless.plugins.PluginInstallHelper;
import app.exteraless.plugins.PluginSinkGate;
import app.exteraless.plugins.PluginsBackup;
import app.exteraless.plugins.PluginSortMode;
import app.exteraless.plugins.PluginsController;
import app.exteraless.plugins.PythonPluginsEngine;
import app.exteraless.plugins.PluginsWatchdog;
import app.exteraless.plugins.ui.components.PluginCell;
import app.exteraless.plugins.ui.components.PluginCellDelegate;
import app.exteraless.plugins.ui.components.PluginPermissionsDelegate;
import app.exteraless.plugins.ui.components.PluginSettingsLinkDelegate;

/**
 * Экран «Plugins». Порт
 * {@code com/exteragram/messenger/plugins/ui/PluginsActivity.java}.
 *
 * Устройство повторяет exteraGram: в шапке — поиск и кнопка (i), ведущая на
 * {@link PluginsInfoActivity}; в списке — крупный переключатель движка
 * ({@code UItem.asRippleCheck}) и сами плагины, а при пустом списке —
 * подсказка со ссылкой на канал. Настройки движка (developer/safe/compatibility)
 * живут на втором экране, а не свалены сюда: раньше всё было одним списком, и
 * это ощутимо расходилось с оригиналом.
 */
public class PluginsActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {

    private static final int MENU_SEARCH = 0;
    private static final int MENU_INFO = 1;
    private static final int MENU_OTHER = 10;
    private static final int MENU_EXPORT_LOGS = 3;
    private static final int MENU_CLEAR_LOGS = 4;
    private static final int MENU_EXPORT_PLUGINS = 5;
    private static final int MENU_IMPORT_PLUGINS = 6;
    private static final int MENU_INSTALL_HIDE_VIA_BOT = 7;

    private static final int ID_ENGINE_TOGGLE = -1;

    private static final int REQUEST_CODE_PICK_PLUGIN = 9781;
    private static final int REQUEST_CODE_IMPORT_PLUGINS = 9782;

    private UniversalRecyclerView listView;
    private final List<Plugin> plugins = new ArrayList<>();
    private PluginsEmptyCell emptyCell;
    private String searchQuery;
    private final Map<PluginSortMode, ActionBarMenuSubItem> sortItems = new EnumMap<>(PluginSortMode.class);
    private ActionBarMenuSubItem reverseOrderItem;
    private int backupImportGeneration;
    private PluginsBackup.RestoreSession pendingBackupRestore;
    private AlertDialog backupConfirmationDialog;
    private boolean resumeBackupConfirmation;
    private int pendingBackupError;
    private PluginsBackup.ImportResult pendingBackupResult;
    private final Map<String, Object> pendingPluginDisables = new HashMap<>();

    @Override
    public boolean onFragmentCreate() {
        if (!super.onFragmentCreate()) return false;
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.pluginsUpdated);
        return true;
    }

    @Override
    public void onFragmentDestroy() {
        backupImportGeneration++;
        discardPendingBackupRestore();
        pendingPluginDisables.clear();
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.pluginsUpdated);
        super.onFragmentDestroy();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id != NotificationCenter.pluginsUpdated || isFinished || fragmentView == null || listView == null) return;
        if (!isPaused()) showWatchdogNotices();
        refreshPlugins();
        updateRows();
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.OpenExteraPlugins));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_INFO) {
                    presentFragment(new PluginsInfoActivity());
                } else if (id == MENU_EXPORT_LOGS) {
                    exportPluginLogs();
                } else if (id == MENU_EXPORT_PLUGINS) {
                    exportPlugins();
                } else if (id == MENU_IMPORT_PLUGINS) {
                    openImportPicker();
                } else if (id == MENU_INSTALL_HIDE_VIA_BOT && getParentActivity() != null) {
                    app.exteraless.plugins.BundledPlugins.install(getParentActivity(), app.exteraless.plugins.BundledPlugins.HIDE_VIA_BOT);
                } else if (id == MENU_CLEAR_LOGS) {
                    app.exteraless.plugins.PluginLog.clear();
                    BulletinFactory.of(PluginsActivity.this)
                            .createSimpleBulletin(R.raw.done, getString(R.string.PluginsLogsCleared))
                            .show();
                }
            }
        });

        final ActionBarMenuItem search =
                actionBar.createMenu().addItem(MENU_SEARCH, R.drawable.outline_header_search)
                        .setIsSearchField(true);
        final ActionBarMenuItem infoButton = actionBar.createMenu().addItem(MENU_INFO, R.drawable.msg_info);
        final ActionBarMenuItem other = actionBar.createMenu().addItem(MENU_OTHER, R.drawable.ic_ab_other);
        search.setActionBarMenuItemSearchListener(
                new org.telegram.ui.ActionBar.ActionBarMenuItem.ActionBarMenuItemSearchListener() {
                    @Override
                    public void onSearchExpand() {
                        infoButton.setVisibility(View.GONE);
                        other.setVisibility(View.GONE);
                    }

                    @Override
                    public void onSearchCollapse() {
                        infoButton.setVisibility(View.VISIBLE);
                        other.setVisibility(View.VISIBLE);
                        searchQuery = null;
                        updateRows();
                    }

                    @Override
                    public void onTextChanged(android.widget.EditText editText) {
                        searchQuery = editText.getText().toString();
                        updateRows();
                    }
                });
        search.setSearchFieldHint(getString(R.string.Search));
        addSortSubmenu(other);
        if (app.exteraless.plugins.BundledPlugins.installed(app.exteraless.plugins.BundledPlugins.HIDE_VIA_BOT) == null) {
            other.addSubItem(MENU_INSTALL_HIDE_VIA_BOT, R.drawable.msg_download,
                    app.exteraless.plugins.BundledPlugins.HIDE_VIA_BOT.title());
        }
        other.addSubItem(MENU_EXPORT_PLUGINS, R.drawable.msg_shareout, getString(R.string.PluginsExportAll));
        other.addSubItem(MENU_IMPORT_PLUGINS, R.drawable.msg_download, getString(R.string.PluginsImportAll));
        other.addSubItem(MENU_EXPORT_LOGS, R.drawable.msg_share, getString(R.string.PluginsExportLogs));
        other.addSubItem(MENU_CLEAR_LOGS, R.drawable.msg_delete, getString(R.string.PluginsClearLogs));

        FrameLayout contentView = new FrameLayout(context);
        contentView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));

        refreshPlugins();
        emptyCell = new PluginsEmptyCell(context, getCurrentAccount());
        listView = new UniversalRecyclerView(this, this::fillItems, this::onItemClick,
                this::onItemLongClick) {
            @Override
            protected boolean canHighlightChildAt(View child, float x, float y) {
                return !(child instanceof PluginCell)
                        && super.canHighlightChildAt(child, x, y);
            }
        };
        listView.setSettingsSections();
        listView.adapter.setApplyBackground(false);
        contentView.addView(listView,
                LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        if (!applyStandaloneSettingsHeader(listView)) {
            actionBar.setAdaptiveBackground(listView);
        }

        fragmentView = contentView;
        return fragmentView;
    }

    // ---------- список ----------

    /** Only refresh the registry snapshot. Source scans belong on a worker. */
    private void refreshPlugins() {
        PluginsController controller = PluginsController.getInstance();
        plugins.clear();
        plugins.addAll(controller.getPluginsSnapshot());
        final Set<String> pinnedIds = new HashSet<>();
        for (Plugin plugin : plugins) {
            if (controller.isPluginPinned(plugin.id)) {
                pinnedIds.add(plugin.id);
            }
        }
        final Comparator<Plugin> order = controller.getSortMode().comparator(plugins, controller.isSortReversed());
        plugins.sort((a, b) -> {
            // Закреплённые — наверх: список плагинов растёт, и нужные иначе
            // тонут среди остальных по алфавиту.
            boolean pinnedA = pinnedIds.contains(a.id);
            boolean pinnedB = pinnedIds.contains(b.id);
            if (pinnedA != pinnedB) {
                return pinnedA ? -1 : 1;
            }
            return order.compare(a, b);
        });
    }

    private void addSortSubmenu(ActionBarMenuItem menu) {
        final PopupSwipeBackLayout swipeBack = menu.getPopupLayout().getSwipeBack();
        final ActionBarPopupWindow.ActionBarPopupWindowLayout sortLayout =
                new ActionBarPopupWindow.ActionBarPopupWindowLayout(menu.getContext(), 0, getResourceProvider());
        sortLayout.setFitItems(true);
        ActionBarMenuItem.addItem(sortLayout, R.drawable.msg_arrow_back, getString(R.string.Back), false, getResourceProvider())
                .setOnClickListener(view -> swipeBack.closeForeground());
        ActionBarMenuItem.addColoredGap(sortLayout, getResourceProvider());
        for (PluginSortMode mode : PluginSortMode.values()) {
            sortItems.put(mode, addSortAction(menu, sortLayout, mode.titleRes, () -> selectSortMode(mode)));
        }
        ActionBarMenuItem.addColoredGap(sortLayout, getResourceProvider());
        reverseOrderItem = addSortAction(menu, sortLayout, R.string.ReverseOrder, this::toggleSortReversed);
        updateSortChecks();
        menu.addSwipeBackItem(R.drawable.msg_contacts_name, null, getString(R.string.PluginsSort), sortLayout);
    }

    private ActionBarMenuSubItem addSortAction(ActionBarMenuItem menu, ActionBarPopupWindow.ActionBarPopupWindowLayout layout, int titleRes, Runnable action) {
        final ActionBarMenuSubItem item = ActionBarMenuItem.addItem(layout, 0, getString(titleRes), true, getResourceProvider());
        item.setOnClickListener(view -> {
            action.run();
            menu.closeSubMenu();
        });
        return item;
    }

    private void updateSortChecks() {
        final PluginsController controller = PluginsController.getInstance();
        final PluginSortMode current = controller.getSortMode();
        for (Map.Entry<PluginSortMode, ActionBarMenuSubItem> entry : sortItems.entrySet()) {
            entry.getValue().setChecked(entry.getKey() == current);
        }
        reverseOrderItem.setChecked(controller.isSortReversed());
    }

    private void selectSortMode(PluginSortMode mode) {
        PluginsController.getInstance().setSortMode(mode);
        applySort();
    }

    private void toggleSortReversed() {
        final PluginsController controller = PluginsController.getInstance();
        controller.setSortReversed(!controller.isSortReversed());
        applySort();
    }

    private void applySort() {
        updateSortChecks();
        refreshPlugins();
        updateRows();
    }

    private List<Plugin> visiblePlugins() {
        if (TextUtils.isEmpty(searchQuery)) {
            return plugins;
        }
        String query = searchQuery.toLowerCase(Locale.ROOT);
        List<Plugin> filtered = new ArrayList<>();
        for (Plugin plugin : plugins) {
            if (plugin.getDisplayName().toLowerCase(Locale.ROOT).contains(query)
                    || (plugin.id != null && plugin.id.toLowerCase(Locale.ROOT).contains(query))) {
                filtered.add(plugin);
            }
        }
        return filtered;
    }

    private void exportPlugins() {
        final android.app.Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
            final File file = app.exteraless.plugins.PluginsBackup.export();
            AndroidUtilities.runOnUIThread(() -> {
                if (file == null) {
                    BulletinFactory.of(this).createErrorBulletin(getString(R.string.PluginsNotFound)).show();
                    return;
                }
                tw.nekomimi.nekogram.utils.ShareUtil.shareFile(activity, file);
            });
        });
    }

    private void openImportPicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQUEST_CODE_IMPORT_PLUGINS);
        } catch (Exception e) {
            FileLog.e("PluginsActivity: no document picker", e);
        }
    }

    private void discardPendingBackupRestore() {
        PluginsBackup.RestoreSession session = pendingBackupRestore;
        pendingBackupRestore = null;
        pendingBackupError = 0;
        pendingBackupResult = null;
        resumeBackupConfirmation = false;
        AlertDialog dialog = backupConfirmationDialog;
        backupConfirmationDialog = null;
        if (session != null) session.discard();
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }

    private void importPluginsFromUri(Uri uri) {
        Activity activity = getParentActivity();
        if (isFinished || activity == null || PluginSinkGate.refuseFromPlugin("restorePluginBackup", false)) return;
        final int generation = ++backupImportGeneration;
        discardPendingBackupRestore();
        if (PluginsController.getInstance().isReplacementRecoveryUnavailable()) {
            pendingBackupError = R.string.PluginsOperationBusy;
            deliverPendingBackupUi();
            return;
        }
        final Context context = activity.getApplicationContext();
        WeakReference<PluginsActivity> target = new WeakReference<>(this);
        boolean queued;
        try {
            queued = org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
                PluginsBackup.RestoreSession prepared = null;
                try (InputStream input = context.getContentResolver().openInputStream(uri)) {
                    prepared = PluginsBackup.prepareRestore(context, input);
                } catch (Exception e) {
                    if (prepared != null) prepared.discard();
                    prepared = null;
                    FileLog.e("PluginsActivity: cannot read backup", e);
                }
                final PluginsBackup.RestoreSession session = prepared;
                AndroidUtilities.runOnUIThread(() -> {
                    PluginsActivity fragment = target.get();
                    if (fragment == null || fragment.isFinished || generation != fragment.backupImportGeneration) {
                        if (session != null) session.discard();
                        return;
                    }
                    fragment.pendingBackupRestore = session;
                    if (session == null) fragment.pendingBackupError = R.string.PluginsImportInvalid;
                    fragment.deliverPendingBackupUi();
                });
            });
        } catch (Exception e) {
            FileLog.e("PluginsActivity: cannot queue backup preparation", e);
            queued = false;
        }
        if (!queued) {
            pendingBackupError = R.string.PluginsOperationBusy;
            deliverPendingBackupUi();
        }
    }

    private void deliverPendingBackupUi() {
        if (!canShowBackupResult() || backupConfirmationDialog != null) return;
        Dialog visible = getVisibleDialog();
        // Keep the request on this fragment, but do not displace another prompt.
        if (visible != null && visible.isShowing()) return;
        if (pendingBackupRestore != null) {
            showBackupRestoreConfirmation(backupImportGeneration, pendingBackupRestore);
        } else if (pendingBackupError != 0) {
            final int error = pendingBackupError;
            pendingBackupError = 0;
            BulletinFactory.of(this).createErrorBulletin(getString(error)).show();
        } else if (pendingBackupResult != null) {
            final PluginsBackup.ImportResult result = pendingBackupResult;
            pendingBackupResult = null;
            showBackupRestoreResult(backupImportGeneration, result);
        }
    }

    private void postPendingBackupUi() {
        if (pendingBackupRestore == null && pendingBackupError == 0 && pendingBackupResult == null) return;
        WeakReference<PluginsActivity> target = new WeakReference<>(this);
        AndroidUtilities.runOnUIThread(() -> {
            PluginsActivity fragment = target.get();
            if (fragment != null) fragment.deliverPendingBackupUi();
        });
    }

    private void showBackupRestoreConfirmation(int generation, PluginsBackup.RestoreSession session) {
        Activity activity = getParentActivity();
        List<PluginsBackup.Entry> entries = session.getEntries();
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < entries.size() && i < 12; i++) {
            names.append("\n• ").append(entries.get(i).name);
        }
        if (entries.size() > 12) names.append("\n…");
        WeakReference<PluginsActivity> target = new WeakReference<>(this);
        boolean shown = false;
        try {
            AlertDialog dialog = new AlertDialog.Builder(activity)
                    .setTitle(getString(R.string.PluginsImportAll))
                    .setMessage(LocaleController.formatString(R.string.PluginsImportConfirm, entries.size()) + "\n" + names)
                    .setPositiveButton(getString(R.string.Import), (d, w) -> {
                        if (!canShowBackupResult() || generation != backupImportGeneration
                                || d != backupConfirmationDialog || pendingBackupRestore != session) return;
                        if (session.importAll(result -> {
                            PluginsActivity fragment = target.get();
                            if (fragment != null) fragment.finishBackupRestore(generation, result);
                        })) {
                            // A claimed restore owns its files and must not be re-confirmed.
                            pendingBackupRestore = null;
                        } else {
                            pendingBackupError = R.string.PluginsOperationBusy;
                        }
                    })
                    .setNegativeButton(getString(R.string.Cancel), null)
                    .create();
            backupConfirmationDialog = dialog;
            shown = showDialog(dialog, ignored -> {
                if (backupConfirmationDialog != dialog) return;
                backupConfirmationDialog = null;
                final boolean restoreOnResume = resumeBackupConfirmation && generation == backupImportGeneration;
                resumeBackupConfirmation = false;
                if (!restoreOnResume && pendingBackupRestore == session) {
                    pendingBackupRestore = null;
                    session.discard();
                }
                postPendingBackupUi();
            }) != null;
        } catch (Exception e) {
            FileLog.e("PluginsActivity: cannot show backup confirmation", e);
        } finally {
            if (!shown) {
                backupConfirmationDialog = null;
                if (pendingBackupRestore == session) pendingBackupRestore = null;
                session.discard();
                if (canShowBackupResult()) {
                    BulletinFactory.of(this).createErrorBulletin(getString(R.string.PluginsOperationBusy)).show();
                }
            }
        }
    }

    private void finishBackupRestore(int generation, PluginsBackup.ImportResult result) {
        if (isFinished || generation != backupImportGeneration) return;
        pendingBackupResult = result;
        deliverPendingBackupUi();
    }

    private void showBackupRestoreResult(int generation, PluginsBackup.ImportResult result) {
        refreshPlugins();
        updateRows();
        String summary = LocaleController.formatString(R.string.PluginsImportDone, result.imported, result.total);
        if (result.imported == result.total && result.stopKind == PluginsBackup.StopKind.NONE && result.failures.isEmpty()) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.contact_check, summary).show();
            return;
        }
        // Results never replace a confirmation with a modal report. The user
        // can explicitly open the per-plugin details from the bulletin.
        BulletinFactory.of(this).createSimpleBulletin(R.raw.error,
                summary, backupStopText(result.stopKind, false), getString(R.string.MoreInfo),
                () -> {
                    if (generation == backupImportGeneration) showBackupRestoreReport(result);
                }).show();
    }

    private boolean canShowBackupResult() {
        return !isFinished && !isPaused() && !inTransitionAnimation && fragmentView != null && listView != null
                && getParentActivity() != null && isLastFragment() && !getParentLayout().isSwipeInProgress()
                && !getParentLayout().isTransitionAnimationInProgress();
    }

    @Override
    public boolean dismissDialogOnPause(Dialog dialog) {
        final boolean dismiss = super.dismissDialogOnPause(dialog);
        if (dismiss && dialog == backupConfirmationDialog && pendingBackupRestore != null) {
            // Close the visible modal while covered; keep the unclaimed session.
            resumeBackupConfirmation = true;
        }
        return dismiss;
    }

    @Override
    protected void onDialogDismiss(Dialog dialog) {
        super.onDialogDismiss(dialog);
        // BaseFragment clears its visible-dialog pointer after this callback.
        postPendingBackupUi();
    }

    @Override
    public void onBecomeFullyVisible() {
        super.onBecomeFullyVisible();
        postPendingBackupUi();
    }

    @Override
    public void prepareFragmentToSlide(boolean topFragment, boolean beginSlide) {
        super.prepareFragmentToSlide(topFragment, beginSlide);
        if (!beginSlide) postPendingBackupUi();
    }

    private String backupStopText(PluginsBackup.StopKind kind, boolean detailed) {
        switch (kind) {
            case SAFE_MODE:
                return getString(detailed ? R.string.PluginsImportSafeModeDetail : R.string.PluginsImportSafeModeHold);
            case ENGINE_OFF:
                return getString(detailed ? R.string.PluginsImportEngineOffDetail : R.string.PluginsImportEngineOffHold);
            case ENGINE_BUSY:
                return getString(R.string.PluginsImportEngineBusyHold);
            case RECOVERY:
                return getString(detailed ? R.string.PluginsRecoveryRequired : R.string.PluginsImportRecoveryHold);
            case SOURCE_CONFLICT:
                return getString(detailed ? R.string.PluginsImportSourceConflictDetail : R.string.PluginsImportSourceConflictHold);
            case OTHER:
                return getString(R.string.PluginsImportStopped);
            case NONE:
            default:
                return getString(R.string.PluginsImportIncomplete);
        }
    }

    private static String boundedBackupDetail(String text, int limit) {
        if (text == null) return "";
        // Keep untrusted manifest/error text plain and bounded before rendering.
        if (text.length() > limit) text = text.substring(0, limit) + "…";
        return text.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ').trim();
    }

    private String buildBackupRestoreReport(PluginsBackup.ImportResult result, int maxFailures, int detailLimit) {
        StringBuilder report = new StringBuilder(LocaleController.formatString(
                R.string.PluginsImportDone, result.imported, result.total));
        if (result.preflightBlocked) report.append("\n\n").append(getString(R.string.PluginsImportNoAttempt));
        if (result.stopKind != PluginsBackup.StopKind.NONE) {
            report.append("\n\n").append(backupStopText(result.stopKind, true));
        }
        String reason = boundedBackupDetail(result.stopReason, detailLimit);
        if (!reason.isEmpty()) report.append("\n\n").append(reason);
        if (!result.failures.isEmpty()) {
            report.append("\n\n").append(getString(R.string.PluginsImportFailureDetails));
            int shown = Math.min(maxFailures, result.failures.size());
            for (int i = 0; i < shown; i++) {
                PluginsBackup.Failure failure = result.failures.get(i);
                String id = boundedBackupDetail(failure.id, 80);
                String error = boundedBackupDetail(failure.reason, detailLimit);
                report.append("\n• ").append(id.isEmpty() ? "?" : id).append(": ")
                        .append(error.isEmpty() ? getString(R.string.UnknownError) : error);
            }
            int omitted = result.failures.size() - shown;
            if (omitted > 0) report.append('\n').append(LocaleController.formatString(R.string.PluginsImportMoreFailures, omitted));
        }
        return report.toString();
    }

    private void showBackupRestoreReport(PluginsBackup.ImportResult result) {
        // A later restore's pending confirmation must never be dismissed by an
        // older result. Wait for the user to finish that confirmation first.
        if (!canShowBackupResult() || pendingBackupRestore != null) return;
        Activity activity = getParentActivity();
        showDialog(new AlertDialog.Builder(activity)
                .setTitle(getString(R.string.PluginsImportResult))
                .setMessage(buildBackupRestoreReport(result, 8, 320))
                .setNeutralButton(getString(R.string.PluginsInstallCopyReport), (d, w) -> {
                    if (!canShowBackupResult()) return;
                    AndroidUtilities.addToClipboard(buildBackupRestoreReport(result, 100, 1000));
                    BulletinFactory.of(this).createCopyBulletin(getString(R.string.TextCopied)).show();
                })
                .setPositiveButton(getString(R.string.OK), null)
                .create());
    }

    private void exportPluginLogs() {
        final android.app.Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
            final File file = app.exteraless.plugins.PluginLog.export();
            AndroidUtilities.runOnUIThread(() -> {
                if (file == null) {
                    BulletinFactory.of(this).createErrorBulletin(getString(R.string.ErrorOccurred)).show();
                    return;
                }
                tw.nekomimi.nekogram.utils.ShareUtil.shareFile(activity, file);
            });
        });
    }

    private boolean addEngineToggleRow(ArrayList<UItem> items, PluginsController controller) {
        if (controller.isReplacementRecoveryUnavailable()) {
            // Recovery is not a user decision to turn the engine off. Keep the
            // requested switch state visible but disabled until the gate settles.
            items.add(PluginUiItem.engineToggle(ID_ENGINE_TOGGLE,
                    getString(R.string.EnablePluginsEngine), controller.isEngineRequested()).setEnabled(false));
            items.add(UItem.asShadow(getString(controller.isReplacementRecoveryPending()
                    ? R.string.PluginsRecoveryInProgress : R.string.PluginsRecoveryRequired)));
            return false;
        }
        boolean enabled = controller.isEngineEnabled();
        items.add(PluginUiItem.engineToggle(ID_ENGINE_TOGGLE, getString(R.string.EnablePluginsEngine), enabled));
        return enabled;
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        PluginsController controller = PluginsController.getInstance();
        boolean engineEnabled = addEngineToggleRow(items, controller);
        if (!engineEnabled) {
            return;
        }
        items.add(UItem.asSpace(dp(8)));

        List<Plugin> visible = visiblePlugins();
        if (visible.isEmpty()) {
            CharSequence hint = TextUtils.isEmpty(searchQuery)
                    ? withUsernameLink(getString(R.string.PluginsEmptyHint))
                    : getString(R.string.PluginsNotFound);
            emptyCell.setState(engineEnabled, hint, listView != null);
            items.add(PluginUiItem.fullscreen(emptyCell, dp(74), true));
            return;
        }
        for (Plugin plugin : visible) {
            items.add(PluginCell.Factory.asPlugin(plugin, new PluginRowDelegate(plugin)));
        }
    }

    /**
     * Делает @username в подсказке кликабельной ссылкой на канал.
     * exteraGram зовёт свой LocaleUtils.formatWithUsernames; у нас такого хелпера
     * нет, а тянуть его целиком ради одной строки незачем.
     */
    private CharSequence withUsernameLink(String text) {
        SpannableStringBuilder builder = new SpannableStringBuilder(text);
        Matcher matcher = Pattern.compile("@([A-Za-z][A-Za-z0-9_]{3,31})").matcher(text);
        while (matcher.find()) {
            final String username = matcher.group(1);
            builder.setSpan(new ClickableSpan() {
                @Override
                public void onClick(View widget) {
                    Browser.openUrl(getParentActivity(), "https://t.me/" + username);
                }

                @Override
                public void updateDrawState(android.text.TextPaint ds) {
                    super.updateDrawState(ds);
                    ds.setUnderlineText(false);
                }
            }, matcher.start(), matcher.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return builder;
    }


    // ---------- действия карточки ----------

    /**
     * Кнопки под описанием плагина. Раньше всё это жило в меню по долгому
     * нажатию: пункт, о существовании которого нельзя догадаться.
     */
    private final class PluginRowDelegate implements PluginCellDelegate, PluginPermissionsDelegate, PluginSettingsLinkDelegate {

        private final Plugin plugin;

        PluginRowDelegate(Plugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public void togglePlugin(View view) {
            PluginsActivity.this.togglePlugin(plugin);
        }

        @Override
        public void sharePlugin() {
            PluginsActivity.this.sharePlugin(plugin);
        }

        @Override
        public void pinPlugin(View view) {
            togglePluginPin(plugin);
        }

        @Override
        public void openPluginSettings() {
            PythonPluginsEngine.getInstance().openPluginSettings(plugin, PluginsActivity.this);
        }

        @Override
        public void copyPluginSettingsLink() {
            AndroidUtilities.addToClipboard(PluginsController.settingsLink(plugin.id, null));
            if (AndroidUtilities.shouldShowClipboardToast()) {
                org.telegram.ui.Components.BulletinFactory.of(PluginsActivity.this).createCopyLinkBulletin().show();
            }
        }

        @Override
        public void openPluginPermissions() {
            if (!PluginsController.getInstance().isMalformedPluginSource(plugin.id)) {
                presentFragment(new PluginPermissionsActivity(plugin.id));
            }
        }

        @Override
        public void deletePlugin() {
            showDeleteDialog(plugin);
        }

        @Override
        public void openInExternalApp() {
        }

        @Override
        public boolean canOpenInExternalApp() {
            return false;
        }
    }

    /**
     * Отдать файл плагина наружу.
     *
     * Копируем в кэш, а не отдаём из filesDir/plugins: FileProvider наружу
     * этот каталог не публикует, а расширять ему видимость ради «поделиться»
     * значит открыть чужим приложениям всю папку плагинов.
     */
    private void sharePlugin(Plugin plugin) {
        Activity activity = getParentActivity();
        if (activity == null || plugin == null || plugin.path == null) {
            return;
        }
        try {
            File source = new File(plugin.path);
            if (!source.exists()) {
                return;
            }
            File dir = new File(activity.getCacheDir(), "share");
            dir.mkdirs();
            String ext = source.getName().contains(".")
                    ? source.getName().substring(source.getName().lastIndexOf('.'))
                    : ".plugin";
            if (ext.equalsIgnoreCase(".py")) {
                ext = ".plugin";
            }
            File copy = new File(dir, plugin.id + ext);
            try (InputStream in = new java.io.FileInputStream(source);
                 FileOutputStream out = new FileOutputStream(copy)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                }
            }
            Uri uri = androidx.core.content.FileProvider.getUriForFile(activity,
                    org.telegram.messenger.ApplicationLoader.getApplicationId() + ".provider", copy);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(Intent.createChooser(intent,
                    getString(R.string.PluginsShare)));
        } catch (Exception e) {
            FileLog.e("PluginsActivity: cannot share plugin", e);
        }
    }

    /** The visible state of a failed load remains OFF and can still be retried. */
    private void togglePlugin(Plugin plugin) {
        PluginsController controller = PluginsController.getInstance();
        if (!controller.isEngineEnabled() || !canShowPluginToggleResult()) {
            return;
        }
        final String pluginId = plugin.id;
        // A durable disable may have changed the row before teardown completes.
        // Another tap must not turn it back on while that request is pending,
        // or after an incomplete teardown leaves its durable OFF marker set.
        if (pendingPluginDisables.containsKey(pluginId) || controller.isPluginDisableUnfinished(pluginId)
                || plugin.isEnabled()) {
            requestPluginDisable(controller, pluginId);
            return;
        }
        if (PluginInstallHelper.showAppVersionReviewIfNeeded(getParentActivity(), plugin)) {
            return;
        }
        WeakReference<PluginsActivity> target = new WeakReference<>(this);
        controller.setPluginEnabled(pluginId, true, failedId -> {
            PluginsActivity fragment = target.get();
            if (fragment == null || !fragment.canShowPluginToggleResult()) return;
            Plugin updated = controller.getPlugin(pluginId);
            fragment.refreshPlugins();
            fragment.updateRows();
            if (updated != null && updated.enabled && updated.loadError != null) {
                fragment.showPluginInfo(updated);
            } else if (failedId != null) {
                BulletinFactory.of(fragment).createErrorBulletin(
                        LocaleController.formatString(R.string.PluginEnableFailed, pluginId)).show();
            }
        });
    }

    private boolean canShowPluginToggleResult() {
        Activity activity = getParentActivity();
        return !isFinished && !isPaused() && fragmentView != null && listView != null &&
                activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }

    private void requestPluginDisable(PluginsController controller, String pluginId) {
        if (pendingPluginDisables.containsKey(pluginId)) {
            showPluginDisablePending(pluginId);
            return;
        }
        final Object request = new Object();
        pendingPluginDisables.put(pluginId, request);
        WeakReference<PluginsActivity> target = new WeakReference<>(this);
        controller.setPluginEnabled(pluginId, false, failedId -> {
            // A failure is significant even if the manager is no longer visible.
            if (failedId != null) FileLog.w("PluginsActivity: disable did not complete for " + pluginId);
            PluginsActivity fragment = target.get();
            if (fragment == null || fragment.pendingPluginDisables.get(pluginId) != request) return;
            fragment.pendingPluginDisables.remove(pluginId);
            if (!fragment.canShowPluginToggleResult()) return;
            fragment.refreshPlugins();
            fragment.updateRows();
            if (failedId != null) {
                BulletinFactory.of(fragment).createErrorBulletin(
                        LocaleController.formatString(R.string.PluginDisableFailed, pluginId)).show();
            }
        });
        // Keep ordinary successful user toggles quiet; only announce waiting if
        // the terminal result has not arrived. No claim that running code stopped.
        AndroidUtilities.runOnUIThread(() -> {
            PluginsActivity fragment = target.get();
            if (fragment != null && fragment.pendingPluginDisables.get(pluginId) == request
                    && fragment.canShowPluginToggleResult()) {
                fragment.showPluginDisablePending(pluginId);
            }
        }, 500);
    }

    private void showPluginDisablePending(String pluginId) {
        BulletinFactory.of(this).createSimpleBulletin(R.raw.chats_infotip,
                LocaleController.formatString(R.string.PluginDisablePending, pluginId)).show();
    }

    public void refreshAfterInstall() {
        if (isFinished) return;
        refreshPlugins();
        updateRows();
    }

    private void updateRows() {
        if (listView != null) {
            listView.adapter.update(true);
        }
    }

    // ---------- клики ----------

    private void togglePluginPin(Plugin plugin) {
        PluginsController controller = PluginsController.getInstance();
        boolean pinned = !controller.isPluginPinned(plugin.id);
        boolean accepted = controller.trySetPluginPinned(plugin.id, pinned);
        refreshPlugins();
        updateRows();
        if (getContext() == null) return;
        if (!accepted) {
            BulletinFactory.of(this).createErrorBulletin(getString(controller.isReplacementRecoveryUnavailable()
                    ? R.string.PluginsRecoveryRequired : R.string.PluginsOperationBusy)).show();
            return;
        }
        BulletinFactory.of(this).createSimpleBulletin(pinned ? R.raw.ic_pin : R.raw.ic_unpin,
                getString(pinned ? R.string.PluginsPinned : R.string.PluginsUnpinned)).show();
    }

    private void toggleEngine(UItem item, View view) {
        PluginsController controller = PluginsController.getInstance();
        if (controller.isReplacementRecoveryUnavailable()) {
            refreshPlugins();
            updateRows();
            return;
        }
        // The adapter can contain the new row while the tapped view still
        // displays the old one. Never invert an unseen master-switch state.
        if (!item.enabled || !(view instanceof TextCheckCell) || !view.isEnabled()
                || ((TextCheckCell) view).isChecked() != item.checked
                || item.checked != controller.isEngineEnabled()) {
            refreshPlugins();
            updateRows();
            return;
        }
        controller.setEngineEnabled(!item.checked);
        // The controller publishes again after the asynchronous startup scan.
        refreshPlugins();
        updateRows();
    }

    private void onItemClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_ENGINE_TOGGLE) {
            toggleEngine(item, view);
            return;
        }
        // По карточке кликов не ждём: у неё свои кнопки и свой тумблер.
        // Когда здесь стояло переключение, один тап по тумблеру доходил и до
        // него, и до строки списка — плагин включался и тут же выключался
        // обратно, а в prefs оставалось false при уже загруженном модуле.
    }

    private boolean onItemLongClick(UItem item, View view, int position, float x, float y) {
        Plugin plugin = pluginOf(item);
        if (plugin == null) {
            return false;
        }
        showPluginMenu(plugin);
        return true;
    }

    private Plugin pluginOf(UItem item) {
        if (!(item.object instanceof Plugin)) {
            return null;
        }
        return PluginsController.getInstance().getPlugin(((Plugin) item.object).id);
    }

    // ---------- диалоги ----------

    private void showPluginInfo(Plugin plugin) {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        SpannableStringBuilder message = new SpannableStringBuilder();
        if (!TextUtils.isEmpty(plugin.description)) {
            message.append(com.exteragram.messenger.utils.text.LocaleUtils
                    .fullyFormatText(plugin.description)).append("\n\n");
        }
        message.append(plugin.getSubtitle());
        if (plugin.requirements != null && !plugin.requirements.isEmpty()) {
            message.append('\n').append(getString(R.string.PluginsInfoRequirements))
                    .append(": ").append(TextUtils.join(", ", plugin.requirements));
        }
        if (plugin.loadError != null) {
            message.append('\n').append(plugin.loadError);
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle(plugin.getDisplayName())
                .setMessage(message)
                .setPositiveButton(getString(R.string.OK), null);
        // Разбираться с падением будет автор плагина в другом чате — отдаём
        // ему traceback целиком, а на экране оставляем короткую строку.
        final String report = plugin.loadDebug != null ? plugin.loadDebug : plugin.loadError;
        if (report != null && !report.isEmpty()) {
            builder.setNeutralButton(getString(R.string.PluginsInstallCopyReport),
                    (dialog, which) -> {
                        AndroidUtilities.addToClipboard(report);
                        BulletinFactory.of(this).createCopyBulletin(
                                getString(R.string.TextCopied)).show();
                    });
        }
        showDialog(builder.create());
    }

    private void showPluginMenu(Plugin plugin) {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        PluginsController controller = PluginsController.getInstance();
        ArrayList<CharSequence> labels = new ArrayList<>();
        ArrayList<Integer> actions = new ArrayList<>();
        boolean quarantined = controller.isMalformedPluginSource(plugin.id);
        if (!quarantined && plugin.hasSettings && plugin.loaded) {
            labels.add(getString(R.string.PluginsMenuOpenSettings));
            actions.add(0);
        }
        if (!quarantined && controller.isDeveloperMode() && controller.isEngineEnabled() && !controller.isSafeMode() && plugin.enabled) {
            labels.add(getString(R.string.PluginsMenuReload));
            actions.add(1);
        }
        // Разрешения — рядом с настройками плагина: это второе, что о плагине
        // хотят узнать после того, что он умеет настраивать.
        if (!quarantined) {
            labels.add(getString(R.string.PluginPermissions));
            actions.add(4);
        }
        labels.add(getString(R.string.PluginsMenuInfo));
        actions.add(5);
        if (!quarantined) {
            labels.add(getString(R.string.PluginsMenuCopyId));
            actions.add(2);
        }
        labels.add(getString(R.string.PluginsMenuDelete));
        actions.add(3);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle(plugin.getDisplayName());
        builder.setItems(labels.toArray(new CharSequence[0]), (dialog, which) -> {
            int action = actions.get(which);
            if (action == 0) {
                PythonPluginsEngine.getInstance().openPluginSettings(plugin, this);
            } else if (action == 1) {
                requestPluginReload(plugin.id);
            } else if (action == 2) {
                AndroidUtilities.addToClipboard(plugin.id);
            } else if (action == 3) {
                showDeleteDialog(plugin);
            } else if (action == 4) {
                presentFragment(new PluginPermissionsActivity(plugin.id));
            } else if (action == 5) {
                showPluginInfo(plugin);
            }
        });
        showDialog(builder.create());
    }

    private void requestPluginReload(String pluginId) {
        WeakReference<PluginsActivity> reference = new WeakReference<>(this);
        PluginsController.getInstance().reloadPluginWithResult(pluginId, result -> {
            PluginsActivity activity = reference.get();
            if (activity == null || activity.isFinished || activity.isPaused()) return;
            activity.refreshPlugins();
            activity.updateRows();
            PluginPermissionsActivity.showReloadFeedback(activity, result, false);
        });
    }

    private long deleteDialogGeneration;

    private void showDeleteDialog(Plugin plugin) {
        if (isFinished || isPaused() || getParentActivity() == null) return;
        PluginsController controller = PluginsController.getInstance();
        final String rowId = plugin.id;
        final boolean malformed = controller.isMalformedPluginSource(rowId);
        if (malformed ? controller.isMalformedUninstallPending(rowId) : controller.isInstalledUninstallPending(rowId)) {
            BulletinFactory.of(this).createErrorBulletin(getString(R.string.PluginsOperationBusy)).show();
            return;
        }
        final long request = ++deleteDialogGeneration;
        if (malformed) {
            showDeleteConfirmation(rowId, true, controller.getMalformedCleanupId(rowId),
                    controller.getMalformedSourceDigest(rowId), null);
            return;
        }
        // Static preview binds this dialog to the real registered file, not just
        // the ID from a stale row. It must not hash an archive on the UI thread.
        WeakReference<PluginsActivity> target = new WeakReference<>(this);
        WeakReference<android.app.Dialog> origin = new WeakReference<>(getVisibleDialog());
        boolean queued = controller.prepareInstalledUninstallReview(rowId, plugin, review -> {
            PluginsActivity fragment = target.get();
            if (fragment == null || fragment.isFinished || fragment.isPaused() || fragment.fragmentView == null
                    || fragment.listView == null || fragment.getParentActivity() == null || fragment.deleteDialogGeneration != request) return;
            // The originating menu may still be dismissing. Never replace a
            // different dialog which the user opened while previewing.
            android.app.Dialog visible = fragment.getVisibleDialog();
            if (visible != null && visible != origin.get() && visible.isShowing()) return;
            if (review == null) fragment.finishDeleteResult(false, true);
            else fragment.showDeleteConfirmation(rowId, false, null, null, review);
        });
        if (!queued) finishDeleteResult(false, true);
    }

    private void showDeleteConfirmation(String rowId, boolean malformed, String cleanupId, String reviewedDigest,
                                        PluginsController.InstalledUninstallReview review) {
        Activity activity = getParentActivity();
        if (activity == null || isFinished || isPaused() || (!malformed && review == null)) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle(getString(R.string.PluginsMenuDelete));
        PluginsController controller = PluginsController.getInstance();
        if (cleanupId != null) {
            builder.setMessage(LocaleController.formatString(R.string.PluginsDeleteMalformedStateConfirm,
                    rowId, cleanupId));
        } else {
            int confirmation = malformed ? R.string.PluginsDeleteMalformedFileConfirm : R.string.PluginsDeleteConfirm;
            builder.setMessage(LocaleController.formatString(confirmation, malformed ? rowId : review.getDisplayName()));
        }
        final boolean[] submitted = {false};
        builder.setPositiveButton(getString(R.string.Delete), (dialog, which) -> {
            if (submitted[0] || isFinished || isPaused()) return;
            submitted[0] = true;
            // The worker may finish after this fragment has left the stack.
            WeakReference<PluginsActivity> target = new WeakReference<>(this);
            org.telegram.messenger.Utilities.Callback<Boolean> callback = removed -> {
                PluginsActivity fragment = target.get();
                if (fragment != null) fragment.finishDeleteResult(removed, !malformed);
            };
            boolean queued = malformed ? controller.uninstallMalformedSourceAsync(rowId, cleanupId, reviewedDigest, callback)
                    : controller.uninstallInstalledSourceAsync(review, callback);
            if (!queued) finishDeleteResult(false, !malformed);
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        AlertDialog dialog = builder.create();
        showDialog(dialog);
        View button = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (button instanceof android.widget.TextView) {
            ((android.widget.TextView) button).setTextColor(Theme.getColor(Theme.key_text_RedBold));
        }
    }

    private void finishDeleteResult(boolean removed, boolean rescanOnFailure) {
        if (isFinished || isPaused() || fragmentView == null || listView == null || getParentActivity() == null) return;
        refreshPlugins();
        updateRows();
        if (!removed) {
            BulletinFactory.of(this).createErrorBulletin(getString(R.string.PluginsDeleteFailed)).show();
            PluginsController controller = PluginsController.getInstance();
            if (rescanOnFailure && controller.isEngineEnabled()) {
                controller.rescanPlugins(() -> {
                    if (isFinished || isPaused() || fragmentView == null || listView == null) return;
                    refreshPlugins();
                    updateRows();
                });
            }
        }
    }

    // ---------- установка из файла ----------

    /** Зовётся и отсюда, и с экрана движка: пункт «Установить из файла» живёт там. */
    static void openPluginPicker(BaseFragment fragment) {
        Activity activity = fragment.getParentActivity();
        if (activity == null) {
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            fragment.startActivityForResult(intent, REQUEST_CODE_PICK_PLUGIN);
        } catch (Exception e) {
            FileLog.e("PluginsActivity: no document picker", e);
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQUEST_CODE_IMPORT_PLUGINS) {
            if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
                importPluginsFromUri(data.getData());
            }
            return;
        }
        if (requestCode != REQUEST_CODE_PICK_PLUGIN || resultCode != Activity.RESULT_OK
                || data == null || data.getData() == null) {
            return;
        }
        installFromUri(data.getData());
    }

    /** content:// из системного пикера копируем в кэш — движку нужен обычный читаемый файл. */
    private void installFromUri(Uri uri) {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        // Расширение обязано пережить копирование: движок по нему отличает
        // .elyx/.eaf (ZIP-архивы) от обычного .py-модуля.
        String name = resolveFileName(activity, uri);
        String ext = ".py";
        for (String candidate : new String[]{".elyx", ".eaf", ".plugin", ".py"}) {
            if (name != null && name.toLowerCase(Locale.ROOT).endsWith(candidate)) {
                ext = candidate;
                break;
            }
        }
        File tmp = new File(activity.getCacheDir(), "plugin_upload" + ext);
        boolean copied = false;
        try (InputStream in = activity.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buffer = new byte[8192];
            int read;
            while (in != null && (read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            copied = true;
        } catch (Exception e) {
            FileLog.e("PluginsActivity: cannot read picked file", e);
        }
        if (!copied) {
            showDialog(new AlertDialog.Builder(activity)
                    .setTitle(getString(R.string.PluginsInstallError))
                    .setMessage(getString(R.string.PluginsInstallReadError))
                    .setPositiveButton(getString(R.string.OK), null)
                    .create());
            return;
        }
        // Через диалог согласия, а не installPlugin напрямую: иначе выбор файла
        // на этом экране выдавал бы плагину все объявленные разрешения молча,
        // в обход единственного места, где пользователь их видит.
        PluginsController.getInstance().showInstallDialog(this, tmp.getAbsolutePath(), false);
    }

    /** Имя файла за content://-ссылкой; нужно только ради расширения. */
    private static String resolveFileName(Activity activity, Uri uri) {
        try (android.database.Cursor cursor = activity.getContentResolver()
                .query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    return cursor.getString(index);
                }
            }
        } catch (Exception e) {
            FileLog.e("PluginsActivity: cannot resolve file name", e);
        }
        return uri.getLastPathSegment();
    }

    private void showWatchdogNotices() {
        PluginsController controller = PluginsController.getInstance();
        if (controller.isReplacementRecoveryUnavailable() || getParentActivity() == null) return;
        // Однократное уведомление о плагине, отключённом watchdog'ом после падений.
        PluginsWatchdog watchdog = controller.getWatchdog();
        if (watchdog != null && getParentActivity() != null && watchdog.consumeAutoSafeMode()) {
            showDialog(new AlertDialog.Builder(getParentActivity())
                    .setTitle(getString(R.string.PluginsSafeMode))
                    .setMessage(getString(R.string.PluginsAutoSafeMode))
                    .setPositiveButton(getString(R.string.OK), null)
                    .create());
        }
        String crashed = watchdog != null ? watchdog.consumeCrashedPlugin() : null;
        if (crashed != null && getParentActivity() != null) {
            showDialog(new AlertDialog.Builder(getParentActivity())
                    .setTitle(getString(R.string.PluginsCrashedTitle))
                    .setMessage(LocaleController.formatString(R.string.PluginsCrashedMessage, crashed))
                    .setPositiveButton(getString(R.string.OK), null)
                    .create());
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        showWatchdogNotices();
        refreshPlugins();
        updateRows();
        if (PluginsController.getInstance().isEngineEnabled()) {
            PluginsController.getInstance().rescanPlugins(() -> {
                if (isFinished || fragmentView == null) {
                    return;
                }
                refreshPlugins();
                updateRows();
            });
        }
        postPendingBackupUi();
    }

    private void clearNewBadges() {
        for (Plugin plugin : plugins) {
            PluginsController.setPluginNew(plugin.id, false);
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        clearNewBadges();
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
