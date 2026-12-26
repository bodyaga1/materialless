"""Collect only the commit delta for a beta release, without mutating Git."""
from __future__ import annotations

import argparse
from datetime import datetime
import json
from pathlib import Path
import re
import subprocess
import sys


ROOT = Path(__file__).resolve().parents[2]
FULL_SHA = re.compile(r"(?:[0-9a-f]{40}|[0-9a-f]{64})")
BETA_TAG = re.compile(r"^v?(\d+\.\d+\.\d+)-beta\.(\d+)$")


class Git:
    def __init__(self, repo):
        self.repo = repo

    def _run(self, *args, check=True):
        return subprocess.run(
            ["git", *args], cwd=self.repo, capture_output=True,
            text=True, encoding="utf-8", errors="replace", check=check,
        )

    def commit(self, sha):
        # Resolve only full object IDs, not user-controlled revision expressions.
        if not isinstance(sha, str) or not FULL_SHA.fullmatch(sha) or not int(sha, 16):
            return None
        result = self._run("rev-parse", "--verify", sha + "^{commit}", check=False)
        if result.returncode:
            return None
        value = result.stdout.strip()
        return value if FULL_SHA.fullmatch(value) else None

    def tag_commit(self, tag):
        if not isinstance(tag, str) or not tag:
            return None
        ref = "refs/tags/" + tag
        if self._run("check-ref-format", ref, check=False).returncode:
            return None
        result = self._run("show-ref", "--verify", "--hash", ref, check=False)
        if result.returncode:
            return None
        return self.commit(result.stdout.strip())

    def tags(self):
        return self._run("tag", "--list").stdout.splitlines()

    def first_parents(self, head):
        return self._run("rev-list", "--first-parent", head).stdout.splitlines()

    def range_records(self, base, head):
        # Match the first-parent revision index. Merged changes are represented
        # by their merge commit, not duplicated side history.
        # A valid empty range must remain empty.
        return self._run("log", "--first-parent", "--format=%H%x09%s", f"{base}..{head}").stdout

    def head_record(self, head):
        return self._run("show", "-s", "--format=%H%x09%s", head).stdout


def _published_order(releases):
    """Newest actual published release first; ignore drafts/unpublished entries."""
    dated = []
    for item in releases:
        if not isinstance(item, dict) or item.get("isDraft") is not False:
            continue
        tag, raw = item.get("tagName"), item.get("publishedAt")
        if not isinstance(tag, str) or not isinstance(raw, str):
            continue
        try:
            published = datetime.fromisoformat(raw.replace("Z", "+00:00"))
        except ValueError:
            continue
        if published.tzinfo is None:
            continue
        dated.append((published, tag))
    return [tag for _, tag in sorted(dated, reverse=True)]


def collect(git, head, release_tag, published_releases=None, push_before=""):
    """Return (selected base commit or None, exact beta commit-record text)."""
    if git.commit(head) != head:
        raise ValueError("Beta HEAD must be an existing full commit SHA")
    current = BETA_TAG.fullmatch(release_tag)
    if current is None:
        raise ValueError("Expected a beta release tag")
    version, number = current.group(1), int(current.group(2))

    # A previous beta from a merged side branch must not truncate the delta of
    # this branch's own beta lineage. Use only its first-parent chain.
    positions = {sha: index for index, sha in enumerate(git.first_parents(head))}
    # None means the published list was unavailable. A successfully fetched
    # empty list is different: there is no known published baseline tag.
    published_tags = None if published_releases is None else _published_order(published_releases)
    published_set = None if published_tags is None else set(published_tags)
    same_base = []
    for tag in git.tags():
        match = BETA_TAG.fullmatch(tag)
        if not match or match.group(1) != version or int(match.group(2)) >= number:
            continue
        if published_set is not None and tag not in published_set:
            continue
        commit = git.tag_commit(tag)
        if commit in positions:
            # Highest prior beta number, then closest first parent for old
            # repositories which have both v-prefixed and unprefixed aliases.
            same_base.append((int(match.group(2)), -positions[commit], tag, commit))
    if same_base:
        base = max(same_base)[3]
        return base, git.range_records(base, head)

    # First beta in a base: choose a previous published release, but never a
    # off-first-parent tag (including same-base tags discarded above).
    for tag in published_tags or ():
        if tag == release_tag:
            continue
        match = BETA_TAG.fullmatch(tag)
        if match and match.group(1) == version:
            continue
        commit = git.tag_commit(tag)
        if commit in positions:
            return commit, git.range_records(commit, head)

    # Push-event before is useful when there is no suitable published baseline.
    # A missing/zero/off-first-parent SHA must not cause a full-history dump.
    before = git.commit(push_before)
    if before and before == push_before and before in positions:
        return before, git.range_records(before, head)

    return None, git.head_record(head)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--head", required=True)
    parser.add_argument("--release-tag", required=True)
    parser.add_argument("--published-releases", type=Path)
    parser.add_argument("--push-before", default="")
    args = parser.parse_args()
    published = None
    if args.published_releases is not None:
        published = json.loads(args.published_releases.read_text(encoding="utf-8"))
        if not isinstance(published, list):
            raise ValueError("Published releases must be a JSON array")
    base, rows = collect(Git(ROOT), args.head, args.release_tag, published, args.push_before)
    print(f"Beta range: {base + '..' if base else 'HEAD only: '}{args.head}", file=sys.stderr)
    sys.stdout.write(rows)


if __name__ == "__main__":
    main()
