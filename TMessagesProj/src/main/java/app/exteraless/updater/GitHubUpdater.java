package app.exteraless.updater;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;

import androidx.core.content.FileProvider;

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
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;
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
    private static final long AUTO_INTERVAL = TimeUnit.HOURS.toMillis(6);
    private static final String PREFS = "exteraless_updater";
    private static final String KEY_LAST_CHECK = "last_check";
    private static final String KEY_SKIPPED = "skipped_tag";
    private static final Pattern VERSION = Pattern.compile("(\\d+)\\.(\\d+)\\.(\\d+)");

    private static volatile OkHttpClient client;
    private static volatile boolean checking;
    private static volatile Call download;
    /** Почему проверка не нашла релиз: показывается при ручной проверке вместо «версия последняя». */
    private static volatile String problem;
    /** Найденный более новый релиз: по нему настройки показывают баннер «Доступна версия». */
    private static volatile Release available;
    private static volatile boolean availableChecked;
    private static volatile long availableAt;

    private GitHubUpdater() {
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
     * Раз в {@link #AUTO_INTERVAL} за запуск, при выключенных обновлениях не делает ничего.
     */
    public static void refreshAvailable(Runnable changed) {
        if (NaConfig.INSTANCE.getAutoUpdateChannel().Int() == UpdateHelper.UPDATE_OFF || checking) {
            return;
        }
        if (availableChecked && Math.abs(System.currentTimeMillis() - availableAt) < AUTO_INTERVAL) {
            return;
        }
        checking = true;
        fetch((found, isNewer, failed) -> {
            checking = false;
            rememberAvailable(found, isNewer, failed);
            if (changed != null) {
                changed.run();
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

        public String displayVersion() {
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

    public static void check(boolean force) {
        int channel = NaConfig.INSTANCE.getAutoUpdateChannel().Int();
        if (!force) {
            if (channel == UpdateHelper.UPDATE_OFF) {
                return;
            }
            if (Math.abs(System.currentTimeMillis() - lastCheck()) < AUTO_INTERVAL) {
                return;
            }
        }
        if (checking) {
            return;
        }
        checking = true;
        fetch((found, isNewer, failed) -> {
            checking = false;
            rememberAvailable(found, isNewer, failed);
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

    public static void fetch(CheckCallback callback) {
        final boolean prerelease = NaConfig.INSTANCE.getAutoUpdateChannel().Int() == UpdateHelper.UPDATE_CHANNEL_BETA;
        new Thread(() -> {
            Release release = null;
            Boolean newer = null;
            boolean failed = false;
            try {
                release = latest(prerelease);
                if (release != null) {
                    newer = isNewer(release);
                }
                prefs().edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply();
            } catch (Exception e) {
                failed = true;
                FileLog.e("GitHubUpdater: check failed", e);
            }
            final Release found = release;
            final Boolean isNewer = newer;
            final boolean error = failed;
            AndroidUtilities.runOnUIThread(() -> callback.onChecked(found, isNewer, error));
        }, "gh-updater").start();
    }

    public static long lastCheck() {
        return prefs().getLong(KEY_LAST_CHECK, 0);
    }

    public static boolean isDownloading() {
        return download != null;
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
        try (Response response = client().newCall(request).execute()) {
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

    private static Release latest(boolean prerelease) throws Exception {
        problem = null;
        JSONObject wrapper = getJson(API + "/releases?per_page=10");
        JSONArray releases = wrapper == null ? null : wrapper.optJSONArray("items");
        if (releases == null) {
            problem = tr("Репозиторий " + REPO + " не найден или закрыт: без токена GitHub отдаёт 404",
                    "Repository " + REPO + " not found or private: GitHub returns 404 without a token");
            return null;
        }
        if (releases.length() == 0) {
            problem = tr("В репозитории нет ни одного GitHub Release: дождись, пока сборка в Actions опубликует релиз ci-…",
                    "The repository has no GitHub Release yet: wait until the Actions build publishes a ci-… release");
            return null;
        }
        boolean skippedPre = false;
        boolean skippedAssets = false;
        Release best = null;
        for (int i = 0; i < releases.length(); i++) {
            JSONObject item = releases.optJSONObject(i);
            if (item == null || item.optBoolean("draft")) {
                continue;
            }
            // сборки из Actions выходят как pre-release с тегом ci-<коммит>: это единственный канал обновлений
            boolean ciBuild = item.optString("tag_name").startsWith("ci-");
            if (item.optBoolean("prerelease") && !prerelease && !ciBuild) {
                skippedPre = true;
                continue;
            }
            JSONObject asset = pickAsset(item.optJSONArray("assets"));
            if (asset == null) {
                skippedAssets = true;
                continue;
            }
            Release release = new Release();
            release.tag = item.optString("tag_name");
            release.name = item.optString("name", release.tag);
            release.body = item.optString("body", "");
            release.apkUrl = asset.optString("browser_download_url");
            release.apkName = asset.optString("name");
            release.apkSize = asset.optLong("size");
            release.published = parseDate(item.optString("published_at"));
            // GitHub отдаёт релизы не по дате публикации (сортирует по дате коммита тега), поэтому первый в списке
            // не обязательно новейший: берём лучший из всех подходящих
            if (best == null || isBetter(release, best)) {
                best = release;
            }
        }
        if (best != null) {
            return best;
        }
        if (skippedAssets) {
            problem = tr("У релизов нет файла .apk или .zip: прикрепи его к релизу (Assets)",
                    "The releases have no .apk or .zip file: attach it to the release (Assets)");
        } else if (skippedPre) {
            problem = tr("Все релизы помечены как pre-release: сними пометку или включи канал бета-обновлений",
                    "All releases are marked pre-release: unmark them or enable the beta update channel");
        }
        return null;
    }

    /** Новее ли релиз a, чем b: по версии, а при равных версиях по времени публикации. */
    private static boolean isBetter(Release a, Release b) {
        int[] va = version(a.tag, a.name, a.apkName);
        int[] vb = version(b.tag, b.name, b.apkName);
        if (va != null && vb != null) {
            for (int i = 0; i < 3; i++) {
                if (va[i] != vb[i]) {
                    return va[i] > vb[i];
                }
            }
        }
        return a.published > b.published;
    }

    /**
     * Выбирает файл релиза: сначала готовый .apk, а если его нет, то ZIP-архив с APK внутри
     * (такой лежит у релизов сборки). Внутри каждой группы приоритет: своя архитектура, universal, любой.
     */
    private static JSONObject pickAsset(JSONArray assets) {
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
            if (!apk && !zip) {
                continue;
            }
            if (zip && (name.contains("mapping") || name.contains("symbols") || name.contains("source"))) {
                continue;
            }
            int score;
            if (!abi.isEmpty() && name.contains(abi)) {
                score = 3;
            } else if (name.contains("universal")) {
                score = 2;
            } else if (!name.contains("armeabi") && !name.contains("x86")) {
                score = 1;
            } else {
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
                int score;
                if (!abi.isEmpty() && name.contains(abi)) {
                    score = 3;
                } else if (name.contains("universal")) {
                    score = 2;
                } else if (!name.contains("armeabi") && !name.contains("x86")) {
                    score = 1;
                } else {
                    score = 0;
                }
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
            try (InputStream input = archive.getInputStream(best); OutputStream output = new FileOutputStream(out)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = input.read(buffer)) > 0) {
                    output.write(buffer, 0, read);
                }
            }
            return out;
        }
    }

    private static int[] version(String... sources) {
        for (String source : sources) {
            if (source == null) {
                continue;
            }
            Matcher matcher = VERSION.matcher(source);
            if (matcher.find()) {
                return new int[]{Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)), Integer.parseInt(matcher.group(3))};
            }
        }
        return null;
    }

    private static Integer compareVersion(Release release) {
        int[] remote = version(release.tag, release.name, release.apkName);
        int[] local = version(BuildVars.BUILD_VERSION_STRING);
        if (remote == null || local == null) {
            return null;
        }
        for (int i = 0; i < 3; i++) {
            if (remote[i] != local[i]) {
                return Integer.compare(remote[i], local[i]);
            }
        }
        return 0;
    }

    private static Boolean isNewer(Release release) throws Exception {
        Integer versionOrder = compareVersion(release);
        if (versionOrder != null && versionOrder != 0) {
            return versionOrder > 0;
        }
        String commit = BuildConfig.BUILD_COMMIT_ID;
        if (!TextUtils.isEmpty(commit)) {
            JSONObject compare = getJson(API + "/compare/" + commit + "..." + Uri.encode(release.tag));
            if (compare != null) {
                return compare.optInt("ahead_by", 0) > 0;
            }
        }
        if (BuildConfig.BUILD_TIMESTAMP > 0) {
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
        int[] remote = version(release.tag, release.name, release.apkName);
        StringBuilder subtitle = new StringBuilder(TextUtils.isEmpty(release.name) ? release.tag : release.name);
        if (remote != null) {
            subtitle.append(" · ").append(remote[0]).append('.').append(remote[1]).append('.').append(remote[2]);
        }
        if (!size.isEmpty()) {
            subtitle.append(" · ").append(size);
        }
        String notes = TextUtils.isEmpty(release.body) ? release.tag : release.body;
        String updateText = size.isEmpty() ? LocaleController.getString(R.string.OEUpdateInstall)
                : LocaleController.formatString(R.string.OEUpdateInstallSize, size);
        new UpdateSheet(activity, fragment.getResourceProvider(), LocaleController.getString(R.string.OEUpdateTitle),
                subtitle.toString(), notes, updateText, new UpdateSheet.Delegate() {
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
        File target = new File(dir, release.apkName.replaceAll("[^A-Za-z0-9._-]", "_"));
        Call call = client().newCall(new Request.Builder().url(release.apkUrl)
                .header("User-Agent", "materialless").build());
        download = call;
        new Thread(() -> {
            boolean ok = false;
            File result = target;
            try (Response response = call.execute()) {
                ResponseBody body = response.body();
                if (!response.isSuccessful() || body == null) {
                    throw new IllegalStateException("HTTP " + response.code());
                }
                long total = body.contentLength() > 0 ? body.contentLength() : release.apkSize;
                try (InputStream input = body.byteStream(); OutputStream output = new FileOutputStream(target)) {
                    byte[] buffer = new byte[64 * 1024];
                    long done = 0;
                    int lastPercent = -1;
                    int read;
                    while ((read = input.read(buffer)) > 0) {
                        output.write(buffer, 0, read);
                        done += read;
                        if (total > 0) {
                            int percent = (int) (done * 100 / total);
                            if (percent != lastPercent) {
                                lastPercent = percent;
                                final long doneBytes = done;
                                AndroidUtilities.runOnUIThread(() -> listener.onProgress(doneBytes, total));
                            }
                        }
                    }
                }
                if (target.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
                    // в релизе лежит ZIP с APK: распаковываем и ставим сам APK
                    result = extractApk(target, dir);
                    target.delete();
                }
                ok = true;
            } catch (Exception e) {
                if (!call.isCanceled()) {
                    FileLog.e("GitHubUpdater: download failed", e);
                }
            }
            final boolean success = ok;
            final File apk = result;
            AndroidUtilities.runOnUIThread(() -> {
                download = null;
                if (success) {
                    listener.onFinished(true, false);
                    install(activity, apk);
                } else {
                    target.delete();
                    listener.onFinished(false, call.isCanceled());
                    if (!call.isCanceled()) {
                        bulletin(LocaleController.getString(R.string.OEUpdateDownloadFailed), true);
                    }
                }
            });
        }, "gh-updater-download").start();
    }

    private static void install(Activity activity, File file) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            intent.setDataAndType(FileProvider.getUriForFile(activity, ApplicationLoader.getApplicationId() + ".provider", file),
                    "application/vnd.android.package-archive");
            activity.startActivity(intent);
        } catch (Exception e) {
            FileLog.e(e);
            bulletin(LocaleController.getString(R.string.OEUpdateDownloadFailed), true);
        }
    }
}
