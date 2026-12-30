"""Actual link confirmation method exercised without Android, network or clipboard access."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"

SIGNATURE = "public static void showOpenUrlAlert(Context context, String url, boolean punycode, boolean tryTelegraph, boolean ask, boolean forceNotInternalForApps, long inlineReturn, Browser.Progress progress, @Nullable TLRPC.WebPage webPage"

def test_chat_link_routes_and_full_width_sheet():
    chat = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
    process = java_block(chat, "private void processExternalUrl(")
    assert "authDomains.contains(host)" in process
    assert "requestUrlAuth(url, this" in process
    assert "forceAlert || AndroidUtilities.shouldShowUrlInAlert(url)" in process
    assert "AlertsCreator.showOpenUrlAlert(ChatActivity.this, url, true, !forceNoIV, true, forceNotInternalForApps" in process
    assert "if (!safe && !Browser.isInternalUri(uri, null))" in chat
    assert "AlertsCreator.showOpenUrlAlert(ChatActivity.this, url, true, true, true, !safe, progressDialogCurrent, webpage, themeDelegate)" in chat
    alerts = (ROOT / "org/telegram/ui/Components/AlertsCreator.java").read_text()
    fragment = java_block(alerts, "public static void showOpenUrlAlert(BaseFragment fragment, String url, boolean punycode, boolean tryTelegraph, boolean ask, boolean forceNotInternalForApps, Browser.Progress progress, @Nullable TLRPC.WebPage webPage")
    assert "fragment.getParentActivity() == null" in fragment
    assert "getInlineReturn()" in fragment
    assert "showOpenUrlAlert(fragment.getParentActivity(), url" in fragment
    method = java_block(alerts, SIGNATURE)
    styled = method[method.index("if (app.exteraless.features.BuiltInFeatures.expressiveSettings())"):method.index("final AlertDialog[] dialog")]
    assert "address.setTextDirection(View.TEXT_DIRECTION_LTR)" in styled
    assert "address.setHorizontallyScrolling(false)" in styled
    assert "address.setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)" in styled
    assert "setMaxLines" not in styled and "setEllipsize" not in styled
    assert "sheet.addCenteredChoice(getString(R.string.Copy)" in styled
    assert "sheet.addConfirmationButtons(getString(R.string.Cancel), getString(R.string.Open)" in styled
    sheet = (ROOT / "app/exteraless/settingslist/ExpressiveActionSheet.java").read_text()
    for marker in ("fullWidth = true", "occupyNavigationBar = true", "backgroundPaddingLeft = backgroundPaddingTop = 0", "shape(colors.surface, 40, 0)", "getSystemBottomInset()", "ScrollView scroll", "if (isDismissed() || confirmationHandled) return;", "confirmationHandled = true"):
        assert marker in sheet

def test_actual_alert_dispatch_callbacks_and_guarded_url(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    method = java_block((ROOT / "org/telegram/ui/Components/AlertsCreator.java").read_text(), SIGNATURE)
    code = r'''
public class LinkHarness {
    static boolean expressive=true, internal, skip, confirmAll, safeContext=true, locked;
    static String opened, copied, display, shownPreview;
    static int opens, copies, bulletins, classic, sheets, formats;
    static Runnable openAction, copyAction, cancelAction;
    static final String RAW="https://example.invalid/%E2%80%AE?path=%2F";
    static final String DISPLAY="https://example.invalid/%E2%80%AE?path=/";
    @interface Nullable {}
    static String getString(int n){return ""+n;}
    static int dp(int n){return n;}
    static boolean checkInternalBotApp(String url){return true;}
    static class Context {}
    static class Uri {
        String raw; Uri(String r){raw=r;}
        static Uri parse(String r){return new Uri(r);}
        String getScheme(){return raw==null?null:raw.split(":",2)[0];}
    }
    static class Flag {boolean Bool(){return skip;}}
    static class NekoConfig {static Flag skipOpenLinkConfirm=new Flag();}
    static class NaConfig {
        static NaConfig INSTANCE=new NaConfig();
        Flag getConfirmAllLinks(){return new Flag(){@Override boolean Bool(){return confirmAll;}};}
    }
    static class Browser {
        static class Progress {}
        static boolean isInternalUrl(String url,Object o){return internal;}
        static String formatUrlForDisplay(String url,boolean punycode){formats++;return DISPLAY;}
        static void openUrl(Context c,Uri uri,Object... args){opens++;opened=uri.raw;}
    }
    static class AndroidUtilities {
        static boolean isContextSafe(Context c){return safeContext;}
        static void addToClipboard(String s){copies++;copied=s;}
        static Size displaySize=new Size();
    }
    static class Size {int x=400;}
    static class LaunchActivity {static Object getSafeLastFragment(){return null;}}
    static class BulletinFactory {
        static BulletinFactory of(Object o){return new BulletinFactory();}
        BulletinFactory createCopyLinkBulletin(){return this;}
        void show(){bulletins++;}
    }
    static class UserConfig {
        static int selectedAccount;
        static UserConfig[] users={new UserConfig(),new UserConfig()};
        static class AccountSession {long userId=1;}
        AccountSession session=new AccountSession();
        static UserConfig getInstance(int a){return users[a];}
        AccountSession getAccountSession(){return session;}
        boolean isClientActivated(){return session.userId>0;}
        boolean matchesAccountSession(AccountSession expected){return expected==session&&session.userId>0;}
    }
    static class SharedConfig {static boolean appLocked,isWaitingForPasscodeEnter;}
    static class TLRPC {static class WebPage {String id="preview";}}
    static class Theme {
        interface ResourcesProvider {}
        static int key_dialogTextBlack=1;
        static int getColor(int i,Object p){return 0;}
        static int multAlpha(int c,float a){return c;}
        static Object createRoundRectDrawable(int r,int c){return null;}
    }
    static class ThemeBind {
        static void textColor(Object v,Object... args){}
        static void fillBackground(Object v,Object... args){}
        static Object multAlpha(int k,float a){return null;}
    }
    static class View {static int TEXT_DIRECTION_LTR=1;}
    static class TextView extends View {
        TextView(Context c){}
        void setText(CharSequence s){display=s==null?null:s.toString();}
        void setTextDirection(int i){}
        void setGravity(int i){}
        void setHorizontallyScrolling(boolean v){}
        void setBreakStrategy(int i){}
        void setPadding(int... n){}
        void setBackground(Object o){}
        void setTextSize(int i,int n){}
        void setMaxLines(int n){}
        void setEllipsize(Object o){}
    }
    static class LinearLayout {
        static int VERTICAL=1;
        LinearLayout(Context c){}
        void setOrientation(int i){}
        void addView(Object v,Object p){}
    }
    static class LayoutHelper {
        static int MATCH_PARENT=-1,WRAP_CONTENT=-2;
        static Object createLinear(int... n){return null;}
    }
    static class TypedValue {static int COMPLEX_UNIT_DIP=1;}
    static class TextUtils {static class TruncateAt {static Object END;}}
    static class Gravity {static int CENTER=1, LEFT=2,CENTER_VERTICAL=4;}
    static class Build {static class VERSION {static int SDK_INT=35;}static class VERSION_CODES {static int M=23;}}
    static class Layout {static int BREAK_STRATEGY_SIMPLE=1;}
    static class WebPagePreviewView {
        WebPagePreviewView(Context c,Theme.ResourcesProvider p,int a){}
        static boolean hasPreview(TLRPC.WebPage p){return p!=null;}
        void setWebPage(TLRPC.WebPage p){shownPreview=p.id;}
    }
    static class LocaleController {static String getString(int n){return ""+n;}}
    static class R {static class string {static int OpenUrlTitle=1,Open=2,Cancel=3,Copy=4;}}
    static class AlertDialog {
        interface Listener {void click(Object d,int w);}
        static class Builder {
            Builder(Context c,Theme.ResourcesProvider p){}
            void setTitle(String s){}
            void setView(Object o){}
            void setWidth(int n){}
            void setPositiveButton(String s,Listener l){openAction=()->l.click(null,0);}
            void setNegativeButton(String s,Listener l){cancelAction=()->{if(l!=null)l.click(null,0);};}
            void setNeutralButton(String s,Listener l){copyAction=()->l.click(null,0);}
            AlertDialog show(){classic++;return new AlertDialog();}
        }
    }
    static class app {
        static class exteraless {
            static class features {
                static class BuiltInFeatures {static boolean expressiveSettings(){return expressive;}}
            }
            static class settingslist {
                static class ExpressiveStyle {
                    int hero=123;
                    ExpressiveStyle(Theme.ResourcesProvider p){}
                    static int ink(int color){return 1;}
                    static Object shape(int color,int a,int b){return null;}
                    static TextView label(Context c,CharSequence value,int size,int color,boolean bold){
                        TextView result=new TextView(c);result.setText(value);return result;
                    }
                }
                static class ExpressiveActionSheet {
                    ExpressiveActionSheet(Context c,Theme.ResourcesProvider p,CharSequence title){}
                    void addContentView(Object v){}
                    void addCenteredChoice(String label, boolean primary,boolean textOnly,Runnable r){copyAction=r;}
                    void addConfirmationButtons(String cancel,String confirm,boolean destructive,Runnable r){cancelAction=()->{};openAction=r;}
                    void show(){sheets++;}
                }
            }
        }
    }
''' + method + r'''
    static void expect(boolean v){if(!v)throw new AssertionError();}
    static void reset(){
        expressive=true;internal=false;skip=false;confirmAll=false;safeContext=true;
        SharedConfig.appLocked=SharedConfig.isWaitingForPasscodeEnter=false;
        UserConfig.selectedAccount=0;
        opened=copied=display=shownPreview=null;opens=copies=bulletins=classic=sheets=formats=0;
        openAction=copyAction=cancelAction=null;
    }
    static void invoke(boolean ask){showOpenUrlAlert(new Context(),RAW,true,true,ask,true,0,null,new TLRPC.WebPage(),null);}
    public static void main(String[] args) {
        reset();invoke(true);
        expect(sheets==1&&classic==0&&opens==0&&copies==0&&formats==1);
        expect(DISPLAY.equals(display)&&"preview".equals(shownPreview));
        cancelAction.run();expect(opens==0&&copies==0);
        copyAction.run();expect(copies==1&&RAW.equals(copied)&&bulletins==1&&opens==0);
        openAction.run();expect(opens==1&&RAW.equals(opened));
        reset();invoke(true);UserConfig.selectedAccount=1;openAction.run();copyAction.run();expect(opens==0&&copies==0);
        reset();invoke(true);UserConfig.users[0].session=new UserConfig.AccountSession();openAction.run();expect(opens==0);
        reset();invoke(true);safeContext=false;openAction.run();expect(opens==0);
        reset();UserConfig.users[0].session.userId=0;invoke(true);openAction.run();expect(opens==1);
        UserConfig.users[0].session=new UserConfig.AccountSession();
        reset();invoke(true);SharedConfig.appLocked=true;openAction.run();expect(opens==0);
        reset();expressive=false;invoke(true);expect(classic==1&&sheets==0);openAction.run();expect(RAW.equals(opened));
        reset();internal=true;invoke(true);expect(opens==1&&sheets==0&&formats==0);
        reset();invoke(false);expect(opens==1&&sheets==0&&formats==0);
        reset();skip=true;invoke(true);expect(opens==1&&sheets==0);
        reset();internal=true;confirmAll=true;invoke(true);expect(opens==0&&sheets==1);
        reset();safeContext=false;invoke(true);expect(opens==0&&sheets==0);
    }
}
'''
    src = tmp_path / "LinkHarness.java"
    src.write_text(code)
    subprocess.run(["javac", "-d", str(tmp_path), str(src)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "LinkHarness"], check=True)
