#!/usr/bin/env python3
"""Independent offline revision/release notes regression tests (no remote git)."""
import json
import os
import pathlib
import re
import subprocess
import sys
import tempfile
import unittest

root = pathlib.Path(os.environ.get("MATERIALLESS_CHANGELOG_ROOT", pathlib.Path(__file__).resolve().parents[1])).absolute()
sys.path.insert(0, str(root / ".github/scripts"))
import revision_notes
import release_notes
import release_channel


def rev_sections(path):
    result = {}
    label = None
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.startswith("## "):
            label = line[3:]
            result[label] = []
        elif label:
            result[label].append(line)
    return {k:"\n".join(v).strip() for k,v in result.items()}


def split_bilingual(notes):
    """Distinguish main localized body from explicitly labelled English details."""
    if "<details>" not in notes:
        return notes, ""
    first, details = notes.split("<details>", 1)
    return first, details


class OfflineRevisionTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix="ml-changelog-test-")
        self.addCleanup(self.temp.cleanup)
        self.repo = pathlib.Path(self.temp.name)
        self.assets = self.repo / "TMessagesProj/src/main/assets/changelog"
        self.assets.mkdir(parents=True)
        self.build = self.repo / "TMessagesProj/build.gradle"
        self.curated = self.repo / ".github/changelog"
        self.curated.mkdir(parents=True)
        self.old_root, self.old_curated = revision_notes.ROOT, revision_notes.CURATED_DIR
        revision_notes.ROOT, revision_notes.CURATED_DIR = self.repo, self.curated
        self.addCleanup(setattr,revision_notes,"ROOT",self.old_root)
        self.addCleanup(setattr,revision_notes,"CURATED_DIR",self.old_curated)
        self.git("init","-q")
        self.git("config","user.name","Offline test")
        self.git("config","user.email","offline@example.invalid")
        self.git("config","commit.gpgsign","false")
        self.git("config","core.hooksPath",str(self.repo/"absent-hooks"))
        self.build.write_text("def appVersionName = '1.9.0'\n",encoding="utf-8")
        self.ru("## 1.9.0\n- Первый запуск\n")
        self.en("## 1.9.0\n- Initial release\n")
        self.commit("First release")
        self.english_sha = self.commit("Fix English-only list sorting")
        self.v3_sha=self.commit("Исправить отступы № 3")
        self.reuse_sha=self.commit("Уточнить размеры экрана", reuse=True)
        self.mixed_sha=self.commit("Fix заголовок Material 3", reuse=True)
        self.ru("## 1.9.0\n- Первый запуск\n- Обновлены цвета API\n")
        self.commit("Tweak palette")
        self.v5_sha=self.commit("Не показывать необработанное сообщение коммита")
        # Curated text for v5 intentionally takes precedence over fallback.
        # Only the working-tree curated file is consulted in production.
        (self.curated/"ru.md").write_text("## 1.9.0 v5\n- Проверено описание Material 3\n",encoding="utf-8")
        (self.curated/"en.md").write_text("## 1.9.0 v5\n- Curated note for Material 3\n",encoding="utf-8")
        self.build.write_text("def appVersionName = '1.9.1'\n",encoding="utf-8")
        self.ru("## 1.9.1\n- Новая версия\n\n## 1.9.0\n- Первый запуск\n- Обновлены цвета API\n")
        self.en("## 1.9.1\n- New version\n\n## 1.9.0\n- Initial release\n")
        self.commit("Bump release")
        self.commit("Another English-only fix")
        self.out=self.repo/"output"
        revision_notes.generate(self.out)
        self.rus=rev_sections(self.out/"revisions-ru.md")
        self.eng=rev_sections(self.out/"revisions-en.md")

    def git(self,*args):
        return subprocess.check_output(["git","-C",str(self.repo),*args],encoding="utf-8").strip()

    def commit(self,title,reuse=False):
        self.git("add","TMessagesProj")
        args=["commit","--allow-empty","-qm",title]
        if reuse:
            args.extend(["-m","Release-Revision: reuse"])
        self.git(*args)
        return self.git("rev-parse","HEAD")

    def ru(self,text): (self.assets/"ru.md").write_text(text,encoding="utf-8")
    def en(self,text): (self.assets/"en.md").write_text(text,encoding="utf-8")

    def test_missing_russian_fallback_has_localized_notice_not_english_subject(self):
        note=self.rus["1.9.0 v2"]
        self.assertNotIn("Fix English-only list sorting",note)
        self.assertRegex(note,r"[А-Яа-яЁё]")
        self.assertIn(self.english_sha[:7],note)
        self.assertIn("Fix English-only list sorting",self.eng["1.9.0 v2"])

    def test_pure_russian_titles_preserved_mixed_reuse_gets_placeholder(self):
        note=self.rus["1.9.0 v3"]
        self.assertIn("Исправить отступы № 3",note)
        self.assertIn("Уточнить размеры экрана",note)
        self.assertNotIn("Fix заголовок Material 3",note)
        self.assertIn(self.mixed_sha[:7],note)
        self.assertIn("Fix заголовок Material 3",self.eng["1.9.0 v3"])

    def test_reuse_keeps_one_revision_and_no_number_gap(self):
        self.assertEqual(list(self.rus.keys()),["1.9.1 v2","1.9.1 v1","1.9.0 v5","1.9.0 v4","1.9.0 v3","1.9.0 v2","1.9.0 v1"])
        self.assertEqual(self.rus.keys(),self.eng.keys())

    def test_real_asset_delta_beats_english_subject(self):
        self.assertIn("Обновлены цвета API",self.rus["1.9.0 v4"])
        self.assertNotIn("Tweak palette",self.rus["1.9.0 v4"])
        self.assertIn("Tweak palette",self.eng["1.9.0 v4"])

    def test_curated_locale_blocks_win_independently(self):
        self.assertEqual(self.rus["1.9.0 v5"],"- Проверено описание Material 3")
        self.assertEqual(self.eng["1.9.0 v5"],"- Curated note for Material 3")
        self.assertNotIn("Не показывать",self.rus["1.9.0 v5"])

    def test_real_git_beta_range_reuse_only_never_replays_previous_notes(self):
        records=[f"{self.reuse_sha}\tУточнить размеры экрана",f"{self.mixed_sha}\tFix заголовок Material 3"]
        notes=release_notes.render("1.9.2-beta.3",self.mixed_sha[:7],records,"beta")
        primary,english=split_bilingual(notes)
        self.assertIn("Уточнить размеры экрана",primary)
        self.assertIn(self.mixed_sha[:7],primary)
        self.assertNotIn("Fix заголовок Material 3",primary)
        self.assertIn("Fix заголовок Material 3",english)
        self.assertNotIn("Исправить отступы № 3",notes)
        self.assertNotIn("Первый запуск",notes)
        self.assertNotIn("Проверено описание",notes)

    def test_real_git_beta_range_uses_selected_curated_revision_once(self):
        records=[f"{self.v5_sha}\tНе показывать необработанное сообщение коммита"]*2
        notes=release_notes.render("1.9.2-beta.3",self.v5_sha[:7],records,"beta")
        primary,english=split_bilingual(notes)
        self.assertEqual(primary.count("Проверено описание Material 3"),1)
        self.assertEqual(english.count("Curated note for Material 3"),1)
        self.assertNotIn("Первый запуск",notes)
        self.assertNotIn("Обновлены цвета API",notes)
        self.assertNotIn("Не показывать",notes)

    def test_version_transition_does_not_inherit_previous_release_note(self):
        self.assertEqual(self.rus["1.9.1 v1"],"- Новая версия")
        self.assertEqual(self.eng["1.9.1 v1"],"- New version")
        self.assertNotIn("Another English-only fix",self.rus["1.9.1 v2"])


