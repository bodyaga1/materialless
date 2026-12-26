"""Exercise production migration ownership with a controllable callback and deadline.

Only test doubles replace Android's content provider and the install callback transport.
The real importer stage, admission, cleanup, journal, callback wait and state machine
execute on a host JDK. Only the wait's duration is shortened for timeout scenarios.
Journal barriers force the handoff/late callback interleavings. No plugin code is run.
"""
import re
import shutil
import subprocess
from pathlib import Path

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding"
FIXTURE = Path(__file__).parent / "onboarding/MigrationCallbackFixture.java"


@pytest.fixture(scope="module")
def callback_classes(tmp_path_factory):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    output = tmp_path_factory.mktemp("migration-callback")
    source = (MAIN / "OnboardingPluginImport.java").read_text(encoding="utf-8")
    # The fixture package provides the Android, controller, clock seams.
    source = re.sub(r"(?m)^import (?:android\.|org\.json\.|org\.telegram\.|app\.exteraless\.plugins\.).*;\n", "", source)
    source = re.sub(r"(\bINSTALL_WAIT_MILLIS\s*=\s*)(?:60_?000|60L?\s*\*\s*1000)L?;",
                    r'\1Long.getLong("migration.fixture.timeoutMillis", 60_000L);', source)
    importer = output / "OnboardingPluginImport.java"
    importer.write_text(source, encoding="utf-8")
    # The importer retains a legacy alias to the registry's reserved range.
    # This fixture starts at an admitted result, not navigation/Activity
    # routing: compile that actual pure method with its production constants
    # without bringing Android's picker lifecycle into the worker harness.
    registry = (MAIN / "OnboardingPickerOrigin.java").read_text(encoding="utf-8")
    constants = "\n".join(re.search(r"private static final int " + name + r"\s*=\s*\d+;", registry).group(0)
                          for name in ("LEGACY_FIRST", "REQUEST_LAST"))
    registry_alias = output / "OnboardingPickerOrigin.java"
    registry_alias.write_text("package app.exteraless.onboarding;\nfinal class OnboardingPickerOrigin {\n" +
                              constants + "\n" + java_block(registry, "public static boolean isPickerRequest(int code)") + "\n}\n",
                              encoding="utf-8")
    sources = [importer, registry_alias, FIXTURE, MAIN / "OnboardingImportSession.java", MAIN / "ZipCentralDirectoryGuard.java"]
    wait = MAIN / "OnboardingInstallWait.java"
    if wait.exists():
        sources.append(wait)
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(output), *map(str, sources)], check=True, timeout=30)
    return output


@pytest.mark.parametrize("scenario", ["immediate", "reject", "callback-wins", "timeout", "timeout-stop",
                                      "timeout-after-stop", "timeout-duplicate", "timeout-failure", "interrupt",
                                      "ambiguous-submission", "timeout-handoff-race", "stop", "finalize", "late-finalize",
                                      "engine-immediate", "engine-first", "engine-after-valid", "engine-after-timeout",
                                      "engine-after-stop", "engine-handoff-race", "engine-ordinary-results", "engine-finalize",
                                      "engine-prior-outcomes", "engine-staging-failure"])
def test_admitted_migration_callback_ownership(callback_classes, tmp_path, scenario):
    timeout_ms = 250 if scenario.startswith("timeout") or scenario in ("late-finalize", "engine-after-timeout", "engine-handoff-race") else 10_000
    subprocess.run(["java", "-ea", f"-Dmigration.fixture.timeoutMillis={timeout_ms}", "-cp", str(callback_classes),
                    "app.exteraless.onboarding.MigrationCallbackFixture", scenario, str(tmp_path)],
                   check=True, timeout=15)
