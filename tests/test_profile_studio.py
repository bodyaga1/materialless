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
        "app/exteraless/features/BuiltInFeatures.java": """
package app.exteraless.features;
public class BuiltInFeatures {
    public static boolean palette;
    public static boolean profileAvatarPalette() { return palette; }
}
""",
        "app/exteraless/settingslist/PublicProfileDesign.java": """
package app.exteraless.settingslist;
public record PublicProfileDesign(int style, int shape, int frame, int crop, boolean palette, boolean hideStar) {}
""",
        "app/exteraless/premium/ProfileDesignSync.java": """
package app.exteraless.premium;
import app.exteraless.settingslist.PublicProfileDesign;
public class ProfileDesignSync {
    public static PublicProfileDesign own, shared;
    public static PublicProfileDesign ownSnapshot(long owner) { return owner==123 ? own : null; }
    public static PublicProfileDesign remote(long peer) { return peer==777 ? shared : null; }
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
        for (int c=0;c<4;c++) for (int a=0;a<7;a++) for (int p=0;p<4;p++) for (boolean l:new boolean[]{false,true})
        for (boolean show:new boolean[]{false,true}) {
            int legacy = ProfileStudioStyle.pack(c,a,p,l);
            int v = ProfileStudioStyle.pack(c,a,p,l,show);
            expect(ProfileStudioStyle.valid(v), "packed value");
            expect(ProfileStudioStyle.cover(v)==c && ProfileStudioStyle.accent(v)==a &&
                    ProfileStudioStyle.position(v)==p && ProfileStudioStyle.list(v)==l &&
                    ProfileStudioStyle.showWithProfileCustomization(v)==show, "roundtrip");
            expect(legacy==((c | a << 2 | p << 5 | (l ? 128 : 0))) &&
                    v==(legacy | (show?0:256)), "original packed bits retain exact meaning");
            expect(ProfileStudioStyle.showWithProfileCustomization(legacy), "old data defaults to showing both");
            expect(ProfileStudioStyle.importCode(ProfileStudioStyle.exportCode(v))==v, "transfer");
            expect(ProfileStudioStyle.importCode(String.format("MLP1-%02X",legacy))==legacy,"legacy standalone code");
            expect(ProfileStudioStyle.presetAppearance(v)==legacy,"preset selected despite independent flag");
            expect(ProfileStudioStyle.withProfileCustomization(v,!show)==(v^256),"toggle only changes extension bit");
            expect(ProfileStudioStyle.withCover(v,(c+1)%4)==ProfileStudioStyle.pack((c+1)%4,a,p,l,show),"cover preserves");
            expect(ProfileStudioStyle.withAccent(v,(a+1)%7)==ProfileStudioStyle.pack(c,(a+1)%7,p,l,show),"palette preserves");
            expect(ProfileStudioStyle.withPosition(v,(p+1)%4)==ProfileStudioStyle.pack(c,a,(p+1)%4,l,show),"position preserves");
            expect(ProfileStudioStyle.withList(v,!l)==ProfileStudioStyle.pack(c,a,p,!l,show),"layout preserves");
            for (int preset: ProfileStudioStyle.PRESETS) {
                expect(ProfileStudioStyle.withPreset(v,preset)==(preset | (show?0:256)),"preset preserves");
            }
            for (int inherit=0;inherit<3;inherit++) {
                expect(ProfileStudioStyle.effectivePosition(v,inherit)==(p==0?inherit:p-1), "position");
            }
            count++;
        }
        expect(count==448, "complete style combinations");
        for(int c=4;c<8;c++) for (int a=0;a<7;a++) for (int p=0;p<4;p++)
        for (boolean l:new boolean[]{false,true}) for (boolean show:new boolean[]{false,true}) {
            int value=ProfileStudioStyle.pack(c,a,p,l,show);
            expect(ProfileStudioStyle.isLive(c) && ProfileStudioStyle.valid(value), "live cover bits");
            expect(ProfileStudioStyle.cover(value)==c && ProfileStudioStyle.accent(value)==a &&
                    ProfileStudioStyle.position(value)==p && ProfileStudioStyle.list(value)==l &&
                    ProfileStudioStyle.showWithProfileCustomization(value)==show,"live roundtrip");
            expect(ProfileStudioStyle.importCode(ProfileStudioStyle.exportCode(value))==value,"live code roundtrip");
            expect(ProfileStudioStyle.withAccent(value,(a+1)%7)==ProfileStudioStyle.pack(c,(a+1)%7,p,l,show),"live palette");
            expect(ProfileStudioStyle.withPosition(value,(p+1)%4)==ProfileStudioStyle.pack(c,a,(p+1)%4,l,show),"live position");
            expect(ProfileStudioStyle.withList(value,!l)==ProfileStudioStyle.pack(c,a,p,!l,show),"live cards");
            expect(ProfileStudioStyle.withProfileCustomization(value,!show)==(value^256), "live ornaments flag");
            expect(ProfileStudioStyle.withCover(value,c-4)==ProfileStudioStyle.pack(c-4,a,p,l,show),"old cover after live");
            expect(ProfileStudioStyle.withCover(value,c-4+4)==value,"live reselection");
            expect(ProfileStudioStyle.presetAppearance(value)==(value&~256),"live flag retained");
        }
        // Every old pair remains portable. A third cover upgrades to the layered format.
        for (int first=4;first<8;first++) for (int second=4;second<8;second++) if (first!=second) {
            int one=ProfileStudioStyle.pack(first,6,3,true,false);
            int pair=ProfileStudioStyle.toggleLiveCover(one,second);
            expect(ProfileStudioStyle.valid(pair) && ProfileStudioStyle.cover(pair)==first &&
                ProfileStudioStyle.secondCover(pair)==second && ProfileStudioStyle.hasCover(pair,first) &&
                ProfileStudioStyle.hasCover(pair,second), "pair encoding");
            expect(!ProfileStudioStyle.hasCover(pair,0),"default not selected");
            expect(ProfileStudioStyle.exportCode(pair).startsWith("MLP4-") &&
                ProfileStudioStyle.importCode(ProfileStudioStyle.exportCode(pair))==pair, "pair code");
            expect(ProfileStudioStyle.accent(pair)==6 && ProfileStudioStyle.position(pair)==3 &&
                ProfileStudioStyle.list(pair) && !ProfileStudioStyle.showWithProfileCustomization(pair), "pair keeps style fields");
            for (int third=0;third<8;third++) if (third!=first && third!=second) {
                int triple=ProfileStudioStyle.toggleCover(pair,third);
                expect(ProfileStudioStyle.coverMask(triple)==((1<<first)|(1<<second)|(1<<third)),
                    "third cover combines");
                expect(ProfileStudioStyle.exportCode(triple).startsWith("MLP5-"),"extended code");
                expect(ProfileStudioStyle.importCode(ProfileStudioStyle.exportCode(triple))==triple,
                    "extended code roundtrip");
            }
            expect(ProfileStudioStyle.toggleLiveCover(pair,second)==one,"remove second");
            int remaining=ProfileStudioStyle.toggleLiveCover(pair,first);
            expect(remaining==ProfileStudioStyle.withCover(pair,second),"remove first promotes second");
            expect(ProfileStudioStyle.toggleLiveCover(remaining,second)==ProfileStudioStyle.withCover(pair,0),"remove last");
            expect(ProfileStudioStyle.withCover(pair,2)==ProfileStudioStyle.pack(2,6,3,true,false),"static cover removes pair");
            expect(ProfileStudioStyle.secondCover(ProfileStudioStyle.withAccent(pair,0))==second &&
                ProfileStudioStyle.secondCover(ProfileStudioStyle.withPosition(pair,1))==second &&
                ProfileStudioStyle.secondCover(ProfileStudioStyle.withList(pair,false))==second &&
                ProfileStudioStyle.secondCover(ProfileStudioStyle.withProfileCustomization(pair,true))==second,
                "other edits preserve pair");
        }
        // Exhaust all non-empty subsets and independent setting fields.
        for(int mask=1;mask<256;mask++) {
            int first=Integer.numberOfTrailingZeros(mask);
            int style=ProfileStudioStyle.pack(first,6,3,true,false);
            for (int c=0;c<8;c++) if(c!= first && (mask&(1<<c))!=0)
                style=ProfileStudioStyle.toggleCover(style,c);
            expect(ProfileStudioStyle.valid(style) && ProfileStudioStyle.coverMask(style)==mask, "all 255 masks");
            expect(ProfileStudioStyle.hasLiveCover(style)==((mask&0xf0)!=0),"any live layer");
            expect(ProfileStudioStyle.hasOrnaments(style)==((mask&9)!=0),"each ornament layer");
            expect(ProfileStudioStyle.importCode(ProfileStudioStyle.exportCode(style))==style, "roundtrip");
            expect(ProfileStudioStyle.coverMask(ProfileStudioStyle.withAccent(style,1))==mask &&
                ProfileStudioStyle.coverMask(ProfileStudioStyle.withPosition(style,1))==mask &&
                ProfileStudioStyle.coverMask(ProfileStudioStyle.withList(style,false))==mask &&
                ProfileStudioStyle.coverMask(ProfileStudioStyle.withProfileCustomization(style,true))==mask,
                "other edits preserve all masks");
            for (int c=0;c<8;c++)
                expect(ProfileStudioStyle.coverMask(ProfileStudioStyle.toggleCover(style,c))==
                    ((mask^(1<<c))==0 ? 1 : mask^(1<<c)), "toggle each cover");
        }
        for (String code : new String[]{"MLP5-000000","MLP5-004000","MLP5-00C001",
                                      "MLP5-00C400","MLP5-00C800","MLP5-40C000"})
            expect(ProfileStudioStyle.importCode(code)==-1, "reject malformed layered codes");
        for (String code : new String[]{"MLP3-C04","MLP4-0800","MLP4-0C00","MLP4-2C00","MLP4-0400"})
            expect(ProfileStudioStyle.importCode(code)==-1,"reject invalid pair code");
        expect(ProfileStudioStyle.showWithProfileCustomization(ProfileStudioStyle.DEFAULT),"fresh defaults show ornaments");
        expect(!ProfileStudioStyle.valid(512) && !ProfileStudioStyle.valid(511) && !ProfileStudioStyle.valid(-1),
                "reject unknown extension bits and invalid palette");
        for (String code : new String[]{null,"","MLP1-FF","MLP2-01","MLP1-000","1","MLP1-1z","MLP3-200","MLP3-1FF","MLP3-00","MLP3-0000"}) {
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
        expect(ProfileStudioDraft.importCode(ProfileStudioStyle.exportCode(w),own,true).equals(own.withStyle(w)),"style codes preserve avatar");
        var liveDraft=own.withStyle(ProfileStudioStyle.withCover(own.style(),ProfileStudioStyle.COVER_SNOW));
        expect(ProfileStudioDraft.importCode(liveDraft.exportCode(),own,true).equals(liveDraft),"live full code preserves avatar");
        expect(ProfileStudioSettings.writeDraft(0,123,123,true,liveDraft),"live local profile saved");
        expect(ProfileStudioStyle.cover(ProfileStudioSettings.read(0,123))==ProfileStudioStyle.COVER_SNOW,"live local profile restored");
        var dualDraft=liveDraft.withStyle(ProfileStudioStyle.toggleLiveCover(liveDraft.style(),ProfileStudioStyle.COVER_STARS));
        expect(ProfileStudioDraft.importCode(dualDraft.exportCode(),own,true).equals(dualDraft),"dual full code roundtrip");
        expect(ProfileStudioDraft.importCode(ProfileStudioStyle.exportCode(dualDraft.style()),own,true)
                .equals(own.withStyle(dualDraft.style())),"dual style-only code roundtrip");
        expect(ProfileStudioDraft.importCode(dualDraft.exportCode().replace("MLP4-","MLP3-"),own,true)==null,"no ambiguous legacy encoding");
        expect(ProfileStudioSettings.writeDraft(0,123,123,true,dualDraft),"save own dual style");
        expect(ProfileStudioSettings.read(0,123)==ProfileStudioStyle.withPosition(dualDraft.style(),0),"normalization preserves secondary");
        expect(ProfileStudioSettings.read(1,123)==ProfileStudioStyle.DEFAULT,"pair local to account");
        var allDraft=dualDraft;
        for(int cover=0;cover<8;cover++) if(!ProfileStudioStyle.hasCover(allDraft.style(),cover))
            allDraft=allDraft.withStyle(ProfileStudioStyle.toggleCover(allDraft.style(),cover));
        expect(ProfileStudioStyle.coverMask(allDraft.style())==255,"all eight");
        expect(allDraft.exportCode().length()<=32 &&
                ProfileStudioDraft.importCode(allDraft.exportCode(),own,true).equals(allDraft),
                "MLP5 complete code fits editor and roundtrips");
        expect(ProfileStudioSettings.writeDraft(0,123,123,true,allDraft),"persist all backgrounds");
        expect(ProfileStudioStyle.coverMask(ProfileStudioSettings.read(0,123))==255,"all eight restored");
        var hidden=own.withStyle(ProfileStudioStyle.withProfileCustomization(v,false));
        expect(ProfileStudioDraft.importCode(hidden.exportCode(),own,true).equals(hidden),"MLP3 imports explicit hide");
        expect(ProfileStudioDraft.importCode(own.exportCode(),hidden,true).equals(own),"MLP3 imports explicit show");
        int hiddenOtherStyle=ProfileStudioStyle.withProfileCustomization(w,false);
        expect(ProfileStudioDraft.importCode(String.format("MLP1-%02X",w),hidden,true)
                .equals(hidden.withStyle(hiddenOtherStyle)),"MLP1 preserves unspecified ornaments and avatar");
        String old2=String.format("MLP2-%02X-%02X-%08X-%06X",w,AvatarShapeIds.DEFAULT,frame,crop.encode());
        expect(ProfileStudioDraft.importCode(old2,hidden,true).equals(own.withStyle(hiddenOtherStyle)),
                "MLP2 preserves unspecified ornaments and imports shape/frame/crop");
        expect(ProfileStudioDraft.importCode("MLP3-200-03-0A000000-004F50",own,true)==null,"unknown extension rejected");
        expect(ProfileStudioDraft.importCode("MLP3-1FF-03-0A000000-004F50",own,true)==null,"invalid extended palette rejected");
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
        app.exteraless.features.BuiltInFeatures.palette=true;
        expect(ProfileStudioSettings.readDraft(0,123,true,2,frame,crop).palette(),"legacy palette imported into own draft");
        app.exteraless.premium.ProfileDesignSync.own=new app.exteraless.settingslist.PublicProfileDesign(v, 2, frame, crop.encode(), false, true);
        expect(!ProfileStudioSettings.readDraft(0,123,true,2,frame,crop).palette(),"account snapshot wins over global palette");
        app.exteraless.premium.ProfileDesignSync.own=null;
        app.exteraless.features.BuiltInFeatures.palette=false;
        var loaded=ProfileStudioSettings.readDraft(0,777,false,2,AvatarFrameValues.DEFAULT,crop);
        expect(loaded.equals(foreign),"foreign editor loads only its own overrides");
        // Public presentation is inherited, not persisted as a local override. Explicit local customization wins.
        app.exteraless.premium.ProfileDesignSync.shared=new app.exteraless.settingslist.PublicProfileDesign(v, 2, AvatarFrameValues.DEFAULT, crop.encode(), true, true);
        expect(ProfileStudioSettings.read(1,777)==w,"explicit account-local style wins over remote default");
        expect(ProfileStudioSettings.readShape(1,777)==2 && ProfileStudioSettings.readFrame(1,777)==AvatarFrameValues.DEFAULT,"missing peer choices inherit published shape/frame");
        expect(ProfileStudioSettings.read(0,777)==foreign.style() && ProfileStudioSettings.readShape(0,777)==foreign.shape(),"individual owner overrides win");
        expect(ProfileStudioSettings.foreignDesign(0,-777)==null && ProfileStudioSettings.foreignDesign(0,123)==null,"no remote lookup for chats or own profile");
        app.exteraless.premium.ProfileDesignSync.shared=null;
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
        var hiddenPeer=foreign.withStyle(ProfileStudioStyle.withProfileCustomization(w,false));
        expect(ProfileStudioSettings.writeDraft(0,123,777,false,hiddenPeer),"write extended style for this peer");
        expect(ProfileStudioSettings.readDraft(0,777,false,2,frame,crop).equals(hiddenPeer),"read extended peer draft");
        expect(ProfileStudioStyle.showWithProfileCustomization(ProfileStudioSettings.read(0,-777)) &&
                ProfileStudioStyle.showWithProfileCustomization(ProfileStudioSettings.read(1,777)),
                "ornament flag cannot leak across signed peers or accounts");
        var hiddenOwn=hidden.withStyle(ProfileStudioStyle.withPosition(hidden.style(),3));
        expect(ProfileStudioSettings.writeDraft(0,123,123,true,hiddenOwn),"write own draft with position");
        expect(ProfileStudioSettings.read(0,123)==ProfileStudioStyle.withPosition(hiddenOwn.style(),0),
                "own position normalization keeps extended ornament flag");
        UserConfig.ids[0]=789;
        expect(ProfileStudioStyle.showWithProfileCustomization(ProfileStudioSettings.read(0,777)) &&
                !ProfileStudioSettings.writeDraft(0,123,777,false,hiddenPeer),"new account owner inherits; stale editor rejected");
        UserConfig.ids[0]=123;
        expect(ProfileStudioSettings.read(0,777)==hiddenPeer.style(),"returning to old owner restores ornament preference");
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


def test_cover_ornament_choice_edits_draft_without_resetting_on_preset():
    editor = (SRC / "ProfileStudioEditor.java").read_text()
    cover = editor.split("private void showCover()", 1)[1].split("private void showColors()", 1)[0]
    assert "ProfileStudioStyle::presetAppearance" in cover
    assert "ProfileStudioStyle.withPreset(style, value)" in cover
    assert "ProfileStudioStyle.showWithProfileCustomization(style)" in cover
    assert "ProfileStudioStyle.withProfileCustomization(style, i == 0)" in cover
    assert "ProfileStudioStyle::hasCover" in cover
    assert "ProfileStudioStyle::toggleCover" in cover
    assert "selection.test(draft.style())" in editor
    assert "Цвет профиля имеет приоритет" in cover
    assert 'code.setHint("MLP3-… / MLP4-… / MLP5-…")' in editor
