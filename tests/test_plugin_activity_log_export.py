"""Exercise the journal export's real file and deferred UI behavior."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block

MAIN = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/plugins/ui"


@unittest.skipUnless(shutil.which("java"), "JDK required")
class PluginActivityLogExport(unittest.TestCase):
    def run_scenario(self, scenario):
        source = (MAIN / "PluginActivityLogActivity.java").read_text()
        methods = java_block(source, "private void exportJournal()")
        for full, simple in (
            ("android.app.Activity", "Activity"), ("org.telegram.messenger.Utilities", "Utilities"),
            ("org.telegram.messenger.FileLog", "FileLog"), ("tw.nekomimi.nekogram.utils.ShareUtil", "ShareUtil"),
            ("new Date()", "new Date(0)"),  # Deterministic simultaneous exports.
        ):
            methods = methods.replace(full, simple)
        harness = r'''
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
class ExportProbe {
    static class Activity {boolean finishing,destroyed;boolean isFinishing(){return finishing;}boolean isDestroyed(){return destroyed;}}
    static class PluginAuditJournal {
        record Entry(String detail) {}
        static final List<Entry> contents=new ArrayList<>();
        static List<Entry> merged(String id){return new ArrayList<>(contents);}
    }
    record EntryKey(PluginAuditJournal.Entry entry) {}
    CharSequence fullDetail(EntryKey key){return key.entry.detail;}
    CharSequence fullDetail(PluginAuditJournal.Entry entry){return entry.detail;}
    static class Plugin {String getDisplayName(){return "Demo";}}
    static class PluginsController {static PluginsController getInstance(){return new PluginsController();}Plugin getPlugin(String id){return new Plugin();}}
    static class AndroidUtilities {
        static File dir; static final Deque<Runnable> jobs=new ArrayDeque<>();
        static File getLogsDir(){return dir;}
        static void runOnUIThread(Runnable r){jobs.add(r);}static void drain(){while(!jobs.isEmpty())jobs.remove().run();}
    }
    static class Utilities {
        static final Utilities globalQueue=new Utilities();final Deque<Runnable> jobs=new ArrayDeque<>();
        boolean postRunnable(Runnable r){jobs.add(r);return true;}void work(){jobs.remove().run();}
    }
    static class FileLog {static void e(Throwable error){}}
    static class ShareUtil {
        static boolean fail;static final List<File> shared=new ArrayList<>();
        static void shareFile(Activity activity,File file){if(fail)throw new IllegalArgumentException("provider failure");shared.add(file);}
    }
    static class R {static class string {static final int ErrorOccurred=1;}}
    static String getString(int resource){return "error";}
    static class BulletinFactory {
        ExportProbe owner;BulletinFactory(ExportProbe owner){this.owner=owner;}static BulletinFactory of(ExportProbe f){return new BulletinFactory(f);}
        BulletinFactory createErrorBulletin(String text){return this;}void show(){owner.errors++;}
    }
    final String pluginId="demo"; Activity activity=new Activity();boolean isFinished,paused,finishing,top=true;int errors;
    Activity getParentActivity(){return activity;}boolean isPaused(){return paused;}boolean isFinishing(){return finishing;}boolean isLastFragment(){return top;}
    // METHODS
    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    static void event(String detail){PluginAuditJournal.contents.clear();PluginAuditJournal.contents.add(new PluginAuditJournal.Entry(detail));}
    static void finishPending(){AndroidUtilities.drain();while(!Utilities.globalQueue.jobs.isEmpty())Utilities.globalQueue.work();}
    static int files(){String[] names=AndroidUtilities.dir.list();return names==null?0:names.length;}
    static void unique() throws Exception {
        var f=new ExportProbe();event("first contents");f.exportJournal();event("second contents");f.exportJournal();
        Utilities.globalQueue.work();Utilities.globalQueue.work();finishPending();
        var shared=ShareUtil.shared;expect(shared.size()==2,"successful exports did not open share");
        expect(!shared.get(0).equals(shared.get(1)),"two exports reused one filename");
        expect(Files.readString(shared.get(0).toPath()).contains("first contents")&&Files.readString(shared.get(1).toPath()).contains("second contents"),"one export overwrote the other's snapshot");
    }
    static void retired(){
        var f=new ExportProbe();event("one");f.exportJournal();Utilities.globalQueue.work();f.isFinished=true;finishPending();
        expect(ShareUtil.shared.isEmpty()&&files()==0,"retired screen exported a file or kept an unshared file");
        f=new ExportProbe();f.exportJournal();Utilities.globalQueue.work();f.paused=true;f.top=false;finishPending();
        expect(ShareUtil.shared.isEmpty()&&files()==0,"covered screen opened a share or kept a file");
        f=new ExportProbe();f.exportJournal();Utilities.globalQueue.work();f.activity=new Activity();finishPending();
        expect(ShareUtil.shared.isEmpty()&&files()==0,"old Activity received an export");
    }
    static void unavailable(){
        var f=new ExportProbe();event("report");f.exportJournal();Utilities.globalQueue.work();ShareUtil.fail=true;finishPending();
        expect(f.errors==1&&files()==0&&ShareUtil.shared.isEmpty(),"failed share threw or left an unshared file");
    }
    public static void main(String[] args) throws Exception {
        AndroidUtilities.dir=new File(args[1]);
        switch(args[0]){case "unique" -> unique();case "retired" -> retired();case "unavailable" -> unavailable();}
    }
}
'''
        with tempfile.TemporaryDirectory() as tmp:
            java = Path(tmp) / "ExportProbe.java"
            java.write_text(harness.replace("// METHODS", methods))
            output = Path(tmp) / "exports"
            output.mkdir()
            result = subprocess.run(["java", str(java), scenario, str(output)], text=True, capture_output=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_simultaneous_exports_keep_unique_snapshots(self):
        self.run_scenario("unique")

    def test_retired_or_replaced_screen_does_not_share_late(self):
        self.run_scenario("retired")

    def test_share_provider_failure_is_reported_and_cleans_file(self):
        self.run_scenario("unavailable")


if __name__ == "__main__":
    unittest.main()
