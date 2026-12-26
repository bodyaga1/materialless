"""Exercise the real migration receipt journal across waiting and process recovery."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
ONBOARDING = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding"
FIXTURE = ROOT / "tests/onboarding/ImportJournalCompatibilityFixture.java"
METHODS = (
    "private static OnboardingImportSession.Snapshot visibleSnapshot(",
    "static synchronized OnboardingImportSession.Snapshot latest(",
    "static synchronized void stopRemaining(",
    "private static void restoreJournal(",
    "private static boolean persist(",
)


@pytest.fixture(scope="module")
def journal_jvm(tmp_path_factory):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    target = tmp_path_factory.mktemp("onboarding-migration-journal")
    source = (ONBOARDING / "OnboardingPluginImport.java").read_text(encoding="utf-8")
    methods = "\n".join(java_block(source, name) for name in METHODS)
    max_plugins = re.search(r"private static final int MAX_PLUGINS\s*=\s*\d+;", source).group()
    fixture = FIXTURE.read_text(encoding="utf-8").replace("// PRODUCTION_JOURNAL_METHODS", max_plugins + "\n" + methods)
    path = target / FIXTURE.name
    path.write_text(fixture, encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", str(target),
                    str(ONBOARDING / "OnboardingImportSession.java"), str(path)], check=True)
    return java, target


@pytest.mark.parametrize("scenario", ["recovered-waiting", "legacy-states", "live-waiting-late", "recovered-unavailable",
                                             "optional-not-attempted", "live-unavailable-publication"])
def test_migration_journal_compatibility(journal_jvm, scenario):
    java, target = journal_jvm
    subprocess.run([java, "-ea", "-cp", str(target),
                    "app.exteraless.onboarding.ImportJournalCompatibilityFixture", scenario], timeout=10, check=True)
