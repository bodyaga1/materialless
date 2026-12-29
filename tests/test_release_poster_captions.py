"""Offline caption composition; no requests to Telegram or GitHub."""
import html
import re
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "Tools" / "release_poster"))
from captions import build_apk_caption, build_photo_caption, validate_caption


REPOSITORY = "https://github.com/bodyaga1/materialless"
RELEASE = REPOSITORY + "/releases/tag/v1.9.4"
REVISIONS = RELEASE.replace("/tag/", "/download/") + "/revisions-ru.md"
ISSUE = REPOSITORY + "/issues/new"


def photo(version, revisions, channel="stable", notes=""):
    return build_photo_caption(
        version, channel, revisions, RELEASE, REVISIONS, ISSUE, release_notes=notes,
    )


class ReleasePosterCaptionsTest(unittest.TestCase):
    def test_selects_exact_revision_and_converts_real_markdown(self):
        revisions = """<!-- materialless-revision-head: 1.9.4 v3 -->
## 1.9.4 v3
- Позднее изменение
## 1.9.4 v2

**Интерфейс**
- Исправлен <контур> & **цвет**, доступен `a<b`.
* Добавлена [ссылка](https://example.test/a?x=1&y=2).
### Детали
• Сохранено действие.

## 1.9.4 v1
- Раннее изменение
## 1.9.3
- Старая версия
"""
        caption = photo("1.9.4 v2", revisions)
        self.assertIn("<b>materialless v1.9.4 v2</b> · <code>Stable</code>", caption)
        self.assertIn("<blockquote expandable>", caption)
        self.assertIn("<b>Интерфейс</b>", caption)
        self.assertIn("• Исправлен &lt;контур&gt; &amp; <b>цвет</b>, доступен <code>a&lt;b</code>.", caption)
        self.assertIn('<a href="https://example.test/a?x=1&amp;y=2">ссылка</a>', caption)
        self.assertIn("<b>Детали</b>", caption)
        self.assertNotIn("Позднее", caption)
        self.assertNotIn("Раннее", caption)
        self.assertNotIn("Старая", caption)
        self.assertIn(RELEASE, caption)
        self.assertIn(REVISIONS, caption)
        self.assertIn(ISSUE, caption)
        self.assertIn("#materialless #stable", caption)
        validate_caption(caption)

    def test_beta_reads_exact_revision_when_it_exists(self):
        revisions = """## 1.10.0-beta.3
- Не эта бета.
## 1.10.0-beta.2
- Новое для beta 2.
## 1.10.0 v2
- Не эта стабильная версия.
"""
        caption = photo("v1.10.0-beta.2", revisions, "beta")
        self.assertIn("<b>materialless v1.10.0-beta.2</b> · <code>Beta</code>", caption)
        self.assertIn("Новое для beta 2.", caption)
        self.assertNotIn("Не эта", caption)
        self.assertIn("#materialless #beta", caption)
        validate_caption(caption)

    def test_beta_falls_back_to_published_exact_russian_notes(self):
        notes = """<!-- materialless-beta-notes:v1 -->
## 1.10.0-beta.2

### 1.9.4 v5
- Исправлено подключение.

<details>
<summary>English</summary>

- English translation.
</details>

<!-- materialless-release-tag:1.10.0-beta.2 -->
"""
        caption = photo("v1.10.0-beta.2", "## 1.10.0 v5\n- Не для беты.", "beta", notes)
        self.assertIn("<b>1.9.4 v5</b>", caption)
        self.assertIn("Исправлено подключение.", caption)
        self.assertNotIn("English", caption)
        self.assertNotIn("Не для беты", caption)
        self.assertNotIn("materialless-release-tag", caption)
        validate_caption(caption)

    def test_missing_exact_beta_does_not_borrow_neighbor_or_stable(self):
        caption = photo("1.10.0-beta.2", "## 1.10.0 v2\n- Стабильное изменение", "beta",
                        "## 1.10.0-beta.3\n- Соседняя бета")
        self.assertNotIn("Стабильное изменение", caption)
        self.assertNotIn("Соседняя бета", caption)
        self.assertIn("GitHub", caption)
        self.assertIn("не найден", caption)
        validate_caption(caption)

    def test_version_without_v_prefix_does_not_match_another_revision(self):
        caption = photo("1.12.10", "## 1.12.10 v6\n- Другая ревизия.\n## v1.12.10\n- Точно эта.")
        self.assertIn("Точно эта.", caption)
        self.assertNotIn("Другая ревизия.", caption)
        validate_caption(caption)

    def test_truncates_lines_not_markup_with_long_emoji_and_links(self):
        items = [f"- **Изменение {n}** " + "😅 & <data> " * 12 for n in range(60)]
        items[0] = "- Короткое [описание](https://example.test/a?x=1&y=2)."
        caption = photo("1.9.4", "## 1.9.4\n" + "\n".join(items))
        self.assertIn("Короткое", caption)
        self.assertIn("• <i>…полный список изменений на GitHub</i>", caption)
        self.assertNotIn("Изменение 59", caption)
        self.assertLessEqual(len(caption), 1024)
        visible = html.unescape(re.sub(r"<[^>]*>", "", caption))
        self.assertLessEqual(len(visible.encode("utf-16-le")) // 2, 1024)
        self.assertIn("#materialless #stable", caption)
        validate_caption(caption)

    def test_single_oversized_line_is_replaced_with_notice(self):
        caption = photo("1.9.4", "## 1.9.4\n- **Слишком длинно** " + "Я" * 2000)
        self.assertNotIn("Слишком длинно", caption)
        self.assertIn("• <i>…полный список изменений на GitHub</i>", caption)
        validate_caption(caption)

    def test_markdown_links_and_html_are_safe(self):
        caption = photo("1.9.4", """## 1.9.4
- [небезопасно](javascript:alert(1)) и <script> & "!
- [**текст**](https://example.test/a_(b)) и `<hello>`.
""")
        self.assertNotIn('href="javascript:', caption)
        self.assertIn("&lt;script&gt; &amp; &quot;!", caption)
        self.assertIn('<a href="https://example.test/a_(b)"><b>текст</b></a>', caption)
        self.assertIn("<code>&lt;hello&gt;</code>", caption)
        validate_caption(caption)

    def test_code_entities_inside_bold_do_not_overlap(self):
        caption = photo("1.9.4", "## 1.9.4\n- **Команда `a<b` завершена**")
        self.assertIn("<b>Команда </b><code>a&lt;b</code><b> завершена</b>", caption)
        validate_caption(caption)

    def test_unnumbered_beta_never_borrows_a_stable_section(self):
        caption = photo("1.9.4", "## 1.9.4\n- Это Stable.", "beta")
        self.assertNotIn("Это Stable.", caption)
        self.assertIn("не найден", caption)
        self.assertIn("<code>Beta</code>", caption)
        validate_caption(caption)

    def test_validator_rejects_bad_tags_and_unsafe_links(self):
        for malformed in (
            "<b>abc", "<b>abc</i>", "<script>abc</script>",
            "<b>abc</b unexpected>", "<b>abc</b >",
            '<a href="javascript:alert(1)">x</a>',
            '<a href="https://example.test/" target="_blank">x</a>',
            "<blockquote expandable><blockquote>bad</blockquote></blockquote>",
            "<code><b>unsupported nesting</b></code>",
            "<b>too & bare</b>",
            "<b>" + ("🧡" * 513) + "</b>",
        ):
            with self.subTest(malformed=malformed[:50]), self.assertRaises(ValueError):
                validate_caption(malformed)

    def test_apk_caption_public_fields(self):
        caption = build_apk_caption("v1.10.0-beta.2", "beta", "materialless<&>.apk",
                                    2 * 1024 * 1024, "a" * 64, "7.0", ("arm64-v8a", "x86_64"))
        self.assertIn("<b>materialless v1.10.0-beta.2</b> · <code>Beta</code>", caption)
        self.assertIn("materialless&lt;&amp;&gt;.apk", caption)
        self.assertIn("2.0 МБ", caption)
        self.assertIn("Android 7.0+ · arm64-v8a, x86_64", caption)
        self.assertIn("<code>" + "a" * 64 + "</code>", caption)
        self.assertIn("предварительная сборка", caption)
        self.assertIn("#materialless #apk #beta", caption)
        validate_caption(caption)

    def test_apk_caption_stable_and_invalid_hash(self):
        caption = build_apk_caption("1.9.4 v2", "stable", "test.apk", 1, "b" * 64, "7.0+",
                                    ["arm64-v8a", "x86_64"])
        self.assertIn("Android 7.0+ · arm64-v8a, x86_64", caption)
        self.assertNotIn("предварительная сборка", caption)
        self.assertIn("#materialless #apk #stable", caption)
        with self.assertRaises(ValueError):
            build_apk_caption("1.9.4", "stable", "test.apk", 1, "not-a-hash", "7.0", [])


if __name__ == "__main__":
    unittest.main()
