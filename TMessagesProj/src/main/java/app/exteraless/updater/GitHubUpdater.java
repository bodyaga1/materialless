package app.exteraless.updater;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;

import androidx.core.content.FileProvider;
import androidx.core.content.pm.PackageInfoCompat;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.Arrays;
import java.util.HashSet;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import tw.nekomimi.nekogram.helpers.remote.UpdateHelper;
import tw.nekomimi.nekogram.utils.HttpClient;
import xyz.nextalone.nagram.NaConfig;

public final class GitHubUpdater {

    private static final String REPO = "bodyaga1/materialless";
    public static final String RELEASES_URL = "https://github.com/" + REPO + "/releases";
    private static final String API = "https://api.github.com/repos/" + REPO;
    /** Варианты автопроверки, часов: 0 — только вручную. */
    public static final int[] AUTO_HOURS = {0, 1, 6, 12, 24};
    private static final int DEFAULT_AUTO_HOURS = 6;
    private static final String PREFS = "exteraless_updater";
    private static final String KEY_LAST_CHECK = "last_check";
    private static final String KEY_AUTO_HOURS = "auto_hours";
    private static final String KEY_BETA_UPDATES = "beta_updates";
    private static final String KEY_SKIPPED = "skipped_tag";
    private static final Pattern VERSION = Pattern.compile("(?<![\\d.])(\\d+)\\.(\\d+)\\.(\\d+)(?!\\d|\\.\\d)");
    private static final Pattern APK_BUILD_CODE = Pattern.compile("^materialless-v\\d+\\.\\d+\\.\\d+(?:-beta\\.\\d+)?(?:-[0-9a-f]{7})?-(\\d+)(?:-universal|-arm64-v8a|-x86_64)?\\.apk$", Pattern.CASE_INSENSITIVE);
    private static final Pattern APK_ABI = Pattern.compile("(?:^|[^a-z0-9])(arm64-v8a|armeabi-v7a|armeabi|x86_64|x86)(?=$|[^a-z0-9])");

    private static volatile OkHttpClient client;
    private static volatile boolean checking;
    private static volatile Call download;
    /** Почему проверка не нашла релиз: показывается при ручной проверке вместо «версия последняя». */
    private static volatile String problem;
    /** Найденный более новый релиз: по нему настройки показывают баннер «Доступна версия». */
    private static volatile Release available;
    private static volatile boolean availableChecked;
    private static volatile long availableAt;
    /** Последняя проверка закончилась ошибкой сети/GitHub (для экрана обновления). */
    private static volatile boolean lastFailed;
    private static volatile long downloadDone;
    private static volatile long downloadTotal;
    private static final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();

    /** Screens subscribe only while visible, so returning during a download keeps the real progress. */
    public static void addListener(Runnable listener) {
        listeners.addIfAbsent(listener);
    }

    public static void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    private static void notifyChanged() {
        for (Runnable listener : listeners) {
            try {
                listener.run();
            } catch (Exception e) {
                FileLog.e("GitHubUpdater: state listener failed", e);
            }
        }
    }

    public static int downloadPercent() {
        return downloadTotal > 0 ? (int) Math.min(100, downloadDone * 100 / downloadTotal) : 0;
    }

    public static boolean hasChecked() {
        return availableChecked;
    }

    private GitHubUpdater() {
    }

    /** Как часто проверять обновления само, в часах; 0 — только вручную. */
    public static int autoHours() {
        return NaConfig.INSTANCE.getAutoUpdateChannel().Int() == UpdateHelper.UPDATE_OFF
                ? 0 : prefs().getInt(KEY_AUTO_HOURS, DEFAULT_AUTO_HOURS);
    }

    public static synchronized void setAutoHours(int hours) {
        if (autoHours() == hours) return;
        prefs().edit().putInt(KEY_AUTO_HOURS, hours).apply();
        if (hours > 0 && NaConfig.INSTANCE.getAutoUpdateChannel().Int() == UpdateHelper.UPDATE_OFF) {
            // An explicit interval selection re-enables polling without changing Beta opt-in.
            setUpdateChannel(UpdateHelper.UPDATE_CHANNEL_RELEASE, betaUpdates());
            return;
        }
        invalidateAutomaticCheck();
        notifyChanged();
    }

    /** Получать ли beta/pre-release сборки; по умолчанию только стабильные релизы. */
    public static boolean betaUpdates() {
        return prefs().getBoolean(KEY_BETA_UPDATES, false);
    }

    private static long channelGeneration;

    private record ChannelSelection(boolean beta, long generation) {}

    private static synchronized ChannelSelection channelSelection() {
        return new ChannelSelection(betaUpdates(), channelGeneration);
    }

    public static synchronized void setBetaUpdates(boolean enabled) {
        setUpdateChannel(NaConfig.INSTANCE.getAutoUpdateChannel().Int(), enabled);
    }

    /** Change both legacy channel and beta policy at the same invalidation boundary.
     * Off→Stable→Off and Stable→Off→Stable must retire old automatic work too. */
    public static synchronized long setUpdateChannel(int channel, boolean beta) {
        if (NaConfig.INSTANCE.getAutoUpdateChannel().Int() == channel && betaUpdates() == beta) {
            return channelGeneration;
        }
        if (NaConfig.INSTANCE.getAutoUpdateChannel().Int() != channel) {
            NaConfig.INSTANCE.getAutoUpdateChannel().setConfigInt(channel);
        }
        if (betaUpdates() != beta) {
            prefs().edit().putBoolean(KEY_BETA_UPDATES, beta).apply();
        }
        long generation = ++channelGeneration;
        invalidateAutomaticCheck();
        available = null;
        availableChecked = false;
        availableAt = 0;
        lastFailed = false;
        problem = null;
        notifyChanged();
        return generation;
    }

