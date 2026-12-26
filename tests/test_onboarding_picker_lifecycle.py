"""Exercise actual onboarding picker lifecycle with synthetic host/prefs/import admission only."""
import re
import shutil
import subprocess
from pathlib import Path
import pytest
from java_source import java_block
ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java/app/exteraless/onboarding'
WIZARD=JAVA/'MateriallessOnboardingActivity.java'
IMPORT=JAVA/'OnboardingPluginImport.java'
REGISTRY=JAVA/'OnboardingPickerOrigin.java'
FIX=ROOT/'tests/onboarding/OnboardingPickerLifecycleFixture.java'

@pytest.fixture(scope='module')
def picker_classes(tmp_path_factory):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java:pytest.skip('JDK required')
    wizard=WIZARD.read_text(encoding='utf-8');importer=IMPORT.read_text(encoding='utf-8')
    # Actual wizard fields relevant to picker and account ownership. Other UI
    # state is synthetic in the fixture; no full onboarding views are built.
    fields='''private static final int WELCOME=0,APPEARANCE=1,MIGRATE=2,READY=3;
        private final boolean fromSettings; private int cloudSetupAccount=-1; private UserConfig.AccountSession cloudSetupSession;
        private int page=MIGRATE,imported,skipped,failed,seenImported,seenSkipped,seenFailed,latestNotAttempted;
        private boolean pickerOpen,pickerAwaiting,importBusy,completing,importInterrupted,importCanceled,pickerNeedsRetry;
        private OnboardingImportSession.State importPhase;
        private OnboardingPickerOrigin pickerOrigin;private String importId;
        private Object activeTransitionConsent; // modal consent is not exercised by this picker fixture'''
    methods='\n'.join(java_block(wizard,name) for name in ('public boolean onFragmentCreate()', 'private boolean canChoosePluginsForSession()', 'private void retirePicker(', 'private void reviewChangedImport()', 'private void pickPlugins(', 'public void onActivityResultFragment(', 'public void onResume()', 'public void onFragmentDestroy()', 'private void clearPersonalizationCallbacks()', 'private void onExplicitReadingInteraction()', 'public UserConfig.AccountSession getCloudSetupSession()', 'private void previousPage()', 'private int latestFailed()', 'private String migrationStatus()', 'private String knownImportCounts()', 'private boolean hasImportReceipt()'))
    alloc=java_block(importer,'public static Intent createPickerIntent()')
    # Registry references the real wizard class name; adapt only that type to
    # the isolated host fixture carrying the exact extracted wizard methods.
    registry=re.sub(r'(?m)^(?:package|import) .*;\n','',REGISTRY.read_text(encoding='utf-8')).replace('public final class OnboardingPickerOrigin','final class OnboardingPickerOrigin').replace('MateriallessOnboardingActivity','Wizard')
    fixture=FIX.read_text(encoding='utf-8').replace('//PRODUCTION_FIELDS',fields).replace('//PRODUCTION_WIZARD',methods).replace('//PRODUCTION_ALLOCATOR',alloc).replace('//PRODUCTION_REGISTRY',registry)
    names=sorted(set(re.findall(r'R\.string\.(\w+)',fixture)))
    fixture=fixture.replace('//RESOURCES','\n'.join(f'static final int {n}={i};' for i,n in enumerate(names,1)))
    out=tmp_path_factory.mktemp('actual-onboarding-picker');path=out/FIX.name;path.write_text(fixture,encoding='utf-8')
    subprocess.run([javac,'-encoding','UTF-8','-d',str(out),str(path)],check=True,timeout=30)
    return java,out

@pytest.mark.parametrize('scenario',[
    'valid-before-resume','same-uid','uid0-relog','wrong-host','hidden-owner','host-replacement','fragment-destroy','cancel-retry','null-data','launch-error','concurrent-owners','double-launch','history-cancel','history-abandoned','retry-status-empty','chrome-race-relog','chrome-race-replacement','chrome-race-throw','resume-late','resume-reselect','leave-page','empty-success','first-run-activated','resume-relog','resume-replacement','uid0-valid','separate-slots','selected-round-trip','direct-unrouted','unknown-reserved','durable-false','durable-throw','durable-read','durable-range','process-restart','corrupt-cursor','host-priority','multi-select','admission-failure',
]+['stale-'+s for s in ('selected','fragment-account','uidchange','hidden','removing','finishing','destroyed','covered-host','host-check-throws','activity-replaced','page','busy','completing')]+['prelaunch-'+s for s in ('hidden','finished','removing','finishing','destroyed','no-layout','unknown-slot','non-host','host-denied')]+['sync-race-'+s for s in ('relog','replacement','busy')])
def test_onboarding_picker_lifecycle(picker_classes,tmp_path,scenario):
    java,out=picker_classes
    subprocess.run([java,'-ea','-cp',str(out),'OnboardingPickerLifecycleFixture',scenario],cwd=tmp_path,check=True,timeout=15)
    assert list(tmp_path.iterdir())==[], 'synthetic picker never writes or executes plugin files'
