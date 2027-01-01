"""Only the release hero is replaced; its metadata follows the selected notes."""
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

import pytest

from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/updater"
UI = (JAVA / "ExpressiveChangelog.java").read_text()


def test_hero_reuses_native_morph_and_existing_body():
    assert "new MorphingBadgeView(context)" in UI
    assert "stamp.setColor(colors.primary)" in UI
    assert "check.setImageResource(R.drawable.ic_ab_done)" in UI
    assert "stamp.addView(check, new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))" in UI
    assert "header.setBackground(ExpressiveStyle.shape(colors.hero, 28, 28))" in UI
    assert "class Stamp" not in UI and "canvas.rotate(" not in UI
    bind = java_block(UI, "private void bind(boolean animate)")
    assert "String notes = showArchive ? archive : bodies.get(page)" in bind
    assert "ChangelogEntries.changeCount(notes, russian)" in bind
    assert 'showArchive ? tr("Архив", "Archive") : channel' in bind
    assert "sections.bind(notes," in bind
    assert "styleChips(tabs, bases.indexOf(base))" in bind
    assert "archiveToggle.setVisibility(archive.isEmpty() ? GONE : VISIBLE)" in bind
    assert "colors, animate, !showArchive" in bind
    assert "new ScrollView(context);" in UI and "dispatchTouchEvent" not in UI
    assert "revisionStrip" not in UI


@pytest.mark.skipif(not shutil.which("java"), reason="Java source launcher required")
def test_real_parser_count_and_known_release_date():
    source = "\n".join(
        re.sub(r"^(?:package|import) .*?;\n", "", (JAVA / name).read_text(), flags=re.M)
        .replace("public final class ReleaseChangelog", "final class ReleaseChangelog")
        for name in ("ReleaseChangelog.java", "ChangelogEntries.java")
    )
    harness = """
import java.util.*;
import java.util.regex.*;
class CheckHero {
    public static void main(String[] args) {
        String notes = "**Профили и печати**\\n- Первый пункт\\nпродолжение\\n- Второй\\n- Третий\\n**Чаты и интерфейс**\\n- Раз\\n- Два\\n- Три\\n- Четыре\\n- Пять\\n**Privacy**\\n- One\\n- Two";
        assert ChangelogEntries.changeCount(notes, true).equals("10 изменений");
        assert ChangelogEntries.changeCount(notes, false).equals("10 changes");
        assert ChangelogEntries.changeCount("- A", true).equals("1 изменение");
        assert ChangelogEntries.changeCount("- A\\n- B", true).equals("2 изменения");
        assert ChangelogEntries.changeCount("Список изменений пуст.", true).equals("0 изменений");
        assert ChangelogEntries.changeCount("", false).equals("0 changes");
        assert ChangelogEntries.changeCount("## 1.9.4 v1\\n- A\\n## 1.9.4 v2\\n- B", false).equals("2 changes");
        assert ChangelogEntries.date("1.9.4 v1", true).equals("30 декабря");
        assert ChangelogEntries.date("1.9.4 v1", false).equals("December 30");
        assert ChangelogEntries.date("1.9.4-beta.29", true).isEmpty();
        assert ChangelogEntries.date("1.9.4 v2", true).isEmpty();
        assert ChangelogEntries.date("1.7.7", true).equals("15 декабря");
        assert ChangelogEntries.more(11, true).equals("Ещё 11 изменений");
    }
}
"""
    with tempfile.TemporaryDirectory() as tmp:
        path = Path(tmp) / "CheckHero.java"
        path.write_text(harness + source)
        subprocess.run(["java", "-ea", str(path)], check=True)
