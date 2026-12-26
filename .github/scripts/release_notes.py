"""Render GitHub release notes for Stable and Beta channels."""
import argparse
import re
from pathlib import Path

from revision_notes import curated_notes


CHANGELOG_DIR = Path(__file__).resolve().parents[2] / "TMessagesProj/src/main/assets/changelog"
VERSION_HEADING = re.compile(r"## (?:v)?(\d+\.\d+\.\d+)(?: v\d+)?\s*$")
TAG_VERSION = re.compile(r"(\d+\.\d+\.\d+)(?:-beta\.(\d+))?")
STABLE_TAG = re.compile(r"v(\d+\.\d+\.\d+)")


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
        match = VERSION_HEADING.fullmatch(line.strip())
        if match:
            if version is not None:
                result.append((version, "\n".join(body).strip()))
            version = match.group(1)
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


def render(version_label, short_commit, commits, channel="stable", previous_version=""):
    if channel == "beta":
        # Curated notes belong to an exact Beta tag, never the Stable base or a nearby Beta.
        russian = curated_notes(version_label, "ru")
        english = curated_notes(version_label, "en")
        if russian and english:
            return f"## {version_label}\n\n{russian}\n\n<details>\n<summary>English</summary>\n\n{english}\n\n</details>"
        entries = [f"- {line.strip()}" for line in commits if line.strip()]
        body = "\n".join(entries) or f"CI build {short_commit}"
        return f"## {version_label}\n\n{body}"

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
    russian = join_versions(entries_ru)
    english = join_versions(entries_en)
    heading = version_label if curated_ru or curated_en else version
    if russian and english:
        return f"## Что нового в {heading}\n\n{russian}\n\n<details>\n<summary>English</summary>\n\n{english}\n\n</details>"
    if russian or english:
        return f"## {heading}\n\n{russian or english}"
    changes = [f"- {line.strip()}" for line in commits if line.strip()]
    return "\n".join(changes) or f"CI build {short_commit}"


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
