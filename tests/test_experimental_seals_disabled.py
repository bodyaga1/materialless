from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
BADGES = ROOT / 'TMessagesProj/src/main/java/app/exteraless/badges'

def test_reserved_wire_kinds_are_not_available(tmp_path):
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    probe = tmp_path / 'SealAvailabilityProbe.java'
    probe.write_text('''
import app.exteraless.badges.SupporterBadge;
import java.time.LocalDate;
import java.util.*;
public class SealAvailabilityProbe {
    public static void main(String[] args) {
        var unavailable = EnumSet.of(SupporterBadge.Kind.END_CRYSTAL,
            SupporterBadge.Kind.TOTEM, SupporterBadge.Kind.SKIPPY, SupporterBadge.Kind.GOLDEN_APPLE);
        var available = EnumSet.allOf(SupporterBadge.Kind.class);
        available.removeAll(unavailable);
        if (!available.equals(EnumSet.copyOf(Arrays.asList(SupporterBadge.Kind.availableKinds()))))
            throw new AssertionError("incorrect visible catalogue");
        for (var kind : SupporterBadge.Kind.values()) {
            var badge = new SupporterBadge(kind, 17, LocalDate.of(2027,1,1));
            if (!badge.equals(SupporterBadge.parse(0, badge.caption()))
                    || !SupporterBadge.reserved(kind.displayId, badge.caption())
                    || !SupporterBadge.reserved(0, badge.caption())
                    || kind.isAvailable() == unavailable.contains(kind))
                throw new AssertionError("availability or wire compatibility: " + kind);
        }
    }
}
''')
    subprocess.run([javac, '-d', str(tmp_path), str(BADGES/'SupporterBadge.java'), str(probe)], check=True)
    subprocess.run([java, '-cp', str(tmp_path), 'SealAvailabilityProbe'], check=True)

def test_all_presentation_and_grant_routes_share_availability():
    repo = (BADGES/'BadgesRepository.java').read_text()
    assert 'supporter.kind.isAvailable()' in java_block(repo, 'public synchronized List<BadgeDTO> badgesOf(')
    assert 'if (!kind.isAvailable()) return null;' in java_block(repo, 'private SupporterBadge collectibleOf(')
    assert 'Kind.availableKinds()' in java_block(repo, 'public synchronized List<SupporterBadge> collectionOf(')
    assert '!kind.isAvailable()' in java_block(repo, 'public synchronized SealGrantStatus checkSealGrant(')
    assert 'isAvailableBadge(badge)' in java_block(repo, 'public synchronized ArrayList<Entry> adminRecipients(')
    for name in ['SupporterSheet.java', 'BadgeGrant.java', 'BulkSealGrant.java', 'ProfileSealCollectionCard.java', 'SealCollectionActivity.java']:
        assert 'Kind.availableKinds()' in (BADGES/name).read_text()
    for path in [BADGES/'BadgeGrant.java', BADGES.parent/'settings/BadgesAdminActivity.java']:
        source = path.read_text()
        assert 'badgeIndexes.add(i)' in source and 'badgeIndexes.get(' in source
    assert 'if (!BadgesRepository.isAvailableBadge(badge)) continue;' in (BADGES/'BadgePicker.java').read_text()
