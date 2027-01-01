"""Beta publication uses an exact first-parent commit delta."""
import importlib.util
from pathlib import Path
import shutil
import subprocess

import pytest
import yaml


ROOT = Path(__file__).resolve().parents[1]
SCRIPT = ROOT / ".github/scripts/beta_commit_range.py"


def load_range():
    spec = importlib.util.spec_from_file_location("beta_commit_range", SCRIPT)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


range_helper = load_range()


def git(repo, *args):
    return subprocess.run(
        ["git", *args], cwd=repo, check=True, capture_output=True,
        text=True, encoding="utf-8",
    ).stdout.strip()


def commit(repo, subject):
    git(repo, "commit", "--allow-empty", "-m", subject)
    return git(repo, "rev-parse", "HEAD")


def hashes(records):
    rows = [line.split("\t", 1) for line in records.splitlines()]
    assert all(len(row) == 2 and range_helper.FULL_SHA.fullmatch(row[0]) for row in rows)
    return [row[0] for row in rows]


@pytest.fixture
def history(tmp_path):
    if not shutil.which("git"):
        pytest.skip("Git required")
    repo = tmp_path / "synthetic-beta"
    repo.mkdir()
    git(repo, "init", "-q")
    git(repo, "symbolic-ref", "HEAD", "refs/heads/beta")
    git(repo, "config", "user.name", "Fixture")
    git(repo, "config", "user.email", "fixture@example.invalid")
    git(repo, "config", "commit.gpgsign", "false")
    git(repo, "config", "tag.gpgsign", "false")

    root = commit(repo, "Prior stable")
    git(repo, "tag", "v1.9.1", root)
    first = commit(repo, "Первая бета")
    git(repo, "tag", "1.9.2-beta.2", first)
    git(repo, "tag", "1.8.9-beta.7", first)
    second = commit(repo, "Second beta")

    # A merged side branch is an ancestor, but not a first-parent baseline.
    git(repo, "checkout", "-q", "-b", "side", first)
    side = commit(repo, "Side commit, not a separate beta revision")
    git(repo, "tag", "1.9.2-beta.11", side)
    git(repo, "tag", "7.0.0-beta.2", side)
    git(repo, "tag", "side-published", side)

    git(repo, "checkout", "-q", "beta")
    tenth = commit(repo, "Tenth beta")
    git(repo, "tag", "1.9.2-beta.10", tenth)
    # Duplicate legacy v-prefix tag for the same number on an older first parent.
    git(repo, "tag", "-a", "v1.9.2-beta.10", second, "-m", "annotated alias")
    git(repo, "merge", "--no-ff", "side", "-m", "Merge side development")
    merge = git(repo, "rev-parse", "HEAD")
    git(repo, "tag", "unpublished-draft", merge)
    head = commit(repo, "Latest beta change")
    git(repo, "tag", "1.9.2-beta.12", head)
    return repo, root, first, second, tenth, side, merge, head


def published(tag, time, draft=False):
    return {"tagName": tag, "publishedAt": time, "isDraft": draft}


def test_beta_range_numeric_order_first_parent_and_valid_empty(history):
    repo, root, first, second, tenth, side, merge, head = history
    baseline, records = range_helper.collect(range_helper.Git(repo), head, "1.9.2-beta.12")
    assert baseline == tenth  # not beta.2, annotated older alias or merged beta.11
    assert hashes(records) == [head, merge]
    assert side not in hashes(records)
    assert "Side commit, not a separate beta revision" not in records

    # A new release on the exact same commit has a valid empty delta. Do not
    # substitute an event range or re-list the already published HEAD commit.
    baseline, records = range_helper.collect(
        range_helper.Git(repo), head, "1.9.2-beta.13", push_before=root,
    )
    assert baseline == head
    assert records == ""


