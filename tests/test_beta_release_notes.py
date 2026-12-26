"""Russian-first beta notes are scoped to exact selected source revisions."""
import importlib.util
import subprocess
import sys
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SCRIPTS = ROOT / ".github/scripts"
if str(SCRIPTS) not in sys.path:
    sys.path.insert(0, str(SCRIPTS))
import revision_notes

spec = importlib.util.spec_from_file_location("tested_release_notes", SCRIPTS / "release_notes.py")
release_notes = importlib.util.module_from_spec(spec)
spec.loader.exec_module(release_notes)


A = "a" * 40
B = "b" * 40
C = "c" * 40
D = "d" * 40
TAG = "1.9.2-beta.3"
MARKER = "<!-- materialless-beta-notes:v1 -->"
DETAILS = "<details>\n<summary>English</summary>"


def split_display(notes):
    main, separator, english = notes.partition(DETAILS)
    assert separator and english.rstrip().endswith("</details>")
    return main, english


def fail(*args, **kwargs):
    raise AssertionError("unexpected stable aggregate, curated or history lookup")


def only_exact_beta_override(label, lang):
    assert label == TAG and lang in ("ru", "en")
    return ""


def entry(label, starts, ru, en):
    return {"label": label, "starts_revision": starts, "delta": {"ru": ru, "en": en}}


def set_index(monkeypatch, index):
    monkeypatch.setattr(release_notes, "collect_revision_history", lambda: ({}, index, None), raising=False)
    monkeypatch.setattr(release_notes, "section_range", fail)


def test_exact_beta_curated_revision_used_once(monkeypatch):
    index = {A: entry("1.9.0 v12", True, "- Сырой новый", "- Raw new"),
             B: entry("1.9.0 v12", False, "- Сырая правка", "- Raw reuse"),
             C: entry("1.9.0 v13", True, "- Дальше", "- Next")}
    set_index(monkeypatch, index)
    requested = []

    def curated(label, lang):
        requested.append((label, lang))
        return {("1.9.0 v12", "ru"): "- Проверенные исправления",
                ("1.9.0 v12", "en"): "- Reviewed fixes"}.get((label, lang), "")

    monkeypatch.setattr(release_notes, "curated_notes", curated)
    notes = release_notes.render(TAG, A[:7], [f"{A}\tRaw A", f"{B}\tRaw B", f"{C}\tRaw C", f"{A}\tRaw A"], "beta")
    ru, en = split_display(notes)
    assert notes.startswith(MARKER + "\n## " + TAG)
    assert ru.count("Проверенные исправления") == 1 and "Дальше" in ru
    assert "Сырой новый" not in ru and "Сырая правка" not in ru and "Raw A" not in ru
    assert en.count("Reviewed fixes") == 1 and "Next" in en
    assert "Raw new" not in en and "Raw reuse" not in en
    assert set(requested) == {(label, lang) for label in (TAG, "1.9.0 v12", "1.9.0 v13") for lang in ("ru", "en")}


def test_curated_locale_falls_back_to_actual_selected_delta(monkeypatch):
    set_index(monkeypatch, {A: entry("1.9.0 v12", True, "- Новая правка", "- New change")})
    monkeypatch.setattr(release_notes, "curated_notes", lambda label, lang: "- Русское описание" if label == "1.9.0 v12" and lang == "ru" else "")
    ru, en = split_display(release_notes.render(TAG, A[:7], [f"{A}\tRaw subject"], "beta"))
    assert "Русское описание" in ru and "Новая правка" not in ru
    assert "New change" in en and "Raw subject" not in ru


def test_reuse_only_never_repeats_previously_published_revision(monkeypatch):
    set_index(monkeypatch, {A: entry("1.9.0 v11", False, "- Исправлен текст", "- Fixed text")})
    monkeypatch.setattr(release_notes, "curated_notes", only_exact_beta_override)
    ru, en = split_display(release_notes.render(TAG, A[:7], [f"{A}\tReuse maintenance"], "beta"))
    assert "Исправлен текст" in ru and "Fixed text" in en
    assert "Reuse maintenance" not in ru


def test_missing_mapping_localized_fallback_preserves_commit_identity(monkeypatch):
    set_index(monkeypatch, {})
    monkeypatch.setattr(release_notes, "curated_notes", only_exact_beta_override)
    notes = release_notes.render(TAG, A[:7], [f"{A}\tFix update", f"{B}\tИсправить меню", f"{C}\tИсправить UI"], "beta")
    ru, en = split_display(notes)
    assert "Fix update" not in ru and "Исправить UI" not in ru
    assert "коммит aaaaaaa" in ru and "коммит ccccccc" in ru
    assert "Исправить меню" in ru
    assert "Fix update" in en and "Исправить UI" in en and "Исправить меню" in en


def test_plain_subjects_do_not_look_up_history_or_invent_sha(monkeypatch):
    monkeypatch.setattr(release_notes, "collect_revision_history", fail, raising=False)
    monkeypatch.setattr(release_notes, "curated_notes", only_exact_beta_override)
    monkeypatch.setattr(release_notes, "section_range", fail)
    ru, en = split_display(release_notes.render(TAG, A[:7], ["Fix update", "Правки UI"], "beta"))
    assert "Fix update" not in ru and "Правки UI" not in ru
    assert "Описание изменений пока не переведено" in ru
    assert "(коммит )" not in ru and "aaaaaaa" not in ru
    assert "Fix update" in en and "Правки UI" in en


