package app.exteraless.appearance;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Build;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.ui.ActionBar.Theme;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.FileInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Locale;

import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.helpers.TypefaceHelper;

/** A downloaded face is private to this device. A preview never replaces the active face. */
public final class InterfaceFonts {
    public static final int DEFAULT = 0, ROBOTO = 1, CONDENSED = 2, SERIF = 3, SYSTEM = 4, CUSTOM = 5;
    public static final int LAST_CUSTOM = CUSTOM + 2;
    private static final BundledFont[] BUNDLED_FONTS = BundledFont.values();
    public static final int LAST_FAMILY = LAST_CUSTOM + BUNDLED_FONTS.length;
    public static final int MAX_BYTES = 16 * 1024 * 1024;
    private static final String FAMILY = "family", FILE = "local_face", WEIGHT = "weight_";
    public static final int REGULAR = 0, SEMIBOLD = 1, BOLD = 2;
    private static final String OPTIONS = "options_", NAME = "font_name_";
    private static volatile int current = -1;
    private static volatile boolean selectionRecheckPending;
    private static volatile boolean recoveredTypefaceClearPending;
    private static volatile Typeface imported;
    private InterfaceFonts() {}

    // Family IDs are persisted. Append new entries to preserve existing selections.
    public enum BundledFont {
        INTER("Inter", true),
        RUBIK("Rubik", true),
        GOLOS_TEXT("Golos Text", false),
        MANROPE("Manrope", false),
        MONTSERRAT("Montserrat", true),
        NUNITO("Nunito", true),
        OPEN_SANS("Open Sans", true),
        RALEWAY("Raleway", true),
        EXO2("Exo 2", true),
        COMFORTAA("Comfortaa", false),
        JETBRAINS_MONO("JetBrains Mono", true);

        public final String label;
        private final boolean hasItalic;
        private final String assetDirectory;

        BundledFont(String label, boolean hasItalic) {
            this.label = label;
            this.hasItalic = hasItalic;
            assetDirectory = "fonts/interface/" + name().toLowerCase(Locale.ROOT).replace("_", "") + "/";
        }

        public int id() {
            return LAST_CUSTOM + 1 + ordinal();
        }

        private Typeface face(String path, int weight) {
            boolean italic = isItalic(path);
            int styleWeight = styleWeight(path, weight);
            final String asset = switch (styleWeight) {
                case BOLD -> "extrabold";
                case SEMIBOLD -> italic && hasItalic ? "semibold-italic" : "semibold";
                default -> italic && hasItalic ? "italic" : "regular";
            };
            try {
                Typeface face = Typeface.createFromAsset(ApplicationLoader.applicationContext.getAssets(),
                        assetDirectory + asset + ".ttf");
                return italic && !asset.endsWith("italic") ? Typeface.create(face, face.getStyle() | Typeface.ITALIC) : face;
            } catch (RuntimeException e) {
                FileLog.e(e);
                return null;
            }
        }
    }

    public static boolean isLocalFamily(int family) {
        return family >= CUSTOM && family <= LAST_CUSTOM;
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("materialless_fonts", Context.MODE_PRIVATE);
    }

    public static int selected() {
        recoverPendingSelectionForDirectRead();
        return selectedCached();
    }

    private static int selectedCached() {
        return app.exteraless.features.BuiltInFeatures.redesignsEnabled() ? savedSelectionCached() : DEFAULT;
    }

    /**
     * Rare recovery after an unreadable checked receipt. Callers must do
     * any cache invalidation outside the renderer's Hashtable mapping.
     */
    public static boolean recoverPendingSelection() {
        if (!selectionRecheckPending) return false;
        synchronized (InterfaceFonts.class) {
            if (!selectionRecheckPending || ApplicationLoader.applicationContext == null) return false;
            try {
                int value = prefs().getInt(FAMILY, DEFAULT);
                current = value >= DEFAULT && value <= LAST_FAMILY ? value : DEFAULT;
                imported = null;
                recoveredTypefaceClearPending = true;
                selectionRecheckPending = false;
            } catch (RuntimeException ignored) {
                // Keep the last known family; retry only because the receipt was unreadable.
                return false;
            }
        }
        scheduleRecoveredTypefaceRefresh();
        return true;
    }

