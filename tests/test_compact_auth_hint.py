"""Regression checks for the compact, theme-aware pending-login banner."""
from pathlib import Path
import subprocess
import shutil
import xml.etree.ElementTree as ET
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "TMessagesProj/src/main"
SOURCE = (APP / "java/org/telegram/ui/Cells/UnconfirmedAuthHintCell.java").read_text()


def test_compact_layout_preserves_actions_and_untruncated_identity():
    constructor = java_block(SOURCE, "public UnconfirmedAuthHintCell(Context context, Theme.ResourcesProvider resourcesProvider)")
    assert "header.addView(securityIcon" in constructor
    assert "header.addView(details, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f))" in constructor
    assert "details.addView(titleTextView" in constructor and "details.addView(messageTextView" in constructor
    assert "setMarginEnd(dp(10))" in constructor
    assert constructor.count("LayoutHelper.WRAP_CONTENT, 1f") == 3
    assert "setMaxLines" not in constructor and "setEllipsize" not in constructor
    assert "setMinHeight(dp(48))" in SOURCE
    bind = java_block(SOURCE, "public void set(final BaseFragment fragment, int currentAccount)")
    assert "compactLocation(auth.device, auth.location)" in bind
    assert "UnconfirmedAuthSingleBot" in bind
    assert "UnconfirmedAuthMultipleFrom" in bind and "auths.size()" in bind
    assert ".confirm(auths, success" in bind and ".deny(auths, success" in bind
    assert "showLoginPreventedSheet(success)" in bind
    colors = java_block(SOURCE, "public void updateColors()")
    assert "Theme.key_text_RedBold" in colors and "Theme.key_featuredStickers_addButton" in colors
    assert "shape(confirmFill, 24, 24)" in colors and "shape(denyFill, 24, 24)" in colors


@pytest.mark.parametrize("language", ["values", "values-ru"])
def test_compact_titles_translated(language):
    strings = ET.parse(APP / f"res/{language}/strings_auth_hint.xml").getroot()
    assert {node.attrib["name"] for node in strings} == {
        "MateriallessAuthNewLogin", "MateriallessAuthNewLogins", "MateriallessAuthNewBot"
    }
    assert all(node.text.strip() for node in strings)


def test_location_format_keeps_long_values_and_empty_fields(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    method = java_block(SOURCE, "private static String compactLocation(String device, String location)")
    harness = """
public class LoginBannerTest {
    static class TextUtils {
        static boolean isEmpty(String s) { return s == null || s.isEmpty(); }
    }
    static class R { static class string { static int UnknownLocation = 1; } }
    static class LocaleController { static String getString(int resource) { return "Unknown"; } }
    METHOD
    static void expect(String actual, String expected) {
        if (!expected.equals(actual)) throw new AssertionError(actual + " != " + expected);
    }
    public static void main(String[] args) {
        expect(compactLocation("Oppo Find X9 Pro", "Frankfurt am Main, Germany"), "Oppo Find X9 Pro\\nFrankfurt am Main, Germany");
        expect(compactLocation(null, "Warsaw"), "Warsaw");
        expect(compactLocation("Phone", ""), "Phone");
        expect(compactLocation("", null), "Unknown");
        String longValue = "Длинное название устройства ".repeat(20);
        expect(compactLocation(longValue, "الموقع"), longValue + "\\nالموقع");
    }
}
""".replace("METHOD", method)
    (tmp_path / "LoginBannerTest.java").write_text(harness)
    subprocess.run(["javac", "LoginBannerTest.java"], cwd=tmp_path, check=True)
    subprocess.run(["java", "LoginBannerTest"], cwd=tmp_path, check=True)


def test_security_banner_is_first_under_folders_and_uses_header_palette():
    dialogs = (APP / "java/org/telegram/ui/DialogsActivity.java").read_text()
    visibility = java_block(dialogs, "private void checkUnconfirmedAuthHintCellVisibility()")
    assert "topPanelLayout.addView(authHintCell)" in visibility
    assert "topPanelLayout.setPriority(authHintCell, -1)" in visibility
    position = java_block(dialogs, "private void updateContextViewPosition()")
    assert position.index("totalOffset += filtersTabHeight") < position.index("topPanelLayout.setTranslationY")
    panel = (APP / "java/org/telegram/ui/Components/AnimatedLinearLayout.java").read_text()
    assert "Comparator.comparingDouble((Holder it) -> it.priority)" in panel
    colors = java_block(SOURCE, "public void updateColors()")
    assert "ChatHeaderUiHelper.getHeaderButtonFillColor(resourcesProvider)" in colors
    assert "Theme.key_dialogBackground" not in colors
    assert "Theme.key_chat_messagePanelBackground, Theme.key_telegram_color_dialogsLogo" in dialogs
