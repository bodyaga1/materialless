package app.exteraless.shortcuts;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;

import app.exteraless.plugins.PluginsController;
import tw.nekomimi.nekogram.NekoConfig;

public class QuickToggleActivity extends Activity {

    public static final String ACTION_GHOST_MODE = "app.exteraless.action.TOGGLE_GHOST_MODE";
    public static final String ACTION_SAFE_MODE = "app.exteraless.action.TOGGLE_SAFE_MODE";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final String action = getIntent() == null ? null : getIntent().getAction();
        try {
            if (!ACTION_GHOST_MODE.equals(action) && !ACTION_SAFE_MODE.equals(action)) {
                finish();
                return;
            }
            SharedConfig.loadConfig();
            if (isPasscodeBlocked()) {
                finish();
                return;
            }
            ApplicationLoader.postInitApplication();
            if (isPasscodeBlocked()) {
                finish();
                return;
            }
            final boolean ghost = ACTION_GHOST_MODE.equals(action);
            final boolean before = ghost ? NekoConfig.isGhostModeActive() : PluginsController.getInstance().isSafeMode();
            // The launcher needs an exported activity. The caller must not be
            // able to change privacy or plugin execution without a real tap.
            final android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                    .setTitle(LocaleController.getString(ghost ? R.string.GhostMode : R.string.PluginsSafeMode))
                    .setMessage(LocaleController.getString(R.string.AreYouSure))
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), (d, which) -> finish())
                    .setPositiveButton(LocaleController.getString(before ? R.string.Disable : R.string.Enable), (d, which) -> {
                        try {
                            if (isPasscodeBlocked()) return;
                            boolean now = ghost ? NekoConfig.isGhostModeActive() : PluginsController.getInstance().isSafeMode();
                            if (now != before) return;
                            CharSequence message = ghost ? toggleGhostMode() : toggleSafeMode();
                            Toast.makeText(getApplicationContext(), message, Toast.LENGTH_SHORT).show();
                        } catch (Throwable e) {
                            FileLog.e(e);
                        } finally {
                            finish();
                        }
                    })
                    .setOnCancelListener(d -> finish())
                    .create();
            dialog.show();
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
        } catch (Throwable e) {
            FileLog.e(e);
            finish();
        }
    }

    private boolean isPasscodeBlocked() {
        return SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter
                || AndroidUtilities.needShowPasscode(false);
    }

    private CharSequence toggleGhostMode() {
        try {
            NekoConfig.toggleGhostMode();
        } catch (Throwable e) {
            FileLog.e(e);
        }
        return LocaleController.getString(NekoConfig.isGhostModeActive()
                ? R.string.GhostModeEnabled
                : R.string.GhostModeDisabled);
    }

    private CharSequence toggleSafeMode() {
        final PluginsController controller = PluginsController.getInstance();
        final boolean enabled = !controller.isSafeMode();
        controller.restart(enabled);
        return LocaleController.getString(enabled
                ? R.string.PluginsSafeModeEnabledNow
                : R.string.PluginsSafeModeDisabledNow);
    }
}
