"""Behavioral cache regression tests for shared Local Premium, with no network."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
CACHE = ROOT / "TMessagesProj/src/main/java/app/exteraless/premium/SharedAppearanceCache.java"
HARNESS = ROOT / "tests/premium/SharedAppearanceCacheTest.java"


@unittest.skipUnless(shutil.which("javac") and shutil.which("java"), "JDK required")
class SharedAppearanceCacheTests(unittest.TestCase):
    def test_expiry_inflight_revocation_and_retry(self):
        with tempfile.TemporaryDirectory() as output:
            subprocess.run(
                ["javac", "-encoding", "UTF-8", "-d", output, str(CACHE), str(HARNESS)],
                check=True,
            )
            subprocess.run(
                ["java", "-cp", output, "app.exteraless.premium.SharedAppearanceCacheTest"],
                check=True,
            )

    def test_share_intent_survives_lost_responses_and_conflicting_actions(self):
        with tempfile.TemporaryDirectory() as output:
            subprocess.run(
                ["javac", "-encoding", "UTF-8", "-d", output,
                 str(CACHE.with_name("AppearanceShareIntent.java")),
                 str(HARNESS.with_name("AppearanceShareIntentTest.java"))],
                check=True,
            )
            subprocess.run(
                ["java", "-cp", output, "app.exteraless.premium.AppearanceShareIntentTest"],
                check=True,
            )
