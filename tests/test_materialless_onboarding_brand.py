"""Source guardrails for the native brand illustration and welcome choices."""
from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "TMessagesProj/src/main/java/app/exteraless/onboarding"
HOST = BASE / "MateriallessOnboardingActivity.java"
HERO = BASE / "OnboardingHeroView.java"


def test_bloom_uses_real_brand_and_two_bubbles_without_assuming_dock_or_import():
    asset = ROOT / "TMessagesProj/src/main/res/drawable-nodpi/logo_flower_transparent.png"
    assert asset.read_bytes().startswith(b"\x89PNG\r\n\x1a\n")
    source = HERO.read_text(encoding="utf-8")
    welcome = java_block(source, "private void drawWelcome(")
    assert "R.drawable.logo_flower_transparent" in source and "brandMark.draw(c)" in source
    assert welcome.count("bubble(c,") == 2 and "flower(c," in welcome
    assert "bloomShape(c," in welcome and "signatureDock(" not in source
    assert "dock = false" in source and "dock" not in welcome.split("// Large, contrasting")[0]
    assert welcome.index("c.restoreToCount(save);") < welcome.index("flower(c,")
    draw = java_block(source, "protected void onDraw(")
    assert "c.clipPath(clipping)" in draw and "p.setShader(backdrop)" in draw
    assert "new LinearGradient" not in draw
    assert "PlayerColors.fromTheme(provider)" in source
    assert "setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO)" in source
    assert "ValueAnimator" not in source and "postInvalidate" not in source
    ready = java_block(source, "private void drawReady(")
    assert "flower(c," in ready
    assert "check(c," not in ready
    transfer = java_block(source, "private void drawPlugins(")
    assert "rtl()" in transfer and "flower(c," in transfer
    assert "document(c," in transfer and "check(c," not in transfer
    assert transfer.index("c.restoreToCount(save);") < transfer.index("flower(c,")


def test_welcome_actions_are_persistent_and_art_is_an_illustration():
    source = HOST.read_text(encoding="utf-8")
    create = java_block(source, "public View createView(")
    chrome = java_block(source, "private void updateChrome()")
    assert "footer.addView(primary" in create
    assert create.index("scrollContent.addView(body") < create.index("scrollContent.addView(welcomeArt") < create.index("scrollContent.addView(footer")
    assert "footer.addView(skip" in create and "entryUtilities.addView(bringPlugins" in create
    assert "entryUtilities.addView(cloudSettings" in create
    assert "if (page == WELCOME && !fromSettings) requestExit(false)" in create
    assert "if (page == WELCOME && !fromSettings) nextPage()" in create
    bring = create.split("bringPlugins.setOnClickListener(v -> {", 1)[1].split("});", 1)[0]
    assert bring.index("if (v != bringPlugins) return;") < bring.index("onExplicitReadingInteraction();") < bring.index("openMigrationFromWelcome();")
    cloud = create.split("cloudSettings.setOnClickListener(v -> {", 1)[1].split("});", 1)[0]
    assert cloud.index("if (v != cloudSettings) return;") < cloud.index("onExplicitReadingInteraction();") < cloud.index("requestCloudSettings();")
    classic = create.split("classicIntro.setOnClickListener(v -> {", 1)[1].split("});", 1)[0]
    assert classic.index("if (v != classicIntro) return;") < classic.index("onExplicitReadingInteraction();") < classic.index("requestExit(true);")
    for listener in (bring, cloud, classic):
        assert listener.index("page != WELCOME") < listener.index("onExplicitReadingInteraction();")
        assert listener.index("!v.isShown() || !v.isEnabled()") < listener.index("onExplicitReadingInteraction();")
    assert "bringPlugins.setVisibility(atEntry ? View.VISIBLE : View.GONE)" in chrome
    assert "R.string.OBFlowArtCaption" in source
    assert "A glimpse of materialless" in (ROOT / "TMessagesProj/src/main/res/values/strings_oe_onboarding_flow.xml").read_text()
    assert "reorderInlineFooter" in source and "shouldPutWelcomeArtBeforeActions" in source
    assert "scene == OnboardingHeroView.WELCOME ? WRAP_CONTENT : 208" in source
    assert "calculateContrast(colors.primary, colors.canvas) >= 4.5" in source
