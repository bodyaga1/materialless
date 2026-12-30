from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'

def test_join_link_entry_and_existing_microphone_flow():
    assert 'GroupCallSheet.show(getContext(), currentAccount, 0L, slug, null)' in (ROOT / 'ChatActivity.java').read_text()
    assert 'GroupCallSheet.show(this, currentAccount, 0, conferenceSlug, progress)' in (ROOT / 'LaunchActivity.java').read_text()
    source = (ROOT / 'GroupCallSheet.java').read_text()
    show = java_block(source, 'public static void show(\n')
    assert 'BuiltInFeatures.expressiveSettings()' in show
    assert 'expressive ? null : new DarkThemeResourceProvider()' in show
    assert 'new ExpressiveActionSheet(context, resourcesProvider, null)' in show
    assert 'styled.addContentView(linearLayout)' in show
    assert 'b.create()' in show
    assert 'joinButton.setRoundRadius(30)' in show
    assert 'joinButton.setColor(colors.primary)' in show
    assert 'joinButton.setTextColor(ExpressiveStyle.ink(colors.primary))' in show
    for marker in ('checkboxLayout.setMinimumHeight(dp(52))', 'key_radioBackgroundChecked || key == Theme.key_checkbox',
                   'key_checkboxCheck) return ExpressiveStyle.ink(colors.primary)', 'new CheckBox2(context, 24, checkboxColors)',
                   'new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f)', 'textParams.setMarginStart(dp(12))',
                   'info.setCheckable(true)', 'info.setChecked(checkbox.isChecked())'):
        assert marker in show
    assert 'getBoolean("callmiconstart", true)' in show
    checkbox = java_block(show, 'checkboxLayout.setOnClickListener(v ->')
    assert 'checkbox.setChecked(!checkbox.isChecked(), true)' in checkbox
    assert 'putBoolean("callmiconstart", checkbox.isChecked())' in checkbox
    join = java_block(show, 'joinButton.setOnClickListener(v ->')
    assert 'sheet.dismiss()' in join
    assert 'AndroidUtilities.findActivity(context)' in join
    assert 'if (activity == null) return;' in join
    assert 'putBoolean("callmiconstart", checkbox.isChecked())' in join
    assert 'VoIPHelper.joinConference(activity, currentAccount, inputGroupCall, false, null)' in join
    assert 'ConnectionsManager.getInstance(currentAccount).sendRequest(req' in source

def test_forbidden_call_entry_and_send_link_flow():
    helper = (ROOT / 'Components/voip/VoIPHelper.java').read_text()
    privacy = java_block(helper, 'if (userFull != null && userFull.phone_calls_private)')
    assert 'AlertsCreator.showCallsForbidden(activity, accountInstance.getCurrentAccount(), user.id, null)' in privacy
    assert 'return;' in privacy
    show = java_block((ROOT / 'Components/AlertsCreator.java').read_text(), 'public static void showCallsForbidden(')
    assert 'BuiltInFeatures.expressiveSettings()' in show
    assert 'new app.exteraless.settingslist.ExpressiveActionSheet(context, resourcesProvider, null)' in show
    assert 'styled.addContentView(linearLayout)' in show
    assert 'b.create()' in show
    assert 'button.setRoundRadius(30)' in show
    assert 'button.setColor(colors.primary)' in show
    assert 'ExpressiveStyle.ink(colors.primary)' in show
    click = java_block(show, 'button.setOnClickListener(v ->')
    for marker in ('new TL_phone.createConferenceCall()', 'ConnectionsManager.getInstance(currentAccount).sendRequest(req',
                   'if (groupCall == null || LaunchActivity.instance == null)', 'sheet.dismiss()',
                   'SendMessagesHelper.getInstance(currentAccount).sendMessage(SendMessagesHelper.SendMessageParams.of(groupCall.invite_link, dialogId))',
                   'VoIPHelper.joinConference(LaunchActivity.instance, currentAccount, inputGroupCall, false, r.call, null)',
                   'SendMessagesHelper.getInstance(currentAccount).sendMessage(SendMessagesHelper.SendMessageParams.of(r.call.invite_link, dialogId))',
                   '.showForError(err)'):
        assert marker in click
    assert 'sendMessage(' not in show[:show.index('button.setOnClickListener')]
