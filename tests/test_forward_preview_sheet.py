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
    assert 'chatListView.setNestedScrollingEnabled(false)' in sheet
    assert 'if (previewGesture) return false;' in sheet
    assert 'if (previewGesture) fling(0);' in sheet
    assert 'MotionEvent.ACTION_DOWN' in sheet
    assert 'getScrollY() - forwardBody.getTop()' in sheet
    assert 'messages.togglePreviewSelection(preview)' in page
    assert 'else if (tab == TAB_FORWARD' in page and 'ToggleButton sendersNameButton' in page
    assert 'else if (tab == TAB_LINK' in page and 'if (tab == TAB_REPLY' in page
    assert 'Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL' in sheet
    assert 'NestedScrollView' in sheet and 'forwardBody.addView(forwardFooter' in sheet
    assert 'forwardFrame.getLayoutParams().height = previewHeight;' in measure
    assert 'forwardBody.measure(w, unspecified)' in measure
    assert 'Math.min(desired, available)' in measure
    assert 'Math.max(dp(132), Math.min(preferredPreviewHeight, available - nonPreviewHeight))' in measure
    assert 'nonPreviewHeight = desired - forwardFrame.getMeasuredHeight()' in measure
    assert 'if (forwardFrame.getLayoutParams().height != previewHeight)' in measure
    assert 'int available = Math.max(0, height - dp(8))' in measure
    assert 'preview.parentWidth = previewWidth' in measure
    assert 'new LinearLayout.LayoutParams(0, LayoutHelper.MATCH_PARENT, 1f)' in sheet
    assert 'R.string.DoNotForward' in sheet and '() -> removeForward()' in sheet
    assert 'R.string.Apply)' in sheet and '() -> dismiss(true)' in sheet
    assert 'selectAnotherChat(true)' in sheet
    for dangerous in ('didSendPressed(', 'sendMessage(', 'sendRequest(', 'callOnClick('):
        assert dangerous not in sheet
    assert 'PressMorph.Surface.grouped' in java_block(source, 'private TextView forwardAction(')
    assert 'connectedActionCorners' in java_block(source, 'private TextView forwardAction(')
    assert 'PressMorph.Surface.grouped' in java_block(source, 'private final class ForwardOptionRow')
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
  static class ForwardOptionRow { boolean checked, first, last; int visibility, margin; String label; void setChecked(boolean a,boolean animation){checked=a;} void setVisibility(int a){visibility=a;} void setLabel(String a){label=a;} void updateGroup(boolean first,boolean last,int margin){this.first=first;this.last=last;this.margin=margin;} }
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
  ForwardOptionRow forwardSender=new ForwardOptionRow(), forwardCaption=new ForwardOptionRow(), forwardRecipient=new ForwardOptionRow();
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
    check(t.forwardSender.first && t.forwardSender.last && t.forwardRecipient.margin==8);
    check(t.forwardTitle.text.endsWith("1") && t.forwardSubtitle.text.startsWith("ForwardPreviewSendersNameVisible Bogdan"));
    media.selected=true;t.messagePreviewParams.count=2;t.updateSubtitle(true);
    check(t.forwardCaption.visibility==VISIBLE && t.forwardTitle.text.endsWith("2"));
    check(t.forwardSender.first && !t.forwardSender.last && !t.forwardCaption.first && t.forwardCaption.last && t.forwardCaption.margin==2);
    t.messagePreviewParams.hideCaption=true;t.messagePreviewParams.hideForwardSendersName=true;t.updateSubtitle(true);
    check(t.forwardCaption.checked && t.forwardSender.checked && t.forwardSubtitle.text.startsWith("ForwardPreviewSendersNameHidden Bogdan"));
    dice.selected=true;t.messagePreviewParams.count=3;t.updateSubtitle(true);
    check(t.forwardSubtitle.text.startsWith("ForwardPreviewSendersNameVisible Bogdan"));
    text.selected=false;media.selected=false;t.messagePreviewParams.count=1;t.updateSubtitle(true);
    check(t.forwardCaption.visibility==GONE && t.forwardSender.visibility==GONE && t.forwardTitle.text.endsWith("1"));
    check(t.forwardRecipient.first && t.forwardRecipient.last && t.forwardRecipient.margin==14);
    check(t.forwardSubtitle.text.startsWith("ForwardPreviewSendersNameVisible Bogdan"));
  }
}
'''.replace('RESOURCES', resources).replace('METHODS', methods)
    path = tmp_path / 'ForwardSheetSelectionTest.java'
    path.write_text(shell)
    subprocess.run(['javac','-encoding','UTF-8','-d',str(tmp_path),str(path)],check=True)
    subprocess.run(['java','-cp',str(tmp_path),'ForwardSheetSelectionTest'],check=True)


def test_preview_drags_do_not_scroll_forward_options(tmp_path):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    sheet = java_block(VIEW.read_text(), 'private void buildForwardSheet(')
    start = sheet.index('NestedScrollView scroll = new NestedScrollView(context) {')
    end = sheet.index('\n            };', start) + len('\n            };')
    implementation = sheet[start:end]
    # Execute the actual touch override with a body already partly scrolled.
    # The outer scroll view deliberately intercepts whenever it is allowed.
    shell = '''
