import app.exteraless.updater.ReleaseChangelog;

public class ReleaseChangelogTest {
    private static void expect(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        String markdown = "\uFEFF## 1.7.10\r\n**Исправлено**\r\n- Newest fix\r\n\r\n"
                + "## v1.7.4\n**Исправлено**\n- Layout fix\n- Keep **formatting**\n\n"
                + "## 1.7.3\n- Previous fix\n\n## 1.7.1\n- Already installed\n";
        String notes = ReleaseChangelog.collect(markdown, "1.7.1", "v1.7.4-ci123");
        expect(notes.contains("Layout fix") && notes.contains("Previous fix"), "include every update since the installed version");
        expect(!notes.contains("Newest fix") && !notes.contains("Already installed"), "exclude future and installed versions");
        expect(notes.indexOf("1.7.4") < notes.indexOf("1.7.3"), "newest notes first");
        expect(notes.contains("**formatting**"), "preserve Markdown for rendering");
        String same = ReleaseChangelog.collect(markdown, "1.7.4", "1.7.4");
        expect(same.contains("Layout fix") && !same.contains("Previous fix"), "CI rebuilds of the same version still have notes");
        expect(ReleaseChangelog.collect(markdown, "1.7.9", "1.7.10").contains("Newest fix"), "numeric version comparison");
        expect(ReleaseChangelog.collect(null, "1.7.3", "1.7.4").isEmpty(), "missing file falls back to release notes");
        expect(ReleaseChangelog.collect("# Changelog\nNo versions", "1.7.3", "1.7.4").isEmpty(), "non-version headings are ignored");
        expect(ReleaseChangelog.collect("## 1.7.4\n```\n## 99.0.0\n```\n- Real fix", "1.7.3", "1.7.4").contains("Real fix"), "code fences do not start new releases");
        expect(ReleaseChangelog.collect(markdown, "1.7.10", "1.7.4").isEmpty(), "a downgrade is not described as a new update");
        expect(ReleaseChangelog.collect("## 999999999999999999.0.0\n- Invalid\n## 1.7.4\n- Real fix", "1.7.3", "1.7.4").contains("Real fix"), "invalid version numbers cannot break update checks");
        var revisions = ReleaseChangelog.revisions("## 1.8.2 v2\n- Second\n## 1.8.3 v1\n- New base\n"
                + "## 1.8.2 v10\n- Tenth\n## 1.8.2 v1\n- First\n");
        expect(revisions.size() == 4, "parse every recorded revision");
        expect(revisions.get(0).label.equals("1.8.3 v1"), "newest base first");
        expect(revisions.get(1).number == 10 && revisions.get(1).body.equals("- Tenth"), "sort revisions numerically and keep distinct notes");
        expect(revisions.get(3).body.equals("- First"), "later revision notes do not replace earlier notes");
        expect(ReleaseChangelog.base("1.8.2 v10").equals("1.8.2"), "revision selector base label");
        expect(ReleaseChangelog.isBeta("1.9.1-beta.2") && !ReleaseChangelog.isBeta("1.9.1"), "beta version detection");
        expect(ReleaseChangelog.betaNumber("1.9.1-beta.12") == 12, "beta number parsing");
        expect(ReleaseChangelog.base("1.9.1-beta.2").equals("1.9.1"), "beta base label");
        expect(ReleaseChangelog.base("1.9.1-beta.2 v3").equals("1.9.1"), "beta revision base label");
        expect(ReleaseChangelog.collect("## 1.9.1-beta.1\n- Beta fix", "1.9.0", "1.9.1-beta.1").contains("Beta fix"),
                "beta changelog sections");
        // A public beta label is not the base used to number source revisions.
        String betaBody = "<!-- materialless-beta-notes:v1 -->\n## 1.9.2-beta.2\n\n- Добавлен экран первого запуска.\n\n"
                + "<details>\n<summary>English</summary>\n\n- Added first-launch setup.\n\n</details>";
        String russian = ReleaseChangelog.localizedReleaseBody(betaBody, true);
        String english = ReleaseChangelog.localizedReleaseBody(betaBody, false);
        expect(russian.contains("Добавлен экран") && !russian.contains("Added first-launch")
                && !russian.contains("<!--") && !russian.contains("<details>"), "beta body selects only Russian prose");
        expect(english.contains("Added first-launch") && english.startsWith("## 1.9.2-beta.2")
                && !english.contains("Добавлен") && !english.contains("<summary>"), "beta body selects English, retaining neutral release heading");
        String publishedBeta = betaBody + "\r\n\r\n<!-- materialless-release-tag:1.9.2-beta.2 -->\r\n";
        expect(ReleaseChangelog.localizedReleaseBody(publishedBeta, true).equals(russian)
                && ReleaseChangelog.localizedReleaseBody(publishedBeta, false).equals(english),
                "the marker retained after publishing a reviewed beta draft must not hide the notes");
        expect(ReleaseChangelog.localizedReleaseBody(publishedBeta + "Unexpected suffix", true).isEmpty(),
                "a non-terminal release marker does not excuse unexpected trailing content");
        expect(ReleaseChangelog.localizedReleaseBody(betaBody + "\n<!-- materialless-release-tag:unknown -->", false).isEmpty(),
                "unrecognized release metadata does not excuse trailing content");
        String prior = "## 1.9.2-beta.1\n- Fix Select Range button";
        expect(ReleaseChangelog.localizedReleaseBody(prior, true).isEmpty(), "untranslated old beta never leaks English subject on Russian screen");
        expect(ReleaseChangelog.localizedReleaseBody(prior, false).equals(prior), "old English beta remains readable in English");
        String priorRussian = "## 1.9.2-beta.1\n- Исправлена кнопка выбора диапазона.";
        expect(ReleaseChangelog.localizedReleaseBody(priorRussian, true).equals(priorRussian), "clearly Russian old beta remains readable");
        expect(ReleaseChangelog.localizedReleaseBody("## 1.9.2-beta.1\n- Fix menu (исправление)", true).isEmpty(),
                "one Russian word does not make an English subject localized");
        expect(ReleaseChangelog.localizedReleaseBody("## 1.9.2-beta.1\n- Исправление меню\n- Fix English title", true).isEmpty(),
                "mixed unstructured body does not leak English titles");
        String stableBody = "## Что нового в 1.9.1\n\n- Исправлено оформление.\n\n"
                + "<details><summary>English</summary>\n\n- Fixed appearance.\n\n</details>";
        String stableRu = ReleaseChangelog.localizedReleaseBody(stableBody, true);
        String stableEn = ReleaseChangelog.localizedReleaseBody(stableBody, false);
        expect(stableRu.contains("Исправлено") && !stableRu.contains("Fixed") && !stableRu.contains("<details>"),
                "stable fallback uses only Russian block without markup");
        expect(stableEn.equals("- Fixed appearance."), "stable fallback uses only English block");
        for (String tag : new String[]{"v1.9.1", "1.9.1-v2"}) {
            String publishedStable = stableBody + "\n\n<!-- materialless-release-tag:" + tag + " -->\n";
            expect(ReleaseChangelog.localizedReleaseBody(publishedStable, true).equals(stableRu)
                    && ReleaseChangelog.localizedReleaseBody(publishedStable, false).equals(stableEn),
                    "published Stable tag marker must not hide the notes: " + tag);
        }
        expect(ReleaseChangelog.localizedReleaseBody("## Что нового в 1.9.1", true).isEmpty(),
                "untranslated Russian heading alone is not a description");
        expect(ReleaseChangelog.localizedReleaseBody("## What is new in 1.9.1", false).isEmpty(),
                "English heading alone is not a description");
        expect(ReleaseChangelog.localizedReleaseBody(stableBody + "\nUnexpected suffix", true).isEmpty()
                && ReleaseChangelog.localizedReleaseBody(stableBody + "\nUnexpected suffix", false).isEmpty(),
                "do not split a disclosure with trailing non-note content");
        String technicalRu = "## 1.9.2-beta.1\n- Обновлены Material Design Components.";
        expect(ReleaseChangelog.localizedReleaseBody(technicalRu, true).equals(technicalRu),
                "Russian-led subject retains technical English names");
        expect(ReleaseChangelog.localizedReleaseBody("<!-- materialless-beta-notes:v1 -->\n## 1.9.2-beta.2", true).isEmpty(),
                "a release label alone is not a localized description");
        expect(ReleaseChangelog.localizedReleaseBody("<!-- materialless-beta-notes:v1 -->\n## 1.9.2-beta.2\n- Новый экран", false).isEmpty(),
                "missing marked English block does not substitute Russian text");

        String sourceHistory = "<!-- materialless-revision-head: 1.9.0 v11 -->\n"
                + "## 1.9.2 v1\n- Future or alternate source\n"
                + "## 1.9.0 v12\n- After selected revision\n"
                + "## 1.9.0 v11\n- Current source\n## 1.9.0 v10\n- Previous source\n"
                + "## 1.8.9 v2\n- Older base\n";
        var betaRevisions = ReleaseChangelog.revisionsForRelease(sourceHistory, "1.9.2-beta.2");
        expect(betaRevisions.size() == 2 && betaRevisions.get(0).label.equals("1.9.0 v11")
                && betaRevisions.get(1).label.equals("1.9.0 v10"), "beta chips use explicit source revision and cutoff");
        var stableRevisions = ReleaseChangelog.revisionsForRelease(sourceHistory, "1.9.2 v1");
        expect(stableRevisions.size() == 1 && stableRevisions.get(0).label.equals("1.9.2 v1"),
                "stable revision selection retains matching public version");
        expect(ReleaseChangelog.hasRevision(sourceHistory, "1.9.0", 11)
                && !ReleaseChangelog.hasRevision(sourceHistory, "1.9.0", 9),
                "current localized source history is available independently of beta tag");
        expect(!ReleaseChangelog.hasRevision("## 1.9.0 v11\n", "1.9.0", 11),
                "empty revision is not a usable update description");
        String publicBetaHistory = "<!-- materialless-revision-head: 1.9.4 v14 -->\n"
                + "<!-- materialless-beta-head: 1.9.4-beta.14 -->\n"
                + "## 1.9.4 v14\n- Real Beta 14\n## 1.9.4 v13\n- Real Beta 13\n"
                + "## 1.9.3 v16\n- Older Stable history\n";
        var numberedBeta = ReleaseChangelog.revisionsForRelease(publicBetaHistory, "1.9.4-beta.14");
        expect(numberedBeta.size() == 2 && numberedBeta.get(0).label.equals("1.9.4-beta.14")
                && numberedBeta.get(1).label.equals("1.9.4-beta.13"), "Public Beta tags label the actual notes");
        expect(ReleaseChangelog.revisionsForRelease(publicBetaHistory, "1.9.4-beta.13").size() == 1,
                "Do not expose a newer Beta in an older release");
        expect(ReleaseChangelog.revisions(publicBetaHistory).get(2).label.equals("1.9.3 v16"),
                "Older Stable revision remains unchanged");
        expect(ReleaseChangelog.matchingLocale("Old English notes", "en", "ru") == null,
                "locale change does not expose a cached English description in Russian");
        expect(ReleaseChangelog.matchingLocale("Старое описание", "ru", "en") == null,
                "locale change does not expose a cached Russian description in English");
        expect(ReleaseChangelog.matchingLocale("Новый экран", "ru", "ru").equals("Новый экран"),
                "matching localized asset is preserved");
        System.out.println("Release changelog: all checks passed");
    }
}
