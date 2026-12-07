package app.exteraless.badges;

import android.util.Base64;

import com.exteragram.messenger.api.dto.BadgeDTO;
import com.exteragram.messenger.api.model.ProfileStatus;
import com.exteragram.messenger.badges.BadgesController;
import com.exteragram.messenger.badges.source.BadgeInfo;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;
import java.util.TreeMap;

/**
 * Список бейджей: подписанный JSON с user_id -> (id кастомного эмодзи, текст).
 * Клиенты читают и проверяют подпись, владелец через экран «Бейджи» меняет список и коммитит файл в GitHub.
 */
public final class BadgesRepository {

    public static final BadgesRepository INSTANCE = new BadgesRepository();

    public interface Result {
        void done(boolean ok, String message);
    }

    /** Максимум бейджей у одного пользователя. */
    public static final int MAX_BADGES = 3;

    public static final class Badge {
        public final long documentId;
        public final String text;

        public Badge(long documentId, String text) {
            this.documentId = documentId;
            this.text = clean(text);
        }
    }

    public static final class Entry {
        public final long id;
        public final ArrayList<Badge> badges;
        /** Первый бейдж: для старых мест, где показывается один. */
        public final long documentId;
        public final String text;

        public Entry(long id, long documentId, String text) {
            this(id, single(documentId, text));
        }

        public Entry(long id, ArrayList<Badge> badges) {
            this.id = id;
            this.badges = badges;
            this.documentId = badges.isEmpty() ? 0 : badges.get(0).documentId;
            this.text = badges.isEmpty() ? "" : badges.get(0).text;
        }

        private static ArrayList<Badge> single(long documentId, String text) {
            ArrayList<Badge> list = new ArrayList<>();
            list.add(new Badge(documentId, text));
            return list;
        }
    }

    private static final String SIGN_PREFIX = "materialless-badges-v1";

    private final TreeMap<Long, Entry> entries = new TreeMap<>();
    private final java.util.concurrent.ConcurrentHashMap<Long, java.util.List<BadgeDTO>> allBadges =
            new java.util.concurrent.ConcurrentHashMap<>();
    private boolean started;

    private BadgesRepository() {
    }

    private static String clean(String text) {
        return text == null ? "" : text.replace('\n', ' ').replace('\r', ' ').replace('|', ' ').trim();
    }

    /** Вызывается из BadgesController при первом запросе бейджа. Не блокирует: кэш читается сразу, сеть в фоне. */
    public synchronized void ensureStarted() {
        if (started) {
            return;
        }
        started = true;
        try {
            load(BadgesConfig.cachedJson());
        } catch (Throwable ignore) {
        }
        if (System.currentTimeMillis() - BadgesConfig.fetchedAt() > BadgesConfig.REFRESH_INTERVAL_MS) {
            refresh(null);
        }
    }

    public synchronized ArrayList<Entry> list() {
        return new ArrayList<>(entries.values());
    }

    /** Все бейджи пользователя (до трёх); пусто, если ничего не выдано. */
    public java.util.List<BadgeDTO> badgesOf(long id) {
        ensureStarted();
        java.util.List<BadgeDTO> list = allBadges.get(id);
        return list == null ? java.util.Collections.<BadgeDTO>emptyList() : list;
    }

    public synchronized Entry get(long userId) {
        return entries.get(userId);
    }

    /** Старое поведение: заменяет все бейджи пользователя одним. */
    public synchronized void put(long userId, long documentId, String text) {
        entries.put(userId, new Entry(userId, documentId, text));
        apply();
    }

    /** @return false, если у пользователя уже {@link #MAX_BADGES} бейджа. */
    public synchronized boolean addBadge(long userId, long documentId, String text) {
        Entry old = entries.get(userId);
        ArrayList<Badge> list = old == null ? new ArrayList<>() : new ArrayList<>(old.badges);
        if (list.size() >= MAX_BADGES) {
            return false;
        }
        list.add(new Badge(documentId, text));
        entries.put(userId, new Entry(userId, list));
        apply();
        return true;
    }

