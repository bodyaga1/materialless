"""Profile compact showcase shares the real native music/wallet header row."""
from pathlib import Path
import subprocess
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
SLOTS = ROOT / "app/exteraless/appearance/ProfileCompactPills.java"
PROFILE = ROOT / "org/telegram/ui/ProfileActivity.java"
CARD = ROOT / "app/exteraless/badges/ProfileSealCollectionCard.java"
MUSIC = ROOT / "org/telegram/ui/Components/ProfileMusicView.java"


def test_compact_slot_policy_has_exact_wallet_capacity(tmp_path):
    runner = tmp_path / "ProfilePillProbe.java"
    runner.write_text("""
import app.exteraless.appearance.ProfileCompactPills;
class ProfilePillProbe {
    static void check(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        for (boolean music : new boolean[]{true,false})
        for (boolean showcase : new boolean[]{true,false})
        for (boolean wallet : new boolean[]{true,false})
        for (boolean wantsMusic : new boolean[]{true,false})
        for (int choice=0; choice<4; choice++) {
            var s=ProfileCompactPills.select(music,showcase,wallet,wantsMusic,choice);
            check(!s.music() || music && wantsMusic);
            check(!s.showcase() || showcase && (choice&1)!=0);
            check((s.music()?1:0)+(s.showcase()?1:0)+(wallet?1:0)<=2);
            if (!wallet) {
                check(s.music()==(music&&wantsMusic));
                check(s.showcase()==(showcase&&(choice&1)!=0));
            }
            if(wallet&&music&&showcase&&wantsMusic&&(choice&1)!=0) {
                check(s.showcase()==((choice&2)!=0));
                check(s.music()!=s.showcase());
            }
        }
        int pref=ProfileCompactPills.chooseShowcase(0,true);
        check(pref==3);
        check(ProfileCompactPills.select(true,true,true,true,pref).showcase());
        pref=ProfileCompactPills.chooseMusic(pref);
        check(pref==1);
        check(ProfileCompactPills.select(true,true,true,true,pref).music());
        check(ProfileCompactPills.select(true,true,false,true,pref).showcase());
        check(ProfileCompactPills.chooseShowcase(pref,false)==0);
        // Hiding the verified showcase never consumes a slot or changes the stored preference.
        check(ProfileCompactPills.select(true,false,true,true,3).music());
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(SLOTS), str(runner)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "ProfilePillProbe"], check=True)


def test_card_and_pill_use_same_verified_route_and_header_geometry():
    p = PROFILE.read_text()
    m = MUSIC.read_text()
    c = CARD.read_text()
    rows = java_block(p, "public void updateRowsIds()")
    assert "ProfileCompactPills.select(hasSavedMusic" in rows
    assert "hasMusicCard = hasSavedMusic && !hasMusic" in rows
    assert "hasSealCollection && !hasSealPill" in rows
    assert "userInfo.wallet_card != null" in rows # Zero Gram is still a real wallet.
    assert "showcaseOf(userId).size()" in rows
    assert "getUserConfig().getClientUserId() + \"_\" + userId" in p
    assert "musicView.setTrailingView(sealPillView)" in p
    assert "sealPillView.setTrailingView(balanceView)" in p
    assert "child == sealPillView" in p
    assert "getHeaderPillHeight()" in java_block(p, "private int getActionsExtraHeight(boolean withPills)")
    assert "hasMusic || hasBalance || hasSealPill" in java_block(p, "private int getHeaderPillHeight()")
    assert "setOnCardLongClickListener" in c and "showSealPillDesignDialog" in p
    assert "sealPillView.setOnClickListener(v -> openSealCollection())" in p
    assert "shouldShowSealCollection()" in java_block(p, "private boolean canOpenSealCollection()")
    assert "ProfileCompactPills.chooseMusic" in java_block(p, "private void showProfileMusicLayoutDialog()")
    assert "firstVisiblePill()" in m and "lastVisiblePill()" in m
    assert "this == trailing" in m and "LocaleController.isRTL" in m
    assert "getScaledTouchSlop" in java_block(m, "public boolean dispatchTouchEvent(MotionEvent event)")
    assert "MotionEvent.ACTION_POINTER_DOWN" in m
