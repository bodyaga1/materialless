"""Both channel leave entry points share native permissions and an expressive sheet."""
from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
ALERTS = (ROOT / "org/telegram/ui/Components/AlertsCreator.java").read_text()


def test_single_channel_leave_reuses_creator_checkbox_and_warns_dynamically():
    dialogs = (ROOT / "org/telegram/ui/DialogsActivity.java").read_text()
    profile = (ROOT / "org/telegram/ui/ProfileActivity.java").read_text()
    assert "AlertsCreator.createClearOrDeleteDialogAlert(DialogsActivity.this, action == clear" in dialogs
    entry = java_block(profile, "private void leaveChatPressed(")
    assert "AlertsCreator.createClearOrDeleteDialogAlert(ProfileActivity.this, false, currentChat" in entry
    assert "needDeleteDialog, -currentChat.id, null, currentChat, param" in entry

    method = java_block(ALERTS, "public static void createClearOrDeleteDialogAlert(\n")
    assert "!clear && !second && !secret && user == null && chat != null && ChatObject.isChannel(chat)" in method
    assert "deleteChatForAll = checkDeleteForAll && !clear && chat != null && chat.creator" in method
    assert "cell[0].setChecked(deleteForAll[0] = true, false)" in method
    assert "R.string.DeleteChannelForAll" in method
    assert "deleteForAll[0] = !deleteForAll[0]" in method
    assert "onDeleteChoiceChanged[0].run();" in method
    assert "R.string.ChannelDeleteAlert" in method
    sheet = java_block(method, "if (expressiveChannel) {\n            app.exteraless.settingslist.ExpressiveActionSheet")
    assert "sheet.addConfirmationOptions(options)" in sheet
    assert "boolean deleting = offeredDeleteForAll && deleteForAll[0]" in sheet
    assert "title.setText(deleting ? deleteTitle : leaveTitle)" in sheet
    assert "warning.setText(deleting ? deleteMessage : leaveMessage)" in sheet
    assert "confirm.setText(deleting ? deleteTitle : leaveAction)" in sheet
    assert "onDeleteChoiceChanged[0].run();" in sheet
    assert "sheet.addConfirmationButtons(getString(R.string.Cancel), actionText, true, null)" in sheet
    assert "confirmAction.onClick(null, DialogInterface.BUTTON_POSITIVE)" in sheet
    assert "builder.setPositiveButton(actionText, confirmAction)" in method


def test_owner_lookup_keeps_native_confirmation_and_ignores_cancelled_or_stale_response():
    method = java_block(ALERTS, "public static void createClearOrDeleteDialogAlert(\n")
    lookup = java_block(method, "if (ChatObject.isChannel(chat) && chat.creator && !deleteForAll[0])")
    assert "TL_messages_getFutureChatCreatorAfterLeave" in lookup
    assert "button.setEnabled(false)" in lookup
    assert "cell[0].setEnabled(false)" in lookup
    assert "dialog.makeButtonLoading(AlertDialog.BUTTON_POSITIVE)" in lookup
    assert "leaveSheet.isDismissed() || !validLeaveContext.getAsBoolean()" in lookup
    assert lookup.index("leaveSheet.isDismissed()") < lookup.index("onProcessRunnable.run(")
    assert "showLeaveGroupWithFutureOwner(" in lookup
    assert "onProcessRunnable.run(false)" in lookup
    assert "new SelectChatUserSheet(" in lookup
    assert "fragment.getCurrentAccount() == account" in method
    assert "UserConfig.getInstance(account).getClientUserId() == selfUserId" in method
    owner = java_block(ALERTS, "public static void showLeaveGroupWithFutureOwner(")
    assert "sheet.addCenteredChoice(getString(R.string.AppointNewOwner), true, false, onAppointNewOwner)" in owner
    assert "sheet.addDestructiveChoice(getString(channel ? R.string.LeaveChannel : R.string.LeaveMegaMenu), onLeave)" in owner
    assert "sheet.addCenteredChoice(getString(R.string.Cancel), false, true, null)" in owner
    assert "builder.setPositiveButton(getString(channel ? R.string.LeaveChannel : R.string.LeaveMegaMenu)" in owner
