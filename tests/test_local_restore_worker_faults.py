"""Run actual local restore UI/owner methods against a manually drained main queue and reader worker.

Only synthetic strings, Activity/window/request fakes and a controllably paused worker are used.
The real restore apply boundary is exercised with a fake commit/DB completion counter; real
settings/sticker application has separate production-method tests. No user files are accessed.
"""
from pathlib import Path
import re
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT=Path(__file__).resolve().parents[1]
MAIN=ROOT/'TMessagesProj/src/main/java/tw/nekomimi/nekogram/helpers'
FIXTURE=ROOT/'tests/settings/LocalRestoreWorkerFixture.java'

# The existing file-worker scenarios intentionally inject a controllable pure reader;
# the separate URI lifecycle fixture shares these owner/platform fakes but compiles the
# real LocalSettingsBackupReader against a synthetic ContentResolver stream.
FAKE_READER = """class LocalSettingsBackupReader {
    static JsonObject read(File f) throws IOException {
        String data=FakeReader.readText();
        if(FakeReader.ioFailure)throw new IOException("synthetic file unavailable");
        if(FakeReader.parseFailure)throw new JsonParseException("synthetic malformed JSON");
        return FakeReader.parse(data);
    }
    static JsonObject read(ContentResolver resolver, Uri uri) throws IOException {
        throw new AssertionError("URI route not exercised by synthetic file-reader fixture");
    }
    static boolean isJsonUri(ContentResolver resolver, Uri uri) {
        throw new AssertionError("URI metadata route not exercised by synthetic file-reader fixture");
    }
}
"""


FAKE_ETG_BACKUP = """class EtgBackup {
    // These are compile-only for the older JSON-only scenarios. The separate
    // EtgImportLifecycleFixture supplies its own controlled ETG core.
    static ImportValidation captureImportValidation(){throw new AssertionError("unexpected ETG capture in JSON-only fixture");}
    static JsonObject readBackupForImport(File file)throws IOException{throw new AssertionError("unexpected ETG File read");}
    static JsonObject readBackupForImport(ContentResolver resolver,Uri uri)throws IOException{throw new AssertionError("unexpected ETG URI read");}
    static int applyPreparedImport(PreparedImport plan){throw new AssertionError("unexpected ETG apply");}
    static final class ImportValidation {PreparedImport prepare(JsonObject root){throw new AssertionError("unexpected ETG prepare");}}
    static final class PreparedImport {int countKnownKeys(){throw new AssertionError("unexpected ETG count");}}
}
"""

def build_combined_fixture(source, reader_source=FAKE_READER, extra_source="", etg_stub_source=FAKE_ETG_BACKUP):
    start=source.index('    // Accessed only on the UI thread.')
    end=source.index('    public static void importSettings(JsonObject configJson)',start)
    fixture=FIXTURE.read_text(encoding='utf-8').replace('//PRODUCTION_RESULT',java_block(source,'public enum LocalRestoreResult'))
    combined=fixture.replace('//PRODUCTION_READER',reader_source).replace('//ETG_CORE_STUB',etg_stub_source).replace('//PRODUCTION',source[start:end])
    names=sorted(set(re.findall(r'R\.string\.(\w+)',combined+extra_source)))
    return combined.replace('//RESOURCES','\n'.join(f'static final int {name}={i};' for i,name in enumerate(names,1)))


@pytest.fixture(scope='module')
def local_worker_classes(tmp_path_factory):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    source=(MAIN/'SettingsBackupHelper.java').read_text(encoding='utf-8')
    combined=build_combined_fixture(source)
    out=tmp_path_factory.mktemp('local-restore-worker')
    path=out/FIXTURE.name;path.write_text(combined,encoding='utf-8')
    subprocess.run([javac,'-encoding','UTF-8','-d',str(out),str(path)],check=True,timeout=30)
    return java,out

@pytest.mark.parametrize('scenario',['blocked','transition','timeout-new-owner','cancel-new-owner','back-new-owner','cancel-race','destroy-before-progress','destroy','finish','switch','relog','uid0',
                                    'uidchange','stickergeneration','reject','invalid','throw','io','parse','fast','deadline-exact','deadline-before'])
def test_local_restore_worker_faults(local_worker_classes,scenario):
    java,out=local_worker_classes
    subprocess.run([java,'-ea','-cp',str(out),'LocalRestoreWorkerFixture',scenario],check=True,timeout=15)
