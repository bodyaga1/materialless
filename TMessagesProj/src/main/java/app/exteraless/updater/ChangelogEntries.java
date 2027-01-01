package app.exteraless.updater;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.List;
import java.util.Locale;

/** Turns the existing bilingual Markdown into sections without discarding untitled notes. */
final class ChangelogEntries {
    static final class Section {
        final String title;
        String version = "";
        final List<Entry> entries = new ArrayList<>();

        Section(String title) { this.title = title; }

        int kind() {
            String lower = title.toLowerCase(Locale.ROOT);
            if (lower.startsWith("исправ") || lower.startsWith("fix")) return 2;
            if (lower.startsWith("добав") || lower.startsWith("нов") || lower.startsWith("add") || lower.startsWith("new")) return 0;
            return 1;
        }
    }

    static final class Entry {
        final String title;
        String body;

        Entry(String line) {
            int end = line.startsWith("**") ? line.indexOf("**", 2) : -1;
            int colon = line.indexOf(": ");
            if (end > 2) {
                title = line.substring(2, end);
                body = line.substring(end + 2).replaceFirst("^\\s*[:—–-]?\\s*", "");
            } else if (colon > 0 && colon <= 42 && !line.substring(0, colon).matches(".*[\\[(`*].*")) {
                title = line.substring(0, colon);
                body = line.substring(colon + 2);
            } else {
                title = "";
                body = line;
            }
        }
    }

    static List<Section> parse(String notes) {
        List<Section> sections = new ArrayList<>();
        Section group = new Section("");
        String version = "";
        for (String raw : (notes == null ? "" : notes).split("\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("## ") || line.startsWith("# ")) {
                version = line.substring(line.indexOf(' ') + 1).trim();
                group = new Section("");
                continue;
            }
            if (line.matches("\\*\\*[^*]+\\*\\*") || line.startsWith("### ")) {
                group = new Section(line.startsWith("#") ? line.substring(4).trim() : line.substring(2, line.length() - 2));
                continue;
            }
            boolean bullet = line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ");
            if (group.entries.isEmpty()) {
                group.version = version;
                version = "";
                sections.add(group);
            }
            if (bullet || group.entries.isEmpty()) group.entries.add(new Entry(bullet ? line.substring(2).trim() : line));
            else group.entries.get(group.entries.size() - 1).body += "\n" + line;
        }
        return sections;
    }

    /** Merge unique editorial entries, retaining their category and full text. */
    static String cumulative(List<String> notes, boolean editorialOnly) {
        Map<String, List<Entry>> groups = new LinkedHashMap<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String document : notes) {
            for (Section section : parse(document)) {
                if (editorialOnly && (section.title.equals("Изменения в сборке") || section.title.equals("Build changes"))) continue;
                for (Entry entry : section.entries) {
                    if (!seen.add(entry.title + "\n" + entry.body)) continue;
                    groups.computeIfAbsent(section.title, key -> new ArrayList<>()).add(entry);
                }
            }
        }
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, List<Entry>> group : groups.entrySet()) {
            if (text.length() > 0) text.append("\n");
            if (!group.getKey().isEmpty()) text.append("**").append(group.getKey()).append("**\n");
            for (Entry entry : group.getValue()) {
                text.append("- ");
                if (!entry.title.isEmpty()) text.append("**").append(entry.title).append("** ");
                text.append(entry.body).append('\n');
            }
        }
        return text.toString().trim();
    }

    static String more(int n, boolean ru) {
        return ru ? "Ещё " + quantity(n, true) : n + (n == 1 ? " more change" : " more changes");
    }

    private static String quantity(int n, boolean ru) {
        if (!ru) return n + (n == 1 ? " change" : " changes");
        int last = n % 10;
        String noun = n % 100 >= 11 && n % 100 <= 14 ? "изменений" : last == 1 ? "изменение" : last >= 2 && last <= 4 ? "изменения" : "изменений";
        return n + " " + noun;
    }

    static String changeCount(String notes, boolean ru) {
        int count = 0;
        if (notes != null && !notes.trim().equals("Список изменений пуст.") && !notes.trim().equals("The changelog is empty.")) {
            for (Section group : parse(notes)) count += group.entries.size();
        }
        return quantity(count, ru);
    }

    // Dates of version bumps in the repository. Older notes without a date show just the version.
    static String date(String version, boolean ru) {
        int day;
        // The published Stable 1.9.4 v1 is dated December 30, 2026.
        // Do not attribute that date to its beta builds or future revisions.
        if ("1.9.4 v1".equals(version)) return ru ? "30 декабря" : "December 30";
        switch (ReleaseChangelog.base(version)) {
            case "1.7.7": day = 15; break;
            case "1.7.6": case "1.7.5": case "1.7.4": day = 14; break;
            case "1.7.3": case "1.7.1": case "1.7.0": day = 13; break;
            case "1.6.9": case "1.6.8": case "1.6.7": case "1.6.6": case "1.6.5": day = 12; break;
            case "1.6.3": case "1.6.2": case "1.5.9": day = 11; break;
            default: return "";
        }
        return ru ? day + " декабря" : "December " + day;
    }
}
