"""Shared subsection palette: stable group colors/shapes and explicit opt-in."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_section_palette_from_the_actual_adapter_types(tmp_path):
    source = JAVA / "app/exteraless/settingslist/SettingsSectionStyle.java"
    harness = tmp_path / "PaletteProbe.java"
    harness.write_text("""
import java.util.*;
import app.exteraless.settingslist.SettingsSectionStyle;
class PaletteProbe {
    static final int HEADER=4, LINK=6, CHECK=3, SHADOW=1, PREVIEW=100;
    static final int[] TYPES={LINK,CHECK};
    static int style(List<Integer> items,int row) {
        return SettingsSectionStyle.seedForRow(row,items.size(),items::get,HEADER,TYPES);
    }
    static void expect(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        int[] seeds={0,5,10,3,2,1,4,6,7,8,9,11};
        for(int i=0;i<seeds.length*2;i++) expect(SettingsSectionStyle.seed(i)==seeds[i%seeds.length]);
        expect(SettingsSectionStyle.seed(-1)==-1);
        var rows=new ArrayList<>(List.of(LINK,SHADOW,HEADER,LINK,CHECK,PREVIEW,CHECK,SHADOW,
            HEADER,LINK,CHECK,SHADOW,HEADER,CHECK,LINK));
        expect(style(rows,-1)==-1&&style(rows,rows.size())==-1);
        expect(style(rows,0)==-1); // standalone preference before first heading
        expect(style(rows,2)==-1&&style(rows,5)==-1&&style(rows,7)==-1); // noncards untouched
        expect(style(rows,3)==0&&style(rows,4)==0&&style(rows,6)==0);
        expect(style(rows,9)==5&&style(rows,10)==5);
        expect(style(rows,13)==10&&style(rows,14)==10);
        // Conditional settings disappearing and a whole subsection moving or being removed.
        rows.remove(4);
        expect(style(rows,3)==0&&style(rows,5)==0&&style(rows,8)==5);
        rows.subList(2,7).clear();
        expect(style(rows,3)==0&&style(rows,4)==0&&style(rows,7)==5);
        expect(style(List.of(LINK,CHECK),1)==-1);
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(source), str(harness)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "PaletteProbe"], check=True)


def test_group_surface_and_icon_use_the_same_seed_and_preserve_unrelated_lists():
    recycler = (JAVA / "org/telegram/ui/Components/RecyclerListView.java").read_text()
    style = (JAVA / "org/telegram/ui/Cells/MaterialRowStyle.java").read_text()
    base = (JAVA / "tw/nekomimi/nekogram/settings/BaseNekoSettingsActivity.java").read_text()
    group = java_block(recycler, "public int getSettingsGroupSeed(")
    assert "settingsGroupRowTypes == null" in group and "getChildAdapterPosition(child)" in group
    assert "TAG_NOT_SECTION" in group and "!materialSettings" in group
    apply = java_block(recycler, "public void applySettingsStyle(")
    assert "appliedSettingsGroupSeeds.put(child, getSettingsGroupSeed(child));" in apply
    surface = java_block(recycler, "protected int getSettingsRowSurface(")
    assert "appliedSettingsGroupSeeds.get(child)" in surface and "colors.settingsAccent(seed)" in surface
    assert "if (seed == null || seed < 0) return surface;" in surface
    label_badge = java_block(style, "public static void badge(ImageView icon, ExpressiveStyle colors, CharSequence label)")
    assert "list.getSettingsGroupSeed(row)" in label_badge
    assert "label.toString().hashCode()" in label_badge
    assert "usesMateriallessSectionColors() { return false; }" in base
    assert "if (usesMateriallessSectionColors())" in base
    adapter_base = (JAVA / "app/exteraless/settings/MateriallessSectionSettingsActivity.java").read_text()
    assert "usesMateriallessSectionColors() { return true; }" in adapter_base
    for name in ("OpenExteraChatsActivity", "OpenExteraAyuMomentsActivity", "OpenExteraAppearanceActivity",
                 "QuickStickersSettingsActivity", "OpenExteraSettingsActivity", "InAppNotificationsSettingsActivity",
                 "MessageMotionSettingsActivity", "OpenExteraOtherActivity", "OpenExteraGlyphActivity",
                 "OpenExteraGeneralActivity", "OpenExteraCloudActivity"):
        source = (JAVA / f"app/exteraless/settings/{name}.java").read_text()
        assert f"class {name} extends MateriallessSectionSettingsActivity" in source
    assert "appliedSettingsGroupSeeds.remove(child)" in java_block(recycler, "public void onChildDetachedFromWindow(")
    layout = java_block(recycler, "protected void onLayout(boolean changed, int l, int t, int r, int b)")
    assert "Objects.equals(appliedSettingsGroupSeeds.get(child), getSettingsGroupSeed(child))" in layout
    for name in ("MaterialSettingsListActivity", "FloatingDockSettingsActivity"):
        source = (JAVA / f"app/exteraless/settings/{name}.java").read_text()
        assert "setSettingsGroupTypes(T_HEADER, T_SWITCH, T_VALUE)" in source
    for name in ("OpenExteraAppNavigationActivity", "SnowParticlesActivity", "InlineResultsActivity", "MessageSwipeSettingsActivity"):
        source = (JAVA / f"app/exteraless/settings/{name}.java").read_text()
        assert "setUniversalSettingsGroupStyles()" in source
