package app.exteraless.updater;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Selects human-written release notes from the repository's versioned Markdown file. */
public final class ReleaseChangelog {
    private static final Pattern VERSION = Pattern.compile("(?<![\\d.])(\\d+)\\.(\\d+)\\.(\\d+)(?![\\d.])");
    private static final Pattern BETA = Pattern.compile("(?i)(\\d+\\.\\d+\\.\\d+)-beta\\.(\\d+)");
    private static final Pattern HEADING = Pattern.compile("^#{1,2}\\s+(?:(?:Версия|Version)\\s+)?[vV]?(\\d+\\.\\d+\\.\\d+(?:-beta\\.\\d+)?)\\s*#*\\s*$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern BETA_NOTES_MARKER = Pattern.compile("(?m)^[ \\t]*<!-- materialless-beta-notes:v1 -->[ \\t]*$");
    private static final Pattern RELEASE_DRAFT_MARKER = Pattern.compile(
            "(?m)^[ \\t]*<!-- materialless-release-tag:(?:v?\\d+\\.\\d+\\.\\d+-beta\\.\\d+|v\\d+\\.\\d+\\.\\d+|\\d+\\.\\d+\\.\\d+-v[1-9]\\d*) -->[ \\t]*\\z");
    private static final Pattern ENGLISH_DETAILS = Pattern.compile(
            "(?ims)^\\s*<details>\\s*<summary>\\s*English\\s*</summary>\\s*(.*?)\\s*</details>\\s*\\z");
    private static final Pattern ENGLISH_SUMMARY = Pattern.compile("(?i)<summary>\\s*English\\s*</summary>");
    private static final Pattern MARKDOWN_HEADING = Pattern.compile("^#{1,6}(?:\\s+.*)?$");
    private static final Pattern REVISION_HEAD = Pattern.compile(
            "(?m)^[ \\t]*<!-- materialless-revision-head: (\\d+\\.\\d+\\.\\d+) v(\\d+) -->[ \\t]*$");

    private static final Pattern BETA_HEAD = Pattern.compile(
            "(?m)^[ \\t]*<!-- materialless-beta-head: (\\d+\\.\\d+\\.\\d+)-beta\\.(\\d+) -->[ \\t]*$");

    private ReleaseChangelog() {
    }

    /** Cached assets are readable only in the locale in which they were fetched. */
    public static String matchingLocale(String text, String loadedLanguage, String currentLanguage) {
        return currentLanguage != null && currentLanguage.equals(loadedLanguage) ? text : null;
    }

    /** Extract a single language before the Markdown renderer sees the release body. */
    public static String localizedReleaseBody(String markdown, boolean russian) {
        if (markdown == null) return "";
        String text = markdown.replace("\uFEFF", "").replace("\r", "").trim();
        // The workflow retains this draft identity comment on publication. Only
        // remove an exact final workflow marker, never unrelated trailing content.
        text = RELEASE_DRAFT_MARKER.matcher(text).replaceFirst("").trim();
        boolean betaNotes = BETA_NOTES_MARKER.matcher(text).find();
        text = BETA_NOTES_MARKER.matcher(text).replaceAll("").trim();
        Matcher english = ENGLISH_DETAILS.matcher(text);
        if (english.find()) {
            String ru = text.substring(0, english.start()).trim();
            String en = english.group(1).trim();
            if (russian) return hasNoteContent(ru) ? ru : "";
            if (!hasNoteContent(en)) return "";
            // The new beta format uses a neutral release label instead of a Russian heading.
            String first = ru.split("\n", 2)[0].trim();
            return betaNotes && HEADING.matcher(first).matches() ? first + "\n\n" + en : en;
        }
        // An English disclosure that is not the expected complete final block is not safe to split.
        if (ENGLISH_SUMMARY.matcher(text).find() || !hasNoteContent(text)) return "";
        if (betaNotes) return russian ? text : "";
        // Legacy releases did not tag language. Never silently display an English-only
        // or mixed development subject in the Russian UI; retain clearly Russian prose.
        return !russian || clearlyRussian(text) ? text : "";
    }

    private static boolean hasNoteContent(String text) {
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (!line.isEmpty() && !MARKDOWN_HEADING.matcher(line).matches() && !line.startsWith("<!--")) {
                return true;
            }
        }
        return false;
    }

