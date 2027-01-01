"""Exercise the dock's real periodic-maintenance methods with a deterministic UI queue."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/app/exteraless/appearance/FloatingDockView.java"


@pytest.fixture(scope="module")
def compiled(tmp_path_factory):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    out = tmp_path_factory.mktemp("dock-window-visibility")
    source = JAVA.read_text(encoding="utf-8")
    signatures = [
        "protected void onAttachedToWindow(", "protected void onDetachedFromWindow(",
        "private void scheduleTick(", "private void tick(",
    ]
    # The base fixture supplies the old no-op visibility callback, so RED on
    # the original source is an executable lifecycle failure, not a missing method.
    signatures += [s for s in ("protected void onWindowVisibilityChanged(",
                               "private boolean canScheduleTick(") if s in source]
    actual = "\n".join(java_block(source, signature) for signature in signatures)
    harness = (ROOT / "tests/dock/DockWindowVisibilityProbe.java").read_text(encoding="utf-8")
    java = out / "DockWindowVisibilityProbe.java"
    java.write_text(harness.replace("// ACTUAL", actual), encoding="utf-8")
    subprocess.run(["javac", "-d", str(out), str(java)], check=True, timeout=30)
    return out


@pytest.mark.parametrize("scenario", [
    "attached-hidden", "initial-hidden", "resume-reconcile", "own-gone",
    "detach-reattach", "thumbnail", "stale-callback",
])
def test_periodic_dock_window_visibility(compiled, scenario):
    subprocess.run(["java", "-cp", str(compiled), "DockWindowVisibilityProbe", scenario],
                   check=True, timeout=30)