    /** A delayed radio-selection action must not run for a channel already left. */
    public static synchronized boolean isEnabledChannelSelection(long generation) {
        return generation == channelGeneration && NaConfig.INSTANCE.getAutoUpdateChannel().Int() != UpdateHelper.UPDATE_OFF;
    }

    private record AutomaticCheck(ChannelSelection selection, long policyGeneration, boolean selectionInitiated) {}
    private static long automaticPolicyGeneration;
    private static AutomaticCheck automaticCheck;

    private static boolean automaticEnabled(boolean selectionInitiated) {
        // Explicit radio selection requests a check irrespective of the
        // periodic background interval, while still requiring an enabled channel.
        return NaConfig.INSTANCE.getAutoUpdateChannel().Int() != UpdateHelper.UPDATE_OFF
                && (selectionInitiated || autoHours() > 0);
    }

    private static synchronized void invalidateAutomaticCheck() {
        automaticPolicyGeneration++;
        if (automaticCheck != null) {
            automaticCheck = null;
            checking = false;
        }
    }

    private static synchronized AutomaticCheck beginAutomaticCheck(boolean selectionInitiated) {
        if (!automaticEnabled(selectionInitiated) || checking || isDownloading()) return null;
        checking = true;
        automaticCheck = new AutomaticCheck(channelSelection(), automaticPolicyGeneration, selectionInitiated);
        return automaticCheck;
    }

    private static synchronized boolean automaticPolicyCurrent(AutomaticCheck scope) {
        return automaticEnabled(scope.selectionInitiated()) && scope.policyGeneration() == automaticPolicyGeneration
                && scope.selection().equals(channelSelection());
    }

    private static synchronized boolean automaticCheckCurrent(AutomaticCheck scope) {
        return automaticCheck == scope && automaticPolicyCurrent(scope);
    }

    private static synchronized boolean finishAutomaticCheck(AutomaticCheck scope, Release found,
            Boolean newer, boolean failed, String reason, boolean stale) {
        // A retired automatic job never resets a newer manual/automatic job.
        if (automaticCheck != scope) return false;
        boolean accepted = !stale && automaticPolicyCurrent(scope);
        automaticCheck = null;
        checking = false;
        if (accepted) {
            problem = reason;
            lastFailed = failed;
            rememberAvailable(found, newer, failed);
            if (!failed) prefs().edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply();
        }
        notifyChanged();
        // State listeners can change the selection synchronously.
        return accepted && automaticPolicyCurrent(scope);
    }

    private static long autoInterval() {
        return TimeUnit.HOURS.toMillis(autoHours());
    }

    public static boolean isChecking() {
        return checking;
    }

    public static boolean lastCheckFailed() {
        return lastFailed;
    }

    /** Почему проверка не нашла релиз (или null). */
    public static String problem() {
        return problem;
    }

    /**
     * Ручная проверка с экрана обновления: сразу, без интервала, без листа обновления.
     * После ответа вызывает done на UI-потоке; состояние читается через available(), lastCheckFailed(), problem().
     */
    public static void checkNow(Runnable done) {
        if (checking || isDownloading()) {
            return;
        }
        checking = true;
        notifyChanged();
        fetchCurrentChannel((found, isNewer, failed, reason, stale) -> {
            problem = reason;
            checking = false;
            lastFailed = failed;
            rememberAvailable(found, isNewer, failed);
            notifyChanged();
            if (done != null) {
                done.run();
            }
        });
    }

    /** Более новый релиз, найденный последней проверкой (или null). */
    public static Release available() {
        return available;
    }

    /** Открывает лист обновления для найденного релиза (по нажатию на баннер в настройках). */
    public static void showAvailable() {
        final Release release = available;
        if (release != null) {
            show(release);
        }
    }

    private static void rememberAvailable(Release found, Boolean isNewer, boolean failed) {
        if (failed) {
            return;
        }
        available = found != null && Boolean.TRUE.equals(isNewer) ? found : null;
        availableChecked = true;
        availableAt = System.currentTimeMillis();
    }

    /**
     * Для баннера в настройках: узнаёт, есть ли более новый релиз, но лист обновления не показывает.
     * Раз в выбранный интервал, при выключенных обновлениях или режиме «вручную» не делает ничего.
     */
    public static void refreshAvailable(Runnable changed) {
        if (availableChecked && Math.abs(System.currentTimeMillis() - availableAt) < autoInterval()) {
            return;
        }
        AutomaticCheck scope = beginAutomaticCheck(false);
        if (scope == null) return;
        notifyChanged();
        fetch(false, scope, (found, isNewer, failed, reason, stale) -> {
            finishAutomaticCheck(scope, found, isNewer, failed, reason, stale);
            if (changed != null) {
                changed.run(); // refresh current UI state, even after cancellation
            }
        });
    }

    public static final class Release {
        public String tag;
        public String name;
        public String body;
        public String apkUrl;
        public String apkName;
        public long apkSize;
        public long published;
        public boolean prerelease;
        public boolean beta;
        private long channelGeneration;
        public String changelog;
        public String revisionNotes;
        private String revisionNotesEn, revisionNotesRu;
        private String changelogLanguage, revisionNotesLanguage;

        public String notes() {
            String lang = notesLanguage();
            String asset = ReleaseChangelog.matchingLocale(changelog, changelogLanguage, lang);
            if (!TextUtils.isEmpty(asset)) return asset;
            String localized = ReleaseChangelog.localizedReleaseBody(body, "ru".equals(lang));
            return TextUtils.isEmpty(localized)
                    ? ("ru".equals(lang) ? "Описание обновления пока недоступно на русском."
                    : "Release notes are not available in English yet.")
                    : localized;
        }

        public String localizedRevisionNotes() {
            return ReleaseChangelog.matchingLocale(revisionNotes, revisionNotesLanguage, notesLanguage());
        }

