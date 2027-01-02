"""Material confirmation cards retain original actions and only commit explicitly."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"


def test_confirmation_routes_preserve_original_conditions():
    source = (ROOT / "org/telegram/ui/Components/AlertsCreator.java").read_text()
    delete = java_block(source, "public static void createDeleteMessagesAlert(")
    assert delete.index("new DeleteMessagesBottomSheet(") < delete.index("sheet.addConfirmationButtons(")
    assert delete.index("MessageScheduledRepeatDeleteTitle") < delete.index("sheet.addConfirmationButtons(")
    assert "!hasUnsafePaidSuggestedPostStars && !hasUnsafePaidSuggestedPostTon" in delete
    assert "!(isActiveGiveawayAndOwner && !isSavedMessages)" in delete
    assert "sheet.addConfirmationOptions(ayuFrameLayout)" in delete
    assert "deleteAction.onClick(null, DialogInterface.BUTTON_POSITIVE)" in delete
    assert "sheet.setOnHideListener(di -> hideDim.run())" in delete
    assert "builder.setPositiveButton(LocaleController.getString(isSavedMessages ? R.string.Remove : R.string.Delete), deleteAction)" in delete
    chat = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
    pin = java_block(chat, "case OPTION_PIN: {", after="case OPTION_SEND_MONEY: {")
    for marker in ("new boolean[]{false, false}", "new boolean[]{false, true}", "new boolean[]{true, true}",
                   "checks[1] = !checks[1]", "checks[0] = !checks[0]",
                   "getMessagesController().pinMessage(currentChat, currentUser, mid, false, !checks[1], checks[0])",
                   "sheet.addConfirmationOptions(options)", "false, pin)", "sheet.setOnHideListener(di -> dimBehindView(false))",
                   "builder.setPositiveButton(LocaleController.getString(R.string.PinMessage), (dialogInterface, i) -> pin.run())"):
        assert marker in pin
    sheet = (ROOT / "app/exteraless/settingslist/ExpressiveActionSheet.java").read_text()
    options = java_block(sheet, "public void addConfirmationOptions(")
    assert "child.getVisibility() == View.GONE" in options
    assert "options.removeViewAt(0)" in options
    assert "cell.setMultiline(true)" in options
    assert "setOnClickListener" not in options and "setChecked" not in options
    assert "card.addView(child" in options


def test_actual_confirmation_button_guard_and_equal_width(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    s = (ROOT / "app/exteraless/settingslist/ExpressiveActionSheet.java").read_text()
    button = java_block(s, "private TextView confirmationButton(")
    corners = java_block((ROOT / "app/exteraless/settingslist/ExpressiveStyle.java").read_text(), "public static float[] connectedActionCorners(")
    buttons = java_block(s, "public TextView addConfirmationButtons(CharSequence cancel, CharSequence confirm, boolean destructive, Runnable action)") + java_block(s, "public TextView addConfirmationButtons(CharSequence cancel, CharSequence confirm, boolean destructive, Runnable cancelAction, Runnable action)")
    choices = java_block(s, "public void addCenteredChoice(")
    destructive_choice = java_block(s, "public void addDestructiveChoice(")
    default_constructor = java_block(s, "public ExpressiveActionSheet(Context context, Theme.ResourcesProvider provider, CharSequence title)")
    assert "this(context, provider, title, false);" in default_constructor
    constructor = java_block(s, "public ExpressiveActionSheet(Context context, Theme.ResourcesProvider provider, CharSequence title, boolean focusable)")
    assert "super(context, focusable, provider);" in constructor
    for marker in ("fullWidth = true", "occupyNavigationBar = true", "backgroundPaddingLeft = backgroundPaddingTop = 0", "shape(colors.surface, 40, 0)"):
        assert marker in constructor
    assert "return 0;" in java_block(s, "public int getLeftInset()")
    assert "return 0;" in java_block(s, "public int getRightInset()")
    f = tmp_path / "ConfirmationProbe.java"
    f.write_text('''import java.util.*;
    class ConfirmationProbe {
        static class Color {static int TRANSPARENT=0;}
        static class View {static final int LAYOUT_DIRECTION_RTL=1,LAYOUT_DIRECTION_LTR=0;}
        static class LocaleController {static boolean isRTL;}
        static class Gravity {static int CENTER=17;}
        static class Theme {static int key_text_RedRegular=20;}
        class Colors {int primary=0xff112233, surface=0xff234567;}
        final Colors colors=new Colors();
        int dp(int d){return d;}
        Object getContext(){return this;}
        int getThemedColor(int i){return 0xffdd5555;}
        static class ExpressiveStyle {
            static int mix(int a,int b,float f){return a;}
            static int ink(int a){return a;}
            static TextView label(Object c,CharSequence title,int sp,int ink,boolean bold){return new TextView(title);}
            static Object shape(int fill,int t,int b){return fill;}
            static Object ripple(Object shape,int color){return shape;}
            ''' + corners + '''
        }
        static class PressMorph {static class Surface {
            static Object flat(TextView view,int fill,int ink,float pressed,float... normal){return normal;}
            static Object grouped(TextView view,int fill,int ink,float pressed,float... normal){return normal;}
        }}
        interface Click {void click(TextView v);}
        static class TextView {
            CharSequence title; Click click; float[] corners;
            TextView(CharSequence title){this.title=title;}
            void setGravity(int i){}void setMinHeight(int i){}void setPadding(int a,int b,int c,int d){}void setBackground(Object o){corners=(float[])o;}
            void setOnClickListener(Click click){this.click=click;}
            void press(){click.click(this);}
        }
        static class LinearLayout {
            static final int HORIZONTAL=0;
            static class LayoutParams {int width,height,marginEnd;float weight;LayoutParams(int w,int h,float weight){width=w;height=h;this.weight=weight;}void setMarginEnd(int m){marginEnd=m;}}
            ArrayList<Object> views=new ArrayList<>();ArrayList<LayoutParams> params=new ArrayList<>();
            int direction; LinearLayout(Object context){}void setOrientation(int i){}void setLayoutDirection(int i){direction=i;}
            void addView(Object v, LayoutParams p){views.add(v);params.add(p);}
        }
        static class LayoutHelper {static LinearLayout.LayoutParams createLinear(int w,int h,int... margins){return new LinearLayout.LayoutParams(w,h,0);}}
        boolean confirmationHandled,dismissed; int actions,hides;
        final LinearLayout card=new LinearLayout(this);
        boolean isDismissed(){return dismissed;}
        void dismiss(){if(!dismissed){dismissed=true;hides++;}}
        void action(){if(dismissed)throw new AssertionError("Action must precede hide listener");actions++;}
    ''' + button + buttons + choices + destructive_choice + '''
        static void check(boolean b){if(!b)throw new AssertionError();}
        public static void main(String[] args) {
            for(boolean rtl:new boolean[]{false,true}) for(boolean destructive:new boolean[]{false,true}){
                LocaleController.isRTL=rtl;
                ConfirmationProbe p=new ConfirmationProbe();
                p.addConfirmationButtons("Cancel","Confirm",destructive,p::action);
                LinearLayout row=(LinearLayout)p.card.views.get(0);
                check(row.params.get(0).width==0&&row.params.get(1).width==0);
                check(row.params.get(0).weight==row.params.get(1).weight);
                TextView cancel=(TextView)row.views.get(0),confirm=(TextView)row.views.get(1);
                check(row.direction==(rtl?1:0) && row.params.get(0).marginEnd==4);
                check(Arrays.equals(cancel.corners, rtl?new float[]{8,28,28,8}:new float[]{28,8,8,28}));
                check(Arrays.equals(confirm.corners, rtl?new float[]{28,8,8,28}:new float[]{8,28,28,8}));
                confirm.press();confirm.press();cancel.press();
                check(p.actions==1&&p.hides==1);
                p=new ConfirmationProbe();
                p.addConfirmationButtons("Cancel","Confirm",destructive,p::action);
                row=(LinearLayout)p.card.views.get(0);
                ((TextView)row.views.get(0)).press();((TextView)row.views.get(1)).press();
                check(p.actions==0&&p.hides==1);
            }
            ConfirmationProbe p=new ConfirmationProbe();
            p.addConfirmationButtons("Cancel","Confirm",false,p::action,()->{throw new AssertionError("opened on cancel");});
            LinearLayout explicit=(LinearLayout)p.card.views.get(0);
            ((TextView)explicit.views.get(0)).press();((TextView)explicit.views.get(1)).press();
            check(p.actions==1&&p.hides==1);
            p=new ConfirmationProbe();
            p.addCenteredChoice("Ghost",false,false,p::action);
            p.addCenteredChoice("Watch",true,false,p::action);
            p.addCenteredChoice("Cancel",false,true,null);
            p.dismiss();((TextView)p.card.views.get(0)).press();
            check(p.actions==0&&p.hides==1);
            p=new ConfirmationProbe();
            p.addCenteredChoice("Ghost",false,false,p::action);
            p.addCenteredChoice("Watch",true,false,p::action);
            ((TextView)p.card.views.get(0)).press();((TextView)p.card.views.get(1)).press();
            check(p.actions==1&&p.hides==1);
            p=new ConfirmationProbe();
            p.addCenteredChoice("Forward settings",true,false,p::action);
            p.addDestructiveChoice("Cancel forwarding",p::action);
            check(p.card.params.get(0).width == -1 && p.card.params.get(1).width == -1);
            ((TextView)p.card.views.get(1)).press();((TextView)p.card.views.get(0)).press();
            check(p.actions==1&&p.hides==1);
        }
    }''')
    subprocess.run([javac, "-d", str(tmp_path), str(f)], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "ConfirmationProbe"], check=True, timeout=30)


def test_repeat_confirmation_routes_share_presentation_not_action_rules():
    chat = (ROOT / 'org/telegram/ui/ChatActivity.java').read_text()
    swipe = java_block(chat, 'private void confirmSwipeRepeat(')
    legacy = java_block(chat, 'private void repeatMessage(')
    confirm = java_block(chat, 'private void showRepeatConfirmation(')
    assert swipe.index('showRepeatConfirmation(() ->') < swipe.index('forwardMessages(single,')
    for check in ('messagesDict[0].get(messageId) != message', 'canUseMessageSwipeActions(message)',
                  '!canSwipeRepeat(message, getValidGroupedMessage(message))',
                  'checkSlowMode(chatActivityEnterView.getSendButton())'):
        assert check in swipe
    assert 'NekoConfig.repeatConfirm' not in swipe
    assert legacy.index('if (!NekoConfig.repeatConfirm.Bool())') < legacy.index('showRepeatConfirmation(')
    assert 'showRepeatConfirmation(() -> doRepeatMessage(isLongClick, messages, isRepeatasCopy))' in legacy
    assert 'if (handled[0]) return;' in confirm
    assert 'currentAccount != account || dialog_id != dialog' in confirm
    assert 'getUserConfig().getClientUserId() != owner' in confirm
    assert 'action.run()' in confirm
    assert 'BuiltInFeatures.expressiveSettings()' in confirm
    assert 'sheet.addConfirmationButtons(getString(R.string.Cancel), getString(R.string.OK), false, confirm)' in confirm
    assert 'sheet.setOnHideListener(di -> clear.run())' in confirm
    assert 'builder.setPositiveButton(getString(R.string.OK), (di, which) -> confirm.run())' in confirm
    assert 'builder.setNegativeButton(getString(R.string.Cancel), null)' in confirm
    assert 'builder.setOnPreDismissListener(di -> clear.run())' in confirm
    assert confirm.count('R.string.repeatConfirmText') == 2


def test_private_delete_chat_and_block_native_callbacks():
    alerts = (ROOT / 'org/telegram/ui/Components/AlertsCreator.java').read_text()
    chat = (ROOT / 'org/telegram/ui/ChatActivity.java').read_text()
    dialogs = (ROOT / 'org/telegram/ui/DialogsActivity.java').read_text()
    assert 'AlertsCreator.createClearOrDeleteDialogAlert(ChatActivity.this, false' in chat
    assert 'AlertsCreator.createClearOrDeleteDialogAlert(DialogsActivity.this, action == clear' in dialogs
    delete = java_block(alerts, 'public static void createClearOrDeleteDialogAlert(\n')
    for marker in ('getDeleteChatForBothSides().Bool()', 'DeleteMessagesOptionAlso', 'getMessagesCount(user.id',
                   'count >= 50', 'TL_channels_getFutureCreatorAfterLeave', 'onProcessRunnable.run(second || deleteForAll[0])',
                   '!clear && !second && !secret', 'frameLayout.removeView(cell[0])', 'sheet.addConfirmationOptions(options)',
                   'confirmAction.onClick(null, DialogInterface.BUTTON_POSITIVE)', 'builder.setPositiveButton(actionText, confirmAction)'):
        assert marker in delete
    block = java_block(alerts, 'public static void showBlockReportSpamAlert(')
    for marker in ('if (a == 0 && !showReport)', 'DeleteReportSpam), "", true, false', 'DeleteThisChat), "", true, false',
                   'cells[0] != null && cells[0].isChecked()', 'cells == null || cells[1].isChecked()', 'callback.run(1)',
                   'callback.run(0)', 'sheet.addConfirmationOptions(options)', 'confirmBlock.onClick(null, DialogInterface.BUTTON_POSITIVE)'):
        assert marker in block


def test_forward_and_clear_deleted_entry_points():
    chat = (ROOT / 'org/telegram/ui/ChatActivity.java').read_text()
    assert 'else if (fieldPanelShown == 3) {\n                openAnotherForward();' in chat
    forward = java_block(chat, 'private void openAnotherForward(')
    for marker in ('messagePreviewParams.forwardMessages == forwards', 'sheet.addCenteredChoice(getString(R.string.ShowForwardingOptions), true',
                   'sheet.addDestructiveChoice(getString(R.string.CancelForwarding)', 'showDialog(sheet, d ->',
                   'if (preview[0] && valid.getAsBoolean()) openForwardingPreview', 'messagePreviewParams.updateForward(null, dialog_id)',
                   'fallbackFieldPanel()'):
        assert marker in forward
    clear = chat[chat.index('} else if (id == nkbtn_clearDeleted)'):chat.index('} else if (id == nkbtn_viewDeleted)')]
    for marker in ('ClearDeletedAlertMessage', 'deleteCurrent(owner, target, merged', 'postNotificationName(NotificationCenter.closeChats)',
                   'sheet.addConfirmationButtons(getString(R.string.Cancel), getString(R.string.Clear), true, clearAction)',
                   'builder.setPositiveButton(getString(R.string.Clear), (di, which) -> clearAction.run())'):
        assert marker in clear


def test_connected_confirmation_options_keep_original_toggle_rows(tmp_path):
    if not shutil.which('java'):
        pytest.skip('JDK required')
    source = (ROOT / 'app/exteraless/settingslist/ExpressiveActionSheet.java').read_text()
    method = java_block(source, 'public void addConfirmationOptions(').replace('org.telegram.ui.Cells.', '')
    probe = tmp_path / 'ConnectedOptionsProbe.java'
    probe.write_text('''
import java.util.*;
class ConnectedOptionsProbe {
  static class View {
    static final int GONE=8; int visibility; float[] corners; Runnable toggle;
    int getVisibility(){return visibility;} void setBackground(float[] radii){corners=radii;}
  }
  static class TextView {void setTextSize(int unit,int size){}void setTypeface(Object t){}}
  static class TypedValue {static final int COMPLEX_UNIT_SP=2;}
  static class Typeface {static final Object DEFAULT_BOLD=new Object();}
  static class CheckBoxCell extends View {
    int minHeight; void setTextColor(int c){} TextView getTextView(){return new TextView();}
    void setMultiline(boolean b){} void setPadding(int a,int b,int c,int d){} void setMinimumHeight(int n){minHeight=n;}
  }
  static class ViewGroup extends View {
    ArrayList<View> rows=new ArrayList<>(); ArrayList<int[]> params=new ArrayList<>();
    int getChildCount(){return rows.size();} View getChildAt(int i){return rows.get(i);}
    void removeViewAt(int i){rows.remove(i);}void addView(View v,int[] p){rows.add(v);params.add(p);}
  }
  static class LayoutHelper {static int[] createLinear(int... params){return params;}}
  static class PressMorph {static class Surface {static float[] grouped(View v,int f,int c,float p,float... r){return r;}}}
  static class ExpressiveStyle {int surface,primary,text; static int mix(int a,int b,float f){return 0;}}
  ExpressiveStyle colors=new ExpressiveStyle(); ViewGroup card=new ViewGroup();
  static int dp(int d){return d;}
  METHOD
  static void check(boolean b){if(!b)throw new AssertionError();}
  public static void main(String[] args){
    ConnectedOptionsProbe t=new ConnectedOptionsProbe(); ViewGroup source=new ViewGroup();
    View gone=new View();gone.visibility=8;CheckBoxCell first=new CheckBoxCell(),last=new CheckBoxCell();
    int[] originalCallbacks={0};first.toggle=()->originalCallbacks[0]++;last.toggle=()->originalCallbacks[0]+=2;
    source.rows.addAll(List.of(gone,first,gone,last,gone));t.addConfirmationOptions(source);
    check(source.rows.isEmpty()&&t.card.rows.equals(List.of(first,last)));
    check(Arrays.equals(first.corners,new float[]{24,24,4,4})&&Arrays.equals(last.corners,new float[]{4,4,24,24}));
    check(t.card.params.get(0)[5]==0&&t.card.params.get(1)[3]==2&&t.card.params.get(1)[5]==8);
    check(first.minHeight==56&&last.minHeight==56);first.toggle.run();last.toggle.run();check(originalCallbacks[0]==3);
    t=new ConnectedOptionsProbe();source.rows.addAll(List.of(gone,first,gone));t.addConfirmationOptions(source);
    check(t.card.rows.equals(List.of(first))&&Arrays.equals(first.corners,new float[]{24,24,24,24}));
  }
}
'''.replace('METHOD', method))
    subprocess.run(['java', str(probe)], check=True, timeout=30)
