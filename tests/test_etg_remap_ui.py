"""Run actual ETG mapping validation through actual preview UI (no mocked known/applied counts)."""
import os
import re
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block
from kotlin_harness import cached_jar
from test_etg_backup_compatibility import _stub_sources
from test_local_restore_worker_faults import build_combined_fixture, MAIN, FIXTURE, FAKE_READER

ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java'
BACKUP=JAVA/'app/exteraless/backup'
FIX=ROOT/'tests/settings/EtgRemapUiFixture.java'
PLATFORM=ROOT/'tests/settings/EtgImportLifecycleFixture.java'

@pytest.fixture(scope='module')
def real_etg_ui(tmp_path_factory):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    cache=Path(os.environ.get('GRADLE_USER_HOME',Path.home()/'.gradle'))/'caches/modules-2/files-2.1'
    gson=cached_jar(cache,'com.google.code.gson','gson','2.14.0')
    if not gson and os.environ.get('SETTINGS_TEST_GSON_JAR'):
        candidate=Path(os.environ['SETTINGS_TEST_GSON_JAR'])
        if candidate.name=='gson-2.14.0.jar' and candidate.is_file():
            gson=candidate
    if not gson:pytest.skip('Project Gson 2.14.0 required in Gradle cache or SETTINGS_TEST_GSON_JAR')
    out=tmp_path_factory.mktemp('actual-etg-remap-ui')
    core=(BACKUP/'EtgBackup.java').read_text(encoding='utf-8')
    stubs=_stub_sources(out,core)
    # Bridge the already tested synthetic provider to the real package-qualified
    # ETG reader. No Android or real provider is contacted. Only make the
    # host-side stub types extensible; production uses Android's real classes.
    for stub in stubs:
        if stub.name in ('Uri.java','ContentResolver.java'):
            stub.write_text(stub.read_text(encoding='utf-8').replace('public final class','public class'),encoding='utf-8')
    source=(MAIN/'SettingsBackupHelper.java').read_text(encoding='utf-8')
    reader=re.sub(r'(?m)^(package|import) .*;\n','',(MAIN/'LocalSettingsBackupReader.java').read_text(encoding='utf-8'))
    read_file='static JsonObject read(File'
    reader=reader.replace(java_block(reader,read_file),java_block(FAKE_READER,read_file))
    ui=re.sub(r'(?m)^(package|import) .*;\n','',(BACKUP/'EtgBackupUi.java').read_text(encoding='utf-8'))
    ui=ui.replace('public final class EtgBackupUi','final class EtgBackupUi')
    ui=ui.replace('private EtgBackupUi() {','static String getString(int resource){return LocaleController.getString(resource);}\n    private EtgBackupUi() {',1)
    suite=FIX.read_text(encoding='utf-8')
    # Reuse only platform/notification/dialog fakes, NOT the previous fake ETG core.
    platform=PLATFORM.read_text(encoding='utf-8')
    platform=platform[platform.index('class BaseFragment {'):].replace('EtgImportLifecycleFixture.','EtgRemapUiFixture.')
    # The shared BulletinFactory already records error/success text.
    combined=build_combined_fixture(source,reader,suite+ui+platform,etg_stub_source='')
    combined='import app.exteraless.backup.EtgBackup;\nimport com.google.gson.*;\n'+combined
    # Replace the test-only JsonObject stand-in with Gson; keep the unrelated
    # JSON restore seam compilable (these tests invoke the actual ETG path).
    combined, removed = re.subn(r'^class JsonObject \{[^\n]*\}$', '', combined, flags=re.MULTILINE)
    assert removed == 1, 'replace the synthetic stand-in with actual Gson'
    combined=combined.replace('class JsonParseException extends RuntimeException {JsonParseException(String s){super(s);}}','')
    combined=combined.replace('json.payload','json.toString()').replace('new JsonObject(s)','JsonParser.parseString(s).getAsJsonObject()').replace('new JsonObject(value)','JsonParser.parseString(value).getAsJsonObject()')
    combined=combined.replace('class Uri {','class Uri extends android.net.Uri {')
    combined=combined.replace('Uri(String name,String scheme,String contents){','Uri(String name,String scheme,String contents){super(null);')
    combined=combined.replace('class ContentResolver {','''class ContentResolver extends android.content.ContentResolver {
        @Override public InputStream openInputStream(android.net.Uri uri)throws FileNotFoundException{return openInputStream((Uri)uri);}
    ''')
    combined=combined.replace('static Runnable confirm;','static Runnable confirm; static String confirmText; static int confirmShows;')
    combined=combined.replace('class AlertUtil {','class AlertUtil {static void showSimpleAlert(Context ctx,Throwable error){throw new AssertionError("unexpected export error");}')
    combined=combined.replace('    static void showConfirm(Context ctx,String title,int icon', '''    static void showConfirm(Context ctx,String title,String text,int icon,String button,boolean red,Runnable r){confirmText=text;AndroidUtilities.runOnUIThread(()->{confirmShows++;confirm=r;});}
    static void showConfirmIf(Context ctx,String title,String text,int icon,String button,boolean red,BooleanSupplier guard,Runnable listener){
        AndroidUtilities.runOnUIThread(()->{LocalRestoreWorkerFixture.mainOnly("ETG confirmation display guard");if(!guard.getAsBoolean())return;confirmText=text;if(!guard.getAsBoolean())return;confirmShows++;confirm=()->{LocalRestoreWorkerFixture.mainOnly("ETG confirmation click guard");if(guard.getAsBoolean())listener.run();};});
    }
    static void showConfirm(Context ctx,String title,int icon''')
    combined=combined.replace('class FileLog {','class FileLog {static void e(String message){}')
    combined=combined.replace('class FileUtil {','class FileUtil {static void writeUtf8String(String text,File file){throw new AssertionError("import must not create cache");}')
    combined=combined.replace('static final int msg_photo_settings_solar=1;', 'static final int msg_photo_settings_solar=1,msg_settings=2;')
    combined=combined.replace('static class drawable {', 'static class raw {static final int contact_check=1;} static class drawable {')
    path=out/FIXTURE.name;path.write_text(combined,encoding='utf-8')
    path_ui=out/'EtgBackupUi.java';path_ui.write_text('import java.io.*;\nimport java.util.*;\nimport java.lang.ref.*;\nimport java.util.function.*;\nimport app.exteraless.backup.EtgBackup;\nimport com.google.gson.*;\n'+ui,encoding='utf-8')
    path_suite=out/FIX.name;path_suite.write_text(suite+'\n'+platform,encoding='utf-8')
    real=[BACKUP/'EtgBackup.java',BACKUP/'EtgBackupReader.java',BACKUP/'InvisibleEncryptor.java']
    subprocess.run([javac,'-encoding','UTF-8','-cp',str(gson),'-d',str(out),*map(str,[path,path_ui,path_suite,*real,*stubs])],check=True,timeout=30)
    return java,os.pathsep.join(map(str,(out,gson)))

@pytest.mark.parametrize('scenario',[f'{kind}-{name}-{index}' for kind in ('unsupported','mixed','legacy','legacymixed','file','filemixed','json','jsonmixed') for name in ('inner','outer') for index in (3,4)]+['both','same'])
def test_etg_remap_ui(real_etg_ui,tmp_path,scenario):
    java,classpath=real_etg_ui
    subprocess.run([java,'-ea','-cp',classpath,'EtgRemapUiFixture',scenario,str(tmp_path)],cwd=tmp_path,check=True,timeout=15)
    assert list(tmp_path.iterdir())==[], 'real ETG URI path writes no cache; explicit harmless File fixture is removed'
