"""Tap routing, original participant actions and stale-session protection for the call card."""
from pathlib import Path
import re
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
CALL = (ROOT / "org/telegram/ui/GroupCallActivity.java").read_text()


def test_participant_sheet_routes_and_reuses_identity_and_actions():
    entry = java_block(CALL, "private boolean showMenuForCell(View rendererCell)")
    assert "showMenuForCell(cell)" in CALL
    assert entry.index("return showParticipantProfileSheet(rendererCell)") < entry.index("clearScrimView()")
    assert "appendParticipantOptions(participant, peerId, view.isSelfUser(), view.isHandRaised(), view.hasAvatarSet()" in entry
    card = java_block(CALL, "private boolean showParticipantProfileSheet(View rendererCell)")
    assert card.index("originalCall == null") < card.index("call.videoNotAvailableParticipant")
    assert "QuickProfileSheet.createIdentity(parentActivity, null, currentAccount, profilePeer)" in card
    assert "QuickProfileSheet.addBio(identity, null, participant.about)" in card
    assert "QuickProfileSheet.addBadges(identity, null, currentAccount" in card
    assert "new app.exteraless.settingslist.ExpressiveActionSheet(parentActivity, null, null)" in card
    assert "sheet.addDeferredPrimaryAction" in card and "sheet.addDeferredAction" in card
    assert "setOnDismissListener" in card and "permitted.test(option)" in card
    assert "clearScrimView" not in card and "setCanScrollVertically" not in card and "loadUserInfo" not in card
    assert "closeParticipantProfileSheet()" in java_block(CALL, "public void dismiss()", after="protected boolean onCustomOpenAnimation")
    selected = java_block(CALL, "private void processSelectedOption(TLRPC.GroupCallParticipant participant, long peerId, int option,")
    assert 'builder.setPositiveButton(getString(R.string.VoipGroupUserRemove), (dialogInterface, i) -> {\n                    if (!valid.getAsBoolean()) return;' in selected
    host = (ROOT / "app/exteraless/settingslist/ExpressiveActionSheet.java").read_text()
    row = java_block(host, "private void addAction(CharSequence title, int icon, int style, Runnable action, boolean defer)")
    assert row.index("confirmationHandled = true;") < row.index("action.run();") < row.index("dismiss();")
    assert "fullWidth = true" in host and "occupyNavigationBar = true" in host


