from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
BASE = ROOT / 'app/exteraless/settingslist'

def test_common_confirmation_and_all_grouped_menu_rows_morph():
    sheet = (BASE/'ExpressiveActionSheet.java').read_text()
    assert 'PressMorph.Surface.flat(button, fill, ink, 13,' in java_block(sheet, 'private TextView confirmationButton(')
    assert 'PressMorph.Surface.grouped(child,' in java_block(sheet, 'public void addConfirmationOptions(')
    assert 'connectedActionCorners' in java_block(sheet, 'public TextView addConfirmationButtons(CharSequence cancel, CharSequence confirm, boolean destructive, Runnable cancelAction, Runnable action)')
    assert 'PressMorph.Surface.grouped(button' in java_block(sheet, 'private TextView confirmationButton(')
    group = java_block(sheet, 'private void refreshActionSurfaces(')
    assert 'PressMorph.Surface.grouped(item, actionFill(rowStyle), actionInk(rowStyle)' in group
    assert 'top, top, bottom, bottom' in group
    wrapper = java_block(sheet, 'public CheckBox addSelectablePreviewAction(')
    assert 'actions.set(index, item)' in wrapper and 'refreshActionSurfaces()' in wrapper
    assert 'item.setBackground(row.getBackground())' not in wrapper
    assert 'refreshActionSurfaces()' in java_block(sheet, 'private void addAction(CharSequence title, int icon, int style, Runnable action, boolean defer)')
    for name in ['ExpressiveChoiceSheet.java', 'ExpressiveChoiceDialog.java']:
        s = (BASE/name).read_text()
        assert 'PressMorph.Surface.flat(button' in s and 'PressMorph.Surface.grouped(button' in s and 'PressMorph.Surface.flat(cancel' in s
        assert 'RippleDrawable' not in s
    profile = (ROOT/'org/telegram/ui/ProfileActivity.java').read_text()
    assert 'sheet.addConfirmationButtons' in java_block(profile, 'private void showSealPillDesignDialog(')
