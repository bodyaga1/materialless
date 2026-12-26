"""Exercise the complete existing automatic-night settings schema in actual Theme code."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT=Path(__file__).resolve().parents[1]
THEME=ROOT/'TMessagesProj/src/main/java/org/telegram/ui/ActionBar/Theme.java'
FIX=Path(__file__).parent/'onboarding/ThemeAutoNightCompatibilityFixture.java'

def test_legacy_auto_night_schema(tmp_path):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java: pytest.skip('JDK required')
    source=THEME.read_text(encoding='utf-8')
    methods='\n'.join(java_block(source,name) for name in ('public static void saveAutoNightThemeConfig()', 'private static String onboardingDayKey(', 'private static final class OnboardingThemeSource', 'private static boolean matchesOnboardingThemeSelection(', 'private static boolean commitOnboardingThemeSelection(', 'public static boolean setAutoNightThemeModeChecked(', 'public static boolean isOnboardingThemeModeCurrent('))
    path=tmp_path/FIX.name
    path.write_text(FIX.read_text(encoding='utf-8').replace('// PRODUCTION',methods),encoding='utf-8')
    subprocess.run([javac,'-encoding','UTF-8','-d',tmp_path,path],check=True)
    subprocess.run([java,'-ea','-cp',tmp_path,'ThemeAutoNightCompatibilityFixture'],check=True)


def test_legacy_theme_apply_overloads_keep_preview_and_night_flags(tmp_path):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java: pytest.skip('JDK required')
    source=THEME.read_text(encoding='utf-8')
    overloads='\n'.join(java_block(source,name) for name in (
        'public static void applyTheme(ThemeInfo themeInfo)',
        'public static void applyTheme(ThemeInfo themeInfo, boolean nightTheme)',
        'public static void applyTheme(ThemeInfo themeInfo, boolean save, boolean nightTheme)',
    ))
    harness="""
public class LegacyApplyThemeFixture {
    static class ThemeInfo{}
    static ThemeInfo last;static boolean saved,removeOverride,night;static int calls;
    static void applyTheme(ThemeInfo theme,boolean save,boolean removeWallpaperOverride,boolean nightTheme){
        last=theme;saved=save;removeOverride=removeWallpaperOverride;night=nightTheme;calls++;
    }
    // OVERLOADS
    static void check(ThemeInfo exact,boolean expectedSave,boolean expectedNight,int expectedCalls){
        if(last!=exact||saved!=expectedSave||night!=expectedNight||!removeOverride||calls!=expectedCalls)throw new AssertionError("legacy void flags changed");
    }
    public static void main(String[] args){
        ThemeInfo exact=new ThemeInfo();
        applyTheme(exact);check(exact,true,false,1);
        applyTheme(exact,true);check(exact,true,true,2);
        applyTheme(exact,false);check(exact,true,false,3);
        applyTheme(exact,false,true);check(exact,false,true,4);
        applyTheme(exact,false,false);check(exact,false,false,5);
        applyTheme(exact,true,true);check(exact,true,true,6);
    }
}
""".replace('// OVERLOADS',overloads)
    path=tmp_path/'LegacyApplyThemeFixture.java';path.write_text(harness,encoding='utf-8')
    subprocess.run([javac,'-encoding','UTF-8','-d',tmp_path,path],check=True)
    subprocess.run([java,'-ea','-cp',tmp_path,'LegacyApplyThemeFixture'],check=True)
