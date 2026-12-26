"""First-parent history, localized fallbacks, and revision-reuse regressions."""
import importlib.util
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("revision_notes", ROOT / ".github/scripts/revision_notes.py")
revision_notes = importlib.util.module_from_spec(spec)
spec.loader.exec_module(revision_notes)


def git(root, *args):
    return subprocess.check_output(
        ["git", "-C", str(root), *args], text=True, stderr=subprocess.STDOUT
    ).strip()


def init_repo(root):
    git(root, "init", "-q")
    git(root, "config", "user.name", "Revision Notes Test")
    git(root, "config", "user.email", "test@example.invalid")


def commit(root, subject, reuse=False):
    git(root, "add", "-A")
    args = ["commit", "--allow-empty", "-q", "-m", subject]
    if reuse:
        args += ["-m", "Release-Revision: reuse"]
    git(root, *args)
    return git(root, "rev-parse", "HEAD")


def prepare_history(root):
    init_repo(root)
    gradle = root / revision_notes.BUILD
    gradle.parent.mkdir(parents=True)
    gradle.write_text("def appVersionName = '1.9.0'\n", encoding="utf-8")
    assets = root / "TMessagesProj/src/main/assets/changelog"
    assets.mkdir(parents=True)
    (assets / "ru.md").write_text("## 1.9.0\n- Начало\n", encoding="utf-8")
    (assets / "en.md").write_text("## 1.9.0\n- Initial\n", encoding="utf-8")
    initial = commit(root, "Начальная версия")
    english = commit(root, "Fix Select Range button")
    mixed = commit(root, "Fix menu для чата", reuse=True)
    russian = commit(root, "Исправить меню")
    (assets / "ru.md").write_text("## 1.9.0\n- Начало\n- Новая правка\n", encoding="utf-8")
    (assets / "en.md").write_text("## 1.9.0\n- Initial\n- Maintenance details\n", encoding="utf-8")
    maintenance = commit(root, "Maintenance change", reuse=True)
    gradle.write_text("def appVersionName = '1.9.1'\n", encoding="utf-8")
    # Even a transition marked reuse must start the new version's own revision.
    transition = commit(root, "Смена версии", reuse=True)
    gradle.write_text("def appVersionName = '1.9.0'\n", encoding="utf-8")
    returned = commit(root, "Возврат версии")
    curated = root / ".github/changelog"
    curated.mkdir(parents=True)
    (curated / "ru.md").write_text("## 1.9.0 v2\n- Переведённое описание\n", encoding="utf-8")
    return (initial, english, mixed, russian, maintenance, transition, returned)


def test_commit_index_preserves_revision_labels_and_actual_deltas(tmp_path, monkeypatch):
    shas = prepare_history(tmp_path)
    monkeypatch.setattr(revision_notes, "ROOT", tmp_path)
    monkeypatch.setattr(revision_notes, "CURATED_DIR", tmp_path / ".github/changelog")
    revisions, index, head = revision_notes.collect_revision_history()
    assert list(index) == list(shas)
    assert [index[sha]["label"] for sha in shas] == [
        "1.9.0 v1", "1.9.0 v2", "1.9.0 v2", "1.9.0 v3", "1.9.0 v3",
        "1.9.1 v1", "1.9.0 v4",
    ]
    assert [index[sha]["starts_revision"] for sha in shas] == [True, True, False, True, False, True, True]
    assert head == "1.9.0 v4"
    assert index[shas[4]]["delta"] == {"ru": "- Новая правка", "en": "- Maintenance details"}
    assert "Fix Select Range button" in index[shas[1]]["delta"]["en"]
    assert "Fix Select Range button" not in index[shas[1]]["delta"]["ru"]
    assert shas[1][:7] in index[shas[1]]["delta"]["ru"]
    assert "Fix menu" not in index[shas[2]]["delta"]["ru"]
    assert "Исправить меню" in index[shas[3]]["delta"]["ru"]
    # Aggregated notes preserve reuse-commit deltas before curated overrides.
    assert "- Новая правка" in revisions["ru"]["1.9.0 v3"]

    output = tmp_path / "output"
    revision_notes.generate(output)
    ru = (output / "revisions-ru.md").read_text(encoding="utf-8")
    en = (output / "revisions-en.md").read_text(encoding="utf-8")
    marker = "<!-- materialless-revision-head: 1.9.0 v4 -->\n\n"
    assert ru.startswith(marker) and en.startswith(marker)
    assert ru.count("## 1.9.0 v2\n") == 1
    assert "## 1.9.0 v2\n- Переведённое описание" in ru
    assert "Fix Select Range button" not in ru and "Fix menu" not in ru
    assert "Fix Select Range button" in en


