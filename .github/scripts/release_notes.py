"""Render GitHub release notes for Stable and Beta channels."""
import argparse
import re
from pathlib import Path

from revision_notes import collect_revision_history, curated_notes, fallback_notes


CHANGELOG_DIR = Path(__file__).resolve().parents[2] / "TMessagesProj/src/main/assets/changelog"
VERSION_HEADING = re.compile(r"## (?:v)?(\d+\.\d+\.\d+)(?: v\d+)?\s*$")
RELEASE_HEADING = re.compile(r"## (?:v)?\d+\.\d+\.\d+(?:-beta\.\d+| v\d+)?\s*$")
TAG_VERSION = re.compile(r"(\d+\.\d+\.\d+)(?:-beta\.(\d+))?")
STABLE_TAG = re.compile(r"v(\d+\.\d+\.\d+)")
FULL_SHA = re.compile(r"(?:[0-9a-fA-F]{40}|[0-9a-fA-F]{64})")
BETA_NOTES_MARKER = "<!-- materialless-beta-notes:v1 -->"


def version_key(value):
    return tuple(int(part) for part in value.lstrip("v").split("."))


def previous_stable_version(version_label, published_tags):
    """Return the greatest published stable version below this release."""
    target = version_key(version_label.split(maxsplit=1)[0])
    candidates = []
    for tag in published_tags:
        match = STABLE_TAG.fullmatch(tag.strip())
        if match and version_key(match[1]) < target:
            candidates.append(match[1])
    return max(candidates, key=version_key, default="")


def sections(path):
    result = []
    version = None
    body = []
    for line in path.read_text(encoding="utf-8-sig").splitlines():
        heading = line.strip()
        if RELEASE_HEADING.fullmatch(heading):
            if version is not None:
                result.append((version, "\n".join(body).strip()))
            match = VERSION_HEADING.fullmatch(heading)
            version = match.group(1) if match else None
            body = []
        elif version is not None:
            body.append(line)
    if version is not None:
        result.append((version, "\n".join(body).strip()))
    return result


def section_range(path, previous_version, target_version):
    selected = []
    for current, body in sections(path):
        if not body:
            continue
        if previous_version and version_key(current) <= version_key(previous_version):
            continue
        if version_key(current) > version_key(target_version):
            continue
        selected.append((current, body))
    selected.sort(key=lambda item: version_key(item[0]), reverse=True)
    return selected


def with_curated(entries, version, curated):
    if not curated:
        return entries
    replaced = False
    result = []
    for current, body in entries:
        if current == version:
            result.append((current, curated))
            replaced = True
        else:
            result.append((current, body))
    if not replaced:
        result.insert(0, (version, curated))
    result.sort(key=lambda item: version_key(item[0]), reverse=True)
    return result


def join_versions(entries):
    blocks = []
    for version, body in entries:
        if len(entries) > 1:
            blocks.append(f"### {version}\n\n{body}")
        else:
            blocks.append(body)
    return "\n\n".join(block for block in blocks if block)


def commit_records(commits):
    """Accept first-parent SHA<TAB>subject records and old plain-subject files."""
    records = []
    seen = set()
    for raw in commits:
        line = raw.rstrip("\r\n")
        sha, separator, subject = line.partition("\t")
        if separator and FULL_SHA.fullmatch(sha):
            sha = sha.lower()
            if sha in seen:
                continue
            seen.add(sha)
            records.append((sha, subject.strip() or f"Commit {sha[:7]}"))
        elif line.strip():
            # Without a supplied full SHA, do not attribute every old subject
            # to the release's HEAD or attempt to match text against history.
            records.append((None, line.strip()))
    return records


def joined_fallback(records, lang):
    return "\n\n".join(fallback_notes(subject, sha, lang) for sha, subject in records)


def bilingual(header, russian, english):
    # A subject or curated example may mention literal disclosure markup.
    # Only the outer generated block is a language delimiter.
    def escape_delimiters(value):
        return re.sub(r"</?(?:details|summary)\b[^>]*>",
                      lambda match: match.group().replace("<", "&lt;").replace(">", "&gt;"),
                      value, flags=re.IGNORECASE)

    return (f"{header}\n\n{escape_delimiters(russian)}\n\n<details>\n<summary>English</summary>\n\n"
            f"{escape_delimiters(english)}\n\n</details>")


