package app.exteraless.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.Intent;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.LaunchActivity;

import tw.nekomimi.nekogram.helpers.AppRestartHelper;
import tw.nekomimi.nekogram.helpers.CloudSettingsHelper;
import tw.nekomimi.nekogram.helpers.CloudSettingsHelper.CloudBackupState;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;

public class OpenExteraCloudActivity extends MateriallessSectionSettingsActivity {

    private static final int TYPE_HERO = 100;

    private static final int IDLE = 0;
    private static final int UPLOADING = 1;
    private static final int RESTORING = 2;
    private static final int CLEARING = 3;

    private int heroRow;
    private int statusHeaderRow;
    private int localDateRow;
    private int cloudDateRow;
    private int statusShadowRow;
    private int actionsHeaderRow;
    private int uploadRow;
    private int restoreRow;
    private int clearRow;
    private int actionsShadowRow;
    private int optionsHeaderRow;
    private int autoSyncRow;
    private int apiKeysRow;
    private int bottomShadowRow;

    private int state = IDLE;
    private boolean cloudDateLoaded;
    private boolean cloudDateFetchInFlight;
    private boolean cloudDateEmptyRefreshAttempted;
    private final int boundAccount;
    private final long boundUser;
    private final UserConfig.AccountSession boundSession;
    private boolean initialCloudFetch;
    private int screenAccount = -1;
    private long screenUser;
    private UserConfig.AccountSession screenSession;
    private boolean restartAfterRestore;
    private final Runnable cloudStatusObserver = () -> {
        if (isFinished || isFinishing() || !validCloudAccount()) return;
        if (helper().getCloudSyncedDate() != 0L) {
            cloudDateLoaded = true;
            cloudDateEmptyRefreshAttempted = false;
        } else {
            refreshMissingCloudDate();
        }
        notifyRows(localDateRow, cloudDateRow, restoreRow, clearRow);
    };

    public OpenExteraCloudActivity() {
        boundAccount = -1;
        boundUser = 0;
        boundSession = null;
    }

    public OpenExteraCloudActivity(int account, long user) {
        boundAccount = account;
        boundUser = user;
        UserConfig.AccountSession session = account >= 0 && account < UserConfig.MAX_ACCOUNT_COUNT
                ? UserConfig.getInstance(account).getAccountSession() : null;
        boundSession = session != null && session.userId == user ? session : null;
    }

    public OpenExteraCloudActivity(int account, UserConfig.AccountSession session) {
        boundAccount = account;
        boundUser = session == null ? 0 : session.userId;
        boundSession = session;
    }

    private boolean matchesCloudSession() {
        return screenAccount >= 0 && screenAccount < UserConfig.MAX_ACCOUNT_COUNT
                && screenSession != null && screenSession.userId == screenUser
                && UserConfig.getInstance(screenAccount).matchesAccountSession(screenSession);
    }

    private boolean validCloudAccount() {
        if (!matchesCloudSession() || currentAccount != screenAccount
                || UserConfig.selectedAccount != screenAccount) return false;
        UserConfig cfg = UserConfig.getInstance(screenAccount);
        return cfg.unacceptedTermsOfService == null
                && !app.exteraless.badges.ClientAccess.isDenied(screenAccount);
    }

    @Override
    public boolean onFragmentCreate() {
        if (screenAccount == -1) {
            screenAccount = boundAccount == -1 ? currentAccount : boundAccount;
            // The unbound instance may have been created earlier for settings search.
            // A bound handoff, however, must retain the session that created it.
            screenSession = boundAccount == -1 ? UserConfig.getInstance(screenAccount).getAccountSession() : boundSession;
            screenUser = boundAccount == -1 ? (screenSession == null ? 0 : screenSession.userId) : boundUser;
        }
        if (!validCloudAccount() || !super.onFragmentCreate()) return false;
        helper().addCloudStatusObserver(cloudStatusObserver);
        if (boundAccount == -1) refreshCloudDate();
        return true;
    }

