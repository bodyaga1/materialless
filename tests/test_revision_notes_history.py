"""Exercise the revision archive generator against small, real Git histories."""
import importlib.util
import re
import subprocess
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SPEC = importlib.util.spec_from_file_location(
    "revision_notes_history_test", ROOT / ".github/scripts/revision_notes.py"
)
revision_notes = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(revision_notes)


def _git(repo, *args):
    return subprocess.check_output(
        ["git", "-C", str(repo), *args], text=True, encoding="utf-8"
    ).strip()


def _commit(repo, subject, *, reuse=False):
    _git(repo, "add", ".")
    args = ["commit", "-q", "--no-gpg-sign", "--allow-empty", "-m", subject]
    if reuse:
        args += ["-m", "Release-Revision: reuse"]
    _git(repo, *args)
    return _git(repo, "rev-parse", "HEAD")


def _history(repo):
    repo.mkdir()
    _git(repo, "init", "-q")
    _git(repo, "config", "user.name", "Revision test")
    _git(repo, "config", "user.email", "test@example.invalid")
    _git(repo, "config", "core.hooksPath", str(repo / "missing-hooks"))
    build = repo / "TMessagesProj/build.gradle"
    build.parent.mkdir(parents=True)
    build.write_text("def appVersionName = '1.9.0'\n", encoding="utf-8")
    assets = repo / "TMessagesProj/src/main/assets/changelog"
    assets.mkdir(parents=True)
    (assets / "ru.md").write_text("## 1.9.0\n- Первая сборка\n", encoding="utf-8")
    (assets / "en.md").write_text("## 1.9.0\n- First build\n", encoding="utf-8")
    _commit(repo, "Initial version")
    return assets


def _read_archive(path):
    sections = {}
    current = None
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.startswith("## "):
            current = line[3:]
            assert current not in sections
            sections[current] = []
        elif current is not None:
            sections[current].append(line)
    return {heading: "\n".join(body).strip() for heading, body in sections.items()}


def _generate(repo, out, monkeypatch, curated):
    monkeypatch.setattr(revision_notes, "ROOT", repo)
    monkeypatch.setattr(revision_notes, "CURATED_DIR", curated)
    revision_notes.generate(out)
    return tuple(_read_archive(out / f"revisions-{lang}.md") for lang in ("ru", "en"))


def test_uncurated_fallback_is_localized_without_losing_russian_or_english_notes(tmp_path, monkeypatch):
    repo = tmp_path / "repo"
    _history(repo)
    english_subject = "Fix Select Range button"
    english_sha = _commit(repo, english_subject)
    russian_subject = "Исправить меню профиля"
    _commit(repo, russian_subject)

    ru, en = _generate(repo, tmp_path / "out", monkeypatch, repo / "no-curation")
    assert list(ru) == list(en) == ["1.9.0 v3", "1.9.0 v2", "1.9.0 v1"]
    assert english_subject not in ru["1.9.0 v2"]
    assert english_sha[:7] in ru["1.9.0 v2"]
    assert re.search(r"[А-Яа-яЁё]", ru["1.9.0 v2"])
    assert english_subject in en["1.9.0 v2"]
    assert russian_subject in ru["1.9.0 v3"]
    assert ru["1.9.0 v1"] == "- Первая сборка"
    assert en["1.9.0 v1"] == "- First build"


def test_curated_revision_overrides_reused_commits_only_for_its_language(tmp_path, monkeypatch):
    repo = tmp_path / "repo"
    assets = _history(repo)
    _commit(repo, "Fix layout")
    # Maintenance commits are part of the same installed revision, not a new page.
    (assets / "en.md").write_text("## 1.9.0\n- First build\n- Correct spacing\n", encoding="utf-8")
    _commit(repo, "Document spacing", reuse=True)
    (assets / "ru.md").write_text("## 1.9.0\n- Первая сборка\n- Новая подсказка\n", encoding="utf-8")
    _commit(repo, "Add a hint")
    curated = repo / ".github/changelog"
    curated.mkdir(parents=True)
    (curated / "ru.md").write_text(
        "## 1.9.0 v2\n- Исправлено оформление\n\n## 1.9.0 v99\n- Будущая версия\n",
        encoding="utf-8",
    )

    ru, en = _generate(repo, tmp_path / "out", monkeypatch, curated)
    assert list(ru) == list(en) == ["1.9.0 v3", "1.9.0 v2", "1.9.0 v1"]
    assert ru["1.9.0 v2"] == "- Исправлено оформление"
    assert "Fix layout" in en["1.9.0 v2"]
    assert "- Correct spacing" in en["1.9.0 v2"]
    assert "- Новая подсказка" in ru["1.9.0 v3"]


