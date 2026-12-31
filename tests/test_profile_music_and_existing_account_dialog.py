"""Both redesigned confirmations keep the original action and fallback."""
from pathlib import Path
import subprocess
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
PROFILE = ROOT / "org/telegram/ui/ProfileActivity.java"
LOGIN = ROOT / "org/telegram/ui/LoginActivity.java"
SHEET = ROOT / "app/exteraless/settingslist/ExpressiveActionSheet.java"


def test_confirmation_layout_and_login_entry_points():
    p = java_block(PROFILE.read_text(), "private void showProfileMusicDesignDialog()")
    assert "BuiltInFeatures.expressiveSettings()" in p
    assert "sheet.addSubtitle(message)" in p
    assert "sheet.addConfirmationButtons(getString(R.string.Cancel), confirmText, false, confirm)" in p
    assert "builder.setPositiveButton(confirmText, (dialog, which) -> confirm.run())" in p
    s = LOGIN.read_text()
    assert "PhoneNumberUtils.compare(phone, userPhone) && ConnectionsManager.getInstance(a).isTestBackend() == testBackend" in s
    assert "showExistingAccountDialog(a, userConfig.getClientUserId(), testBackend);" in s
    login = java_block(s, "private void showExistingAccountDialog(")
    assert "if (!LoginTheme.isActive())" in login
    assert "createLoginDialog(activity, card, true)" in login
    assert "ExpressiveStyle.shape(LoginTheme.containerHigh(), 40, 0)" in login
    assert "addEqualLoginActions(card, ok, confirm)" in login
    assert "ok.setOnClickListener(v -> dialog.dismiss())" in login
    assert "isClientActivated()" in login and "expectedUserId" in login and "expectedBackend" in login
    style = java_block(s, "private static Dialog createLoginDialog(Context context, LinearLayout card, boolean edgeToEdge)")
    assert "if (!edgeToEdge) scroll.setPadding" in style
    assert "edgeToEdge ? ViewGroup.LayoutParams.MATCH_PARENT" in style
    assert "Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL" in style
    assert "window.setNavigationBarColor(LoginTheme.containerHigh())" in style
    buttons = java_block(s, "private static void addEqualLoginActions(")
    assert buttons.count("new LinearLayout.LayoutParams(0, LayoutHelper.MATCH_PARENT, 1f)") == 2
    assert "Typeface.DEFAULT_BOLD : Typeface.DEFAULT" in java_block(s, "private static TextView loginDialogText(")
    buttons = java_block(SHEET.read_text(), "public TextView addConfirmationButtons(CharSequence cancel, CharSequence confirm, boolean destructive, Runnable cancelAction, Runnable action)")
    assert buttons.count("new LinearLayout.LayoutParams(0, -1, 1f)") == 2


