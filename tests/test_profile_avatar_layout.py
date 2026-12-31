"""Profile avatar layout uses the same physical anchors in LTR and RTL."""
import re
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_three_portrait_positions_remain_readable_across_sizes_and_collapse(tmp_path):
    expressive = (JAVA / "app/exteraless/settingslist/ExpressiveProfile.java").read_text(encoding="utf-8")
    fields = re.findall(r"private static final int (?:CARD_TOP_GAP|CENTERED_\w+) = [^;]+;", expressive)
    geometry = expressive[expressive.index("    public static int avatarSize(int width)"):
                          expressive.index("    public static void positionLevel(")]
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text(encoding="utf-8")
    anchors = "\n".join(java_block(profile, signature) for signature in (
        "private double profileAvatarTargetCenter(",
        "private float profileCenteredAmount()",
        "private float profileAvatarSize(",
        "private float profileSideAvatarSize(",
        "private float profilePortraitLeft(",
        "private float profileSideIdentityCenter(",
        "private float profileSidePortraitTop(",
        "private float profileColumnLeft(",
        "private int profileColumnWidth(",
        "private float expressiveAvatarX()",
    ))
    harness = tmp_path / "ProfileAvatarLayout.java"
    harness.write_text("""
class BuiltInFeatures {
    static final int AVATAR_LEFT = 0, AVATAR_CENTER = 1, AVATAR_RIGHT = 2;
}
class ExpressiveProfile {
    static int dp(int x) { return x; }
    // GEOMETRY
}
public class ProfileAvatarLayout {
    static final int LEFT = 0, CENTER = 1, RIGHT = 2;
    static int dp(int x) { return x; }
    static float dpf2(float x) { return x; }
    static int lerp(int a, int b, float t) { return (int) (a + t * (b - a)); }
    static float lerp(float a, float b, float t) { return a + t * (b - a); }
    int profileAvatarPosition, previousProfileAvatarPosition;
    float profileAvatarLayoutProgress, avatarScale;
    Object profileAvatarLayoutAnimator;
    int width;
    ProfileAvatarLayout listView = this;
    int getMeasuredWidth() { return width; }
    boolean hasSeals;
    app.exteraless.badges.SealOrbitGeometry.SideLayout profileSealSideLayout(int width) {
        return hasSeals ? new app.exteraless.badges.SealOrbitGeometry.SideLayout(width, 1, ExpressiveProfile.avatarSize(width)) : null;
    }
    // PROFILE_ANCHORS

    static void same(float actual, double expected, String message) {
        if (Math.abs(actual - expected) > .001) throw new AssertionError(message + ": " + actual);
    }
    static void require(boolean good, String message) {
        if (!good) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        ProfileAvatarLayout state = new ProfileAvatarLayout();
        for (boolean hasSeals : new boolean[]{false,true}) for (int width : new int[]{240, 280, 320, 411, 600}) {
            state.hasSeals = hasSeals;
            state.width = width;
            float size = state.profileSideAvatarSize(width);
            float left = state.profilePortraitLeft(width, size, LEFT);
            float right = state.profilePortraitLeft(width, size, RIGHT);
            same(left + right + size, width, "edge portraits should mirror");
            same((float) state.profileAvatarTargetCenter(LEFT), left + size / 2f, "left drop");
            same((float) state.profileAvatarTargetCenter(RIGHT), right + size / 2f, "right drop");
            same((float) state.profileAvatarTargetCenter(CENTER), width / 2f, "center drop");
            require(left >= 0 && right + size <= width, "portrait clipped");
            int full = state.profileColumnWidth(width,64,1,LEFT);
            require(full >= 48, "side title too narrow");
            float gap = hasSeals ? 14 : 18;
            require(state.profileColumnLeft(width, full, 1, LEFT) >= left + size + gap - .002f, "left text collision");
            require(state.profileColumnLeft(width, full, 1, RIGHT) + full <= right - gap + .002f, "right text collision");
            if (hasSeals) {
                var layout = state.profileSealSideLayout(width);
                same(left,layout.identityInset,"safe rail left inset");
                same(right+size,width-layout.identityInset,"safe rail right inset");
                same(state.profileSidePortraitTop(width,0,layout.headerHeight,1)+size/2,layout.identityCenter,"side portrait centered between rails");
            } else {
                same(left,ExpressiveProfile.portraitLeft(width,size,LEFT),"left layout unchanged without seals");
                same(right,ExpressiveProfile.portraitLeft(width,size,RIGHT),"right layout unchanged without seals");
            }
            for (int position = LEFT; position <= RIGHT; position++) {
                int title = state.profileColumnWidth(width, 64, 0, position);
                same(state.profileColumnLeft(width, title, 0, position) + title / 2f, width / 2f, "collapsed title center");
                for (int step = 0; step <= 40; step++) {
                    float collapse = step / 40f;
                    float progress = collapse * collapse * (3 - 2 * collapse);
                    int column = state.profileColumnWidth(width, 64, progress, position);
                    float x = state.profileColumnLeft(width, column, progress, position);
                    require(x >= 0 && x + column <= width + .001f, "animated title clipped");
                }
            }

            // After the spring, left-to-right changes keep the 3 anchors fixed. A center↔side
            // reflow scales the portrait about the destination center, instead of a visible X jump.
            state.profileAvatarLayoutAnimator = new Object();
            for (int from = LEFT; from <= RIGHT; from++) {
                state.previousProfileAvatarPosition = from;
                for (int to = LEFT; to <= RIGHT; to++) {
                    state.profileAvatarPosition = to;
                    for (int i = 0; i <= 10; i++) {
                        state.profileAvatarLayoutProgress = i / 10f;
                        float shownSize = state.profileAvatarSize(width);
                        state.avatarScale = shownSize / 100;
                        same(state.expressiveAvatarX() + shownSize / 2f, state.profileAvatarTargetCenter(to), "spring endpoint jumps");
                    }
                }
            }
        }
    }
}
""".replace("// GEOMETRY", "\n".join(fields) + geometry).replace("// PROFILE_ANCHORS", anchors), encoding="utf-8")
    subprocess.run(["javac", "-d", str(tmp_path), str(harness),
                    str(JAVA / "app/exteraless/badges/SealOrbitGeometry.java"),
                    str(JAVA / "org/telegram/ui/Stars/ProfileGiftOrbit.java")], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "ProfileAvatarLayout"], check=True)