def test_recent_1_9_0_revisions_have_bilingual_curated_history(tmp_path, monkeypatch):
    # Reconstruct the numbering from the first-parent 1.9.0 release interval;
    # both maintenance commits explicitly reuse the preceding revision. This
    # runs in shallow checkouts too and does not rely on fetching old commits.
    repo = tmp_path / "repo"
    _history(repo)
    for subject, reuse in (
        ("Release 1.9.0 v2", False),
        ("Release 1.9.0 v3", False),
        ("Fix participant search icon", True),
        ("Fix AI button overlapping edit panel buttons", False),
        ("Fix download speed boost slider ignoring touch input", False),
        ("Give the chat mini-player an opaque background", False),
        ("Rewrite 1.9.0 v4-v6 changelog entries in Russian", True),
        ("Обновить меню переключения аккаунтов в нижней навигации", False),
        ("Разделить релизы на Stable и Beta", False),
        ("Fix Select Range left button state in message selection", False),
        ("Fix beta badge row orientation", False),
        ("Add Materialless first-launch setup and safe cloud restore", False),
    ):
        _commit(repo, subject, reuse=reuse)
    ru, en = _generate(repo, tmp_path / "out", monkeypatch, ROOT / ".github/changelog")
    curated_ru = _read_archive(ROOT / ".github/changelog/ru.md")
    curated_en = _read_archive(ROOT / ".github/changelog/en.md")
    assert list(ru) == list(en) == [f"1.9.0 v{revision}" for revision in range(11, 0, -1)]

    # Every affected page must contain authored release notes for that page in
    # both languages. Prevent accidental English fallback or wrong label even
    # when the actual commit subject happened to be Russian.
    for revision in range(7, 12):
        label = f"1.9.0 v{revision}"
        assert label in curated_ru and label in curated_en, f"Missing localization of {label}"
        assert ru[label] == curated_ru[label]
        assert en[label] == curated_en[label]
        assert any(line.startswith("- ") for line in ru[label].splitlines())
        assert any(line.startswith("- ") for line in en[label].splitlines())
        assert all(re.search(r"[А-Яа-яЁё]", line) for line in ru[label].splitlines() if line.startswith("- "))
        assert all(re.search(r"[A-Za-z]", line) for line in en[label].splitlines() if line.startswith("- "))


def test_aggregated_changelog_contains_recent_revision_notes_in_both_languages():
    # The in-app history falls back to the bundled aggregate if generated
    # archives are unavailable; it must not lose the same user-facing fixes.
    for lang in ("ru", "en"):
        curated = _read_archive(ROOT / f".github/changelog/{lang}.md")
        aggregate = _read_archive(ROOT / f"TMessagesProj/src/main/assets/changelog/{lang}.md")["1.9.0"]
        expected = []
        for revision in range(11, 6, -1):
            label = f"1.9.0 v{revision}"
            assert label in curated, f"Missing localization of {label} ({lang})"
            expected.extend(line for line in curated[label].splitlines() if line.startswith("- "))
        assert expected
        positions = [aggregate.splitlines().index(line) for line in expected]
        assert positions == sorted(set(positions))

