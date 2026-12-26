"""Run the production GitHub release picker against the withdrawn Beta releases."""
import re
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


@unittest.skipUnless(shutil.which("javac"), "JDK required")
class UpdaterWithdrawnBetaTests(unittest.TestCase):
    def test_withdrawn_betas_and_corrective_upgrade(self):
        from java_source import java_block

        path = ROOT / "TMessagesProj/src/main/java/app/exteraless/updater/GitHubUpdater.java"
        source = path.read_text(encoding="utf-8")
        harness = (ROOT / "tests/updater/UpdaterWithdrawnBetaTest.java").read_text(encoding="utf-8")

        def section(first, after):
            start = source.index(first)
            return source[start:source.index(after, start + 1)]

        candidate = "private static Lookup latest(" in source
        latest = "private static Lookup latest(" if candidate else "private static Release latest("
        start = "private static boolean isWithdrawnBeta(" if "private static boolean isWithdrawnBeta(" in source else latest
        fields = re.findall(r"^    private static final Pattern (?!BETA_VERSION\b)\w+ = [\s\S]*?;$", source, re.MULTILINE)
        selection = "\n".join(fields + [
            section(start, "    /** Достаёт из ZIP"),
            section("    private static int[] version(", "    private static void show("),
        ])
        if candidate:
            # Keep the fixture runnable against the previous selector for red/green verification.
            signature = "latest(beta, automatic)" if "latest(boolean includePrerelease, AutomaticCheck automatic)" in source else "latest(beta)"
            adapters = (f"static Lookup lookup(boolean beta, AutomaticCheck automatic) throws Exception {{return {signature};}}\n"
                        "static Boolean newer(Release r, boolean beta) throws Exception {return isNewer(r, beta, null);}")
        else:
            adapters = ("static Lookup lookup(boolean beta, AutomaticCheck automatic) throws Exception {return new Lookup(latest(beta), problem);}\n"
                        "static Boolean newer(Release r, boolean beta) throws Exception {return isNewer(r);}")
        harness = (harness.replace("// PRODUCTION_RELEASE", section("    public static final class Release", "    public interface CheckCallback"))
                   .replace("// PRODUCTION_SELECTION", selection).replace("// PRODUCTION_ADAPTERS", adapters))
        if "private static String notesLanguage(" in source:
            harness = harness.replace("// PRODUCTION_NOTES_LANGUAGE", java_block(source, "private static String notesLanguage("))
        with tempfile.TemporaryDirectory() as directory:
            test = Path(directory) / "UpdaterWithdrawnBetaTest.java"
            test.write_text(harness, encoding="utf-8")
            subprocess.run(["javac", "-encoding", "UTF-8", "-d", directory,
                            str(path.with_name("ReleaseChangelog.java")), str(test)], check=True)
            subprocess.run(["java", "-cp", directory, "UpdaterWithdrawnBetaTest"], check=True)
