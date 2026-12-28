from pathlib import Path
from java_source import java_block

MAIN = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless"


def test_player_picker_is_centered_and_retains_selection():
    activity = (MAIN / "settings/MateriallessSettingsActivity.java").read_text()
    route = java_block(activity, "private void chooseMusicPlayerStyle()")
    dialog = (MAIN / "settingslist/ExpressiveChoiceDialog.java").read_text()
    assert "ExpressiveChoiceDialog.create(" in route
    assert "createSingleChoiceDialog" in route  # classic fallback
    assert "new AlertDialog.Builder(context, provider)" in dialog
    assert "BottomSheet" not in dialog
    assert "button.setSelected(active)" in dialog
    assert "active ? colors.primary" in dialog
    assert "dialog.dismiss();\n                onChoice.accept(choice);" in dialog
    assert "cancel.setOnClickListener(v -> dialog.dismiss())" in dialog
    assert "handled[0] = true" in dialog
