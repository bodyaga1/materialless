"""Profile photo and logout entry points use the same explicit native actions."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'
VIEWER = (ROOT / 'PhotoViewer.java').read_text()
LOGOUT = (ROOT / 'LogoutActivity.java').read_text()


def run_java(tmp_path, name, source):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source = source.replace('app.exteraless.features.BuiltInFeatures', 'BuiltInFeatures').replace(
        'app.exteraless.settingslist.ExpressiveActionSheet', 'ExpressiveActionSheet')
    path = tmp_path / (name + '.java')
    path.write_text(source)
    subprocess.run(['javac', str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), name], check=True)


def test_native_viewer_delete_entrypoint():
    route = VIEWER[VIEWER.index('} else if (id == gallery_menu_delete)'):VIEWER.index('} else if (id == gallery_menu_share || id == gallery_menu_share2)')]
    assert 'Runnable deletePhoto = () -> {' in route
    assert 'placeProvider.onDeletePhoto(currentIndex)' in route
    for native_action in ('deleteMessages(', 'deleteUserPhoto(null)', 'changeChatAvatar(', 'deleteUserPhoto(inputPhoto)', 'clearUserPhoto(', 'deleteImageAtIndex('):
        assert native_action in route
    assert 'imagesArr.isEmpty() && !avatarsArr.isEmpty() && avatarsDialogId != 0' in route
    assert 'sheet.addSubtitle(deleteMessageText)' in route
    assert 'sheet.addConfirmationButtons(getString("Cancel", R.string.Cancel), getString("Delete", R.string.Delete), true' in route
    assert 'showViewerDialog(sheet, sheet::show)' in route
    assert 'WindowManager.LayoutParams.FLAG_SECURE' in route
    assert 'builder.setView(frameLayout)' in route
    assert '(dialogInterface, i) -> deletePhoto.run()' in route
    assert 'visibleDialog.dismiss()' in java_block(VIEWER, 'public void closePhoto(') or 'visibleDialog.dismiss()' in VIEWER
    assert 'visibleDialog.dismiss()' in java_block(VIEWER, 'public void destroyPhotoViewer()')


def test_viewer_replacement_dialog_lifecycle(tmp_path):
    show = java_block(VIEWER, 'private void showViewerDialog(')
    assert 'builder::show' in java_block(VIEWER, 'public void showAlertDialog(')
    source = '''
class ViewerDialogsProbe {
    Object parentActivity = new Object();
    Dialog visibleDialog;
    interface DismissListener { void dismiss(Dialog d); }
    static class Dialog {
        DismissListener listener;
        int dismissCount, showCount;
        boolean outside;
        void dismiss(){dismissCount++;}
        void setCanceledOnTouchOutside(boolean outside){this.outside=outside;}
        void setOnDismissListener(DismissListener listener){this.listener=listener;}
        void show(){showCount++;}
        void fireDismiss(){listener.dismiss(this);}
    }
    static class FileLog {static void e(Exception e){}}
''' + show + '''
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        ViewerDialogsProbe viewer=new ViewerDialogsProbe();
        Dialog first=new Dialog(), second=new Dialog();
        viewer.showViewerDialog(first,first::show);
        check(viewer.visibleDialog==first && first.outside && first.showCount==1);
        viewer.showViewerDialog(second,second::show);
        check(first.dismissCount==1 && viewer.visibleDialog==second);
        first.fireDismiss();
        check(viewer.visibleDialog==second);
        second.fireDismiss();
        check(viewer.visibleDialog==null);
        viewer.parentActivity=null;
        viewer.showViewerDialog(first,first::show);
        check(first.showCount==1 && viewer.visibleDialog==null);
    }
}
'''
    run_java(tmp_path, 'ViewerDialogsProbe', source)


def test_logout_native_warning_confirm_and_account_guard(tmp_path):
    route = java_block(LOGOUT, 'public void showLogOutDialog(long grams)')
    wallet = java_block(LOGOUT, 'public void showLogOutDialog()')
    entry = java_block(LOGOUT, 'public View createView(')
    assert 'showLogOutDialog()' in entry
    assert 'GramWallet.ensureLocalWalletBalances(currentAccount' in wallet
    assert 'wallet.getBalance()' in wallet and 'getPreviousWallets()' in wallet
    assert 'showLogOutDialog(localGramBalance)' in wallet
    source = '''
class LogoutProbe {
    int currentAccount=1;
    boolean isFinished;
    static long currentOwner=42;
    static int logouts, account;
    static Runnable callback;
    static String warning;
    static boolean destructive;
    Object activity = new Object();
    Object getContext(){return activity;}
    Object getParentActivity(){return activity;}
    Object getResourceProvider(){return null;}
    static class BuiltInFeatures{static boolean material=true;static boolean expressiveSettings(){return material;}}
    static class R { static class string{
        static final int LogOut=1, Cancel=2, AreYouSureLogout=3, AreYouSureLogoutGrams=4;
    }}
    static String getString(int n){return switch(n){
        case 1->"Log out";case 2->"Cancel";case 3->"Secret chats";default->"wallet";
    };}
    static String formatString(int n,String amount){return getString(n)+" "+amount;}
    static class AndroidUtilities{static CharSequence replaceTags(String value){return value;}}
    static class GramWallet{static String formatGramsWithUnit(long grams){return grams+" grams";}}
    static class UserConfig{
        static UserConfig getInstance(int a){return new UserConfig();}
        long getClientUserId(){return currentOwner;}
    }
    static class MessagesController {
        static MessagesController getInstance(int a){account=a;return new MessagesController();}
        void performLogout(int reason){if(reason!=1)throw new AssertionError();logouts++;}
    }
    static class ExpressiveActionSheet {
        ExpressiveActionSheet(Object context,Object provider,String title){check("Log out".equals(title));}
        void addSubtitle(CharSequence value){warning=value.toString();}
        void addConfirmationButtons(String cancel,String confirm,boolean red,Runnable action){
            check("Cancel".equals(cancel)&&"Log out".equals(confirm));destructive=red;callback=action;
        }
    }
    void showDialog(ExpressiveActionSheet sheet){}
    interface Click { void invoke(Object d,int i); }
    static class DialogInterface{static final int BUTTON_POSITIVE=-1;}
    static class AlertDialog{
        static class Builder{
            Builder(Object context){}
            Builder setTitle(String title){return this;}
            Builder setMessage(CharSequence message){warning=message.toString();return this;}
            Builder setPositiveButton(String label,Click click){callback=()->click.invoke(null,-1);return this;}
            Builder setNegativeButton(String label,Click click){return this;}
            Builder makeRed(int button){destructive=true;return this;}
            void show(){}
        }
    }
''' + route + '''
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        LogoutProbe probe=new LogoutProbe();
        probe.showLogOutDialog(0);check(warning.equals("Secret chats")&&destructive&&logouts==0);
        probe.currentAccount=2;callback.run();check(logouts==0);
        probe.currentAccount=1;probe.showLogOutDialog(123);check(warning.equals("wallet 123 grams"));
        currentOwner=43;callback.run();check(logouts==0);
        currentOwner=42;probe.showLogOutDialog(0);callback.run();check(logouts==1&&account==1);
        probe.showLogOutDialog(0);probe.isFinished=true;callback.run();check(logouts==1);
        probe.isFinished=false;BuiltInFeatures.material=false;probe.showLogOutDialog(10);
        check(warning.equals("wallet 10 grams")&&destructive);callback.run();check(logouts==2);
    }
}
'''
    run_java(tmp_path, 'LogoutProbe', source)


def test_avatar_confirmation_refuses_replaced_or_unowned_photo(tmp_path):
    start = VIEWER.index('                            // Never delete a replacement avatar')
    finish = VIEWER.index('                            deletePhoto.run();', start) + len('                            deletePhoto.run();')
    guard = VIEWER[start:finish]
    fixture = '''
import java.util.ArrayList;
class AvatarConfirmProbe {
    static boolean canEditAvatar=true,isVisible=true,currentSet=true,canDelete=true;
    static int currentAccount=1,currentIndex=0,deleted;
    static long avatarsDialogId=100,owner=100;
    static Object parentActivity=new Object();
    static class PhotoViewerProvider {}
    static PhotoViewerProvider placeProvider=new PhotoViewerProvider();
    static class ImageLocation {}
    static class TLRPC { static class Photo {long id;Photo(long id){this.id=id;}} }
    static class UserConfig{
        static UserConfig getInstance(int a){return new UserConfig();}
        long getClientUserId(){return owner;}
    }
    static class MessagesController{
        static MessagesController getInstance(int a){return new MessagesController();}
        Object getChat(long id){return null;}
    }
    static class MessageObject{
        static boolean canDeleteMessage(int account,boolean scheduled,Object m,Object chat){return canDelete;}
    }
    static ArrayList<TLRPC.Photo> avatarsArr=new ArrayList<>();
    static ArrayList<ImageLocation> imagesArrLocations=new ArrayList<>();
    static ArrayList<Object> imagesArrMessages=new ArrayList<>(),imagesArr=new ArrayList<>();
    static boolean isCurrentAvatarSet(){return currentSet;}
    static Runnable snapshot(){
        final int account=currentAccount,index=currentIndex;
        final long accountOwner=owner,peer=avatarsDialogId;
        final PhotoViewerProvider provider=placeProvider;
        final TLRPC.Photo photo=avatarsArr.get(index);
        final ImageLocation location=imagesArrLocations.get(index);
        final boolean currentSet=isCurrentAvatarSet();
        final Runnable deletePhoto=()->deleted++;
        return () -> {
''' + guard + '''
        };
    }
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        avatarsArr.add(new TLRPC.Photo(8));imagesArrLocations.add(new ImageLocation());imagesArrMessages.add(null);
        Runnable confirm=snapshot();check(deleted==0);
        avatarsArr.set(0,new TLRPC.Photo(9));confirm.run();check(deleted==0);
        avatarsArr.set(0,new TLRPC.Photo(8));
        currentSet=false;confirm.run();check(deleted==0);
        currentSet=true;owner=101;confirm.run();check(deleted==0);
        owner=100;currentAccount=2;confirm.run();check(deleted==0);
        currentAccount=1;canEditAvatar=false;confirm.run();check(deleted==0);
        canEditAvatar=true;isVisible=false;confirm.run();check(deleted==0);
        isVisible=true;confirm.run();check(deleted==1);
        avatarsDialogId=-1;currentSet=false;confirm=snapshot();canDelete=false;confirm.run();check(deleted==1);
        canDelete=true;confirm.run();check(deleted==2);
        avatarsArr.set(0,new TLRPC.Photo(0));confirm=snapshot();
        imagesArrLocations.set(0,new ImageLocation());confirm.run();check(deleted==2);
    }
}
'''
    run_java(tmp_path, 'AvatarConfirmProbe', fixture)
