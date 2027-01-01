package app.exteraless.stats;

import android.content.Context;
import android.os.SystemClock;
import android.util.AtomicFile;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildConfig;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import okhttp3.Call;
import okhttp3.CookieJar;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/** Optional installation analytics; never uses Telegram accounts or backed-up preferences. */
public final class ActiveInstallStats {
    private static final Object LOCK = new Object();
    private static final String ORIGIN = safeOrigin(BuildConfig.ACTIVE_INSTALLS_URL);
    private static final Pattern ID = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern VERSION = Pattern.compile("[0-9]{1,6}\\.[0-9]{1,6}\\.[0-9]{1,6}(?:[-+][A-Za-z0-9.-]+)*");
    private static final int MAX_RESPONSE = 4096;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final MediaType JSON = MediaType.get("application/json");
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build();

    private static AtomicFile file;
    private static File revocation, promptMarker;
    private static InstallStatsState state;
    private static boolean dirty, foreground, queued, countsQueued;
    private static final long COUNTS_TTL_MS = TimeUnit.MINUTES.toMillis(5);
    private static final ArrayList<Consumer<Counts>> countsCallbacks = new ArrayList<>();
    private static Counts cachedCounts;
    private static long countsFetchedAt;
    private static Call heartbeatCall;
    private static final Runnable UPDATE_TICK = () -> {
        synchronized (LOCK) {
            schedule();
        }
    };

    private ActiveInstallStats() {}

    static String safeOrigin(String value) {
        if (value == null || value.isEmpty() || value.length() > 253) return null;
        try {
            URI uri = new URI(value);
            String host = uri.getHost(), path = uri.getRawPath();
            int port = uri.getPort();
            if (!"https".equals(uri.getScheme()) || host == null
                    || !host.matches("[A-Za-z0-9.-]+") || host.endsWith(".")
                    || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                    || uri.getRawFragment() != null || (!path.isEmpty() && !"/".equals(path))
                    || (port != -1 && (port < 1 || port > 65535))
                    || !uri.getRawAuthority().equals(host + (port == -1 ? "" : ":" + port))) return null;
            return "https://" + host + (port == -1 ? "" : ":" + port);
        } catch (Exception ignored) {
            return null;
        }
    }

    public static boolean isAvailable() { return ORIGIN != null; }

    public static int consentState() {
        synchronized (LOCK) {
            return isAvailable() && load() ? state.consent : -1;
        }
    }

    public static boolean needsConsentPrompt() {
        synchronized (LOCK) {
            return isAvailable() && load() && state.needsConsentPrompt(promptMarker);
        }
    }

    public static boolean isDeletionPending() {
        synchronized (LOCK) {
            return isAvailable() && load() && state.pending();
        }
    }

    /** Returns false if consent could not be committed, or a previous deletion is pending. */
    public static boolean setConsent(boolean granted) {
        synchronized (LOCK) {
            if (!isAvailable() || !load()) return false;
            if (granted) {
                if (state.pending()) return false;
                if (state.consent != 1) {
                    // The old consent is already declined before the barrier can be removed.
                    if (revocation.exists() && !revocation.delete()) return false;
                    if (!save(state.grant(newId()))) return false;
                } else if (state.needsConsentPrompt() && !save(state.grant(state.id))) {
                    return false;
                }
            } else {
                // In-memory revocation is immediate, including if disk is temporarily unavailable.
                state = state.decline();
                if (heartbeatCall != null) heartbeatCall.cancel();
                dirty = true;
                try {
                    revocation.createNewFile();
                    // A durable refusal can be remembered even if the state write fails.
                    if (revocation.isFile()) InstallStatsState.rememberPromptChoice(promptMarker);
                } catch (Exception ignored) {
                    // A successful atomic state write also durably revokes consent.
                }
                if (!save(state)) {
                    schedule(); // retry the durable refusal, never another heartbeat
                    return false;
                }
            }
            schedule();
            return true;
        }
    }

    /** Explicit retry, never starts a heartbeat or an operation in the background. */
    public static boolean retryDeletion() {
        synchronized (LOCK) {
            if (!isAvailable() || !load() || !foreground || !state.pending() || queued) return false;
            if (!save(state.attempted(0))) return false;
            schedule();
            return queued;
        }
    }

    public static void onForeground() {
        synchronized (LOCK) {
            foreground = true;
            if (isAvailable() && load()) {
                schedule();
            }
        }
    }

    public static void onBackground() {
        synchronized (LOCK) {
            foreground = false;
            AndroidUtilities.cancelRunOnUIThread(UPDATE_TICK);
        }
    }