    public synchronized void setBadge(long userId, int index, long documentId, String text) {
        Entry old = entries.get(userId);
        if (old == null || index < 0 || index >= old.badges.size()) {
            return;
        }
        ArrayList<Badge> list = new ArrayList<>(old.badges);
        list.set(index, new Badge(documentId, text));
        entries.put(userId, new Entry(userId, list));
        apply();
    }

    public synchronized void removeBadge(long userId, int index) {
        Entry old = entries.get(userId);
        if (old == null || index < 0 || index >= old.badges.size()) {
            return;
        }
        ArrayList<Badge> list = new ArrayList<>(old.badges);
        list.remove(index);
        if (list.isEmpty()) {
            entries.remove(userId);
        } else {
            entries.put(userId, new Entry(userId, list));
        }
        apply();
    }

    public synchronized void remove(long userId) {
        entries.remove(userId);
        apply();
    }

    private void apply() {
        com.exteragram.messenger.badges.source.ApiBadgeSource source = BadgesController.INSTANCE.getApiBadgeSource();
        source.clear();
        allBadges.clear();
        for (Entry e : entries.values()) {
            if (e.badges.isEmpty()) {
                continue;
            }
            source.put(e.id, new BadgeInfo(new BadgeDTO(e.documentId, e.text), ProfileStatus.DEFAULT, false));
            ArrayList<BadgeDTO> all = new ArrayList<>();
            for (Badge b : e.badges) {
                all.add(new BadgeDTO(b.documentId, b.text));
            }
            allBadges.put(e.id, java.util.Collections.unmodifiableList(all));
        }
    }

    // ------------------------------------------------------------------ подпись

    private static String canonical(long updated, Iterable<Entry> list) {
        StringBuilder sb = new StringBuilder(SIGN_PREFIX).append('\n').append(updated).append('\n');
        for (Entry e : list) {
            sb.append(e.id);
            for (Badge b : e.badges) {
                sb.append('|').append(b.documentId).append('|').append(b.text);
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static boolean verifyAny(String message, String sig) {
        return BadgesCrypto.verify(BadgesConfig.OWNER_PUBLIC_KEY, message, sig)
                || BadgesCrypto.verify(BadgesConfig.localPublicKey(), message, sig);
    }

    /** @return true, если JSON корректный и подпись верна; тогда список заменён. */
    private synchronized boolean load(String json) throws Exception {
        if (json == null || json.isEmpty()) {
            return false;
        }
        JSONObject root = new JSONObject(json);
        long updated = root.optLong("updated", 0);
        JSONArray users = root.optJSONArray("users");
        TreeMap<Long, Entry> parsed = new TreeMap<>();
        if (users != null) {
            for (int i = 0; i < users.length(); i++) {
                JSONObject u = users.getJSONObject(i);
                Entry e;
                JSONArray arr = u.optJSONArray("badges");
                if (arr != null && arr.length() > 0) {
                    ArrayList<Badge> list = new ArrayList<>();
                    for (int j = 0; j < arr.length() && j < MAX_BADGES; j++) {
                        JSONObject b = arr.getJSONObject(j);
                        list.add(new Badge(b.getLong("doc"), b.optString("text", "")));
                    }
                    e = new Entry(u.getLong("id"), list);
                } else {
                    e = new Entry(u.getLong("id"), u.getLong("doc"), u.optString("text", ""));
                }
                parsed.put(e.id, e);
            }
        }
        if (!verifyAny(canonical(updated, parsed.values()), root.optString("sig", null))) {
            return false;
        }
        entries.clear();
        entries.putAll(parsed);
        apply();
        return true;
    }

    private synchronized String buildSigned() throws Exception {
        if (!BadgesConfig.isOwner()) {
            throw new IllegalStateException("no key");
        }
        long updated = System.currentTimeMillis();
        JSONObject root = new JSONObject();
        root.put("v", 1);
        root.put("updated", updated);
        JSONArray users = new JSONArray();
        for (Map.Entry<Long, Entry> me : entries.entrySet()) {
            Entry e = me.getValue();
            JSONObject u = new JSONObject();
            u.put("id", e.id);
            // doc/text — первый бейдж, их читают прежние версии; badges — все (до трёх)
            u.put("doc", e.documentId);
            u.put("text", e.text);
            JSONArray arr = new JSONArray();
            for (Badge b : e.badges) {
                JSONObject bo = new JSONObject();
                bo.put("doc", b.documentId);
                bo.put("text", b.text);
                arr.put(bo);
            }
            u.put("badges", arr);
            users.put(u);
        }
        root.put("users", users);
        root.put("sig", BadgesCrypto.sign(BadgesConfig.privateKey(), canonical(updated, entries.values())));
        return root.toString(2);
    }

    // ------------------------------------------------------------------ сеть

    private static void post(Result cb, boolean ok, String message) {
        if (cb != null) {
            AndroidUtilities.runOnUIThread(() -> cb.done(ok, message));
        }
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        return out.toString("UTF-8");
    }

    /** Скачать список (для обычных клиентов — по DATA_URL). */
    public void refresh(Result cb) {
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(BadgesConfig.DATA_URL).openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(15000);
                c.setRequestProperty("Cache-Control", "no-cache");
                if (c.getResponseCode() != 200) {
                    post(cb, false, "HTTP " + c.getResponseCode());
                    return;
                }
                String json = readAll(c.getInputStream());
                if (load(json)) {
                    BadgesConfig.setCachedJson(json);
                    BadgesConfig.setFetchedAt(System.currentTimeMillis());
                    post(cb, true, null);
                } else {
                    post(cb, false, "bad signature");
                }
            } catch (Throwable t) {
                post(cb, false, String.valueOf(t.getMessage()));
            }
        }, "badges-refresh").start();
    }

