"""Existing channel subscriber picker header reuses the app's separate pills."""
from pathlib import Path
import shutil
import subprocess
import unittest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
UI = ROOT / "TMessagesProj/src/main/java/org/telegram/ui"
PICKER = (UI / "GroupCreateActivity.java").read_text()
BAR = (UI / "ActionBar/ActionBar.java").read_text()


class SubscriberPickerHeaderTest(unittest.TestCase):
    def test_scoped_channel_route_uses_shared_header(self):
        routing = (UI / "ChatUsersActivity.java").read_text()
        self.assertIn('args.putBoolean("addToGroup", true);', routing)
        self.assertIn('args.putLong(isChannel ? "channelId" : "chatId", currentChat.id);', routing)
        create = java_block(PICKER, "public View createView(Context context)")
        self.assertIn("materialSubscriberHeader = app.exteraless.features.BuiltInFeatures.expressiveSettings()", create)
        self.assertIn("&& TextUtils.isEmpty(customTitle) && !isCall", create)
        self.assertIn("(chatType == ChatObject.CHAT_TYPE_CHANNEL || (addToGroup && channelId != 0))", create)
        self.assertIn("if (materialSubscriberHeader) {\n            applyStandaloneSettingsHeader();", create)
        self.assertIn("actionBar.setSymmetricTitlePill(false)", create)
        self.assertIn("actionBar.setFitTitleToWidth(true)", create)
        self.assertIn("searchField.setSolidFill(groupDesign != null || materialSubscriberHeader)", create)
        self.assertIn("searchParams.leftMargin = searchParams.rightMargin = app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin()", create)
        self.assertIn("headerShadowView.setShadowVisible(!materialSubscriberHeader && shadowVisible, true)", create)
        self.assertIn("paint.setColor(getThemedColor(Theme.key_windowBackgroundWhite))", create)
        self.assertIn("finishFragment()", create)
        self.assertIn("onDonePressed(true)", create)
        self.assertIn("if (!fitTitleToWidth", java_block(BAR, "private int titleSizeForWidth("))

    @unittest.skipUnless(shutil.which("java"), "Java required")
    def test_fitting_plain_localized_titles(self):
        import tempfile
        method = java_block(BAR, "private static int fittedTitleSize(")
        source = """
class TitleFitTest {
    METHOD
    public static void main(String[] args) {
        assert fittedTitleSize(21, 250f, 260) == 21;
        assert fittedTitleSize(21, 250f, 230) == 19;
        assert fittedTitleSize(21, 250f, 200) == 16;
        assert fittedTitleSize(21, 250f, 90) == 16;
        assert fittedTitleSize(17, 250f, 200) == 16;
        assert fittedTitleSize(21, 250f, 0) == 21;
        for (int w = 0; w <= 500; w++) {
            int fit = fittedTitleSize(21, 250f, w);
            assert fit >= 16 && fit <= 21;
            if (fit > 16 && w > 0) assert fit * 250f / 21 <= w;
        }
    }
}
""".replace("METHOD", method)
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "TitleFitTest.java"
            path.write_text(source)
            subprocess.run(["java", "-ea", str(path)], check=True)