        public String displayVersion() {
            if (name != null) {
                Matcher revision = Pattern.compile("\\b(\\d+\\.\\d+\\.\\d+) v(\\d+)\\b").matcher(name);
                if (revision.find()) return revision.group();
            }
            if (tag != null && tag.startsWith("ci-")) {
                // тег ci-<коммит>: версию берём из имени файла или названия релиза
                int[] v = version(apkName, name);
                if (v != null) {
                    return v[0] + "." + v[1] + "." + v[2] + " (" + tag.substring(3) + ")";
                }
            }
            String value = TextUtils.isEmpty(tag) ? name : tag;
            return value != null && value.startsWith("v") ? value.substring(1) : value;
        }
    }

    public interface CheckCallback {
        void onChecked(Release release, Boolean newer, boolean failed);
    }

    public interface DetailedCheckCallback {
        void onChecked(Release release, Boolean newer, boolean failed, String problem, boolean stale);
    }

    private record Lookup(Release release, String problem) {}

    public interface DownloadListener {
        void onProgress(long done, long total);

        void onFinished(boolean success, boolean canceled);
    }

    private static OkHttpClient client() {
        if (client == null) {
            synchronized (GitHubUpdater.class) {
                if (client == null) {
                    client = HttpClient.INSTANCE.getInstance().newBuilder()
                            .callTimeout(0, TimeUnit.SECONDS)
                            .connectTimeout(20, TimeUnit.SECONDS)
                            .readTimeout(60, TimeUnit.SECONDS)
                            .build();
                }
            }
        }
        return client;
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Radio selection requests an immediate check even with periodic checks disabled,
     * but is still tied to that enabled channel. It is not a forced manual update link. */
    public static synchronized void checkSelectedChannel(long generation) {
        if (!isEnabledChannelSelection(generation)) return;
        AutomaticCheck scope = beginAutomaticCheck(true);
        if (scope != null) startAutomaticOfferCheck(scope);
    }

    private static void startAutomaticOfferCheck(AutomaticCheck scope) {
        final boolean selectionInitiated = scope.selectionInitiated();
        notifyChanged();
        fetch(false, scope, (found, isNewer, failed, reason, stale) -> {
            if (!finishAutomaticCheck(scope, found, isNewer, failed, reason, stale)
                    || !automaticPolicyCurrent(scope)) return;
            boolean offer = found != null && (Boolean.TRUE.equals(isNewer) || selectionInitiated && isNewer == null);
            if (offer && (selectionInitiated || !TextUtils.equals(found.tag, prefs().getString(KEY_SKIPPED, null)))) {
                if (automaticPolicyCurrent(scope)) show(found);
            } else if (selectionInitiated && automaticPolicyCurrent(scope)) {
                if (found == null && !failed && reason != null) {
                    bulletin(reason, true);
                } else {
                    bulletin(failed ? LocaleController.getString(R.string.OEUpdateCheckFailed)
                            : LocaleController.getString(R.string.YourVersionIsLatestNax), failed);
                }
            }
        });
    }

    public static void check(boolean force) {
        if (!force) {
            if (Math.abs(System.currentTimeMillis() - lastCheck()) < autoInterval()) return;
            AutomaticCheck scope = beginAutomaticCheck(false);
            if (scope != null) startAutomaticOfferCheck(scope);
            return;
        }
        if (checking || isDownloading()) {
            return;
        }
        checking = true;
        notifyChanged();
        fetchCurrentChannel((found, isNewer, failed, reason, stale) -> {
            problem = reason;
            checking = false;
            lastFailed = failed;
            rememberAvailable(found, isNewer, failed);
            notifyChanged();
            boolean offer = found != null && (Boolean.TRUE.equals(isNewer) || force && isNewer == null);
            if (offer && (force || !TextUtils.equals(found.tag, prefs().getString(KEY_SKIPPED, null)))) {
                show(found);
            } else if (force) {
                if (found == null && !failed && problem != null) {
                    // релиз не найден: говорим почему, а не «у вас последняя версия»
                    bulletin(problem, true);
                } else {
                    bulletin(failed
                            ? LocaleController.getString(R.string.OEUpdateCheckFailed)
                            : LocaleController.getString(R.string.YourVersionIsLatestNax), failed);
                }
            }
        });
    }

    /** Raw checks belong to UpdaterSheet, which already ignores superseded requests. */
    public static void fetch(CheckCallback callback) {
        fetchDetailed((found, newer, failed, reason, stale) -> callback.onChecked(found, newer, failed || stale));
    }

    public static void fetchDetailed(DetailedCheckCallback callback) {
        fetch(false, null, callback);
    }

    private static void fetchCurrentChannel(DetailedCheckCallback callback) {
        fetch(true, null, callback);
    }

    private static void fetch(boolean followChannelChanges, AutomaticCheck automatic, DetailedCheckCallback callback) {
        final ChannelSelection selection = automatic == null ? channelSelection() : automatic.selection();
        new Thread(() -> {
            Release release = null;
            Boolean newer = null;
            boolean failed = false;
            String requestProblem = null;
            try {
                if (automatic == null || automaticCheckCurrent(automatic)) {
                    Lookup lookup = latest(selection.beta(), automatic);
                    release = lookup.release();
                    requestProblem = lookup.problem();
                    if (release != null && (automatic == null || automaticCheckCurrent(automatic))) {
                        release.channelGeneration = selection.generation();
                        newer = isNewer(release, selection.beta(), automatic);
                        if (Boolean.TRUE.equals(newer) && (automatic == null || automaticCheckCurrent(automatic))) {
                            loadChangelog(release, automatic);
                        }
                    }
                }
            } catch (Exception e) {
                failed = true;
                FileLog.e("GitHubUpdater: check failed", e);
            }
            final Release found = release;
            final Boolean isNewer = newer;
            final boolean error = failed;
            final String reason = requestProblem;
            AndroidUtilities.runOnUIThread(() -> {
                final boolean currentChannel = selection.equals(channelSelection());
                if (automatic != null && (!currentChannel || !automaticCheckCurrent(automatic))) {
                    callback.onChecked(null, null, false, null, true);
                    return;
                }
                if (followChannelChanges && !currentChannel) {
                    // The settings screen does not start a parallel check while this one is running.
                    // Retry without offering an update from the channel the user just left.
                    fetchCurrentChannel(callback);
                    return;
                }
                if (automatic == null && currentChannel && !error) {
                    prefs().edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply();
                }
                callback.onChecked(currentChannel ? found : null, currentChannel ? isNewer : null,
                        error, currentChannel ? reason : null, !currentChannel);
            });
        }, "gh-updater").start();
    }

    public static long lastCheck() {
        return prefs().getLong(KEY_LAST_CHECK, 0);
    }

    public static boolean isDownloading() {
        return download != null;
    }

    private static String notesLanguage() {
        return "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage()) ? "ru" : "en";
    }

    /** Read the notes at the release tag, so a newer main branch cannot describe the wrong APK. */
    private static void loadRevisionNotes(Release release, String lang) {
        String url = "ru".equals(lang) ? release.revisionNotesRu : release.revisionNotesEn;
        if (TextUtils.isEmpty(url)) return;
        try (Response response = client().newBuilder().callTimeout(15, TimeUnit.SECONDS).build()
                .newCall(new Request.Builder().url(url).header("User-Agent", "materialless").build()).execute()) {
            ResponseBody body = response.body();
            if (response.isSuccessful() && body != null) {
                release.revisionNotes = body.string();
                release.revisionNotesLanguage = lang;
            }
        } catch (Exception e) {
            FileLog.e("GitHubUpdater: revision notes unavailable", e);
        }
    }

    private static void loadChangelog(Release release, AutomaticCheck automatic) {
        final String lang = notesLanguage();
        if (automatic != null && !automaticCheckCurrent(automatic)) return;
        loadRevisionNotes(release, lang);
        // A beta tag uses a release version independent of the source tree's base version.
        // Its localized release body describes this actual beta interval, not an old stable aggregate.
        if (release.beta) return;
        // A missing Russian summary falls back to the localized release body, never to raw English.
        final String[] languages = {lang};
        for (String language : languages) {
            if (automatic != null && !automaticCheckCurrent(automatic)) return;
            final String url = "https://raw.githubusercontent.com/" + REPO + "/" + Uri.encode(release.tag)
                    + "/TMessagesProj/src/main/assets/changelog/" + language + ".md";
            final Request request = new Request.Builder().url(url).header("User-Agent", "materialless").build();
            try (Response response = client().newBuilder().callTimeout(15, TimeUnit.SECONDS).build().newCall(request).execute()) {
                final ResponseBody body = response.body();
                if (!response.isSuccessful() || body == null) {
                    continue;
                }
                final int[] target = version(release.apkName, release.tag, release.name);
                final String targetVersion = target == null ? null : target[0] + "." + target[1] + "." + target[2];
                final String notes = ReleaseChangelog.collect(body.string(), BuildVars.BUILD_VERSION_STRING, targetVersion);
                if (!TextUtils.isEmpty(notes)) {
                    release.changelog = notes;
                    release.changelogLanguage = language;
                    return;
                }
            } catch (Exception e) {
                // Notes are optional; their failure must not hide an otherwise valid update.
                FileLog.e("GitHubUpdater: changelog unavailable", e);
            }
        }
    }

    public static void cancelDownload() {
        Call call = download;
        if (call != null) {
            call.cancel();
        }
    }

    private static void bulletin(String text, boolean error) {
        BaseFragment fragment = LaunchActivity.getSafeLastFragment();
        if (fragment == null) {
            return;
        }
        if (error) {
            BulletinFactory.of(fragment).createErrorBulletin(text).show();
        } else {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.done, text).show();
        }
    }

