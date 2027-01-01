"""Call entry and microphone guidance: consent survives the UI-only change."""
from pathlib import Path
import subprocess
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
VOIP = (ROOT / "org/telegram/ui/Components/voip/VoIPHelper.java").read_text()
SHEET = (ROOT / "app/exteraless/settingslist/ExpressiveActionSheet.java").read_text()


def test_shared_sheet_is_full_width_and_buttons_match_native_consent_order():
    overload = java_block(SHEET, "public static ExpressiveActionSheet createIconConfirmation(")
    assert "return createIconConfirmation(context, provider, title, icon, message, cancel, confirm, false, action)" in overload
    factory = java_block(SHEET[SHEET.index(overload) + len(overload):], "public static ExpressiveActionSheet createIconConfirmation(")
    assert "new ExpressiveActionSheet(context, provider, null)" in factory
    assert "sheet.iconResources.getDrawable(icon).mutate()" in factory
    assert "ExpressiveStyle.settingsBadge(4, fill)" in factory
    assert "sheet.addConfirmationButtons(cancel, confirm, destructive, action)" in factory
    assert "fullWidth = true" in SHEET and "occupyNavigationBar = true" in SHEET
    assert "backgroundPaddingLeft = backgroundPaddingTop = 0" in SHEET
    pair = java_block(SHEET, "public TextView addConfirmationButtons(CharSequence cancel, CharSequence confirm, boolean destructive, Runnable cancelAction, Runnable action)")
    assert pair.count("new LinearLayout.LayoutParams(0, -1, 1f)") == 2
    assert "confirmationButton(cancel, 0, cancelAction)" in pair
    assert "return addConfirmationButtons(cancel, confirm, destructive, null, action);" in SHEET
    button = java_block(SHEET, "private TextView confirmationButton(")
    assert "isDismissed() || confirmationHandled" in button
    assert button.index("confirmationHandled = true;") < button.index("action.run()") < button.index("dismiss();")


