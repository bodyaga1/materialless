"""Exercise the actual UserConfig authorization identity lifecycle with synthetic users."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
USER_CONFIG = ROOT / "TMessagesProj/src/main/java/org/telegram/messenger/UserConfig.java"
FIXTURE = Path(__file__).parent / "settings/UserConfigAccountSessionFixture.java"


@pytest.fixture(scope="module")
def session_jvm(tmp_path_factory):
    java, javac = shutil.which("java"), shutil.which("javac")
    if not java or not javac:
        pytest.skip("JDK required")
    source = USER_CONFIG.read_text(encoding="utf-8")
    fields = source[source.index("    private final Object sync ="):
                    source.index("    LongSparseArray<SaveToGallerySettingsHelper.DialogException> userSaveGalleryExceptions;")]
    methods = "\n".join(java_block(source, sig) for sig in (
        "public static final class AccountSession",
        "public AccountSession getAccountSession(",
        "public boolean matchesAccountSession(",
        "private void replaceCurrentUserLocked(",
        "public boolean isClientActivated(",
        "public long getClientUserId(",
        "public void setCurrentUser(",
        "public void\n    loadConfig()",
        "public void clearConfig(",
    ))
    fixture = FIXTURE.read_text(encoding="utf-8").replace(
        "// PRODUCTION_IDENTITY_FIELDS_AND_METHODS", fields + "\n" + methods
    )
    out = tmp_path_factory.mktemp("user-config-session")
    harness = out / "UserConfigAccountSessionFixture.java"
    harness.write_text(fixture, encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), str(harness)], check=True)
    return java, out


@pytest.mark.parametrize("scenario", [
    "refresh", "clear-relogin", "different-uid", "cross-slot",
    "load", "preload", "atomic-capture",
])
def test_account_session_lifecycle(session_jvm, scenario):
    java, out = session_jvm
    subprocess.run([java, "-ea", "-cp", str(out), "UserConfigAccountSessionFixture", scenario],
                   timeout=15, check=True)
