"""Regression for the real compact message-reaction menu and its narrow slot geometry."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
UI = JAVA / "org/telegram/ui"
COMPONENTS = UI / "Components"
STRIP = COMPONENTS / "ReactionsContainerLayout.java"


def test_compact_reaction_strip_uses_action_menu_surface_and_real_expand():
    strip = STRIP.read_text()
    chat = (UI / "ChatActivity.java").read_text()
    scrim = (COMPONENTS / "ChatScrimPopupContainerLayout.java").read_text()
    assert "reactionsLayout.setCompactMessageMenu(compactReactions)" in chat
    # Actual reaction strip and popup share the exact themed background provider.
    assert "popupLayout.setBackground(scrimBlur3Factory.create(popupLayout, true)" in chat
    assert "reactionsLayout.setCompactMenuBackground(popupLayout, scrimBlur3Factory,\n                                BlurredBackgroundProviderImpl.messageMenuBackground(resourceProvider))" in chat
    assert "factory.create(this, true).setColorProvider(provider)" in java_block(strip, "public void setCompactMenuBackground(")
    assert "Theme.key_actionBarDefaultSubmenuBackground" in java_block(strip, "private void applyCompactMenuColors()")
    assert "Theme.key_actionBarDefaultSubmenuItemIcon" in java_block(strip, "private void applyCompactMenuColors()")
    assert "panelOutline" not in strip
    assert "PlayerColors" not in strip
    assert "compactActionMenu.hasExpressiveActions()" in strip
    assert "ActionBarPopupWindow.MENU_CORNER_DP : 12" in strip
    assert "Math.min(radius, rect.width() / 2f)" in strip
    assert "bgPaint.setColor(ActionBarPopupWindow.expressiveSurfaceColor(resourcesProvider))" in strip
    assert "GlassMenuHelper.draw(compactMenuBackground, canvas, rect, radius, bgPaint.getAlpha());" in strip
    assert "if (hasStar && !compactMessageMenu)" in strip
    # Parent gives the real popup content width to the same strip we render, not screen-width guesses.
    assert "reactionsLayout.fitCompactMessageMenu(contentWidth)" in scrim
    assert "compactReactionCount(available, dp(36), extraSlots)" in java_block(strip, "public void fitCompactMessageMenu(")
    assert "compactSlotWidth(available, getItemCount(), getPosition(child), dp(36))" in strip
    assert "LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR" in java_block(strip, "public void setCompactMessageMenu(")
    icon = java_block(strip, "public RecyclerView.ViewHolder onCreateViewHolder(")
    assert "getContext().getResources()" in icon
    assert ".getDrawable(R.drawable.ic_arrow_drop_down).mutate()" in icon
    assert "ImageView.ScaleType.CENTER_INSIDE" in icon
    assert "customEmojiReactionsIconView.setPadding(dp(6), dp(6), dp(6), dp(6))" in icon
    assert "LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER)" in icon
    assert "showCustomEmojiReactionDialog()" in icon
    assert "AccDescrExpandPanel" in icon
    packs = (JAVA / "app/exteraless/icons/BaseIconPacks.java").read_text()
    for pack in ("remix", "solar"):
        assert f"R.drawable.ic_arrow_drop_down_{pack}" in packs
    # Restricted/paid/Local Premium logic remains native: allReactionsList still
    # retains the full permitted list, only top-strip visible count changes.
    assert "allReactionsList.addAll(visibleReactionsList)" in java_block(strip, "public void setVisibleReactionsList(")
    assert "if (showCustomEmojiReaction())" in java_block(strip, "public void setVisibleReactionsList(")
    select = java_block(chat, "public void selectReaction(")
    assert "LocalPremiumReactions.shouldHandle(" in select
    assert "visibleReaction.isStar" in select
    assert "toggleLocalPremiumReaction(" in select


@pytest.mark.skipif(not shutil.which("java"), reason="JDK required")
def test_compact_slot_geometry_across_real_widths_and_densities(tmp_path):
    source = STRIP.read_text()
    methods = '\n'.join(java_block(source, name) for name in (
        "static int compactReactionCount(", "static int compactSlotWidth("))
    harness = tmp_path / "ReactionSlots.java"
    harness.write_text('''
class ReactionSlots {
    static final int COMPACT_MESSAGE_REACTION_LIMIT = 5;
''' + methods + '''
    static void check(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        for (float density : new float[]{1f, 1.25f, 1.5f, 2f, 2.625f, 3f, 4f}) {
            int min = Math.round(density * 36);
            for (int dp = 25; dp <= 640; dp++) {
                int available = Math.round(dp * density);
                // One overflow slot is always reserved; optionally a Premium lock too.
                for (int extra = 1; extra <= 2; extra++) {
                    int reactions = compactReactionCount(available, min, extra);
                    check(reactions >= 0 && reactions <= 5);
                    int count = reactions + extra;
                    if (available < extra * min) continue;
                    int[] widths = new int[count];
                    int total = 0;
                    for (int i = 0; i < count; i++) {
                        widths[i] = compactSlotWidth(available, count, i, min);
                        total += widths[i];
                        check(widths[i] >= min);
                    }
                    check(total == available);
                    // Both adapter directions end at precisely the parent bound.
                    int ltr = 0, rtl = available;
                    for (int width : widths) { ltr += width; rtl -= width; }
                    check(ltr == available && rtl == 0);
                    check(widths[count - 1] >= Math.round(density * 34));
                }
            }
            check(compactReactionCount(5 * min, min, 1) == 4);
            check(compactReactionCount(6 * min, min, 1) == 5);
            check(compactReactionCount(2 * min, min, 1) == 1);
            check(compactReactionCount(min, min, 1) == 0);
            // Restricted lists without overflow remain horizontally scrollable,
            // not compressed into an unusable sliver or silently truncated.
            check(compactSlotWidth(2 * min, 4, 3, min) == min);
            check(compactSlotWidth(min / 2, 1, 0, min) == min / 2);
        }
    }
}
''')
    subprocess.run(["java", str(harness)], check=True)
