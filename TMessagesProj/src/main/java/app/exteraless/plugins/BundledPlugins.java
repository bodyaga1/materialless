package app.exteraless.plugins;

/** Compatibility for previously installed plugins; no plugins are bundled now. */
public final class BundledPlugins {
    private static final String HIDE_VIA_BOT = "hide_via_bot";

    private BundledPlugins() {
    }

    public static boolean hideViaBot() {
        if (app.exteraless.features.BuiltInFeatures.hideViaBot()) return true;
        PluginsController controller = PluginsController.getInstance();
        if (!controller.isEngineEnabled() || controller.isSafeMode()) return false;
        Plugin plugin = controller.getPlugin(HIDE_VIA_BOT);
        return plugin != null && plugin.isEnabled() && plugin.loaded;
    }
}
