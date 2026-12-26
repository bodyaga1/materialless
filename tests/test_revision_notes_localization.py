"""Regression tests for the Russian in-app revision changelog."""
import importlib.util
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("revision_notes", ROOT / ".github/scripts/revision_notes.py")
revision_notes = importlib.util.module_from_spec(spec)
spec.loader.exec_module(revision_notes)


class RevisionNotesLocalizationTest(unittest.TestCase):
    def test_missing_russian_notes_do_not_display_raw_english_subject(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            def git(*args):
                return subprocess.check_output(["git", "-C", str(root), *args], text=True).strip()

            git("init", "-q")
            git("config", "user.name", "Test")
            git("config", "user.email", "test@example.invalid")
            build = root / revision_notes.BUILD
            build.parent.mkdir(parents=True)
            build.write_text("def appVersionName = '1.9.0'\n", encoding="utf-8")
            changes = root / "TMessagesProj/src/main/assets/changelog"
            changes.mkdir(parents=True)
            for lang, content in {"ru": "- Первая сборка", "en": "- First build"}.items():
                (changes / f"{lang}.md").write_text(f"## 1.9.0\n{content}\n", encoding="utf-8")
            git("add", ".")
            git("commit", "-qm", "Initial")
            git("commit", "--allow-empty", "-qm", "Fix Select Range button")
            sha = git("rev-parse", "--short=7", "HEAD")
            git("commit", "--allow-empty", "-qm", "Исправить меню")
            with patch.object(revision_notes, "ROOT", root), patch.object(revision_notes, "CURATED_DIR", root / ".github/changelog"):
                out = root / "output"
                revision_notes.generate(out)
            ru = (out / "revisions-ru.md").read_text(encoding="utf-8")
            en = (out / "revisions-en.md").read_text(encoding="utf-8")
            self.assertNotIn("Fix Select Range button", ru)
            self.assertIn("Описание изменений пока не переведено", ru)
            self.assertIn(sha, ru)
            self.assertIn("Исправить меню", ru)
            self.assertIn("Fix Select Range button", en)

    def test_curated_recent_revisions_exist_in_both_languages(self):
        for rev in range(7, 12):
            with self.subTest(rev=rev):
                self.assertTrue(revision_notes.curated_notes(f"1.9.0 v{rev}", "ru"))
                self.assertTrue(revision_notes.curated_notes(f"1.9.0 v{rev}", "en"))


if __name__ == "__main__":
    unittest.main()


def test_published_legacy_revisions_have_bilingual_coverage():
    import json
    import re
    coverage = json.loads((ROOT / 'tests/fixtures/localized_revision_coverage.json').read_text())
    for lang, labels in coverage.items():
        for label in labels:
            body = revision_notes.curated_notes(label, lang)
            assert body, (lang, label)
            assert 'пока не переведено' not in body, (lang, label)
            if lang == 'en':
                assert not re.search('[А-Яа-яЁё]', body), label
