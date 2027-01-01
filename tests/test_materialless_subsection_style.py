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
    direct_group = java_block(recycler, "public int getSettingsGroupSeed(")
    assert "getSettingsGroupSeed(child, null)" in direct_group
    group = java_block(recycler, "private int getSettingsGroupSeed(")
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
    assert "Objects.equals(appliedSettingsGroupSeeds.get(child), getSettingsGroupSeed(child, cursor))" in layout
    assert layout.index("cursor.reset();") < layout.index("applySettingsStyle(child);")
    for name in ("MaterialSettingsListActivity", "FloatingDockSettingsActivity"):
        source = (JAVA / f"app/exteraless/settings/{name}.java").read_text()
        assert "setSettingsGroupTypes(T_HEADER, T_SWITCH, T_VALUE)" in source
    for name in ("OpenExteraAppNavigationActivity", "SnowParticlesActivity", "InlineResultsActivity", "MessageSwipeSettingsActivity"):
        source = (JAVA / f"app/exteraless/settings/{name}.java").read_text()
        assert "setUniversalSettingsGroupStyles()" in source


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_appearance_composite_rows_and_preview_use_live_section_palette(tmp_path):
    """Run the actual Appearance adapter's type dispatch and the shared seed helper."""
    import re
    source = (JAVA / "app/exteraless/settings/OpenExteraAppearanceActivity.java").read_text()
    base = (JAVA / "tw/nekomimi/nekogram/settings/BaseNekoSettingsActivity.java").read_text()
    adapter = java_block(source, "public int getItemViewType(int position)")
    extras = java_block(source, "protected int[] materiallessExtraSectionTypes()")
    fields = sorted(set(re.findall(r"position == (\w+)", adapter)))
    constants = "\n".join(re.findall(r"(?:public|private) static final int TYPE_\w+ = \d+;", source + base))
    standard_types = re.search(r"int\[\] standardTypes = \{[^}]+\};", base).group()
    harness = tmp_path / "AppearancePaletteProbe.java"
    harness.write_text("""
import java.util.*;
import app.exteraless.settingslist.SettingsSectionStyle;
class AppearancePaletteProbe {
""" + constants + "\n" + "\n".join(f"int {field} = -1;" for field in fields) +
        "\n" + adapter + "\n" + extras + """
    int seed(int position, int count) {
        """ + standard_types + """
        int[] custom = materiallessExtraSectionTypes();
        int[] group = Arrays.copyOf(standardTypes, standardTypes.length + custom.length);
        System.arraycopy(custom, 0, group, standardTypes.length, custom.length);
        return SettingsSectionStyle.seedForRow(position,count,this::getItemViewType,TYPE_HEADER,group);
    }
    void verify(boolean expanded) {
        chatListHeaderRow = 0;
        chatListPreviewRow = 1;
        foldersHeaderRow = 3;
        foldersPreviewRow = 4;
        linksHeaderRow = 6;
        appearanceHeaderRow = 9;
        fabShapeRow = 10;
        md3GroupRow = 12;
        int next = 13;
        if (expanded) {
            md3LoadingRow = next++;
            md3SliderRow = next++;
            md3SwitchRow = next++;
        }
        iosGroupRow = next++;
        if (expanded) {
            iosNavBarRow = next++;
            iosChatHeaderRow = next++;
        }
        next++; // gooey avatar: default check type
        int customThemesRow = next++;
        appearanceDividerRow = next++;
        sectionsHeaderRow = next++;
        sectionRadiusRow = next++;
        int separateHeadersRow = next++;
        sectionsDividerRow = next++;
        int color = seed(fabShapeRow,next);
        expect(color >= 0);
        // All visible rows under General Appearance, including expanded controls,
        // are the same color. No locale/label/state dependent hash is used.
        for(int p = fabShapeRow; p <= customThemesRow; p++) expect(seed(p,next) == color);
        expect(seed(1,next) == seed(2,next) && seed(1,next) != color);
        expect(seed(4,next) == seed(5,next) && seed(4,next) != color);
        expect(seed(appearanceHeaderRow,next) == -1);
        expect(seed(appearanceDividerRow,next) == -1);
        expect(seed(sectionRadiusRow,next) == seed(separateHeadersRow,next));
        expect(seed(sectionRadiusRow,next) != color);
    }
    static void expect(boolean b) { if(!b)throw new AssertionError(); }
    public static void main(String[] args) {
        new AppearancePaletteProbe().verify(false);
        new AppearancePaletteProbe().verify(true);
    }
}
""")
    helper = JAVA / "app/exteraless/settingslist/SettingsSectionStyle.java"
    subprocess.run(["javac", "-d", str(tmp_path), str(helper), str(harness)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "AppearancePaletteProbe"], check=True)


