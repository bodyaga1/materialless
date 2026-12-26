"""Run exact favorite-sticker storage code with deterministic fake DB/queues."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest

ROOT = Path(__file__).resolve().parents[1]
MEDIA = ROOT / "TMessagesProj/src/main/java/org/telegram/messenger/MediaDataController.java"
FIXTURE = ROOT / "tests/settings/FaveStickerPersistenceFixture.java"


@pytest.fixture(scope="module")
def persistence_jvm(tmp_path_factory):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    target = tmp_path_factory.mktemp("fave-sticker-persistence-jvm")
    source = MEDIA.read_text(encoding="utf-8")
    start = source.index("    public void importFaveStickers(")
    end = source.index("    public boolean isStickerInFavorites(", start)
    # Copy the exact persistence methods and helpers together, avoiding
    # dependency on Android, Telegram or a real SQLite database.
    generation = re.search(r"(?m)^    private final .* faveStickerImportGeneration = .*;$", source)
    assert generation
    cleanup_start = source.index("    public void cleanup()")
    cleanup = re.search(r"faveStickerImportGeneration\.incrementAndGet\(\);", source[cleanup_start:cleanup_start + 200])
    assert cleanup
    code = (FIXTURE.read_text(encoding="utf-8")
            .replace("// EXACT IMPORT GENERATION", generation.group(0))
            .replace("/* EXACT CLEANUP INVALIDATION */", cleanup.group(0))
            .replace("// EXACT PRODUCTION PERSISTENCE", source[start:end]))
    harness = target / "FaveStickerPersistenceFixture.java"
    harness.write_text(code, encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", str(target), str(harness)], check=True)
    return java, target


@pytest.mark.parametrize("scenario", [
    "success", "duplicate", "generation-valid", "generation-stale",
    "queuefalse", "queuethrow",
    "nodb", "beginbusy", "beginthrow", "querythrow", "cursorthrow", "preparethrow",
    "insertbusy", "insertthrow", "commitbusy", "committhrow", "rollbackbusy", "rollbackthrow", "serialize",
    "initial", "queued", "during", "beforeui", "unrelated", "cleanupqueued", "cleanupui",
])
def test_fave_sticker_persistence(persistence_jvm, scenario):
    java, target = persistence_jvm
    subprocess.run([java, "-ea", "-cp", str(target), "FaveStickerPersistenceFixture", scenario], check=True)
