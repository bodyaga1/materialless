"""Actual ETG Gson import/export and the real legacy menu facade share native drawer storage."""
import os
from pathlib import Path
import re
import shutil
import subprocess

import pytest
from java_source import java_block
from kotlin_harness import cached_jar
from test_etg_backup_compatibility import _stub_sources

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
BACKUP = JAVA / "app/exteraless/backup"
FACADE = JAVA / "com/exteragram/messenger/ExteraConfig.java"
FIXTURE = Path(__file__).parent / "settings/EtgFacadeMenuFixture.java"


def _facade_source(path):
    facade = FACADE.read_text(encoding="utf-8")
    # Copy the actual fields and the entire menu/icon method block. Omit only
    # unrelated ExteraConfig storage/search/config migrations; their synthetic
    # seams do not implement any menu cache/sanitize/save policy.
    fields = facade[facade.index("    private static final ArrayList<Integer> mainMenuLayout"):facade.index("    private ExteraConfig()")]
    fields = re.sub(r"    private static final SearchEngine yandexSearchEngine =[\s\S]*?;\n", "", fields)
    menu = facade[facade.index("    public static ArrayList<Integer> getDefaultMainMenuLayout()"):facade.index("    public static PreferencesUtils.BackupItem[] getBackupKeys()")]
    lifecycle = "\n".join(java_block(facade, signature) for signature in ("public static void loadConfig()", "public static void reloadConfig()", "public static void init()"))
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text("""package com.exteragram.messenger;
import java.util.*;
import app.exteraless.drawer.MainMenuLayout;
import app.exteraless.drawer.MainMenuItem;
import app.exteraless.icons.IconPacksConfig;
import app.exteraless.appearance.AppearanceConfig;
public final class ExteraConfig {
    private static void ensureLoaded() { AppearanceConfig.ensureLoaded(); }
    private static void migrateProxyConditions() {}
""" + fields + menu + lifecycle + "\n}", encoding="utf-8")
    return path


@pytest.fixture(scope="module")
def facade_jvm(tmp_path_factory):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches/modules-2/files-2.1"
    gson = cached_jar(cache, "com.google.code.gson", "gson", "2.14.0")
    if not gson and os.environ.get("SETTINGS_TEST_GSON_JAR"):
        candidate = Path(os.environ["SETTINGS_TEST_GSON_JAR"])
        if candidate.name == "gson-2.14.0.jar" and candidate.is_file():
            gson = candidate
    if not gson:
        pytest.skip("Project Gson 2.14.0 required in Gradle cache or SETTINGS_TEST_GSON_JAR")
    out = tmp_path_factory.mktemp("etg-facade-menu")
    production = (BACKUP / "EtgBackup.java").read_text(encoding="utf-8")
    stubs = _stub_sources(out, production)
    # Icon storage seam preserves mutable-copy reads and explicit ordered saves;
    # the real facade decides when either operation happens. No icon files.
    icon = next(p for p in stubs if p.name == "IconPacksConfig.java")
    code = icon.read_text(encoding="utf-8")
    code = code[:code.rfind("}")] + """
    private static java.util.List<String> active = new java.util.ArrayList<>();
    public static int reads, writes;
    public static java.util.List<String> getActivePackIds() { ConfigItem.assertOwner(); reads++; return new java.util.ArrayList<>(active); }
    public static void setActivePackIds(java.util.List<String> values) { ConfigItem.assertOwner(); writes++; active = new java.util.ArrayList<>(values); }
    public static java.util.List<String> nativeActive() { return new java.util.ArrayList<>(active); }
    public static void resetCounters() { reads = writes = 0; }
}\n"""
    icon.write_text(code, encoding="utf-8")
    source = _facade_source(out / "com/exteragram/messenger/ExteraConfig.java")
    inputs = [BACKUP / "EtgBackup.java", BACKUP / "EtgBackupReader.java", BACKUP / "InvisibleEncryptor.java", FIXTURE, source, *stubs]
    subprocess.run([javac, "-encoding", "UTF-8", "-cp", str(gson), "-d", str(out), *map(str, inputs)], check=True, timeout=30)
    return java, os.pathsep.join(map(str, (out, gson)))


@pytest.mark.parametrize("scenario", ["signatures", "clean-read", "clean-save", "dirty-draft", "normalized-noop", "valid-dirty-sanitize", "defaults-nav", "ensure-settings", "icons-reload"])
def test_etg_facade_menu(facade_jvm, tmp_path, scenario):
    java, cp = facade_jvm
    subprocess.run([java, "-ea", "-cp", cp, "app.exteraless.backup.EtgFacadeMenuFixture", scenario, str(tmp_path)], check=True, timeout=30)
