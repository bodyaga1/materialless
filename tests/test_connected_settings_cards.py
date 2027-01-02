"""Pure geometry and production wiring for coherent settings sections."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"

@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_settings_card_layout_hierarchy_and_user_radius(tmp_path):
    source = JAVA / "app/exteraless/settingslist/SettingsCardLayout.java"
    harness = tmp_path / "CardGeometry.java"
    harness.write_text(r'''
import app.exteraless.settingslist.SettingsCardLayout;
class CardGeometry {
    static void expect(boolean v){if(!v)throw new AssertionError();}
    public static void main(String[] args) {
        expect(SettingsCardLayout.CONNECTED_GAP == 2);
        expect(SettingsCardLayout.SIDE_INSET == 14);
        for(int radius : new int[]{0,2,6,20,28,40}) {
            expect(SettingsCardLayout.radius(radius,true)==radius);
            expect(SettingsCardLayout.radius(radius,false)==Math.min(radius,6));
        }
        for(boolean large : new boolean[]{false,true}) {
            int primary=SettingsCardLayout.minimumHeight(large,true,true);
            int detail=SettingsCardLayout.minimumHeight(large,false,true);
            int toggle=SettingsCardLayout.minimumHeight(large,false,false);
            expect(primary>detail && detail>toggle && toggle>=48);
            expect(SettingsCardLayout.iconSize(large,true,false)>SettingsCardLayout.iconSize(large,false,false));
            expect(SettingsCardLayout.iconSize(large,true,true)==34);
            expect(SettingsCardLayout.titleSize(large,true)>SettingsCardLayout.titleSize(large,false));
        }
        expect(SettingsCardLayout.minimumHeight(true,true,true)>SettingsCardLayout.minimumHeight(false,true,true));
        expect(SettingsCardLayout.minimumHeight(true,false,false)>SettingsCardLayout.minimumHeight(false,false,false));
        for(String key: new String[]{"interface","messages","privacy","plugins","updates","profileStudio"})
            expect(SettingsCardLayout.primaryCategory(key));
        for(String key: new String[]{null,"about","source","channel","activeInstallStats","tapVibration"})
            expect(!SettingsCardLayout.primaryCategory(key));
        expect(SettingsCardLayout.iconShape(true)==0 && SettingsCardLayout.iconShape(false)==1);
    }
}
''')
    subprocess.run(["javac", "-d", str(tmp_path), str(source), str(harness)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "CardGeometry"], check=True)


def test_connected_shapes_are_bound_only_in_settings_and_reused_on_every_holder_bind():
    screen = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    pref = (JAVA / "app/exteraless/settingslist/ExpressivePreference.java").read_text()
    style = (JAVA / "app/exteraless/settingslist/ExpressiveStyle.java").read_text()
    legacy = (JAVA / "org/telegram/ui/Cells/MaterialRowStyle.java").read_text()
    recycler = (JAVA / "org/telegram/ui/Components/RecyclerListView.java").read_text()
    bind = java_block(screen, "public void onBindViewHolder(")
    assert 'cell.setEmphasis(row.expanded != null || SettingsCardLayout.primaryCategory(row.key))' in bind
    assert bind.index("cell.setEmphasis(") < bind.index("cell.bind(row.icon")
    assert 'row.key == null ? "disclosure:" + row.title : row.key' in bind
    pref_bind = java_block(pref, "public void bind(int icon, String label, String description, boolean first, boolean last, boolean checked, int style)")
    assert "applyGeometry(hasDescription, first)" in pref_bind
    assert "SettingsCardLayout.radius(radius, first)" in pref_bind
    assert "SettingsCardLayout.radius(radius, last)" in pref_bind
    geometry = java_block(pref, "private void applyGeometry(")
    assert "SettingsCardLayout.CONNECTED_GAP" in geometry
    assert "narrow && check ? GONE : VISIBLE" in geometry
    assert "SettingsCardLayout.iconSize(large, emphasized, narrow)" in geometry
    assert "SettingsCardLayout.minimumHeight(large, emphasized, hasDescription)" in geometry
    colors = java_block(pref, "public void updateColors()")
    assert "settingsPreferenceBadge(accent, emphasized)" in colors
    assert "readableInk(colors.text, fill)" in colors
    assert "secondaryOn(fill)" in colors
    assert "SectionShapeDrawable" in java_block(style, "public static Drawable settingsPreferenceBadge(")
    badge = java_block(legacy, "public static void badge(ImageView icon, ExpressiveStyle colors, int seed)")
    assert "list.hasSettingsGroupStyles()" in badge
    assert "settingsPreferenceBadge(accent, false)" in badge
    assert "settingsBadge(seed, accent)" in badge  # non-opt-in screens are deliberately untouched
    assert "materialSettings && settingsGroupRowTypes != null" in java_block(recycler, "public boolean hasSettingsGroupStyles()")
