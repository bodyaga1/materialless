"""Exercise the actual preset encoding and account/peer-scoped storage on a JDK."""
import shutil
import subprocess
from pathlib import Path

import pytest

SRC = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/settingslist"


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_studio_presets_and_account_isolation(tmp_path):
    files = {
        "android/content/SharedPreferences.java": """
package android.content;
public interface SharedPreferences {
    int getInt(String key, int fallback);
    Editor edit();
    interface Editor {
        Editor putInt(String key, int value);
        Editor remove(String key);
        void apply();
    }
}
""",
        "org/telegram/messenger/UserConfig.java": """
package org.telegram.messenger;
public class UserConfig {
    public static long[] ids = {123, 456};
    final int account;
    UserConfig(int a) { account = a; }
    public static UserConfig getInstance(int a) { return new UserConfig(a); }
    public long getClientUserId() { return ids[account]; }
}
""",
        "org/telegram/messenger/MessagesController.java": """
package org.telegram.messenger;
import android.content.SharedPreferences;
import java.util.*;
public class MessagesController {
    public static final Store[] stores = {new Store(), new Store()};
    public static SharedPreferences getMainSettings(int a) { return stores[a]; }
    public static class Store implements SharedPreferences {
        public final Map<String,Object> data = new HashMap<>();
        public int getInt(String key, int fallback) {
            return (Integer)data.getOrDefault(key, fallback);
        }
        public Editor edit() { return new Editor() {
            public Editor putInt(String key, int value) { data.put(key, value); return this; }
            public Editor remove(String key) { data.remove(key); return this; }
            public void apply() {}
        }; }
    }
}
""",
        "StudioHarness.java": """
import app.exteraless.settingslist.ProfileStudioStyle;
import app.exteraless.settingslist.ProfileStudioSettings;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.MessagesController;
public class StudioHarness {
    static void expect(boolean ok, String label) { if (!ok) throw new AssertionError(label); }
    public static void main(String[] args) {
        int count = 0;
        for (int c=0;c<4;c++) for (int a=0;a<7;a++) for (int p=0;p<4;p++) for (boolean l:new boolean[]{false,true}) {
            int v = ProfileStudioStyle.pack(c,a,p,l);
            expect(ProfileStudioStyle.valid(v), "packed value");
            expect(ProfileStudioStyle.cover(v)==c && ProfileStudioStyle.accent(v)==a &&
                    ProfileStudioStyle.position(v)==p && ProfileStudioStyle.list(v)==l, "roundtrip");
            expect(ProfileStudioStyle.importCode(ProfileStudioStyle.exportCode(v))==v, "transfer");
            for (int inherit=0;inherit<3;inherit++) {
                expect(ProfileStudioStyle.effectivePosition(v,inherit)==(p==0?inherit:p-1), "position");
            }
            count++;
        }
        expect(count==224, "complete style combinations");
        for (String code : new String[]{null,"","MLP1-FF","MLP2-01","MLP1-000","1","MLP1-1z"}) {
            expect(ProfileStudioStyle.importCode(code)==-1, "reject malformed code");
        }
        for (int preset: ProfileStudioStyle.PRESETS) expect(ProfileStudioStyle.valid(preset),"preset");
        int v = ProfileStudioStyle.PRESETS[2], w = ProfileStudioStyle.PRESETS[3];
        expect(ProfileStudioSettings.read(0,777)==0,"missing default");
        expect(ProfileStudioSettings.write(0,123,777,v),"first peer");
        expect(ProfileStudioSettings.write(0,123,-777,w),"signed chat distinct");
        expect(ProfileStudioSettings.write(1,456,777,w),"other account");
        expect(ProfileStudioSettings.read(0,777)==v,"first peer untouched");
        expect(ProfileStudioSettings.read(0,-777)==w,"chat distinct");
        expect(ProfileStudioSettings.read(1,777)==w,"account distinct");
        UserConfig.ids[0]=789;
        expect(ProfileStudioSettings.read(0,777)==0,"new account owner inherits");
        expect(!ProfileStudioSettings.write(0,123,777,w),"reject stale editor");
        UserConfig.ids[0]=123;
        expect(ProfileStudioSettings.read(0,777)==v,"old owner preserved");
        expect(!ProfileStudioSettings.write(0,123,777,255),"reject invalid value");
        expect(ProfileStudioSettings.write(0,123,777,0),"reset");
        expect(ProfileStudioSettings.read(0,777)==0 &&
            !MessagesController.stores[0].data.containsKey(ProfileStudioStyle.preferenceKey(123,777)), "reset removes");
        MessagesController.stores[0].data.put(ProfileStudioStyle.preferenceKey(123,777),"bad");
        expect(ProfileStudioSettings.read(0,777)==0,"malformed stored value");
    }
}
""",
    }
    paths = []
    for path, content in files.items():
        dest = tmp_path / path
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_text(content)
        paths.append(str(dest))
    subprocess.run(["javac", "-d", str(tmp_path), *paths, str(SRC / "ProfileStudioStyle.java"),
                    str(SRC / "ProfileStudioSettings.java")], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "StudioHarness"], check=True)


def test_avatar_preview_and_settings_bind_image_to_source_account():
    for name in ("AvatarShapePicker.java", "AvatarFramePicker.java", "AvatarPhotoCropPicker.java"):
        code = (SRC / name).read_text()
        assert "placeholder.setInfo(account, user)" in code
        assert code.index("preview.getImageReceiver().setCurrentAccount(account)") < code.index("preview.setImage(")
    studio = (SRC / "ProfileStudioEditor.java").read_text()
    assert studio.index("avatar.getImageReceiver().setCurrentAccount(account)") < studio.index("avatar.setImage(")
    settings = (SRC.parents[2] / "org/telegram/ui/SettingsActivity.java").read_text()
    bind = settings.split("public void setInfo(TLRPC.User user)", 1)[1].split("private int lastNavigationBarColor", 1)[0]
    for prefix in ("", "expressive."):
        assert prefix + "avatarDrawable.setInfo(currentAccount, user)" in bind
        assert bind.index(prefix + "avatarView.getImageReceiver().setCurrentAccount(currentAccount)") < bind.index(prefix + "avatarView.setImage(")
