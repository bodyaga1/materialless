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
import app.exteraless.settingslist.ProfileStudioDraft;
import app.exteraless.settingslist.AvatarFrameValues;
import app.exteraless.settingslist.AvatarPhotoCropValues;
import app.exteraless.features.AvatarShapeIds;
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
        int frame=AvatarFrameValues.withColorSpec(
                AvatarFrameValues.of(AvatarFrameValues.DOUBLE, 8, AvatarFrameValues.THEME),
                AvatarFrameValues.customColor(0xffe684a2));
        var crop=new AvatarPhotoCropValues(180, 44, -15);
        var own=new ProfileStudioDraft(v, AvatarShapeIds.DEFAULT, frame, crop);
        var foreign=new ProfileStudioDraft(w, 3, frame, AvatarPhotoCropValues.DEFAULT);
        expect(own.valid(true) && foreign.valid(false),"draft validation");
        expect(ProfileStudioDraft.importCode(own.exportCode(),own,true).equals(own),"complete portable avatar code");
        expect(ProfileStudioDraft.importCode(ProfileStudioStyle.exportCode(w),own,true).equals(own.withStyle(w)),"old style codes preserve avatar");
        expect(ProfileStudioDraft.importCode("MLP2-FF-03-00000000-FFFFFF",own,true)==null,"bad full code rejected");
        expect(ProfileStudioDraft.importCode("MLP2-01-04-00000000-000000",own,true)==null,"retired shape and bad frame rejected");
        var inherit=new ProfileStudioDraft(0,-1,-1,AvatarPhotoCropValues.DEFAULT);
        expect(inherit.valid(false) && !inherit.valid(true),"inherit foreign avatar only");
        var imported=ProfileStudioDraft.importCode(inherit.exportCode(),own,true);
        expect(imported.shape()==own.shape() && imported.frame()==own.frame(),"inherited code keeps own avatar choices");
        expect(ProfileStudioDraft.importCode(own.exportCode(),foreign,false).crop().equals(AvatarPhotoCropValues.DEFAULT),"foreign crop never imported");
        expect(ProfileStudioSettings.writeDraft(0,123,777,false,foreign),"save foreign overrides together");
        expect(ProfileStudioSettings.readShape(0,777)==3 && ProfileStudioSettings.readFrame(0,777)==frame,"individual avatar style");
        expect(ProfileStudioSettings.readShape(0,-777)==-1 && ProfileStudioSettings.readFrame(1,777)==-1,"no peer/account leakage");
        expect(!ProfileStudioSettings.writeDraft(0,123,777,true,own),"foreign identity cannot be treated as owner");
        expect(ProfileStudioSettings.writeDraft(0,123,123,true,own),"save own studio style separately from shared avatar prefs");
        expect(ProfileStudioSettings.readShape(0,123)==-1 && ProfileStudioSettings.readFrame(0,123)==-1,"own shape/frame remain globally managed");
        var ownerDraft=ProfileStudioSettings.readDraft(0,123,true,2,frame,crop);
        expect(ownerDraft.shape()==2 && ownerDraft.frame()==frame && ownerDraft.crop().equals(crop),"own draft reflects shared values");
        var loaded=ProfileStudioSettings.readDraft(0,777,false,2,AvatarFrameValues.DEFAULT,crop);
        expect(loaded.equals(foreign),"foreign editor loads only its own overrides");
        UserConfig.ids[0]=789;
        expect(!ProfileStudioSettings.writeDraft(0,123,777,false,inherit),"stale draft cannot replace previous owner appearance");
        expect(ProfileStudioSettings.readShape(0,777)==-1,"new owner inherits");
        UserConfig.ids[0]=123;
        expect(ProfileStudioSettings.readShape(0,777)==3,"stale editor left existing override intact");
        expect(!ProfileStudioSettings.writeDraft(0,123,777,false,foreign.withShape(4)),"retired override rejected");
        expect(ProfileStudioSettings.writeDraft(0,123,777,false,inherit),"reset peer");
        expect(ProfileStudioSettings.readShape(0,777)==-1 && ProfileStudioSettings.readFrame(0,777)==-1,"reset removes overrides");
        expect(ProfileStudioSettings.readDraft(0,777,false,2,frame,crop).effectiveShape(2)==2,"inherit effective shape");
        MessagesController.stores[0].data.put(ProfileStudioStyle.preferenceKey(123,777)+"_shape",4);
        MessagesController.stores[0].data.put(ProfileStudioStyle.preferenceKey(123,777)+"_frame","bad");
        expect(ProfileStudioSettings.readShape(0,777)==-1 && ProfileStudioSettings.readFrame(0,777)==-1,"corrupt overrides revert to inherit");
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
                    str(SRC / "ProfileStudioSettings.java"), str(SRC / "ProfileStudioDraft.java"),
                    str(SRC / "AvatarFrameValues.java"), str(SRC / "AvatarPhotoCropValues.java"),
                    str(SRC.parent / "features/AvatarShapeIds.java")], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "StudioHarness"], check=True)


