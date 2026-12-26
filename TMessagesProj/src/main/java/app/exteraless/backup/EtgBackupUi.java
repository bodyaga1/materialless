package app.exteraless.backup;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;

import com.google.gson.JsonObject;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

import tw.nekomimi.nekogram.helpers.AppRestartHelper;
import tw.nekomimi.nekogram.helpers.SettingsBackupHelper;
import tw.nekomimi.nekogram.helpers.SettingsBackupPickerOrigin;
import tw.nekomimi.nekogram.utils.AlertUtil;
import tw.nekomimi.nekogram.utils.FileUtil;
import tw.nekomimi.nekogram.utils.ShareUtil;

/** Диалоги импорта и экспорта настроек exteraGram: экран настроек и тап по файлу в чате. */
public final class EtgBackupUi {

    private EtgBackupUi() {
    }

    public static void export(BaseFragment fragment) {
        Activity activity = fragment == null ? null : fragment.getParentActivity();
        if (activity == null) {
            return;
        }
        try {
            File file = new File(AndroidUtilities.getCacheDir(), EtgBackup.generateBackupName());
            FileUtil.writeUtf8String(EtgBackup.buildBackup(true), file);
            ShareUtil.shareFile(activity, file);
        } catch (Exception e) {
            AlertUtil.showSimpleAlert(activity, e);
        }
    }

    // UI thread only. Weak keys plus weak-owner tickets do not keep a detached
    // chat alive while a file is being read or a confirmation is queued.
    private static final WeakHashMap<BaseFragment, SettingsBackupPickerOrigin<BaseFragment>> fileRoutes = new WeakHashMap<>();

    /** Built-in chat import: inspect the selected file on the bounded restore worker. */
    public static void confirmImportAsync(BaseFragment fragment, File file) {
        if (fragment == null || file == null) return;
        AndroidUtilities.executeOnUIThread(() -> {
            // A notification bubble can show another account without switching
            // the main app. The shared restore gate is bound to the selected account.
            if (fragment.getCurrentAccount() != UserConfig.selectedAccount) {
                Activity activity = fragment.getParentActivity();
                if (activity != null && !activity.isFinishing() && !activity.isDestroyed()
                        && fragment.isLastFragment() && !fragment.isPaused()) {
                    showPreparedError(fragment, R.string.OEGeneralImportEtgSwitchAccount);
                }
                return;
            }
            SettingsBackupPickerOrigin<BaseFragment> origin = new SettingsBackupPickerOrigin<>(fragment);
            Activity activity = origin.currentActivity();
            if (activity == null) return;
            fileRoutes.put(fragment, origin);
            BooleanSupplier stillCurrent = () -> isCurrentFileRoute(origin);
            SettingsBackupHelper.prepareEtgImport(activity, file, stillCurrent,
                    preview -> confirmPreparedImport(origin, stillCurrent, preview));
        });
    }

    private static boolean isCurrentFileRoute(SettingsBackupPickerOrigin<BaseFragment> origin) {
        BaseFragment owner = origin.currentFragment();
        return owner != null && fileRoutes.get(owner) == origin;
    }

    /** Mixed SAF picker: carry its original weak route, never stage provider bytes in a cache file. */
    public static void confirmImportAsync(SettingsBackupPickerOrigin<? extends BaseFragment> origin, Uri uri,
            BooleanSupplier stillCurrent) {
        if (origin == null || uri == null || stillCurrent == null) return;
        AndroidUtilities.executeOnUIThread(() -> {
            BaseFragment owner = currentPreparedFragment(origin, stillCurrent);
            if (owner == null) return;
            SettingsBackupHelper.prepareEtgImport(owner.getParentActivity(), uri, stillCurrent,
                    preview -> confirmPreparedImport(origin, stillCurrent, preview));
        });
    }

