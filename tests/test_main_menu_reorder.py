"""Exhaustive positional subset merging using the full real pure drawer helper."""
from pathlib import Path
import shutil
import subprocess

import pytest

ROOT = Path(__file__).resolve().parents[1]
DRAWER = ROOT / "TMessagesProj/src/main/java/app/exteraless/drawer"
FIXTURE = Path(__file__).parent / "settings/MainMenuReorderFixture.java"


@pytest.fixture(scope="module")
def reorder_jvm(tmp_path_factory):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    output = tmp_path_factory.mktemp("main-menu-reorder")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", str(output),
                    str(DRAWER / "MainMenuItem.java"), str(DRAWER / "MainMenuReorder.java"),
                    str(FIXTURE)], check=True, timeout=30)
    return java, output


@pytest.mark.parametrize("scenario", ["known", "stale-invalid", "visible-exhaustive", "hidden-exhaustive"])
def test_main_menu_reorder(reorder_jvm, scenario):
    java, output = reorder_jvm
    subprocess.run([java, "-ea", "-Xmx128m", "-cp", str(output),
                    "MainMenuReorderFixture", scenario], check=True, timeout=30)
