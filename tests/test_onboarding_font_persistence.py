"""Actual font load/apply/cache logic and onboarding result with inert backing."""
import re
import shutil
import subprocess
from pathlib import Path
import pytest
from java_source import java_block

ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java'
FONTS=JAVA/'app/exteraless/appearance/InterfaceFonts.java'
CACHE=JAVA/'org/telegram/messenger/AndroidUtilities.java'
PERSONALIZATION=JAVA/'app/exteraless/onboarding/OnboardingPersonalization.java'
WIZARD=JAVA/'app/exteraless/onboarding/MateriallessOnboardingActivity.java'
DRAFT=JAVA/'app/exteraless/onboarding/OnboardingPreferenceDraft.java'
FIX=ROOT/'tests/onboarding/OnboardingFontPersistenceFixture.java'

@pytest.fixture(scope='module')
def font_classes(tmp_path_factory):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java: pytest.skip('JDK required')
    source=FONTS.read_text(encoding='utf-8')
    start=source.index('    public static final int DEFAULT')
    end=source.index('    // Family IDs',start)
    font=source[start:end]+'\n'+'\n'.join(java_block(source,name) for name in (
        'public enum BundledFont {','public static boolean isLocalFamily(', 'private static SharedPreferences prefs()',
        'public static int selected()', 'private static int savedSelection()', 'private static int selectedCached()', 'private static int savedSelectionCached()',
        'public static boolean recoverPendingSelection()', 'public static boolean takePendingSelectionCacheClear()', 'private static void recoverPendingSelectionForDirectRead()', 'private static void scheduleRecoveredTypefaceRefresh()', 'public static int weight(',
        'private static boolean isItalic(', 'private static int styleWeight(', 'private static File directory()',
        'private static String key(', 'private static File stored(int family)', 'private static File stored(SharedPreferences preferences, int family)', 'public static final class Preview {',
        'private static final class InvalidFontException extends IOException {', 'private static final class FontFileStamp {',
        'private static MessageDigest newFontDigest()', 'private static byte[] fontDigest(',
        'private static Typeface load(', 'public static Preview prepare(', 'public static Typeface local()', 'public static synchronized Typeface local(int family)',
        'private static String localOptions(', 'private static File fallbackFile(', 'private static Typeface variantFace(', 'public static Typeface resolve(', 'public static Typeface sample(int family, boolean bold)', 'public static Typeface sample(int family, int weight, boolean bold, Preview preview)',
        'private static Typeface face(int family, String path, int weight, Typeface preview)', 'private static Typeface weighted(',
        'public static boolean apply(int family, Preview preview)', 'public static synchronized boolean apply(int family, int weight, Preview preview)',
        'private static boolean canSubmitPreview(', 'public static synchronized ApplyResult applyChecked(', 'private static boolean reconcileAppliedSelection('))
    font+='\n'+re.search(r'(?m)^    public enum ApplyResult \{[^\n]+\}$',source).group(0)
    # Substitute only Android package and the synthetic input-stream boundary.
    font=font.replace('app.exteraless.features.BuiltInFeatures','BuiltInFeatures').replace('new java.io.FileInputStream(file)','new MockFileInputStream(file)').replace('new FileInputStream(file)','new MockFileInputStream(file)')
    source=CACHE.read_text(encoding='utf-8')
    cache='\n'.join(java_block(source,name) for name in ('public static Typeface getTypeface(', 'public static Typeface bold()', 'public static void clearTypefaceCache()'))
    cache=cache.replace('app.exteraless.appearance.InterfaceFonts','InterfaceFonts')
    source=PERSONALIZATION.read_text(encoding='utf-8')
    apply='\n'.join(java_block(source,name) for name in ('public boolean apply()', 'private boolean checkedBooleanWrite(', 'private static boolean applyThemeChoice('))
    apply+='\n'+'\n'.join(re.search(r'(?m)^    public boolean '+name+r'\(\) \{[^\n]+\}$',source).group(0) for name in ('didFontApplyFail','didFontApplyUnconfirmed','didBooleanApplyFail','didThemeApplyFail','didApplyFail'))
    apply=apply.replace('org.telegram.messenger.FileLog.','FileLog.')
    source=WIZARD.read_text(encoding='utf-8');start=source.index('        OnboardingPersonalization current = personalization;');end=source.index('        boolean changed = appearanceCommitAttempted;',start)
    fixture=FIX.read_text(encoding='utf-8').replace('//PRODUCTION_FONT',font).replace('//PRODUCTION_TYPEFACE_CACHE',cache).replace('//PRODUCTION_APPLY',apply).replace('//PRODUCTION_HOST',source[start:end])
    names=sorted(set(re.findall(r'R\.string\.(\w+)',fixture)))
    fixture=fixture.replace('//RESOURCES','\n'.join(f'static final int {n}={i};' for i,n in enumerate(names,1)))
    out=tmp_path_factory.mktemp('actual-onboarding-font');path=out/FIX.name;path.write_text(fixture,encoding='utf-8')
    subprocess.run([javac,'-encoding','UTF-8','-d',str(out),str(path),str(DRAFT)],check=True,timeout=30)
    return java,out

@pytest.mark.parametrize('scenario',[
    'hidden','invalid','refresh','success:local','success:bundled','success:predefined',
    'stale:missing','stale:invalid','stale:too-short','stale:replacement',
    'rejected:bundled','rejected:local','rejected:invalid-local',
]+[f'preview:{reason}' for reason in ('success','missing','invalid','changed-bytes','occupied','false','path-mismatch','path-missing','path-read','edit-fault','nonlocal','retry','changed-at-commit','removed-at-commit','changed-at-refresh','other-slot')
]+[f'fault:{kind}:{mode}:{key}' for kind in ('predefined','local')
   for mode in ('EDIT_THROW','PUT_THROW','BEFORE_MEMORY_THROW','COMMIT_FALSE','AFTER_MEMORY_THROW','READ_THROW','READBACK_WRONG','MISSING_ON_ACK')
   for key in ('family','weight')
]+[f'drift:{kind}' for kind in ('path','missing-path','missing-file','changed-file','other-family','invalid-family','refresh-path','refresh-file','refresh-family','refresh-weight')
]+['cache:miss','cache:hit','cache:bold','cache:direct','cache:direct-hit','cache:direct-bold','cache:mapping','cache:mapping-local','cache:mapping-direct','cache:deferred-refresh-throws','recover-during-paint:before','recover-during-paint:after','default-missing:family','default-missing:weight','reentrant:commit','reentrant:refresh','io-unknown','unreadable-cache','discard-unreadable','prepare:normal','prepare:tamper','prepare:invalid'])
def test_onboarding_font_persistence(font_classes,tmp_path,scenario):
    java,out=font_classes
    subprocess.run([java,'-ea','-cp',str(out),'OnboardingFontPersistenceFixture',scenario],cwd=tmp_path,check=True,timeout=15)
    assert list(tmp_path.iterdir())==[], 'synthetic font fixture never accesses or writes real files'