def test_published_metadata_skips_draft_or_unpublished_same_base_tags(history):
    repo, root, first, second, tenth, side, merge, head = history
    backend = range_helper.Git(repo)
    releases = [
        published("1.9.2-beta.11", "2026-12-25T13:00:00Z"),
        published("1.9.2-beta.10", "2026-12-25T12:00:00Z", draft=True),
        published("1.9.2-beta.2", "2026-12-25T11:00:00Z"),
    ]
    baseline, records = range_helper.collect(backend, head, "1.9.2-beta.12", releases)
    assert baseline == first  # newest on-lineage actually published beta
    assert hashes(records) == [head, merge, tenth, second]

    # Successful empty metadata and unavailable metadata have different meanings.
    baseline, records = range_helper.collect(backend, head, "1.9.2-beta.12", [], push_before=second)
    assert baseline == second
    assert hashes(records) == [head, merge, tenth]
    baseline, records = range_helper.collect(backend, head, "1.9.2-beta.12", None, push_before=second)
    assert baseline == tenth
    assert hashes(records) == [head, merge]

    # A previous published beta at the current commit is still an empty range.
    baseline, records = range_helper.collect(
        backend, head, "1.9.2-beta.13",
        [published("1.9.2-beta.12", "2026-12-25T15:00:00Z")],
        push_before=root,
    )
    assert baseline == head
    assert records == ""


def test_new_beta_base_uses_latest_published_first_parent(history):
    repo, root, first, second, tenth, side, merge, head = history
    releases = [
        published("side-published", "2026-12-25T13:00:00Z"),
        published("unpublished-draft", "2026-12-25T12:00:00Z", draft=True),
        published("nonexistent", "2026-12-25T11:30:00Z"),
        published("v1.9.1", "2026-12-25T11:00:00Z"),
        published("1.8.9-beta.7", "2026-12-25T10:00:00Z"),
    ]
    baseline, records = range_helper.collect(range_helper.Git(repo), head, "7.0.0-beta.3", releases)
    assert baseline == root
    assert hashes(records) == [head, merge, tenth, second, first]
    assert side not in hashes(records)

    # A same-base but off-chain beta must not sneak back through the published
    # fallback even though its commit is reachable via the merge.
    releases.insert(0, published("7.0.0-beta.2", "2026-12-25T14:00:00Z"))
    baseline, records = range_helper.collect(range_helper.Git(repo), head, "7.0.0-beta.3", releases)
    assert baseline == root
    assert hashes(records) == [head, merge, tenth, second, first]


def test_push_before_or_safe_head_only_without_baseline(history):
    repo, root, first, second, tenth, side, merge, head = history
    backend = range_helper.Git(repo)
    baseline, records = range_helper.collect(backend, head, "9.0.0-beta.1", push_before=second)
    assert baseline == second
    assert hashes(records) == [head, merge, tenth]
    for invalid in ("", "0" * 40, side, "HEAD", "d" * 40):
        baseline, records = range_helper.collect(backend, head, "9.0.0-beta.1", push_before=invalid)
        assert baseline is None
        assert hashes(records) == [head]

    with pytest.raises(ValueError):
        range_helper.collect(backend, "HEAD", "9.0.0-beta.1")
    with pytest.raises(ValueError):
        range_helper.collect(backend, head, "v9.0.0")


def test_workflow_uses_structured_beta_delta_but_preserves_stable_fallback():
    workflow = yaml.safe_load((ROOT / ".github/workflows/release.yml").read_text(encoding="utf-8"))
    step = next(s for s in workflow["jobs"]["publish"]["steps"] if s.get("name") == "Collect changes for release notes")
    script = step["run"]
    # Beta and stable collection are disjoint. Stable's old subject/text
    # fallbacks are never taken for an intentionally empty beta delta.
    beta, stable = script.split('else\n  PREV_TAG=""', maxsplit=1)
    assert "beta_commit_range.py" in beta
    assert "--head" in beta and "--release-tag" in beta
    assert "--published-releases" in beta and "--push-before" in beta
    assert 'PUBLISHED_ARGS=()' in beta
    assert 'if gh release list' in beta
    assert '"${PUBLISHED_ARGS[@]}"' in beta
    assert "git log -1" not in beta
    assert '[ ! -s "$CHANGELOG_FILE" ]' not in beta
    assert "beta_commit_range.py" not in stable
    assert "git log --format=%s" in stable
    assert "git log -1 --format=%s" in stable
    if shutil.which("bash"):
        subprocess.run(["bash", "-n"], input=script, text=True, check=True)
