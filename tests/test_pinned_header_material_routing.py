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
    assert "originalTelegramHeaders()" in java_block(CHAT, "private boolean useSavedHeaderActions()")
    assert "originalTelegramHeaders()" in java_block(CHAT, "private boolean canShowCenteredTitle(")


def test_original_header_uses_flat_theme_toolbar_and_top_rows_without_touching_composer():
    bar = (ROOT / "org/telegram/ui/ActionBar/ActionBar.java").read_text()
    native = java_block(bar, "public void setupNativeHeader()")
    assert "glassMode = false;" in native
    assert "glassDrawable = glassDrawableBack = glassDrawableMenu = null" in native
    assert "ThemeBind.backgroundColor(this, Theme.key_actionBarDefault" in native
    assert "menu.setGlassMode(false)" in native
    assert "menu.setTranslationX(0)" in native
    assert "originalTelegramHeaders()" in CHAT[CHAT.index("actionBar.setupNativeHeader()")-140:CHAT.index("actionBar.setupNativeHeader()")]
    assert "topPanelLayout.setNativeHeaderStyle(true);" in CHAT
    route = java_block(STACK, "public void setNativeHeaderStyle(")
    assert "backgroundDrawable = null" in route
    assert "nativeHeaderStyle ? 0f" in java_block(STACK, "private void checkBoundsAndClipping()")
    dispatch = java_block(STACK, "protected void dispatchDraw(")
    assert "Theme.key_chat_topPanelBackground" in dispatch
    assert "canvas.drawRect(clipRectF, panelPaint)" in dispatch
    assert "else if (backgroundDrawable != null" in dispatch
    assert "originalTelegramHeaders()" in java_block(CHAT, "private void setupHeaderMenuOverlay(")
    assert "originalTelegramHeaders() ? 0 : padding" in java_block(CHAT, "private float getTopPanelHeightWithPadding(")
    # Composer's independent styling, glass factory and blur preferences remain in place.
    assert "chatInputViewsContainer.setInputIslandBubbleDrawable" in CHAT
    assert "chatInputViewsContainer.setUnderKeyboardBackgroundDrawable" in CHAT
    assert "originalTelegramHeaders()" in java_block(HELPER, "public static boolean isSeparateControlsStyle()")
