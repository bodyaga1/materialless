"""Measured layout policies and native accessibility guardrails."""
import shutil
import subprocess
from pathlib import Path
import pytest
from java_source import java_block

BASE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/onboarding"

def test_measured_viewport_policy(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    source = (BASE / "MateriallessOnboardingActivity.java").read_text(encoding="utf-8")
    footer = java_block(source, "private static boolean canPinFooter(")
    preview = java_block(source, "private static boolean canPinPreview(")
    art = java_block(source, "private static boolean shouldPutWelcomeArtBeforeActions(")
    harness = """
public class ViewportHarness {
    static int dp(int d) { return d; }
    static void expect(boolean b) { if (!b) throw new AssertionError(); }
""" + footer + "\n" + preview + "\n" + art + """
    public static void main(String[] args) {
        expect(!canPinFooter(320, 900, 140, 1));
        expect(!canPinFooter(520, 360, 140, 1));
        expect(!canPinFooter(420, 800, 140, 2));
        expect(!canPinFooter(420, 620, 280, 1));
        expect(canPinFooter(420, 700, 140, 1.15f));
        expect(!canPinPreview(420, 700, 140));
        expect(!canPinPreview(420, 800, 230));
        expect(canPinPreview(420, 820, 140));
        expect(shouldPutWelcomeArtBeforeActions(720, 1));
        expect(shouldPutWelcomeArtBeforeActions(550, 1.15f));
        expect(!shouldPutWelcomeArtBeforeActions(480, 1));
        expect(!shouldPutWelcomeArtBeforeActions(360, 1));
        expect(!shouldPutWelcomeArtBeforeActions(820, 2));
    }
}
"""
    java = tmp_path / "ViewportHarness.java"
    java.write_text(harness, encoding="utf-8")
    subprocess.run(["javac", "-d", str(tmp_path), str(java)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "ViewportHarness"], check=True)

def test_single_scroll_fallback_and_accessible_preview():
    host = (BASE / "MateriallessOnboardingActivity.java").read_text(encoding="utf-8")
    prefs = (BASE / "OnboardingPersonalization.java").read_text(encoding="utf-8")
    assert "screen.getHeight() - screen.getPaddingTop() - screen.getPaddingBottom()" in host
    assert "scrollContent.addView(header" in host and "scrollContent.addView(footer" in host
    assert "scrollContent.indexOfChild(welcomeArt)" in host
    assert "jumpToActions.setVisibility(!pinFooter && page != WELCOME" in host
    assert "previewPinned = pinPreview" in host and "body.setAccessibilityPaneTitle" in host
    assert "quickPreviewLink.setVisibility(pinned" in prefs
    assert "advancedPreviewLink = previewReturn" in prefs
    assert "ACTION_ACCESSIBILITY_FOCUS" in prefs and "toggle.setMinHeight(dp(48))" in prefs
    assert "text.setContentDescription(title)" in prefs and "info.setChecked(host.isSelected())" in prefs
