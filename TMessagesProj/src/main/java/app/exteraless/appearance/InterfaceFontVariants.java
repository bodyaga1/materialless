package app.exteraless.appearance;

import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.graphics.fonts.FontFamily;
import android.graphics.fonts.FontStyle;
import android.os.Build;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Adapted from exteraGram's FontFile.java / CustomFonts.kt, copyright exteraGram 2022–2026
 * (GPL-3.0-or-later): https://github.com/exteraSquad/exteraGram/tree/216aa7de4398173b2b7e484e08aba1a81300f521/TMessagesProj/src/main/java/com/exteragram/messenger/fonts
 * Only reads the fvar table; it never rewrites an imported user's font.
 */
public final class InterfaceFontVariants {
    private InterfaceFontVariants() {}

    public static final class Axis {
        public final String tag;
        public final float min, def, max;
        Axis(String tag, float min, float def, float max) {
            this.tag = tag; this.min = min; this.def = def; this.max = max;
        }
    }

    /** Bounded SFNT table reader. Malformed fonts have no editable axes. */
    public static List<Axis> axes(File file) {
        if (file == null || !file.isFile()) return Collections.emptyList();
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long length = in.length();
            if (length < 12 || length > InterfaceFonts.MAX_BYTES) return Collections.emptyList();
            int version = in.readInt();
            if (version != 0x00010000 && version != 0x4f54544f && version != 0x74727565) return Collections.emptyList();
            int count = in.readUnsignedShort();
            if (count < 1 || count > 256 || 12L + count * 16L > length) return Collections.emptyList();
            in.seek(12);
            long start = 0, size = 0;
            for (int i = 0; i < count; i++) {
                int tag = in.readInt();
                in.readInt();
                long offset = in.readInt() & 0xffffffffL;
                long bytes = in.readInt() & 0xffffffffL;
                if (tag == 0x66766172) { start = offset; size = bytes; }
            }
            if (start < 12L + count * 16L || size < 16 || start + size > length) return Collections.emptyList();
            in.seek(start);
            if (in.readInt() != 0x00010000) return Collections.emptyList();
            int offset = in.readUnsignedShort();
            in.readUnsignedShort();
            int axisCount = in.readUnsignedShort(), axisSize = in.readUnsignedShort();
            if (offset < 16 || axisCount > 64 || axisSize < 20 || offset + (long) axisCount * axisSize > size) return Collections.emptyList();
            Map<String, Axis> result = new LinkedHashMap<>();
            for (int i = 0; i < axisCount; i++) {
                in.seek(start + offset + (long) i * axisSize);
                byte[] tagBytes = new byte[4];
                in.readFully(tagBytes);
                String tag = new String(tagBytes, java.nio.charset.StandardCharsets.US_ASCII);
                float min = in.readInt() / 65536f, def = in.readInt() / 65536f, max = in.readInt() / 65536f;
                int flags = in.readUnsignedShort();
                if (tag.matches("[A-Za-z0-9]{4}") && min <= def && def <= max && max > min && (flags & 1) == 0) {
                    result.putIfAbsent(tag, new Axis(tag, min, def, max));
                }
            }
            return new ArrayList<>(result.values());
        } catch (IOException | RuntimeException ignored) {
            return Collections.emptyList();
        }
    }

    public static Map<String, Float> readValues(String encoded) {
        Map<String, Float> result = new LinkedHashMap<>();
        if (encoded == null || encoded.length() > 4096) return result;
        for (String part : encoded.split(";")) {
            String[] pair = part.split("=", 2);
            if (pair.length != 2 || !pair[0].matches("[A-Za-z0-9]{4}")) continue;
            try {
                float value = Float.parseFloat(pair[1]);
                if (!Float.isNaN(value) && !Float.isInfinite(value)) result.put(pair[0], value);
            } catch (NumberFormatException ignored) {}
        }
        return result;
    }

    public static String encode(Map<String, Float> values) {
        StringBuilder result = new StringBuilder();
        for (Map.Entry<String, Float> entry : values.entrySet()) {
            if (result.length() > 4000) break;
            if (entry.getKey().matches("[A-Za-z0-9]{4}") && entry.getValue() != null
                    && !Float.isNaN(entry.getValue()) && !Float.isInfinite(entry.getValue())) {
                result.append(entry.getKey()).append('=').append(entry.getValue()).append(';');
            }
        }
        return result.toString();
    }

    static String variationSettings(List<Axis> axes, String encoded, int weight, boolean italic) {
        Map<String, Float> values = readValues(encoded);
        StringBuilder result = new StringBuilder();
        for (Axis axis : axes) {
            float value = values.getOrDefault(axis.tag, axis.def);
            if ("wght".equals(axis.tag)) value = values.getOrDefault(axis.tag, 400f) + weight - 400;
            if ("ital".equals(axis.tag)) value = italic ? 1f : 0f;
            if ("slnt".equals(axis.tag) && !values.containsKey(axis.tag)) value = italic ? axis.min : axis.def;
            value = Math.max(axis.min, Math.min(axis.max, value));
            if (result.length() != 0) result.append(", ");
            result.append("'").append(axis.tag).append("' ").append(value);
        }
        return result.toString();
    }

    /** Null means keep the existing legacy font renderer. */
    static Typeface face(File primary, File fallback, String options, int weight, boolean italic) {
        if (primary == null || Build.VERSION.SDK_INT < 26) return null;
        List<Axis> axes = axes(primary);
        if (axes.isEmpty() && (fallback == null || Build.VERSION.SDK_INT < 29)) return null;
        String settings = variationSettings(axes, options, weight, italic);
        boolean slanted = false;
        for (Axis axis : axes) if ("ital".equals(axis.tag) || "slnt".equals(axis.tag)) slanted = true;
        boolean syntheticItalic = italic && !slanted;
        try {
            Typeface result = null;
            if (Build.VERSION.SDK_INT >= 29 && fallback != null) {
                try { result = Fallback.build(primary, fallback, settings, weight, italic && !syntheticItalic); }
                catch (IOException | RuntimeException ignored) { /* primary still available */ }
            }
            if (result == null) {
                Typeface.Builder builder = new Typeface.Builder(primary).setWeight(weight).setItalic(italic && !syntheticItalic);
                if (!settings.isEmpty()) builder.setFontVariationSettings(settings);
                result = builder.build();
            }
            if (result == null || result == Typeface.DEFAULT) return null;
            return syntheticItalic && Build.VERSION.SDK_INT >= 28 ? Typeface.create(result, weight, true)
                    : syntheticItalic ? Typeface.create(result, result.getStyle() | Typeface.ITALIC) : result;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static final class Fallback {
        static Typeface build(File primary, File fallback, String settings, int weight, boolean italic) throws IOException {
            Font.Builder one = new Font.Builder(primary).setWeight(weight)
                    .setSlant(italic ? FontStyle.FONT_SLANT_ITALIC : FontStyle.FONT_SLANT_UPRIGHT);
            if (!settings.isEmpty()) one.setFontVariationSettings(settings);
            FontFamily main = new FontFamily.Builder(one.build()).build();
            FontFamily spare = new FontFamily.Builder(new Font.Builder(fallback).build()).build();
            return new Typeface.CustomFallbackBuilder(main).addCustomFallback(spare)
                    .setSystemFallback("sans-serif")
                    .setStyle(new FontStyle(weight, italic ? FontStyle.FONT_SLANT_ITALIC : FontStyle.FONT_SLANT_UPRIGHT))
                    .build();
        }
    }
}
