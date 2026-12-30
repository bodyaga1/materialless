"""Exercise the native profile confirmation entry points with JVM dialog stand-ins."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui/ProfileActivity.java'


def test_profile_menu_and_action_routes_preserve_original_variants():
    s = JAVA.read_text()
    block = java_block(s, 'private void onBlockContactClicked(')
    delete = java_block(s, '} else if (id == delete_contact) {')
    assert 'onBlockContactClicked(false)' in s and 'onBlockContactClicked(true)' in s
    assert 'getContactsController().deleteContact(arrayList, true)' in delete
    assert 'user.contact = false;' in delete and 'updateListAnimated(false);' in delete
    assert 'AlertsCreator.showBlockReportSpamAlert(' in block
    assert 'AlertsCreator.createClearOrDeleteDialogAlert(' in block
    assert 'getMessagesController().unblockPeer(userId' in block


@pytest.mark.skipif(not shutil.which('javac'), reason='JDK required')
def test_actual_profile_dialog_entry_points_confirm_cancel_and_stale_owner(tmp_path):
    source = JAVA.read_text()
    delete = java_block(source, 'else if (id == delete_contact) {')
    delete = 'void deleteContact() ' + delete[delete.index('{'):]
    methods = '\n'.join((delete, java_block(source, 'private void onBlockContactClicked('),
                         java_block(source, 'private void showProfileDestructiveConfirmation(')))
    methods = methods.replace('app.exteraless.settingslist.ExpressiveActionSheet', 'ExpressiveActionSheet')
    f = tmp_path / 'ProfileActivity.java'
    f.write_text('''import java.util.*;
class ProfileActivity {
    static class R {static class string {static int DeleteContact=1,AreYouSureDeleteContact=2,Delete=3,Cancel=4,BlockUser=5,AreYouSureBlockContact2=6,BlockContact=7;}}
    static class LocaleController {static String getString(int n){return "s"+n;}}
    static String formatString(String n,int id,String name){return n+":"+name;}
    static class AndroidUtilities {static CharSequence replaceTags(CharSequence text){return text;}}
    static class ContactsController {static String formatName(String a,String b){return a+" "+b;}}
    static class BuiltInFeatures {static boolean expressive; static boolean expressiveSettings(){return expressive;}}
    static class TLRPC {static class User {boolean contact=true;String first_name="Alice",last_name="Example";}}
    static class Theme {static int key_text_RedBold=0;}
    static class ThemeBind {static void textColor(TextView v,int key,Object p){}}
    static class TextView {}
    static class DialogInterface {static int BUTTON_POSITIVE=1;}
    interface Hide {void run(Object d);}
    interface Click {void run(Object d,int i);}
    static class NativeDialog {
        Runnable confirm; Hide hide; boolean destructive; CharSequence title,message,cancel,positive;
        void dismiss(){if(hide!=null)hide.run(this);}
        void press(){confirm.run();dismiss();}
    }
    static class ExpressiveActionSheet extends NativeDialog {
        ExpressiveActionSheet(Object a,Object p,CharSequence title){this.title=title;}
        void addSubtitle(CharSequence m){message=m;}
        void addConfirmationButtons(CharSequence c,CharSequence p,boolean d,Runnable r){cancel=c;positive=p;destructive=d;confirm=r;}
        void setOnHideListener(Hide h){hide=h;}
    }
    static class AlertDialog extends NativeDialog {
        TextView getButton(int id){return null;}
        static class Builder {
            AlertDialog d=new AlertDialog();
            Builder(Object a,Object p){} void setTitle(CharSequence t){d.title=t;}void setMessage(CharSequence m){d.message=m;}
            void setPositiveButton(CharSequence p,Click c){d.positive=p;d.confirm=()->c.run(d,1);}
            void setNegativeButton(CharSequence c,Click ignored){d.cancel=c;}
            void setOnPreDismissListener(Hide h){d.hide=h;} AlertDialog create(){return d;}
        }
    }
    static class UserConfig {long id=10;long getClientUserId(){return id;}}
    final UserConfig userConfig=new UserConfig(); UserConfig getUserConfig(){return userConfig;}
    final TLRPC.User user=new TLRPC.User();
    class MessagesController {
        TLRPC.User getUser(long id){return user;}
        void blockPeer(long id){if(id!=userId)throw new AssertionError();blocks++;}
        void unblockPeer(long id){unblocks++;}
        void unblockPeer(long id,Runnable action){unblocks++;action.run();}
        static boolean isSupportUser(TLRPC.User user){return support;}
    }
    final MessagesController messagesController=new MessagesController(); MessagesController getMessagesController(){return messagesController;}
    class Contacts {void deleteContact(ArrayList<TLRPC.User> rows, boolean sync){if(rows.size()!=1||rows.get(0)!=user||!sync)throw new AssertionError();deletes++;}}
    Contacts getContactsController(){return new Contacts();}
    static class BulletinFactory {
        static boolean canShowBulletin(ProfileActivity a){return true;}
        static BulletinFactory createBanBulletin(ProfileActivity a,boolean block){a.bulletins++;return new BulletinFactory();}
        void show(){}
    }
    interface Result {void run(int i);}
    static class AlertsCreator {
        static void showBlockReportSpamAlert(ProfileActivity a,long id,TLRPC.User user,Object chat,Object encrypted,boolean loc,Object info,Result callback,Object provider){a.reports++;}
        static void createClearOrDeleteDialogAlert(ProfileActivity a,boolean clear,Object chat,TLRPC.User user,boolean encrypted,boolean a1,boolean a2,boolean a3,Result result){a.bots++;}
    }
    static class NotificationCenter {static int closeChats=1,peerSettingsDidLoad=2,needDeleteDialog=3;void removeObserver(Object o,int id){}void postNotificationName(int id,Object... a){}}
    NotificationCenter getNotificationCenter(){return new NotificationCenter();}
    static class BaseFragment {} static class ChatActivity extends BaseFragment {}
    static class Layout {List<BaseFragment> getFragmentStack(){return null;}void removeFragmentFromStack(int n){}}
    Layout getParentLayout(){return null;} void finishFragment(){}
    static class SendMessagesHelper {static class SendMessageParams {static Object of(Object... values){return null;}}void sendMessage(Object p){}}
    SendMessagesHelper getSendMessagesHelper(){return new SendMessagesHelper();}
    boolean isFinished,isBot,userBlocked,reportSpam,disableProfileAnimation,unavailable; static boolean support;
    int currentAccount=1,playProfileAnimation,deletes,blocks,unblocks,updates,bulletins,reports,bots;
    long userId=20,dialogId=20;
    Object resourcesProvider,currentEncryptedChat,currentChat;
    Object getParentActivity(){return this;}
    void updateListAnimated(boolean animate){updates++;}
    NativeDialog visible;
    NativeDialog showDialog(NativeDialog dialog){visible=dialog;return unavailable?null:dialog;}
    ''' + methods + '''
    static void expect(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        for(boolean mode:new boolean[]{false,true}) {
            BuiltInFeatures.expressive=mode;
            ProfileActivity a=new ProfileActivity(); a.deleteContact();
            expect((a.visible instanceof ExpressiveActionSheet)==mode);
            expect(a.visible.title.equals("s1")&&a.visible.message.equals("s2")&&a.visible.cancel.equals("s4")&&a.visible.positive.equals("s3"));
            if(mode)expect(a.visible.destructive);
            expect(a.deletes==0&&a.user.contact);a.visible.press();a.visible.press();
            expect(a.deletes==1&&!a.user.contact&&a.updates==1);
            a=new ProfileActivity();a.deleteContact();a.visible.dismiss();a.visible.press();expect(a.deletes==0&&a.user.contact);
            a=new ProfileActivity();a.deleteContact();a.userConfig.id++;a.visible.press();expect(a.deletes==0);
            a=new ProfileActivity();a.unavailable=true;a.deleteContact();a.visible.press();expect(a.deletes==0);
            for(boolean fromActions:new boolean[]{false,true}) {
                a=new ProfileActivity();a.onBlockContactClicked(fromActions);
                expect(a.visible.title.equals("s5")&&a.visible.message.equals("AreYouSureBlockContact2:Alice Example"));
                expect(a.visible.positive.equals("s7")&&a.blocks==0);if(mode)expect(a.visible.destructive);
                a.visible.press();a.visible.press();expect(a.blocks==1&&a.bulletins==1);
                a=new ProfileActivity();a.onBlockContactClicked(fromActions);a.visible.dismiss();a.visible.press();expect(a.blocks==0);
                a=new ProfileActivity();a.onBlockContactClicked(fromActions);a.currentAccount++;a.visible.press();expect(a.blocks==0);
                a=new ProfileActivity();a.userBlocked=true;a.onBlockContactClicked(fromActions);expect(a.unblocks==1&&a.visible==null);
                a=new ProfileActivity();a.reportSpam=true;a.onBlockContactClicked(fromActions);expect(a.reports==1&&a.visible==null);
                a=new ProfileActivity();a.isBot=true;a.onBlockContactClicked(fromActions);expect(a.bots==1&&a.visible==null);
            }
        }
    }
}''')
    subprocess.run(['javac', '-d', str(tmp_path), str(f)], check=True, timeout=30)
    subprocess.run(['java', '-cp', str(tmp_path), 'ProfileActivity'], check=True, timeout=30)
