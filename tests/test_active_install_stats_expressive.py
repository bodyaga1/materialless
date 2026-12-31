"""Approved statistics hero uses only real aggregate counts and preserves privacy controls."""
from pathlib import Path
import shutil
import subprocess
import tempfile

import pytest
from java_source import java_block

UI = (Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/settings/MateriallessStatsActivity.java").read_text()


def test_statistics_ui_wires_actual_counts_and_privacy_controls():
    create = java_block(UI, "public View createView(Context context)")
    show = java_block(UI, "private void showCounts(")
    assert 'addItem(MENU_REFRESH, R.drawable.msg_retry' in create
    assert 'refreshCounts(true)' in create
    assert "activeRatio(value.active24h, value.active30d)" in show
    assert "activeRatio(value.active7d, value.active30d)" in show
    assert 'dayRatio < 0f ? "—"' in show
    assert 'NumberFormat.getPercentInstance().format(dayRatio)' in show
    assert "fontScale > 1.25f" in create
    assert "setVisibility(privacyExpanded ? View.VISIBLE : View.GONE)" in create
    assert "this::changeConsent" in create
    assert "ActiveInstallStats.setConsent(false)" in java_block(UI, "private void changeConsent()")
    assert "ActiveInstallStats.retryDeletion()" in java_block(UI, "private void changeConsent()")
    refresh = java_block(UI, "private void refreshCounts(boolean force)")
    assert "showCounts(value)" in refresh
    assert "displayedCounts.asOf" in refresh  # retain and date last successful reading


@pytest.mark.skipif(not shutil.which("java"), reason="Java source launcher required")
def test_ratio_zero_invalid_and_very_large_counts():
    method = java_block(UI, "static float activeRatio(")
    harness = """
class ActiveRatioTest {
    // METHOD
    public static void main(String[] args) {
        assert Math.abs(activeRatio(22, 26) - 22f / 26) < 0.00001f;
        assert activeRatio(26, 26) == 1f;
        assert activeRatio(0, 26) == 0f;
        assert activeRatio(0, 0) < 0f;
        assert activeRatio(1, 0) < 0f;
        assert activeRatio(27, 26) < 0f;
        assert activeRatio(-1, 26) < 0f;
        assert activeRatio(0, -26) < 0f;
        assert Math.abs(activeRatio(Long.MAX_VALUE / 2, Long.MAX_VALUE) - .5f) < .00001f;
    }
}
"""
    with tempfile.TemporaryDirectory() as tmp:
        source = Path(tmp) / "ActiveRatioTest.java"
        source.write_text(harness.replace("// METHOD", method))
        subprocess.run(["java", "-ea", str(source)], check=True)
