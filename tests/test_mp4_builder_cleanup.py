"""Exercise the production MP4 builder's I/O ownership with injectable failures (JDK only)."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "TMessagesProj/src/main/java/org/telegram/messenger/video/MP4Builder.java"
FIXTURE = ROOT / "tests/upstream/MP4BuilderCleanupTest.java"


@unittest.skipUnless(shutil.which("javac") and shutil.which("java"), "JDK required")
class MP4BuilderCleanupTests(unittest.TestCase):
    def test_creation_finalization_and_preview_stream_ownership(self):
        source = SOURCE.read_text(encoding="utf-8")
        start = source.index("public class MP4Builder {") + len("public class MP4Builder {")
        end = source.index("    protected FileTypeBox createFileTypeBox", start)
        fixture = FIXTURE.read_text(encoding="utf-8")
        self.assertEqual(fixture.count("// PRODUCTION"), 1)
        fixture = fixture.replace("// PRODUCTION", source[start:end])
        with tempfile.TemporaryDirectory() as output:
            test = Path(output) / FIXTURE.name
            test.write_text(fixture, encoding="utf-8")
            subprocess.run(["javac", "-encoding", "UTF-8", "-d", output, str(test)], check=True)
            subprocess.run(["java", "-cp", output, "MP4BuilderCleanupTest", output], check=True)
