"""Protect the three dashboard sections, real access list, and existing owner guards."""
from pathlib import Path
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
ADMIN = JAVA / 'app/exteraless/settings/BadgesAdminActivity.java'


def test_dashboard_has_quick_actions_recipient_ids_and_owner_only_blocked_tab():
    source = ADMIN.read_text()
    dashboard = java_block(source, 'private void fillDashboard(')
    assert 'TAB_BADGES' in dashboard and 'TAB_ACCESS' in dashboard and 'TAB_CONFIG' in dashboard
    assert 'owner ?' in dashboard.replace('\n', ' ').replace('                 ', ' ')
    assert 'BadgesRepository.INSTANCE.clientAccessRestrictions()' in dashboard
    assert 'if (restriction.published) blocked++' in dashboard
    assert 'overviewMetric(context, R.drawable.msg_block, blocked' in dashboard
    assert 'restriction.userId' in dashboard and 'openAccessRestriction(restriction.userId)' in dashboard
    assert 'dashboardAction(context, tr("Выдать бейдж"' in dashboard
    assert 'ID_REPO' in dashboard and 'ID_TOKEN' in dashboard and 'ID_PUSH' in dashboard and 'ID_IMPORT' in dashboard
    recipient = java_block(source, 'private LinearLayout recipientTile(')
    assert 'avatar.setForUserOrChat(peer, placeholder)' in recipient and '"ID " + id' in recipient
    assert 'MaterialMotion.pressCard(row, false)' in recipient
    assert 'mask(BadgesConfig.token())' in dashboard
    label = java_block(source, 'private static String restrictionLabel(')
    assert 'r.pending()' in label and 'r.denied' in label


def test_access_list_keeps_guard_and_rechecks_state_at_confirmation():
    source = ADMIN.read_text()
    open_access = java_block(source, 'private void openAccessRestriction(')
    assert 'BadgesConfig.hasOfficialSigningKey()' in open_access
    assert 'BadgesConfig.canPublishClientAccess()' in open_access
    assert 'restriction.userId == userId' in open_access
    confirm = java_block(source, 'private void confirmClientAccess(')
    assert 'setPositiveButton(action' in confirm
    assert 'BadgesConfig.canPublishClientAccess()' in confirm
    assert 'userId == getUserConfig().getClientUserId()' in confirm
    assert 'repository.hasClientAccessRestriction(userId) == deny' in confirm
    assert confirm.index('repository.hasClientAccessRestriction(userId) == deny') < confirm.index('repository.setClientAccessDenied(userId, deny)')
    assert 'BadgesRepository.INSTANCE.removeListener(repositoryListener)' in java_block(source, 'public void onFragmentDestroy()')
    classic = java_block(source, 'private void fillItems(')
    assert 'clientAccessRestrictions()' in classic and 'ID_RESTRICTED_USER' in classic