    private static JSONObject getJson(String url) throws Exception {
        Request request = new Request.Builder().url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "materialless")
                .build();
        try (Response response = client().newBuilder().callTimeout(30, TimeUnit.SECONDS).build().newCall(request).execute()) {
            ResponseBody body = response.body();
            if (response.code() == 404) {
                return null;
            }
            if (!response.isSuccessful() || body == null) {
                throw new IllegalStateException("HTTP " + response.code());
            }
            String text = body.string();
            return text.trim().startsWith("[") ? new JSONObject().put("items", new JSONArray(text)) : new JSONObject(text);
        }
    }

    private static String tr(String ru, String en) {
        String lang = LocaleController.getInstance().getCurrentLocale().getLanguage();
        return "ru".equals(lang) ? ru : en;
    }

    /** Published from an older base; these exact Beta versions must not be offered again. */
    private static boolean isWithdrawnBeta(JSONObject release) {
        String tag = release.optString("tag_name");
        String expectedCommit = switch (tag) {
            case "1.9.3-beta.1" -> "fabdeffbcef340421e481f64b399f031ec0ba0a1";
            case "1.9.3-beta.2" -> "0c25f9b8ba146e4ca4db8b41bc8e8f08ea572b23";
            default -> null;
        };
        if (expectedCommit == null) return false;
        if (!expectedCommit.equals(release.optString("target_commitish"))) {
            FileLog.w("GitHubUpdater: retired Beta tag has an unexpected target: " + tag);
        }
        // Do not repurpose the withdrawn tag, including when its target metadata is missing.
        return true;
    }

    private static Lookup latest(boolean includePrerelease, AutomaticCheck automatic) throws Exception {
        final int pageSize = 10;
        JSONObject wrapper = getJson(API + "/releases?per_page=" + pageSize);
        JSONArray releases = wrapper == null ? null : wrapper.optJSONArray("items");
        if (releases == null) {
            return new Lookup(null, tr("Репозиторий " + REPO + " не найден или закрыт: без токена GitHub отдаёт 404",
                    "Repository " + REPO + " not found or private: GitHub returns 404 without a token"));
        }
        if (releases.length() == 0) {
            return new Lookup(null, tr("В репозитории нет ни одного GitHub Release: дождись, пока релизный workflow опубликует релиз",
                    "The repository has no GitHub Release yet: wait until the release workflow publishes one"));
        }
        // Beta releases are retained. A full first page may contain only
        // Betas and hide the current Stable; check that independent endpoint.
        // On a short page all published releases were already enumerated.
        final int listed = releases.length();
        JSONObject publishedStable = null;
        Exception stableLookupFailure = null;
        if (listed >= pageSize) {
            if (automatic != null && !automaticCheckCurrent(automatic)) return new Lookup(null, null);
            try {
                publishedStable = getJson(API + "/releases/latest");
            } catch (Exception failure) {
                // A failed supplementary lookup must not discard a valid listed release.
                stableLookupFailure = failure;
                FileLog.e("GitHubUpdater: latest Stable lookup failed", failure);
            }
        }
        boolean skippedPre = false;
        boolean skippedAssets = false;
        boolean skippedBuildCode = false;
        Release bestStable = null;
        Release bestBeta = null;
        for (int i = 0; i < listed + (publishedStable == null ? 0 : 1); i++) {
            boolean fromLatestStable = i == listed;
            JSONObject item = fromLatestStable ? publishedStable : releases.optJSONObject(i);
            if (item == null || item.optBoolean("draft") || isWithdrawnBeta(item)
                    || fromLatestStable && TextUtils.isEmpty(item.optString("tag_name"))) {
                continue;
            }
            final boolean prerelease = item.optBoolean("prerelease");
            final boolean beta = prerelease || isBetaVersion(item.optString("tag_name"), item.optString("name"));
            // The Stable endpoint cannot supply a Beta candidate, even with Beta opted in.
            if (fromLatestStable && beta) continue;
            if (beta && !includePrerelease) {
                skippedPre = true;
                continue;
            }
            JSONArray releaseAssets = item.optJSONArray("assets");
            JSONObject asset = pickAsset(releaseAssets, BuildConfig.VERSION_CODE);
            if (asset == null) {
                if (pickAsset(releaseAssets) != null) {
                    skippedBuildCode = true;
                } else {
                    skippedAssets = true;
                }
                continue;
            }
            Release release = new Release();
            release.tag = item.optString("tag_name");
            release.name = item.optString("name", release.tag);
            release.body = item.optString("body", "");
            release.prerelease = prerelease;
            release.beta = beta || isBetaVersion(asset.optString("name"));
            if (fromLatestStable && release.beta) continue;
            if (release.beta && !includePrerelease) {
                skippedPre = true;
                continue;
            }
            release.apkUrl = asset.optString("browser_download_url");
            release.apkName = asset.optString("name");
            release.apkSize = asset.optLong("size");
            JSONArray assets = item.optJSONArray("assets");
            if (assets != null) {
                for (int j = 0; j < assets.length(); j++) {
                    JSONObject note = assets.optJSONObject(j);
                    if (note == null) continue;
                    String name = note.optString("name");
                    if ("revisions-en.md".equals(name)) release.revisionNotesEn = note.optString("browser_download_url");
                    if ("revisions-ru.md".equals(name)) release.revisionNotesRu = note.optString("browser_download_url");
                }
            }
            release.published = parseDate(item.optString("published_at"));
            // GitHub отдаёт релизы не по дате публикации (сортирует по дате коммита тега), поэтому первый в списке
            // не обязательно новейший: берём лучший из всех подходящих
            if (release.beta) {
                if (bestBeta == null || isBetter(release, bestBeta, false)) bestBeta = release;
            } else {
                if (bestStable == null || isBetter(release, bestStable, false)) bestStable = release;
            }
        }
        if (bestBeta != null && (bestStable == null || isBetter(bestBeta, bestStable, includePrerelease))) {
            return new Lookup(bestBeta, null);
        }
        if (bestStable != null) {
            return new Lookup(bestStable, null);
        }
        // No usable listed release and the supplemental lookup failed:
        // do not claim that Stable is absent or that the app is up to date.
        if (stableLookupFailure != null) throw stableLookupFailure;
        if (skippedBuildCode) {
            return new Lookup(null, tr("Доступные сборки имеют меньший код версии, чем установленная.",
                    "Available builds have a lower Android version code than the installed app."));
        }
        if (skippedAssets) {
            return new Lookup(null, tr("У релизов нет файла .apk или .zip: прикрепи его к релизу (Assets)",
                    "The releases have no .apk or .zip file: attach it to the release (Assets)"));
        }
        if (skippedPre) {
            return new Lookup(null, tr("Доступны только pre-release сборки: включи «Получать бета-обновления»",
                    "Only pre-release builds are available: enable “Get beta updates”"));
        }
        return new Lookup(null, null);
    }

    /** Новее ли релиз a, чем b: по версии, а при равных версиях по времени публикации. */
    private static boolean isBetter(Release a, Release b, boolean includePrerelease) {
        VersionInfo va = parseVersion(a.tag, a.name, a.apkName);
        VersionInfo vb = parseVersion(b.tag, b.name, b.apkName);
        if (va != null && vb != null) {
            int order = compareUpdateVersion(va, apkBuildCode(a.apkName), vb, apkBuildCode(b.apkName),
                    includePrerelease);
            if (order != 0) {
                return order > 0;
            }
        }
        return a.published > b.published;
    }

    /**
     * Выбирает файл релиза: сначала готовый .apk, а если его нет, то ZIP-архив с APK внутри
     * (такой лежит у релизов сборки). Внутри каждой группы приоритет: своя архитектура, universal, любой.
     */
    private static JSONObject pickAsset(JSONArray assets) {
        return pickAsset(assets, 0);
    }

    private static JSONObject pickAsset(JSONArray assets, int installedCode) {
        if (assets == null) {
            return null;
        }
        String abi = Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0].toLowerCase(Locale.ROOT) : "";
        JSONObject best = null;
        int bestScore = -1;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            String name = asset == null ? "" : asset.optString("name").toLowerCase(Locale.ROOT);
            boolean apk = name.endsWith(".apk");
            boolean zip = name.endsWith(".zip");
            if (!apk && !zip || apk && isLowerBuildCode(name, installedCode)) {
                continue;
            }
            if (zip && (name.contains("mapping") || name.contains("symbols") || name.contains("source"))) {
                continue;
            }
            int score = apkScore(name, abi);
            if (score < 0) {
                continue;
            }
            // APK напрямую лучше архива: не нужна распаковка
            score = score * 2 + (apk ? 1 : 0);
            if (score > bestScore) {
                bestScore = score;
                best = asset;
            }
        }
        return best;
    }

    /** Recognize the actual APK naming convention; do not guess a code from an unfamiliar asset. */
    private static Long apkBuildCode(String name) {
        if (name == null) return null;
        Matcher match = APK_BUILD_CODE.matcher(name);
        if (!match.matches()) return null;
        try {
            return Long.parseLong(match.group(1));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static boolean isLowerBuildCode(String name, int installedCode) {
        Long code = apkBuildCode(name);
        return code != null && code < installedCode;
    }

    private static int apkScore(String name, String abi) {
        Matcher architectures = APK_ABI.matcher(name);
        boolean namedArchitecture = false;
        while (architectures.find()) {
            namedArchitecture = true;
            if (architectures.group(1).equals(abi)) {
                return 3;
            }
        }
        return name.contains("universal") ? 2 : namedArchitecture ? -1 : 1;
    }

    // Limit both the network asset and an extracted APK, keeping room for the rest
    // of the app even if the server advertises no length or a ZIP lies about its size.
    private static long updateByteLimit(File dir) {
        return Math.max(0L, Math.min(512L * 1024 * 1024, dir.getUsableSpace() - 32L * 1024 * 1024));
    }

    /** Достаёт из ZIP нужный APK (своя архитектура, потом universal, потом любой) в dir и возвращает его. */
    private static File extractApk(File zip, File dir) throws Exception {
        String abi = Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0].toLowerCase(Locale.ROOT) : "";
        try (ZipFile archive = new ZipFile(zip)) {
            ZipEntry best = null;
            int bestScore = -1;
            java.util.Enumeration<? extends ZipEntry> entries = archive.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName().toLowerCase(Locale.ROOT);
                if (entry.isDirectory() || !name.endsWith(".apk") || name.contains("__macosx")) {
                    continue;
                }
                int score = apkScore(name, abi);
                if (score > bestScore) {
                    bestScore = score;
                    best = entry;
                }
            }
            if (best == null) {
                throw new IllegalStateException("No APK inside " + zip.getName());
            }
            // только имя файла, без путей из архива (защита от zip-slip)
            String fileName = new File(best.getName()).getName().replaceAll("[^A-Za-z0-9._-]", "_");
            File out = new File(dir, fileName);
            long limit = updateByteLimit(dir);
            long expected = best.getSize();
            if (expected <= 0 || expected > limit) {
                throw new IllegalStateException("APK archive member exceeds update size limit");
            }
            boolean complete = false;
            try {
                long done = 0;
                try (InputStream input = archive.getInputStream(best); OutputStream output = new FileOutputStream(out)) {
                    byte[] buffer = new byte[64 * 1024];
                    int read;
                    while ((read = input.read(buffer)) > 0) {
                        if (read > expected - done || read > limit - done) {
                            throw new IllegalStateException("APK archive member exceeds update size limit");
                        }
                        output.write(buffer, 0, read);
                        done += read;
                    }
                }
                if (done != expected) throw new IllegalStateException("Incomplete APK archive member");
                complete = true;
                return out;
            } finally {
                if (!complete) out.delete();
            }
        }
    }

    private static int[] version(String... sources) {
        for (String source : sources) {
            if (source == null) {
                continue;
            }
            Matcher matcher = VERSION.matcher(source);
            while (matcher.find()) {
                try {
                    return new int[]{Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)), Integer.parseInt(matcher.group(3))};
                } catch (NumberFormatException ignored) {
                    // Invalid release metadata must not hide a valid version in another source.
                }
            }
        }
        return null;
    }

    private static final Pattern BETA_VERSION = Pattern.compile("(?i)(\\d+)\\.(\\d+)\\.(\\d+)-beta\\.(\\d+)");

    private static final class VersionInfo {
        final int major, minor, patch, betaNumber;
        final boolean beta;

        VersionInfo(int major, int minor, int patch, boolean beta, int betaNumber) {
            this.major = major;
            this.minor = minor;
            this.patch = patch;
            this.beta = beta;
            this.betaNumber = betaNumber;
        }
    }

    private static VersionInfo parseVersion(String... sources) {
        for (String source : sources) {
            if (source == null) {
                continue;
            }
            Matcher beta = BETA_VERSION.matcher(source);
            while (beta.find()) {
                try {
                    return new VersionInfo(
                            Integer.parseInt(beta.group(1)),
                            Integer.parseInt(beta.group(2)),
                            Integer.parseInt(beta.group(3)),
                            true,
                            Integer.parseInt(beta.group(4)));
                } catch (NumberFormatException ignored) {
                    // Invalid metadata must not hide a valid version in another source.
                }
            }
            Matcher stable = VERSION.matcher(source);
            while (stable.find()) {
                try {
                    return new VersionInfo(
                            Integer.parseInt(stable.group(1)),
                            Integer.parseInt(stable.group(2)),
                            Integer.parseInt(stable.group(3)),
                            false,
                            0);
                } catch (NumberFormatException ignored) {
                    // Invalid metadata must not hide a valid version in another source.
                }
            }
        }
        return null;
    }

    private static int compareVersionInfo(VersionInfo a, VersionInfo b) {
        if (a.major != b.major) return Integer.compare(a.major, b.major);
        if (a.minor != b.minor) return Integer.compare(a.minor, b.minor);
        if (a.patch != b.patch) return Integer.compare(a.patch, b.patch);
        if (a.beta != b.beta) return a.beta ? -1 : 1;
        return a.beta ? Integer.compare(a.betaNumber, b.betaNumber) : 0;
    }

    // Keep SemVer intact. On the opt-in channel only, a newer Android build
    // can bridge Stable and Beta of the same version; never infer its code.
    private static int compareUpdateVersion(VersionInfo a, Long aCode, VersionInfo b, Long bCode,
                                            boolean includePrerelease) {
        if (includePrerelease && a.beta != b.beta
                && a.major == b.major && a.minor == b.minor && a.patch == b.patch
                && aCode != null && bCode != null && !aCode.equals(bCode)) {
            return Long.compare(aCode, bCode);
        }
        return compareVersionInfo(a, b);
    }

    private static boolean isBetaVersion(String... sources) {
        for (String source : sources) {
            if (source != null && BETA_VERSION.matcher(source).find()) return true;
        }
        return false;
    }

    private static Integer compareVersion(Release release, boolean includePrerelease) {
        VersionInfo remote = parseVersion(release.tag, release.name, release.apkName);
        VersionInfo local = parseVersion(BuildVars.BUILD_VERSION_STRING);
        if (remote == null || local == null) {
            return null;
        }
        return compareUpdateVersion(remote, apkBuildCode(release.apkName), local,
                (long) BuildConfig.VERSION_CODE, includePrerelease);
    }

    private static Boolean isNewer(Release release, boolean includePrerelease, AutomaticCheck automatic) throws Exception {
        Integer versionOrder = compareVersion(release, includePrerelease);
        if (versionOrder != null && versionOrder != 0) {
            return versionOrder > 0;
        }
        String commit = BuildConfig.BUILD_COMMIT_ID;
        if (!TextUtils.isEmpty(commit)) {
            if (automatic != null && !automaticCheckCurrent(automatic)) return null;
            JSONObject compare = getJson(API + "/compare/" + commit + "..." + Uri.encode(release.tag));
            if (compare != null) {
                return compare.optInt("ahead_by", 0) > 0;
            }
        }
        if (BuildConfig.BUILD_TIMESTAMP > 0) {
            // A compare 404 may have completed after Off was selected. Do not
            // start the timestamp fallback for an already retired auto check.
            if (automatic != null && !automaticCheckCurrent(automatic)) return null;
            JSONObject item = getJson(API + "/releases/tags/" + Uri.encode(release.tag));
            long published = item == null ? 0 : parseDate(item.optString("published_at"));
            return published > BuildConfig.BUILD_TIMESTAMP * 1000L;
        }
        return versionOrder != null ? Boolean.FALSE : null;
    }

    private static long parseDate(String value) {
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            return format.parse(value).getTime();
        } catch (Exception e) {
            return 0;
        }
    }

    private static void show(Release release) {
        BaseFragment fragment = LaunchActivity.getSafeLastFragment();
        Activity activity = fragment == null ? null : fragment.getParentActivity();
        if (activity == null) {
            return;
        }
        String size = release.apkSize > 0 ? AndroidUtilities.formatFileSize(release.apkSize) : "";
        StringBuilder subtitle = new StringBuilder(TextUtils.isEmpty(release.name) ? release.tag : release.name);
        if (release.beta) {
            subtitle.append(" · Beta");
        }
        if (!size.isEmpty()) {
            subtitle.append(" · ").append(size);
        }
        String notes = TextUtils.isEmpty(release.notes()) ? release.tag : release.notes();
        String updateText = LocaleController.getString(R.string.OEUpdateInstall);
        new UpdateSheet(activity, fragment.getResourceProvider(), LocaleController.getString(R.string.OEUpdateTitle),
                subtitle.toString(), notes, updateText, release.displayVersion(), release.localizedRevisionNotes(), new UpdateSheet.Delegate() {
            @Override
            public void onUpdate(UpdateSheet sheet) {
                sheet.setDownloading(true);
                download(activity, release, new DownloadListener() {
                    @Override
                    public void onProgress(long done, long total) {
                        sheet.setProgress(done, total);
                    }

                    @Override
                    public void onFinished(boolean success, boolean canceled) {
                        if (success) {
                            sheet.finishDownload();
                        } else if (!canceled) {
                            sheet.setDownloading(false);
                        }
                    }
                });
            }

            @Override
            public void onSkip() {
                prefs().edit().putString(KEY_SKIPPED, release.tag).apply();
            }

            @Override
            public void onCancelDownload() {
                cancelDownload();
            }
        }).show();
    }

    public static void download(Activity activity, Release release, DownloadListener listener) {
        if (download != null) {
            listener.onFinished(false, false);
            return;
        }
        if (!mayHandOff(release, false)) {
            listener.onFinished(false, false);
            bulletin(LocaleController.getString(R.string.OEUpdateDownloadFailed), true);
            return;
        }
        final Call call;
        try {
            call = client().newCall(new Request.Builder().url(release.apkUrl)
                    .header("User-Agent", "materialless").build());
        } catch (Exception e) {
            FileLog.e("GitHubUpdater: invalid download request", e);
            listener.onFinished(false, false);
            bulletin(LocaleController.getString(R.string.OEUpdateDownloadFailed), true);
            return;
        }
        File dir = new File(activity.getCacheDir(), "updates");
        if (!dir.exists() && !dir.mkdirs()) {
            bulletin(LocaleController.getString(R.string.OEUpdateDownloadFailed), true);
            listener.onFinished(false, false);
            return;
        }
        File[] old = dir.listFiles();
        if (old != null) {
            for (File file : old) {
                file.delete();
            }
        }
        final long limit = updateByteLimit(dir);
        if (limit <= 0 || release.apkSize > limit) {
            listener.onFinished(false, false);
            bulletin(LocaleController.getString(R.string.OEUpdateDownloadFailed), true);
            return;
        }
        File target = new File(dir, release.apkName.replaceAll("[^A-Za-z0-9._-]", "_"));
        download = call;
        downloadDone = 0;
        downloadTotal = release.apkSize;
        notifyChanged();
        new Thread(() -> {
            boolean ok = false;
            boolean archiveBeta = false;
            File result = target;
            try (Response response = call.execute()) {
                ResponseBody body = response.body();
                if (!response.isSuccessful() || body == null) {
                    throw new IllegalStateException("HTTP " + response.code());
                }
                long total = body.contentLength() > 0 ? body.contentLength() : release.apkSize;
                if (total > limit) throw new IllegalStateException("Update exceeds download size limit");
                downloadTotal = total;
                long bound = total > 0 ? Math.min(limit, total) : limit;
                if (release.apkSize > 0) bound = Math.min(bound, release.apkSize);
                long done = 0;
                try (InputStream input = body.byteStream(); OutputStream output = new FileOutputStream(target)) {
                    byte[] buffer = new byte[64 * 1024];
                    int lastPercent = -1;
                    int read;
                    while ((read = input.read(buffer)) > 0) {
                        if (read > bound - done) throw new IllegalStateException("Update exceeds download size limit");
                        output.write(buffer, 0, read);
                        done += read;
                        downloadDone = done;
                        if (total > 0) {
                            int percent = (int) (done * 100 / total);
                            if (percent != lastPercent) {
                                lastPercent = percent;
                                final long doneBytes = done;
                                AndroidUtilities.runOnUIThread(() -> {
                                    listener.onProgress(doneBytes, total);
                                    notifyChanged();
                                });
                            }
                        }
                    }
                }
                if (done == 0 || total > 0 && done != total || release.apkSize > 0 && done != release.apkSize) {
                    throw new IllegalStateException("Incomplete update: " + done + "/" + total);
                }
                if (target.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
                    // в релизе лежит ZIP с APK: распаковываем и ставим сам APK
                    result = extractApk(target, dir);
                    target.delete();
                }
                archiveBeta = verifyDownloadedApk(activity, result, release);
                ok = true;
            } catch (Exception e) {
                if (!call.isCanceled()) {
                    FileLog.e("GitHubUpdater: download failed", e);
                }
            }
            final boolean success = ok;
            final File apk = result;
            final boolean betaApk = archiveBeta;
            AndroidUtilities.runOnUIThread(() -> {
                final boolean canceled = call.isCanceled();
                download = null;
                notifyChanged();
                if (success && !canceled && mayHandOff(release, betaApk)) {
                    boolean handedOff = install(activity, apk);
                    listener.onFinished(handedOff, false);
                } else {
                    target.delete();
                    if (!apk.equals(target)) {
                        apk.delete();
                    }
                    listener.onFinished(false, canceled);
                    if (!canceled) {
                        bulletin(LocaleController.getString(R.string.OEUpdateDownloadFailed), true);
                    }
                }
            });
        }, "gh-updater-download").start();
    }

    // Verify the actual archive even if the asset filename was unrecognized or was a ZIP.
    private static boolean verifyDownloadedApk(Activity activity, File apk, Release release) throws Exception {
        PackageManager manager = activity.getPackageManager();
        int signerFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo archive = manager.getPackageArchiveInfo(apk.getAbsolutePath(), signerFlags);
        PackageInfo installed = manager.getPackageInfo(activity.getPackageName(), signerFlags);
        if (archive == null || !activity.getPackageName().equals(archive.packageName)) {
            throw new IllegalStateException("Downloaded APK package does not match the installed app");
        }
        if (!sameUpdateSigners(archive, installed)) {
            throw new IllegalStateException("Downloaded APK signer does not match the installed app");
        }
        long code = PackageInfoCompat.getLongVersionCode(archive);
        Long namedCode = apkBuildCode(release.apkName);
        if (code < PackageInfoCompat.getLongVersionCode(installed)
                || namedCode != null && code != namedCode) {
            throw new IllegalStateException("Downloaded APK version code is incompatible");
        }
        return isBetaVersion(archive.versionName);
    }

    private static boolean sameUpdateSigners(PackageInfo archive, PackageInfo installed) {
        Signature[] candidate = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? archive.signingInfo == null ? null : archive.signingInfo.getApkContentsSigners()
                : archive.signatures;
        Signature[] current = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? installed.signingInfo == null ? null : installed.signingInfo.getApkContentsSigners()
                : installed.signatures;
        // The release channel already enforces signer continuity with Stable.
        // Fail closed on missing certificates or an unapproved key change.
        return candidate != null && current != null && candidate.length > 0
                && current.length == candidate.length
                && !Arrays.asList(candidate).contains(null) && !Arrays.asList(current).contains(null)
                && new HashSet<>(Arrays.asList(candidate)).equals(new HashSet<>(Arrays.asList(current)));
    }

    /** A release can be installable on another channel yet no longer describe its current offer. */
    static boolean isCurrentChannelRelease(Release release) {
        return release != null && release.channelGeneration == channelSelection().generation();
    }

    private static boolean mayHandOff(Release release, boolean archiveBeta) {
        ChannelSelection selection = channelSelection();
        return !(release.beta || archiveBeta)
                || selection.beta() && release.channelGeneration == selection.generation();
    }

    private static boolean install(Activity activity, File file) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            intent.setDataAndType(FileProvider.getUriForFile(activity, ApplicationLoader.getApplicationId() + ".provider", file),
                    "application/vnd.android.package-archive");
            activity.startActivity(intent);
            return true;
        } catch (Exception e) {
            FileLog.e(e);
            bulletin(LocaleController.getString(R.string.OEUpdateDownloadFailed), true);
            return false;
        }
    }
}
