package app.exteraless.updater;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.LaunchActivity;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;

import app.exteraless.appearance.FloatingDockConfig;

/**
 * Показывает список изменений один раз после обновления приложения.
 * Тексты лежат в assets/changelog/ru.md и en.md, каждая версия отдельным разделом:
 * заголовок «## 1.2.3», дальше строки «- пункт» и «**Подзаголовок**». Новые версии сверху.
 */
public final class ChangelogHelper {

    private static final String PREFS = "exteraless_updater";
    private static final String KEY_SEEN = "changelog_seen_version";
    private static final int MAX_SECTIONS = 5;

    private ChangelogHelper() {
    }

    private static final class Section {
        final String version;
        final String body;

        Section(String version, String body) {
            this.version = version;
            this.body = body;
        }
    }

    /** За этот запуск процесса вопрос «показывать ли ченжлог» уже решён. */
    private static boolean handled;
    /** Уже запланирована повторная проверка: цепочки не плодим. */
    private static boolean scheduled;
    private static int attempts;
    private static final int MAX_ATTEMPTS = 40;
    private static final long RETRY_MS = 700;

    /**
     * Вызывается из onResume: после установки обновления система восстанавливает активити,
     * заставка при этом не играет, и показывать ченжлог из неё нельзя. Метод безопасно
     * звать сколько угодно раз, пока вопрос не решён.
     */
    public static void scheduleCheck(LaunchActivity activity) {
        if (handled || activity == null) {
            return;
        }
        schedule(activity, 2500);
    }

    private static void schedule(LaunchActivity activity, long delay) {
        if (handled || scheduled) {
            return;
        }
        scheduled = true;
        AndroidUtilities.runOnUIThread(() -> {
            scheduled = false;
            maybeShow(activity);
        }, delay);
    }

    /** Повтор, пока экран не готов или окно не удалось показать (первый запуск после обновления). */
    private static void retry(LaunchActivity activity) {
        if (handled || ++attempts > MAX_ATTEMPTS) {
            return;
        }
        schedule(activity, RETRY_MS);
    }

