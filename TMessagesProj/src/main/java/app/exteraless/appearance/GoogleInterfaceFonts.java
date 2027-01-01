package app.exteraless.appearance;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Google catalog / CSS import adapted from exteraGram GoogleFonts.kt (GPL-3.0-or-later).
 * Copyright exteraGram 2022–2026, see https://github.com/exteraSquad/exteraGram/blob/216aa7de4398173b2b7e484e08aba1a81300f521/TMessagesProj/src/main/java/com/exteragram/messenger/fonts/GoogleFonts.kt
 * Requests only take place on explicit catalog/import actions, never at startup.
 */
public final class GoogleInterfaceFonts {
    private static final String CATALOG = "https://fonts.google.com/metadata/fonts";
    private static final String CSS = "https://fonts.googleapis.com/css2?family=";
    private static List<Family> cached;
    private static long loadedAt;
    private GoogleInterfaceFonts() {}

    public static final class Family {
        public final String name;
        public final int weight, popularity;
        public final boolean italic, cyrillic;
        Family(String name, int weight, boolean italic, boolean cyrillic, int popularity) {
            this.name = name;
            this.weight = weight;
            this.italic = italic;
            this.cyrillic = cyrillic;
            this.popularity = popularity;
        }
        @Override public String toString() { return name + (cyrillic ? " · Аа" : " · Aa"); }
    }

    public static synchronized List<Family> catalog() throws Exception {
        if (cached != null && System.currentTimeMillis() - loadedAt < 7L * 24L * 60L * 60L * 1000L) return cached;
        String raw = new String(fetch(CATALOG, InterfaceFonts.MAX_BYTES), StandardCharsets.UTF_8);
        int start = raw.indexOf('{');
        if (start < 0) throw new IOException("Invalid catalog");
        JSONArray items = new JSONObject(raw.substring(start)).getJSONArray("familyMetadataList");
        ArrayList<Family> fonts = new ArrayList<>();
        for (int i = 0; i < Math.min(10000, items.length()); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            String name = item.optString("family", "");
            JSONObject styles = item.optJSONObject("fonts");
            if (name.isEmpty() || name.length() > 160 || containsControls(name) || styles == null) continue;
            int weight = 0, bestScore = Integer.MAX_VALUE;
            boolean italic = false, cyrillic = false;
            java.util.Iterator<String> keys = styles.keys();
            while (keys.hasNext()) {
                String style = keys.next();
                if (!style.matches("[1-9][0-9]{1,2}i?")) continue;
                boolean it = style.endsWith("i");
                int candidate = Integer.parseInt(it ? style.substring(0, style.length() - 1) : style);
                int score = Math.abs(candidate - 400) + (it ? 2000 : 0);
                if (score < bestScore) { bestScore = score; weight = candidate; italic = it; }
            }
            if (weight == 0) continue;
            JSONArray subsets = item.optJSONArray("subsets");
            if (subsets != null) for (int j = 0; j < subsets.length(); j++) cyrillic |= "cyrillic".equals(subsets.optString(j));
            fonts.add(new Family(name, weight, italic, cyrillic, item.optInt("popularity", Integer.MAX_VALUE)));
        }
        if (fonts.isEmpty()) throw new IOException("Empty catalog");
        fonts.sort(Comparator.comparingInt((Family f) -> f.popularity).thenComparing(f -> f.name));
        cached = java.util.Collections.unmodifiableList(fonts);
        loadedAt = System.currentTimeMillis();
        return cached;
    }

    private static boolean containsControls(String name) {
        for (int i = 0; i < name.length(); i++) if (Character.isISOControl(name.charAt(i))) return true;
        return false;
    }

    public static InterfaceFonts.Preview download(Family family) throws Exception {
        String request = CSS + URLEncoder.encode(family.name, "UTF-8") +
                (family.italic ? ":ital,wght@1," : ":wght@") + family.weight;
        String css = new String(fetch(request, 512 * 1024), StandardCharsets.UTF_8);
        String source = source(css, family.name, family.weight, family.italic);
        if (source == null) throw new IOException("No complete TTF source");
        byte[] bytes = fetch(source, InterfaceFonts.MAX_BYTES);
        InterfaceFonts.Preview preview = InterfaceFonts.prepare(new ByteArrayInputStream(bytes));
        preview.name = family.name;
        return preview;
    }

    static String source(String css, String name, int weight, boolean italic) {
        Matcher rule = Pattern.compile("@font-face\\s*\\{([^}]*)\\}").matcher(css);
        while (rule.find()) {
            String block = rule.group(1);
            Matcher family = Pattern.compile("font-family:\\s*['\"]([^'\"]+)['\"]").matcher(block);
            Matcher style = Pattern.compile("font-style:\\s*(\\w+)").matcher(block);
            Matcher w = Pattern.compile("font-weight:\\s*(\\d+)\\s*;").matcher(block);
            Matcher src = Pattern.compile("src:\\s*url\\((https://[^)]+)\\)\\s*format\\(['\"]truetype['\"]\\)").matcher(block);
            // Legacy UA returns full TTF. A subset-only CSS response is not a full face.
            if (block.contains("unicode-range:") || !family.find() || !family.group(1).equals(name) ||
                    !style.find() || !(italic ? "italic" : "normal").equals(style.group(1)) ||
                    !w.find() || !w.group(1).equals(String.valueOf(weight)) || !src.find()) continue;
            if (allowed(src.group(1), "fonts.gstatic.com")) return src.group(1);
        }
        return null;
    }

    static boolean allowed(String value, String host) {
        try {
            URI uri = URI.create(value);
            return "https".equals(uri.getScheme()) && host.equals(uri.getHost()) &&
                    uri.getRawUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443);
        } catch (RuntimeException ignored) { return false; }
    }

    private static byte[] fetch(String url, int limit) throws IOException {
        if (!allowed(url, "fonts.google.com") && !allowed(url, "fonts.googleapis.com") && !allowed(url, "fonts.gstatic.com"))
            throw new IOException("Invalid font source");
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(15000);
        // Request complete TTF, rather than modern browser WOFF2 subsets.
        conn.setRequestProperty("User-Agent", "Mozilla/5.0");
        try {
            if (conn.getResponseCode() != 200 || conn.getContentLength() > limit) throw new IOException("Font download failed");
            try (InputStream input = conn.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[32768];
                for (int n; (n = input.read(buffer)) != -1;) {
                    if (n <= 0 || output.size() + n > limit) throw new IOException("Font download too large");
                    output.write(buffer, 0, n);
                }
                return output.toByteArray();
            }
        } finally { conn.disconnect(); }
    }
}