    @Override
    public void onBecomeFullyVisible() {
        super.onBecomeFullyVisible();
        if (boundAccount != -1 && !initialCloudFetch && validCloudAccount()) {
            initialCloudFetch = true;
            refreshCloudDate();
        }
        maybeRestartAfterRestore();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (validCloudAccount()) {
            refreshMissingCloudDate();
            notifyRows(uploadRow, restoreRow, clearRow, localDateRow, cloudDateRow, autoSyncRow, apiKeysRow);
        } else if (!matchesCloudSession()) {
            // This screen can never be revived by signing in as the same user again.
            state = IDLE;
            restartAfterRestore = false;
            notifyRows(uploadRow, restoreRow, clearRow, cloudDateRow, autoSyncRow, apiKeysRow);
        }
        maybeRestartAfterRestore();
    }

    @Override
    public void onFragmentDestroy() {
        restartAfterRestore = false;
        helper().removeCloudStatusObserver(cloudStatusObserver);
        super.onFragmentDestroy();
    }

    private boolean isCloudScreenVisible() {
        return !isFinished && !isFinishing() && validCloudAccount() && !isPaused()
                && getParentActivity() != null && getParentLayout() != null && getParentLayout().getLastFragment() == this;
    }

    private boolean canStartOperation() {
        return state == IDLE && isCloudScreenVisible();
    }

    private boolean finishOperationUi() {
        if (isFinished || isFinishing() || !validCloudAccount()) {
            state = IDLE;
            if (isFinished || isFinishing() || !matchesCloudSession()) restartAfterRestore = false;
            return false;
        }
        setState(IDLE);
        return true;
    }

    private void maybeRestartAfterRestore() {
        if (!restartAfterRestore) return;
        if (!matchesCloudSession()) {
            restartAfterRestore = false;
            return;
        }
        if (!isCloudScreenVisible()) return;
        Context context = getParentActivity();
        if (context == null) return;
        restartAfterRestore = false;
        AppRestartHelper.triggerRebirth(context, new Intent(context, LaunchActivity.class));
    }

    @Override
    protected void updateRows() {
        super.updateRows();
        heroRow = addRow();
        statusHeaderRow = addRow("cloudStatus");
        localDateRow = addRow();
        cloudDateRow = addRow();
        statusShadowRow = addRow();
        actionsHeaderRow = addRow("cloudActions");
        uploadRow = addRow("cloudUpload");
        restoreRow = addRow("cloudRestore");
        clearRow = addRow("cloudClear");
        actionsShadowRow = addRow();
        optionsHeaderRow = addRow("cloudOptions");
        autoSyncRow = addRow("cloudAutoSync");
        apiKeysRow = addRow("cloudApiKeys");
        bottomShadowRow = addRow();
    }

    @Override
    protected String getActionBarTitle() {
        return getString(R.string.OECloudTitle);
    }

    @Override
    public int getSearchGuid() {
        return 28000;
    }

    @Override
    public int getSearchIcon() {
        return R.drawable.cloud_sync;
    }

    @Override
    public String getSearchPrefix() {
        return "OECloud";
    }

    @Override
    public String getSearchRowTitle(String key) {
        if ("cloudApiKeys".equals(key)) return getString(R.string.OECloudGeminiKeyOptIn);
        return null;
    }