class OfflineReleaseTest(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory(prefix="ml-release-test-");self.addCleanup(self.temp.cleanup)
        self.repo=pathlib.Path(self.temp.name)
        self.assets=self.repo/"assets";self.assets.mkdir()
        self.curated=self.repo/"curated";self.curated.mkdir()
        old_assets,old_curated=release_notes.CHANGELOG_DIR,revision_notes.CURATED_DIR
        release_notes.CHANGELOG_DIR,self.old_assets=self.assets,old_assets
        revision_notes.CURATED_DIR,self.old_curated=self.curated,old_curated
        self.addCleanup(setattr,release_notes,"CHANGELOG_DIR",old_assets)
        self.addCleanup(setattr,revision_notes,"CURATED_DIR",old_curated)
        self.write("ru","## 1.9.3\n- БУДУЩЕЕ\n\n## 1.9.2\n- Новый Material 3\n\n## 1.9.1\n- Промежуточное\n\n## 1.9.0\n- ПРЕДЫДУЩЕЕ\n")
        self.write("en","## 1.9.3\n- FUTURE\n\n## 1.9.2\n- Latest English note\n\n## 1.9.1\n- Intermediate\n\n## 1.9.0\n- PREVIOUS\n")

    def write(self,lang,text): (self.assets/f"{lang}.md").write_text(text,encoding="utf-8")

    def test_stable_window_keeps_localized_and_english_notes(self):
        notes=release_notes.render("1.9.2 v1","abcdef0",["Raw CI subject"],"stable","v1.9.0")
        primary,english=split_bilingual(notes)
        self.assertIn("Новый Material 3",primary)
        self.assertIn("Промежуточное",primary)
        self.assertIn("Latest English note",english)
        self.assertIn("Intermediate",english)
        for not_in in ("БУДУЩЕЕ","FUTURE","ПРЕДЫДУЩЕЕ","PREVIOUS","Raw CI subject"):
            self.assertNotIn(not_in,notes)

    def test_stable_english_only_keeps_english_label_explicit(self):
        self.write("ru","")
        notes=release_notes.render("1.9.2","abcdef0",[],"stable","v1.9.1")
        primary,english=split_bilingual(notes)
        self.assertNotIn("Latest English note",primary)
        self.assertRegex(primary,r"[А-Яа-яЁё]")
        self.assertIn("Latest English note",english)

    def test_stable_partial_locale_explicit_missing_latest_translation(self):
        self.write("ru","## 1.9.1\n- Промежуточное\n")
        notes=release_notes.render("1.9.2","abcdef0",[],"stable","v1.9.0")
        primary,english=split_bilingual(notes)
        self.assertIn("Промежуточное",primary)
        self.assertIn("### 1.9.2",primary)
        self.assertIn("Описание изменений пока не переведено",primary)
        self.assertNotIn("Latest English note",primary)
        self.assertIn("Latest English note",english)
        self.assertIn("Intermediate",english)

    def test_beta_no_stable_changelog_and_localized_missing_notice(self):
        notes=release_notes.render("1.9.2-beta.4","abcdef0",["Fix sync race","Исправлены отступы","Исправлен Floating Dock"],"beta")
        primary,english=split_bilingual(notes)
        self.assertIn("1.9.2-beta.4",notes)
        self.assertIn("Исправлены отступы",primary)
        self.assertNotIn("Исправлен Floating Dock",primary)
        self.assertIn("Исправлен Floating Dock",english)
        self.assertNotIn("Fix sync race",primary)
        self.assertRegex(primary,r"[А-Яа-яЁё]")
        self.assertIn("Fix sync race",english)
        self.assertNotIn("Новый Material 3",notes)
        self.assertNotIn("Latest English note",notes)

    def test_stable_empty_fallback_commits_are_not_unlabelled_english(self):
        self.write("ru","");self.write("en","")
        notes=release_notes.render("1.9.2","abcdef0",["Fix sync race","Обновлён интерфейс","Обновлён API"],"stable","1.9.1")
        primary,english=split_bilingual(notes)
        self.assertIn("Обновлён интерфейс",primary)
        self.assertNotIn("Обновлён API",primary)
        self.assertIn("Обновлён API",english)
        self.assertNotIn("Fix sync race",primary)
        self.assertIn("Fix sync race",english)

    def test_empty_ci_fallback_localized(self):
        self.write("ru","");self.write("en","")
        beta=release_notes.render("1.9.2-beta.4","abcdef0",[],"beta")
        primary,english=split_bilingual(beta)
        self.assertIn("нет новых коммитов",primary.lower())
        self.assertIn("No new commits",english)
        self.assertNotIn("CI build",primary)
        stable=release_notes.render("1.9.2","abcdef0",[],"stable","1.9.1")
        primary,english=split_bilingual(stable)
        self.assertIn("abcdef0",primary)
        self.assertRegex(primary,r"[А-Яа-яЁё]")
        self.assertIn("CI build abcdef0",english)

    def test_channels_release_trigger_remains_unchanged(self):
        stable=release_channel.resolve("push","refs/tags/v1.9.1","v1.9.1","false","true","","1.9.1",["v1.9.1"])
        beta=release_channel.resolve("push","refs/heads/beta","beta","false","true","","1.9.1",["v1.9.1","1.9.2-beta.4"])
        self.assertEqual(stable["tag"],"v1.9.1")
        self.assertEqual(beta["tag"],"1.9.2-beta.5")
        self.assertEqual(stable["channel"],"stable")
        self.assertEqual(beta["channel"],"beta")


class HistoricNotesTest(unittest.TestCase):
    def test_exact_v7_to_v11_curated_notes(self):
        expected=json.loads(r'''{
  "ru": {
    "1.9.0 v7": "- Обновлено меню переключения аккаунтов в нижней навигации: аватары, иконки и подписи выровнены.\n- Активный аккаунт выделяется акцентным кольцом и подсветкой строки. Меню открывается от кнопки «Профиль», а надпись «Добавить аккаунт» помещается в одну строку.",
    "1.9.0 v8": "- Релизы разделены на стабильные и бета-версии. Бета-сборки публикуются отдельно от стабильных обновлений.",
    "1.9.0 v9": "- Исправлена кнопка «Выберите диапазон» в режиме выделения сообщений: она больше не превращается в «Ответить», когда выделено только одно сообщение.\n- Когда действие недоступно, приложение показывает подсказку вместо запуска другого действия.",
    "1.9.0 v10": "- Исправлено расположение значка Beta рядом с номером версии на экране лога изменений.",
    "1.9.0 v11": "- Добавлен экран первого запуска с выбором оформления и настроек клиента.\n- Плагины из другого клиента можно импортировать в отключённом состоянии и включить вручную после проверки.\n- После входа в аккаунт можно восстановить настройки из облачной копии Telegram."
  },
  "en": {
    "1.9.0 v7": "- Redesigned the account switcher in the bottom navigation, aligning avatars, icons and labels.\n- The active account has an accent ring and highlighted row. The menu anchors to the Profile button, and Add Account fits on one line.",
    "1.9.0 v8": "- Stable and beta releases are now published separately.",
    "1.9.0 v9": "- Fixed the Select Range action in message selection: it no longer turns into Reply when only one message is selected.\n- An explanatory hint appears when the action is unavailable, rather than performing a different action.",
    "1.9.0 v10": "- Fixed the layout of the Beta badge beside the version number in the changelog.",
    "1.9.0 v11": "- Added a first-launch screen for choosing the client's appearance and settings.\n- Plugins from another client can be imported in a disabled state and enabled manually after review.\n- After signing in, settings can be restored from your Telegram cloud backup."
  }
}''')
        for lang, notes in expected.items():
            for label, body in notes.items():
                with self.subTest(lang=lang,label=label):
                    self.assertEqual(revision_notes.curated_notes(label,lang),body)


if __name__=="__main__":
    unittest.main(verbosity=2)