def test_actual_profile_music_action_and_duplicate_account_confirmation(tmp_path):
    profile = java_block(PROFILE.read_text(), "private void showProfileMusicDesignDialog()")
    profile = profile.replace("app.exteraless.appearance.AppearanceConfig", "AppearanceConfig")
    profile = profile.replace("app.exteraless.settingslist.ExpressiveActionSheet", "ExpressiveActionSheet")
    login = java_block(LOGIN.read_text(), "private void showExistingAccountDialog(")
    test = tmp_path / "DialogsProbe.java"
    test.write_text('''
class DialogsProbe {
    static class R { static class string {
        static int OEProfileMusicDesign=1, OEProfileMusicUseOfficialInfo=2, OEProfileMusicUseCardInfo=3,
            OEProfileMusicUseOfficial=4, OEProfileMusicUseCard=5, Cancel=6, NagramX=7, AccountAlreadyLoggedIn=8, AccountSwitch=9, OK=10;
    } static class drawable { static int msg_openprofile=1; }}
    static String getString(int n){return "s"+n;}
    static String getString(String n,int id){return getString(id);}
    static int dp(int n){return n;}
    static class BuiltInFeatures {static boolean m; static boolean expressiveSettings(){return m;}}
    static class LoginTheme {static boolean isActive(){return BuiltInFeatures.m;} static int containerHigh(){return 0;} static int onSurface(){return 0;} static int onSurfaceVariant(){return 0;}}
    static class AppearanceConfig {static boolean enabled; static boolean profileMusicCard(){return enabled;} static final AppearanceConfig profileMusicCard=new AppearanceConfig(); void setConfigBool(boolean v){enabled=v;}}
    static class ExpressiveStyle {static Object shape(int a,int b,int c){return new Object();}}
    static class Gravity {static final int CENTER=1,CENTER_HORIZONTAL=2;}
    static class LayoutHelper {static final int MATCH_PARENT=-1,WRAP_CONTENT=-2; static Object createLinear(int... n){return null;}}
    static class TextView {Runnable clicked; void setLineSpacing(float a,float b){} void setOnClickListener(Callback c){clicked=()->c.click(this);}}
    interface Callback {void click(Object v);}
    static class LinearLayout {void addView(Object a,Object b){} void setBackground(Object a){}}
    static class Dialog {boolean showing=true; Runnable yes, no; void dismiss(){showing=false;} boolean isShowing(){return showing;}}
    interface Click {void click(Dialog d,int which);}
    static class AlertDialog {static class Builder {
        Dialog d=new Dialog(); Builder(Object... a){} void setTitle(CharSequence t){} void setMessage(CharSequence t){}
        void setPositiveButton(CharSequence t,Click c){d.yes=()->c.click(d,1);} void setNegativeButton(CharSequence t,Click c){d.no=()->d.dismiss();}
        Dialog create(){return d;}
    }}
    static class ExpressiveActionSheet extends Dialog {
        ExpressiveActionSheet(Object a,Object b,CharSequence c){} void addSubtitle(CharSequence c){}
        void addConfirmationButtons(CharSequence a,CharSequence b,boolean destructive,Runnable r){assert !destructive; yes=r; no=this::dismiss;}
    }
    static class UserConfig {static int selectedAccount=0; static final UserConfig target=new UserConfig();
        boolean active=true; long id=18; boolean isClientActivated(){return active;} long getClientUserId(){return id;} static UserConfig getInstance(int a){return target;}
    }
    static class ConnectionsManager {static boolean testBackend; static ConnectionsManager getInstance(int a){return new ConnectionsManager();} boolean isTestBackend(){return testBackend;}}
    static class LaunchActivity {int switches; void switchToAccount(int a,boolean b){switches++;UserConfig.selectedAccount=a;}}
    static class Profile {
        boolean isFinished; int currentAccount=1,updates,layouts; long peer=5; Object resourcesProvider; Dialog visible;
        Object getParentActivity(){return this;} long getDialogId(){return peer;} void updateListAnimated(boolean a){updates++;}
        void needLayout(boolean b){layouts++;} void showDialog(Dialog d){visible=d;}
        // PROFILE
    }
    static class Login {
        boolean isFinished; int finishes; Object activity=new LaunchActivity(); Dialog visible,created;
        Object getParentActivity(){return activity;} void finishFragment(){finishes++;} void showDialog(Dialog d){visible=d;}
        LinearLayout createLoginDialogCard(Object a){return new LinearLayout();}
        Object createLoginDialogBadge(Object a,int i){return new Object();}
        TextView loginDialogText(Object a,CharSequence t,int s,int c,boolean b,int g){return new TextView();}
        Dialog createLoginDialog(Object a,LinearLayout b,boolean c){assert c;return created=new Dialog();}
        TextView loginDialogAction(Object a,CharSequence t,boolean b,int r){return new TextView();}
        void addEqualLoginActions(LinearLayout c,TextView a,TextView b){created.no=a.clicked;created.yes=b.clicked;}
        // LOGIN
    }
    public static void main(String[] args) {
        for(boolean mode:new boolean[]{false,true}){
            BuiltInFeatures.m=mode;
            for(boolean card:new boolean[]{false,true}){
                AppearanceConfig.enabled=card;
                Profile p=new Profile();p.showProfileMusicDesignDialog();p.visible.no.run();assert AppearanceConfig.enabled==card&&p.updates==0;
                p=new Profile();p.showProfileMusicDesignDialog();p.visible.yes.run();p.visible.yes.run();assert AppearanceConfig.enabled!=card&&p.updates==1&&p.layouts==1;
                AppearanceConfig.enabled=card;p=new Profile();p.showProfileMusicDesignDialog();p.peer++;p.visible.yes.run();assert AppearanceConfig.enabled==card;
            }
            UserConfig.target.active=true;UserConfig.target.id=18;ConnectionsManager.testBackend=false;UserConfig.selectedAccount=0;
            Login l=new Login();l.showExistingAccountDialog(1,18,false);l.visible.no.run();assert l.finishes==0;
            l=new Login();l.showExistingAccountDialog(1,18,false);l.visible.yes.run();l.visible.yes.run();
            assert ((LaunchActivity)l.activity).switches==1&&l.finishes==1&&UserConfig.selectedAccount==1;
            l=new Login();l.showExistingAccountDialog(1,18,false);l.visible.yes.run();assert ((LaunchActivity)l.activity).switches==0&&l.finishes==1;
            l=new Login();l.showExistingAccountDialog(1,18,false);UserConfig.target.id++;l.visible.yes.run();assert l.finishes==0;
            UserConfig.target.id=18;l=new Login();l.showExistingAccountDialog(1,18,false);ConnectionsManager.testBackend=true;l.visible.yes.run();assert l.finishes==0;
            ConnectionsManager.testBackend=false;l=new Login();l.showExistingAccountDialog(1,18,false);UserConfig.target.active=false;l.visible.yes.run();assert l.finishes==0;
        }
    }
}
'''.replace("// PROFILE",profile).replace("// LOGIN",login))
    subprocess.run(["javac", "-encoding", "UTF-8", str(test)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "DialogsProbe"], check=True)
