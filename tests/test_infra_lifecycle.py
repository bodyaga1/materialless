"""Lifecycle and persistence checks for reports, using production Java blocks."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"

def test_crash_report_waits_for_explicit_acceptance(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    log = (JAVA / "app/exteraless/crash/CrashLog.java").read_text()
    dialog = (JAVA / "app/exteraless/crash/CrashReportDialog.java").read_text()
    log_blocks = "\n".join(java_block(log, key) for key in (
        "public static synchronized String peek(",
        "public static synchronized boolean cacheNativeReport(",
        "public static synchronized void acknowledge(",
        "private static String read(",
        "private static void write(",
    ))
    dialog_blocks = "\n".join(java_block(dialog, key) for key in (
        "public static void showIfPending(",
        "private static boolean valid(",
        "private static void scheduleShow(",
        "private static void accept(",
    ))
    source = r'''
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
public class CrashLifecycleTest {
    static File dir;
    static class Context {}
    static class ApplicationLoader {static Context applicationContext = new Context();}
    static class NativeExitCollector {
        static String collect(Context c, boolean hasJavaCrash) {return null;}
    }
    static class CrashLog {
        static final int MAX_LENGTH=64*1024;
        static File file(Context context){return new File(dir,"last_crash.txt");}
        // LOG_BLOCKS
    }
    static class Activity {
        boolean finishing, destroyed;
        boolean isFinishing(){return finishing;}
        boolean isDestroyed(){return destroyed;}
    }
    static class LaunchActivity extends Activity {
        static LaunchActivity instance;
    }
    static class FileLog {static void e(Throwable t){} }
    static class TextUtils {static boolean isEmpty(String s){return s==null||s.isEmpty();}}
    static class Queue {
        ArrayDeque<Runnable> tasks=new ArrayDeque<>();
        void postRunnable(Runnable r){tasks.add(r);}
        void run(){tasks.removeFirst().run();}
    }
    static class Utilities {static Queue globalQueue=new Queue();}
    static class AndroidUtilities {
        static Queue queue=new Queue();
        static void runOnUIThread(Runnable r){queue.postRunnable(r);}
        static void runOnUIThread(Runnable r,long delay){queue.postRunnable(r);}
    }
    static class Dialog {
        static boolean shown, checked;
        static String pendingReport, actual;
        static void show(Activity a,String report){actual=report;}
        // DIALOG_BLOCKS
    }
    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    public static void main(String[] args) throws Exception {
        dir=Files.createTempDirectory("crash-lifecycle-").toFile();
        File file=CrashLog.file(ApplicationLoader.applicationContext);
        try {
            expect(CrashLog.cacheNativeReport("report one"),"native report persisted");
            expect("report one".equals(CrashLog.peek()),"peek sees report");
            expect(file.exists(),"reading should not consume report");
            Activity first=new Activity();
            Dialog.showIfPending(first);
            first.destroyed=true;
            Utilities.globalQueue.run();
            AndroidUtilities.queue.run();
            expect(Dialog.actual==null && "report one".equals(Dialog.pendingReport),"must retain pending report on destroyed host");
            expect(file.exists(),"disk report kept");
            LaunchActivity second=new LaunchActivity();
            LaunchActivity.instance=second;
            Dialog.showIfPending(second);
            AndroidUtilities.queue.run();
            expect("report one".equals(Dialog.actual),"recreated activity can show report");
            expect(file.exists(),"display alone does not consume");
            // A new crash can arrive before acceptance. Acknowledge must not delete it.
            CrashLog.write(file,"report two");
            Dialog.accept("report one");
            Utilities.globalQueue.run();
            expect("report two".equals(CrashLog.peek()),"newer report survives acceptance of old one");
            CrashLog.acknowledge("report two");
            expect(!file.exists(),"explicit acceptance deletes exact report");
        } finally {file.delete();dir.delete();}
    }
}
'''.replace("// LOG_BLOCKS", log_blocks).replace("// DIALOG_BLOCKS", dialog_blocks)
    fixture = tmp_path / "CrashLifecycleTest.java"
    fixture.write_text(source)
    subprocess.run([javac, "-d", str(tmp_path), str(fixture)], check=True, timeout=30)
    subprocess.run([java, "-ea", "-cp", str(tmp_path), "CrashLifecycleTest"], check=True, timeout=30)


def test_native_cursor_moves_after_cache_and_images_do_not_keep_failed_waiters():
    native = (ROOT / "TMessagesProj/src/main/kotlin/app/exteraless/crash/NativeExitCollector.kt").read_text()
    assert "if (CrashLog.cacheNativeReport(bounded))" in native
    assert native.index("if (CrashLog.cacheNativeReport(bounded))") < native.rindex("putLong(KEY_LAST_EXIT, exit.timestamp)")
    provider = (JAVA / "org/telegram/messenger/NotificationImageProvider.java").read_text()
    assert "getActivatedAccountsCount()" not in provider
    assert provider.count("i < UserConfig.MAX_ACCOUNT_COUNT") == 2
    assert "fileStartTimes" not in provider and "waitingForFiles" not in provider
    assert "SystemClock.elapsedRealtime() + 3000" in provider
    assert "sync.wait(Math.min(remaining, 250))" in provider