    private static String newId() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        char[] result = new char[64];
        String hex = "0123456789abcdef";
        for (int i = 0; i < bytes.length; i++) {
            result[i * 2] = hex.charAt((bytes[i] & 255) >>> 4);
            result[i * 2 + 1] = hex.charAt(bytes[i] & 15);
        }
        return new String(result);
    }

    private static boolean load() {
        if (state != null) return true;
        Context context = ApplicationLoader.applicationContext;
        if (context == null) return false;
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), "active_installs.json"));
        revocation = new File(context.getNoBackupFilesDir(), "active_installs.revoked");
        promptMarker = InstallStatsState.promptMarker(context.getNoBackupFilesDir());
        try {
            JSONObject json = new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
            // Preserve a previously recorded choice even if the analytics origin changes.
            // The marker suppresses the migration prompt only; it is NEVER authorization.
            int promptVersion = json.optInt("promptVersion", 0);
            if (promptVersion >= InstallStatsState.PROMPT_VERSION) {
                InstallStatsState.rememberPromptChoice(promptMarker);
            }
            // An ID and consent must not migrate to a different analytics operator.
            if (!ORIGIN.equals(json.getString("origin"))) {
                state = InstallStatsState.fresh();
                return true;
            }
            int consent = json.getInt("consent");
            String id = json.isNull("id") ? null : json.getString("id");
            long success = json.getLong("success"), attempt = json.getLong("attempt");
            if (consent < -1 || consent > 1 || (id != null && !ID.matcher(id).matches())
                    || (consent == 1 && id == null) || (consent == -1 && id != null)
                    || success < 0 || attempt < 0) return false;
            // The old prompted flag was set before the sheet actually appeared.
            // Every legacy installation is offered the current consent text once.
            state = new InstallStatsState(consent, Math.max(0, promptVersion), id, success, attempt);
            if (revocation.exists() && state.consent != 0) {
                state = state.revoked();
                dirty = true;
                save(state);
            }
            return true;
        } catch (FileNotFoundException ignored) {
            if (file.getBaseFile().exists()) return false;
            state = revocation.exists() ? InstallStatsState.fresh().revoked() : InstallStatsState.fresh();
            return true;
        } catch (Exception ignored) {
            // Invalid or inaccessible state cannot authorize transmission.
            return false;
        }
    }

    private static boolean save(InstallStatsState next) {
        FileOutputStream out = null;
        try {
            JSONObject json = new JSONObject()
                    .put("origin", ORIGIN).put("consent", next.consent)
                    .put("prompted", next.promptVersion > 0).put("promptVersion", next.promptVersion)
                    .put("id", next.id == null ? JSONObject.NULL : next.id)
                    .put("success", next.success).put("attempt", next.attempt);
            byte[] data = json.toString().getBytes(StandardCharsets.UTF_8);
            out = file.startWrite();
            out.write(data);
            file.finishWrite(out);
            out = null;
            if (!java.util.Arrays.equals(data, file.readFully())) return false;
            state = next;
            dirty = false;
            // Synchronously persist the UI decision after the durable state write,
            // before scheduling any heartbeat or deletion request.
            if (next.promptVersion >= InstallStatsState.PROMPT_VERSION) {
                InstallStatsState.rememberPromptChoice(promptMarker);
            }
            return true;
        } catch (Exception ignored) {
            if (out != null) file.failWrite(out);
            return false;
        }
    }

    /** Call under LOCK. Exactly one foreground-only timer; no periodic
     * background work and no polling when neither reporting nor deletion is authorized. */
    private static void schedule() {
        AndroidUtilities.cancelRunOnUIThread(UPDATE_TICK);
        if (!foreground || queued || state == null) return;
        if (dirty && !save(state)) {
            AndroidUtilities.runOnUIThread(UPDATE_TICK, InstallStatsState.RETRY);
            return;
        }
        long now = System.currentTimeMillis();
        InstallStatsState normalized = state.normalizeClock(now);
        if (normalized != state && !save(normalized)) {
            AndroidUtilities.runOnUIThread(UPDATE_TICK, InstallStatsState.RETRY);
            return;
        }
        long delay = state.nextDelay(now, foreground);
        if (delay < 0) return;
        if (delay > 0) {
            // Re-evaluate wall-clock changes, including while continuously in
            // the foreground, without starting an early heartbeat request.
            AndroidUtilities.runOnUIThread(UPDATE_TICK, Math.min(delay, InstallStatsState.RETRY));
            return;
        }
        queued = true;
        WORKER.execute(ActiveInstallStats::runUpdate);
    }

    private static void runUpdate() {
        String id;
        boolean deletion;
        synchronized (LOCK) {
            long now = System.currentTimeMillis();
            if (dirty || !state.eligible(now, foreground)) {
                queued = false;
                schedule();
                return;
            }
            id = state.id;
            deletion = state.pending();
            if (!deletion && (BuildConfig.BUILD_VERSION_STRING.length() > 64
                    || !VERSION.matcher(BuildConfig.BUILD_VERSION_STRING).matches())) {
                queued = false;
                return;
            }
            if (!save(state.attempted(now))) {
                queued = false;
                if (foreground) AndroidUtilities.runOnUIThread(UPDATE_TICK, InstallStatsState.RETRY);
                return;
            }
        }
        boolean ok = false;
        try {
            JSONObject body = new JSONObject().put("id", id);
            if (!deletion) body.put("version", BuildConfig.BUILD_VERSION_STRING);
            // Once authorized here, the in-flight call precedes any deletion on this executor.
            Call call;
            synchronized (LOCK) {
                if (dirty || !foreground || !id.equals(state.id) || deletion != state.pending()) return;
                call = createRequest(deletion ? "/v1/forget" : "/v1/heartbeat", body);
                if (!deletion) heartbeatCall = call;
            }
            JSONObject response = request(call);
            ok = response != null && Boolean.TRUE.equals(response.opt("ok"));
        } catch (Exception ignored) {
        } finally {
            synchronized (LOCK) {
                heartbeatCall = null;
                if (ok) {
                    InstallStatsState next = state.complete(deletion, id, System.currentTimeMillis());
                    if (next != state) save(next);
                }
                queued = false;
                schedule();
            }
        }
    }

    private static Call createRequest(String path, JSONObject body) {
        Request.Builder builder = new Request.Builder()
                .url(ORIGIN + path)
                .header("Accept", "application/json")
                .header("User-Agent", "materialless-statistics/1");
        if (body != null) builder.post(RequestBody.create(body.toString(), JSON));
        return HTTP.newCall(builder.build());
    }

    private static JSONObject request(Call call) {
        try {
            try (Response response = call.execute()) {
                if (response.code() != 200 || response.body() == null
                        || response.body().contentLength() > MAX_RESPONSE) return null;
                try (InputStream input = response.body().byteStream()) {
                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    byte[] buffer = new byte[1024];
                    int read;
                    while ((read = input.read(buffer)) != -1) {
                        if (output.size() + read > MAX_RESPONSE) return null;
                        output.write(buffer, 0, read);
                    }
                    return new JSONObject(new String(output.toByteArray(), StandardCharsets.UTF_8));
                }
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    public static final class Counts {
        public final long active24h, active7d, active30d, asOf;
        private Counts(long day, long week, long month, long time) {
            active24h = day; active7d = week; active30d = month; asOf = time;
        }
    }

    /** Public aggregate only, never persisted or associated with an installation/account. */
    public static Counts cachedCounts() {
        synchronized (LOCK) { return cachedCounts; }
    }

    public static void fetchCounts(Consumer<Counts> callback) {
        fetchCounts(false, callback);
    }

    public static void fetchCounts(boolean force, Consumer<Counts> callback) {
        synchronized (LOCK) {
            if (!isAvailable()) {
                AndroidUtilities.runOnUIThread(() -> callback.accept(null));
                return;
            }
            if (!countsQueued && !force && cachedCounts != null
                    && SystemClock.elapsedRealtime() - countsFetchedAt < COUNTS_TTL_MS) {
                Counts result = cachedCounts;
                AndroidUtilities.runOnUIThread(() -> callback.accept(result));
                return;
            }
            countsCallbacks.add(callback);
            if (countsQueued) return;
            countsQueued = true;
        }
        WORKER.execute(() -> {
            Counts counts = null;
            try {
                JSONObject json = request(createRequest("/v1/counts", null));
                if (json != null) {
                    long day = integer(json, "active24h"), week = integer(json, "active7d");
                    long month = integer(json, "active30d"), time = integer(json, "asOf");
                    if (day >= 0 && day <= week && week <= month && time > 0) {
                        counts = new Counts(day, week, month, time);
                    }
                }
            } catch (Exception ignored) {
            } finally {
                ArrayList<Consumer<Counts>> callbacks;
                synchronized (LOCK) {
                    if (counts != null) {
                        cachedCounts = counts;
                        countsFetchedAt = SystemClock.elapsedRealtime();
                    }
                    countsQueued = false;
                    callbacks = new ArrayList<>(countsCallbacks);
                    countsCallbacks.clear();
                }
                Counts result = counts;
                AndroidUtilities.runOnUIThread(() -> {
                    for (Consumer<Counts> listener : callbacks) listener.accept(result);
                });
            }
        });
    }

    private static long integer(JSONObject json, String key) throws Exception {
        Object value = json.get(key);
        if (value instanceof Integer || value instanceof Long) return ((Number) value).longValue();
        throw new IllegalArgumentException();
    }
}
