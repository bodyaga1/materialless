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
    buttons = java_block(s, "public void addConfirmationButtons(")
    choices = java_block(s, "public void addCenteredChoice(")
    f = tmp_path / "ConfirmationProbe.java"
    f.write_text('''import java.util.*;
    class ConfirmationProbe {
        static class Color {static int TRANSPARENT=0;}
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
        }
        interface Click {void click(TextView v);}
        static class TextView {
            CharSequence title; Click click;
            TextView(CharSequence title){this.title=title;}
            void setGravity(int i){}void setMinHeight(int i){}void setPadding(int a,int b,int c,int d){}void setBackground(Object o){}
            void setOnClickListener(Click click){this.click=click;}
            void press(){click.click(this);}
        }
        static class LinearLayout {
            static final int HORIZONTAL=0;
            static class LayoutParams {int width,height,marginEnd;float weight;LayoutParams(int w,int h,float weight){width=w;height=h;this.weight=weight;}void setMarginEnd(int m){marginEnd=m;}}
            ArrayList<Object> views=new ArrayList<>();ArrayList<LayoutParams> params=new ArrayList<>();
            LinearLayout(Object context){}void setOrientation(int i){}
            void addView(Object v, LayoutParams p){views.add(v);params.add(p);}
        }
        static class LayoutHelper {static LinearLayout.LayoutParams createLinear(int w,int h,int... margins){return new LinearLayout.LayoutParams(w,h,0);}}
        boolean confirmationHandled,dismissed; int actions,hides;
        final LinearLayout card=new LinearLayout(this);
        boolean isDismissed(){return dismissed;}
        void dismiss(){if(!dismissed){dismissed=true;hides++;}}
        void action(){if(dismissed)throw new AssertionError("Action must precede hide listener");actions++;}
    ''' + button + buttons + choices + '''
        static void check(boolean b){if(!b)throw new AssertionError();}
        public static void main(String[] args) {
            for(boolean destructive:new boolean[]{false,true}){
                ConfirmationProbe p=new ConfirmationProbe();
                p.addConfirmationButtons("Cancel","Confirm",destructive,p::action);
                LinearLayout row=(LinearLayout)p.card.views.get(0);
                check(row.params.get(0).width==0&&row.params.get(1).width==0);
                check(row.params.get(0).weight==row.params.get(1).weight);
                TextView cancel=(TextView)row.views.get(0),confirm=(TextView)row.views.get(1);
                confirm.press();confirm.press();cancel.press();
                check(p.actions==1&&p.hides==1);
                p=new ConfirmationProbe();
                p.addConfirmationButtons("Cancel","Confirm",destructive,p::action);
                row=(LinearLayout)p.card.views.get(0);
                ((TextView)row.views.get(0)).press();((TextView)row.views.get(1)).press();
                check(p.actions==0&&p.hides==1);
            }
            ConfirmationProbe p=new ConfirmationProbe();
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