def test_custom_preferences_opt_in_but_preserve_previews_and_classic_mode():
    base = (JAVA / "tw/nekomimi/nekogram/settings/BaseNekoSettingsActivity.java").read_text()
    setup = java_block(base, "public View createView(Context context)")
    assert "if (usesMateriallessSectionColors())" in setup
    assert "materiallessExtraTypes = materiallessExtraSectionTypes()" in setup
    assert "setSettingsGroupTypes(TYPE_HEADER, groupTypes)" in setup
    backgrounds = java_block(base, "protected void applySectionBackground(")
    assert "if (listView.hasMaterialSettings())" in backgrounds
    assert "for (int type : materiallessExtraTypes)" in backgrounds
    assert "instanceof android.graphics.drawable.ColorDrawable" in backgrounds
    assert backgrounds.index("for (int type : materiallessExtraTypes)") < backgrounds.index("int radiusDp")
    for screen, types in (
        ("OpenExteraAppearanceActivity", ("TYPE_FAB_SHAPE", "TYPE_EXPANDABLE_SWITCH", "TYPE_ROUND_CHECK", "TYPE_SECTION_SLIDER")),
        ("OpenExteraChatsActivity", ("TYPE_STICKER_SIZE", "TYPE_STICKER_SHAPE", "TYPE_SET_REACTION", "TYPE_EXPANDABLE_SWITCH", "TYPE_ROUND_CHECK")),
        ("OpenExteraAyuMomentsActivity", ("TYPE_EXPANDABLE_SWITCH", "TYPE_ROUND_CHECK")),
        ("OpenExteraGeneralActivity", ("TYPE_SLIDE",)),
        ("MessageMotionSettingsActivity", ("TYPE_PREVIEW",)),
    ):
        src = (JAVA / f"app/exteraless/settings/{screen}.java").read_text()
        custom = java_block(src, "protected int[] materiallessExtraSectionTypes()")
        assert all(t in custom for t in types)
    for name in ("FabShapeCell", "ChatListPreviewCell"):
        src = (JAVA / f"app/exteraless/appearance/{name}.java").read_text()
        refresh = java_block(src, "public void invalidate()")
        assert "if (!org.telegram.ui.Components.RecyclerListView.isMaterialSettingsRow(this))" in refresh
        assert refresh.index("isMaterialSettingsRow(this)") < refresh.index("setBackgroundColor")
        assert "isMaterialSettingsRow(this)" in java_block(src, "protected void onDraw(Canvas canvas)")
    recycler = (JAVA / "org/telegram/ui/Components/RecyclerListView.java").read_text()
    universal = java_block(recycler, "public void setUniversalSettingsGroupStyles()")
    assert all(t in universal for t in ("VIEW_TYPE_CUSTOM,", "VIEW_TYPE_SLIDE,", "VIEW_TYPE_INTSLIDE"))
    snow = (JAVA / "app/exteraless/settings/SnowParticlesActivity.java").read_text()
    assert "if (!org.telegram.ui.Components.RecyclerListView.materialSettingsEnabled())" in snow
