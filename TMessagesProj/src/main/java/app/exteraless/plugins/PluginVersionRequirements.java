package app.exteraless.plugins;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.regex.Pattern;

/** App compatibility is independent of the materialless release name and the SDK gate. */
final class PluginVersionRequirements {
    private static final Pattern APP_MINIMUM =
            Pattern.compile("(?:>=?\\s*)?[0-9]{1,9}(?:\\.[0-9]{1,9}){0,3}");

    private PluginVersionRequirements() {}

    static boolean canApproveAppMinimum(String app, String sdk) {
        return app != null && APP_MINIMUM.matcher(app.trim()).matches()
                && !PluginsController.checkVersionConstraint(app, PluginsConstants.APP_COMPAT_VERSION)
                && PluginsController.checkVersionConstraint(sdk, PluginsConstants.SDK_VERSION);
    }

    static String error(String app, String sdk, boolean approvedAppMinimum) {
        if (!PluginsController.checkVersionConstraint(sdk, PluginsConstants.SDK_VERSION)) {
            return "requires sdk " + sdk;
        }
        if (!PluginsController.checkVersionConstraint(app, PluginsConstants.APP_COMPAT_VERSION)
                && !(approvedAppMinimum && canApproveAppMinimum(app, sdk))) {
            return "requires app " + app;
        }
        return null;
    }

    static boolean matchesReview(File file, String expected) {
        if (expected == null || expected.length() != 64) return false;
        try {
            return expected.equals(fingerprint(file));
        } catch (IOException e) {
            return false;
        }
    }

    static String fingerprint(File file) throws IOException {
        final MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        try (FileInputStream stream = new FileInputStream(file)) {
            final byte[] buffer = new byte[8192];
            int len;
            while ((len = stream.read(buffer)) != -1) digest.update(buffer, 0, len);
        }
        final String hex = "0123456789abcdef";
        StringBuilder result = new StringBuilder(64);
        for (byte value : digest.digest()) {
            result.append(hex.charAt((value & 0xFF) >>> 4)).append(hex.charAt(value & 0x0F));
        }
        return result.toString();
    }
}
