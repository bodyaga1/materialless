"""Pin rendering follows the effective header, not independent global blur preferences."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
CHAT = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
STACK = (ROOT / "org/telegram/ui/Components/ChatActivityTopPanelLayout.java").read_text()
HELPER = (ROOT / "app/exteraless/appearance/ChatHeaderUiHelper.java").read_text()


def test_centered_or_saved_header_owns_pinned_surface_and_geometry():
    create = java_block(CHAT, "private void createPinnedMessageView()")
    assert "topPanelLayout.setPinnedMessagePanel(pinnedMessageView)" in create
    assert "topPanelLayout.setSelfDrawnBackground(pinnedMessageView)" in create
    assert "ChatHeaderUiHelper.isSeparateButtonsStyle()" not in create
    assert "pinnedPlateStyle()" in create
    assert "topPanelLayout.setMaterialChatSpacing(pinnedPlateStyle())" in CHAT
    assert "final boolean separate = pinnedPlateStyle();" in java_block(CHAT, "private void checkUi_topPanelLayoutWidth()")
    solid = java_block(CHAT, "private void drawPinnedTextPlate(")
    assert "getHeaderButtonFillColor(themeDelegate)" in solid
    assert "canvas.drawRoundRect(pinnedPlateRect" in solid
    assert "if (view == pinnedMessagePanel) return materialChatSpacing;" in STACK
    owner = java_block(STACK, "private void drawSharedBackground(")
    assert "hasIndependentPlate(entry.item.view)" in owner and "Region.Op.DIFFERENCE" in owner
    assert "if (hasSharedPanel) backgroundDrawable.draw(canvas)" in owner
    align = java_block(HELPER, "public static float getAlignedTopPanelTranslation(")
    assert "panel.hasMaterialChatSpacing()" in align


def test_native_shared_panel_uses_selected_material_without_toggling_blur():
    start = CHAT.index("final boolean nativeTopPanel =")
    end = CHAT.index("topPanelLayout.setBlurredBackground(topPanelBackground)", start)
    setup = CHAT[start:end]
    assert "!app.exteraless.features.BuiltInFeatures.redesignsEnabled()" in setup
    assert "nativeTopPanel ? glassBackgroundDrawableFactory" in setup
    assert "PlateStyle.factory(glassBackgroundDrawableFactoryFrosted, glassBackgroundDrawableFactory)" in setup
    assert "topPanelBackground.setLiquidGlassEffectAllowed(" in setup
    assert "BuiltInFeatures.plateStyle() == app.exteraless.appearance.PlateStyle.LIQUID" in setup
    assert "if (!nativeTopPanel)" in setup
    assert "setGlassSettings" not in setup and "headerPlateBlur()" not in setup


def test_actual_header_predicate_matrix(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    method = java_block(CHAT, "public boolean pinnedPlateStyle()").replace(
        "app.exteraless.appearance.ChatHeaderUiHelper.", "").replace("app.exteraless.features.BuiltInFeatures.", "")
    probe = tmp_path / "PinnedRoutingProbe.java"
    probe.write_text("""
class PinnedRoutingProbe {
    static boolean global, original;
    static boolean originalTelegramHeaders(){return original;}
    static class ActionBar {boolean separate;boolean hasSeparateGlassButtons(){return separate;}}
    ActionBar actionBar = new ActionBar();
    static boolean isSeparateButtonsStyle(){return !original&&global;}
    """ + method + """
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        PinnedRoutingProbe p = new PinnedRoutingProbe();
        for(boolean o:new boolean[]{false,true}) for(boolean g:new boolean[]{false,true}) for(boolean actual:new boolean[]{false,true}) {
            original=o; global=g; p.actionBar.separate=actual;
            check(p.pinnedPlateStyle()==(!o&&g));
        }
        p.actionBar=null; check(!p.pinnedPlateStyle());
    }
}""")
    subprocess.run(["javac", "-d", str(tmp_path), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "PinnedRoutingProbe"], check=True)

def test_all_chat_top_panel_rows_follow_effective_style():
    translate = java_block(CHAT, "private void createTranslateButton(")
    assert "return pinnedPlateStyle();" in translate
    assert "LayoutHelper.MATCH_PARENT, pinnedPlateStyle()" in translate
    assert "final boolean solidPanels = pinnedPlateStyle();" in java_block(CHAT, "private void createTopPanel()")
    assert "final boolean separate = pinnedPlateStyle();" in java_block(CHAT, "private void createAddProfilePictureButton()")
    shared = java_block(STACK, "private void drawSharedBackground(")
    assert "if (materialChatSpacing)" in shared and "getHeaderButtonFillColor(localAppearanceProvider)" in shared
    assert "canvas.drawRoundRect(materialRowRect" in shared
    assert "isActiveCallPanel(entry.item.view)" in shared
    assert "originalTelegramHeaders()" not in java_block(CHAT, "private boolean useSavedHeaderActions()")
    assert "originalTelegramHeaders()" not in java_block(CHAT, "private boolean canShowCenteredTitle(")


def test_original_header_uses_native_glass_toolbar_and_top_rows_without_touching_composer():
    bar = (ROOT / "org/telegram/ui/ActionBar/ActionBar.java").read_text()
    avatar = java_block(HELPER, "public static void setupGlassAvatarContainer(")
    assert "avatarContainer.setGlassMode();" in avatar and "originalTelegramHeaders" not in avatar
    assert "actionBar.setupNativeHeader()" not in CHAT
    setup = java_block(bar, "public void setupGlass(BlurredBackgroundDrawableViewFactory factory,\n")
    assert "glassMode = true;" in setup
    assert "glassDrawableBack = factory.create(this)" in setup and "glassDrawableMenu = factory.create(this)" in setup
    start = CHAT.index("final boolean nativeTopPanel =")
    panel = CHAT[start:CHAT.index("topPanelLayout.setBlurredBackground(topPanelBackground)",start)]
    assert "originalTelegramHeaders()" in panel
    assert "nativeTopPanel ? glassBackgroundDrawableFactory" in panel
    assert "if (!nativeTopPanel)" in panel  # materialless surface preference cannot override original
    assert "nativeHeaderStyle" not in STACK and "setNativeHeaderStyle(true)" not in CHAT
    assert "backgroundDrawable.draw(canvas)" in java_block(STACK, "private void drawSharedBackground(")
    overlay = java_block(CHAT, "private void setupHeaderMenuOverlay(")
    assert "originalTelegramHeaders()" not in overlay and "headerRedesignsEnabled()" in overlay
    assert "getAnimatedHeightWithPadding(padding)" in java_block(CHAT, "private float getTopPanelHeightWithPadding(")
    assert "separate ? app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin() : dp(7)" in java_block(CHAT, "private void checkUi_topPanelLayoutWidth()")
    assert "chatInputViewsContainer.setInputIslandBubbleDrawable" in CHAT
    assert "chatInputViewsContainer.setUnderKeyboardBackgroundDrawable" in CHAT
    assert "originalTelegramHeaders()" in java_block(HELPER, "public static boolean isSeparateControlsStyle()")
