from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'

def test_group_leave_confirmation_uses_actual_entry_and_preserves_special_paths():
    s = (ROOT / 'GroupCallActivity.java').read_text()
    assert 'onLeaveClick(context, this::dismiss, false);' in s
    assert 'if (call == null || call.isScheduled()) {\n                dismiss();\n                return;' in s
    leave = java_block(s, 'public static void onLeaveClick(Context context, Runnable onLeave, boolean fromOverlayWindow, boolean doNotAsk)')
    for marker in ('doNotAsk || !ChatObject.canManageCalls(currentChat)', 'processOnLeave(call, false, selfId, onLeave)',
                   '!service.isConference() || call != null && call.call != null && call.call.creator',
                   'VoipGroupLeaveAlertEndChat), "", false, false', 'VoipChannelLeaveAlertEndChat), "", false, false',
                   'VoipChannelLeaveConferenceAlertEndChat), "", false, false',
                   'TYPE_APPLICATION_OVERLAY', 'TYPE_SYSTEM_ALERT', 'FLAG_DIM_BEHIND',
                   '!fromOverlayWindow && MaterialCallStyle.enabled()', 'Theme.ResourcesProvider sheetResources = null',
                   'sheet.addConfirmationOptions(linearLayout)',
                   'sheet.addConfirmationButtons(getString(R.string.Cancel), getString(R.string.VoipGroupLeave), true,',
                   'accepted[0] = true', 'discard[0] = cells[0] != null && cells[0].isChecked()',
                   'sheet.setOnDismissListener(d ->', 'if (accepted[0]) confirmLeave.accept(discard[0])',
                   'builder.setNegativeButton(getString(R.string.Cancel), null)'):
        assert marker in leave
    for marker in ('VoIPService.getSharedInstance() != service', 'service.getAccount() != currentAccount',
                   'getClientUserId() != owner', 'service.groupCall != call', 'service.getSelfId() != selfId',
                   'service.isConference() != conference', '!= callId', 'if (discard)',
                   '!ChatObject.canManageCalls(liveChat)', '!call.call.creator',
                   'processOnLeave(call, discard, selfId, onLeave)', 'if (handled[0]) return;'):
        assert marker in leave
    assert 'GroupCallActivity.onLeaveClick(ApplicationLoader.applicationContext, null, false, true)' in (ROOT / 'Components/voip/CallPipActions.java').read_text()
    assert 'hangUp(discard ? 1 : 0)' in java_block(s, 'private static void processOnLeave(')
