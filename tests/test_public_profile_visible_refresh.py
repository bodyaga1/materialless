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
    assert "peerColor = ExpressiveProfile.userColor(currentAccount, user, shared == null ? null : shared.color);" in java_block(profile, "private void updateProfileData(")
    assert "profileColor = ExpressiveProfile.userColor(account, user, null);" in (ROOT / "app/exteraless/settingslist/ExpressiveSettings.java").read_text()
    assert "!user.self" in java_block(shared, "public static void loadNameDecoration(")
    assert "ProfileDesignSync.republish(account, owner" in java_block(settings, "private void choosePublicProfileDesign()")
    assert "ProfileDesignSync.confirm(review" in java_block(settings, "private void choosePublicProfileDesign()")

    # Both Studio entrypoints commit the exact draft through the automatic publication method.
    studio = (ROOT / "app/exteraless/settingslist/ProfileStudioEditor.java").read_text()
    for entry in (java_block(settings, "private void chooseProfileStudio()"),
                  java_block(profile, "private void showProfileStudio()")):
        assert "ProfileStudioSettings.writeDraft(" in entry
        assert "ProfileDesignSync.saveStudio(account, owner" in entry
        assert entry.index("ProfileStudioSettings.writeDraft(") < entry.index("ProfileDesignSync.saveStudio(account, owner")
    header = java_block(studio, "private void createHeader()")
    assert "Saving publishes your cover" in header and "Photos and chats are not shared" in header
    assert header.index("apply.accept(draft)") < header.index("!SharedLocalPremium.hasGiftSession")
    assert "linkSavedDesign(ProfileDesignSync.review" in header
    assert "If needed, Save sends one command to the service bot." in header
    assert "ProfileDesignSync.revision(owner) != revision" in header
    assert "!ProfileDesignSync.pendingRemoval(owner)" in header
    link = java_block(studio, "private void linkSavedDesign(")
    assert "ProfileDesignSync.confirm(review" in link
    assert "getClientUserId() != review.owner()" in link
    assert "AlertDialog" not in link and "showDialog" not in link
    publication = java_block(settings, "private void choosePublicProfileDesign()")
    assert publication.index("if (!review.needsLink())") < publication.index("ProfileDesignSync.confirm(review")
    assert "ProfileDesignSync.disable(" not in publication
    assert "Stop sharing" not in publication



@pytest.mark.skipif(not shutil.which("java"), reason="requires JDK")
def test_palette_precedence_and_personal_photo(tmp_path):
    profile = (UI / "ProfileActivity.java").read_text()
    method = java_block(profile, "private boolean studioAvatarPaletteEnabled()")
    probe = tmp_path / "PaletteProbe.java"
    probe.write_text('''
    class PaletteProbe {
        static class TLRPC { static class User { long id; Photo photo; } static class Photo { boolean personal; } }
        record PublicProfileDesign(boolean palette) {}
        static class UserConfig { long getClientUserId(){return 10;} }
        static class BuiltInFeatures { static boolean palette; static boolean profileAvatarPalette(){return palette;} }
        static class ProfileDesignSync { static PublicProfileDesign own; static PublicProfileDesign ownSnapshot(long id){return own;} }
        long userId=10;
        TLRPC.User user;
        PublicProfileDesign design;
        UserConfig getUserConfig(){return new UserConfig();}
        class MessagesController { TLRPC.User getUser(long id){return user;} }
        MessagesController getMessagesController(){return new MessagesController();}
        PublicProfileDesign sharedStudioDesign(){return design;}
    ''' + method + '''
        static void check(boolean b){if(!b)throw new AssertionError();}
        public static void main(String[] args) {
            PaletteProbe p=new PaletteProbe();
            check(!p.studioAvatarPaletteEnabled());
            BuiltInFeatures.palette=true;check(p.studioAvatarPaletteEnabled());
            ProfileDesignSync.own=new PublicProfileDesign(false);check(!p.studioAvatarPaletteEnabled());
            p.userId=20;check(!p.studioAvatarPaletteEnabled()); // own global palette never applies to another user
            p.design=new PublicProfileDesign(false);check(!p.studioAvatarPaletteEnabled());
            p.design=new PublicProfileDesign(true);check(p.studioAvatarPaletteEnabled());
            p.user=new TLRPC.User();p.user.photo=new TLRPC.Photo();p.user.photo.personal=true;check(!p.studioAvatarPaletteEnabled());
            p.user.photo.personal=false;check(p.studioAvatarPaletteEnabled());
        }
    }
    ''')
    subprocess.run(["java", str(probe)], check=True)
