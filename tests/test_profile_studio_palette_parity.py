"""A native Premium cover and photo-derived action colors are independent."""
from pathlib import Path
import shutil
import subprocess
import tempfile

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
ML = JAVA / "app/exteraless"
STUDIO = ML / "settingslist"
RENDERER = (STUDIO / "ExpressiveProfile.java").read_text()


def test_both_studio_routes_and_native_profile_resolve_same_appearance():
    settings = java_block((ML / "settings/MateriallessSettingsActivity.java").read_text(), "private void chooseProfileStudio()")
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
    assert "getMessagesController().getUser(owner)" in settings
    assert "cached.id == owner" in settings and "user.id != owner" in settings
    assert "ExpressiveProfile.userColor(account, user, null)" in settings
    assert "ProfileStudioEditor.ownProfileSubtitle(account, user, getMessagesController().getUserFull(owner))" in settings
    assert "ProfileActionsView.KEY_SETTINGS" not in settings
    assert "ProfileStudioEditor.ownProfileSubtitle(currentAccount, user, userInfo)" in profile
    assert "peerColor == null" not in java_block(profile, "private void syncProfileAvatarPalette()")
    assert "peerColor != null" not in java_block(profile, "private void applyProfileAvatarPalette(")
    assert "studioAvatarPaletteEnabled()" in java_block(profile, "private void syncProfileAvatarPalette()")
    preview = (STUDIO / "ProfileStudioPreview.java").read_text()
    assert "photoPalette = self || avatarColors" in preview
    assert "renderer.setAvatarPaletteSeed(inheritedAccent)" in preview
    assert "design != null && design.palette()" in preview
    assert "nativeProfileGradientCenterY(avatar.getY())" in preview
    assert "nativeProfileGradientRadius()" in preview
    assert "ExpressiveProfile.nativeProfileGradientCenterY(backgroundGradientY)" in profile
    assert "ExpressiveProfile.nativeProfileGradientRadius()" in profile
    assert "pattern.set(identity.pattern(), false)" in preview
    assert "PeerColorActivity.adaptProfileEmojiColor(nativeColor.getBgColor1" in preview
    assert "hasImageLoaded()" in preview