def test_reused_commit_backfill_does_not_replay_earlier_curated_notes(tmp_path, monkeypatch):
    repo = tmp_path / "repo"
    assets = _history(repo)
    v2 = _commit(repo, "Новая сборка")
    curated = repo / ".github/changelog"
    curated.mkdir(parents=True)
    (curated / "ru.md").write_text(
        "## 1.8.9 v1\n- Другая версия\n\n"
        "## 1.9.0 v1\n**История**\n- Старая правка\n- Ещё одна старая правка\n- Старая правка обычной сборки\n\n"
        "## 1.9.0 v2\n- Новая правка текущей сборки\n\n"
        "## 1.9.0 v3\n- Будущая правка\n",
        encoding="utf-8",
    )
    (curated / "en.md").write_text(
        "## 1.8.9 v1\n- Other version\n\n"
        "## 1.9.0 v1\n**History**\n- Old change\n- Another old change\n- Old change in normal build\n\n"
        "## 1.9.0 v2\n- New change in current build\n\n"
        "## 1.9.0 v3\n- Future change\n",
        encoding="utf-8",
    )
    ru = ("## 1.9.0\n- Первая сборка\n- Старая правка\n- Новая правка текущей сборки\n"
          "- Будущая правка\n- Другая версия\n")
    en = ("## 1.9.0\n- First build\n- Old change\n- New change in current build\n"
          "- Future change\n- Other version\n")
    (assets / "ru.md").write_text(ru, encoding="utf-8")
    (assets / "en.md").write_text(en, encoding="utf-8")
    mixed = _commit(repo, "Добавить исторические и новые заметки", reuse=True)
    ru += "- Ещё одна старая правка\n"
    en += "- Another old change\n"
    (assets / "ru.md").write_text(ru, encoding="utf-8")
    (assets / "en.md").write_text(en, encoding="utf-8")
    backfill = _commit(repo, "Восстановить историю изменений", reuse=True)
    # A normal new revision deliberately keeps its actual aggregate delta.
    ru += "- Старая правка обычной сборки\n"
    en += "- Old change in normal build\n"
    (assets / "ru.md").write_text(ru, encoding="utf-8")
    (assets / "en.md").write_text(en, encoding="utf-8")
    normal = _commit(repo, "Обычная сборка")
    monkeypatch.setattr(revision_notes, "ROOT", repo)
    monkeypatch.setattr(revision_notes, "CURATED_DIR", curated)

    revisions, index, head = revision_notes.collect_revision_history()
    assert index[v2]["label"] == index[mixed]["label"] == index[backfill]["label"] == "1.9.0 v2"
    assert not index[mixed]["starts_revision"] and not index[backfill]["starts_revision"]
    assert index[mixed]["delta"] == {
        "ru": "- Новая правка текущей сборки\n- Будущая правка\n- Другая версия",
        "en": "- New change in current build\n- Future change\n- Other version",
    }
    # The second reuse has only a backfilled earlier entry and gets the localized
    # maintenance fallback; it does not duplicate that entry in history.
    assert "Восстановить историю изменений" in index[backfill]["delta"]["ru"]
    assert "Ещё одна старая правка" not in revisions["ru"]["1.9.0 v2"]
    assert "Another old change" not in revisions["en"]["1.9.0 v2"]
    assert "- Старая правка" not in revisions["ru"]["1.9.0 v2"].splitlines()
    assert index[normal]["delta"] == {
        "ru": "- Старая правка обычной сборки",
        "en": "- Old change in normal build",
    }
    assert head == "1.9.0 v3" and index[normal]["starts_revision"]


def test_beta_archive_follows_public_tags_not_internal_commits(tmp_path, monkeypatch):
    repo = tmp_path / 'repo'
    _history(repo)
    _git(repo, 'tag', '1.9.0-beta.1')
    _commit(repo, 'CI only')
    _commit(repo, 'Docs only')
    _commit(repo, 'Second published Beta')
    _git(repo, 'tag', '1.9.0-beta.2')
    _commit(repo, 'Third candidate')
    curated = repo / '.github/changelog'
    curated.mkdir(parents=True)
    for lang in ('ru', 'en'):
        (curated / f'{lang}.md').write_text(
            '## 1.9.0-beta.1\n- One\n\n## 1.9.0-beta.2\n- Two\n\n'
            '## 1.9.0-beta.3\n- Three\n\n## 1.9.0 v3\n- Wrong internal number\n', encoding='utf-8')
    monkeypatch.setattr(revision_notes, 'ROOT', repo)
    monkeypatch.setattr(revision_notes, 'CURATED_DIR', curated)
    out = tmp_path / 'out'
    revision_notes.generate(out, '1.9.0-beta.3')
    for lang in ('ru', 'en'):
        path = out / f'revisions-{lang}.md'
        assert path.read_text().startswith('<!-- materialless-revision-head: 1.9.0 v3 -->\n\n'
                                           '<!-- materialless-beta-head: 1.9.0-beta.3 -->')
        assert _read_archive(path) == {'1.9.0 v3': '- Three', '1.9.0 v2': '- Two', '1.9.0 v1': '- One'}
    # Stable remains source-revision based, unaffected by the Beta projection.
    revision_notes.generate(out)
    assert list(_read_archive(out / 'revisions-ru.md')) == [f'1.9.0 v{i}' for i in range(5, 0, -1)]
