"""Actual migration bounded copy/staging with inert valid ZIPs and deterministic stop boundaries.

The JDK ZipFile delegate is real. Only its entry-stream hooks, Android provider,
known synthetic manifest JSON seam, and installer receipt transport are fakes.
No code from any selected payload is parsed or executed.
"""
import re
import shutil
import subprocess
from pathlib import Path

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding"
FIXTURE = Path(__file__).parent / "onboarding/OnboardingCopyCancellationFixture.java"


@pytest.fixture(scope="module")
def copy_classes(tmp_path_factory):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    output = tmp_path_factory.mktemp("actual-onboarding-copy")
    source = (MAIN / "OnboardingPluginImport.java").read_text(encoding="utf-8")
    source = re.sub(r"(?m)^import (?:android\.|org\.json\.|org\.telegram\.|app\.exteraless\.plugins\.).*;\n", "", source)
    # Subclass delegates *all* ZIP structure/data to the JDK, injecting
    # deterministic callbacks around normal reads/close, not substitute bytes.
    assert source.count("new ZipFile(archive)") == 1
    source = source.replace("new ZipFile(archive)", "new FixtureZipFile(archive)")
    importer = output / "OnboardingPluginImport.java"
    importer.write_text(source, encoding="utf-8")
    registry = (MAIN / "OnboardingPickerOrigin.java").read_text(encoding="utf-8")
    constants = "\n".join(re.search(r"private static final int " + name + r"\s*=\s*\d+;", registry).group(0)
                          for name in ("LEGACY_FIRST", "REQUEST_LAST"))
    registry_alias = output / "OnboardingPickerOrigin.java"
    registry_alias.write_text("package app.exteraless.onboarding;\nfinal class OnboardingPickerOrigin {\n" +
                              constants + "\n" + java_block(registry, "public static boolean isPickerRequest(int code)") + "\n}\n",
                              encoding="utf-8")
    sources = [importer, registry_alias, FIXTURE, MAIN / "OnboardingImportSession.java", MAIN / "ZipCentralDirectoryGuard.java", MAIN / "OnboardingInstallWait.java"]
    subprocess.run([javac, "-encoding", "UTF-8", "-d", str(output), *map(str, sources)], check=True, timeout=30)
    return java, output


@pytest.mark.parametrize("scenario", [
    *[f"copy:{kind}" for kind in ("valid", "pre-stop", "post-read", "second-read", "eof", "write-stop", "limit", "budget", "budget-stop", "zero-read")],
    *[f"archive:{kind}" for kind in ("valid", "pre-stop", "zip-open", "enumerate", "manifest-open", "manifest-read", "manifest-eof", "parse", "first-open", "first-read", "first-eof", "second-read", "second-close", "zip-close", "close-failure")],
    *[f"stage:{kind}" for kind in ("valid", "metadata", "provider-open", "stream-create", "provider-read", "raw-read", "manifest-read", "member-read", "prior-candidate", "prior-failure", "prior-close", "zip-close", "close-failure")],
    *[f"admission:{kind}" for kind in ("ordinary", "ordinary-stop", "persist-fail", "persist-fail-stop", "too-many", "too-many-stop")],
])
def test_onboarding_copy_cancellation(copy_classes, tmp_path, scenario):
    java, output = copy_classes
    subprocess.run([java, "-ea", "-cp", str(output), "app.exteraless.onboarding.OnboardingCopyCancellationFixture",
                    scenario, str(tmp_path)], check=True, timeout=20)
