"""Exercise actual onboarding migration/leave/cloud dialog ownership with a synthetic exact-ID importer."""
import re
import shutil
import subprocess
from pathlib import Path
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java/app/exteraless/onboarding'
WIZARD = JAVA / 'MateriallessOnboardingActivity.java'
FIX = ROOT / 'tests/onboarding/OnboardingConsentRaceFixture.java'


@pytest.fixture(scope='module')
def consent_classes(tmp_path_factory):
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    source = WIZARD.read_text(encoding='utf-8')
    fields = '''private static final int WELCOME=0,APPEARANCE=1,MIGRATE=2,READY=3;
        private final boolean fromSettings;private int cloudSetupAccount=-1;private UserConfig.AccountSession cloudSetupSession;
        private int page=WELCOME,reviewEditPage=-1,reviewOrigin=MIGRATE,imported,skipped,failed,seenImported,seenSkipped,seenFailed,latestNotAttempted;
        private boolean pickerOpen,pickerAwaiting,importBusy,importStopping,completing,importInterrupted,importCanceled,directMigration,appearanceCommitAttempted;
        private OnboardingImportSession.State importPhase;private String importId;
        private OnboardingPickerOrigin pickerOrigin;private boolean pickerNeedsRetry,displayedChoosePlugins;
        private String displayedStopImportId;private ImportTransitionConsent activeTransitionConsent;
        private Activity displayedPickerActivity;private int displayedPickerAccount=-1;private UserConfig.AccountSession displayedPickerSession;'''
    signatures = (
        'public boolean onFragmentCreate()', 'private void refreshImport()', 'private long importPollDelay()',
        'private void syncImport()', 'private void stopImport(String expectedId)', 'private void reviewChangedImport()',
        'private final class ImportTransitionConsent {', 'private ImportTransitionConsent beginImportConsent(',
        'private void retireImportConsent(', 'private void showImportConsent(', 'private boolean isCurrentImportConsent(',
        'private void rejectChangedImport(', 'private void acceptImportConsent(', 'private boolean validateImportTransition(',
        'private boolean isDirectPickerOwner(', 'private void onPickerAction(', 'private boolean canChoosePluginsForSession()',
        'private boolean hasImportReceipt()', 'private boolean shouldReview()', 'private void advanceFromAppearance()',
        'private void advanceFromMigration()', 'private void advanceFromMigration(ImportTransitionConsent consent)',
        'private void nextPage()', 'private void requestExit(', 'public UserConfig.AccountSession getCloudSetupSession()',
        'private void requestCloudSettings()', 'private void complete(boolean skipSetup)',
        'private void complete(boolean skipSetup, boolean useClassicIntro)',
        'private void complete(boolean skipSetup, boolean useClassicIntro, boolean cloudAfterLogin)',
    )
    methods = '\n'.join(java_block(source, name) for name in signatures)
    # Keep the actual final admission guard and its own last synchronization.
    # Record entry into appearance/auth/navigation rather than implementing them.
    complete = java_block(source, 'private void complete(boolean skipSetup, boolean useClassicIntro, boolean cloudAfterLogin,')
    cut = complete.index('        if (!skipSetup && !appearanceCommitAttempted && draft != null)')
    methods += '\n' + complete[:cut] + '        completions++;lastSkip=skipSetup;lastClassic=useClassicIntro;lastCloud=cloudAfterLogin;\n    }'
    chrome = java_block(source, 'private void updateChrome()')
    label = chrome[chrome.index('displayedChoosePlugins = page == MIGRATE'):chrome.index('picker.setEnabled(canPick)')]
    clear_label = chrome[chrome.index('displayedChoosePlugins = false;'):chrome.index('if (primary == null)')]
    session = re.sub(r'(?m)^package .*;\n', '', (JAVA / 'OnboardingImportSession.java').read_text(encoding='utf-8'))
    fixture = FIX.read_text(encoding='utf-8').replace('//PRODUCTION_FIELDS', fields).replace('//PRODUCTION_WIZARD', methods).replace('//PRODUCTION_DISPLAYED_ACTION', label).replace('//PRODUCTION_CLEAR_ACTION',clear_label).replace('//PRODUCTION_SESSION', session)
    names = sorted(set(re.findall(r'R\.string\.(\w+)', fixture)))
    fixture = fixture.replace('//RESOURCES', '\n'.join(f'static final int {n}={i};' for i, n in enumerate(names, 1)))
    out = tmp_path_factory.mktemp('actual-onboarding-consent')
    path = out / FIX.name
    path.write_text(fixture, encoding='utf-8')
    subprocess.run([javac, '-encoding', 'UTF-8', '-d', str(out), str(path)], check=True, timeout=30)
    return java, out


@pytest.mark.parametrize('scenario', [
    f'{test}:{route}' for test in ('replaced', 'replaced-unpolled', 'same', 'completed', 'post-stop', 'waiting')
    for route in ('next', 'ready', 'exit', 'exit-classic', 'cloud')
] + [
    'new-none:exit', 'new-none:cloud', 'cloud-posted', 'replaced:cloud:first', 'same:cloud:first',
    'completed:cloud:first', 'post-stop:cloud:first', 'waiting:cloud:first', 'new-none:cloud:first',
] + [
    f'stale:{route}:{reason}' for route in ('next', 'exit', 'cloud') for reason in (
        'host', 'page', 'relog', 'selected', 'hidden', 'removing', 'paused', 'destroyed', 'finishing',
        'picker', 'draft', 'draft-cleared', 'view', 'layout', 'replaced-dialog', 'cancel')
] + [
    f'active-waiting:{route}' for route in ('next', 'ready', 'exit', 'cloud')
] + [
    f'posted-owner:{route}:{reason}' for route in ('next', 'exit', 'cloud')
    for reason in ('host', 'relog', 'view', 'page', 'picker', 'draft', 'covered')
] + [
    f'after-latest:{route}' for route in ('next', 'exit', 'cloud')
] + [
    'after-latest-none:exit', 'after-latest-none:cloud', 'dialog-rejected',
    'direct-no-dialog-race', 'direct-no-dialog-normal', 'duplicate-posted',
    'unsupported-cloud-host', 'cloud-host-denied', 'cloud-host-denied-after-click',
    'final-sync:next', 'final-sync:ready', 'final-sync:exit', 'final-sync:cloud',
    'first-run-zero-relog', 'first-run-active-other', 'first-run-normal-exit', 'first-cloud-empty',
] + [
    f'settings-cloud-denied-{when}:{reason}' for when in ('before', 'after', 'latest')
    for reason in ('hidden-account', 'sheet', 'unresumed', 'host-denied')
] + [
    f'direct:{reason}' for reason in ('same', 'replaced', 'completed', 'choose', 'new-none', 'hidden', 'paused',
        'wrong-view', 'wrong-page', 'relog', 'selected', 'covered', 'waiting', 'post-stop', 'zero-relog', 'mid-sync-reparent', 'mid-sync-zero-relog')
])
def test_onboarding_consent_races(consent_classes, tmp_path, scenario):
    java, out = consent_classes
    subprocess.run([java, '-ea', '-cp', str(out), 'OnboardingConsentRaceFixture', scenario],
                   cwd=tmp_path, check=True, timeout=15)
    assert list(tmp_path.iterdir()) == [], 'synthetic consent fixture never writes or executes plugin files'
