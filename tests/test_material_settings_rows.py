"""Run production row sizing against all combinations of the two Material options."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

from java_source import java_block

UI = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"


@unittest.skipUnless(shutil.which("java"), "JDK required")
class MaterialSettingsRows(unittest.TestCase):
    def test_modes_rebinding_and_long_descriptions(self):
        source = (UI / "Components/RecyclerListView.java").read_text()
        style = (UI / "Cells/MaterialRowStyle.java").read_text()
        methods = "\n".join(java_block(source, signature) for signature in (
            "public static boolean materialSettingsEnabled(",
            "public static boolean isMaterialSettingsRow(",
            "public static int settingsRowHeight(",
            "public boolean hasMaterialSettings(",
        ))
        methods = methods.replace("app.exteraless.features.", "").replace("app.exteraless.appearance.", "").replace("app.exteraless.settingslist.", "")
        methods += "\n" + java_block(style, "static int labelHeight(")
        card_layout = (UI.parent.parent.parent / "app/exteraless/settingslist/SettingsCardLayout.java").read_text()
        methods += "\nstatic class SettingsCardLayout {\n" + java_block(card_layout, "public static int minimumHeight(") + "\n}"
        harness = """
class RecyclerListView {
    static boolean expressive, m3, large;
    boolean materialSettings, grouped;
    boolean hasSettingsGroupStyles() {return materialSettings && grouped;}
    static int dp(int size) { return size * 2; }
    static class BuiltInFeatures {
        static boolean expressiveSettings() { return expressive; }
        static boolean largeCards() { return large; }
    }
    static class M3ListItems {
        static boolean enabled() { return m3; }
        static int rowHeight(int size) { return size; }
        static int detailRowHeight(int size) { return size; }
    }
    static class View {
        static final int VISIBLE = 0;
        int visibility;
        Object parent;
        float offset;
        Object getParent() { return parent; }
        int getVisibility() { return visibility; }
        void setTranslationY(float y) { offset = y; }
    }
    // METHODS
    public static void main(String[] args) {
        RecyclerListView list = new RecyclerListView();
        View row = new View(), title = new View(), detail = new View();
        row.parent = list;
        for (int mode = 7; mode >= 0; --mode) {
            expressive = (mode & 1) != 0;
            m3 = (mode & 2) != 0;
            large = (mode & 4) != 0;
            list.materialSettings = materialSettingsEnabled();
            assert list.materialSettings == (expressive || m3);
            assert settingsRowHeight(new View(), 50) == 50;
            if (!list.materialSettings) {
                assert settingsRowHeight(row, 50) == 50;
                assert settingsRowHeight(row, 64) == 64;
                continue;
            }
            detail.visibility = View.VISIBLE;
            int height = labelHeight(row, title, detail, 50, 64, 0);
            assert height == dp(large ? 84 : 72);
            assert title.offset == (height - dp(64)) / 2f && title.offset == detail.offset;
            assert labelHeight(row, title, detail, 50, 64, dp(135)) == dp(135);
            assert title.offset == 0 && detail.offset == 0;
            labelHeight(row, title, detail, 50, 64, dp(60));
            detail.visibility = 8;
            assert labelHeight(row, title, detail, 50, 64, 0) == dp(large ? 76 : 60);
            assert title.offset == 0 && detail.offset == 0;
            list.grouped = true;
            assert settingsRowHeight(row, 50) == (large ? 76 : 56);
            assert settingsRowHeight(row, 64) == (large ? 84 : 64);
            assert settingsRowHeight(new View(), 50) == 50;
            list.grouped = false;
        }
    }
}
"""
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "RecyclerListView.java"
            path.write_text(harness.replace("// METHODS", methods))
            subprocess.run(["java", "-ea", str(path)], check=True)
