"""Profile customization lives in Studio; move the palette without changing its storage."""
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
ML = JAVA / "app/exteraless"
STUDIO = ML / "settingslist"
SETTINGS = (ML / "settings/MateriallessSettingsActivity.java").read_text()


def test_single_entry_and_deferred_palette_save():
    rows = java_block(SETTINGS, "private void addAppearanceRows()")
    assert 'link("profileStudio"' in rows
    for key in ("centeredProfile", "profileAvatarShape", "profileAvatarFrame", "profileAvatarCrop", "profileAvatarPalette"):
        assert f'"{key}"' not in rows
    editor = (STUDIO / "ProfileStudioEditor.java").read_text()
    colors = java_block(editor, "private void showColors()")
    assert "if (self)" in colors and "ProfileAvatarColorsTitle" in colors
    assert "update(draft.withPalette(!draft.palette()))" in colors
    assert "BuiltInFeatures.setBool" not in colors and "ProfileDesignSync" not in colors
    for method in (java_block(SETTINGS, "private void chooseProfileStudio()"),
                   java_block((JAVA / "org/telegram/ui/ProfileActivity.java").read_text(), "private void showProfileStudio()")):
        assert method.index("ProfileStudioSettings.writeDraft(") < method.index("BuiltInFeatures.setBool(BuiltInFeatures.PROFILE_AVATAR_PALETTE, palette)")
        assert "draft.palette() != initial.palette()" in method
        assert "paletteChanged ? draft.palette() : design.palette()" in method
        assert "if (paletteChanged) BuiltInFeatures.setBool" in method
        assert "draft.crop().encode(), palette, design.hideStar()" in method
    read = java_block((STUDIO / "ProfileStudioSettings.java").read_text(), "public static ProfileStudioDraft readDraft(")
    assert "own.palette()" in read and "self && BuiltInFeatures.profileAvatarPalette()" in read
    preview = (STUDIO / "ProfileStudioPreview.java").read_text()
    assert "photoPalette = self || avatarColors" in preview
    render = java_block(preview, "public void render(")
    assert "avatarColors = draft.palette()" in render and "avatar.isAttachedToWindow()" in render
    assert "!avatarColors && renderer.setAvatarPaletteSeed(0)" in render
    assert "photoPalette::clear" in preview


def run_source(code):
    with tempfile.TemporaryDirectory() as tmp:
        path = Path(tmp) / "Probe.java"
        path.write_text(code)
        subprocess.run(["java", "-ea", str(path)], check=True)


@pytest.mark.skipif(not shutil.which("java"), reason="Java source launcher required")
def test_palette_draft_preserves_other_choices_and_portable_codes():
    source = "\n".join(re.sub(r"^(?:package|import) .*?;\n", "", p.read_text(), flags=re.M)
        .replace("public final class ", "final class ").replace("public record ", "record ")
        for p in (STUDIO / "ProfileStudioDraft.java", STUDIO / "ProfileStudioStyle.java",
                  STUDIO / "AvatarPhotoCropValues.java", STUDIO / "AvatarFrameValues.java",
                  ML / "features/AvatarShapeIds.java"))
    run_source("""
class Probe {
    public static void main(String[] args) {
        var original = new ProfileStudioDraft(0, 2, AvatarFrameValues.DEFAULT, AvatarPhotoCropValues.DEFAULT);
        var enabled = original.withPalette(true);
        assert !original.palette() && enabled.palette();
        assert enabled.withPalette(false).equals(original);
        assert enabled.withStyle(1).palette();
        assert enabled.withShape(3).palette();
        assert enabled.withFrame(AvatarFrameValues.DEFAULT).palette();
        assert enabled.withCrop(new AvatarPhotoCropValues(150,20,-20)).palette();
        assert enabled.exportCode().equals(original.exportCode());
        assert ProfileStudioDraft.importCode(original.exportCode(), enabled, true).palette();
        assert !ProfileStudioDraft.importCode(enabled.exportCode(), original, true).palette();
        assert ProfileStudioDraft.importCode(ProfileStudioStyle.exportCode(1), enabled, true).palette();
    }
}
""" + source)


@pytest.mark.skipif(not shutil.which("java"), reason="Java source launcher required")
def test_old_search_slots_not_reused_and_links_land_on_studio():
    method = java_block(SETTINGS, "private static HashMap<Integer, String> legacySearchOffsets(")
    alias = java_block(SETTINGS, "protected String resolveRowKey(")
    run_source("""
import java.util.*;
class Base {
    public static void main(String[] args) { Probe.main(args); }
    Set<String> rows = new HashSet<>();
    protected String resolveRowKey(String key) {
        for (String row: rows) if (row.equalsIgnoreCase(key)) return row;
        return null;
    }
}
class Probe extends Base {
    static final int PAGE_INTERFACE=1;
    int page=1;
    """ + method + alias + """
    public static void main(String[] args) {
        var p=new Probe();
        var old=new HashMap<Integer,String>();
        String[] oldKeys={"profileStudio","centeredProfile","profileAvatarShape","profileAvatarFrame","profileAvatarCrop","profileAvatarPalette","fontFamily","scrollAppear","publicRow","headerStyle"};
        for(int i=0;i<oldKeys.length;i++) old.put(i,oldKeys[i]);
        String[][] groups={{"fontFamily","centeredProfile","scrollAppear"}};
        var before=legacySearchOffsets(old,groups);
        var afterInput=new HashMap<>(old);
        var moved=Set.of("centeredProfile","profileAvatarShape","profileAvatarFrame","profileAvatarCrop","profileAvatarPalette");
        afterInput.entrySet().removeIf(entry->moved.contains(entry.getValue()));
        var expected=new HashMap<>(before);
        expected.entrySet().removeIf(entry->moved.contains(entry.getValue()));
        assert legacySearchOffsets(afterInput,groups).equals(expected);
        p.rows.add("profileStudio");
        for(String key:moved) assert p.resolveRowKey(key.toUpperCase(Locale.ROOT)).equals("profileStudio");
        p.rows.clear();
        assert p.resolveRowKey("centeredProfile")==null;
    }
}
""")
