"""The M3E forwarding sheet must retain the native recipient/selection/dismiss routes."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

VIEW = Path('TMessagesProj/src/main/java/org/telegram/ui/Components/MessagePreviewView.java')
CHAT = VIEW.parents[1] / 'ChatActivity.java'


def test_forward_page_preserves_native_preview_and_modal_routes():
    source = VIEW.read_text()
    page = java_block(source, 'public Page(Context context, int tab)')
    sheet = java_block(source, 'private void buildForwardSheet(')
    measure = java_block(source, 'private void measureForwardSheet(')
    assert 'expressiveForward = tab == TAB_FORWARD && expressiveForwardEnabled;' in page
    assert 'expressiveForwardEnabled = BuiltInFeatures.redesignsEnabled();' in source
    assert 'originalTelegramHeaders()' not in source
    assert 'chatPreviewContainer.setBackgroundImage(resourcesProvider.getWallpaperDrawable()' in page
    assert 'chatPreviewContainer.setClipToOutline(true)' in page
    assert 'chatPreviewContainer.addView(chatListView' in page
    assert 'forwardFrame.addView(chatPreviewContainer' in sheet
    assert 'chatListView.setNestedScrollingEnabled(true)' in sheet
    assert 'messages.togglePreviewSelection(preview)' in page
    assert 'else if (tab == TAB_FORWARD' in page and 'ToggleButton sendersNameButton' in page
    assert 'else if (tab == TAB_LINK' in page and 'if (tab == TAB_REPLY' in page
    assert 'Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL' in sheet
    assert 'NestedScrollView' in sheet and 'forwardBody.addView(forwardFooter' in sheet
    assert 'forwardFrame.getLayoutParams().height = previewHeight;' in measure
    assert 'forwardBody.measure(w, unspecified)' in measure
    assert 'Math.min(desired, height - dp(8))' in measure
    assert 'preview.parentWidth = previewWidth' in measure
    assert 'new LinearLayout.LayoutParams(0, LayoutHelper.MATCH_PARENT, 1f)' in sheet
    assert 'R.string.DoNotForward' in sheet and '() -> removeForward()' in sheet
    assert 'R.string.Apply)' in sheet and '() -> dismiss(true)' in sheet
    assert 'selectAnotherChat(true)' in sheet
    for dangerous in ('didSendPressed(', 'sendMessage(', 'sendRequest(', 'callOnClick('):
        assert dangerous not in sheet
    assert 'PressMorph.Surface.flat' in java_block(source, 'private TextView forwardAction(')
    assert 'PressMorph.Surface.flat' in java_block(source, 'private final class ForwardOptionRow')
    assert 'icon.setImageResource(iconRes)' in source
    assert 'info.setChecked(toggle.isChecked())' in source
    assert 'if (expressiveForward) return;' in java_block(source, 'private void updatePositions()')
    handle = java_block(source, 'private void installForwardHandle()')
    assert 'MotionEvent.ACTION_CANCEL' in handle and 'MotionEvent.ACTION_POINTER_DOWN' in handle and 'dismiss(true)' in handle
    assert 'onFullDismiss(canShowKeyboard)' in java_block(source, 'public void dismiss(boolean canShowKeyboard)')
    assert 'onDismiss(canShowKeyboard)' in java_block(source, 'public void dismiss(boolean canShowKeyboard)')
    assert 'forwardOnly = expressiveForwardEnabled && tabsView.tabs.size() == 1' in source
    assert 'if (forwardOnly)' in source and 'Gravity.FILL, 0, 0, 0, 66' in source
    assert 'if (page.expressiveForward) page.updateSubtitle(true)' in java_block(source, 'public void updateAll()')
    # Both original and new paths retain the sender/caption dependency.
    assert 'if (!messagePreviewParams.hideForwardSendersName) messagePreviewParams.hideCaption = false;' in sheet
    assert 'returnSendersNames = true' in sheet and 'if (returnSendersNames) messagePreviewParams.hideForwardSendersName = false' in sheet
    assert 'MessageObject.TYPE_ARTICLE' in java_block(source, 'private boolean canChangeForwardSender(')


def test_selected_caption_and_recipient_subtitle_runtime(tmp_path):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    source = VIEW.read_text()
    methods = '\n'.join(java_block(source, method) for method in ('private void refreshForwardControls(', 'private void updateSubtitle('))
    # Execute real selection-derived state and subtitle methods, with native getters represented by lightweight doubles.
    import re
    strings = sorted(set(re.findall(r'R\.string\.(\w+)', methods)))
    resources = ' '.join(f'static int {name} = {i};' for i, name in enumerate(strings, 1))
    shell = '''
import java.util.*;
class ForwardSheetSelectionTest {
  static final int TAB_FORWARD=1, TAB_REPLY=0, TAB_LINK=2, VISIBLE=0, GONE=8;
  boolean expressiveForward=true, forwardSelectedHasSenders, forwardSelectedWillSeeSenders;
  int currentTab=TAB_FORWARD;
  static class R { static class string { RESOURCES } }
  static class LocaleController {
    static String getString(int resource){return Integer.toString(resource);}
    static String formatString(String key,int res,Object... args){return key + " " + args[0];}
    static String formatPluralString(String key,int count){return key + " " + count;}
  }
  static class TextUtils { static boolean isEmpty(CharSequence c){return c==null||c.length()==0;} }
  static class ContactsController { static String formatName(String first,String last){return first+" "+last;} }
  static class User { String first_name="Bogdan", last_name=""; }
  static class Chat { boolean megagroup, channel; }
  static class ChatObject { static boolean isChannel(Chat c){return c!=null&&c.channel;} }
  static class Label { String text=""; void setText(CharSequence c){text=c.toString();} }
  static class ActionBar { void setTitle(CharSequence s,boolean b){} void setSubtitle(CharSequence s,boolean b){} }
  static class ForwardOptionRow { boolean checked; int visibility; String label; void setChecked(boolean a,boolean animation){checked=a;} void setVisibility(int a){visibility=a;} void setLabel(String a){label=a;} }
  static class MessageOwner { Object fwd_from; }
  static class MessageObject { String caption; boolean dice, selected; MessageOwner messageOwner=new MessageOwner(); boolean isDice(){return dice;} MessageObject(String caption,boolean fwd,boolean dice,boolean selected){this.caption=caption;this.dice=dice;this.selected=selected;messageOwner.fwd_from=fwd?new Object():null;} }
  static class Messages {
    ArrayList<MessageObject> previewMessages=new ArrayList<>();
    ArrayList<MessageObject> source=new ArrayList<>();
    boolean hasText;
    void getSelectedMessages(ArrayList<MessageObject> out){for(MessageObject m:source)if(m.selected)out.add(m);}
    boolean isPreviewSelected(MessageObject m){return m.selected;}
  }
  static class Params { boolean multipleUsers,hideForwardSendersName,hideCaption,hasSenders,willSeeSenders; Object quote; Messages replyMessage; int count; int getForwardedMessagesCount(){return count;} }
  Params messagePreviewParams=new Params(); Messages messages=new Messages();
  User currentUser=new User(); Chat currentChat;
  Label forwardTitle=new Label(), forwardSubtitle=new Label(); ActionBar actionBar=new ActionBar();
  ForwardOptionRow forwardSender=new ForwardOptionRow(), forwardCaption=new ForwardOptionRow();
  static void check(boolean b){if(!b)throw new AssertionError();}
  METHODS
  public static void main(String[] args){
    var t=new ForwardSheetSelectionTest();
    var text = new MessageObject(null,true,false,true);
    var media = new MessageObject("caption",true,false,false);
    var dice = new MessageObject(null,true,true,false);
    t.messages.source.addAll(List.of(text, media, dice));
    t.messages.previewMessages.addAll(List.of(text, media, dice));
    t.messagePreviewParams.count=1;t.updateSubtitle(false);
    check(t.forwardCaption.visibility==GONE && t.forwardSender.visibility==VISIBLE);
    check(t.forwardTitle.text.endsWith("1") && t.forwardSubtitle.text.startsWith("ForwardPreviewSendersNameVisible Bogdan"));
    media.selected=true;t.messagePreviewParams.count=2;t.updateSubtitle(true);
    check(t.forwardCaption.visibility==VISIBLE && t.forwardTitle.text.endsWith("2"));
    t.messagePreviewParams.hideCaption=true;t.messagePreviewParams.hideForwardSendersName=true;t.updateSubtitle(true);
    check(t.forwardCaption.checked && t.forwardSender.checked && t.forwardSubtitle.text.startsWith("ForwardPreviewSendersNameHidden Bogdan"));
    dice.selected=true;t.messagePreviewParams.count=3;t.updateSubtitle(true);
    check(t.forwardSubtitle.text.startsWith("ForwardPreviewSendersNameVisible Bogdan"));
    text.selected=false;media.selected=false;t.messagePreviewParams.count=1;t.updateSubtitle(true);
    check(t.forwardCaption.visibility==GONE && t.forwardSender.visibility==GONE && t.forwardTitle.text.endsWith("1"));
    check(t.forwardSubtitle.text.startsWith("ForwardPreviewSendersNameVisible Bogdan"));
  }
}
'''.replace('RESOURCES', resources).replace('METHODS', methods)
    path = tmp_path / 'ForwardSheetSelectionTest.java'
    path.write_text(shell)
    subprocess.run(['javac','-encoding','UTF-8','-d',str(tmp_path),str(path)],check=True)
    subprocess.run(['java','-cp',str(tmp_path),'ForwardSheetSelectionTest'],check=True)
