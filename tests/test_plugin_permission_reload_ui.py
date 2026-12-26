"""Exercise actual permission/reload feedback with an independently delayed controller callback."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from xml.etree import ElementTree

from java_source import java_block

MAIN = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main"
PLUGINS = MAIN / "java/app/exteraless/plugins"


@unittest.skipUnless(shutil.which("java"), "JDK required")
class PluginPermissionReloadUi(unittest.TestCase):
    def test_terminal_feedback_and_lifecycle(self):
        activity = (PLUGINS / "ui/PluginPermissionsActivity.java").read_text()
        notice = (PLUGINS / "PluginDenialNotice.java").read_text()
        manager = (PLUGINS / "ui/PluginsActivity.java").read_text()
        permission_methods = "\n".join(java_block(activity, signature) for signature in (
            "public static void showPermissionReloadPending(", "public static void showReloadFeedback(",
            "private void applyNow()",
        ))
        denial_method = java_block(notice, "private static void restartGrantedPlugin(")
        manager_method = java_block(manager, "private void requestPluginReload(")
        harness = r'''
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.function.Consumer;

public class PermissionReloadUiTest {
    static class R {
        static class raw { static final int info = 1; }
        static class string {
            static final int PluginPermissionsReloadPending=1, PluginPermissionsApplied=2, PluginPermissionsEnableFirst=3,
                PluginReloadDisabled=4, PluginPermissionsReloadBlocked=5, PluginReloadBlocked=6,
                PluginPermissionsGone=7, PluginPermissionsReloadFailed=8, PluginReloadFailed=9;
        }
    }
    static String getString(int resource) { return "msg:" + resource; }
    static class BaseFragment {
        boolean isFinished, paused; Object context=new Object();
        final List<String> messages=new ArrayList<>();
        boolean isPaused(){return paused;}
        Object getContext(){return context;}
    }
    static class BulletinFactory {
        final BaseFragment fragment; String message;
        BulletinFactory(BaseFragment f){fragment=f;}
        static BulletinFactory of(BaseFragment f){return new BulletinFactory(f);}
        BulletinFactory createSimpleBulletin(int icon,String text){message=text;return this;}
        BulletinFactory createErrorBulletin(String text){message="error:"+text;return this;}
        void show(){fragment.messages.add(message);}
    }
    static class Plugin { boolean enabled=true, loaded=false; }
    static class Adapter { int updates; void update(boolean animated){updates++;} }
    static class ListView { Adapter adapter=new Adapter(); }
    static class PluginsController {
        static final PluginsController INSTANCE=new PluginsController();
        static PluginsController getInstance(){return INSTANCE;}
        enum ReloadResult { RELOADED, DISABLED, MODE_BLOCKED, FAILED, NOT_FOUND }
        record Request(String id,Consumer<ReloadResult> callback){}
        final List<Request> pending=new ArrayList<>();
        Plugin installed=new Plugin();
        Plugin getPlugin(String id){return installed;}
        void reloadPluginWithResult(String id,Consumer<ReloadResult> callback){pending.add(new Request(id,callback));}
        void finish(int index,ReloadResult r){pending.get(index).callback.accept(r);}
    }
    static class PluginPermissionsActivity extends BaseFragment {
        final String pluginId="demo"; long permissionApplyGeneration; ListView listView=new ListView();
        // PERMISSION METHODS
    }
    static class PluginDenialNotice {
        // DENIAL METHOD
    }
    static class PluginsActivity extends BaseFragment {
        int refreshes,rows;
        void refreshPlugins(){refreshes++;}
        void updateRows(){rows++;}
        // MANAGER METHOD
    }
    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    static String last(BaseFragment f){return f.messages.get(f.messages.size()-1);}
    static void assertLast(BaseFragment f,int id,boolean error){
        expect(last(f).equals((error?"error:":"")+getString(id)),"wrong feedback: "+f.messages);
    }
    public static void main(String[] args){
        PluginsController c=PluginsController.INSTANCE;
        PluginPermissionsActivity a=new PluginPermissionsActivity();
        // The plugin failed to load previously but is still enabled. An enabled
        // plugin must be queued regardless of its loaded flag; a deferred engine
        // result does not imply the old hook was actually removed or restarted.
        a.applyNow();expect(c.pending.size()==1&&c.pending.get(0).id.equals("demo"),"enabled failed plugin not queued");
        assertLast(a,R.string.PluginPermissionsReloadPending,false);
        expect(!a.messages.contains(getString(R.string.PluginPermissionsApplied)),"optimistic restart success while deferred");
        // Coalesced or delayed old result must not announce success over a newer edit.
        a.applyNow();expect(c.pending.size()==2,"second edit not requested");int prev=a.messages.size();
        c.finish(0,PluginsController.ReloadResult.RELOADED);
        expect(a.messages.size()==prev,"stale older callback announced success");
        c.finish(1,PluginsController.ReloadResult.FAILED);
        assertLast(a,R.string.PluginPermissionsReloadFailed,true);
        expect(a.listView.adapter.updates==1,"latest completed load error not reflected in rows");
        a.applyNow();c.finish(2,PluginsController.ReloadResult.RELOADED);assertLast(a,R.string.PluginPermissionsApplied,false);
        a.applyNow();c.finish(3,PluginsController.ReloadResult.MODE_BLOCKED);assertLast(a,R.string.PluginPermissionsReloadBlocked,false);
        a.applyNow();c.finish(4,PluginsController.ReloadResult.DISABLED);assertLast(a,R.string.PluginPermissionsEnableFirst,false);
        a.applyNow();c.finish(5,PluginsController.ReloadResult.NOT_FOUND);assertLast(a,R.string.PluginPermissionsGone,true);
        // Disabled plugin takes no reload; actually absent plugin isn't claimed restarted.
        c.installed.enabled=false;int count=c.pending.size();a.applyNow();
        expect(c.pending.size()==count,"disabled plugin unnecessarily queued");assertLast(a,R.string.PluginPermissionsEnableFirst,false);
        c.installed=null;a.applyNow();expect(c.pending.size()==count,"missing plugin queued");assertLast(a,R.string.PluginPermissionsGone,true);
        c.installed=new Plugin();
        a.applyNow();prev=a.messages.size();int updates=a.listView.adapter.updates;a.paused=true;
        c.finish(count,PluginsController.ReloadResult.RELOADED);
        expect(a.messages.size()==prev&&a.listView.adapter.updates==updates,"paused fragment mutated on terminal result");
        a.paused=false;a.applyNow();prev=a.messages.size();a.isFinished=true;
        c.finish(count+1,PluginsController.ReloadResult.FAILED);expect(a.messages.size()==prev,"destroyed fragment notified");

        // The old permission-denial toast's restart button is a real async
        // request, not a synchronous best-effort call on the UI thread.
        BaseFragment denial=new BaseFragment();int idx=c.pending.size();
        PluginDenialNotice.restartGrantedPlugin(denial,"granted");expect(c.pending.size()==idx+1&&c.pending.get(idx).id.equals("granted"),"denial restart not queued");
        assertLast(denial,R.string.PluginPermissionsReloadPending,false);c.finish(idx,PluginsController.ReloadResult.FAILED);
        assertLast(denial,R.string.PluginPermissionsReloadFailed,true);
        idx=c.pending.size();PluginDenialNotice.restartGrantedPlugin(denial,"granted");prev=denial.messages.size();denial.isFinished=true;
        c.finish(idx,PluginsController.ReloadResult.RELOADED);expect(denial.messages.size()==prev,"destroyed denial fragment notified");
        idx=c.pending.size();PluginDenialNotice.restartGrantedPlugin(denial,"granted");expect(c.pending.size()==idx,"destroyed denial action queued");

        // Developer reload reports a real failure honestly without pretending
        // permissions were edited; successful reload retains existing quiet UX.
        PluginsActivity manager=new PluginsActivity();idx=c.pending.size();
        manager.requestPluginReload("dev");expect(c.pending.size()==idx+1,"developer reload not queued");
        c.finish(idx,PluginsController.ReloadResult.FAILED);expect(manager.refreshes==1&&manager.rows==1,"failed reload rows not refreshed");
        assertLast(manager,R.string.PluginReloadFailed,true);
        idx=c.pending.size();manager.requestPluginReload("dev");prev=manager.messages.size();c.finish(idx,PluginsController.ReloadResult.RELOADED);
        expect(manager.refreshes==2&&manager.rows==2&&manager.messages.size()==prev,"manual success claimed permission edit");
        idx=c.pending.size();manager.requestPluginReload("dev");manager.paused=true;c.finish(idx,PluginsController.ReloadResult.MODE_BLOCKED);
        expect(manager.refreshes==2&&manager.rows==2&&manager.messages.size()==prev,"paused manager mutated");
        System.out.println("Permission reload UI PASS");
    }
}
'''
        harness = harness.replace("// PERMISSION METHODS", permission_methods).replace("// DENIAL METHOD", denial_method).replace("// MANAGER METHOD", manager_method)
        with tempfile.TemporaryDirectory() as tmp:
            source = Path(tmp) / "PermissionReloadUiTest.java"
            source.write_text(harness, encoding="utf-8")
            subprocess.run(["java", str(source)], check=True, timeout=30)

    def test_saved_restart_feedback_localization(self):
        keys = ("PluginPermissionsReloadPending", "PluginPermissionsReloadBlocked", "PluginPermissionsReloadFailed",
                "PluginReloadDisabled", "PluginReloadBlocked", "PluginReloadFailed")
        for directory, saved, failure in (("values", "Permissions saved", "failed to restart"),
                                          ("values-ru-rRU", "Разрешения сохранены", "не удалось перезапустить")):
            strings = {item.attrib.get("name"): item.text for item in ElementTree.parse(
                MAIN / "res" / directory / "strings_oe_plugins.xml").getroot()}
            for key in keys:
                self.assertTrue(strings[key])
            for key in keys[:3]:
                self.assertIn(saved, strings[key])
            self.assertIn(failure, strings["PluginPermissionsReloadFailed"])
            self.assertNotIn(saved, strings["PluginReloadFailed"])
