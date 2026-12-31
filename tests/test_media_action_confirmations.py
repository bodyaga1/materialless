"""Run both production media confirmation methods with controllable dialog/host stand-ins."""
from pathlib import Path
import shutil
import subprocess
import xml.etree.ElementTree as ET

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java/org/telegram/ui'
VIEWER = (JAVA / 'PhotoViewer.java').read_text()
ATTACH = (JAVA / 'Components/ChatAttachAlert.java').read_text()


def run_java(tmp_path, name, source):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source = source.replace('app.exteraless.features.BuiltInFeatures', 'BuiltInFeatures').replace(
        'app.exteraless.settingslist.ExpressiveActionSheet', 'ExpressiveActionSheet')
    path = tmp_path / (name + '.java')
    path.write_text(source)
    subprocess.run(['javac', str(path)], check=True, timeout=30)
    subprocess.run(['java', '-cp', str(tmp_path), name], check=True, timeout=30)


def test_native_entry_points_and_localized_titles():
    error = java_block(VIEWER, 'public void onError(VideoPlayer player, Exception e)')
    assert 'videoPlayer != player' in error and 'showVideoPlaybackFailure(player)' in error
    assert 'builder.setTitle(getString(R.string.NagramX))' not in error
    for language in ('values', 'values-ru-rRU'):
        strings = ET.parse(ROOT / f'TMessagesProj/src/main/res/{language}/strings_materialless_media_confirm.xml')
        assert {e.attrib['name'] for e in strings.getroot() if e.text} == {
            'MateriallessVideoPlaybackFailed', 'MateriallessVideoPlaybackExternalPrompt'}
    dismiss = java_block(ATTACH, 'public void dismiss()')
    assert '!allowPassConfirmationAlert && baseFragment != null && currentAttachLayout.getSelectedItemsCount() > 0 && !isPhotoPicker' in dismiss
    assert 'showDiscardSelectionConfirmation(baseFragment);\n            return;' in dismiss
    assert 'if (isDismissed()) dismissDiscardSelectionDialog();' in dismiss
    assert 'dismissDiscardSelectionDialog();' in java_block(ATTACH[ATTACH.rindex('public void onDestroy()'):], 'public void onDestroy()')


COMMON = r'''
    static class Activity {boolean finishing,destroyed; boolean isFinishing(){return finishing;} boolean isDestroyed(){return destroyed;}}
    static class BuiltInFeatures {static boolean material; static boolean expressiveSettings(){return material;}}
    static class SharedConfig {static boolean appLocked,isWaitingForPasscodeEnter;}
    static class UserConfig {static long owner=42; static UserConfig getInstance(int a){return new UserConfig();} long getClientUserId(){return owner;}}
    static class R {static class string {static final int MateriallessVideoPlaybackFailed=1, MateriallessVideoPlaybackExternalPrompt=2, Cancel=3, Open=4,
        DiscardSelectionAlertTitle=5,DiscardSelectionAlertMessage=6,Discard=7;}}
    static String getString(int n){return switch(n){
        case 1->"Video playback failed";case 2->"Open externally?";case 3->"Cancel";case 4->"Open";case 5->"Discard selection";
        case 6->"Close attachment menu?";default->"Discard";};}
    static class WindowManager {static class LayoutParams {static final int FLAG_SECURE=128; int flags;}}
    static class Window {final WindowManager.LayoutParams attrs=new WindowManager.LayoutParams(); WindowManager.LayoutParams getAttributes(){return attrs;}
        void addFlags(int f){attrs.flags|=f;}}
    interface Hide {void run(Dialog d);}
    interface Click {void run(Dialog d,int index);}
    static class Dialog {
        Runnable confirm; Hide hidden, dismissed; final Window w=new Window();
        boolean showing, destructive, outside; CharSequence title,subtitle,negative,positive;
        static boolean failShow,silentShow; static Dialog last;
        Window getWindow(){return w;} boolean isShowing(){return showing;}
        void setCanceledOnTouchOutside(boolean b){outside=b;} void setOnDismissListener(Hide l){dismissed=l;}
        void show(){last=this;if(failShow)throw new IllegalStateException();showing=!silentShow;}
        void dismiss(){if(!showing)return;showing=false;if(hidden!=null)hidden.run(this);if(dismissed!=null)dismissed.run(this);}
        void press(){confirm.run();dismiss();}
    }
    static class ExpressiveActionSheet extends Dialog {
        ExpressiveActionSheet(Activity a,Object provider,CharSequence title){this.title=title;}
        void addSubtitle(CharSequence m){subtitle=m;}
        void addConfirmationButtons(CharSequence c,CharSequence p,boolean red,Runnable action){negative=c;positive=p;destructive=red;confirm=action;}
        void setOnHideListener(Hide l){hidden=l;}
    }
    static class AlertDialog extends Dialog {
        TextView getButton(int id){return null;}
        static class Builder {
            final AlertDialog d=new AlertDialog(); Builder(Activity a,Object provider){}
            Builder setTitle(CharSequence t){d.title=t;return this;}
            Builder setMessage(CharSequence m){d.subtitle=m;return this;}
            Builder setPositiveButton(CharSequence p,Click c){d.positive=p;d.confirm=()->c.run(d,1);return this;}
            Builder setNegativeButton(CharSequence c,Click ignored){d.negative=c;return this;}
            Builder setOnPreDismissListener(Hide l){d.hidden=l;return this;}
            AlertDialog create(){return d;} AlertDialog show(){d.show();return d;}
        }
    }
    static class TextView {}
    static class DialogInterface {static final int BUTTON_POSITIVE=1;}
    static class Theme {static final int key_text_RedBold=0;}
    static class ThemeBind {static void textColor(TextView v,int key,Object p){}}
    static class FileLog {static void e(Exception e){}}
    static void expect(boolean b){if(!b)throw new AssertionError();}
'''