    private static BaseFragment currentPreparedFragment(SettingsBackupPickerOrigin<? extends BaseFragment> origin,
            BooleanSupplier stillCurrent) {
        try {
            return stillCurrent.getAsBoolean() ? origin.currentFragment() : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static void confirmPreparedImport(SettingsBackupPickerOrigin<? extends BaseFragment> origin,
            BooleanSupplier stillCurrent, SettingsBackupHelper.EtgImportPreview preview) {
        BaseFragment fragment = currentPreparedFragment(origin, stillCurrent);
        if (fragment == null || !preview.isCurrent()) return;
        int known = preview.countKnownKeys();
        if (known == 0) {
            showPreparedError(fragment, R.string.OEGeneralImportEtgEmpty);
            return;
        }
        AlertUtil.showConfirmIf(fragment.getParentActivity(),
                getString(R.string.OEGeneralImportEtgSettings),
                LocaleController.formatString(R.string.OEGeneralImportEtgConfirm, known),
                R.drawable.msg_settings,
                getString(R.string.Import),
                false,
                () -> currentPreparedFragment(origin, stillCurrent) != null && preview.isCurrent(),
                () -> applyPreparedImport(origin, stillCurrent, preview));
    }

    private static void applyPreparedImport(SettingsBackupPickerOrigin<? extends BaseFragment> origin,
            BooleanSupplier stillCurrent, SettingsBackupHelper.EtgImportPreview preview) {
        BaseFragment fragment = currentPreparedFragment(origin, stillCurrent);
        if (fragment == null || fragment.isPaused() || !preview.isCurrent()) return;
        Activity activity = fragment.getParentActivity();
        int account = fragment.getCurrentAccount();
        int applied = preview.apply();
        if (applied < 0) return; // Rejected/stale/failed apply is handled by the shared gate.

        // Even a zero result may have partially changed a setting before a
        // setter failed. Refresh actual changes, but never claim success for zero.
        try {
            LocaleController.getInstance().recreateFormatters();
            if (origin.currentActivity() == activity) {
                Theme.reloadAllResources(activity);
                if (fragment.getParentLayout() != null) {
                    fragment.getParentLayout().rebuildAllFragmentViews(false, false);
                }
            }
            NotificationCenter center = NotificationCenter.getInstance(account);
            center.postNotificationName(NotificationCenter.reloadInterface);
            center.postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_CHAT);
            center.postNotificationName(NotificationCenter.mainUserInfoChanged);
            center.postNotificationName(NotificationCenter.dialogFiltersUpdated);
            center.postNotificationName(NotificationCenter.dialogsNeedReload, true);
        } catch (RuntimeException failure) {
            FileLog.e("ETG settings UI refresh failed");
        }

        fragment = currentPreparedFragment(origin, stillCurrent);
        if (fragment == null || fragment.isPaused()) return;
        if (applied == 0) {
            showPreparedError(fragment, R.string.LocalConfigRestoreFailed);
            return;
        }
        try {
            BulletinFactory.of(fragment)
                    .createSimpleBulletin(R.raw.contact_check,
                            LocaleController.formatString(R.string.OEGeneralImportEtgDone, applied))
                    .show();
            if (!preview.canRestart()) return;
            AlertDialog.Builder builder = new AlertDialog.Builder(activity);
            builder.setTitle(getString(R.string.OEGeneralImportEtgSettings));
            builder.setMessage(getString(R.string.RestartAppToTakeEffect));
            builder.setPositiveButton(getString(R.string.RestartApp), (dialog, which) -> {
                BaseFragment owner = currentPreparedFragment(origin, stillCurrent);
                if (owner == null || owner.isPaused() || !preview.canRestart()) return;
                Activity source = owner.getParentActivity();
                if (source != null) {
                    try {
                        AppRestartHelper.triggerRebirth(source, new Intent(source, LaunchActivity.class));
                    } catch (RuntimeException failure) {
                        FileLog.e("ETG settings restart failed");
                    }
                }
            });
            builder.setNegativeButton(getString(R.string.Cancel), null);
            fragment.showDialog(builder.create());
        } catch (RuntimeException failure) {
            // A disappearing window does not turn a settled import into a new apply.
            FileLog.e("ETG settings result UI unavailable");
        }
    }

    private static void showPreparedError(BaseFragment fragment, int message) {
        try {
            BulletinFactory.of(fragment).createErrorBulletin(getString(message)).show();
        } catch (RuntimeException failure) {
            FileLog.e("ETG settings result UI unavailable");
        }
    }

    /** Спрашивает подтверждение и импортирует. Возвращает false, если файл не наш. */
    public static boolean confirmImport(BaseFragment fragment, File file) {
        Activity activity = fragment == null ? null : fragment.getParentActivity();
        if (activity == null || file == null) {
            return false;
        }
        JsonObject backup = EtgBackup.readBackup(file);
        int known = backup == null ? 0 : EtgBackup.countKnownKeys(backup);
        if (known == 0) {
            BulletinFactory.of(fragment)
                    .createErrorBulletin(getString(R.string.OEGeneralImportEtgEmpty))
                    .show();
            return false;
        }
        AlertUtil.showConfirm(activity,
                getString(R.string.OEGeneralImportEtgSettings),
                LocaleController.formatString(R.string.OEGeneralImportEtgConfirm, known),
                R.drawable.msg_settings,
                getString(R.string.Import),
                false,
                () -> apply(fragment, backup));
        return true;
    }

    private static void apply(BaseFragment fragment, JsonObject backup) {
        Activity activity = fragment.getParentActivity();
        if (activity == null) {
            return;
        }
        int applied = EtgBackup.applyBackup(backup);

        LocaleController.getInstance().recreateFormatters();
        Theme.reloadAllResources(activity);
        if (fragment.getParentLayout() != null) {
            fragment.getParentLayout().rebuildAllFragmentViews(false, false);
        }
        NotificationCenter center = NotificationCenter.getInstance(UserConfig.selectedAccount);
        center.postNotificationName(NotificationCenter.reloadInterface);
        center.postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_CHAT);
        center.postNotificationName(NotificationCenter.mainUserInfoChanged);
        center.postNotificationName(NotificationCenter.dialogFiltersUpdated);
        center.postNotificationName(NotificationCenter.dialogsNeedReload, true);

        BulletinFactory.of(fragment)
                .createSimpleBulletin(R.raw.contact_check,
                        LocaleController.formatString(R.string.OEGeneralImportEtgDone, applied))
                .show();

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle(getString(R.string.OEGeneralImportEtgSettings));
        builder.setMessage(getString(R.string.RestartAppToTakeEffect));
        builder.setPositiveButton(getString(R.string.RestartApp), (dialog, which) ->
                AppRestartHelper.triggerRebirth(activity, new Intent(activity, LaunchActivity.class)));
        builder.setNegativeButton(getString(R.string.Cancel), null);
        fragment.showDialog(builder.create());
    }

    /** Тап по документу в чате: если это .extera, предлагаем импорт и забираем обработку себе. */
    public static boolean handleFileTap(BaseFragment fragment, File file, String documentName) {
        if (file == null && documentName == null) {
            return false;
        }
        boolean matches = (file != null && file.getName().toLowerCase().endsWith(EtgBackup.EXTENSION))
                || (documentName != null && documentName.toLowerCase().endsWith(EtgBackup.EXTENSION));
        return matches && confirmImport(fragment, file);
    }
}
