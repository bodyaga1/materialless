"""Actual sync Theme persistence and onboarding apply against synthetic storage."""
import re
import shutil
import subprocess
from pathlib import Path
import pytest
from java_source import java_block

ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java'
THEME=JAVA/'org/telegram/ui/ActionBar/Theme.java'
PERSONALIZATION=JAVA/'app/exteraless/onboarding/OnboardingPersonalization.java'
WIZARD=JAVA/'app/exteraless/onboarding/MateriallessOnboardingActivity.java'
DRAFT=JAVA/'app/exteraless/onboarding/OnboardingPreferenceDraft.java'
FIX=ROOT/'tests/onboarding/OnboardingThemePersistenceFixture.java'

@pytest.fixture(scope='module')
def theme_classes(tmp_path_factory):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java: pytest.skip('JDK required')
    source=THEME.read_text(encoding='utf-8')
    theme='\n'.join(java_block(source,name) for name in (
        'public static void refreshThemeColors()', 'public static void refreshThemeColors(boolean bg, boolean messages)',
        'public static void saveAutoNightThemeConfig()', 'public static void applyTheme(ThemeInfo themeInfo)',
        'public static void applyTheme(ThemeInfo themeInfo, boolean nightTheme)',
        'public static void applyTheme(ThemeInfo themeInfo, boolean save, boolean nightTheme)',
        'private static void applyTheme(ThemeInfo themeInfo, boolean save, boolean removeWallpaperOverride, final boolean nightTheme)',
        'private static boolean applyThemeInternal(', 'public static boolean setAutoNightThemeModeChecked(',
        'public static boolean canApplyOnboardingTheme()', 'public static boolean applyThemeCheckedForOnboarding(',
        'private static boolean commitOnboardingThemeSelection(', 'private static boolean commitOnboardingManualTheme(', 'private static boolean isCurrentOnboardingTheme(', 'private static String onboardingDayKey(',
        'private static final class OnboardingThemeSource {', 'private static boolean matchesOnboardingThemeSelection(', 'public static boolean isOnboardingThemeModeCurrent(',
        'private static SparseIntArray readOnboardingThemeColors(',
        'public static ThemeInfo getCurrentTheme()', 'public static ThemeInfo getCurrentNightTheme()',
        'public static boolean isCurrentThemeNight()', 'public static ThemeInfo getActiveTheme()'))
    parser='\n'.join(java_block(source,name) for name in (
        'public static SparseIntArray getThemeFileValues(File file, String assetName, String[] wallpaperLink)',
        'private static SparseIntArray getThemeFileValues(File file, String assetName, String[] wallpaperLink,\n            boolean[] completed) {',
        'private static SparseIntArray getThemeFileValues(File file, String assetName, String[] wallpaperLink,\n            boolean[] completed, MonetHelper.PreviewPalette previewPalette) {'))
    source=PERSONALIZATION.read_text(encoding='utf-8')
    apply='\n'.join(java_block(source,name) for name in (
        'public boolean apply()', 'private boolean checkedBooleanWrite(', 'private static boolean applyThemeChoice('))
    apply+='\n'+'\n'.join(re.search(r'(?m)^    public boolean '+name+r'\(\) \{[^\n]+\}$',source).group(0) for name in ('didFontApplyFail','didFontApplyUnconfirmed','didBooleanApplyFail','didThemeApplyFail','didApplyFail'))
    # Theme core logs through FileLog; adapt only its fully qualified log name.
    apply=apply.replace('org.telegram.messenger.FileLog.','FileLog.')
    source=WIZARD.read_text(encoding='utf-8');start=source.index('        OnboardingPersonalization current = personalization;');end=source.index('        boolean changed = appearanceCommitAttempted;',start)
    fixture=FIX.read_text(encoding='utf-8').replace('//PRODUCTION_THEME',theme).replace('//PRODUCTION_PARSER',parser).replace('//PRODUCTION_APPLY',apply).replace('//PRODUCTION_HOST',source[start:end])
    names=sorted(set(re.findall(r'R\.string\.(\w+)',fixture)))
    fixture=fixture.replace('//RESOURCES','\n'.join(f'static final int {n}={i};' for i,n in enumerate(names,1)))
    out=tmp_path_factory.mktemp('actual-onboarding-theme');path=out/FIX.name;path.write_text(fixture,encoding='utf-8')
    subprocess.run([javac,'-encoding','UTF-8','-d',str(out),str(path),str(DRAFT)],check=True,timeout=30)
    return java,out

@pytest.mark.parametrize('scenario',[
    'keep','missing','pathless-invalid','system-busy','legacy:auto','legacy:asset','legacy:default','legacy:night','legacy:preview','legacy:caught',
    'superseded:parse','superseded:commit','superseded:same-active-commit','superseded:same-active-parse','superseded:cancel','superseded:render','superseded:chat-render',
    'system-drift:mode','system-drift:read','system-visual-change',
]+[f'system:{mode}' for mode in ('NONE','EDIT_THROW','PUT_THROW','BEFORE_MEMORY_THROW','COMMIT_FALSE','AFTER_MEMORY_THROW','READ_THROW','READBACK_WRONG','MISSING_ON_ACK','INVALID_ON_ACK','LIVE_THROW')
]+[f'fixed:{kind}:NONE' for kind in ('default','dark-asset','dark-file','light-asset','light-file','same-light','same-dark','same-default','same-asset','night-active','fallback-active','fallback-dark','fallback-light','empty-asset','empty-file')
]+[f'fixed:{kind}:{mode}_ON_{key}' for kind in ('default','dark-asset','same-light') for mode in ('EDIT_THROW','PUT_THROW','BEFORE_MEMORY_THROW','COMMIT_FALSE','AFTER_MEMORY_THROW','READ_THROW','READBACK_WRONG','MISSING_ON_ACK') for key in ('MODE','KEY') if not(kind=='default' and mode=='MISSING_ON_ACK' and key=='KEY')
]+[f'raw-drift:{stage}:{kind}' for stage in ('commit','same-commit','cancel','same-cancel','editor','render','chat-render','server')
    for kind in ('mode','key','read','target-key','target-path','target-asset')
]+[f'raw-drift:{stage}:{kind}' for stage in ('parse','same-parse') for kind in ('target-key','target-path','target-asset')
]+['fixed:same-light:PARSE_THROW','fixed:same-light:PARSE_READ_THROW','fixed:same-light:PARSE_CLOSE_THROW','fixed:same-asset:ASSET_MISMATCH','fixed:dark-asset:INVALID_ON_ACK_ON_MODE'
]+[f'fixed:dark-asset:{mode}' for mode in ('PARSE_THROW','PARSE_READ_THROW','PARSE_CLOSE_THROW','ASSET_MISMATCH','REFRESH_THROW','CANCEL_THROW','CHAT_RENDER_THROW','PREVIEW_BUSY','WALLPAPER_BUSY','SWITCH_BUSY')])
def test_onboarding_theme_persistence(theme_classes,tmp_path,scenario):
    java,out=theme_classes
    subprocess.run([java,'-ea','-cp',str(out),'OnboardingThemePersistenceFixture',scenario],cwd=tmp_path,check=True,timeout=15)
    assert list(tmp_path.iterdir())==[], 'synthetic theme fixture never accesses or writes real files'