def test_index_follows_only_first_parent(tmp_path, monkeypatch):
    init_repo(tmp_path)
    gradle = tmp_path / revision_notes.BUILD
    gradle.parent.mkdir(parents=True)
    gradle.write_text("def appVersionName = '1.9.0'\n", encoding="utf-8")
    initial = commit(tmp_path, "Начало")
    branch = git(tmp_path, "symbolic-ref", "--short", "HEAD")
    git(tmp_path, "checkout", "-qb", "side")
    (tmp_path / "side-file").write_text("side", encoding="utf-8")
    side = commit(tmp_path, "Боковое изменение")
    git(tmp_path, "checkout", "-q", branch)
    (tmp_path / "main-file").write_text("main", encoding="utf-8")
    main = commit(tmp_path, "Изменение основной ветки")
    git(tmp_path, "merge", "--no-ff", "-m", "Слияние изменений", "side")
    merge = git(tmp_path, "rev-parse", "HEAD")
    monkeypatch.setattr(revision_notes, "ROOT", tmp_path)
    _, index, head = revision_notes.collect_revision_history()
    assert list(index) == [initial, main, merge]
    assert side not in index
    assert head == "1.9.0 v3"


def test_fallback_requires_russian_letters_and_no_non_cyrillic_letters():
    fallback = revision_notes.fallback_notes
    for subject in ("Fix menu", "Fix menu для чата", "Обновить Beta", "123", "🧪"):
        assert "Описание изменений пока не переведено" in fallback(subject, "123456789", "ru")
        assert "1234567" in fallback(subject, "123456789", "ru")
        assert "коммит" not in fallback(subject, "", "ru")
        assert subject in fallback(subject, "123456789", "en")
    subject = "Ёлка: новое меню, № 2"
    assert subject in fallback(subject, "123456789", "ru")


def test_empty_history_keeps_empty_outputs(tmp_path, monkeypatch):
    init_repo(tmp_path)
    monkeypatch.setattr(revision_notes, "ROOT", tmp_path)
    revisions, index, head = revision_notes.collect_revision_history()
    assert revisions == {"en": {}, "ru": {}}
    assert index == {} and head is None
    output = tmp_path / "output"
    revision_notes.generate(output)
    assert (output / "revisions-ru.md").read_text(encoding="utf-8") == ""
    assert (output / "revisions-en.md").read_text(encoding="utf-8") == ""


def test_reuse_backfill_does_not_repeat_earlier_curated_changes(tmp_path, monkeypatch):
    repo = tmp_path / "repo"
    repo.mkdir()
    init_repo(repo)
    gradle = repo / revision_notes.BUILD
    gradle.parent.mkdir(parents=True)
    gradle.write_text("def appVersionName = '1.9.0'\n", encoding="utf-8")
    assets = repo / "TMessagesProj/src/main/assets/changelog"
    assets.mkdir(parents=True)
    (assets / "ru.md").write_text("## 1.9.0\n- Первая версия\n", encoding="utf-8")
    (assets / "en.md").write_text("## 1.9.0\n- First build\n", encoding="utf-8")
    commit(repo, "Первая версия")
    commit(repo, "Добавить экран")
    curated = repo / ".github/changelog"
    curated.mkdir(parents=True)
    (curated / "ru.md").write_text("## 1.9.0 v1\n- Старое описание\n", encoding="utf-8")
    (curated / "en.md").write_text("## 1.9.0 v1\n- Old description\n", encoding="utf-8")
    (assets / "ru.md").write_text("## 1.9.0\n- Первая версия\n- Старое описание\n- Новая подсказка\n", encoding="utf-8")
    (assets / "en.md").write_text("## 1.9.0\n- First build\n- Old description\n- New hint\n", encoding="utf-8")
    sha = commit(repo, "Дополнить ченджлог", reuse=True)
    monkeypatch.setattr(revision_notes, "ROOT", repo)
    monkeypatch.setattr(revision_notes, "CURATED_DIR", curated)
    revisions, index, head = revision_notes.collect_revision_history()
    assert head == "1.9.0 v2"
    assert index[sha]["starts_revision"] is False
    assert "Старое описание" not in index[sha]["delta"]["ru"]
    assert "Old description" not in index[sha]["delta"]["en"]
    assert "Новая подсказка" in revisions["ru"][head]
    assert "New hint" in revisions["en"][head]
