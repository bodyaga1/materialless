"""Execute the warning buttons and terminal disable feedback against the production methods."""

import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path
from xml.etree import ElementTree

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"


class PluginDisableWatchdogUi(unittest.TestCase):
    @unittest.skipUnless(shutil.which("java"), "JDK required")
    def test_watchdog_disable_uses_terminal_result_and_weak_view_scope(self):
        watchdog = (MAIN / "java/app/exteraless/plugins/PluginsWatchdog.java").read_text(encoding="utf-8")
        signatures = (
            "public void showSlowingDownAlert(", "public void showNotRespondingAlert(",
            "private void requestDisableFromWarning(", "private static void showDisableFeedback(",
            "public void forceDisablePlugin(",
        )
        harness = r"""
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

class PluginsWatchdog {
    static class Activity {
        boolean finishing, destroyed;
        boolean isFinishing(){return finishing;}
        boolean isDestroyed(){return destroyed;}
    }
    static class BaseFragment {
        final Activity activity;
        boolean isFinished, paused;
        final List<String> messages = new ArrayList<>();
        BaseFragment(Activity activity){this.activity=activity;}
        boolean isPaused(){return paused;}
        Activity getParentActivity(){return activity;}
    }
    static class LaunchActivity {
        static BaseFragment fragment;
        static BaseFragment getSafeLastFragment(){return fragment;}
    }
    static class AndroidUtilities {
        static final List<Runnable> delayed = new ArrayList<>();
        static void runOnUIThread(Runnable task){task.run();}
        static void runOnUIThread(Runnable task,long delay){delayed.add(task);}
        static void drain(){for(Runnable task:new ArrayList<>(delayed))task.run();delayed.clear();}
    }
    static class PluginsController {
        static final PluginsController INSTANCE=new PluginsController();
        static PluginsController getInstance(){return INSTANCE;}
        boolean isDeveloperMode(){return false;}
        record Request(String id,Consumer<String> completion){}
        final List<Request> requests=new ArrayList<>();
        void setPluginEnabled(String id,boolean enabled,Consumer<String> callback){
            expect(!enabled,"warning requested enable");
            expect(callback!=null,"disable has no terminal feedback");
            requests.add(new Request(id,callback));
        }
        void finish(int index,boolean ok){
            Request request=requests.get(index);
            request.completion().accept(ok?null:request.id());
        }
    }
    static class R {
        static class raw {static final int chats_infotip=1;}
        static class string {
            static final int PluginSlowingDownTitle=1, PluginSlowingDownMessage=2,
                PluginNotRespondingTitle=3, PluginNotRespondingMessage=4,
                PluginDisable=5, PluginWatchdogMute=6, Cancel=7,
                PluginDisableFailed=8, PluginDisablePending=9;
        }
    }
    static class LocaleController {
        static String getString(int key){return ""+key;}
        static String formatString(int key,Object... values){return key+":"+values[0];}
    }
    static class BulletinFactory {
        final BaseFragment fragment; String message;
        BulletinFactory(BaseFragment fragment){this.fragment=fragment;}
        static BulletinFactory of(BaseFragment fragment){return new BulletinFactory(fragment);}
        static boolean canShowBulletin(BaseFragment fragment){return fragment!=null;}
        BulletinFactory createErrorBulletin(String text){message="error:"+text;return this;}
        BulletinFactory createSimpleBulletin(int icon,String text){message=text;return this;}
        void show(){fragment.messages.add(message);}
    }
    static class FileLog {
        static final List<String> warnings=new ArrayList<>(), errors=new ArrayList<>(), debug=new ArrayList<>();
        static void w(String message){warnings.add(message);}
        static void e(String message,Throwable throwable){errors.add(message);}
        static void d(String message){debug.add(message);}
    }
    static class AlertDialog {
        interface Click { void accept(AlertDialog dialog,int which); }
        static Click positive;
        static class Builder {
            Builder(Activity activity){}
            Builder setTitle(String value){return this;}
            Builder setMessage(String value){return this;}
            Builder setPositiveButton(String text, Click click){positive=click;return this;}
            Builder setNegativeButton(String text, Click click){return this;}
            Builder setNeutralButton(String text, Click click){return this;}
            void show(){}
        }
        static void disable(){positive.accept(new AlertDialog(),0);}
    }
    static class PluginReplacementState {
        static boolean fail;
        static int attempts;
        static void recordForcedDisable(Object preferences,String id) throws java.io.IOException {
            attempts++;
            if(fail)throw new java.io.IOException("storage temporarily unavailable");
        }
    }
    final Object preferences = new Object();
    int cleared,restarted;
    boolean isWarningMuted(String id){return false;}
    String displayNameOf(String id){return "plugin "+id;}
    void muteFromDialog(String id,String displayName){}
    void clearMarkerNow(){cleared++;}
    void restartApp(Activity activity){restarted++;}
    // METHODS

    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    static String pending(String id){return R.string.PluginDisablePending+":"+id;}
    static String failure(String id){return "error:"+R.string.PluginDisableFailed+":"+id;}
    public static void main(String[] args) {
        Activity a=new Activity();
        BaseFragment f=new BaseFragment(a);LaunchActivity.fragment=f;
        PluginsWatchdog w=new PluginsWatchdog();PluginsController c=PluginsController.INSTANCE;
        w.showSlowingDownAlert("demo",a,600);
        AlertDialog.disable();
        expect(c.requests.size()==1&&"demo".equals(c.requests.get(0).id()),"warning button not routed to host disable");
        expect(f.messages.isEmpty()&&FileLog.debug.isEmpty(),"claimed completion before terminal callback");
        AndroidUtilities.drain();
        expect(f.messages.equals(List.of(pending("demo"))),"pending feedback absent");
        c.finish(0,true);
        expect(f.messages.size()==1&&FileLog.debug.size()==1,"success should be quiet and recorded");

        w.showSlowingDownAlert("failed",a,600);AlertDialog.disable();
        c.finish(1,false);
        AndroidUtilities.drain();
        expect(f.messages.equals(List.of(pending("demo"),failure("failed"))),"failure or stale delayed message missing");
        expect(FileLog.warnings.size()==1,"terminal failure was not recorded");

        w.showSlowingDownAlert("later",a,600);AlertDialog.disable();
        f.paused=true;AndroidUtilities.drain();c.finish(2,false);
        expect(f.messages.size()==2&&FileLog.warnings.size()==2,"paused fragment received a result or failure was lost");
        f.paused=false;
        w.showSlowingDownAlert("moved",a,600);AlertDialog.disable();
        BaseFragment other=new BaseFragment(new Activity());LaunchActivity.fragment=other;
        AndroidUtilities.drain();c.finish(3,false);
        expect(f.messages.size()==2&&other.messages.isEmpty()&&FileLog.warnings.size()==3,"wrong activity received result");
        LaunchActivity.fragment=f;

        // Frozen callback emergency flow does not wait on a worker that may
        // never return. It restarts only after the disable marker is recorded.
        PluginReplacementState.fail=true;
        w.showNotRespondingAlert("frozen",a);AlertDialog.disable();
        expect(w.cleared==0&&w.restarted==0&&FileLog.errors.size()==1&&
               f.messages.get(f.messages.size()-1).equals(failure("frozen")),
               "failed force-disable unexpectedly restarted or hid failure");
        PluginReplacementState.fail=false;
        int previous=f.messages.size();
        w.showNotRespondingAlert("frozen",a);AlertDialog.disable();
        expect(w.cleared==1&&w.restarted==1&&f.messages.size()==previous,
               "durable emergency disable no longer restarts quietly");

        System.out.println("Watchdog disable UI PASS");
    }
}
"""
        harness = harness.replace("// METHODS", "\n".join(java_block(watchdog, signature) for signature in signatures))
        with tempfile.TemporaryDirectory() as tmp:
            source = Path(tmp) / "PluginsWatchdog.java"
            source.write_text(harness, encoding="utf-8")
            subprocess.run(["java", str(source)], check=True, timeout=30)

    def test_pending_failure_resources_are_localized_and_actionable(self):
        for directory, waiting, failure, retry, restart in (
            ("values", "Disable requested", "Could not finish", "Try again", "restart"),
            ("values-ru-rRU", "Запрошено отключение", "Не удалось завершить", "Повторите", "перезапустите"),
        ):
            strings = {item.attrib.get("name"): item.text for item in ElementTree.parse(
                MAIN / "res" / directory / "strings_oe_plugins.xml").getroot()}
            self.assertIn(waiting, strings["PluginDisablePending"])
            self.assertIn(failure, strings["PluginDisableFailed"])
            self.assertIn(retry, strings["PluginDisableFailed"])
            self.assertIn(restart, strings["PluginDisableFailed"])
            self.assertIn(restart, strings["PluginDisablePending"])
            for key in ("PluginDisablePending", "PluginDisableFailed", "PluginEnableFailed"):
                self.assertEqual(strings[key].count("%1$s"), 1)
