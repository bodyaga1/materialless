"""Actual shared preference code preserves old layouts and all new positions."""
from pathlib import Path
import shutil
import subprocess
import pytest

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"

def test_profile_avatar_position(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    files = {
        "android/content/Context.java": """
package android.content;
public class Context {
    public static final int MODE_PRIVATE = 0;
    public final SharedPreferences preferences = new SharedPreferences();
    public SharedPreferences getSharedPreferences(String name, int mode) { return preferences; }
}
""",
        "android/content/SharedPreferences.java": """
package android.content;
public class SharedPreferences {
    final java.util.Map<String, Object> values = new java.util.HashMap<>();
    public boolean getBoolean(String key, boolean def) { return (Boolean) values.getOrDefault(key, def); }
    public int getInt(String key, int def) { return (Integer) values.getOrDefault(key, def); }
    public Editor edit() { return new Editor(); }
    public class Editor {
        public Editor putBoolean(String key, boolean value) { values.put(key, value); return this; }
        public Editor putInt(String key, int value) { values.put(key, value); return this; }
        public void apply() {}
        public boolean commit() { return true; }
    }
}
""",
        "org/telegram/messenger/ApplicationLoader.java": """
package org.telegram.messenger;
public class ApplicationLoader {
    public static android.content.Context applicationContext = new android.content.Context();
}
""",
        "org/telegram/messenger/LocaleController.java": """
package org.telegram.messenger;
public class LocaleController { public static boolean isRTL; }
""",
        "AvatarPreferenceHarness.java": """
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.features.AvatarShapeIds;
import org.telegram.messenger.LocaleController;

public class AvatarPreferenceHarness {
    static void expect(boolean b, String reason) { if (!b) throw new AssertionError(reason); }
    public static void main(String[] args) {
        expect(BuiltInFeatures.profileAvatarPosition()==1, "new install defaults to center");
        expect(BuiltInFeatures.profileAvatarShape()==2, "fresh expressive shape is squircle");
        expect(BuiltInFeatures.AVATAR_SHAPE_COUNT==40, "all requested shapes");
        for (int shape:AvatarShapeIds.selectable()) {
            BuiltInFeatures.setProfileAvatarShape(shape);
            expect(BuiltInFeatures.profileAvatarShape()==shape, "shape choice round-trip");
        }
        expect(BuiltInFeatures.composerButtonShape()==0,"no existing preference preserves default");
        for (int shape: app.exteraless.features.AvatarShapeIds.composerSelectable()) {
            BuiltInFeatures.setComposerButtonShape(shape);
            expect(BuiltInFeatures.composerButtonShape()==shape,"composer preference round-trip");
        }
        expect(BuiltInFeatures.profileAvatarShape()==53,"composer preference independent of avatar");
        BuiltInFeatures.setComposerButtonShape(54);
        expect(BuiltInFeatures.composerButtonShape()==39,"invalid value ignored");
        BuiltInFeatures.setBool(BuiltInFeatures.COMPOSER_BUTTON_SHAPE,true);
        expect(BuiltInFeatures.composerButtonShape()==0,"malformed saved type falls back");
        BuiltInFeatures.setInt(BuiltInFeatures.COMPOSER_BUTTON_SHAPE,9);
        expect(BuiltInFeatures.composerButtonShape()==0,"unsupported saved ID falls back");
        BuiltInFeatures.setProfileAvatarShape(-1);
        BuiltInFeatures.setProfileAvatarShape(54);
        BuiltInFeatures.setProfileAvatarShape(4);
        expect(BuiltInFeatures.profileAvatarShape()==53, "invalid choices preserve preference");
        BuiltInFeatures.setBool(BuiltInFeatures.EXPRESSIVE_SETTINGS, false);
        expect(BuiltInFeatures.profileAvatarShape()==53, "classic mode does not delete chosen shape");
        BuiltInFeatures.setInt(BuiltInFeatures.PROFILE_AVATAR_SHAPE, 20);
        expect(BuiltInFeatures.profileAvatarShape()==2, "retired saved shape falls back");
        BuiltInFeatures.setInt(BuiltInFeatures.PROFILE_AVATAR_SHAPE, -5);
        expect(BuiltInFeatures.profileAvatarShape()==2, "out-of-range saved shape falls back");
        BuiltInFeatures.setBool(BuiltInFeatures.PROFILE_AVATAR_SHAPE, true);
        expect(BuiltInFeatures.profileAvatarShape()==2, "bad saved type falls back");
        BuiltInFeatures.setBool(BuiltInFeatures.CENTERED_PROFILE, false);
        expect(BuiltInFeatures.profileAvatarPosition()==0, "legacy left");
        LocaleController.isRTL=true;
        expect(BuiltInFeatures.profileAvatarPosition()==2, "legacy RTL right");
        BuiltInFeatures.setBool(BuiltInFeatures.EXPRESSIVE_SETTINGS, true);
        for (int position=0; position<=2; position++) {
            BuiltInFeatures.setProfileAvatarPosition(position);
            expect(BuiltInFeatures.profileAvatarPosition()==position, "persist explicit position");
            expect(BuiltInFeatures.centeredProfile()==(position==1), "legacy getter matches");
            expect(BuiltInFeatures.bool(BuiltInFeatures.CENTERED_PROFILE, true)==(position==1), "legacy value matches");
        }
        BuiltInFeatures.setProfileAvatarPosition(-1);
        BuiltInFeatures.setProfileAvatarPosition(3);
        expect(BuiltInFeatures.profileAvatarPosition()==2, "reject invalid selections");
        LocaleController.isRTL=false;
        expect(BuiltInFeatures.profileAvatarPosition()==2, "explicit physical side preserved across RTL");
        BuiltInFeatures.setBool(BuiltInFeatures.EXPRESSIVE_SETTINGS, false);
        expect(!BuiltInFeatures.centeredProfile() && BuiltInFeatures.profileAvatarPosition()==2, "not reset by disabling theme");
        BuiltInFeatures.setInt(BuiltInFeatures.PROFILE_AVATAR_POSITION, 17);
        expect(BuiltInFeatures.profileAvatarPosition()==0, "invalid saved index falls back to legacy");
        expect(BuiltInFeatures.commitOnboardingShapes(13,26,2), "checked wizard batch");
        expect(BuiltInFeatures.profileAvatarShape()==13 && BuiltInFeatures.composerButtonShape()==26
                && BuiltInFeatures.profileAvatarPosition()==2, "all three explicitly selected values persist");
        expect(!BuiltInFeatures.bool(BuiltInFeatures.CENTERED_PROFILE,true), "position retains downgrade mirror");
        expect(!BuiltInFeatures.commitOnboardingShapes(4,0,1), "retired avatar rejects whole batch");
        expect(BuiltInFeatures.composerButtonShape()==26 && BuiltInFeatures.profileAvatarPosition()==2, "invalid input has no side effect");
        expect(BuiltInFeatures.commitOnboardingShapes(null,null,1), "position-only batch");
        expect(BuiltInFeatures.profileAvatarShape()==13 && BuiltInFeatures.composerButtonShape()==26, "unspecified values preserved");
        expect(BuiltInFeatures.bool(BuiltInFeatures.CENTERED_PROFILE,false), "center mirror saved");
        expect(!BuiltInFeatures.commitOnboardingShapes(2,9,null), "unsupported composer ID rejected");
        expect(BuiltInFeatures.profileAvatarShape()==13, "invalid composer does not overwrite avatar");
        java.util.Map<String,Integer> motion = java.util.Map.of("mm_in_style",3,"mm_scroll_speed",2,BuiltInFeatures.SCROLL_APPEAR,0);
        expect(BuiltInFeatures.commitOnboardingMotion(motion), "actual checked animation keys are saved");
        expect(BuiltInFeatures.integer("mm_in_style",0)==3 && BuiltInFeatures.integer("mm_scroll_speed",0)==2 && !BuiltInFeatures.bool(BuiltInFeatures.SCROLL_APPEAR,true), "correct existing animation prefs");
        expect(!BuiltInFeatures.commitOnboardingMotion(java.util.Map.of("mm_in_style",99,"mm_scroll_speed",0)), "invalid style rejects whole batch");
        expect(BuiltInFeatures.integer("mm_scroll_speed",0)==2, "invalid style has no collateral change");
    }
}
""",
    }
    paths = []
    for name, content in files.items():
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
        paths.append(str(path))
    subprocess.run([javac, "-d", str(tmp_path), str(JAVA / "app/exteraless/features/BuiltInFeatures.java"), str(JAVA / "app/exteraless/features/AvatarShapeIds.java"), str(JAVA / "app/exteraless/camera/RoundRecorderStyle.java"), *paths], check=True)
    subprocess.run([java, "-cp", str(tmp_path), "AvatarPreferenceHarness"], check=True)