class ForwardPreviewScrollTest {
  static class MotionEvent {
    static final int ACTION_DOWN=0, ACTION_MOVE=2, ACTION_UP=1, ACTION_CANCEL=3;
    int action; float x,y;
    MotionEvent(int a,float x,float y){action=a;this.x=x;this.y=y;}
    int getActionMasked(){return action;} float getX(){return x;} float getY(){return y;}
  }
  static class Box {
    int l,t,r,b;
    Box(int l,int t,int r,int b){this.l=l;this.t=t;this.r=r;this.b=b;}
    int getLeft(){return l;} int getTop(){return t;}
    int getRight(){return r;} int getBottom(){return b;}
  }
  static class NestedScrollView {
    int stopped=0;
    NestedScrollView(Object context){}
    int getScrollX(){return 0;} int getScrollY(){return 40;}
    void fling(int velocity){if (velocity==0) stopped++;}
    public boolean onInterceptTouchEvent(MotionEvent event){return true;}
  }
  Object context=null;
  Box forwardBody=new Box(0,0,320,720), forwardFrame=new Box(12,100,308,450);
  NestedScrollView scroll(){IMPLEMENTATION return scroll;}
  static void check(boolean b){if(!b)throw new AssertionError();}
  public static void main(String[] args){
    NestedScrollView s=new ForwardPreviewScrollTest().scroll();
    check(!s.onInterceptTouchEvent(new MotionEvent(0,180,80)));
    check(!s.onInterceptTouchEvent(new MotionEvent(2,180,430)));
    check(!s.onInterceptTouchEvent(new MotionEvent(2,180,20)));
    check(!s.onInterceptTouchEvent(new MotionEvent(1,180,20)));
    check(s.stopped==1);
    // Touches on options/title must continue to be scrollable on a small screen.
    check(s.onInterceptTouchEvent(new MotionEvent(0,180,470)));
    check(s.onInterceptTouchEvent(new MotionEvent(2,180,200)));
    check(s.onInterceptTouchEvent(new MotionEvent(0,4,80)));
    check(!s.onInterceptTouchEvent(new MotionEvent(0,180,80)));
    check(!s.onInterceptTouchEvent(new MotionEvent(3,180,80)));
    check(s.onInterceptTouchEvent(new MotionEvent(0,180,20)));
    check(s.stopped==2);
  }
}
'''.replace('IMPLEMENTATION', implementation)
    path = tmp_path / 'ForwardPreviewScrollTest.java'
    path.write_text(shell)
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp_path), str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'ForwardPreviewScrollTest'], check=True)


def test_forward_preview_height_is_stable_and_short_viewports_scroll(tmp_path):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    measure = java_block(VIEW.read_text(), 'private void measureForwardSheet(')
    shell = '''