def test_empty_selected_range_is_localized_and_no_history_call(monkeypatch):
    monkeypatch.setattr(release_notes, "collect_revision_history", fail, raising=False)
    monkeypatch.setattr(release_notes, "curated_notes", only_exact_beta_override)
    monkeypatch.setattr(release_notes, "section_range", fail)
    ru, en = split_display(release_notes.render(TAG, A[:7], [], "beta"))
    assert "нет новых коммитов" in ru.lower()
    assert "No new commits" in en
    assert "CI build" not in ru


def test_stable_english_only_section_gets_russian_fallback(monkeypatch, tmp_path):
    (tmp_path / "ru.md").write_text("## 1.8.9\n- Старое\n", encoding="utf-8")
    (tmp_path / "en.md").write_text("## 1.9.0\n- English-only section\n", encoding="utf-8")
    monkeypatch.setattr(release_notes, "CHANGELOG_DIR", tmp_path)
    monkeypatch.setattr(release_notes, "curated_notes", lambda *_: "")
    ru, en = split_display(release_notes.render("1.9.0 v1", A[:7], [], "stable", "1.8.9"))
    assert "English-only section" not in ru and "English-only section" in en
    assert "Описание" in ru and MARKER not in ru


def test_stable_english_only_raw_fallback_gets_localized_primary(monkeypatch, tmp_path):
    (tmp_path / "ru.md").write_text("", encoding="utf-8")
    (tmp_path / "en.md").write_text("", encoding="utf-8")
    monkeypatch.setattr(release_notes, "CHANGELOG_DIR", tmp_path)
    monkeypatch.setattr(release_notes, "curated_notes", lambda *_: "")
    ru, en = split_display(release_notes.render("1.9.0 v1", A[:7], [f"{B}\tEnglish-only subject"], "stable"))
    assert "English-only subject" not in ru and "English-only subject" in en
    assert "коммит bbbbbbb" in ru and MARKER not in ru


def command(root, *args):
    return subprocess.check_output(["git", "-C", str(root), *args], text=True, stderr=subprocess.DEVNULL).strip()


def test_release_range_with_actual_generator_reuse_and_new_revision(monkeypatch, tmp_path):
    def write(path, text):
        p = tmp_path / path
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text, encoding="utf-8")

    def commit(subject, reuse=False):
        command(tmp_path, "add", "-A")
        args = ["commit", "--allow-empty", "-qm", subject]
        if reuse:
            args += ["-m", "Release-Revision: reuse"]
        command(tmp_path, *args)
        return command(tmp_path, "rev-parse", "HEAD")

    command(tmp_path, "init", "-q")
    command(tmp_path, "config", "user.name", "fixture")
    command(tmp_path, "config", "user.email", "fixture@example.invalid")
    write("TMessagesProj/build.gradle", "def appVersionName = '1.9.0'\n")
    write("TMessagesProj/src/main/assets/changelog/ru.md", "## 1.9.0\n- Первое\n")
    write("TMessagesProj/src/main/assets/changelog/en.md", "## 1.9.0\n- First\n")
    commit("First old release")
    old = commit("Previously published English")
    # This maintenance commit belongs to v2, whose start is outside the release range.
    reuse = commit("Правка описания", True)
    new = commit("A new English development subject")
    write(".github/changelog/ru.md", "## 1.9.0 v2\n- Старое описание целиком\n\n## 1.9.0 v3\n- Новое описание\n")
    write(".github/changelog/en.md", "## 1.9.0 v2\n- Old entire revision\n\n## 1.9.0 v3\n- New description\n")
    last = commit("Полировка текста", True)
    monkeypatch.setattr(revision_notes, "ROOT", tmp_path)
    monkeypatch.setattr(revision_notes, "CURATED_DIR", tmp_path / ".github/changelog")
    commits = command(tmp_path, "log", "--first-parent", "--reverse", "--format=%H%x09%s", old + "..HEAD").splitlines()
    assert [line.split("\t")[0] for line in commits] == [reuse, new, last]
    ru, en = split_display(release_notes.render(TAG, last[:7], commits, "beta"))
    assert "Правка описания" in ru and "Новое описание" in ru
    assert "Старое описание целиком" not in ru and "Old entire revision" not in en
    assert "A new English development subject" not in ru and "New description" in en
    assert "Полировка текста" not in ru  # new revision's curated body already aggregates it


def test_stable_partial_russian_range_does_not_hide_untranslated_latest(tmp_path, monkeypatch):
    changelog = tmp_path / "changelog"
    changelog.mkdir()
    (changelog / "ru.md").write_text("## 1.9.0\n- Предыдущая версия\n", encoding="utf-8")
    (changelog / "en.md").write_text("## 1.9.1\n- Latest update\n\n## 1.9.0\n- Previous release\n", encoding="utf-8")
    monkeypatch.setattr(release_notes, "CHANGELOG_DIR", changelog)
    monkeypatch.setattr(release_notes, "curated_notes", lambda *_: "")
    notes = release_notes.render("1.9.1 v1", "abcdef0", [], "stable", "1.8.9")
    russian, english = notes.split("<details>", 1)
    assert "### 1.9.1" in russian and "Описание изменений пока не переведено" in russian
    assert "Предыдущая версия" in russian
    assert "Latest update" not in russian and "Latest update" in english


def test_beta_literal_disclosure_markup_cannot_split_generated_languages():
    notes = release_notes.render("1.9.2-beta.3", "abcdef0",
                                 ["Fix display of <details> and </details>"], "beta")
    assert notes.count("<details>") == 1
    assert notes.count("</details>") == 1
    assert "Fix display" in notes and "&lt;details&gt;" in notes
