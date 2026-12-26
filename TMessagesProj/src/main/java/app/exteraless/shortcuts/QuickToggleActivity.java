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
            if (!ACTION_GHOST_MODE.equals(action) && !ACTION_SAFE_MODE.equals(action)) return;
            SharedConfig.loadConfig();
            if (isPasscodeBlocked()) return;
            ApplicationLoader.postInitApplication();
            if (isPasscodeBlocked()) return;
            CharSequence message = ACTION_GHOST_MODE.equals(action) ? toggleGhostMode() : toggleSafeMode();
            Toast.makeText(getApplicationContext(), message, Toast.LENGTH_SHORT).show();
        } catch (Throwable e) {
            FileLog.e(e);
        } finally {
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
