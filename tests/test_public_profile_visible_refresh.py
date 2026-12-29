"""Public profile render must consume the freshly fetched owner's explicit design."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
UI = ROOT / "org/telegram/ui"
PREMIUM = ROOT / "app/exteraless/premium"


def test_real_visible_profile_routes_refresh_and_use_design():
    profile = (UI / "ProfileActivity.java").read_text()
    shared = (PREMIUM / "SharedLocalPremium.java").read_text()
    settings = (ROOT / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    refresh = java_block(profile, "private void refreshSharedAppearance(boolean openedProfile)")
    assert "SharedLocalPremium.loadFresh(peer, update)" in refresh
    assert "if (delay > 0 && !openedProfile)" in refresh
    assert "peer != userId" in refresh and "generation != sharedAppearanceGeneration" in refresh
    assert "refreshSharedAppearance(true);" in java_block(profile, "public void onResume()")
    own_and_remote = java_block(profile, "private boolean studioAvatarPaletteEnabled()")
    assert "ProfileDesignSync.ownSnapshot(userId)" in own_and_remote and "sharedStudioDesign()" in own_and_remote
    assert "useExplicitStudioAvatarPalette(user) ? null" in java_block(profile, "private void updateProfileData(")
    assert "!user.self" in java_block(shared, "public static void loadNameDecoration(")
    assert "ProfileDesignSync.republish(account, owner" in java_block(settings, "private void choosePublicProfileDesign()")
    assert "ProfileDesignSync.confirm(review" in java_block(settings, "private void choosePublicProfileDesign()")


@pytest.mark.skipif(not shutil.which("java"), reason="requires JDK")
def test_palette_precedence_and_personal_photo(tmp_path):
    profile = (UI / "ProfileActivity.java").read_text()
    method = java_block(profile, "private boolean useExplicitStudioAvatarPalette(TLRPC.User user)")
    probe = tmp_path / "PaletteProbe.java"
    probe.write_text('''
    class PaletteProbe {
        static class TLRPC { static class User { long id; Photo photo; } static class Photo { boolean personal; } }
        record PublicProfileDesign(boolean palette) {}
        static class UserConfig { long getClientUserId(){return 10;} }
        Object expressiveProfile = new Object();
        boolean ownPalette;
        PublicProfileDesign design;
        UserConfig getUserConfig(){return new UserConfig();}
        PublicProfileDesign sharedStudioDesign(){return design;}
        boolean studioAvatarPaletteEnabled(){return ownPalette;}
    ''' + method + '''
        static void check(boolean b){if(!b)throw new AssertionError();}
        public static void main(String[] args) {
            PaletteProbe p=new PaletteProbe();
            TLRPC.User u=new TLRPC.User();u.id=10;
            check(!p.useExplicitStudioAvatarPalette(u));
            p.ownPalette=true;check(p.useExplicitStudioAvatarPalette(u));
            u.id=20;check(!p.useExplicitStudioAvatarPalette(u)); // viewer's own toggle cannot override foreign native colors
            p.design=new PublicProfileDesign(false);check(!p.useExplicitStudioAvatarPalette(u));
            p.design=new PublicProfileDesign(true);check(p.useExplicitStudioAvatarPalette(u));
            u.photo=new TLRPC.Photo();u.photo.personal=true;check(!p.useExplicitStudioAvatarPalette(u));
            u.photo.personal=false;check(p.useExplicitStudioAvatarPalette(u));
            p.expressiveProfile=null;check(!p.useExplicitStudioAvatarPalette(u));
        }
    }
    ''')
    subprocess.run(["java", str(probe)], check=True)
