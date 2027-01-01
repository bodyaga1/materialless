import subprocess
from pathlib import Path

from test_badges import badge_classes

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java/app/exteraless'


def test_signed_exact_snapshot_revocation(badge_classes):
    subprocess.run(['java', '-ea', '-cp', badge_classes, 'BadgesRepositoryTest', 'bulk-seal-revoke'], check=True, timeout=12)


def test_confirmation_is_required_in_both_paths():
    src = (JAVA / 'badges/BulkSealRevoke.java').read_text()
    assert 'confirm.setEnabled(false)' in src
    assert 'check.setOnCheckedChangeListener' in src
    assert 'if (!check.isChecked() || !BadgeGrant.bulkContext' in src
    assert src.index('if (!check.isChecked()') < src.index('repo.removeAllSeals(shown, seals)')
    assert 'SupporterSealDrawable.thumbnail(context, seal.kind)' in src
    assert 'seal.label()' in src
    assert 'Telegram ID ' in src
    for name in ('badges/BadgeGrant.java', 'settings/BadgesAdminActivity.java'):
        menu = (JAVA / name).read_text()
        assert 'removeAllOrdinaryBadges(e)' in menu
        assert 'BulkSealRevoke.show(' in menu
        assert 'BulkSealRevoke.showSingle(' in menu
        assert 'BadgesRepository.INSTANCE.remove(e)' not in menu