def test_avatar_preview_and_settings_bind_image_to_source_account():
    for name in ("AvatarShapePicker.java", "AvatarFramePicker.java", "AvatarPhotoCropPicker.java"):
        code = (SRC / name).read_text()
        assert "placeholder.setInfo(account, user)" in code
        assert code.index("preview.getImageReceiver().setCurrentAccount(account)") < code.index("preview.setImage(")
    studio = (SRC / "ProfileStudioPreview.java").read_text()
    assert studio.index("avatar.getImageReceiver().setCurrentAccount(account)") < studio.index("avatar.setImage(")
    settings = (SRC.parents[2] / "org/telegram/ui/SettingsActivity.java").read_text()
    bind = settings.split("public void setInfo(TLRPC.User user)", 1)[1].split("private int lastNavigationBarColor", 1)[0]
    for prefix in ("", "expressive."):
        assert prefix + "avatarDrawable.setInfo(currentAccount, user)" in bind
        assert bind.index(prefix + "avatarView.getImageReceiver().setCurrentAccount(currentAccount)") < bind.index(prefix + "avatarView.setImage(")


def test_fullscreen_studio_has_one_apply_boundary_and_real_preview():
    editor = (SRC / "ProfileStudioEditor.java").read_text()
    preview = (SRC / "ProfileStudioPreview.java").read_text()
    panel = (SRC / "ProfileStudioAvatarPanel.java").read_text()
    assert "class ProfileStudioEditor extends BaseFragment" in editor
    assert "ProfileStudioPreview(context" in editor and "ProfileStudioAvatarPanel.create(" in editor
    assert "case AVATAR" in editor and "case COVER" in editor and "case COLORS" in editor and "case LAYOUT" in editor
    # The released position (even one still springing into place) must update the draft before one-shot Apply.
    assert editor.count("apply.accept(draft)") == 1
    assert editor.index("preview.finishPlacementForApply()") < editor.index("committed = true;") < editor.index("apply.accept(draft)")
    assert "ProfileStudioDraft.importCode(" in editor and "draft.exportCode()" in editor
    assert "avatar.setDraftAppearance(" in preview and "AvatarPositionDrag.attach(" in preview
    for code in (editor, preview, panel):
        assert "BuiltInFeatures.setInt(" not in code
        assert "BuiltInFeatures.setProfileAvatar" not in code
        assert "ProfileStudioSettings.write" not in code
        assert "AvatarFrameStyle.apply(" not in code
        assert "AvatarPhotoCrop.save(" not in code
    src = SRC.parents[2]
    for path in (src / "org/telegram/ui/ProfileActivity.java",
                 SRC.parent / "settings/MateriallessSettingsActivity.java"):
        code = path.read_text()
        assert "presentFragment(ProfileStudioEditor.create(" in code
        assert "ProfileStudioSettings.writeDraft(" in code
        assert "AvatarFrameStyle.apply(draft.frame())" in code