    private static boolean clearlyRussian(String text) {
        boolean found = false;
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty() || HEADING.matcher(line).matches()) continue;
            for (int i = 0; i < line.length();) {
                int cp = line.codePointAt(i);
                i += Character.charCount(cp);
                if (!Character.isLetter(cp)) continue;
                // Russian alphabet and Cyrillic supplement, without new Android UnicodeScript APIs.
                // Russian-led subjects may contain technical English names, never English-led subjects.
                if (cp < 0x0400 || cp > 0x052f) return false;
                found = true;
                break;
            }
        }
        return found;
    }

    public static String collect(String markdown, String installed, String target) {
        final int[] current = version(installed);
        final int[] latest = version(target);
        if (markdown == null || latest == null || current != null && compare(current, latest) > 0) {
            return "";
        }
        final List<Section> sections = new ArrayList<>();
        Section section = null;
        String fence = null;
        for (String raw : markdown.replace("\uFEFF", "").replace("\r", "").split("\n")) {
            final String line = raw.trim();
            final boolean codeFence = line.startsWith("```") || line.startsWith("~~~");
            if (codeFence) {
                final String marker = line.substring(0, 3);
                if (fence == null) {
                    fence = marker;
                } else if (fence.equals(marker)) {
                    fence = null;
                }
            }
            final Matcher heading = HEADING.matcher(line);
            if (!codeFence && fence == null && heading.matches() && version(heading.group(1)) != null) {
                section = new Section(heading.group(1));
                sections.add(section);
            } else if (section != null) {
                section.body.append(raw).append('\n');
            }
        }
        sections.sort((a, b) -> compare(b.version, a.version));
        final StringBuilder result = new StringBuilder();
        final boolean sameVersion = current != null && compare(current, latest) == 0;
        for (Section entry : sections) {
            if (compare(entry.version, latest) > 0
                    || current != null && (sameVersion ? compare(entry.version, latest) != 0 : compare(entry.version, current) <= 0)) {
                continue;
            }
            final String body = entry.body.toString().trim();
            if (body.isEmpty()) {
                continue;
            }
            if (result.length() > 0) {
                result.append("\n\n");
            }
            result.append("## ").append(entry.name).append('\n').append(body);
        }
        return result.toString();
    }

    private static final Pattern REVISION = Pattern.compile("^##\\s+(\\d+\\.\\d+\\.\\d+(?:-beta\\.\\d+)?)\\s+v(\\d+)\\s*$");

    public static final class Revision {
        public final String base, label, body;
        public final int number;

        private Revision(String base, int number, String body) {
            this(base, number, body, false);
        }

        private Revision(String base, int number, String body, boolean beta) {
            this.base = base;
            this.number = number;
            this.label = base + (beta ? "-beta." : " v") + number;
            this.body = body;
        }
    }

    public static List<Revision> revisions(String markdown) {
        List<Revision> result = new ArrayList<>();
        if (markdown == null) return result;
        Matcher betaHead = BETA_HEAD.matcher(markdown.replace("\r", ""));
        String betaBase = betaHead.find() ? betaHead.group(1) : null;
        String base = null;
        int number = 0;
        StringBuilder body = new StringBuilder();
        for (String line : markdown.replace("\r", "").split("\n")) {
            Matcher heading = REVISION.matcher(line.trim());
            if (heading.matches()) {
                if (base != null) result.add(new Revision(base, number, body.toString().trim(), base.equals(betaBase)));
                base = null;
                body.setLength(0);
                try {
                    number = Integer.parseInt(heading.group(2));
                    if (number > 0 && version(heading.group(1)) != null) base = heading.group(1);
                } catch (NumberFormatException ignored) {
                    // Invalid revision headings cannot make the rest of the archive unavailable.
                }
            } else if (base != null) {
                body.append(line).append('\n');
            }
        }
        if (base != null) result.add(new Revision(base, number, body.toString().trim(), base.equals(betaBase)));
        result.sort((a, b) -> {
            int order = compare(version(b.base), version(a.base));
            return order != 0 ? order : Integer.compare(b.number, a.number);
        });
        return result;
    }

    /** New revision assets declare the actual source revision, independent of the beta release tag. */
    private static Revision revisionHead(String markdown) {
        if (markdown == null) return null;
        Matcher matcher = REVISION_HEAD.matcher(markdown.replace("\uFEFF", "").replace("\r", ""));
        if (!matcher.find()) return null;
        try {
            int number = Integer.parseInt(matcher.group(2));
            if (number > 0 && version(matcher.group(1)) != null) {
                return new Revision(matcher.group(1), number, "");
            }
        } catch (NumberFormatException ignored) {
        }
        return null;
    }

    public static List<Revision> revisionsForRelease(String markdown, String release) {
        List<Revision> result = revisions(markdown);
        Revision head = isBeta(release) ? revisionHead(markdown) : null;
        String sourceBase = head == null ? base(release) : head.base;
        result.removeIf(entry -> !entry.base.equals(sourceBase) || entry.body.isEmpty()
                || head != null && entry.number > head.number
                || isBeta(entry.label) && (!isBeta(release) || entry.number > betaNumber(release)));
        return result;
    }

    public static boolean hasRevision(String markdown, String sourceBase, int number) {
        for (Revision entry : revisions(markdown)) {
            if (entry.base.equals(sourceBase) && entry.number == number && !entry.body.isEmpty()) return true;
        }
        return false;
    }

    public static boolean isBeta(String version) {
        return version != null && BETA.matcher(version).find();
    }

    public static int betaNumber(String version) {
        if (version == null) return 0;
        Matcher matcher = BETA.matcher(version);
        if (!matcher.find()) return 0;
        try {
            return Integer.parseInt(matcher.group(2));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static String base(String label) {
        if (label == null) return "";
        int suffix = label.indexOf(" v");
        String value = suffix < 0 ? label : label.substring(0, suffix);
        Matcher beta = BETA.matcher(value);
        if (beta.find()) value = beta.group(1);
        return value;
    }

    private static int[] version(String text) {
        if (text == null) {
            return null;
        }
        final Matcher matcher = VERSION.matcher(text);
        if (!matcher.find()) {
            return null;
        }
        try {
            return new int[]{Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)), Integer.parseInt(matcher.group(3))};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int compare(int[] a, int[] b) {
        for (int i = 0; i < 3; i++) {
            final int order = Integer.compare(a[i], b[i]);
            if (order != 0) {
                return order;
            }
        }
        return 0;
    }

    private static final class Section {
        final String name;
        final int[] version;
        final StringBuilder body = new StringBuilder();

        Section(String name) {
            this.name = name;
            this.version = version(name);
        }
    }
}