    @Override
    protected String getKey() {
        return "exteraless_cloud";
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    private CloudSettingsHelper helper() {
        return CloudSettingsHelper.getInstance();
    }

    private boolean hasCloudCopy() {
        return cloudDateLoaded && !cloudDateFetchInFlight && helper().getCloudBackupState() == CloudBackupState.AVAILABLE;
    }

    private boolean canClearCloud() {
        if (!cloudDateLoaded || cloudDateFetchInFlight) return false;
        CloudBackupState status = helper().getCloudBackupState();
        return status == CloudBackupState.AVAILABLE || status == CloudBackupState.INVALID
                || status == CloudBackupState.RESIDUAL || status == CloudBackupState.REPAIR_REQUIRED;
    }

    private void refreshMissingCloudDate() {
        // An old, read-only operation can temporarily mask a new session's empty
        // date cache as UNKNOWN. On release, check the fresh session once instead
        // of adopting the old cache or leaving Restore permanently unavailable.
        if (!cloudDateLoaded || cloudDateFetchInFlight || cloudDateEmptyRefreshAttempted
                || boundAccount != -1 && !initialCloudFetch || !validCloudAccount()
                || helper().getCloudSyncedDate() != 0L) return;
        cloudDateEmptyRefreshAttempted = true;
        refreshCloudDate();
    }

    private void refreshCloudDate() {
        if (cloudDateFetchInFlight || !validCloudAccount()) return;
        cloudDateFetchInFlight = true;
        notifyRows(cloudDateRow, restoreRow, clearRow);
        helper().fetchCloudSyncedDate(date -> AndroidUtilities.runOnUIThread(() -> {
            cloudDateFetchInFlight = false;
            if (isFinished || isFinishing() || !validCloudAccount()) return;
            cloudDateLoaded = true;
            if (helper().getCloudSyncedDate() != 0L) cloudDateEmptyRefreshAttempted = false;
            else refreshMissingCloudDate();
            notifyRows(cloudDateRow, restoreRow, clearRow);
        }));
    }

    private void notifyRows(int... rows) {
        if (listAdapter == null) {
            return;
        }
        for (int row : rows) {
            if (row >= 0) {
                listAdapter.notifyItemChanged(row);
            }
        }
    }

    private void setState(int newState) {
        state = newState;
        notifyRows(uploadRow, restoreRow, clearRow, localDateRow, cloudDateRow);
    }

    private void showError(int title, String error) {
        if (getString(R.string.CloudConfigOperationBusy).equals(error)
                || getString(R.string.CloudConfigOperationUnknown).equals(error)
                || getString(R.string.CloudConfigOperationTimeout).equals(error)
                || getString(R.string.CloudConfigRepairRequired).equals(error)
                || getString(R.string.CloudConfigProcessingTimeout).equals(error)
                || getString(R.string.CloudConfigProcessingBusy).equals(error)
                || getString(R.string.CloudConfigProcessingFailed).equals(error)
                || getString(R.string.CloudConfigApiKeysChanged).equals(error)) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.error, error).show();
        } else if (error == null || "ACCOUNT_CHANGED".equals(error) || "Account changed".equals(error)) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.error, getString(title)).show();
        } else {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.error, getString(title), error).show();
        }
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (isFinished || isFinishing() || !validCloudAccount()) return;
        if (position == autoSyncRow) {
            boolean value = !helper().isAutoSync();
            helper().setAutoSync(value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            return;
        }
        if (position == apiKeysRow) {
            boolean value = !helper().isIncludeApiKeys();
            helper().setIncludeApiKeys(value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            return;
        }
        if (state != IDLE) {
            return;
        }
        if (position == uploadRow) {
            confirmUpload();
        } else if (position == restoreRow && hasCloudCopy()) {
            confirmRestore();
        } else if (position == clearRow && canClearCloud()) {
            confirmClear();
        }
    }

    private void confirmUpload() {
        if (!canStartOperation()) return;
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.OECloudUpload))
                .setMessage(getString(R.string.OECloudUploadConfirm))
                .setPositiveButton(getString(R.string.OECloudUpload), (dialog, which) -> upload())
                .setNegativeButton(getString(R.string.Cancel), null)
                .create());
    }

    private void upload() {
        if (!canStartOperation()) return;
        setState(UPLOADING);
        helper().sync((success, error) -> {
            if (!finishOperationUi()) return;
            if (success) {
                cloudDateLoaded = true;
                notifyRows(cloudDateRow, restoreRow, clearRow);
                if (isCloudScreenVisible()) {
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.done, getString(R.string.OECloudUploaded)).show();
                }
            } else {
                if (isCloudScreenVisible()) showError(R.string.CloudConfigSyncFailed, error);
                refreshCloudDate();
            }
        });
    }

    private void confirmRestore() {
        if (!canStartOperation()) return;
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.OECloudRestore))
                .setMessage(getString(R.string.OECloudRestoreConfirm))
                .setPositiveButton(getString(R.string.OECloudRestoreAction), (dialog, which) -> restore())
                .setNegativeButton(getString(R.string.Cancel), null)
                .create());
    }

    private void restore() {
        if (!canStartOperation()) return;
        setState(RESTORING);
        helper().restore((success, error) -> {
            if (!finishOperationUi()) return;
            if (!success) {
                if (isCloudScreenVisible()) {
                    if (CloudSettingsHelper.RESTORE_ROLLBACK_INCOMPLETE.equals(error)) {
                        // This only describes the local transaction. Do not imply the cloud copy is damaged.
                        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                                .setTitle(getString(R.string.CloudConfigRestoreFailed))
                                .setMessage(getString(R.string.OECloudRestoreRollbackIncomplete))
                                .setPositiveButton(getString(R.string.OK), null)
                                .create());
                    } else {
                        showError(R.string.CloudConfigRestoreFailed,
                                CloudSettingsHelper.RESTORE_APPLY_FAILED.equals(error) ? getString(R.string.OECloudRestoreApplyFailed) : error);
                    }
                }
                return;
            }
            restartAfterRestore = true;
            maybeRestartAfterRestore();
        });
    }

    private void confirmClear() {
        if (!canStartOperation()) return;
        AlertDialog dialog = new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.OECloudClear))
                .setMessage(getString(R.string.OECloudClearConfirm))
                .setPositiveButton(getString(R.string.OECloudClearAction), (d, which) -> clear())
                .setNegativeButton(getString(R.string.Cancel), null)
                .makeRed(AlertDialog.BUTTON_POSITIVE)
                .create();
        showDialog(dialog);
    }

    private void clear() {
        if (!canStartOperation()) return;
        setState(CLEARING);
        helper().delete((success, error) -> {
            if (!finishOperationUi()) return;
            if (isCloudScreenVisible()) {
                if (success) {
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.done, getString(R.string.DeleteCloudBackupSuccess)).show();
                } else if (error == null) {
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.info, getString(R.string.CloudConfigNoBackupToDelete)).show();
                } else {
                    showError(R.string.DeleteCloudBackupFailed,
                            CloudSettingsHelper.DELETE_INCOMPLETE.equals(error) ? getString(R.string.OECloudResidual) : error);
                }
            }
            refreshCloudDate();
        });
    }

    private View createHero(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER_HORIZONTAL);
        layout.setPadding(dp(32), dp(20), dp(32), dp(16));

        FrameLayout badge = new FrameLayout(context);
        badge.setBackground(Theme.createCircleDrawable(dp(84), getThemedColor(Theme.key_featuredStickers_addButton)));
        ImageView icon = new ImageView(context);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        icon.setImageResource(R.drawable.cloud_sync);
        icon.setColorFilter(new PorterDuffColorFilter(getThemedColor(Theme.key_featuredStickers_buttonText), PorterDuff.Mode.SRC_IN));
        badge.addView(icon, LayoutHelper.createFrame(44, 44, Gravity.CENTER));
        layout.addView(badge, LayoutHelper.createLinear(84, 84, Gravity.CENTER_HORIZONTAL));

        TextView title = new TextView(context);
        title.setText(getString(R.string.OECloudHeroTitle));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        title.setTypeface(AndroidUtilities.bold());
        title.setGravity(Gravity.CENTER);
        title.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        layout.addView(title, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 16, 0, 0));

        TextView subtitle = new TextView(context);
        subtitle.setText(getString(R.string.OECloudHeroText));
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setLineSpacing(dp(2), 1f);
        subtitle.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        layout.addView(subtitle, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 8, 0, 0));
        return layout;
    }

    private class ListAdapter extends BaseListAdapter {

        public ListAdapter(Context context) {
            super(context);
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == TYPE_HERO) {
                View view = createHero(mContext);
                view.setLayoutParams(new RecyclerView.LayoutParams(
                        RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
                return new RecyclerListView.Holder(view);
            }
            return super.onCreateViewHolder(parent, viewType);
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int position = holder.getAdapterPosition();
            if (position == localDateRow || position == cloudDateRow) {
                return false;
            }
            if (position == uploadRow) return state == IDLE && validCloudAccount();
            if (position == restoreRow) return state == IDLE && validCloudAccount() && hasCloudCopy();
            if (position == clearRow) return state == IDLE && validCloudAccount() && canClearCloud();
            if (position == autoSyncRow || position == apiKeysRow) return validCloudAccount();
            return super.isEnabled(holder);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position, boolean partial) {
            switch (holder.getItemViewType()) {
                case TYPE_HEADER: {
                    HeaderCell cell = (HeaderCell) holder.itemView;
                    if (position == statusHeaderRow) {
                        cell.setText(getString(R.string.OECloudStatus));
                    } else if (position == actionsHeaderRow) {
                        cell.setText(getString(R.string.OECloudActions));
                    } else if (position == optionsHeaderRow) {
                        cell.setText(getString(R.string.OECloudOptions));
                    }
                    break;
                }
                case TYPE_SETTINGS: {
                    TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                    cell.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
                    if (position == localDateRow) {
                        cell.setTextAndValue(getString(R.string.OECloudLocal),
                                CloudSettingsHelper.formatSyncDate(helper().getLocalSyncedDate()), true);
                    } else if (position == cloudDateRow) {
                        String value;
                        if (!validCloudAccount()) {
                            value = getString(R.string.OECloudUnavailable);
                        } else if (state == UPLOADING || state == CLEARING || !cloudDateLoaded || cloudDateFetchInFlight) {
                            value = getString(R.string.OECloudChecking);
                        } else {
                            value = helper().formatCloudBackupStatus();
                        }
                        cell.setTextAndValue(getString(R.string.OECloudRemote), value, false);
                    }
                    break;
                }
                case TYPE_TEXT: {
                    TextCell cell = (TextCell) holder.itemView;
                    boolean valid = validCloudAccount();
                    boolean hasCloud = valid && hasCloudCopy();
                    if (position == uploadRow) {
                        cell.setColors(Theme.key_windowBackgroundWhiteBlueIcon, Theme.key_windowBackgroundWhiteBlueText4);
                        cell.setTextAndIcon(getString(state == UPLOADING ? R.string.OECloudUploading : R.string.OECloudUpload),
                                R.drawable.cloud_sync, true);
                        cell.setAlpha(valid && (state == IDLE || state == UPLOADING) ? 1f : 0.5f);
                    } else if (position == restoreRow) {
                        cell.setColors(Theme.key_windowBackgroundWhiteGrayIcon, Theme.key_windowBackgroundWhiteBlackText);
                        cell.setTextAndIcon(getString(state == RESTORING ? R.string.OECloudRestoring : R.string.OECloudRestore),
                                R.drawable.msg_download, true);
                        cell.setAlpha(valid && (state == RESTORING || state == IDLE && hasCloud) ? 1f : 0.5f);
                    } else if (position == clearRow) {
                        cell.setColors(Theme.key_text_RedRegular, Theme.key_text_RedRegular);
                        cell.setTextAndIcon(getString(state == CLEARING ? R.string.OECloudClearing : R.string.OECloudClear),
                                R.drawable.msg_delete, false);
                        cell.setAlpha(valid && (state == CLEARING || state == IDLE && canClearCloud()) ? 1f : 0.5f);
                    }
                    break;
                }
                case TYPE_CHECK: {
                    TextCheckCell cell = (TextCheckCell) holder.itemView;
                    if (position == autoSyncRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OECloudAutoSync),
                                getString(R.string.OECloudAutoSyncInfo), helper().isAutoSync(), true, true);
                    } else if (position == apiKeysRow) {
                        cell.setTextAndValueAndCheck(getString(R.string.OECloudGeminiKeyOptIn),
                                getString(R.string.OECloudGeminiKeyOptInInfo), helper().isIncludeApiKeys(), true, false);
                    }
                    break;
                }
            }
        }

        @Override
        public int getItemViewType(int position) {
            if (position == heroRow) {
                return TYPE_HERO;
            } else if (position == statusHeaderRow || position == actionsHeaderRow || position == optionsHeaderRow) {
                return TYPE_HEADER;
            } else if (position == localDateRow || position == cloudDateRow) {
                return TYPE_SETTINGS;
            } else if (position == statusShadowRow || position == actionsShadowRow || position == bottomShadowRow) {
                return TYPE_SHADOW;
            } else if (position == uploadRow || position == restoreRow || position == clearRow) {
                return TYPE_TEXT;
            }
            return TYPE_CHECK;
        }
    }
}
