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
    method = java_block(CHAT, "private boolean pinnedPlateStyle()").replace(
        "app.exteraless.appearance.ChatHeaderUiHelper.", "")
    probe = tmp_path / "PinnedRoutingProbe.java"
    probe.write_text("""
class PinnedRoutingProbe {
    static boolean global;
    static class ActionBar {boolean separate;boolean hasSeparateGlassButtons(){return separate;}}
    ActionBar actionBar = new ActionBar();
    static boolean isSeparateButtonsStyle(){return global;}
    """ + method + """
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        PinnedRoutingProbe p = new PinnedRoutingProbe();
        for(boolean g:new boolean[]{false,true}) for(boolean actual:new boolean[]{false,true}) {
            global=g; p.actionBar.separate=actual;
            check(p.pinnedPlateStyle()==(g||actual));
        }
        p.actionBar=null; check(!p.pinnedPlateStyle());
    }
}""")
    subprocess.run(["javac", "-d", str(tmp_path), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "PinnedRoutingProbe"], check=True)
