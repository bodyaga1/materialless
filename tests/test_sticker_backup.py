"""Run the Kotlin sticker backup code with a controllable Telegram transport."""
import os
import subprocess
from pathlib import Path

import pytest

from kotlin_harness import cached_jar, kotlin_toolchain

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
NEKO = JAVA / "tw/nekomimi/nekogram/utils"


@pytest.fixture(scope="module")
def sticker_backup(tmp_path_factory):
    cache, dependencies, stdlib = kotlin_toolchain()
    gson = cached_jar(cache, "com.google.code.gson", "gson", "2.14.0")
    coroutines = cached_jar(cache, "org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.11.0")
    if not gson or not coroutines:
        pytest.skip("Project Gson and Kotlin coroutines required in the Gradle cache")
    output = tmp_path_factory.mktemp("sticker-backup")
    template = (ROOT / "tests/nagram/StickerBackupTest.kt").read_text(encoding="utf-8")
    source = (NEKO / "StickersUtil.kt").read_text(encoding="utf-8")
    body = source[source.index("object StickersUtil {"):]
    body = body.replace("REQUEST_TIMEOUT_MS = 30_000L", "REQUEST_TIMEOUT_MS = 600L")
    ui = (NEKO / "StickerBackup.kt").read_text(encoding="utf-8")
    body += "\n" + ui[ui.index("class StickerBackup("):]
    path = output / "StickerBackupTest.kt"
    path.write_text(template.replace("// PRODUCTION", body), encoding="utf-8")
    classpath = os.pathsep.join(map(str, [output, stdlib, gson, coroutines]))
    subprocess.run(["java", "-cp", os.pathsep.join(map(str, dependencies)),
                    "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect",
                    "-classpath", classpath, "-d", output, path], check=True)
    return classpath


@pytest.mark.parametrize("scenario", [
    "selected", "installed", "archive", "pages", "overlap", "stalled", "archive-error", "bad-response",
    "delayed", "import-error", "order", "duplicate", "malformed", "archived-flag", "refresh", "cancel",
    "owner", "fragment", "timeout", "partial", "archive-result", "cold", "cold-error", "old-page",
    "ui-limit", "ui-exact", "ui-io", "ui-null", "ui-file", "ui-invalid", "ui-open", "ui-open-eager-decode", "ui-open-queued-decode", "ui-closed",
    "ui-cancel", "ui-write", "ui-share-error", "ui-replaced", "ui-export", "ui-account", "ui-reject",
])
def test_sticker_backup(sticker_backup, scenario):
    subprocess.run(["java", "-ea", "-cp", sticker_backup, "StickerBackupTestKt", scenario],
                   check=True, timeout=8)