import java.util.ArrayList;
class ForwardPreviewMeasureTest {
  static int dp(int d){return d;}
  static class MeasureSpec {
    static int EXACTLY=1, UNSPECIFIED=0;
    static int makeMeasureSpec(int size,int mode){return size;}
    static int getSize(int spec){return spec;}
  }
  static class Build { static class VERSION {static int SDK_INT=35;} }
  static class AndroidUtilities {static int navigationBarHeight=24;}
  static class LP {int width,height=348;}
  static class View {
    LP lp=new LP(); int forceCalls,measured;
    LP getLayoutParams(){return lp;} int getMeasuredHeight(){return measured;}
    void forceLayout(){forceCalls++;} void setPadding(int l,int t,int r,int b){}
    void measure(int w,int h){}
  }
  static class MessageObject {int parentWidth;boolean forceUpdate;void resetLayout(){}}
  static class Messages {ArrayList<MessageObject> previewMessages=new ArrayList<>();}
  static class Adapter {void notifyDataSetChanged(){}}
  boolean forwardOnly=true,firstLayout; int lastSize,rowsHeight=420;
  Messages messages=new Messages(); Adapter adapter=new Adapter();
  View forwardFrame=new View(),forwardFooter=new View(),forwardSheet=new View();
  View forwardBody=new View(){void measure(int w,int h){
    forwardFrame.measured=forwardFrame.lp.height; measured=rowsHeight+forwardFrame.measured;
  }};
  MEASURE
  static void check(boolean b){if(!b)throw new AssertionError();}
  public static void main(String[] args){
    ForwardPreviewMeasureTest p=new ForwardPreviewMeasureTest();
    p.measureForwardSheet(360,800);
    check(p.forwardFrame.lp.height==340 && p.forwardSheet.lp.height==792);
    int layouts=p.forwardFrame.forceCalls;
    p.measureForwardSheet(360,800);
    check(p.forwardFrame.lp.height==340 && p.forwardFrame.forceCalls==layouts);
    // Landscape or larger text: retain a usable preview and a scrollable body.
    p.measureForwardSheet(740,340);
    check(p.forwardFrame.lp.height==132 && p.forwardSheet.lp.height==332);
    check(p.forwardBody.measured > p.forwardSheet.lp.height);
    // Restore full preview when space returns; no stale size after rotation.
    p.measureForwardSheet(360,1000);
    check(p.forwardFrame.lp.height==348 && p.forwardSheet.lp.height==800);
    p.rowsHeight=540;
    p.measureForwardSheet(360,800);
    check(p.forwardFrame.lp.height==220 && p.forwardSheet.lp.height==792);
  }
}
'''.replace('MEASURE', measure)
    path = tmp_path / 'ForwardPreviewMeasureTest.java'
    path.write_text(shell)
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp_path), str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'ForwardPreviewMeasureTest'], check=True)


def test_forward_switch_tracks_fit_the_padded_row_in_ltr_and_rtl(tmp_path):
    """Both the sender and caption controls share a reserved, centered native switch slot."""
    import re
    source = VIEW.read_text()
    row = java_block(source, 'private final class ForwardOptionRow')
    sheet = java_block(source, 'private void buildForwardSheet(')
    assert 'R.drawable.msg_user_remove, true)' in sheet
    assert 'R.drawable.msg_photo_text2, true)' in sheet
    assert 'toggleSlot.setClipChildren(false)' in row
    assert 'toggleSlot.setClipToPadding(false)' in row
    assert 'toggleSlot.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)' in row
    assert 'toggle.setClickable(false)' in row and 'toggle.setFocusable(false)' in row
    assert 'info.setChecked(toggle.isChecked())' in row
    assert 'addView(label, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f))' in row
    assert 'setMinimumHeight(dp(54))' in row  # row may grow when the label wraps
    size = re.search(r'toggleSlot.addView\(toggle, LayoutHelper.createFrame\((\d+), (\d+), Gravity.CENTER\)\)', row)
    slot = re.search(r'addView\(toggleSlot, dp\((\d+)\), dp\((\d+)\)\)', row)
    scale = re.search(r'toggle.setScaleX\(([^;]+)\);', row)
    assert size and slot and scale
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    helper_source = (VIEW.parents[4] / 'app/exteraless/appearance/Material3SwitchHelper.java').resolve().read_text()
    helper = ''.join(java_block(helper_source, pattern) for pattern in (
        'private static float scaled(', 'public static void setTrackBounds(', 'public static float thumbCenterX('))
    helper = helper.replace('org.telegram.messenger.LocaleController', 'LocaleController')
    extera = java_block(VIEW.with_name('Switch.java').read_text(), 'private void drawExteraSwitch(')
    track = '\n'.join(line.strip() for line in extera.splitlines() if 'final float trackLeft =' in line or 'final float trackRight =' in line)
    probe = tmp_path / 'ForwardSwitchSlotProbe.java'
    probe.write_text(('''
class ForwardSwitchSlotProbe {
    static float density=1;
    static int dp(float d){return (int)Math.ceil(d*density);}
    static class AndroidUtilities {static float dpf2(float d){return d*density;}}
    static class Utilities {static float clamp01(float f){return Math.min(1,Math.max(0,f));}}
    static class LocaleController {static boolean isRTL;}
    static class Switch {static final int SWITCH_STYLE_M3=3;}
    static class NaConfig {
        static NaConfig INSTANCE = new NaConfig();
        int style;
        NaConfig getSwitchStyle(){return this;}
        int Int(){return style;}
    }
    static class RectF {
        float left,right,top,bottom;
        void set(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}
    }
    ''' + helper + '''
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        for(float d:new float[]{.75f,1,1.25f,1.5f,2,2.625f,3,3.5f,4}) {
            density=d;
            int measuredWidth=dp(CHILD_W),height=dp(CHILD_H);
            int slotWidth=dp(SLOT_W),slotHeight=dp(SLOT_H);
            int offset=(slotWidth-measuredWidth)/2;
            RectF rect = new RectF(); setTrackBounds(rect,measuredWidth,height);
            check(rect.left+offset>=0&&rect.right+offset<=slotWidth);
            check(rect.top+(slotHeight-height)/2>=0&&rect.bottom+(slotHeight-height)/2<=slotHeight);
            ''' + track + '''
            for(boolean rtl:new boolean[]{false,true}) {
                LocaleController.isRTL=rtl;
                for(int style=0;style<4;style++){
                    NaConfig.INSTANCE.style=style;
                    float flip=SCALE;
                    float left=flip<0?measuredWidth-trackRight:trackLeft;
                    float right=flip<0?measuredWidth-trackLeft:trackRight;
                    check(left+offset>=0&&right+offset<=slotWidth);
                    if(style==Switch.SWITCH_STYLE_M3) {
                        check(flip==1);
                        check((thumbCenterX(measuredWidth,1)>thumbCenterX(measuredWidth,0))!=rtl);
                    } else check((flip<0)==rtl);
                }
            }
        }
    }
}
''').replace('CHILD_W', size[1]).replace('CHILD_H', size[2]).replace('SLOT_W', slot[1]).replace('SLOT_H', slot[2]).replace('SCALE', scale[1]), encoding='utf-8')
    subprocess.run(['javac', str(probe)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'ForwardSwitchSlotProbe'], check=True)