    /** Окно приложения готово: размеры известны, фокус есть, главный экран уже открыт. */
    private static boolean uiReady(LaunchActivity activity) {
        try {
            final View decor = activity.getWindow().getDecorView();
            if (decor == null || decor.getWidth() <= 0 || decor.getHeight() <= 0 || !activity.hasWindowFocus()) {
                return false;
            }
            final INavigationLayout layout = activity.getActionBarLayout();
            return layout != null && layout.getFragmentStack() != null && !layout.getFragmentStack().isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    public static void maybeShow(LaunchActivity activity) {
        if (handled || activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        try {
            final SharedPreferences prefs = ApplicationLoader.applicationContext
                    .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            final String current = BuildVars.displayVersion();
            final String seen = prefs.getString(KEY_SEEN, null);
            if (current == null || current.equals(seen)) {
                handled = true;
                return;
            }
            if (seen == null && !isUpdatedInstall()) {
                // свежая установка: показывать нечего
                prefs.edit().putString(KEY_SEEN, current).apply();
                handled = true;
                return;
            }
            // пока нет входа в аккаунт или включён код-пароль, ждём: версию не помечаем
            if (!UserConfig.getInstance(UserConfig.selectedAccount).isClientActivated()
                    || SharedConfig.appLocked) {
                return;
            }
            // Дождаться первого кадра и готового стека навигации.
            if (!uiReady(activity)) {
                retry(activity);
                return;
            }
            final String notes = collect(seen, current);
            final boolean betaRevision = ReleaseChangelog.isBeta(current)
                    && ReleaseChangelog.hasRevision(read("revisions-" + FloatingDockConfig.tr("ru", "en")),
                    ReleaseChangelog.base(current), BuildConfig.BUILD_SUB_VERSION);
            if ((notes == null || notes.isEmpty()) && (seen == null || compare(seen, current) != 0) && !betaRevision) {
                prefs.edit().putString(KEY_SEEN, current).apply();
                handled = true;
                return;
            }
            if (!showHistory(activity)) {
                retry(activity);
                return;
            }
            // версию помечаем увиденной и решённой только после того, как окно действительно показано
            handled = true;
            prefs.edit().putString(KEY_SEEN, current).apply();
        } catch (Throwable t) {
            FileLog.e(t);
            retry(activity);
        }
    }

    /**
     * Лог изменений: полное описание версии с отдельным архивом технических сборок.
     */
    public static void showAll(android.app.Activity activity) {
        try {
            showHistory(activity);
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    private static boolean showHistory(android.app.Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return false;
        List<String> versions = new ArrayList<>(), bodies = new ArrayList<>();
        String current = ReleaseChangelog.isBeta(BuildVars.BUILD_VERSION_STRING)
                ? ReleaseChangelog.base(BuildVars.BUILD_VERSION_STRING) : BuildConfig.OFFICIAL_VERSION;
        String lang = FloatingDockConfig.tr("ru", "en");
        int start = buildHistory(read(lang), read("revisions-" + lang), current,
                BuildConfig.BUILD_SUB_VERSION, versions, bodies);
        String title = FloatingDockConfig.tr("Лог изменений", "Changelog");
        if (versions.isEmpty()) {
            versions.add(BuildVars.BUILD_VERSION_STRING);
            bodies.add(FloatingDockConfig.tr("Список изменений пуст.", "The changelog is empty."));
        }
        if (activity instanceof LaunchActivity launch) {
            final INavigationLayout layout = launch.getActionBarLayout();
            if (layout == null) return false;
            if (layout.getLastFragment() instanceof ChangelogActivity) return true;
            return launch.presentFragment(new ChangelogActivity(versions, bodies, Math.max(0, start)), false, false);
        }
        ChangelogSheet sheet = new ChangelogSheet(activity, null, title, versions, bodies, Math.max(0, start));
        sheet.show();
        return sheet.isShowing();
    }

    /** Prefer the authored release document; generated commit deltas belong in its archive. */
    static int buildHistory(String markdown, String archive, String current, int subVersion,
                            List<String> versions, List<String> bodies) {
        List<Section> authored = parse(markdown);
        authored.sort((a, b) -> {
            int order = compare(b.version, a.version);
            return order != 0 ? order : Integer.compare(ReleaseChangelog.betaNumber(b.version), ReleaseChangelog.betaNumber(a.version));
        });
        List<ReleaseChangelog.Revision> revisions = ReleaseChangelog.revisions(archive);
        Set<String> baseSet = new LinkedHashSet<>();
        for (Section section : authored) baseSet.add(ReleaseChangelog.base(section.version));
        for (ReleaseChangelog.Revision revision : revisions) baseSet.add(ReleaseChangelog.base(revision.base));
        List<String> bases = new ArrayList<>(baseSet);
        bases.sort((a, b) -> compare(b, a));
        int start = -1;
        for (String base : bases) {
            if (compare(base, current) > 0) continue;
            List<String> declared = new ArrayList<>();
            String summary = "";
            for (Section section : authored) {
                if (!base.equals(ReleaseChangelog.base(section.version)) || section.body.trim().isEmpty()) continue;
                if (base.equals(section.version)) summary = section.body.trim();
                else declared.add(section.body.trim());
            }
            List<ReleaseChangelog.Revision> matching = new ArrayList<>();
            for (ReleaseChangelog.Revision revision : revisions) {
                if (base.equals(ReleaseChangelog.base(revision.base)) && !revision.body.isEmpty()
                        && (!base.equals(current) || revision.number <= subVersion)) matching.add(revision);
            }
            if (summary.isEmpty()) summary = ChangelogEntries.cumulative(declared, false);
            if (summary.isEmpty()) {
                List<String> generated = new ArrayList<>();
                for (ReleaseChangelog.Revision revision : matching) generated.add(revision.body);
                summary = ChangelogEntries.cumulative(generated, true);
                if (summary.isEmpty()) summary = ChangelogEntries.cumulative(generated, false);
            }
            if (summary.isEmpty()) continue;
            if (start < 0) start = versions.size();
            versions.add(base);
            bodies.add(summary);
            // Preserve authored beta labels and full historical bodies. Drop only exact aliases.
            Set<String> labels = new LinkedHashSet<>(), documents = new LinkedHashSet<>();
            documents.add(summary);
            for (Section section : authored) {
                if (!base.equals(section.version) && base.equals(ReleaseChangelog.base(section.version))) {
                    appendArchive(section.version, section.body, versions, bodies, labels, documents);
                }
            }
            for (ReleaseChangelog.Revision revision : matching) {
                appendArchive(revision.label, revision.body, versions, bodies, labels, documents);
            }
        }
        return Math.max(start, 0);
    }

    private static void appendArchive(String label, String body, List<String> versions, List<String> bodies,
                                      Set<String> labels, Set<String> documents) {
        body = body.trim();
        if (body.isEmpty() || !documents.add(body)) return;
        if (labels.contains(label)) {
            int existing = versions.indexOf(label);
            bodies.set(existing, ChangelogEntries.cumulative(List.of(bodies.get(existing), body), false));
            return;
        }
        labels.add(label);
        versions.add(label);
        bodies.add(body);
    }

    /** Приложение обновили поверх старой версии, а не поставили с нуля. */
    private static boolean isUpdatedInstall() {
        try {
            final Context context = ApplicationLoader.applicationContext;
            final PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return info.lastUpdateTime - info.firstInstallTime > 1000;
        } catch (Throwable ignore) {
            return false;
        }
    }

    /**
     * Разделы новее увиденной версии и не новее текущей, но не больше MAX_SECTIONS. Версии сравниваются по числам,
     * поэтому запись не обязана совпадать с версией сборки: если для неё записи нет, берутся ближайшие старшие.
     * Если увиденной версии нет (первый запуск), показывается только самый новый подходящий раздел.
     */
    private static String collect(String seen, String current) {
        final List<Section> sections = parse(read(FloatingDockConfig.tr("ru", "en")));
        if (sections.isEmpty()) {
            return null;
        }
        final String cur = normalize(current);
        final String prev = seen == null ? null : normalize(seen);
        final StringBuilder out = new StringBuilder();
        int count = 0;
        for (Section section : sections) {
            if (compare(section.version, cur) > 0) {
                continue;
            }
            if (prev != null && compare(section.version, prev) <= 0) {
                break;
            }
            if (section.body.trim().isEmpty()) {
                continue;
            }
            if (count > 0) {
                out.append("\n\n");
            }
            if (prev != null) {
                out.append("**").append(section.version).append("**\n");
            }
            out.append(section.body.trim());
            count++;
            if (prev == null || count >= MAX_SECTIONS) {
                break;
            }
        }
        return out.toString();
    }

    /** Сравнение «1.4.10» и «1.5.0» по числам: <0, 0, >0. */
    private static int compare(String a, String b) {
        final int[] x = numbers(a);
        final int[] y = numbers(b);
        final int n = Math.max(x.length, y.length);
        for (int i = 0; i < n; i++) {
            final int p = i < x.length ? x[i] : 0;
            final int q = i < y.length ? y[i] : 0;
            if (p != q) {
                return p < q ? -1 : 1;
            }
        }
        return 0;
    }

    private static int[] numbers(String version) {
        final String v = normalize(version).replaceFirst("[^0-9.].*$", "");
        final String[] parts = v.split("\\.");
        final List<Integer> list = new ArrayList<>();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            try {
                list.add(Integer.parseInt(part));
            } catch (NumberFormatException e) {
                list.add(0);
            }
        }
        final int[] out = new int[list.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = list.get(i);
        }
        return out;
    }

    private static List<Section> parse(String text) {
        final List<Section> list = new ArrayList<>();
        if (text == null) {
            return list;
        }
        String version = null;
        StringBuilder body = new StringBuilder();
        for (String raw : text.replace("\uFEFF", "").replace("\r", "").split("\n")) {
            final String line = raw.trim();
            // заголовок версии: «## 1.3.2», «# 1.3.2», «## v1.3.2», «## Версия 1.3.2»
            if (line.matches("^#{1,2}(?!#).*")) {
                if (version != null) {
                    list.add(new Section(version, body.toString()));
                }
                version = normalize(line.replaceFirst("^#+", ""));
                body = new StringBuilder();
            } else if (version != null) {
                body.append(line).append('\n');
            }
        }
        if (version != null) {
            list.add(new Section(version, body.toString()));
        }
        return list;
    }

    /** «v1.3.2», «Версия 1.3.2», « 1.3.2 » → «1.3.2». */
    private static String normalize(String version) {
        if (version == null) {
            return "";
        }
        String v = version.trim();
        v = v.replaceFirst("(?iu)^(версия|version)\\s*", "");
        v = v.replaceFirst("^[vV](?=\\d)", "");
        return v.trim();
    }

    private static String read(String lang) {
        try (InputStream in = ApplicationLoader.applicationContext.getAssets()
                .open("changelog/" + lang + ".md")) {
            final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            final byte[] chunk = new byte[4096];
            int n;
            while ((n = in.read(chunk)) > 0) {
                buffer.write(chunk, 0, n);
            }
            return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return null;
        }
    }
}
