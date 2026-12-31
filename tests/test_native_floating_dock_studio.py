"""Native Studio entry points and regression checks, without launching Python."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java/app/exteraless'
STUDIO = JAVA / 'appearance/FloatingDockStudio.java'
SETTINGS = JAVA / 'settings/FloatingDockSettingsActivity.java'


class TestNativeFloatingDockStudio(unittest.TestCase):
    def test_native_entry_has_no_python_runtime(self):
        source = STUDIO.read_text()
        for forbidden in ('com.chaquo.python', 'PythonPluginsEngine', 'ensureStarted(', 'PyObject'):
            self.assertNotIn(forbidden, source)
        self.assertIn('FloatingDockSettingsActivity', source)
        self.assertFalse((ROOT / 'TMessagesProj/src/main/python/floating_dock_studio.py').exists())

    def test_entry_points_use_native_navigation_and_file_confirmation(self):
        source = STUDIO.read_text()
        self.assertIn('new FloatingDockSettingsActivity', source)
        self.assertIn('FloatingDockSettingsActivity.pageForStudioRoute(page)', source)
        self.assertIn('FloatingDockSettingsActivity.forImport(file, name)', source)
        settings = SETTINGS.read_text()
        self.assertIn('FloatingDockConfig.readDocument(in)', settings)
        self.assertIn('receiveImport(generation, doc,', settings)
        self.assertIn('linkedRow.request', settings)

    def test_native_ui_has_preview_gallery_and_staged_import(self):
        settings = SETTINGS.read_text()
        self.assertIn('NativeDockPreview', settings)
        self.assertIn('NativeDockPresets.ALL', settings)
        self.assertIn('PAGE_STYLES', settings)
        self.assertIn('setDraft(', settings)
        # Never apply from the initial import/read path: only confirmation does so.
        self.assertIn('setPositiveButton(tr("Применить", "Apply")', settings)

    def test_header_uses_current_recycler_and_numeric_draft_is_confirmed(self):
        settings = SETTINGS.read_text()
        self.assertLess(settings.index('listView = new RecyclerListView(context);'),
                        settings.index('applyStandaloneSettingsHeader(listView);'))
        self.assertIn('validNumber(', settings)
        self.assertIn('preview.setDraft(Map.of(r.key, numberValue))', settings)
        self.assertIn('showDialog(dialog, dismissed ->', settings)


if __name__ == '__main__':
    unittest.main()


def test_button_editor_uses_the_activity_that_owns_the_view(tmp_path):
    import shutil
    import subprocess
    import pytest
    from java_source import java_block

    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    method = java_block((JAVA / 'appearance/FloatingDockEditor.java').read_text(), 'private static Context activityContext(')
    code = '''class DockActivityOwnerProbe {
        static class Context { }
        static class Activity extends Context { boolean finishing, destroyed; boolean isFinishing(){return finishing;} boolean isDestroyed(){return destroyed;} }
        static class LaunchActivity extends Activity { static LaunchActivity instance; }
        static class AndroidUtilities { static Activity findActivity(Context c){ return c instanceof Activity a ? a : null; } }
        METHOD
        public static void main(String[] args) {
            LaunchActivity.instance = new LaunchActivity();
            Activity bubble = new Activity();
            if (activityContext(bubble) != bubble) throw new AssertionError("wrong activity");
            bubble.finishing = true;
            if (activityContext(bubble) != null) throw new AssertionError("finishing activity must not switch owners");
            if (activityContext(null) != null) throw new AssertionError("no activity");
        }
    }'''.replace('METHOD', method)
    source = tmp_path / 'DockActivityOwnerProbe.java'
    source.write_text(code)
    subprocess.run(['javac', '-d', str(tmp_path), str(source)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'DockActivityOwnerProbe'], check=True)


def test_native_route_dispatch_is_scoped_to_owning_activity_and_account(tmp_path):
    import shutil
    import subprocess
    import pytest
    from java_source import java_block

    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source_text = STUDIO.read_text()
    methods = '\n'.join(java_block(source_text, signature) for signature in (
        'private static BaseFragment owner(', 'private static boolean present(',
        'public static void open(Context', 'public static boolean openFile('))
    route = java_block(SETTINGS.read_text(), 'public static int pageForStudioRoute(')
    code = '''import java.io.File;
import java.util.Locale;
class DockRouteProbe {
    static int errors, editor, fallback, alerts;
    static class Context { }
    static class Activity extends Context { boolean finishing, destroyed; boolean isFinishing(){return finishing;} boolean isDestroyed(){return destroyed;} }
    static class BaseFragment {Activity activity; boolean isFinished; int account=4; FloatingDockSettingsActivity opened; boolean accept=true;
        Activity getParentActivity(){return activity;} int getCurrentAccount(){return account;} Object getResourceProvider(){return null;}
        boolean presentFragment(FloatingDockSettingsActivity target){if(!accept)return false;opened=target;return true;} }
    static class LaunchActivity {static BaseFragment current;static BaseFragment getLastFragment(){return current;}}
    static class AndroidUtilities {static Activity findActivity(Context c){return c instanceof Activity a?a:null;}}
    static class FileLog {static void e(RuntimeException e){errors++;}}
    static class FloatingDockEditor {static void show(Context c,Object rp){editor++;}}
    static class FloatingDockConfig {static String tr(String ru,String en){return en;}}
    static class AlertDialog {static class Builder {Builder(Activity a){} Builder setTitle(String s){return this;} Builder setMessage(String s){return this;} Builder setPositiveButton(String s,Object d){return this;} void show(){alerts++;}}}
    static class FloatingDockSettingsActivity {
        static final int PAGE_MAIN=0,PAGE_SIZE=1,PAGE_SEARCH=2,PAGE_COLORS=3,PAGE_BEHAVIOR=4,PAGE_LABELS=5,PAGE_STYLES=6;
        int page,account;String key;File file;
        FloatingDockSettingsActivity(int p,String k){page=p;key=k;}
        static FloatingDockSettingsActivity forImport(File f,String n){FloatingDockSettingsActivity a=new FloatingDockSettingsActivity(0,null);a.file=f;return a;}
        void setCurrentAccount(int a){account=a;}
        ROUTE
    }
    METHODS
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        Activity parent=new Activity(), wrong=new Activity();BaseFragment owner=new BaseFragment();owner.activity=parent;LaunchActivity.current=owner;
        open(parent,"spacing","bar_padding",()->fallback++);check(owner.opened.page==1&&owner.opened.key.equals("bar_padding")&&owner.opened.account==4&&fallback==0);
        open(parent,"styles",null,null);check(owner.opened.page==6);
        open(parent,"buttons",null,null);check(editor==1);
        open(wrong,"home",null,()->fallback++);check(fallback==1&&owner.opened.page==6);
        File file=new File("local.fdock");check(openFile(parent,file,"TEST.FDOCK")&&owner.opened.file==file&&owner.opened.account==4);
        check(!openFile(parent,file,"unrelated.png"));
        check(openFile(wrong,file,"test.fdock")&&alerts==1);
        parent.destroyed=true;check(!openFile(parent,file,"test.fdock"));
        open(parent,"home",null,()->fallback++);check(fallback==1);
    }
}'''.replace('ROUTE', route).replace('METHODS', methods)
    source = tmp_path / 'DockRouteProbe.java'
    source.write_text(code)
    subprocess.run(['javac', '-d', str(tmp_path), str(source)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'DockRouteProbe'], check=True)


def test_import_result_waits_for_visible_fragment_and_never_uses_stale_generation(tmp_path):
    import shutil
    import subprocess
    import pytest
    from java_source import java_block

    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source_text = SETTINGS.read_text()
    methods = '\n'.join(java_block(source_text, signature) for signature in (
        'private boolean currentFileOperation(', 'private int beginFileOperation(',
        'private void receiveImport(', 'private void showPendingImport('))
    code = '''import java.util.Map;
class PendingDockImportProbe {
    static class FloatingDockConfig {static class Document {String name;Map<String,Object> values=Map.of("width_dp",334);Document(String name){this.name=name;}}}
    int fileGeneration, shown, errors;
    boolean pendingImportError, isFinished, inTransitionAnimation, paused, accept=true;
    Object activity = new Object();
    FloatingDockConfig.Document pendingDocument;
    Object pendingFile;
    String pendingFileName,pendingDocumentName,shownName;
    Object getParentActivity(){return activity;} boolean isFinishing(){return isFinished;} boolean isPaused(){return paused;}
    String tr(String ru,String en){return en;}
    boolean applySections(Map<String,Object> values,String name){if(!accept)return false;shown++;shownName=name;return true;}
    static class AlertDialog {static class Builder {Builder(Object ctx,Object p){} Builder setTitle(String s){return this;} Builder setMessage(String s){return this;} Builder setPositiveButton(String s,Object d){return this;} AlertDialog create(){return new AlertDialog();}}}
    Object getResourceProvider(){return null;} Object showDialog(AlertDialog dialog){errors++;return dialog;}
    METHODS
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        PendingDockImportProbe p = new PendingDockImportProbe();
        int first = p.beginFileOperation();p.paused=true;p.receiveImport(first,new FloatingDockConfig.Document(""),"imported");check(p.shown==0&&p.pendingDocument!=null);
        p.paused=false;p.inTransitionAnimation=true;p.showPendingImport();check(p.shown==0);
        p.inTransitionAnimation=false;p.accept=false;p.showPendingImport();check(p.shown==0&&p.pendingDocument!=null);
        p.accept=true;p.showPendingImport();p.showPendingImport();check(p.shown==1&&p.shownName.equals("imported")&&p.pendingDocument==null);
        int newer=p.beginFileOperation();p.receiveImport(first,new FloatingDockConfig.Document("stale"),"");check(p.shown==1);
        p.paused=true;p.receiveImport(newer,null,"");check(p.errors==0);p.paused=false;p.showPendingImport();p.showPendingImport();check(p.errors==1);
        int last=p.beginFileOperation();p.isFinished=true;p.receiveImport(last,new FloatingDockConfig.Document("late"),"");check(p.shown==1);
    }
}'''.replace('METHODS', methods)
    source = tmp_path / 'PendingDockImportProbe.java'
    source.write_text(code)
    subprocess.run(['javac', '-d', str(tmp_path), str(source)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'PendingDockImportProbe'], check=True)