def test_playback_error_confirm_cancel_protected_and_stale_identity(tmp_path):
    methods = '\n'.join(java_block(VIEWER, needle) for needle in (
        'private boolean canOfferExternalVideoFallback(', 'private void showVideoPlaybackFailure(',
        'private void showViewerDialog('))
    source = 'class PlaybackProbe {\n' + COMMON + r'''
    static class VideoPlayer {}
    static class PhotoViewerProvider {}
    static class MessageOwner {boolean noforwards;int ttl;}
    static class MessageObject {
        int currentAccount=1; MessageOwner messageOwner=new MessageOwner(); boolean gif,secret,ephemeral,revealed;
        boolean isGif(){return gif;} boolean isSecretMedia(){return secret;} boolean isEphemeralAndNotWelcome(){return ephemeral;}
        boolean hasRevealedExtendedMedia(){return revealed;} long getDialogId(){return 10;}
    }
    static class DialogObject {static boolean encrypted;static boolean isEncryptedDialog(long p){return encrypted;}}
    static class MessagesController {
        static boolean protectedPeer; static MessagesController getInstance(int account){return new MessagesController();}
        boolean isPeerNoForwards(long id){return protectedPeer;}
    }
    static class NekoConfig {static class Flag{boolean enabled;boolean Bool(){return enabled;}}static final Flag takeGIFasVideo=new Flag();}
    static class Menu {boolean visible=true;boolean isSubItemVisible(int id){return visible;}}
    static final int gallery_menu_openin=10;
    Activity parentActivity=new Activity(); MessageObject currentMessageObject=new MessageObject(); Menu menuItem=new Menu();
    WindowManager.LayoutParams windowLayoutParams=new WindowManager.LayoutParams();
    int currentAccount=1,currentIndex=2; PhotoViewerProvider placeProvider=new PhotoViewerProvider(); VideoPlayer videoPlayer=new VideoPlayer();
    Dialog visibleDialog; Object resourcesProvider; boolean isVisible=true,isVisibleOrAnimating=true; boolean isVisible(){return isVisible;}
    static int openCount,closes,downloadAlerts; static boolean fileAvailable;
    static class AndroidUtilities {
        static boolean openForView(MessageObject message,Activity a,Object p,boolean restrict){expect(restrict);openCount++;return fileAvailable;}
    }
    void closePhoto(boolean a,boolean b){closes++;}
    void showDownloadAlert(){downloadAlerts++;}
    static PlaybackProbe fresh(){UserConfig.owner=42;SharedConfig.appLocked=SharedConfig.isWaitingForPasscodeEnter=false;DialogObject.encrypted=false;
        MessagesController.protectedPeer=false;NekoConfig.takeGIFasVideo.enabled=false;openCount=closes=downloadAlerts=0;fileAvailable=true;Dialog.failShow=Dialog.silentShow=false;return new PlaybackProbe();}
''' + methods + r'''
    public static void main(String[] args) {
        for(boolean mode:new boolean[]{false,true}){
            BuiltInFeatures.material=mode;
            PlaybackProbe p=fresh();p.windowLayoutParams.flags=128;p.showVideoPlaybackFailure(p.videoPlayer);
            Dialog d=p.visibleDialog;expect((d instanceof ExpressiveActionSheet)==mode&&!d.destructive&&d.getWindow().attrs.flags==128);
            expect(d.title.equals("Video playback failed")&&d.subtitle.equals("Open externally?")&&d.negative.equals("Cancel")&&d.positive.equals("Open"));
            expect(openCount==0&&closes==0);p.showVideoPlaybackFailure(p.videoPlayer);expect(p.visibleDialog==d);
            d.press();d.press();expect(openCount==1&&closes==1);
            p=fresh();p.showVideoPlaybackFailure(p.videoPlayer);d=p.visibleDialog;d.dismiss();d.press();expect(openCount==0);
            p=fresh();p.showVideoPlaybackFailure(p.videoPlayer);d=p.visibleDialog;fileAvailable=false;d.press();expect(openCount==1&&closes==0&&downloadAlerts==1);
            for(int state=0;state<9;state++){
                p=fresh();p.showVideoPlaybackFailure(p.videoPlayer);d=p.visibleDialog;
                switch(state){case 0->p.currentMessageObject=new MessageObject();case 1->p.videoPlayer=new VideoPlayer();case 2->p.currentIndex++;
                    case 3->UserConfig.owner++;case 4->SharedConfig.appLocked=true;case 5->p.currentMessageObject.messageOwner.noforwards=true;
                    case 6->MessagesController.protectedPeer=true;case 7->p.placeProvider=new PhotoViewerProvider();case 8->p.currentAccount++;}
                d.press();expect(openCount==0&&closes==0);
            }
            for(int state=0;state<9;state++){
                p=fresh();
                switch(state){case 0->p.currentMessageObject.messageOwner.noforwards=true;case 1->DialogObject.encrypted=true;
                    case 2->p.currentMessageObject.secret=true;case 3->p.currentMessageObject.messageOwner.ttl=60;case 4->p.currentMessageObject.revealed=true;
                    case 5->p.currentMessageObject.ephemeral=true;case 6->{p.currentMessageObject.gif=true;NekoConfig.takeGIFasVideo.enabled=true;}
                    case 7->p.menuItem.visible=false;case 8->p.currentMessageObject=null;}
                p.showVideoPlaybackFailure(p.videoPlayer);expect(p.visibleDialog==null&&openCount==0);
            }
            p=fresh();Dialog.failShow=true;p.showVideoPlaybackFailure(p.videoPlayer);expect(p.visibleDialog==null);
            Dialog.last.press();expect(openCount==0);
            p=fresh();Dialog.silentShow=true;p.showVideoPlaybackFailure(p.videoPlayer);expect(p.visibleDialog==null);
            Dialog.last.press();expect(openCount==0);
        }
    }
}'''
    run_java(tmp_path, 'PlaybackProbe', source)


