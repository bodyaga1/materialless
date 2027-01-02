"""Locked video/voice discard: shared expressive confirmation and native action semantics."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
CHAT = (ROOT / 'org/telegram/ui/ChatActivity.java').read_text()
STORY = (ROOT / 'org/telegram/ui/Stories/PeerStoriesView.java').read_text()
ALERTS = (ROOT / 'org/telegram/ui/Components/AlertsCreator.java').read_text()
SHEET = (ROOT / 'app/exteraless/settingslist/ExpressiveActionSheet.java').read_text()


def test_shared_sheet_uses_m3e_destructive_buttons_and_pack_icon():
    helper = java_block(ALERTS, 'public static Dialog createDiscardRecordingDialog(')
    assert 'BuiltInFeatures.expressiveSettings()' in helper
    assert 'title, R.drawable.msg_delete, message, continueLabel, discardLabel, true, discard' in helper
    assert 'sheet.prioritizeContentScrolling();' in helper
    assert 'FLAG_SECURE' in helper
    assert 'title, icon, message, cancel, confirm, false, action' in SHEET  # old callers unchanged
    assert 'badge.setImageDrawable(sheet.iconResources.getDrawable(icon).mutate())' in SHEET
    assert 'sheet.addConfirmationButtons(cancel, confirm, destructive, action)' in SHEET
    assert 'fullWidth = true;' in SHEET and 'occupyNavigationBar = true;' in SHEET
    assert 'backgroundPaddingLeft = backgroundPaddingTop = 0;' in SHEET
    assert 'setCanDismissWithSwipe(false)' in java_block(SHEET, 'public void prioritizeContentScrolling()')
    buttons = java_block(SHEET, 'public TextView addConfirmationButtons(CharSequence cancel, CharSequence confirm, boolean destructive, Runnable cancelAction, Runnable action)')
    assert 'confirmationButton(cancel, 0, cancelAction,' in buttons
    assert 'return addConfirmationButtons(cancel, confirm, destructive, null, action);' in SHEET
    assert 'confirmationButton(confirm, destructive ? 2 : 1, action,' in buttons
    assert buttons.count('new LinearLayout.LayoutParams(0, -1, 1f)') == 2
    click = java_block(SHEET, 'private TextView confirmationButton(')
    assert 'isDismissed() || confirmationHandled' in click
    assert click.index('confirmationHandled = true') < click.index('action.run()') < click.index('dismiss();')


def test_exact_recording_entrypoint_and_dialog_callbacks(tmp_path):
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    chat = java_block(CHAT, 'public boolean checkRecordLocked(')
    story = java_block(STORY, 'public boolean checkRecordLocked(')
    helper = java_block(ALERTS, 'public static Dialog createDiscardRecordingDialog(')
    helper = helper.replace('app.exteraless.features.', '').replace('app.exteraless.settingslist.', '')
    probe = '''
class DiscardProbe {
    static class R {
        static class string {
            static final int DiscardVideoMessageTitle=1, DiscardVoiceMessageTitle=2,
                DiscardVideoMessageDescription=3, DiscardVoiceMessageDescription=4,
                Continue=5, DiscardVoiceMessageAction=6;
        }
        static class drawable { static final int msg_delete=7; }
    }
    static String getString(int n) { return "s"+n; }
    static class Context {}
    static class WindowManager { static class LayoutParams {static final int FLAG_SECURE=8; int flags;} }
    static class Window { WindowManager.LayoutParams p=new WindowManager.LayoutParams(); WindowManager.LayoutParams getAttributes(){return p;} void addFlags(int flags){p.flags|=flags;} }
    static class Activity extends Context { Window window=new Window(); Window getWindow(){return window;} }
    static class AndroidUtilities { static Activity findActivity(Context c){return c instanceof Activity?(Activity)c:null;} }
    static class Theme { interface ResourcesProvider {} }
    static class BuiltInFeatures { static boolean expressiveSettings(){return expressive;} }
    static boolean expressive=true;
    static class Dialog {
        String title,message,cancel,confirm;
        Runnable action;
        Window window=new Window();
        boolean destructive,scroll,dismissed;
        Window getWindow(){return window;}
        void cancel(){dismissed=true;}
        void confirm(){if(!dismissed){dismissed=true;action.run();}}
    }
    static class ExpressiveActionSheet extends Dialog {
        static ExpressiveActionSheet createIconConfirmation(Context c, Theme.ResourcesProvider p,String title,int icon,String message,String cancel,String confirm,boolean destructive,Runnable action){
            if(icon!=R.drawable.msg_delete)throw new Error("icon");
            var sheet=new ExpressiveActionSheet();sheet.title=title;sheet.message=message;sheet.cancel=cancel;sheet.confirm=confirm;sheet.destructive=destructive;sheet.action=action;return sheet;
        }
        void prioritizeContentScrolling(){scroll=true;}
    }
    interface DialogClick { void onClick(Dialog d,int which); }
    static class AlertDialog extends Dialog {
        static class Builder {
            AlertDialog dialog=new AlertDialog();
            Builder(Context c,Theme.ResourcesProvider p){}
            Builder setTitle(String s){dialog.title=s;return this;}
            Builder setMessage(String s){dialog.message=s;return this;}
            Builder setNegativeButton(String s,DialogClick action){dialog.cancel=s;if(action!=null)throw new Error("Continue did something");return this;}
            Builder setPositiveButton(String s,DialogClick action){dialog.confirm=s;dialog.action=()->action.onClick(dialog,1);return this;}
            Dialog create(){return dialog;}
        }
    }
    static class AlertsCreator { HELPER }
    static class ChatActivityEnterView {
        boolean locked=true,video=true;
        int cancelled;
        boolean isRecordLocked(){return locked;}
        boolean isInVideoMode(){return video;}
        void cancelRecordingAudioVideo(){cancelled++;locked=false;}
    }
    static class Chat {
        ChatActivityEnterView chatActivityEnterView=new ChatActivityEnterView();
        Theme.ResourcesProvider themeDelegate;
        Activity context=new Activity();
        Dialog shown;
        int closed;
        Activity getParentActivity(){return context;}
        void showDialog(Dialog dialog){shown=dialog;}
        void finishFragment(){closed++;}
        CHAT_ENTRY
    }
    static class Story {
        ChatActivityEnterView chatActivityEnterView=new ChatActivityEnterView();
        Theme.ResourcesProvider resourcesProvider;
        Activity context=new Activity();
        Context getContext(){return context;}
        Dialog shown;
        int closed;
        class Delegate {void showDialog(Dialog d){shown=d;}}
        Delegate delegate=new Delegate();
        class Viewer {void close(boolean value){if(!value)throw new Error("close");closed++;}}
        Viewer storyViewer=new Viewer();
        STORY_ENTRY
    }
    static void check(boolean value,String why){if(!value)throw new Error(why);}
    public static void main(String[] args){
        for(boolean mode:new boolean[]{false,true})for(boolean video:new boolean[]{false,true}){
            expressive=mode;
            var c=new Chat(); c.chatActivityEnterView.video=video;
            c.context.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            check(c.checkRecordLocked(false,false)&&c.shown==null,"back preview must not show dialog");
            check(c.checkRecordLocked(true,false),"locked recording consumed");
            var d=c.shown;
            check(d!=null&&(d instanceof ExpressiveActionSheet)==mode,"theme routing");
            check(d.title.equals(video?"s1":"s2")&&d.message.equals(video?"s3":"s4"),"native localized copy");
            check(d.cancel.equals("s5")&&d.confirm.equals("s6"),"native actions");
            if(mode)check(d.destructive&&d.scroll&&(d.window.p.flags&8)!=0,"sheet style and secure flag");
            d.cancel(); d.confirm();
            check(c.closed==0&&c.chatActivityEnterView.locked&&c.chatActivityEnterView.cancelled==0,"cancel/back/outside must keep recording");
            c.checkRecordLocked(true,false); c.shown.confirm();c.shown.confirm();
            check(c.closed==0&&c.chatActivityEnterView.cancelled==1,"exactly once discard");
            check(!c.checkRecordLocked(true,false),"unlocked recording should fall through");
            c.chatActivityEnterView=new ChatActivityEnterView(); c.chatActivityEnterView.video=video;
            c.checkRecordLocked(true,true);c.shown.confirm();
            check(c.closed==1&&c.chatActivityEnterView.cancelled==0,"force close stays native");
            c.checkRecordLocked(true,false);c.chatActivityEnterView=new ChatActivityEnterView();c.shown.confirm();
            check(c.chatActivityEnterView.cancelled==0,"replacement recording protected");
            c.chatActivityEnterView.video=video;c.checkRecordLocked(true,true);c.chatActivityEnterView.locked=false;c.shown.confirm();
            check(c.closed==1,"finished recording must not close chat later");
            var story=new Story();story.chatActivityEnterView.video=video;
            check(story.checkRecordLocked(false),"story recording consumed");story.shown.cancel();
            check(story.chatActivityEnterView.locked&&story.chatActivityEnterView.cancelled==0,"story continue");
            story.checkRecordLocked(false);story.shown.confirm();
            check(story.chatActivityEnterView.cancelled==1,"story discard");
            story.chatActivityEnterView=new ChatActivityEnterView();story.checkRecordLocked(true);story.shown.confirm();
            check(story.closed==1,"story close");
        }
    }
}
'''.replace('HELPER', helper).replace('CHAT_ENTRY', chat).replace('STORY_ENTRY', story)
    source = tmp_path / 'DiscardProbe.java'
    source.write_text(probe)
    subprocess.run([javac, str(source)], check=True)
    subprocess.run([java, '-cp', str(tmp_path), 'DiscardProbe'], check=True)
