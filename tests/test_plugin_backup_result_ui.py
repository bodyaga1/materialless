"""Exercise the actual localized backup result and confirmation callbacks."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET
from java_source import java_block

MAIN = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main"


@unittest.skipUnless(shutil.which("java"), "JDK required")
class PluginBackupResultUi(unittest.TestCase):
    def test_result_reasons_details_and_lifecycle(self):
        source = (MAIN / "java/app/exteraless/plugins/ui/PluginsActivity.java").read_text()
        methods = "\n".join(java_block(source, name) for name in (
            "private void discardPendingBackupRestore()", "private void importPluginsFromUri(",
            "private void deliverPendingBackupUi()", "private void postPendingBackupUi()",
            "private void showBackupRestoreConfirmation(", "private void finishBackupRestore(",
            "private void showBackupRestoreResult(", "private boolean canShowBackupResult()",
            "public boolean dismissDialogOnPause(", "protected void onDialogDismiss(",
            "public void onBecomeFullyVisible()", "public void prepareFragmentToSlide(",
            "public void onActivityResultFragment(", "public void onFragmentDestroy()", "public void onResume()",
            "private String backupStopText(",
            "private static String boundedBackupDetail(", "private String buildBackupRestoreReport(",
            "private void showBackupRestoreReport(",
        )).replace("org.telegram.messenger.Utilities", "Utilities")
        harness = r'''
import java.io.*;
import java.lang.ref.WeakReference;
import java.util.*;
public class PluginsActivity extends BaseFragment {
    static final int REQUEST_CODE_PICK_PLUGIN=9781, REQUEST_CODE_IMPORT_PLUGINS=9782;
    static class Activity extends Context {static final int RESULT_OK=-1;Context getApplicationContext(){return this;}}
    record Uri(int number) {}
    record Intent(Uri uri) {Uri getData(){return uri;}}
    static class Context {
        Context getContentResolver(){return this;}
        InputStream openInputStream(Uri uri){return new ByteArrayInputStream(new byte[]{(byte)uri.number});}
    }
    static class Utilities {
        static final Utilities globalQueue=new Utilities();
        Deque<Runnable> jobs=new ArrayDeque<>();
        boolean accept=true;
        boolean postRunnable(Runnable r){if(!accept)return false;jobs.add(r);return true;}
        void work(){jobs.remove().run();AndroidUtilities.drain();}
    }
    static class NotificationCenter {
        static final NotificationCenter GLOBAL=new NotificationCenter();static final int pluginsUpdated=1;
        static NotificationCenter getGlobalInstance(){return GLOBAL;}void removeObserver(Object observer,int id){}
    }
    static class PluginsController {
        static final PluginsController INSTANCE=new PluginsController();
        static PluginsController getInstance(){return INSTANCE;}
        boolean isReplacementRecoveryUnavailable(){return false;}boolean isEngineEnabled(){return false;}
        void rescanPlugins(Runnable r){r.run();}
    }
    static class PluginSinkGate {static boolean refuseFromPlugin(String action,boolean trusted){return false;}}
    static class FileLog {static void e(String s,Throwable t){}}
    static class R {
        static class string {
            static final int PluginsOperationBusy=1,PluginsImportInvalid=2,PluginsImportAll=3,PluginsImportConfirm=4,Import=5,Cancel=6,PluginsImportDone=7,
                PluginsImportResult=8,PluginsImportIncomplete=9,PluginsImportStopped=10,PluginsImportNoAttempt=11,
                PluginsImportEngineOffHold=12,PluginsImportEngineOffDetail=13,PluginsImportSafeModeHold=14,PluginsImportSafeModeDetail=15,
                PluginsImportEngineBusyHold=16,PluginsImportRecoveryHold=17,PluginsImportFailureDetails=18,PluginsImportMoreFailures=19,
                PluginsRecoveryRequired=20,MoreInfo=21,UnknownError=22,PluginsInstallCopyReport=23,TextCopied=24,OK=25,PluginsImportSourceConflictHold=26,PluginsImportSourceConflictDetail=27;
        }
        static class raw {static final int contact_check=30,error=31;}
    }
    static String getString(int resource){return "s"+resource;}
    static class LocaleController {static String formatString(int key,Object... values){return key+":"+Arrays.toString(values);}}
    static class AndroidUtilities {
        static String clipboard;static final Deque<Runnable> ui=new ArrayDeque<>();
        static void addToClipboard(String s){clipboard=s;}
        static void runOnUIThread(Runnable r){ui.add(r);}
        static void drain(){while(!ui.isEmpty())ui.remove().run();}
    }
    static class BulletinFactory {
        final PluginsActivity f;BulletinFactory(PluginsActivity f){this.f=f;}static BulletinFactory of(PluginsActivity f){return new BulletinFactory(f);}
        BulletinFactory createErrorBulletin(String text){f.title=text;return this;}
        BulletinFactory createSimpleBulletin(int icon,String text){f.icon=icon;f.title=text;f.subtitle=null;f.detailAction=null;return this;}
        BulletinFactory createSimpleBulletin(int icon,String text,String subtext,String button,Runnable action){f.icon=icon;f.title=text;f.subtitle=subtext;f.button=button;f.detailAction=action;return this;}
        BulletinFactory createCopyBulletin(String text){f.copies++;return this;}
        void show(){f.bulletins++;}
    }
    static class PluginsBackup {
        enum StopKind {NONE,SAFE_MODE,ENGINE_OFF,ENGINE_BUSY,RECOVERY,SOURCE_CONFLICT,OTHER}
        static final class Failure {final String id,reason;Failure(String id,String reason){this.id=id;this.reason=reason;}}
        static final class ImportResult {
            final int imported,total;final List<Failure> failures;final StopKind stopKind;final String stopReason;final boolean preflightBlocked;
            ImportResult(int imported,int total,List<Failure> failures,StopKind kind,String reason,boolean blocked){this.imported=imported;this.total=total;this.failures=failures;stopKind=kind;stopReason=reason;preflightBlocked=blocked;}
        }
        static class Entry{final String name;Entry(String name){this.name=name;}}
        interface ImportCallback {void onDone(ImportResult result);}
        static final Map<Integer,RestoreSession> sources=new HashMap<>();
        static RestoreSession prepareRestore(Context c,InputStream in)throws IOException{return sources.get(in.read());}
        static class RestoreSession{
            boolean claimed,closed;int claims,discards;ImportCallback callback;
            List<Entry> getEntries(){return List.of(new Entry("next backup"));}
            boolean importAll(ImportCallback cb){if(claimed||closed)return false;claimed=true;claims++;callback=cb;return true;}
            void discard(){if(!claimed&&!closed){closed=true;discards++;}}
            void finish(ImportResult result){closed=true;callback.onDone(result);}
        }
    }
    static class AlertDialog extends Dialog {
        interface Listener{void click(AlertDialog dialog,int which);}interface Dismiss{void dismissed(AlertDialog d);}
        Listener positive,neutral;Dismiss listener;String message,title;
        void press(){if(positive!=null)positive.click(this,0);dismiss();}
        void copy(){if(neutral!=null)neutral.click(this,0);}
        @Override public void dismiss(){if(showing){super.dismiss();if(listener!=null)listener.dismissed(this);}}
        static class Builder {AlertDialog d=new AlertDialog();Builder(Activity a){}Builder setTitle(String s){d.title=s;return this;}Builder setMessage(String s){d.message=s;return this;}Builder setPositiveButton(String s,Listener l){d.positive=l;return this;}Builder setNegativeButton(String s,Listener l){return this;}Builder setNeutralButton(String s,Listener l){d.neutral=l;return this;}AlertDialog create(){return d;}}
    }
    int backupImportGeneration,pendingBackupError;
    PluginsBackup.RestoreSession pendingBackupRestore;
    AlertDialog backupConfirmationDialog;
    boolean resumeBackupConfirmation;
    PluginsBackup.ImportResult pendingBackupResult;
    final Map<String,Object> pendingPluginDisables=new HashMap<>();
    static class Layout {
        boolean swipe,transition;boolean isSwipeInProgress(){return swipe;}boolean isTransitionAnimationInProgress(){return transition;}
    }
    Object listView=this;Activity activity=new Activity();AlertDialog shown;
    final Layout layout=new Layout();
    int icon,refreshes,updates,bulletins,dialogs,copies;String title,subtitle,button;Runnable detailAction;
    Activity getParentActivity(){return activity;}Layout getParentLayout(){return layout;}
    AlertDialog showDialog(AlertDialog d,AlertDialog.Dismiss callback){
        if(layout.transition||layout.swipe||inTransitionAnimation)return null;
        if(visibleDialog!=null)visibleDialog.dismiss();
        visibleDialog=shown=d;d.showing=true;dialogs++;
        d.listener=dialog->AndroidUtilities.runOnUIThread(()->{
            if(callback!=null)callback.dismissed(dialog);
            onDialogDismiss(dialog);
            if(visibleDialog==dialog)visibleDialog=null;
        });
        return d;
    }
    AlertDialog showDialog(AlertDialog d){return showDialog(d,null);}
    void refreshPlugins(){refreshes++;}void updateRows(){updates++;}
    void showWatchdogNotices(){}void installFromUri(Uri uri){throw new AssertionError("backup incorrectly handled as plugin");}
    void pick(int uri){onActivityResultFragment(REQUEST_CODE_IMPORT_PLUGINS,Activity.RESULT_OK,new Intent(new Uri(uri)));}
    // METHODS
    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    static PluginsBackup.ImportResult result(int imported,int total,PluginsBackup.StopKind kind,boolean blocked,String reason,PluginsBackup.Failure... failures){
        return new PluginsBackup.ImportResult(imported,total,List.of(failures),kind,reason,blocked);
    }
    public static void main(String[] args){
        PluginsActivity f=new PluginsActivity();
        f.finishBackupRestore(f.backupImportGeneration,result(2,2,PluginsBackup.StopKind.NONE,false,null));
        expect(f.title.equals("7:[2, 2]")&&f.subtitle==null&&f.detailAction==null&&f.dialogs==0,"ordinary successful restore UX changed");
        var held=result(0,2,PluginsBackup.StopKind.SAFE_MODE,true,"enabled replacement demo requires trial",new PluginsBackup.Failure("demo","not attempted"),new PluginsBackup.Failure("other","not attempted"));
        f.finishBackupRestore(f.backupImportGeneration,held);
        expect(f.title.equals("7:[0, 2]")&&f.subtitle.equals("s14")&&f.button.equals("s21")&&f.dialogs==0,"safe-mode hold silent or opened unsolicited modal");
        f.detailAction.run();expect(f.shown.title.equals("s8")&&f.shown.message.contains("s11")&&f.shown.message.contains("s15")&&f.shown.message.contains("enabled replacement demo requires trial")&&f.shown.message.contains("demo: not attempted"),"preflight hold details missing exact reason or truthful no-attempt");
        f.shown.copy();expect(AndroidUtilities.clipboard.contains("other: not attempted")&&f.copies==1,"copy report lost failure details");f.shown.dismiss();
        // Localized direct explains the mode, while raw technical reason stays available.
        for(var kind:new PluginsBackup.StopKind[]{PluginsBackup.StopKind.ENGINE_OFF,PluginsBackup.StopKind.ENGINE_BUSY,PluginsBackup.StopKind.RECOVERY,PluginsBackup.StopKind.SOURCE_CONFLICT,PluginsBackup.StopKind.OTHER}){
            f.finishBackupRestore(f.backupImportGeneration,result(0,1,kind,true,"specific",new PluginsBackup.Failure("id","failed")));
            String expected=switch(kind){case ENGINE_OFF->"s12";case ENGINE_BUSY->"s16";case RECOVERY->"s17";case SOURCE_CONFLICT->"s26";default->"s10";};
            expect(f.subtitle.equals(expected)&&f.detailAction!=null,"wrong mode subtitle: "+kind);
        }
        List<PluginsBackup.Failure> errors=new ArrayList<>();String longError="requires plugin required\n"+"x".repeat(5000);
        for(int i=0;i<9;i++)errors.add(new PluginsBackup.Failure("p"+i,longError));
        var partial=new PluginsBackup.ImportResult(1,10,errors,PluginsBackup.StopKind.NONE,null,false);
        f.finishBackupRestore(f.backupImportGeneration,partial);expect(f.subtitle.equals("s9")&&f.icon==R.raw.error,"partial dependent failures hidden or shown as full success");
        f.detailAction.run();String displayed=f.shown.message;
        expect(displayed.contains("p0: requires plugin required ")&&displayed.contains("p7:")&&!displayed.contains("p8:")&&displayed.contains("19:[1]")&&!displayed.contains("s11")&&displayed.length()<4000,"partial report lost dependency reason, falsely said no attempts, or exceeded display bound");
        f.shown.copy();expect(AndroidUtilities.clipboard.contains("p8:")&&AndroidUtilities.clipboard.length()<12000,"copy report not expanded/bounded");f.shown.dismiss();
        AndroidUtilities.drain();
        testPausedPreparationAndResult(held);
        testSupersededAndDestroyed(held);
        testOverlayAndErrors();
    }
    static void testPausedPreparationAndResult(PluginsBackup.ImportResult held){
        PluginsActivity f=new PluginsActivity();
        var session=new PluginsBackup.RestoreSession();PluginsBackup.sources.put(1,session);
        f.pick(1); f.onPause(); f.top=false;
        Utilities.globalQueue.work();
        expect(f.dialogs==0&&session.discards==0,"paused preparation lost its selected archive or opened background UI");
        f.inTransitionAnimation=true; f.onResume(); AndroidUtilities.drain();
        expect(f.dialogs==0&&session.claims==0,"back-stack/transition opened confirmation");
        f.top=true;f.inTransitionAnimation=false;f.onBecomeFullyVisible();AndroidUtilities.drain();
        expect(f.dialogs==1&&f.pendingBackupRestore==session&&session.claims==0,"same resumed selection never confirmed");
        // Even when a confirmation is already open, backgrounding closes its
        // old window without disposing the still-unclaimed staged session.
        AlertDialog old=f.shown;
        f.onPause();expect(!old.isShowing(),"dialog stayed over a covered screen");
        f.onResume();AndroidUtilities.drain();
        expect(f.dialogs==2&&session.discards==0,"pause/resume discarded an already prepared confirmation");
        old.press();expect(session.claims==0,"retired confirmation could still authorize restore");
        f.shown.press();AndroidUtilities.drain();
        expect(session.claims==1&&session.discards==0&&f.pendingBackupRestore==null,"confirm changed session claim/dismiss");
        int refresh=f.refreshes,bulletins=f.bulletins,dialogs=f.dialogs;f.onPause();session.finish(held);
        expect(f.refreshes==refresh&&f.bulletins==bulletins,"paused completion touched foreground UI");
        f.onResume(); f.onBecomeFullyVisible();AndroidUtilities.drain();
        expect(f.bulletins==bulletins+1&&f.subtitle.equals("s14")&&f.dialogs==dialogs&&f.detailAction!=null,"same resumed fragment lost partial/error result or opened modal");
        f.onResume();AndroidUtilities.drain();
        expect(f.bulletins==bulletins+1,"completion replayed twice");
        f.detailAction.run();expect(f.shown.message.contains("enabled replacement demo"),"resumed result did not retain original details");
    }
    static void testSupersededAndDestroyed(PluginsBackup.ImportResult held){
        PluginsActivity f=new PluginsActivity();
        var stale=new PluginsBackup.RestoreSession();var latest=new PluginsBackup.RestoreSession();
        PluginsBackup.sources.put(2,stale);PluginsBackup.sources.put(3,latest);
        f.pick(2);int staleGeneration=f.backupImportGeneration;f.onPause();f.pick(3);
        Utilities.globalQueue.work(); Utilities.globalQueue.work();
        f.finishBackupRestore(staleGeneration,held);
        expect(stale.discards==1&&latest.discards==0&&f.bulletins==0&&f.dialogs==0,"superseded selection leaked or used stale UI");
        f.onResume();AndroidUtilities.drain();AlertDialog confirm=f.shown;
        expect(f.pendingBackupRestore==latest&&f.dialogs==1&&f.bulletins==0,"stale completion displaced newer confirmation");
        f.onFragmentDestroy();AndroidUtilities.drain();
        expect(latest.discards==1&&!confirm.isShowing()&&f.pendingBackupRestore==null,"destroy kept staged archive or window");
        f.finishBackupRestore(f.backupImportGeneration,held);f.onResume();AndroidUtilities.drain();
        expect(f.bulletins==0&&f.dialogs==1,"destroy replayed backup UI");
        PluginsActivity destroyedDuringWork=new PluginsActivity();
        var late=new PluginsBackup.RestoreSession(); PluginsBackup.sources.put(4,late);
        destroyedDuringWork.pick(4);destroyedDuringWork.onFragmentDestroy();
        Utilities.globalQueue.work();
        expect(late.discards==1&&destroyedDuringWork.dialogs==0,"late worker leaked after destroy");
    }
    static void testOverlayAndErrors(){
        PluginsActivity f=new PluginsActivity();
        AlertDialog other=f.showDialog(new AlertDialog());
        var session=new PluginsBackup.RestoreSession();PluginsBackup.sources.put(5,session);
        f.pick(5);Utilities.globalQueue.work();
        expect(f.shown==other&&session.discards==0,"prepared confirmation displaced another dialog");
        other.dismiss();AndroidUtilities.drain();
        expect(f.shown!=other&&f.dialogs==2,"prepared confirmation was not replayed after other prompt");
        f.shown.dismiss();AndroidUtilities.drain();
        expect(session.discards==1&&session.claims==0,"user's explicit cancellation did not discard");
        f.onPause(); f.pick(6); Utilities.globalQueue.work();
        expect(f.bulletins==0,"paused invalid archive showed a bulletin");
        f.onResume();AndroidUtilities.drain();
        expect(f.bulletins==1&&f.title.equals("s2"),"invalid archive error lost after resume");
        Utilities.globalQueue.accept=false;
        f.onPause();f.pick(7);expect(f.bulletins==1,"paused queue rejection showed a bulletin");
        f.onResume();AndroidUtilities.drain();
        expect(f.bulletins==2&&f.title.equals("s1"),"queue rejection lost after resume");
        Utilities.globalQueue.accept=true;
        var swipe=new PluginsBackup.RestoreSession();PluginsBackup.sources.put(8,swipe);
        f.layout.swipe=true;f.pick(8);Utilities.globalQueue.work();
        int dialogs=f.dialogs;
        expect(f.pendingBackupRestore==swipe&&swipe.discards==0,"swipe discarded pending confirmation");
        f.prepareFragmentToSlide(true,false);f.layout.swipe=false;AndroidUtilities.drain();
        expect(f.dialogs==dialogs+1&&f.shown.isShowing(),"canceled swipe permanently withheld confirmation");
        f.shown.dismiss();AndroidUtilities.drain();
    }
}
class Dialog {
    boolean showing;
    public boolean isShowing(){return showing;}
    public void dismiss(){showing=false;}
}
class BaseFragment {
    boolean paused,isFinished,top=true,inTransitionAnimation;
    Object fragmentView=this;
    Dialog visibleDialog;
    public boolean isPaused(){return paused;}public boolean isLastFragment(){return top;}
    public Dialog getVisibleDialog(){return visibleDialog;}
    public boolean dismissDialogOnPause(Dialog d){return true;}
    protected void onDialogDismiss(Dialog d){}
    public void onBecomeFullyVisible(){}
    public void prepareFragmentToSlide(boolean topFragment,boolean beginSlide){}
    public void onPause(){
        paused=true;
        if(visibleDialog!=null&&visibleDialog.isShowing()&&dismissDialogOnPause(visibleDialog)){
            visibleDialog.dismiss();visibleDialog=null;
        }
    }
    public void onResume(){paused=false;}
    public void onFragmentDestroy(){isFinished=true;}
}
'''.replace("// METHODS", methods)
        with tempfile.TemporaryDirectory() as work:
            path = Path(work) / "PluginsActivity.java"
            path.write_text(harness, encoding="utf-8")
            subprocess.run(["java", "-ea", str(path)], check=True, timeout=30)

    def test_result_strings_are_present_and_actionable_in_both_locales(self):
        keys = ("PluginsImportResult", "PluginsImportIncomplete", "PluginsImportStopped", "PluginsImportNoAttempt",
                "PluginsImportEngineOffHold", "PluginsImportEngineOffDetail", "PluginsImportSafeModeHold", "PluginsImportSafeModeDetail",
                "PluginsImportEngineBusyHold", "PluginsImportRecoveryHold", "PluginsImportSourceConflictHold", "PluginsImportSourceConflictDetail", "PluginsImportFailureDetails", "PluginsImportMoreFailures")
        values = {}
        for locale in ("values", "values-ru-rRU"):
            doc = ET.parse(MAIN / f"res/{locale}/strings_oe_plugins.xml").getroot()
            for key in keys:
                matches = [item.text for item in doc.findall(f"string[@name='{key}']")]
                self.assertEqual(len(matches), 1, (locale, key))
                self.assertTrue(matches[0].strip(), (locale, key))
                values[locale, key] = matches[0]
            self.assertIn("%1$d", values[locale, "PluginsImportMoreFailures"])
        self.assertIn("Turn on", values["values", "PluginsImportEngineOffDetail"])
        self.assertIn("Exit Safe Mode", values["values", "PluginsImportSafeModeDetail"])
        self.assertIn("Включите движок", values["values-ru-rRU", "PluginsImportEngineOffDetail"])
        self.assertIn("Выйдите из безопасного режима", values["values-ru-rRU", "PluginsImportSafeModeDetail"])
        for key in ("PluginsImportEngineOffDetail", "PluginsImportSafeModeDetail"):
            self.assertIn("load test", values["values", key])
            self.assertIn("safely unloaded", values["values", key])
            self.assertIn("пробной загрузки", values["values-ru-rRU", key])
            self.assertIn("безопасно выгрузить", values["values-ru-rRU", key])