@pytest.mark.skipif(not shutil.which("java"), reason="Java source launcher required")
def test_action_seed_changes_while_native_background_wash_is_identical():
    methods = "\n".join(java_block(RENDERER, sig) for sig in (
        "public void theme(", "private int effectivePaletteSeed()", "public boolean setAvatarPaletteSeed(",
        "public int heroColor()", "private int readableAvatarSurface(",
        "public static float nativeProfileGradientRadius()", "public static float nativeProfileGradientCenterY(",
        "public void drawWash(", "void drawWash(Canvas canvas, int width, int barHeight, int bottom, boolean peer, int base, int ink)",
    ))
    harness = """
import java.util.Arrays;
class Probe {
    static int dp(int x) { return x; }
    static class Theme {
        static final int key_profile_title=1;
        interface ResourcesProvider {}
        static int getColor(int key, ResourcesProvider provider) { return 0xeeeeee; }
    }
    static class ExpressiveStyle {
        final int primary, hero;
        boolean dark=true;
        ExpressiveStyle(int seed) { primary=seed+100; hero=seed+200; }
        int pastel(int shift) { return hero+shift; }
        static int mix(int a, int b, float t) { return Math.round(a*(1-t)+b*t); }
    }
    static class AvatarPalette {
        static ExpressiveStyle style(Theme.ResourcesProvider p,int s) { return new ExpressiveStyle(s); }
        static int contrastSurface(int a,int b) { return a; }
    }
    static class ProfileStudioStyle {
        static final int COVER_DEFAULT=0,COVER_AURORA=1,COVER_SOLID=2,COVER_ORBIT=3;
        static int accentSeed(int style) { return style; }
        static int coverMask(int style) { return 1; }
        static boolean hasCover(int style,int cover) { return cover==0; }
    }
    static class Cover { void invalidate() {} }
    static class LocaleController { static boolean isRTL; }
    static class Shader { enum TileMode { CLAMP } }
    static class LinearGradient extends Shader {
        final int[] rgba;
        LinearGradient(int a,int b,int c,int d,int[] rgba,Object x,TileMode mode) { this.rgba=rgba; }
    }
    static class Paint {
        enum Style { FILL }
        void setStyle(Style s){} void setShader(Shader s){} void setAlpha(int a){}
    }
    static class Canvas { void drawRect(int a,int b,int c,int d,Paint p){} }
    Theme.ResourcesProvider resourcesProvider;
    ExpressiveStyle colors, nativeCoverColors;
    int avatarPaletteSeed, studioStyle, heroColor, nativeCoverHero, profileTitleColor, actions;
    final Cover cover=new Cover();
    LinearGradient wash;
    int washWidth,washBase,washInk;
    boolean washRtl,washPeer;
    final Paint art=new Paint();
    // METHODS
    public static void main(String[] args) {
        Probe v=new Probe();v.theme(null);
        int themeButton=v.colors.primary, themeHero=v.heroColor;
        v.drawWash(new Canvas(), 400, 0, 320, true);
        int[] oldNative=v.wash.rgba.clone();
        int oldNativeHero=v.nativeCoverHero;
        assert v.setAvatarPaletteSeed(1000);
        assert v.colors.primary != themeButton && v.heroColor!=themeHero;
        assert v.nativeCoverHero==oldNativeHero;
        v.drawWash(new Canvas(), 400, 0, 320, true);
        assert Arrays.equals(oldNative,v.wash.rgba):"avatar tone leaked into the native Premium cover";
        v.drawWash(new Canvas(), 400, 0, 320, false);
        assert !Arrays.equals(oldNative,v.wash.rgba):"ordinary cover should follow avatar";
        assert v.setAvatarPaletteSeed(0) && v.colors.primary==themeButton;
        v.studioStyle=777;v.theme(null);
        int explicit=v.colors.primary;
        v.setAvatarPaletteSeed(1000);assert v.colors.primary==explicit:"manual palette must win";
        assert nativeProfileGradientRadius()==192;
        assert nativeProfileGradientCenterY(27)==123;
    }
}
"""
    with tempfile.TemporaryDirectory() as tmp:
        path=Path(tmp)/"Probe.java"
        path.write_text(harness.replace("// METHODS", methods))
        subprocess.run(["java", "-ea", str(path)], check=True)


def test_settings_header_actions_follow_avatar_even_with_native_cover_or_studio_palette_off():
    settings = (STUDIO / "ExpressiveSettings.java").read_text()
    sync = java_block(settings, "private void syncAvatarPalette()")
    assert "if (avatarView.isAttachedToWindow()) avatarPalette.update(avatarView.getImageReceiver(), true)" in sync
    assert "profileColor" not in sync and "avatarPaletteEnabled()" not in sync
    actions = java_block(settings, "private void applyProfileActionColors()")
    assert "final int seed = avatarPaletteSeed != 0 ? avatarPaletteSeed" in actions
    assert "new ExpressiveStyle(colors.get(Theme.key_windowBackgroundGray), seed)" in actions
    assert "final int primary = avatarPaletteSeed != 0 ? actionColors.primary : seed" in actions
    assert "useAvatarPalette()" not in actions and "profileColor" not in actions
    assert "final int buttonBg = actionColors.surface" in actions
    assert "final int onButton = actionColors.text" in actions
    profile = (STUDIO / "ExpressiveProfile.java").read_text()
    assert "int bg = isMain ? colors.primary : colors.surface" in profile
    assert "applyProfileActionSurface(accountsButton" in actions and "applyProfileActionSurface(editButton" in actions
    assert "applyProfileActionSurface(cameraButton" in actions
    # The original cover and separate Studio preference remain unchanged.
    cover_gate = java_block(settings, "private boolean useAvatarPalette()")
    assert "avatarPaletteEnabled() && profileColor == null && avatarPaletteSeed != 0" in cover_gate
    colors = java_block(settings, "public void applyColors()")
    assert "profileColor.getBgColor1(dark)" in colors
    assert "useAvatarPalette() ? avatarPaletteSeed : 0" in colors
    assert "applyProfileActionColors()" in colors
    assert "avatarView.observeImage(receiver -> syncAvatarPalette(), avatarPalette::suspend)" in settings
