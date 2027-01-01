"""Exercise the editor's actual staged save code, with deferred fake Telegram replies."""
from pathlib import Path
from java_source import java_block
from test_beta8_ui_motion import run

SOURCE = (Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui/UserInfoActivity.java').read_text()


def test_profile_save_waits_for_data_and_retries_only_rejected_fields(tmp_path):
    methods = '\n'.join(java_block(SOURCE, method) for method in (
        'private boolean profileReady()', 'private void setValue()', 'public boolean hasChanges()',
        'public static boolean birthdaysEqual(', 'private void updateEditAvailability(',
        'private void checkDone(', 'private void processDone('))
    code = r'''
import java.util.*;
class UserInfoSaveProbe {
    static class TLObject {}
    static class TLRPC {
        static class User extends TLObject {long id=42;String first_name="Alice",last_name="Example";}
        static class UserFull {User user;int flags=0x40,flags2;String about="old";long personal_channel_id,personal_channel_message;TL_account.TL_birthday birthday;Object business_work_hours,business_location;}
        static class TL_boolTrue extends TLObject {}
        static class TL_boolFalse extends TLObject {}
        static class Chat {long id;Chat(long id){this.id=id;}}
    }
    static class TL_account {
        static class TL_birthday extends TLObject {int flags,day=1,month=1,year=2000;}
        static class updateProfile extends TLObject {int flags;String first_name,last_name,about;}
        static class updateBirthday extends TLObject {int flags;TL_birthday birthday;}
        static class updatePersonalChannel extends TLObject {Object channel;}
    }
    static class TextUtils {static boolean equals(Object a,Object b){return Objects.equals(a,b);} static boolean isEmpty(CharSequence c){return c==null||c.length()==0;}}
    static class Field {String text="";Field editText=this;boolean enabled;String getText(){return text;}void setText(String s){text=s;}void setEnabled(boolean v){enabled=v;}}
    static class Done {boolean loading,active;void setLoading(boolean l,boolean a){loading=l;}void setActive(boolean a,boolean animated){active=a;}}
    static class Adapter {void update(boolean a){}}
    static class ListView {Adapter adapter=new Adapter();}
    static class UserConfig {long id=42;TLRPC.User user=new TLRPC.User();long getClientUserId(){return id;}TLRPC.User getCurrentUser(){return user;}}
    class MessagesController {int loads;TLRPC.UserFull full;static final int UPDATE_MASK_NAME=1;TLRPC.UserFull getUserFull(long id){return full;}void loadUserInfo(TLRPC.User u,boolean force,int g){loads++;}TLRPC.Chat getChat(long id){return null;}static Object getInputChannel(TLRPC.Chat chat){return chat;}void putUser(TLRPC.User u,boolean c){config.user=u;} void invalidateContentSettings(){}}
    static class Storage {int writes;void updateUserInfo(TLRPC.UserFull u,boolean f){writes++;}void putUsersAndChats(List<TLRPC.User> u,Object chats,boolean a,boolean b){}}
    static class NotificationCenter {static final int mainUserInfoChanged=0,updateInterfaces=1,premiumPromoUpdated=2;void postNotificationName(int t,Object... args){}}
    static class Error {String text;Error(String text){this.text=text;}}
    interface Callback {void reply(TLObject o,Error err);}
    record Request(TLObject request, Callback callback) {}
    static class ConnectionsManager {static final int RequestFlagDoNotWaitFloodWait=1;List<Request> sent=new ArrayList<>();void sendRequest(TLObject req,Callback callback,int flags){sent.add(new Request(req,callback));}}
    static class AndroidUtilities {static void runOnUIThread(Runnable r){r.run();}static void shakeViewSpring(Field f,int d){}}
    static class BotWebViewVibrationEffect {static final Effect APP_ERROR=new Effect();static class Effect{void vibrate(){}}}
    static class R {static class string {static final int PrivacyBirthdayTooOftenTitle=1,PrivacyBirthdayTooOftenMessage=2,OK=3,UnknownError=4;}}
    static class AlertDialog {static class Builder {Builder(Object c,Object p){} Builder setTitle(String s){return this;}Builder setMessage(String s){return this;}Builder setPositiveButton(String s,Object l){return this;}Object create(){return new Object();}}}
    static class BulletinFactory {static BulletinFactory of(Object a){return new BulletinFactory();}static void showError(Error err){}BulletinFactory createErrorBulletin(String s){return this;}void show(){}}
    String currentFirstName,currentLastName,currentBio;
    TL_account.TL_birthday birthday,currentBirthday;
    TLRPC.Chat channel;long currentChannel,draftChannelId,profileOwner;
    boolean valueSet,isFinished,saveInFlight,saveFailed,entryFinished,hadHours,hadLocation;
    int shiftDp=-4;
    Field firstNameEdit=new Field(),lastNameEdit=new Field(),bioEdit=new Field();Done doneButton=new Done();ListView listView=new ListView();
    UserConfig config=new UserConfig();MessagesController controller=new MessagesController();Storage storage=new Storage();NotificationCenter center=new NotificationCenter();ConnectionsManager network=new ConnectionsManager();Object resourceProvider;
    UserConfig getUserConfig(){return config;}MessagesController getMessagesController(){return controller;}Storage getMessagesStorage(){return storage;}NotificationCenter getNotificationCenter(){return center;}ConnectionsManager getConnectionsManager(){return network;}int getClassGuid(){return 1;}Object getContext(){return this;}Object getResourceProvider(){return resourceProvider;}String getString(int n){return "";}void showDialog(Object dialog){}void finishFragment(){isFinished=true;}
    METHODS
    static void yes(boolean v){if(!v)throw new AssertionError();}
    public static void main(String[] args) {
        var e=new UserInfoSaveProbe();
        e.setValue();yes(e.controller.loads==1&&!e.valueSet);e.updateEditAvailability(false);
        yes(!e.firstNameEdit.enabled);e.processDone(true);yes(!e.doneButton.loading&&e.network.sent.isEmpty());
        var full=e.controller.full=new TLRPC.UserFull();full.user=e.config.user;full.flags2=64;full.personal_channel_id=999;full.personal_channel_message=123;
        e.setValue();yes(e.profileReady()&&e.firstNameEdit.enabled&&!e.hasChanges()&&e.draftChannelId==999&&e.channel==null);
        // Missing cached channel must not silently unlink it when saving a name.
        e.firstNameEdit.setText("Bob");e.birthday=new TL_account.TL_birthday();
        e.processDone(true);yes(e.network.sent.size()==2&&e.doneButton.loading&&e.doneButton.active&&!e.firstNameEdit.enabled);
        yes(e.config.user.first_name.equals("Alice")&&full.birthday==null&&full.flags2==64&&full.flags==0x40&&e.storage.writes==0);
        var name=e.network.sent.get(0);yes(name.request() instanceof TL_account.updateProfile p&&p.flags==1&&p.first_name.equals("Bob"));
        var bday=e.network.sent.get(1);yes(bday.request() instanceof TL_account.updateBirthday);
        var updated=new TLRPC.User();updated.first_name="Bob";name.callback().reply(updated,null);
        yes(e.currentFirstName.equals("Bob")&&e.saveInFlight&&full.flags==0x40&&e.storage.writes==1);
        bday.callback().reply(null,new Error("FLOOD_WAIT_99"));
        yes(!e.saveInFlight&&!e.doneButton.loading&&e.firstNameEdit.enabled&&e.saveFailed&&e.hasChanges()&&full.birthday==null&&full.flags2==64&&full.flags==0x40);
        e.processDone(true);yes(e.network.sent.size()==3&&e.network.sent.get(2).request() instanceof TL_account.updateBirthday);
        e.network.sent.get(2).callback().reply(new TLRPC.TL_boolFalse(),null);yes(e.saveFailed&&full.birthday==null&&!e.doneButton.loading);
        e.processDone(true);e.network.sent.get(3).callback().reply(new TLRPC.TL_boolTrue(),null);
        yes(full.birthday==e.birthday&&full.flags2==96&&full.flags==0x40&&e.isFinished&&!e.hasChanges());
        // Remove a channel and birthday; failure of one retains its original state.
        e.isFinished=false;e.draftChannelId=0;e.birthday=null;e.processDone(true);
        yes(e.network.sent.size()==6);e.network.sent.get(4).callback().reply(new TLRPC.TL_boolTrue(),null);
        e.network.sent.get(5).callback().reply(new TLRPC.TL_boolFalse(),null);
        yes(full.birthday==null&&full.flags2==64&&full.personal_channel_id==999&&e.hasChanges());
        e.processDone(true);yes(e.network.sent.size()==7&&e.network.sent.get(6).request() instanceof TL_account.updatePersonalChannel);
        e.network.sent.get(6).callback().reply(new TLRPC.TL_boolTrue(),null);
        yes(full.personal_channel_id==0&&full.personal_channel_message==0&&full.flags2==0&&full.flags==0x40);
        // Slot changed since sending: no writes to the new account.
        e.isFinished=false;e.firstNameEdit.setText("Carol");e.processDone(true);int writes=e.storage.writes;e.config.id=77;
        e.network.sent.get(7).callback().reply(new TLRPC.User(),null);yes(e.storage.writes==writes&&!e.profileReady());
    }
}
'''.replace('METHODS', methods)
    run(tmp_path, 'UserInfoSaveProbe', code)


def test_view_rebuild_and_back_preserve_draft_and_do_not_implicitly_retry():
    create = java_block(SOURCE, 'public View createView(')
    assert create.index('final String draftFirst') < create.index('firstNameEdit = new EditTextCell')
    assert 'firstNameEdit.setText(draftFirst)' in create and 'bioEdit.setText(draftBio)' in create
    assert 'if (!saveFailed && !saveInFlight && hasChanges())' in java_block(SOURCE, 'public void onFragmentDestroy()')
