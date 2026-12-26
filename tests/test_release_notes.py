"""Offline regression tests for GitHub release notes."""
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


class ReleaseNotesTests(unittest.TestCase):
    def render_stable(self, version, tags, changelogs, curated=None):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            scripts = root / ".github/scripts"
            scripts.mkdir(parents=True)
            for name in ("release_notes.py", "revision_notes.py"):
                shutil.copyfile(ROOT / ".github/scripts" / name, scripts / name)
            assets = root / "TMessagesProj/src/main/assets/changelog"
            assets.mkdir(parents=True)
            for lang, notes in changelogs.items():
                (assets / f"{lang}.md").write_text(notes, encoding="utf-8")
            if curated:
                curated_dir = root / ".github/changelog"
                curated_dir.mkdir()
                for lang, notes in curated.items():
                    (curated_dir / f"{lang}.md").write_text(notes, encoding="utf-8")
            tags_file = root / "tags.txt"
            tags_file.write_text("\n".join(tags), encoding="utf-8")
            return subprocess.check_output(
                [sys.executable, str(scripts / "release_notes.py"), version, "abc1234",
                 "--channel", "stable", "--published-stable-tags", str(tags_file)],
                encoding="utf-8",
            )

    def test_includes_unreleased_intermediate_versions_in_both_languages(self):
        notes = self.render_stable(
            "1.9.1 v1",
            ["v2.0.0", "v1.9.1", "v1.7.9", "1.9.0-beta.2", "ci-7654321"],
            {
                "ru": "## 1.9.1\n- Общий текст\n## 1.9.0\n- Мини-плеер\n"
                      "## 1.8.6\n- Оформление профиля\n## 1.7.9\n- Старое изменение\n",
                "en": "## 1.9.1\n- Generic text\n## 1.9.0\n- Mini-player\n"
                      "## 1.8.6\n- Profile appearance\n## 1.7.9\n- Already shipped\n",
            },
            {
                "ru": "## 1.9.1 v1\n- Разделение каналов\n",
                "en": "## 1.9.1 v1\n- Separate channels\n",
            },
        )
        self.assertIn("## Что нового в 1.9.1 v1", notes)
        self.assertIn("<summary>English</summary>", notes)
        for expected in ("Мини-плеер", "Mini-player", "Оформление профиля",
                         "Profile appearance", "Разделение каналов", "Separate channels"):
            self.assertIn(expected, notes)
        for old in ("Старое изменение", "Already shipped", "Общий текст", "Generic text"):
            self.assertNotIn(old, notes)

    def test_chooses_highest_prior_stable_tag_numerically(self):
        notes = self.render_stable(
            "1.11.0 v1",
            ["v1.10.2", "v1.9.11", "v1.11.0", "v1.10.3-beta.1"],
            {
                "ru": "## 1.11.0\n- Сейчас\n## 1.10.3\n- Середина\n"
                      "## 1.10.2\n- Старая стабильная\n",
                "en": "## 1.11.0\n- Current\n## 1.10.3\n- Intermediate\n"
                      "## 1.10.2\n- Old stable\n",
            },
        )
        self.assertIn("Intermediate", notes)
        self.assertNotIn("Old stable", notes)

    def test_beta_section_between_stable_sections_does_not_leak_into_stable_notes(self):
        notes = self.render_stable(
            "1.9.3 v2", ["v1.9.1"],
            {
                "ru": "## 1.9.3\n- Новое\n## 1.9.3-beta.1\n- Только бета\n## 1.9.2\n- Далее\n",
                "en": "## 1.9.3\n- Current\n## 1.9.3-beta.1\n- Beta only\n## 1.9.2\n- Earlier\n",
            },
        )
        for expected in ("Новое", "Current", "Далее", "Earlier"):
            self.assertIn(expected, notes)
        for beta_only in ("Только бета", "Beta only", "1.9.3-beta.1"):
            self.assertNotIn(beta_only, notes)
