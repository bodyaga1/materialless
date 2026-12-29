package app.exteraless.plugins;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.provider.Settings;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import app.exteraless.features.BuiltInFeatures;
import app.exteraless.plugins.ui.PluginPermissionsActivity;
import app.exteraless.plugins.ui.PluginsActivity;
import app.exteraless.settingslist.ExpressiveActionSheet;
import app.exteraless.settingslist.ExpressiveStyle;

import static org.telegram.messenger.AndroidUtilities.dp;

/**
 * Сообщить пользователю, что плагину чего-то не хватило.
 *
 * Отказ не роняет плагин: команда просто ничего не делает, и со стороны это
 * неотличимо от поломки — «нажал, и тишина». Здесь появляется единственный
 * ответ на вопрос «почему не работает»: короткое сообщение с именем плагина и
 * тем, чего ему не дали.
 *
 * Показываем не чаще одного раза на пару (плагин, разрешение) за запуск: хуки
 * срабатывают часто, и повторять одно и то же на каждый вызов — верный способ
 * сделать сообщение фоновым шумом, который перестают читать.
 */
public final class PluginDenialNotice {

    private static final Set<String> SHOWN = ConcurrentHashMap.newKeySet();
    private static final Set<String> OVERLAY_SHOWN = ConcurrentHashMap.newKeySet();
    private static final Queue<String> PENDING = new ConcurrentLinkedQueue<>();
    private static final Set<String> UNCONSENTED = ConcurrentHashMap.newKeySet();
    private static final Runnable SHOW_UNCONSENTED = PluginDenialNotice::showUnconsented;
    private static final NotificationCenter.NotificationCenterDelegate AFTER_PASSCODE = new NotificationCenter.NotificationCenterDelegate() {
        @Override
        public void didReceivedNotification(int id, int account, Object... args) {
            NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.passcodeDismissed);
            scheduleUnconsented();
        }
    };
    private static final int FLUSH_DELAY = 700;
    private static final int UNCONSENTED_DELAY = 3000;
    private static final int UNCONSENTED_NAMES = 3;

    private PluginDenialNotice() {
    }

    public static void note(String pluginId, String permission) {
        if (TextUtils.isEmpty(pluginId) || TextUtils.isEmpty(permission)) {
            return;
        }
        // ui выдан всегда; отказ по нему означал бы, что плагина нет в реестре —
        // сообщать пользователю тут нечего.
        if (PluginPermissions.UI.equals(permission)) {
            return;
        }
        final String mark = pluginId + "|" + permission;
        if (!SHOWN.add(mark)) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            if (!show(pluginId, permission)) {
                PENDING.add(mark);
            }
        });
    }

    public static void noteOverlay(String pluginId) {
        if (TextUtils.isEmpty(pluginId) || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> showOverlay(pluginId));
    }

    private static void showOverlay(String pluginId) {
        BaseFragment fragment = LaunchActivity.getSafeLastFragment();
        Activity activity = fragment != null ? fragment.getParentActivity() : null;
        if (activity == null || Settings.canDrawOverlays(activity) || !OVERLAY_SHOWN.add(pluginId)) {
            return;
        }
        Plugin plugin = PluginsController.getInstance().getPlugin(pluginId);
        String name = plugin != null ? plugin.getDisplayName() : pluginId;
        fragment.showDialog(new AlertDialog.Builder(activity, fragment.getResourceProvider())
                .setTitle(LocaleController.getString(R.string.PluginOverlayTitle))
                .setMessage(LocaleController.formatString(R.string.PluginOverlayText, name))
                .setPositiveButton(LocaleController.getString(R.string.PluginOverlayOpen), (d, w) -> {
                    try {
                        activity.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + activity.getPackageName())));
                    } catch (Exception e) {
                        FileLog.e(e);
                    }
                })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .create());
    }

    public static void noteUnconsented(String pluginId) {
        if (TextUtils.isEmpty(pluginId) || !UNCONSENTED.add(pluginId)) {
            return;
        }
        scheduleUnconsented();
    }

    private static void scheduleUnconsented() {
        AndroidUtilities.cancelRunOnUIThread(SHOW_UNCONSENTED);
        AndroidUtilities.runOnUIThread(SHOW_UNCONSENTED, UNCONSENTED_DELAY);
    }

    private static void showUnconsented() {
        if (UNCONSENTED.isEmpty()) {
            return;
        }
        BaseFragment fragment = LaunchActivity.getSafeLastFragment();
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        if (SharedConfig.isWaitingForPasscodeEnter) {
            NotificationCenter.getGlobalInstance().addObserver(AFTER_PASSCODE, NotificationCenter.passcodeDismissed);
            return;
        }
        List<String> ids = new ArrayList<>(UNCONSENTED);
        UNCONSENTED.removeAll(ids);
        PluginsController controller = PluginsController.getInstance();
        List<String> present = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (String id : ids) {
            Plugin plugin = controller.getPlugin(id);
            if (plugin == null) {
                continue;
            }
            present.add(id);
            if (names.size() < UNCONSENTED_NAMES) {
                names.add(plugin.getDisplayName());
            }
        }
        if (present.isEmpty()) {
            return;
        }
        CharSequence list = TextUtils.join(", ", names);
        if (present.size() > names.size()) {
            list = LocaleController.formatString(R.string.PluginsUnconsentedMore, list, present.size() - names.size());
        }
        final String single = present.size() == 1 ? present.get(0) : null;
        BulletinFactory.of(fragment)
                .createSimpleBulletin(R.raw.info,
                        LocaleController.getString(single != null ? R.string.PluginUnconsentedTitle : R.string.PluginsUnconsentedTitle),
                        list,
                        LocaleController.getString(R.string.PluginsUnconsentedAction),
                        () -> fragment.presentFragment(single != null
                                ? new PluginPermissionsActivity(single)
                                : new PluginsActivity()))
                .setDuration(Bulletin.DURATION_PROLONG)
                .show();
    }

    public static void flush() {
        if (!UNCONSENTED.isEmpty()) {
            scheduleUnconsented();
        }
        if (PENDING.isEmpty()) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            String mark = PENDING.peek();
            if (mark == null) {
                return;
            }
            int sep = mark.indexOf('|');
            if (sep <= 0 || sep == mark.length() - 1) {
                PENDING.poll();
                return;
            }
            if (show(mark.substring(0, sep), mark.substring(sep + 1))) {
                PENDING.poll();
            }
        }, FLUSH_DELAY);
    }

    private static boolean show(String pluginId, String permission) {
        BaseFragment fragment = LaunchActivity.getSafeLastFragment();
        if (fragment == null || fragment.getParentActivity() == null) {
            return false;
        }
        Plugin plugin = PluginsController.getInstance().getPlugin(pluginId);
        String name = plugin != null ? plugin.getDisplayName() : pluginId;
        CharSequence text = LocaleController.formatString(R.string.PluginDeniedNotice,
                name, PluginPermissionsActivity.titleOf(permission));
        final boolean grantable = PluginPermissions.isKnown(permission);
        BulletinFactory.of(fragment)
                .createSimpleBulletin(R.raw.error, text,
                        LocaleController.getString(grantable ? R.string.PluginDeniedGrant : R.string.PluginDeniedOpen),
                        () -> {
                            if (grantable) {
                                grant(fragment, pluginId, name, permission, plugin);
                            } else {
                                fragment.presentFragment(new PluginPermissionsActivity(pluginId));
                            }
                        })
                .show();
        return true;
    }

    private static void grant(BaseFragment fragment, String pluginId, String name, String permission, Plugin displayed) {
        if (fragment == null || fragment.getParentActivity() == null || !PluginPermissions.isKnown(permission)
                || PluginSinkGate.refuseFromPlugin("grantDeniedPermission", false)) return;
        // The bulletin's Grant button is the existing explicit consent for
        // ordinary permissions. Dangerous permissions get the full risk review.
        if (!PluginPermissions.isDangerous(permission)) {
            int level = PluginTrustLevel.allows(pluginId, permission)
                    ? PluginTrustLevel.getLevel(pluginId) : PluginTrustLevel.GATED;
            applyGrant(fragment, pluginId, name, permission, level);
            return;
        }
        prepareTrustedGrant(fragment, pluginId, name, permission, displayed);
    }

    /** One explicit host review; never authorize a replacement with the same plugin ID. */
    private static final class TrustedGrantReview {
        final String id, name, permission, digest;
        final Plugin displayed;
        final File source;
        final int previousLevel, account;
        final List<String> previousPermissions;
        final long epoch, operator;
        final Activity activity;
        final AtomicBoolean submitted = new AtomicBoolean();

        TrustedGrantReview(String id, String name, String permission, Plugin displayed, File source,
                           String digest, int previousLevel, List<String> previousPermissions, long epoch,
                           Activity activity, int account, long operator) {
            this.id = id;
            this.name = name;
            this.permission = permission;
            this.displayed = displayed;
            this.source = source;
            this.digest = digest;
            this.previousLevel = previousLevel;
            this.previousPermissions = previousPermissions;
            this.epoch = epoch;
            this.activity = activity;
            this.account = account;
            this.operator = operator;
        }
    }

    private static boolean sameGrantHost(BaseFragment fragment, Activity activity, int account, long operator) {
        return fragment != null && !fragment.isFinished && !fragment.isPaused() && !fragment.isRemovingFromStack()
                && activity != null && !activity.isFinishing() && !activity.isDestroyed()
                && fragment.getParentActivity() == activity && fragment.getCurrentAccount() == account
                && UserConfig.getInstance(account).getClientUserId() == operator && !SharedConfig.isWaitingForPasscodeEnter;
    }

    private static boolean sameGrantRegistration(PluginsController controller, String id, Plugin displayed, long epoch) {
        return displayed != null && id.equals(displayed.id) && controller.getPlugin(id) == displayed
                && !controller.isMalformedPluginSource(id) && controller.isPluginCallbackGenerationCurrent(id, epoch);
    }

    private static boolean sameGrantPolicy(PluginsController controller, TrustedGrantReview review) {
        return PluginPermissions.isDangerous(review.permission)
                && sameGrantRegistration(controller, review.id, review.displayed, review.epoch)
                && review.previousLevel == PluginTrustLevel.getLevel(review.id)
                && Objects.equals(review.previousPermissions, PluginPermissions.getStored(review.id));
    }

    private static void prepareTrustedGrant(BaseFragment fragment, String id, String name, String permission, Plugin displayed) {
        final Activity activity = fragment.getParentActivity();
        final int account = fragment.getCurrentAccount();
        final long operator = UserConfig.getInstance(account).getClientUserId();
        if (!sameGrantHost(fragment, activity, account, operator) || LaunchActivity.getSafeLastFragment() != fragment) return;
        PluginsController controller = PluginsController.getInstance();
        final long epoch = controller.runtimeDispatchEpoch();
        if (!sameGrantRegistration(controller, id, displayed, epoch)) {
            grantReviewFailed(fragment, false);
            return;
        }
        WeakReference<BaseFragment> reference = new WeakReference<>(fragment);
        try {
            PluginsController.runOnPluginsQueue(() -> {
                TrustedGrantReview[] captured = new TrustedGrantReview[1];
                final boolean locked = controller.runPluginPolicyMutation(() -> {
                    if (!sameGrantRegistration(controller, id, displayed, epoch)) return;
                    File source = controller.registeredPluginSourceForReview(id);
                    if (source == null) return;
                    try {
                        String digest = PluginVersionRequirements.fingerprint(source);
                        if (!sameGrantRegistration(controller, id, displayed, epoch)
                                || !source.equals(controller.registeredPluginSourceForReview(id))) return;
                        captured[0] = new TrustedGrantReview(id, name, permission, displayed, source, digest,
                                PluginTrustLevel.getLevel(id), PluginPermissions.getStored(id), epoch, activity, account, operator);
                    } catch (IOException e) {
                        FileLog.e(e);
                    }
                });
                AndroidUtilities.runOnUIThread(() -> {
                    BaseFragment current = reference.get();
                    if (!sameGrantHost(current, activity, account, operator) || LaunchActivity.getSafeLastFragment() != current) return;
                    TrustedGrantReview review = captured[0];
                    if (!locked || review == null || !sameGrantPolicy(controller, review)) {
                        grantReviewFailed(current, !locked);
                        return;
                    }
                    showTrustedGrantConfirmation(current, review);
                });
            });
        } catch (RuntimeException e) {
            FileLog.e(e);
            grantReviewFailed(fragment, true);
        }
    }

    private static void showTrustedGrantConfirmation(BaseFragment fragment, TrustedGrantReview review) {
        CharSequence title = PluginPermissionsActivity.titleOf(review.permission);
        String warning = LocaleController.formatString(R.string.PluginGrantTrustedConfirm, review.id);
        // Keep the registered ID and hash legible even if plugin metadata
        // contains an unexpectedly long, misleading display name.
        String displayName = review.name == null ? review.id : review.name;
        if (displayName.length() > 160) displayName = displayName.substring(0, 159) + "…";
        String identity = "ID: " + review.id + "\nSHA-256: " + review.digest;
        CharSequence risk = PluginPermissionsActivity.infoOf(review.permission);
        String authors = LocaleController.getString(R.string.PluginPermissionsHooksWarning);
        Runnable confirm = () -> confirmTrustedGrant(fragment, review);
        if (BuiltInFeatures.expressiveSettings()) {
            ExpressiveActionSheet sheet = new ExpressiveActionSheet(review.activity, fragment.getResourceProvider(), title);
            ExpressiveStyle colors = new ExpressiveStyle(fragment.getResourceProvider());
            LinearLayout identityCard = new LinearLayout(sheet.getContext());
            identityCard.setOrientation(LinearLayout.VERTICAL);
            identityCard.setPadding(dp(12), dp(12), dp(12), dp(12));
            identityCard.setBackground(ExpressiveStyle.shape(ExpressiveStyle.mix(colors.surface, colors.primary, .09f), 24, 24));
            TextView nameLabel = ExpressiveStyle.label(sheet.getContext(), displayName, 18, colors.text, true);
            nameLabel.setMaxLines(2);
            nameLabel.setEllipsize(TextUtils.TruncateAt.END);
            identityCard.addView(nameLabel);
            TextView detail = ExpressiveStyle.label(sheet.getContext(), identity, 13, colors.secondary, false);
            detail.setTextDirection(View.TEXT_DIRECTION_LTR);
            identityCard.addView(detail, LayoutHelper.createLinear(-1, -2, 0, 6, 0, 0));
            sheet.addContentView(identityCard);

            LinearLayout warningCard = new LinearLayout(sheet.getContext());
            warningCard.setOrientation(LinearLayout.VERTICAL);
            warningCard.setPadding(dp(12), dp(12), dp(12), dp(12));
            int red = Theme.getColor(Theme.key_text_RedRegular, fragment.getResourceProvider());
            GradientDrawable dangerSurface = ExpressiveStyle.shape(ExpressiveStyle.mix(colors.surface, red, .14f), 20, 20);
            dangerSurface.setStroke(dp(1), red);
            warningCard.setBackground(dangerSurface);
            warningCard.addView(ExpressiveStyle.label(sheet.getContext(),
                    LocaleController.getString(R.string.PluginLevelHeader) + " · " + LocaleController.getString(R.string.PluginLevelTrusted),
                    17, colors.text, true));
            warningCard.addView(ExpressiveStyle.label(sheet.getContext(), warning, 15, colors.text, false),
                    LayoutHelper.createLinear(-1, -2, 0, 8, 0, 0));
            warningCard.addView(ExpressiveStyle.label(sheet.getContext(), risk, 14, colors.text, false),
                    LayoutHelper.createLinear(-1, -2, 0, 8, 0, 0));
            warningCard.addView(ExpressiveStyle.label(sheet.getContext(), authors, 14, colors.text, true),
                    LayoutHelper.createLinear(-1, -2, 0, 8, 0, 0));
            sheet.addContentView(warningCard);
            sheet.addConfirmationButtons(LocaleController.getString(R.string.Cancel),
                    LocaleController.getString(R.string.PluginDeniedGrant), true, confirm);
            fragment.showDialog(sheet);
        } else {
            // Same review and explicit choice when the expressive redesign is off.
            fragment.showDialog(new AlertDialog.Builder(review.activity, fragment.getResourceProvider())
                    .setTitle(title)
                    .setMessage(displayName + "\n" + identity + "\n\n" + warning + "\n" + risk + "\n" + authors)
                    .setPositiveButton(LocaleController.getString(R.string.PluginDeniedGrant), (d, w) -> confirm.run())
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                    .create());
        }
    }

    private static void confirmTrustedGrant(BaseFragment fragment, TrustedGrantReview review) {
        if (!sameGrantHost(fragment, review.activity, review.account, review.operator)
                || LaunchActivity.getSafeLastFragment() != fragment
                || PluginSinkGate.refuseFromPlugin("confirmTrustedGrant", false)
                || !review.submitted.compareAndSet(false, true)) return;
        PluginsController controller = PluginsController.getInstance();
        WeakReference<BaseFragment> reference = new WeakReference<>(fragment);
        try {
            PluginsController.runOnPluginsQueue(() -> {
                boolean[] applied = {false};
                final boolean locked = controller.runPluginPolicyMutation(() -> {
                    if (!sameGrantPolicy(controller, review)
                            || !review.source.equals(controller.registeredPluginSourceForReview(review.id))
                            || !PluginVersionRequirements.matchesReview(review.source, review.digest)
                            || !sameGrantPolicy(controller, review)
                            || !sameGrantHost(reference.get(), review.activity, review.account, review.operator)) return;
                    applied[0] = grantOnePermission(review.id, review.permission, PluginTrustLevel.TRUSTED);
                });
                AndroidUtilities.runOnUIThread(() -> {
                    BaseFragment current = reference.get();
                    if (!sameGrantHost(current, review.activity, review.account, review.operator)
                            || LaunchActivity.getSafeLastFragment() != current) return;
                    if (locked && applied[0]) grantFeedback(current, review.id, review.name);
                    else grantReviewFailed(current, !locked);
                });
            });
        } catch (RuntimeException e) {
            FileLog.e(e);
            grantReviewFailed(fragment, true);
        }
    }

    private static void grantReviewFailed(BaseFragment fragment, boolean busy) {
        BulletinFactory.of(fragment).createErrorBulletin(LocaleController.getString(busy
                ? R.string.PluginsOperationBusy : R.string.PluginGrantReviewChanged)).show();
    }

    private static boolean grantOnePermission(String pluginId, String permission, int level) {
        if (PluginTrustLevel.getLevel(pluginId) < level && !PluginTrustLevel.setLevel(pluginId, level)) return false;
        return PluginPermissions.grant(pluginId, permission);
    }

    private static void applyGrant(BaseFragment fragment, String pluginId, String name, String permission, int level) {
        boolean[] applied = {false};
        boolean changed = PluginsController.getInstance().runPluginPolicyMutation(() ->
                applied[0] = grantOnePermission(pluginId, permission, level));
        if (!changed || !applied[0]) {
            grantReviewFailed(fragment, true);
            return;
        }
        grantFeedback(fragment, pluginId, name);
    }

    private static void grantFeedback(BaseFragment fragment, String pluginId, String name) {
        BulletinFactory.of(fragment)
                .createSimpleBulletin(R.raw.contact_check,
                        LocaleController.formatString(R.string.PluginGrantedRestart, name),
                        LocaleController.getString(R.string.PluginGrantedRestartAction),
                        () -> restartGrantedPlugin(fragment, pluginId))
                .show();
    }

    private static void restartGrantedPlugin(BaseFragment fragment, String pluginId) {
        if (fragment == null || fragment.isFinished || fragment.isPaused() || fragment.getContext() == null) return;
        PluginPermissionsActivity.showPermissionReloadPending(fragment);
        WeakReference<BaseFragment> reference = new WeakReference<>(fragment);
        PluginsController.getInstance().reloadPluginWithResult(pluginId, result ->
                PluginPermissionsActivity.showReloadFeedback(reference.get(), result, true));
    }

    /** Забыть показанное (удаление плагина, смена разрешений). */
    public static void reset(String pluginId) {
        if (TextUtils.isEmpty(pluginId)) {
            return;
        }
        SHOWN.removeIf(mark -> mark.startsWith(pluginId + "|"));
        OVERLAY_SHOWN.remove(pluginId);
        PENDING.removeIf(mark -> mark.startsWith(pluginId + "|"));
    }
}
