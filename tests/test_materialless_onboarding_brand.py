"""Source guardrails for the native brand illustration and welcome choices."""
from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding"
HOST = BASE / "MateriallessOnboardingActivity.java"
HERO = BASE / "OnboardingHeroView.java"


def test_existing_brand_and_real_dock_art_are_used():
    asset = ROOT / "TMessagesProj/src/main/res/drawable-nodpi/logo_flower_transparent.png"
    assert asset.read_bytes().startswith(b"\x89PNG\r\n\x1a\n")
    source = HERO.read_text(encoding="utf-8")
    welcome = java_block(source, "private void drawWelcome(")
    assert "R.drawable.logo_flower_transparent" in source and "brandMark.draw(c)" in source
    for glyph in ("ICON_CHATS", "ICON_CONTACTS", "ICON_SETTINGS", "ICON_PROFILE"):
        assert "FloatingDockIcons." + glyph in source
    assert "flower(c," in welcome and "bubble(c," in welcome and "signatureDock(c," in welcome
    assert "phone(c," not in welcome
    draw = java_block(source, "protected void onDraw(")
    assert "c.clipPath(clipping)" in draw and "p.setShader(backdrop)" in draw
    assert "new LinearGradient" not in draw
    assert "setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO)" in source
    ready = java_block(source, "private void drawReady(")
    assert "flower(c," in ready
    assert "signatureDock(c," not in ready and "check(c," not in ready
    transfer = java_block(source, "private void drawPlugins(")
    assert "LAYOUT_DIRECTION_RTL" in transfer and "flower(c," in transfer


def test_welcome_actions_are_persistent_and_art_is_an_illustration():
    source = HOST.read_text(encoding="utf-8")
    create = java_block(source, "public View createView(")
    chrome = java_block(source, "private void updateChrome()")
    assert "footer.addView(primary" in create
    assert "alternatives.addView(skip" in create and "alternatives.addView(bringPlugins" in create
    assert "bringPlugins.setOnClickListener(v -> openMigrationFromWelcome())" in create
    assert "bringPlugins.setVisibility(atEntry ? View.VISIBLE : View.GONE)" in chrome
    assert "R.string.OBWelcomeArtCaption" in source
    assert "Illustration of customization options" in (ROOT / "TMessagesProj/src/main/res/values/strings_oe_onboarding.xml").read_text()
    assert "scene == OnboardingHeroView.WELCOME ? WRAP_CONTENT : 208" in source
    assert "calculateContrast(colors.primary, colors.canvas) >= 4.5" in source