@pytest.mark.skipif(not shutil.which("java"), reason="Java required")
def test_real_participant_card_entry_and_callbacks(tmp_path):
    entry = java_block(CALL, "private boolean showMenuForCell(View rendererCell)")
    entry = entry[:entry.index("        clearScrimView();")] + "legacy++;return true;}"
    methods = "\n".join(java_block(CALL, signature) for signature in (
        "private void appendParticipantOptions(", "private void closeParticipantProfileSheet()",
        "private TLRPC.Chat latestParticipantPolicyChat()", "private boolean latestCanManageParticipant(",
        "private TLObject participantProfilePeer(", "private boolean canAdjustParticipantVolume(",
        "private boolean showParticipantProfileSheet(",
    )) + entry
    # Keep real control flow, replacing the namespace qualifiers with the local Android doubles.
    methods = methods.replace("app.exteraless.settingslist.", "").replace("app.exteraless.chats.", "").replace("app.exteraless.appearance.", "")
    names = {kind: sorted(set(re.findall(r"R\." + kind + r"\.(\w+)", methods))) for kind in ("string", "drawable")}
    constants = "static class R { " + "".join("static class "+kind+" {"+ "".join("static final int "+key+"="+str(i+1)+";" for i,key in enumerate(keys))+"}" for kind,keys in names.items()) + "}"
    probe = tmp_path / "CallParticipantProbe.java"
    probe.write_text("""import java.util.*;
import java.util.function.*;
class CallParticipantProbe {
    static class TLObject {}
    static class TLRPC {
        static class Peer {long user_id,channel_id,chat_id;}
        static class TL_peerUser extends Peer {}
        static class GroupCallParticipant {Peer peer; boolean muted_by_you,muted,can_self_unmute; long raise_hand_rating; String about="bio";}
        static class Chat extends TLObject {long id; boolean manage=true,block=true,channel=true;}
        static class ChannelParticipant {Rights admin_rights;}
        static class TL_channelParticipantCreator extends ChannelParticipant {}
        static class Rights {boolean manage_call;}
        static class ChatFull {long id; Participants participants;}
        static class Participants {List<ChatParticipant> participants=List.of();}
        static class ChatParticipant {long user_id;}
        static class TL_chatParticipantAdmin extends ChatParticipant {}
        static class TL_chatParticipantCreator extends ChatParticipant {}
        static class GroupCall {long id=7;boolean creator=true;}
        static class TL_groupCallDiscarded extends GroupCall {}
    }
    static class UserConfig {static long owner=1;static UserConfig getInstance(int a){return new UserConfig();}long getClientUserId(){return owner;}}
    static class MessageObject {static long getPeerId(TLRPC.Peer p){return p==null?0:p.user_id!=0?p.user_id:p.channel_id!=0?-p.channel_id:-p.chat_id;}}
    static class ChatObject {
        static class Call {
            TLRPC.GroupCall call=new TLRPC.GroupCall();
            Map<Long,TLRPC.GroupCallParticipant> participants=new HashMap<>();
            VideoParticipant videoNotAvailableParticipant=new VideoParticipant(null);
        }
        static class VideoParticipant {TLRPC.GroupCallParticipant participant;VideoParticipant(TLRPC.GroupCallParticipant p){participant=p;}}
        static boolean isChannel(TLRPC.Chat c){return c!=null&&c.channel;}
        static boolean canBlockUsers(TLRPC.Chat c){return c!=null&&c.block;}
        static boolean canManageCalls(TLRPC.Chat c){return c!=null&&c.manage;}
        static boolean isMegagroup(int a,long c){return false;}
    }
    static class Account {
        TLRPC.Chat chat=new TLRPC.Chat();
        Set<Long> admins=new HashSet<>();
        Account getMessagesController(){return this;}
        TLRPC.ChannelParticipant getAdminInChannel(long p,long id){return admins.contains(p)?new TLRPC.TL_channelParticipantCreator():null;}
        TLRPC.ChatFull getChatFull(long id){return null;}
        TLRPC.Chat getChat(long id){return chat;}
        TLObject getUser(long id){return id>0 ? new TLObject():null;}
    }
    static class VoIPService { static VoIPService instance;ChatObject.Call groupCall; int account=0;long selfId=1;boolean conference;
        static VoIPService getSharedInstance(){return instance;}int getAccount(){return account;}long getSelfId(){return selfId;}
    }
    static class Activity {boolean finishing;boolean isFinishing(){return finishing;}}
    static class View {}
    static class GroupCallUserCell extends View {
        TLRPC.GroupCallParticipant p;GroupCallUserCell(TLRPC.GroupCallParticipant p){this.p=p;}
        TLRPC.GroupCallParticipant getParticipant(){return p;}boolean hasAvatarSet(){return true;}
    }
    static class GroupCallGridCell extends View {
        ChatObject.VideoParticipant p;GroupCallGridCell(TLRPC.GroupCallParticipant p){this.p=new ChatObject.VideoParticipant(p);}
        ChatObject.VideoParticipant getParticipant(){return p;}
    }
    static class GroupCallFullscreenAdapter {static class GroupCallUserCell extends View {
        TLRPC.GroupCallParticipant p;TLRPC.GroupCallParticipant getParticipant(){return p;}
    }}
    static class ImageLocation {static int TYPE_BIG=1;static ImageLocation getForUserOrChat(int a,TLObject b,int c){return new ImageLocation();}}
    static class TextUtils {static boolean isEmpty(String s){return s==null||s.isEmpty();}}
    static class LinearLayout {void addView(Object a,Object b){}}
    static class LayoutHelper {static int MATCH_PARENT=-1,WRAP_CONTENT=-2;static Object createLinear(int... a){return null;}}
    static class QuickProfileSheet {
        static LinearLayout createIdentity(Activity c,Object provider,int account,TLObject peer){return new LinearLayout();}
        static void addBio(LinearLayout view,Object provider,String about){}
        static void addBadges(LinearLayout view,Object provider,int account,BooleanSupplier valid,Supplier<TLObject> current, Object open){}
    }
    static class ExpressiveStyle {
        int secondary=1,text=2,surface=3;ExpressiveStyle(Object p){}
        static View label(Activity c,String title,int size,int color,boolean bold){return new View();}
        static Object shape(int color,int a,int b){return null;}
    }
    static class FloatingDockConfig {static String tr(String ru,String en){return en;}}
    static class TextView {void setTextColor(int n){}}
    static class VolumeSlider {
        Supplier<TLRPC.GroupCallParticipant> quickVolumeParticipant;Runnable quickVolumeZero;
        TextView textView=new TextView();VolumeSlider(Activity a,TLRPC.GroupCallParticipant p){}
        void setBackground(Object b){}
    }
    static class ExpressiveActionSheet {
        List<Runnable> actions=new ArrayList<>();List<Boolean> red=new ArrayList<>();
        List<Object> content=new ArrayList<>();Consumer<Object> onDismiss;boolean dismissed;
        ExpressiveActionSheet(Activity a,Object provider,String title){}
        void addContentView(Object v){content.add(v);}
        void addDeferredAction(String t,int icon,boolean destructive,Runnable select){red.add(destructive);actions.add(()->{if(!dismissed){select.run();dismiss();}});}
        void addDeferredPrimaryAction(String t,int icon,Runnable select){addDeferredAction(t,icon,false,select);}
        void setOnDismissListener(Consumer<Object> listener){onDismiss=listener;}
        boolean isDismissed(){return dismissed;}
        void dismiss(){if(!dismissed){dismissed=true;onDismiss.accept(this);}}
        void show(){}
    }
    static class Animator {boolean isRunning(){return false;}}
    static class Scrim {void dismiss(){}}
    static class FileLog {static void e(Exception x){throw new AssertionError(x);}}
    static String getString(int n){return ""+n;}
    static int dp(int d){return d;}
    CONSTANTS
    int currentAccount=0;long getChatId(){return 10;}int legacy;
    boolean isShowing(){return !dismissed;} boolean dismissed;boolean isDismissed(){return dismissed;}
    boolean isConference(){return VoIPService.instance!=null&&VoIPService.instance.conference;}
    boolean isRtmpStream(){return false;}
    Object getContext(){return parentActivity;}
    boolean avatarPriviewTransitionInProgress,avatarsPreviewShowed;Scrim scrimPopupWindow;
    void dismissAvatarPreview(boolean n){}
    Object materialCallPalette=new Object();Animator itemAnimator=new Animator();
    Activity parentActivity=new Activity();Account accountInstance=new Account();TLRPC.Chat currentChat=accountInstance.chat;
    TLRPC.Peer selfPeer;ChatObject.Call call=new ChatObject.Call();
    ExpressiveActionSheet participantProfileSheet;
    List<Integer> selected=new ArrayList<>();BooleanSupplier lastGuard;
    void processSelectedOption(TLRPC.GroupCallParticipant p,long peer,int option,BooleanSupplier valid){if(valid.getAsBoolean()){selected.add(option);lastGuard=valid;}}
    METHODS
    static TLRPC.GroupCallParticipant peer(long id) {var p=new TLRPC.GroupCallParticipant();p.peer=new TLRPC.TL_peerUser();p.peer.user_id=id;return p;}
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        CallParticipantProbe x=new CallParticipantProbe();
        VoIPService v=new VoIPService();VoIPService.instance=v;v.groupCall=x.call;
        var self=peer(1);var other=peer(2);x.selfPeer=self.peer;x.call.participants.put(1L,self);x.call.participants.put(2L,other);
        check(x.showMenuForCell(new GroupCallUserCell(self)));
        var sheet=x.participantProfileSheet;check(sheet.actions.size()==3 && x.selected.isEmpty() && sheet.content.size()==1);
        sheet.actions.get(0).run();sheet.actions.get(1).run();check(x.selected.equals(List.of(9)));x.selected.clear();
        check(x.showMenuForCell(new GroupCallUserCell(self)));sheet=x.participantProfileSheet;sheet.dismiss();check(x.selected.isEmpty());
        check(x.showMenuForCell(new GroupCallUserCell(other)));sheet=x.participantProfileSheet;
        check(sheet.actions.size()==3 && sheet.red.equals(List.of(false,false,true)) && sheet.content.size()==2);
        // Lose moderation permission while the participant menu is open: selected Remove is rejected.
        x.accountInstance.chat.block=false;sheet.actions.get(2).run();check(x.selected.isEmpty());
        // Restore rights and request Remove, then lose rights before the native removal confirmation.
        x.accountInstance.chat.block=true;check(x.showMenuForCell(new GroupCallUserCell(other)));sheet=x.participantProfileSheet;
        sheet.actions.get(2).run();check(x.selected.equals(List.of(2))&&x.lastGuard.getAsBoolean());
        x.accountInstance.chat.block=false;check(!x.lastGuard.getAsBoolean());x.selected.clear();x.accountInstance.chat.block=true;
        // A non-manager gets only local mute and open; live volume control stays available.
        x.accountInstance.chat.manage=false;check(x.showMenuForCell(new GroupCallGridCell(other)));sheet=x.participantProfileSheet;
        check(sheet.actions.size()==2 && sheet.content.size()==2);
        var slider=(VolumeSlider)sheet.content.get(1);check(slider.quickVolumeParticipant.get()==other);
        UserConfig.owner=9;check(slider.quickVolumeParticipant.get()==null);sheet.actions.get(0).run();check(x.selected.isEmpty());UserConfig.owner=1;
        check(x.showMenuForCell(new GroupCallUserCell(other)));sheet=x.participantProfileSheet;
        x.call.participants.remove(2L);sheet.actions.get(0).run();check(x.selected.isEmpty());
        x.call.participants.put(2L,other);check(x.showMenuForCell(new GroupCallUserCell(other)));sheet=x.participantProfileSheet;
        x.closeParticipantProfileSheet();check(sheet.dismissed&&x.participantProfileSheet==null&&x.selected.isEmpty());
        x.materialCallPalette=null;check(x.showMenuForCell(new GroupCallUserCell(other)));check(x.legacy==1);
    }
}
""".replace("CONSTANTS",constants).replace("METHODS",methods.replace("private ExpressiveActionSheet participantProfileSheet;","")))
    subprocess.run(["java", str(probe)], check=True, timeout=30)
