"""Exercise production ETG preview lifecycle and shared local read owner against a synthetic provider.

The fake ETG core controls parse outcomes and preference write count; real codec, stream
reader and known-key/format parity have independent tests. Android effects are recorded.
"""
from pathlib import Path
import re
import shutil
import subprocess
import pytest
from test_local_restore_worker_faults import build_combined_fixture, MAIN, FIXTURE, FAKE_READER
from java_source import java_block

ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java'
ETG=JAVA/'app/exteraless/backup/EtgBackupUi.java'
ETG_FIXTURE=ROOT/'tests/settings/EtgImportLifecycleFixture.java'

@pytest.fixture(scope='module')
def etg_classes(tmp_path_factory):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    source=(MAIN/'SettingsBackupHelper.java').read_text(encoding='utf-8')
    # Keep the real URI metadata classifier; only the unrelated legacy JSON File
    # reader is synthetic for cross-format apply-gate scenarios.
    reader=(MAIN/'LocalSettingsBackupReader.java').read_text(encoding='utf-8')
    reader=re.sub(r'(?m)^(package|import) .*;\n','',reader)
    read_file="static JsonObject read(File"
    reader=reader.replace(java_block(reader,read_file),java_block(FAKE_READER,read_file))
    ui=re.sub(r'(?m)^(package|import) .*;\n','',ETG.read_text(encoding='utf-8'))
    ui=ui.replace('public final class EtgBackupUi', 'final class EtgBackupUi')
    ui=ui.replace('private EtgBackupUi() {','static String getString(int resource){return LocaleController.getString(resource);}\n    private EtgBackupUi() {',1)
    fixture=ETG_FIXTURE.read_text(encoding='utf-8')
    combined=build_combined_fixture(source,reader,fixture+ui,etg_stub_source="")
    combined=combined.replace('static Runnable confirm;','static Runnable confirm; static String confirmText; static int confirmShows;')
    combined=combined.replace('class AlertUtil {','class AlertUtil {static void showSimpleAlert(Context ctx,Throwable error){throw new AssertionError("unexpected export error");}')
    combined=combined.replace('    static void showConfirm(Context ctx,String title,int icon', '''    static void showConfirm(Context ctx,String title,String text,int icon,String button,boolean red,Runnable r){confirmText=text;AndroidUtilities.runOnUIThread(()->confirm=r);}
    static void showConfirmIf(Context ctx,String title,String text,int icon,String button,boolean red,BooleanSupplier guard,Runnable listener){
        AndroidUtilities.runOnUIThread(()->{LocalRestoreWorkerFixture.mainOnly("ETG confirmation display guard");if(!guard.getAsBoolean())return;confirmText=text;if(!guard.getAsBoolean())return;confirmShows++;confirm=()->{LocalRestoreWorkerFixture.mainOnly("ETG confirmation click guard");if(guard.getAsBoolean())listener.run();};});
    }
    static void showConfirm(Context ctx,String title,int icon''')
    combined=combined.replace('class FileLog {','class FileLog {static void e(String message){}')
    combined=combined.replace('class FileUtil {','class FileUtil {static void writeUtf8String(String text,File file){throw new AssertionError("import must not create cache");}')
    combined=combined.replace('static final int msg_photo_settings_solar=1;', 'static final int msg_photo_settings_solar=1,msg_settings=2;')
    combined=combined.replace('static class drawable {', 'static class raw {static final int contact_check=1;} static class drawable {')
    out=tmp_path_factory.mktemp('etg-import-lifecycle')
    path=out/FIXTURE.name;path.write_text(combined,encoding='utf-8')
    path_ui=out/'EtgBackupUi.java';path_ui.write_text('import java.io.*;\nimport java.util.*;\nimport java.lang.ref.*;\nimport java.util.function.*;\n'+ui,encoding='utf-8')
    path_suite=out/ETG_FIXTURE.name;path_suite.write_text(fixture,encoding='utf-8')
    subprocess.run([javac,'-encoding','UTF-8','-d',str(out),str(path),str(path_ui),str(path_suite)],check=True,timeout=30)
    return java,out

@pytest.mark.parametrize('scenario',[
    'valid','decline','legacy-compatibility','parsed-valid','parsed-stale','async-file','file-other-account','file-relog','file-hidden','file-superseded','mixed-stage','capture-failure','apply-failure','direct-thread-guard','busy-positive','busy-read','zero-applied','fresh-restart','restart-newer','restart-relog','restart-switch','restart-destroy','restart-guard','restart-paused','cancel-decode','timeout-decode','saturated-after-timeout','cancel-open','cancel-read','timeout-open','timeout-read','cancel-queued','cancel-receipt',
    'reject','null','denied','io','invalid','unknown','deadline-exact','deadline-before',
    'stale-progress-destroy','stale-receipt-destroy','stale-receipt-switch','stale-receipt-relog','stale-receipt-uid0','stale-receipt-mdc',
    'stale-receipt-hidden','stale-receipt-superseded','stale-display-destroy','stale-display-relog','stale-display-superseded',
    'stale-positive-destroy','stale-positive-switch','stale-positive-relog','stale-positive-uid0','stale-positive-mdc','stale-positive-hidden','stale-positive-paused','stale-positive-superseded',
])
def test_etg_import_lifecycle(etg_classes,tmp_path,scenario):
    java,out=etg_classes
    subprocess.run([java,'-ea','-cp',str(out),'EtgImportLifecycleFixture',scenario],cwd=tmp_path,check=True,timeout=15)
    assert list(tmp_path.iterdir())==[], 'ETG URI import must not create a cache file'
