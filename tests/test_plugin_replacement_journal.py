"""Run the actual Java replacement journal against real local filesystem operations."""
import shutil
import subprocess
import tempfile
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]


@pytest.mark.skipif(shutil.which("java") is None, reason="JDK source launcher unavailable")
def test_replacement_journal_crash_boundaries():
    paths = [ROOT / "tests/plugins/PluginReplacementJournalTest.java",
             ROOT / "TMessagesProj/src/main/java/app/exteraless/plugins/PluginReplacementJournal.java"]
    imports, classes = [], []
    for path in paths:
        lines = path.read_text(encoding="utf-8").splitlines()
        imports.extend(line for line in lines if line.startswith("import "))
        classes.append("\n".join(line for line in lines if not line.startswith(("package ", "import "))))
    with tempfile.TemporaryDirectory() as tmp:
        source = Path(tmp) / "PluginReplacementJournalTest.java"
        source.write_text("\n".join(dict.fromkeys(imports)) + "\n" + "\n".join(classes), encoding="utf-8")
        subprocess.run(["java", "-ea", str(source)], check=True)