def render_beta(version_label, commits):
    header = f"{BETA_NOTES_MARKER}\n## {version_label}"
    # Exact-tag, bilingual editorial notes take precedence. Never substitute
    # a stable entry or a neighboring Beta's notes for a missing translation.
    russian = curated_notes(version_label, "ru")
    english = curated_notes(version_label, "en")
    if russian and english:
        return bilingual(header, russian, english)

    records = commit_records(commits)
    if not records:
        return bilingual(header, "В этой сборке нет новых коммитов.", "No new commits in this build.")

    index = {}
    if any(sha is not None for sha, _ in records):
        _, index, _ = collect_revision_history()

    # Group only selected commits. A curated body describes a whole source
    # revision, so use it only if this range includes that revision's start.
    # Subsequent notes-only reuse must not replay already published content.
    groups = []
    by_label = {}
    for sha, subject in records:
        record = index.get(sha) if sha is not None else None
        label = record["label"] if record is not None else None
        if label is not None:
            if label not in by_label:
                group = {"label": label, "starts": False, "records": []}
                groups.append(group)
                by_label[label] = group
            group = by_label[label]
            group["starts"] = group["starts"] or record["starts_revision"]
        else:
            if not groups or groups[-1]["label"] is not None:
                groups.append({"label": None, "starts": False, "records": []})
            group = groups[-1]
        group["records"].append((sha, subject, record))

    bodies = {}
    for lang in ("ru", "en"):
        blocks = []
        for group in groups:
            label = group["label"]
            body = curated_notes(label, lang) if label is not None and group["starts"] else ""
            if not body:
                pieces = []
                for sha, subject, record in group["records"]:
                    delta = record["delta"].get(lang, "") if record is not None else ""
                    pieces.append(delta or fallback_notes(subject, sha, lang))
                body = "\n\n".join(pieces)
            if label is not None:
                body = f"### {label}\n\n{body}"
            blocks.append(body)
        bodies[lang] = "\n\n".join(blocks)
    return bilingual(header, bodies["ru"], bodies["en"])


def render(version_label, short_commit, commits, channel="stable", previous_version=""):
    if channel == "beta":
        return render_beta(version_label, commits)

    match = TAG_VERSION.match(version_label.split(maxsplit=1)[0])
    version = match.group(1) if match else version_label.split(maxsplit=1)[0].removeprefix("v")
    previous = previous_version.lstrip("v") if previous_version else ""
    if previous and version_key(previous) >= version_key(version):
        previous = ""

    curated_ru = curated_notes(version_label, "ru")
    curated_en = curated_notes(version_label, "en")
    entries_ru = with_curated(
        section_range(CHANGELOG_DIR / "ru.md", previous, version), version, curated_ru)
    entries_en = with_curated(
        section_range(CHANGELOG_DIR / "en.md", previous, version), version, curated_en)
    # Missing Russian sections should be visible for the same selected version
    # range, not silently leave only an older translated version in the body.
    russian_versions = {current for current, _ in entries_ru}
    entries_ru.extend((current, fallback_notes("", None, "ru")) for current, _ in entries_en
                      if current not in russian_versions)
    entries_ru.sort(key=lambda item: version_key(item[0]), reverse=True)
    russian = join_versions(entries_ru)
    english = join_versions(entries_en)
    heading = version_label if curated_ru or curated_en else version
    if english:
        # An absent Russian version section must not replace the primary body
        # with English. The English details remain available independently.
        russian = russian or fallback_notes("", short_commit, "ru")
        return bilingual(f"## Что нового в {heading}", russian, english)
    if russian:
        return f"## {heading}\n\n{russian}"
    records = commit_records(commits)
    if records:
        russian = joined_fallback(records, "ru")
        english = joined_fallback(records, "en")
    else:
        russian = fallback_notes("", short_commit, "ru")
        english = f"CI build {short_commit}"
    return bilingual(f"## Что нового в {heading}", russian, english)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("version_label")
    parser.add_argument("short_commit")
    parser.add_argument("--commits", type=Path)
    parser.add_argument("--channel", choices=("stable", "beta"), default="stable")
    history = parser.add_mutually_exclusive_group()
    history.add_argument("--previous-version", default="")
    history.add_argument("--published-stable-tags", type=Path,
                         help="File containing one published stable GitHub release tag per line")
    args = parser.parse_args()
    commits = args.commits.read_text(encoding="utf-8").splitlines() if args.commits else []
    previous = args.previous_version
    if args.channel == "stable" and args.published_stable_tags is not None:
        previous = previous_stable_version(
            args.version_label, args.published_stable_tags.read_text(encoding="utf-8").splitlines())
    print(render(args.version_label, args.short_commit, commits, args.channel, previous))


if __name__ == "__main__":
    main()
