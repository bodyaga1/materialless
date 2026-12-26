"""Onboarding motion is gated and preview drawing uses cached art data."""
from pathlib import Path
from java_source import java_block
BASE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/onboarding"

def test_no_localization_or_array_allocation_in_preview_draw():
    p = (BASE / "OnboardingPersonalization.java").read_text()
    live = java_block(p, "private final class MiniPreview extends View")
    for signature in ("protected void onDraw(Canvas canvas)", "private void drawSettings(", "private void drawChats("):
        draw = java_block(live, signature)
        assert "getString(" not in draw
        assert "String[]" not in draw and "int[]" not in draw
    swatch = java_block(p, "private final class LayoutSwatch extends View")
    assert "getString(" not in java_block(swatch, "protected void onDraw(Canvas canvas)")
    assert "refreshDrawing()" in p and "onConfigurationChanged(Configuration configuration)" in p
    h = (BASE / "OnboardingHeroView.java").read_text()
    for method in ("private void drawWelcome(", "private void drawAppearance(", "private void drawPlugins("):
        art = java_block(h, method)
        assert "int[]" not in art and "new LinearGradient" not in art
    assert "postInvalidate" not in h and "ValueAnimator" not in h

def test_idempotent_updates_and_motion_lifecycle():
    h = (BASE / "MateriallessOnboardingActivity.java").read_text()
    assert "MaterialMotion.enabled() &&" in h and "animate && pageChanged" in h
    assert "cancelAdaptiveLayout();" in java_block(h, "public void onPause()")
    assert "cancelPageMotion();" in java_block(h, "public void onFragmentDestroy()")
    assert "adaptiveQueued" in java_block(h, "private void queueAdaptiveLayout()")
    chrome = java_block(h, "private void updateChrome()")
    assert "setTextIfChanged(primary" in chrome and "progress[i].getTag()" in chrome
    assert "if (!status.contentEquals(importStatus.getText()))" in chrome