    private static void scheduleRecoveredTypefaceRefresh() {
        // Even a safe cache-hit recovery can occur just after a failed apply
        // assigned the old face to long-lived paints. Refresh those paints once
        // on the UI queue, using the then-current selection, never in the map.
        try {
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    if (takePendingSelectionCacheClear()) AndroidUtilities.clearTypefaceCache();
                    Theme.refreshInterfaceFonts();
                } catch (RuntimeException error) {
                    FileLog.e(error);
                }
            });
        } catch (RuntimeException error) {
            FileLog.e(error);
        }
    }

    /** Consume a deferred invalidation only from outside the renderer mapping. */
    public static boolean takePendingSelectionCacheClear() {
        if (!recoveredTypefaceClearPending) return false;
        synchronized (InterfaceFonts.class) {
            if (!recoveredTypefaceClearPending) return false;
            recoveredTypefaceClearPending = false;
            return true;
        }
    }

    private static void recoverPendingSelectionForDirectRead() {
        recoverPendingSelection();
    }

    private static int savedSelection() {
        recoverPendingSelectionForDirectRead();
        return savedSelectionCached();
    }

    private static int savedSelectionCached() {
        if (current < 0 && !selectionRecheckPending && ApplicationLoader.applicationContext != null) {
            int value = prefs().getInt(FAMILY, DEFAULT);
            current = value >= DEFAULT && value <= LAST_FAMILY ? value : DEFAULT;
        }
        return Math.max(0, current);
    }

    public static int weight(int family) {
        if (ApplicationLoader.applicationContext == null) return REGULAR;
        return Math.max(REGULAR, Math.min(BOLD, prefs().getInt(WEIGHT + family, REGULAR)));
    }

    private static boolean isItalic(String path) {
        return path.equals(AndroidUtilities.TYPEFACE_RITALIC) || path.equals(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM_ITALIC);
    }

    private static int styleWeight(String path, int weight) {
        int base = path.equals(AndroidUtilities.TYPEFACE_ROBOTO_EXTRA_BOLD) ? BOLD
                : path.equals(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM) || path.equals(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM_ITALIC) ? SEMIBOLD : REGULAR;
        return Math.min(BOLD, base + weight);
    }

    private static File directory() {
        return new File(ApplicationLoader.applicationContext.getNoBackupFilesDir(), "interface-fonts");
    }

    private static String key(int family) {
        return family == CUSTOM ? FILE : FILE + (family - CUSTOM);
    }

    private static File stored(int family) {
        if (!isLocalFamily(family)) return null;
        return stored(prefs(), family);
    }

    private static File stored(SharedPreferences preferences, int family) {
        if (!isLocalFamily(family)) return null;
        String name = preferences.getString(key(family), "");
        return name != null && name.matches("face-\\d+\\.font") ? new File(directory(), name) : null;
    }

    public static final class Preview {
        private final File file;
        public final Typeface face;
        private final byte[] contentDigest;
        private int submittedSlot = -1;
        String name = "", options = "";

        private Preview(File file, Typeface face, byte[] contentDigest) {
            this.file = file;
            this.face = face;
            this.contentDigest = contentDigest;
        }

        public void discard() {
            synchronized (InterfaceFonts.class) {
                // A failed/ambiguous commit may have stored this filename on
                // disk, even if the latest memory read no longer references it.
                // Do not delete a potentially selected font after admission.
                if (submittedSlot >= 0) return;
                try {
                    for (int family = CUSTOM; family <= LAST_CUSTOM; family++) {
                        if (file.equals(stored(family))) return;
                    }
                    file.delete();
                } catch (RuntimeException error) {
                    // Unknown ownership is not permission to delete this file.
                    FileLog.e(error);
                }
            }
        }
    }

    private static final class InvalidFontException extends IOException {
        InvalidFontException(String message) { super(message); }
        InvalidFontException(String message, Throwable cause) { super(message, cause); }
    }

    /** Transaction-local backing check; the rendering cache remains unchanged. */
    private static final class FontFileStamp {
        final File file;
        final long length;
        final long modified;

        FontFileStamp(File file) throws InvalidFontException {
            if (file == null || !file.isFile()) throw new InvalidFontException("Missing font");
            this.file = file;
            length = file.length();
            modified = file.lastModified();
            if (length < 12 || length > MAX_BYTES) throw new InvalidFontException("Invalid font size");
        }

        boolean matches(File actual) {
            return file.equals(actual) && actual.isFile()
                    && length == actual.length() && modified == actual.lastModified();
        }
    }

    private static MessageDigest newFontDigest() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException error) {
            throw new IOException("Font verification unavailable", error);
        }
    }

    private static byte[] fontDigest(File file) throws IOException {
        FontFileStamp stamp = new FontFileStamp(file);
        MessageDigest digest = newFontDigest();
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[32768];
            long total = 0;
            for (int count; (count = in.read(buffer)) != -1;) {
                if (count == 0 || (total += count) > MAX_BYTES) throw new InvalidFontException("Invalid font size");
                digest.update(buffer, 0, count);
            }
            if (total != stamp.length || !stamp.matches(file)) throw new InvalidFontException("Font changed");
        }
        return digest.digest();
    }

    private static Typeface load(File file) throws IOException {
        if (file == null || !file.isFile() || file.length() < 12 || file.length() > MAX_BYTES) throw new InvalidFontException("Missing font");
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
            int signature = in.readInt();
            if (signature != 0x00010000 && signature != 0x4f54544f && signature != 0x74727565) throw new InvalidFontException("Expected TTF or OTF");
            int tables = in.readUnsignedShort();
            if (tables == 0 || 12L + 16L * tables > file.length()) throw new InvalidFontException("Incomplete font");
        } catch (EOFException error) {
            throw new InvalidFontException("Incomplete font", error);
        }
        Typeface face;
        try {
            face = Build.VERSION.SDK_INT >= 26 ? new Typeface.Builder(file).build() : Typeface.createFromFile(file);
        } catch (SecurityException error) {
            throw error;
        } catch (RuntimeException error) {
            throw new InvalidFontException("Invalid font", error);
        }
        if (face == null || face == Typeface.DEFAULT) throw new InvalidFontException("Invalid font");
        return face;
    }

    public static Preview prepare(InputStream input) throws IOException {
        if (input == null) throw new IOException("No font selected");
        File dir = directory();
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot store font");
        MessageDigest digest = newFontDigest();
        File file = File.createTempFile("face-", ".font", dir);
        boolean valid = false;
        try {
            try (FileOutputStream out = new FileOutputStream(file)) {
                byte[] buffer = new byte[32768];
                int total = 0;
                for (int n; (n = input.read(buffer)) != -1;) {
                    if (n == 0 || (total += n) > MAX_BYTES) throw new IOException("Invalid font size");
                    out.write(buffer, 0, n);
                    digest.update(buffer, 0, n);
                }
            }
            byte[] copiedDigest = digest.digest();
            Typeface face = load(file);
            if (!Arrays.equals(copiedDigest, fontDigest(file))) throw new InvalidFontException("Font changed");
            Preview preview = new Preview(file, face, copiedDigest);
            valid = true;
            return preview;
        } finally {
            if (!valid) file.delete();
        }
    }

    public static boolean hasSavedFont(int family) {
        File file = stored(family);
        return file != null && file.isFile();
    }

    public static Typeface local() {
        int family = selected();
        return local(isLocalFamily(family) ? family : CUSTOM);
    }

    public static synchronized Typeface local(int family) {
        if (family == selectedCached() && imported != null) return imported;
        File file = stored(family);
        if (file == null) return null;
        try {
            Typeface face = load(file);
            if (family == selectedCached()) imported = face;
            return face;
        } catch (IOException | RuntimeException e) {
            FileLog.e(e);
            return null;
        }
    }

    public static synchronized boolean delete(int family) {
        if (!isLocalFamily(family)) return false;
        File file = stored(family);
        if (file == null) return false;
        int selectedFamily = savedSelection();
        boolean active = selectedFamily == family;
        boolean affectsFallback = fallbackFamily(selectedFamily, null) == family;
        SharedPreferences.Editor edit = prefs().edit().remove(key(family)).remove(WEIGHT + family)
                .remove(OPTIONS + file.getName()).remove(NAME + file.getName());
        if (active) edit.putInt(FAMILY, DEFAULT);
        if (!edit.commit()) return false;
        file.delete();
        if (active) {
            imported = null;
            current = DEFAULT;
        }
        if (active || affectsFallback) {
            AndroidUtilities.clearTypefaceCache();
            Theme.refreshInterfaceFonts();
        }
        return true;
    }

    public static String localName(int family, Preview preview) {
        File file = preview == null ? stored(family) : preview.file;
        return preview != null ? preview.name : file == null ? "" : prefs().getString(NAME + file.getName(), "");
    }

    private static String localOptions(int family, Preview preview) {
        File file = preview == null ? stored(family) : preview.file;
        return preview != null ? preview.options : file == null ? "" : prefs().getString(OPTIONS + file.getName(), "");
    }

    public static java.util.List<InterfaceFontVariants.Axis> editableAxes(int family, Preview preview) {
        return Build.VERSION.SDK_INT < 26 ? java.util.Collections.emptyList()
                : InterfaceFontVariants.axes(preview == null ? stored(family) : preview.file);
    }

    public static java.util.Map<String, Float> axisValues(int family, Preview preview) {
        return InterfaceFontVariants.readValues(localOptions(family, preview).split("\\|", -1)[0]);
    }

    private static File fallbackFile(int family, Preview preview) {
        String[] parts = localOptions(family, preview).split("\\|", -1);
        if (parts.length != 2 || !parts[1].matches("face-\\d+\\.font")) return null;
        for (int i = CUSTOM; i <= LAST_CUSTOM; i++) if (i != family) {
            File candidate = stored(i);
            if (candidate != null && candidate.getName().equals(parts[1]) && candidate.isFile()) return candidate;
        }
        return null;
    }

    public static int fallbackFamily(int family, Preview preview) {
        File fallback = fallbackFile(family, preview);
        if (fallback == null) return -1;
        for (int i = CUSTOM; i <= LAST_CUSTOM; i++) if (fallback.equals(stored(i))) return i;
        return -1;
    }

    public static synchronized boolean saveVariants(int family, Preview preview, java.util.Map<String, Float> axes, int fallback) {
        if (!isLocalFamily(family) || Build.VERSION.SDK_INT < 26 || fallback == family) return false;
        File file = preview == null ? stored(family) : preview.file;
        if (file == null || !file.isFile()) return false;
        File spare = Build.VERSION.SDK_INT >= 29 ? stored(fallback) : null;
        if (fallback >= CUSTOM && (spare == null || !spare.isFile() || spare.equals(file))) return false;
        String config = InterfaceFontVariants.encode(axes) + "|" + (spare == null ? "" : spare.getName());
        if (preview != null) {
            // Updating an imported preview never changes globally rendered text.
            if (preview.submittedSlot >= 0) return false;
            preview.options = config;
            return true;
        }
        try {
            SharedPreferences p = prefs();
            String key = OPTIONS + file.getName();
            boolean committed = p.edit().putString(key, config).commit();
            if (savedSelection() == family) {
                AndroidUtilities.clearTypefaceCache();
                Theme.refreshInterfaceFonts();
            }
            return committed && config.equals(p.getString(key, ""));
        } catch (RuntimeException error) {
            FileLog.e(error);
            return false;
        }
    }

    public static Typeface variantSample(int family, Preview preview, java.util.Map<String, Float> axes, int fallback) {
        File file = preview == null ? stored(family) : preview.file;
        File spare = fallback >= CUSTOM && fallback != family ? stored(fallback) : null;
        Typeface result = InterfaceFontVariants.face(file, spare, InterfaceFontVariants.encode(axes), 400, false);
        return result != null ? result : face(family, AndroidUtilities.TYPEFACE_ROBOTO_REGULAR, REGULAR, preview == null ? null : preview.face);
    }

    private static Typeface variantFace(int family, String path, int weight, Preview preview) {
        if (!isLocalFamily(family)) return null;
        File file = preview == null ? stored(family) : preview.file;
        int role = styleWeight(path, weight);
        int actualWeight = role == BOLD ? 800 : role == SEMIBOLD ? 650 : 400;
        return InterfaceFontVariants.face(file, fallbackFile(family, preview), localOptions(family, preview).split("\\|", -1)[0],
                actualWeight, isItalic(path));
    }

    public static Typeface resolve(String path) {
        if (!app.exteraless.features.BuiltInFeatures.redesignsEnabled()) return null;
        int family = selectedCached();
        int weight = weight(family);
        if (family == DEFAULT && weight == REGULAR) return null;
        return switch (path) {
            case AndroidUtilities.TYPEFACE_ROBOTO_REGULAR, AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM,
                 AndroidUtilities.TYPEFACE_ROBOTO_EXTRA_BOLD, AndroidUtilities.TYPEFACE_RITALIC,
                 AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM_ITALIC -> {
                Typeface variant = variantFace(family, path, weight, null);
                yield variant == null ? face(family, path, weight, null) : variant;
            }
            default -> null;
        };
    }

    public static Typeface sample(int family, boolean bold) {
        return sample(family, weight(family), bold, null);
    }

    public static Typeface sample(int family, int weight, boolean bold, Preview preview) {
        String path = bold ? AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM : AndroidUtilities.TYPEFACE_ROBOTO_REGULAR;
        Typeface variant = variantFace(family, path, weight, preview);
        return variant != null ? variant : face(family, path, weight, preview != null ? preview.face : null);
    }

    private static Typeface face(int family, String path, int weight, Typeface preview) {
        if (family > LAST_CUSTOM && family <= LAST_FAMILY) {
            return BUNDLED_FONTS[family - LAST_CUSTOM - 1].face(path, weight);
        }
        boolean italic = isItalic(path);
        if (family == DEFAULT && NekoConfig.typeface.Bool()) {
            Typeface base = TypefaceHelper.createTypeface(path);
            return weight == REGULAR ? base : weighted(base, styleWeight(path, weight), italic);
        }
        if (family == DEFAULT || family == ROBOTO) {
            String asset = switch (styleWeight(path, weight)) {
                case BOLD -> AndroidUtilities.TYPEFACE_ROBOTO_EXTRA_BOLD;
                case SEMIBOLD -> italic ? AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM_ITALIC : AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM;
                default -> italic ? AndroidUtilities.TYPEFACE_RITALIC : AndroidUtilities.TYPEFACE_ROBOTO_REGULAR;
            };
            Typeface base = Typeface.createFromAsset(ApplicationLoader.applicationContext.getAssets(), asset);
            return italic && !isItalic(asset) ? Typeface.create(base, base.getStyle() | Typeface.ITALIC) : base;
        }
        Typeface base = switch (family) {
            case CONDENSED -> Typeface.create("sans-serif-condensed", Typeface.NORMAL);
            case SERIF -> Typeface.SERIF;
            case SYSTEM -> Typeface.DEFAULT;
            case CUSTOM, CUSTOM + 1, LAST_CUSTOM -> preview != null ? preview : local(family);
            default -> null;
        };
        if (base == null || weight == REGULAR && path.equals(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR)) return base;
        return weighted(base, styleWeight(path, weight), italic);
    }

    private static Typeface weighted(Typeface base, int weight, boolean italic) {
        if (base == null) return null;
        int value = switch (weight) {
            case BOLD -> 800;
            case SEMIBOLD -> 650;
            default -> 400;
        };
        return Build.VERSION.SDK_INT >= 28 ? Typeface.create(base, value, italic)
                : Typeface.create(base, (italic ? Typeface.ITALIC : 0) | (weight > REGULAR ? Typeface.BOLD : 0));
    }

    public enum ApplyResult { APPLIED, REJECTED, UNCONFIRMED }

    public static boolean apply(int family, Preview preview) {
        try {
            return apply(family, weight(family), preview);
        } catch (RuntimeException error) {
            FileLog.e(error);
            return false;
        }
    }

    public static synchronized boolean apply(int family, int weight, Preview preview) {
        return applyChecked(family, weight, preview) == ApplyResult.APPLIED;
    }

    private static boolean canSubmitPreview(SharedPreferences preferences, int family, Preview preview) {
        if (preview.submittedSlot >= 0 && preview.submittedSlot != family) return false;
        File previous = stored(preferences, family);
        // Same-file, same-slot retry is safe after an unconfirmed submission;
        // never replace a different occupied slot or share one file across slots.
        if (previous != null && previous.isFile() && !previous.equals(preview.file)) return false;
        for (int slot = CUSTOM; slot <= LAST_CUSTOM; slot++) {
            if (slot != family && preview.file.equals(stored(preferences, slot))) return false;
        }
        return preview.file.getName().matches("face-\\d+\\.font")
                && new File(directory(), preview.file.getName()).equals(preview.file);
    }

    /** Explicit checked font apply; only a known invalid input is a pre-write rejection. */
    public static synchronized ApplyResult applyChecked(int family, int weight, Preview preview) {
        if (family < DEFAULT || family > LAST_FAMILY || weight < REGULAR || weight > BOLD ||
                (preview != null && !isLocalFamily(family))) return ApplyResult.REJECTED;
        SharedPreferences preferences;
        FontFileStamp expected = null;
        Typeface next = null;
        try {
            if (family > LAST_CUSTOM && sample(family, weight, false, null) == null) return ApplyResult.REJECTED;
            preferences = prefs();
            if (isLocalFamily(family)) {
                if (preview != null && !canSubmitPreview(preferences, family, preview)) return ApplyResult.REJECTED;
                File file = preview == null ? stored(preferences, family) : preview.file;
                expected = new FontFileStamp(file);
                // Never validate an explicitly selected local font through the
                // imported render cache: the saved backing may have changed.
                Typeface loaded = load(file);
                if (!expected.matches(file)) return ApplyResult.REJECTED;
                if (preview != null) {
                    if (!Arrays.equals(preview.contentDigest, fontDigest(file)) || !expected.matches(file)) {
                        return ApplyResult.REJECTED;
                    }
                    // The prepared face is still the exact validated file.
                    next = preview.face;
                } else {
                    next = loaded;
                }
            }
        } catch (InvalidFontException error) {
            FileLog.e(error);
            return ApplyResult.REJECTED;
        } catch (IOException | RuntimeException error) {
            FileLog.e(error);
            return ApplyResult.UNCONFIRMED;
        }

        boolean submitted = false;
        boolean committed = false;
        try {
            SharedPreferences.Editor edit = preferences.edit().putInt(FAMILY, family).putInt(WEIGHT + family, weight);
            if (preview != null) edit.putString(key(family), preview.file.getName())
                    .putString(OPTIONS + preview.file.getName(), preview.options)
                    .putString(NAME + preview.file.getName(), preview.name);
            if (expected != null && (!expected.matches(expected.file)
                    || preview == null && !expected.file.equals(stored(preferences, family)))) return ApplyResult.REJECTED;
            if (preview != null) {
                if (!canSubmitPreview(preferences, family, preview)) return ApplyResult.REJECTED;
                preview.submittedSlot = family;
            }
            submitted = true;
            committed = edit.commit();
        } catch (RuntimeException error) {
            FileLog.e(error);
        }
        if (!submitted) return ApplyResult.UNCONFIRMED;

        boolean confirmed = reconcileAppliedSelection(preferences, family, weight, expected, next, preview, committed);
        boolean refreshed = false;
        try {
            AndroidUtilities.clearTypefaceCache();
            Theme.refreshInterfaceFonts();
            refreshed = true;
        } catch (RuntimeException error) {
            FileLog.e(error);
        }
        // Re-observe after refresh, which can run callbacks; a successful
        // earlier receipt alone cannot establish that this selection is still live.
        boolean familyPendingAfterRefresh = selectionRecheckPending;
        boolean stillConfirmed = reconcileAppliedSelection(preferences, family, weight, expected, next, preview, committed);
        if (!confirmed || !stillConfirmed || !refreshed) {
            try {
                AndroidUtilities.clearTypefaceCache();
            } catch (RuntimeException error) {
                FileLog.e(error);
            }
        }
        // Storage can become readable only after the synchronous refresh.
        // In that case the last reconciliation recovered the raw family
        // directly, and the paints need the same deferred refresh.
        if (familyPendingAfterRefresh && !selectionRecheckPending) scheduleRecoveredTypefaceRefresh();
        return confirmed && stillConfirmed && refreshed ? ApplyResult.APPLIED : ApplyResult.UNCONFIRMED;
    }

    /**
     * Reconcile the raw selection, not selected(), which hides custom fonts
     * while Classic is enabled. A false commit may already have changed memory.
     */
    private static boolean reconcileAppliedSelection(SharedPreferences preferences, int family, int weight,
            FontFileStamp expected, Typeface next, Preview preview, boolean committed) {
        final int observed;
        try {
            observed = preferences.getInt(FAMILY, Integer.MIN_VALUE);
        } catch (RuntimeException error) {
            FileLog.e(error);
            // Keep the last known family; an unreadable backing cannot safely
            // keep a cached local face associated with that unknown state.
            imported = null;
            selectionRecheckPending = true;
            return false;
        }
        current = observed >= DEFAULT && observed <= LAST_FAMILY ? observed : DEFAULT;
        imported = null;
        selectionRecheckPending = false;
        boolean exactBacking = !isLocalFamily(family);
        if (isLocalFamily(current)) {
            try {
                File actual = stored(preferences, current);
                if (actual != null && actual.isFile()) {
                    if (observed == family && expected != null && expected.matches(actual)
                            && (preview == null || Arrays.equals(preview.contentDigest, fontDigest(actual)))
                            && expected.matches(actual)) {
                        imported = next;
                        exactBacking = imported != null;
                    } else {
                        // The actual observed slot differs or its backing
                        // changed. Refresh that cache only, without rewriting it.
                        FontFileStamp actualStamp = new FontFileStamp(actual);
                        Typeface loaded = load(actual);
                        if (actualStamp.matches(actual)) imported = loaded;
                    }
                }
            } catch (IOException | RuntimeException error) {
                FileLog.e(error);
                imported = null;
                return false;
            }
        }
        try {
            return committed && observed == family && exactBacking
                    && preferences.getInt(WEIGHT + family, Integer.MIN_VALUE) == weight
                    && (preview == null || preview.options.equals(preferences.getString(OPTIONS + preview.file.getName(), ""))
                    && preview.name.equals(preferences.getString(NAME + preview.file.getName(), "")));
        } catch (RuntimeException error) {
            FileLog.e(error);
            return false;
        }
    }
}
