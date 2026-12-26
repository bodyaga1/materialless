"""Exhaustive actual overflow/drawer separator parity with synthetic menu availability."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
DRAWER = ROOT / "TMessagesProj/src/main/java/app/exteraless/drawer"
FIXTURE = Path(__file__).parent / "settings/MainMenuGapMatrixFixture.java"


@pytest.fixture(scope="module")
def gap_jvm(tmp_path_factory):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    helper = (DRAWER / "MainMenuHelper.java").read_text(encoding="utf-8")
    drawer = (DRAWER / "DrawerMenuView.java").read_text(encoding="utf-8")
    records = helper[helper.index("    public record MenuContext("):helper.index("    // ---- меню «⋮» ----")]
    # Full actual overflow gap, ordinary/group/public-plugin, long-click and
    # drawer resolvers, without copying their ordering logic into the fixture.
    paths = helper[helper.index("    // ---- меню «⋮» ----"):helper.index("    // ---- сам резолвер ----")]
    rebuild = java_block(drawer, "public void rebuildMenu(")
    source = FIXTURE.read_text(encoding="utf-8").replace("//ACTUAL_RECORDS", records).replace(
        "//ACTUAL_HELPER_PATHS", paths).replace("//ACTUAL_DRAWER_REBUILD", rebuild)
    source = source.replace("app.exteraless.plugins.menus.MenuInjector", "MenuInjector")
    output = tmp_path_factory.mktemp("menu-gap-matrix")
    path = output / FIXTURE.name
    path.write_text(source, encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", str(output), str(DRAWER / "MainMenuItem.java"),
                    str(path)], check=True, timeout=30)
    return java, output


@pytest.mark.parametrize("scenario", ["known", "matrix", "null-action", "context-public-plugin"])
def test_main_menu_gap_matrix(gap_jvm, scenario):
    java, output = gap_jvm
    subprocess.run([java, "-ea", "-Xmx256m", "-cp", str(output), "MainMenuGapMatrixFixture", scenario],
                   check=True, timeout=30)