    private static HttpURLConnection github(String url, String method) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setRequestProperty("Authorization", "Bearer " + BadgesConfig.token());
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        return c;
    }

    /** Подписать текущий список и закоммитить его в репозиторий через GitHub Contents API. */
    public void publish(Result cb) {
        new Thread(() -> {
            try {
                if (!BadgesConfig.isOwner()) {
                    post(cb, false, "no key");
                    return;
                }
                final String repo = BadgesConfig.repo();
                if (repo.isEmpty() || BadgesConfig.token().isEmpty()) {
                    post(cb, false, "no repo/token");
                    return;
                }
                final String api = "https://api.github.com/repos/" + repo + "/contents/" + BadgesConfig.path();
                String sha = null;
                HttpURLConnection get = github(api + "?ref=" + BadgesConfig.branch(), "GET");
                int code = get.getResponseCode();
                if (code == 200) {
                    sha = new JSONObject(readAll(get.getInputStream())).optString("sha", null);
                } else if (code != 404) {
                    post(cb, false, "GitHub " + code);
                    return;
                }
                String json = buildSigned();
                JSONObject body = new JSONObject();
                body.put("message", "badges update");
                body.put("content", Base64.encodeToString(json.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
                body.put("branch", BadgesConfig.branch());
                if (sha != null) {
                    body.put("sha", sha);
                }
                HttpURLConnection put = github(api, "PUT");
                put.setDoOutput(true);
                put.setRequestProperty("Content-Type", "application/json");
                try (OutputStream os = put.getOutputStream()) {
                    os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
                code = put.getResponseCode();
                if (code == 200 || code == 201) {
                    BadgesConfig.setCachedJson(json);
                    BadgesConfig.setFetchedAt(System.currentTimeMillis());
                    post(cb, true, null);
                } else {
                    post(cb, false, "GitHub " + code);
                }
            } catch (Throwable t) {
                post(cb, false, String.valueOf(t.getMessage()));
            }
        }, "badges-publish").start();
    }
}
