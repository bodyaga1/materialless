"""Exercise production malformed-delete dialog and lifecycle-safe result handling."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block


@unittest.skipUnless(shutil.which("java"), "JDK required")
class PluginMalformedDeleteAsync(unittest.TestCase):
    def test_dialog_captures_review_queues_once_and_never_rescans_on_ui(self):
        root = Path(__file__).resolve().parents[1]
        source = (root / "TMessagesProj/src/main/java/app/exteraless/plugins/ui/PluginsActivity.java").read_text()
        methods = "\n".join(java_block(source, name) for name in (
            "private void showDeleteDialog(", "private void showDeleteConfirmation(", "private void finishDeleteResult(",
        )).replace("android.widget.TextView", "TextView").replace("android.app.Dialog", "AlertDialog").replace("org.telegram.messenger.Utilities.Callback", "Callback")
        self.assertNotIn("controller.uninstallPlugin(", methods)
        self.assertNotIn("rescanPlugins(", java_block(source, "private void refreshPlugins()"))
        self.assertNotIn("refreshPlugins(true)", source)
        harness = r'''
import java.lang.ref.WeakReference;
import java.util.*;
public class PluginsActivity {
    static class Activity {}
    static class View {}
    static class TextView extends View {void setTextColor(int color){}}
    static class Theme {static int key_text_RedBold;static int getColor(int key){return 0;}}
    static class Plugin {String id;Plugin(String id){this.id=id;}String getDisplayName(){return "display "+id;}}
    static class R {static class string {static final int PluginsMenuDelete=1,PluginsDeleteMalformedStateConfirm=2,PluginsDeleteMalformedFileConfirm=3,PluginsDeleteConfirm=4,Delete=5,Cancel=6,PluginsDeleteFailed=7,PluginsOperationBusy=8;}}
    static class LocaleController {static String formatString(int key, String... args){return key+":"+String.join("|",args);}}
    static class AlertDialog {
        static final int BUTTON_POSITIVE=1;
        interface Listener {void click(AlertDialog dialog,int which);}
        String message;Listener positive;TextView button=new TextView();boolean showing=true;
        View getButton(int which){return button;}
        boolean isShowing(){return showing;}
        void press(){positive.click(this,0);showing=false;}
        static class Builder {AlertDialog d=new AlertDialog();Builder(Activity a){}void setTitle(String s){}void setMessage(String s){d.message=s;}void setPositiveButton(String s,Listener l){d.positive=l;}void setNegativeButton(String s,Listener l){}AlertDialog create(){return d;}}
    }
    static class BulletinFactory {
        final PluginsActivity fragment;BulletinFactory(PluginsActivity f){fragment=f;}
        static BulletinFactory of(PluginsActivity a){return new BulletinFactory(a);}
        BulletinFactory createErrorBulletin(String x){fragment.lastError=x;return this;}
        void show(){fragment.errors++;}
    }
    interface Callback<T> {void run(T value);}
    static class PluginsController {
        static PluginsController INSTANCE=new PluginsController();static PluginsController getInstance(){return INSTANCE;}
        String calledId, calledDigest, calledCleanupId;boolean pending, installedPending, normalResult=true, accept=true, acceptPreview=true;
        Callback<Boolean> callback;Callback<InstalledUninstallReview> previewCallback;Runnable scanCallback;int asyncCalls,normalCalls,previewCalls,scanCalls;
        static class InstalledUninstallReview { final String id,name,digest;InstalledUninstallReview(String id){this.id=id;this.name="verified "+id;this.digest="digest:"+id;}String getDisplayName(){return name;} }
        InstalledUninstallReview reviewed,calledReview;
        boolean isMalformedPluginSource(String id){return id.endsWith(".py");}
        String getMalformedCleanupId(String id){return id.equals("first.py")?"first":null;}
        String getMalformedSourceDigest(String id){return "digest:"+id;}
        boolean isMalformedUninstallPending(String id){return pending;}
        boolean uninstallMalformedSourceAsync(String id,String cleanupId,String digest,Callback<Boolean> result){
            asyncCalls++;calledId=id;calledCleanupId=cleanupId;calledDigest=digest;
            if(!accept)return false;pending=true;callback=result;return true;
        }
        boolean isInstalledUninstallPending(String id){return installedPending;}
        boolean prepareInstalledUninstallReview(String id,Plugin row,Callback<InstalledUninstallReview> result){
            previewCalls++;calledId=id;reviewed=new InstalledUninstallReview(id);if(!acceptPreview)return false;installedPending=true;previewCallback=result;return true;
        }
        void completePreview(boolean valid){installedPending=false;Callback<InstalledUninstallReview> cb=previewCallback;previewCallback=null;cb.run(valid?reviewed:null);}
        boolean uninstallInstalledSourceAsync(InstalledUninstallReview review,Callback<Boolean> result){
            normalCalls++;calledId=review.id;calledReview=review;if(!accept)return false;installedPending=true;callback=result;return true;
        }
        boolean isEngineEnabled(){return true;}
        void rescanPlugins(Runnable done){scanCalls++;scanCallback=done;}
        void complete(boolean result){pending=false;installedPending=false;Callback<Boolean> cb=callback;callback=null;cb.run(result);}
    }
    AlertDialog current;AlertDialog getVisibleDialog(){return current;}
    Activity getParentActivity(){return new Activity();}String getString(int n){return "s"+n;}
    long deleteDialogGeneration;int dialogs,refreshed,updated,errors;String lastError;boolean isFinished,paused;
    Object fragmentView=this,listView=this;
    boolean isPaused(){return paused;}
    void showDialog(AlertDialog d){current=d;dialogs++;}void refreshPlugins(){refreshed++;}void updateRows(){updated++;}
    // METHODS
    static void expect(boolean v,String message){if(!v)throw new AssertionError(message);}
    public static void main(String[] args){
        PluginsActivity f=new PluginsActivity();PluginsController c=PluginsController.INSTANCE;
        Plugin row=new Plugin("first.py");f.showDeleteDialog(row);AlertDialog first=f.current;
        expect(first.message.equals("2:first.py|first"),"state cleanup confirmation does not name exact file and ID");
        row.id="second.py";first.press();first.press();
        expect(c.asyncCalls==1&&c.normalCalls==0&&c.calledId.equals("first.py")&&c.calledDigest.equals("digest:first.py")&&c.calledCleanupId.equals("first"),"dialog lost immutable exact review or double queued");
        expect(f.refreshed==0&&f.errors==0&&c.scanCalls==0,"submission ran result/UI refresh synchronously");
        int dialogs=f.dialogs;f.showDeleteDialog(row);
        expect(f.dialogs==dialogs&&f.lastError.equals("s8"),"duplicate pending confirmation offered");
        c.complete(false);
        expect(f.refreshed==1&&f.updated==1&&f.lastError.equals("s7")&&c.scanCalls==0,"malformed failure repeated scan or lost user result");
        f.showDeleteDialog(row);expect(f.current.message.equals("3:second.py"),"source-only confirmation did not name file");
        row.id="first.py";f.current.press();
        expect(c.calledId.equals("second.py")&&c.calledDigest.equals("digest:second.py")&&c.calledCleanupId==null,"source-only confirmation gained cleanup authority");
        f.paused=true;int refresh=f.refreshed,errors=f.errors;c.complete(false);
        expect(f.refreshed==refresh&&f.errors==errors&&c.scanCalls==0,"paused fragment received delete bulletin or refresh");
        f.paused=false;f.showDeleteDialog(row);f.current.press();f.isFinished=true;c.complete(true);
        expect(f.refreshed==refresh&&f.errors==errors,"destroyed fragment updated after worker result");
        f.isFinished=false;c.accept=false;f.showDeleteDialog(row);f.current.press();
        expect(f.refreshed==refresh+1&&f.errors==errors+1&&c.scanCalls==0,"rejected admission failed to report or rescanned");
        // Ordinary preview is queued before showing any delete consent. The
        // originating menu may still be dismissing when the worker result arrives.
        c.accept=true;row.id="normal";f.current=new AlertDialog();dialogs=f.dialogs;refresh=f.refreshed;
        f.showDeleteDialog(row);expect(c.previewCalls==1&&c.installedPending&&c.normalCalls==0&&f.dialogs==dialogs&&f.refreshed==refresh,"ordinary preview hashed/opened dialog on UI");
        f.showDeleteDialog(row);expect(c.previewCalls==1&&f.lastError.equals("s8"),"duplicate ordinary preview offered");
        c.completePreview(true);expect(f.dialogs==dialogs+1&&f.current.message.equals("4:verified normal"),"preview failed to name verified source or menu dismissal suppressed it");
        AlertDialog normal=f.current;PluginsController.InstalledUninstallReview reviewed=c.reviewed;row.id="another";
        normal.press();normal.press();expect(c.normalCalls==1&&c.calledId.equals("normal")&&c.calledReview==reviewed&&c.scanCalls==0&&f.refreshed==refresh,"ordinary confirmation lost exact authority, duplicated or ran delete inline");
        c.complete(false);expect(c.scanCalls==1&&c.scanCallback!=null&&f.refreshed==refresh+1&&f.lastError.equals("s7"),"ordinary failure lost asynchronous refresh");
        f.paused=true;refresh=f.refreshed;c.scanCallback.run();expect(f.refreshed==refresh,"paused normal rescan callback updated fragment");
        f.paused=false;row.id="normal";f.showDeleteDialog(row);c.completePreview(true);f.current.press();
        expect(c.normalCalls==2&&f.refreshed==refresh,"ordinary successful delete started UI refresh inline");
        c.complete(true);expect(c.scanCalls==1&&f.refreshed==refresh+1,"ordinary successful delete changed refresh behavior");
        // Never displace a different user dialog or show pending preview on a dead fragment.
        f.showDeleteDialog(row);dialogs=f.dialogs;AlertDialog unrelated=new AlertDialog();f.current=unrelated;
        c.completePreview(true);expect(f.dialogs==dialogs&&f.current==unrelated,"slow preview displaced unrelated modal");
        f.showDeleteDialog(row);f.paused=true;c.completePreview(true);expect(f.dialogs==dialogs,"paused fragment opened ordinary dialog");
        f.paused=false;f.showDeleteDialog(row);f.isFinished=true;c.completePreview(true);expect(f.dialogs==dialogs,"destroyed fragment opened ordinary dialog");
        f.isFinished=false;f.showDeleteDialog(row);c.completePreview(true);f.current.press();refresh=f.refreshed;errors=f.errors;f.isFinished=true;
        c.complete(false);expect(f.refreshed==refresh&&f.errors==errors&&c.scanCalls==1,"destroyed ordinary fragment received result/rescan");
    }
}
'''.replace("// METHODS", methods)
        with tempfile.TemporaryDirectory() as work:
            path = Path(work) / "PluginsActivity.java"
            path.write_text(harness, encoding="utf-8")
            subprocess.run(["java", "-ea", str(path)], check=True, timeout=30)