def test_actual_voip_methods_preserve_permission_and_callback_contract(tmp_path):
    methods = "\n".join(java_block(VOIP, signature) for signature in (
        "public static void startCall(TLRPC.User user, boolean videoCall, boolean canVideoCall, final Activity activity, TLRPC.UserFull userFull, AccountInstance accountInstance, boolean confirmed)",
        "public static void permissionDenied(final Activity activity, final Runnable onFinish, int code)"
    ))
    java = tmp_path / "CallConfirmProbe.java"
    java.write_text("""
import java.util.*;
class CallConfirmProbe {
 static int calls, frozenCalls, forbiddenCalls;
 static class Manifest { static class permission {static final String RECORD_AUDIO="mic",CAMERA="cam";}}
 static class R {
   static class string {
     static int VoipOfflineAirplaneTitle=1,VoipOfflineTitle=2,VoipOfflineAirplane=3,VoipOffline=4,OK=5,VoipOfflineOpenSettings=6,
     ConfirmCall=7,CallTo=8,Cancel=9,VoipNeedMicCameraPermissionWithHint=10,VoipNeedMicPermissionWithHint=11,ContactsPermissionAlertNotNow=12,Settings=13;
   }
   static class drawable {static int msg_videocall=1,msg_calls=2,input_mic=3;}
   static class raw {static int permission_request_camera=1,permission_request_microphone=2;}
 }
 static class Activity {
   boolean mic,cam,micRationale,camRationale; int requestCode,settings; String[] requested; Intent intent;
   Dialog dialog;
   Object getContentResolver(){return null;} Object getPackageManager(){return null;}
   String getPackageName(){return "materialless";}
   int checkSelfPermission(String p){return (p.equals("mic")?mic:cam)?0:-1;}
   boolean shouldShowRequestPermissionRationale(String p){return p.equals("mic")?micRationale:camRationale;}
   void requestPermissions(String[] p,int code){requested=p;requestCode=code;}
   void startActivity(Intent i){settings++;intent=i;}
 }
 static class Settings {
   static String ACTION_APPLICATION_DETAILS_SETTINGS="appsettings",ACTION_AIRPLANE_MODE_SETTINGS="airplane";
   static class System {static String AIRPLANE_MODE_ON="airplane";static int getInt(Object o,String k,int d){return 0;}}
 }
 static class Intent {String action;Uri data;Intent(String a){action=a;}void setData(Uri u){data=u;}Object resolveActivity(Object o){return new Object();}}
 static class Uri {String value;static Uri fromParts(String s,String v,Object o){Uri u=new Uri();u.value=s+":"+v;return u;}}
 static class PackageManager {static int PERMISSION_GRANTED=0;}
 static class Build {static class VERSION {static int SDK_INT=33;}}
 static class TLRPC {static class User {long id=1;String first_name="recipient",last_name="";} static class UserFull {boolean phone_calls_private;}}
 static class MessagesController {boolean frozen;static MessagesController getInstance(int a){return new MessagesController();}boolean isFrozen(){return frozen;}}
 static class AccountInstance {MessagesController m=new MessagesController();MessagesController getMessagesController(){return m;}int getCurrentAccount(){return 0;}}
 static class AccountFrozenAlert {static void show(int a){frozenCalls++;}}
 static class UserConfig {static int selectedAccount=0;}
 static class ConnectionsManager {static int ConnectionStateConnected=1;static ConnectionsManager getInstance(int a){return new ConnectionsManager();}int getConnectionState(){return 1;}}
 static class LocaleController {static String getString(int n){return String.valueOf(n);}static String formatString(String n,int id,String name){return "call "+name;}}
 static class ContactsController {static String formatName(String a,String b){return a+b;}}
 static class AndroidUtilities {static CharSequence replaceTags(CharSequence s){return s;}}
 static class NekoConfig {static final Ask askBeforeCall=new Ask();static class Ask {boolean value=true;boolean Bool(){return value;}}}
 static class BuiltInFeatures {static boolean expressive;static boolean expressiveSettings(){return expressive;}}
 static class Theme {static int key_dialogTopBackground=1;static int getColor(int i){return 1;}}
 static class FileLog {static void e(Exception e){throw new AssertionError(e);}}
 static class AlertsCreator {static int PERMISSIONS_REQUEST_TOP_ICON_SIZE=20;static void showCallsForbidden(Activity a,int acc,long id,Object o){forbiddenCalls++;}}
 static void initiateCall(TLRPC.User u,Object a,Object b,boolean v,boolean can,boolean create,Object c,Activity activity,Object d,AccountInstance account){calls++;}
 interface Click {void run(Dialog d,int which);}
 interface Dismiss {void run(Dialog d);}
 static class Dialog {
    Activity a;String title,cancel,confirm;CharSequence message;int icon;boolean expressive,closed;Runnable action;Dismiss dismiss;
    Dialog(Activity activity){a=activity;}
    void show(){a.dialog=this;}
    void positive(){if(closed)return;if(action!=null)action.run();close();}
    void close(){if(closed)return;closed=true;if(dismiss!=null)dismiss.run(this);}
 }
 static class AlertDialog {
   static class Builder {
      Dialog d;Builder(Activity a){d=new Dialog(a);}
      Builder setTitle(String s){d.title=s;return this;}
      Builder setMessage(CharSequence s){d.message=s;return this;}
      Builder setPositiveButton(String s,Click c){d.confirm=s;d.action=()->{if(c!=null)c.run(d,1);};return this;}
      Builder setNegativeButton(String s,Click c){d.cancel=s;return this;}
      Builder setNeutralButton(String s,Click c){return this;}
      Builder setOnDismissListener(Dismiss listener){d.dismiss=listener;return this;}
      Builder setTopAnimation(int i,int size,boolean loop,int color){return this;}
      Builder setTopBackgroundColorKey(int i,Object o){return this;}
      void show(){d.show();}
   }
 }
 static class ExpressiveActionSheet extends Dialog {
    ExpressiveActionSheet(Activity a){super(a);}
    static ExpressiveActionSheet createIconConfirmation(Activity a,Object provider,CharSequence title,int icon,CharSequence msg,CharSequence cancel,CharSequence confirm,Runnable callback){
       ExpressiveActionSheet d=new ExpressiveActionSheet(a);d.expressive=true;d.title=title==null?null:title.toString();d.icon=icon;d.message=msg;d.cancel=cancel.toString();d.confirm=confirm.toString();d.action=callback;return d;
    }
    void setOnDismissListener(Dismiss l){dismiss=l;}
 }
 METHODS
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args) {
    for(boolean expressive:new boolean[]{false,true}){
      BuiltInFeatures.expressive=expressive;NekoConfig.askBeforeCall.value=true;
      Activity a=new Activity();TLRPC.User user=new TLRPC.User();TLRPC.UserFull full=new TLRPC.UserFull();AccountInstance acc=new AccountInstance();
      calls=0; a.mic=true;
      startCall(user,false,true,a,full,acc,false);check(a.dialog.expressive==expressive);check(calls==0&&a.requestCode==0);
      a.dialog.close();a.dialog.positive();check(calls==0);
      startCall(user,false,true,a,full,acc,false);a.dialog.positive();check(calls==1);
      // Re-entering the real call entry point after confirmation still enforces current frozen/permission state.
      startCall(user,false,true,a,full,acc,false);acc.m.frozen=true;a.dialog.positive();check(calls==1&&frozenCalls>0);acc.m.frozen=false;
      a.mic=false;startCall(user,false,true,a,full,acc,false);a.dialog.positive();
      check(a.requestCode==101&&a.requested.length==1&&a.requested[0].equals("mic")&&calls==1);
      a.requestCode=0;startCall(user,true,true,a,full,acc,false);check(a.requestCode==0);a.dialog.positive();
      check(a.requestCode==102&&a.requested.length==2&&a.requested[1].equals("cam")&&calls==1);
      NekoConfig.askBeforeCall.value=false;a.mic=true;a.cam=true;startCall(user,true,true,a,full,acc,false);check(calls==2);
      final int[] finish={0};a.dialog=null;a.micRationale=false;
      permissionDenied(a,()->finish[0]++,101);
      check(a.dialog!=null&&a.dialog.expressive==expressive&&a.settings==0&&finish[0]==0);
      check(a.dialog.cancel.equals("12")&&a.dialog.confirm.equals("13")&&a.dialog.message.equals("11"));
      a.dialog.close();a.dialog.positive();check(finish[0]==1&&a.settings==0);
      permissionDenied(a,()->finish[0]++,102);check(a.dialog.message.equals("10"));a.dialog.positive();a.dialog.close();
      check(a.settings==1&&finish[0]==2&&a.intent.action.equals("appsettings")&&a.intent.data.value.equals("package:materialless"));
      a.dialog=null;a.micRationale=a.camRationale=true;permissionDenied(a,()->finish[0]++,102);check(a.dialog==null&&finish[0]==2);
    }
 }
}
""".replace("METHODS",methods))
    subprocess.run(["javac", "-d", str(tmp_path), str(java)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "CallConfirmProbe"], check=True)
