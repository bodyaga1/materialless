"""Run actual restore owner + actual URI streaming reader with synthetic provider/URI.

The fake parser controls valid/null/error outcomes and reads the real Reader; the pinned
Gson parser parity has its own tests. The provider can block on open/read, enabling
main responsiveness, cancellation and ownership checks. No real provider is contacted.
"""
from pathlib import Path
import re
import shutil
import subprocess
import pytest
from test_local_restore_worker_faults import build_combined_fixture, MAIN, FIXTURE

URI_FIXTURE=Path(__file__).parent/'settings/LocalRestoreUriFixture.java'

@pytest.fixture(scope='module')
def uri_classes(tmp_path_factory):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    source=(MAIN/'SettingsBackupHelper.java').read_text(encoding='utf-8')
    reader=(MAIN/'LocalSettingsBackupReader.java').read_text(encoding='utf-8')
    reader=re.sub(r'(?m)^(package|import) .*;\n','',reader)
    uri_src=URI_FIXTURE.read_text(encoding='utf-8')
    combined=build_combined_fixture(source,reader,uri_src)
    out=tmp_path_factory.mktemp('local-restore-uri')
    path=out/FIXTURE.name;path.write_text(combined,encoding='utf-8')
    subprocess.run([javac,'-encoding','UTF-8','-d',str(out),str(path),str(URI_FIXTURE)],check=True,timeout=30)
    return java,out

@pytest.mark.parametrize('scenario',['valid','decline','null-uri','null-stream','denied','missing','io-read','invalid',
                                    'null-root','parser-failure','cancel-open','cancel-read','timeout-read','cancel-queued',
                                    'cancel-receipt','stale-confirm-destroy','stale-confirm-switch','stale-confirm-relog',
                                    'stale-confirm-uid0','stale-receipt-destroy','stale-receipt-switch','stale-receipt-relog',
                                    'stale-receipt-uid0','mixed-json','mixed-metadata-null','mixed-metadata-denied','mixed-confirmed-guard-changes',
                                    'mixed-other','mixed-cancel','mixed-timeout','mixed-stale-guard','mixed-stale-relog',
                                    'mixed-stale-destroy','mixed-stale-confirm-guard','mixed-stale-confirm-relog',
                                    'mixed-guard-initial','mixed-metadata-rejected','mixed-display-stale-guard','mixed-display-stale-destroy',
                                    'mixed-display-stale-relog','direct-display-stale-switch','direct-display-stale-destroy',
                                    'direct-display-stale-relog','known-guard-initial','known-guard-display','known-guard-positive','known-guard-confirmed','mixed-stage-aba','mixed-one-shot','direct-one-shot','file-control'])
def test_local_restore_uri_lifecycle(uri_classes,tmp_path,scenario):
    java,out=uri_classes
    subprocess.run([java,'-ea','-cp',str(out),'LocalRestoreUriFixture',scenario],cwd=tmp_path,check=True,timeout=15)
    assert list(tmp_path.iterdir())==[], 'selected URI restore must not leave a cache copy; file control removes its own fixture'
