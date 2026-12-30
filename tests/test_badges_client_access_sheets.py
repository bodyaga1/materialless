"""Access restriction redesign: input selects a target, only confirmation mutates."""
from pathlib import Path
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
ADMIN = (JAVA / "app/exteraless/settings/BadgesAdminActivity.java").read_text()


def test_numeric_id_field_is_themed_and_does_not_silently_change_target():
    edit = java_block(ADMIN, "private void editClientAccess()")
    assert "new ExpressiveActionSheet(context, getResourceProvider(), title, true)" in edit
    assert "new EditTextBoldCursor(sheet.getContext())" in edit
    assert "setInputType(InputType.TYPE_CLASS_TEXT)" in edit
    assert "setRawInputType(InputType.TYPE_CLASS_NUMBER)" in edit
    assert "setFilters(" not in edit
    assert "field.setStroke(dp(focused ? 2 : 1)" in edit
    assert "setMinHeight(dp(56))" in edit
    assert 'addConfirmationButtons(tr("Отмена", "Cancel"), tr("Далее", "Next")' in edit
    assert "BadgesRepository.validClientUserId(userId) && userId != operator" in edit
    assert "next.setEnabled(valid)" in edit
    assert "next.isEnabled()) next.performClick()" in edit
    parser = java_block(ADMIN, "private static long parseClientAccessId(")
    assert "Long.parseLong(input.trim())" in parser and "NumberFormatException" in parser


def test_input_only_advances_after_explicit_selection_and_dismissal():
    edit = java_block(ADMIN, "private void editClientAccess()")
    assert "repository.setClientAccessDenied" not in edit
    assert "publish(" not in edit
    assert "if (!BadgesRepository.validClientUserId(userId) || userId == operator) return;" in edit
    assert "selected[0] = userId;" in edit
    assert "showDialog(sheet, d ->" in edit
    assert "if (selected[0] == 0) return;" in edit
    assert "confirmClientAccess(selected[0]);" in edit
    assert "account == currentAccount && operator == getUserConfig().getClientUserId()" in edit


def test_restrict_and_restore_share_explicit_confirmation_and_guards():
    confirm = java_block(ADMIN, "private void confirmClientAccess(")
    assert 'tr("Ограничить доступ", "Restrict access") : tr("Вернуть доступ", "Restore access")' in confirm
    assert 'new ExpressiveActionSheet(context, getResourceProvider(), action)' in confirm
    assert 'userTitle(userId)' in confirm
    assert 'sheet.addConfirmationButtons(tr("Отмена", "Cancel"), action, deny, confirm)' in confirm
    assert 'if (materialDashboard)' in confirm  # classic path retained
    assert 'Runnable confirm = () -> {' in confirm
    assert 'account != currentAccount || operator != getUserConfig().getClientUserId()' in confirm
    assert confirm.count('repository.setClientAccessDenied(userId, deny)') == 1
    assert confirm.index('repository.hasClientAccessRestriction(userId) == deny') < confirm.index('repository.setClientAccessDenied(userId, deny)')
    assert '.setPositiveButton(action, (dialog, which) -> confirm.run())' in confirm
    assert 'publish(tr("Доступ обновлён", "Access updated"))' in confirm
