"""Presentation and season policy are tested offline; no Telegram requests."""
import sys
import unittest
from datetime import datetime, timezone
from pathlib import Path
from tempfile import TemporaryDirectory
import hashlib

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "Tools" / "release_poster"))
from captions import build_photo_caption, validate_caption

REPO = "https://github.com/bodyaga1/materialless"
RELEASE = REPO + "/releases/tag/1.9.3-v14"
REVISIONS = REPO + "/releases/download/1.9.3-v14/revisions-ru.md"

def photo(notes, **kwargs):
    return build_photo_caption("1.9.3 v14", "stable", "## 1.9.3 v14\n" + notes,
                               RELEASE, REVISIONS, REPO + "/issues/new", **kwargs)

class CaptionPolishTest(unittest.TestCase):
    def test_expanded_quote_and_clear_heading_with_section_spacing(self):
        caption = photo("**Истории**\n- Плавный переход.\n### Чаты\n- Настройки жестов.")
        self.assertIn("<b>Что нового</b>\n<blockquote expandable>", caption)
        self.assertIn("<b>Истории</b>\n• Плавный переход.\n\n<b>Чаты</b>\n• Настройки жестов.", caption)
        validate_caption(caption)

    def test_never_keeps_orphaned_heading_and_can_skip_oversized_first_entry(self):
        caption = photo("**Первый раздел**\n- " + "Я" * 1500 + "\n**Второй раздел**\n- Полезное изменение.")
        self.assertNotIn("Первый раздел", caption)
        self.assertIn("Второй раздел", caption)
        self.assertIn("Полезное изменение", caption)
        self.assertIn("…полный список изменений на GitHub", caption)
        validate_caption(caption)

    def test_long_caption_covers_more_than_first_category(self):
        notes = "**Истории**\n" + "\n".join(f"- История {n}: " + "а" * 145 for n in range(10))
        notes += "\n**Чаты**\n- Свайпы стали плавнее.\n**Навигация**\n- Поиск вынесен в круглую кнопку."
        caption = photo(notes)
        self.assertIn("История 0", caption)
        self.assertIn("Свайпы стали плавнее", caption)
        self.assertIn("Поиск вынесен", caption)
        self.assertLess(caption.index("Истории"), caption.index("Чаты"))
        self.assertLess(caption.index("Чаты"), caption.index("Навигация"))
        self.assertIn("…полный список изменений на GitHub", caption)
        validate_caption(caption)

    def test_seasonal_heading_is_opt_in_and_does_not_change_facts(self):
        regular = photo("- Выровнена панель.")
        festive = photo("- Выровнена панель.", seasonal=True)
        self.assertNotIn("❄", regular)
        self.assertIn("❄️ <b>Что нового</b>", festive)
        self.assertEqual(festive.replace("❄️ ", ""), regular)
        validate_caption(festive)

    def test_season_policy_utc_and_explicit_override(self):
        from publish_release import resolve_theme
        utc = timezone.utc
        for now, expected in (
            (datetime(2026,12,28,23,59,tzinfo=utc), "standard"),
            (datetime(2026,12,29,tzinfo=utc), "new-year"),
            (datetime(2027,1,7,23,59,tzinfo=utc), "christmas"),
            (datetime(2027,1,8,tzinfo=utc), "standard"),
            (datetime(2028,1,1,tzinfo=utc), "new-year"),
        ):
            with self.subTest(now=now):
                self.assertEqual(resolve_theme("auto", now=now), expected)
                self.assertEqual(resolve_theme("standard", now=now), "standard")
                self.assertEqual(resolve_theme("new-year", now=now), "new-year")

    def test_explicit_standard_and_new_year_use_separate_production_templates(self):
        from PIL import Image, ImageChops
        from publish_release import parser, prepare_release
        from premium_holiday import generate_premium_banner

        templates = ROOT / "Tools" / "release_poster"
        regular = templates / "banner_base.png"
        festive = templates / "banner_new_year.png"
        before = hashlib.sha256(regular.read_bytes()).hexdigest()
        self.assertNotEqual(before, hashlib.sha256(festive.read_bytes()).hexdigest())
        with TemporaryDirectory() as directory:
            path = Path(directory)
            apk = path / "test.apk"
            apk.write_bytes(b"offline test fixture")
            notes = path / "revisions-ru.md"
            notes.write_text("## 1.9.3 v14\n- Уточнены отступы.\n", encoding="utf-8")
            digest = hashlib.sha256(apk.read_bytes()).hexdigest()
            for theme, template in (("standard", regular), ("new-year", festive)):
                with self.subTest(theme=theme):
                    args = parser().parse_args([
                        "--apk", str(apk), "--sha256", digest, "--version", "1.9.3 v14",
                        "--channel", "stable", "--release-url", RELEASE,
                        "--revisions", str(notes), "--dry-run", "--theme", theme,
                    ])
                    result = prepare_release(args, path / f"{theme}.png")
                    if theme == "new-year":
                        expected = path / "direct-premium.png"
                        generate_premium_banner("1.9.3 v14", "stable", expected, theme)
                        self.assertEqual(result.banner.read_bytes(), expected.read_bytes())
                    else:
                        with Image.open(result.banner) as rendered, Image.open(template) as base:
                            self.assertEqual(rendered.size, base.size)
                            self.assertEqual(rendered.format, "PNG")
                            width, height = base.size
                            right = (width // 2, 0, width, height)
                            self.assertIsNone(ImageChops.difference(
                                rendered.convert("RGB").crop(right), base.convert("RGB").crop(right)
                            ).getbbox())
                    self.assertEqual("❄️" in result.photo_caption, theme == "new-year")
        self.assertEqual(before, hashlib.sha256(regular.read_bytes()).hexdigest())


if __name__ == "__main__":
    unittest.main()