def test_discard_selection_confirm_cancel_and_stale_layout(tmp_path):
    methods = '\n'.join(java_block(ATTACH, n) for n in ('private void showDiscardSelectionConfirmation(', 'private void dismissDiscardSelectionDialog(', 'void onDismissPromptCancelled()'))
    source = 'class AttachmentProbe extends ParentSheet {\n' + COMMON + r'''
    static class AttachAlertLayout {int count=2;int getSelectedItemsCount(){return count;}}
    static class BaseFragment {Activity activity=new Activity();int account=1;boolean isFinished;Activity getParentActivity(){return activity;}int getCurrentAccount(){return account;}}
    static class LaunchActivity {static BaseFragment last;static BaseFragment getLastFragment(){return last;}}
    static class DynamicAnimation {static Object TRANSLATION_Y;}
    static class SpringAnimation {
        static int starts; SpringAnimation(Object view,Object property,int target){}
        SpringAnimation getSpring(){return this;}void setDampingRatio(float value){}void setStiffness(float value){}void cancel(){}void start(){starts++;}
    }
    BaseFragment baseFragment=new BaseFragment(); AttachAlertLayout currentAttachLayout=new AttachAlertLayout();
    int keyboardPins; void pinForKeyboardUp(){keyboardPins++;}
    int currentAccount=1,discards; boolean confirmationAlertShown,allowPassConfirmationAlert,destroyed,buttonPressed,isPhotoPicker,consumeDismiss;
    Dialog discardSelectionDialog; SpringAnimation appearSpringAnimation; Object resourcesProvider;
    void dismiss(){
        if(!allowPassConfirmationAlert)throw new AssertionError("unapproved dismissal");
        if(!consumeDismiss){discards++;dismissed=true;dismissDiscardSelectionDialog();}
    }
    static AttachmentProbe fresh(){UserConfig.owner=42;SharedConfig.appLocked=SharedConfig.isWaitingForPasscodeEnter=false;SpringAnimation.starts=0;Dialog.failShow=Dialog.silentShow=false;return new AttachmentProbe();}
''' + methods + r'''
    public static void main(String[] args){
        for(boolean mode:new boolean[]{false,true}){
            BuiltInFeatures.material=mode;
            AttachmentProbe p=fresh();p.w.getAttributes().flags=128;p.showDiscardSelectionConfirmation(p.baseFragment);Dialog d=p.discardSelectionDialog;
            expect((d instanceof ExpressiveActionSheet)==mode&&d.getWindow().attrs.flags==128&&(!mode||d.destructive));
            expect(d.title.equals("Discard selection")&&d.subtitle.equals("Close attachment menu?")&&d.negative.equals("Cancel")&&d.positive.equals("Discard"));
            p.showDiscardSelectionConfirmation(p.baseFragment);expect(p.discardSelectionDialog==d&&p.discards==0);
            d.press();d.press();expect(p.discards==1&&p.keyboardPins==0&&!p.allowPassConfirmationAlert&&!p.confirmationAlertShown&&p.discardSelectionDialog==null);
            p=fresh();p.showDiscardSelectionConfirmation(p.baseFragment);d=p.discardSelectionDialog;d.dismiss();d.press();
            expect(p.discards==0&&!p.confirmationAlertShown&&SpringAnimation.starts==1&&p.keyboardPins==1);
            p.showDiscardSelectionConfirmation(p.baseFragment);expect(p.discardSelectionDialog!=d);p.discardSelectionDialog.dismiss();
            for(int state=0;state<7;state++){
                p=fresh();p.showDiscardSelectionConfirmation(p.baseFragment);d=p.discardSelectionDialog;
                switch(state){case 0->UserConfig.owner++;case 1->p.currentAttachLayout=new AttachAlertLayout();case 2->p.currentAttachLayout.count++;
                    case 3->p.destroyed=true;case 4->p.baseFragment.isFinished=true;case 5->p.buttonPressed=true;case 6->SharedConfig.isWaitingForPasscodeEnter=true;}
                d.press();expect(p.discards==0&&!p.allowPassConfirmationAlert&&!p.confirmationAlertShown);
            }
            p=fresh();p.showDiscardSelectionConfirmation(p.baseFragment);d=p.discardSelectionDialog;p.consumeDismiss=true;d.press();
            expect(!p.allowPassConfirmationAlert&&!p.confirmationAlertShown&&p.discards==0&&SpringAnimation.starts==1);
            p=fresh();p.showDiscardSelectionConfirmation(p.baseFragment);d=p.discardSelectionDialog;p.destroyed=true;p.dismissDiscardSelectionDialog();d.press();
            expect(p.discards==0&&p.discardSelectionDialog==null&&!p.confirmationAlertShown&&SpringAnimation.starts==0);
            p=fresh();Dialog.failShow=true;p.showDiscardSelectionConfirmation(p.baseFragment);d=Dialog.last;d.press();
            expect(p.discards==0&&p.discardSelectionDialog==null&&!p.confirmationAlertShown);
            p=fresh();Dialog.silentShow=true;p.showDiscardSelectionConfirmation(p.baseFragment);d=Dialog.last;d.press();
            expect(p.discards==0&&p.discardSelectionDialog==null&&!p.confirmationAlertShown);
        }
    }
}
class ParentSheet {
    boolean dismissed; Object containerView=new Object();
    AttachmentProbe.Window w=new AttachmentProbe.Window();
    boolean isShowing(){return !dismissed;} boolean isDismissed(){return dismissed;}
    AttachmentProbe.Window getWindow(){return w;}
}
'''
    run_java(tmp_path,'AttachmentProbe',source)
