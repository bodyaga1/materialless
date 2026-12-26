"""Exercise actual ExteraConfig public mutable menu facade against real native layout."""
import re
import shutil
import subprocess
from pathlib import Path
import pytest
from java_source import java_block
ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java'
DRAWER=JAVA/'app/exteraless/drawer'
FACADE=JAVA/'com/exteragram/messenger/ExteraConfig.java'
FIX=ROOT/'tests/settings/MainMenuFacadeFixture.java'

@pytest.fixture(scope='module')
def facade_classes(tmp_path_factory):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java:pytest.skip('JDK required')
    source=FACADE.read_text(encoding='utf-8')
    fields='\n'.join(re.findall(r'(?m)^    private static final ArrayList<[^>]+> (?:mainMenuLayout|mainMenuHiddenItems|iconPacksLayout|iconPacksHidden) = new ArrayList<>\(\);',source))
    fields+='\n'+re.search(r'(?m)^    private static volatile boolean menuLoaded;',source).group(0)
    fields+='\n'+re.search(r'(?m)^    private static List<Integer>\[\] lastSyncedMenu;',source).group(0)
    methods=source[source.index('    public static ArrayList<Integer> getDefaultMainMenuLayout()'):source.index('    public static PreferencesUtils.BackupItem[] getBackupKeys()')]
    methods+='\n'+'\n'.join(java_block(source,name) for name in ('public static void loadConfig()', 'public static void reloadConfig()', 'public static void init()'))
    layout=re.sub(r'(?m)^(?:package|import) .*;\n','',(DRAWER/'MainMenuLayout.java').read_text(encoding='utf-8')).replace('public final class MainMenuLayout','final class MainMenuLayout')
    item=re.sub(r'(?m)^(?:package|import) .*;\n','',(DRAWER/'MainMenuItem.java').read_text(encoding='utf-8')).replace('public enum MainMenuItem','enum MainMenuItem')
    fixture=FIX.read_text(encoding='utf-8').replace('//PRODUCTION_FIELDS',fields).replace('//PRODUCTION_FACADE',methods).replace('//PRODUCTION_LAYOUT',layout).replace('//PRODUCTION_ITEM',item)
    out=tmp_path_factory.mktemp('actual-menu-facade');path=out/FIX.name;path.write_text(fixture,encoding='utf-8')
    subprocess.run([javac,'-encoding','UTF-8','-d',str(out),str(path)],check=True,timeout=30)
    return java,out

@pytest.mark.parametrize('scenario',[
    'clean-default','sanitize-dividers','clean-raw','dirty-save','dirty-save-nav','dirty-sanitize','dirty-sanitize-nav','dirty-conflict','dirty-revert','ensure-settings','ensure-existing-native','reload','icon-separation','icon-first','dirty-wrong-types','dirty-equivalent-native','one-side-conflict','valid-sanitize','ensure-dirty-visible','forced-settings-no-op','dirty-bottom-change','icon-dirty-menu','default-copy','clean-iterator','clean-load','ensure-dirty-duplicate','single-policy-comparison',
]+[f'clean-{entry}-{kind}' for entry in ('get','save') for kind in ('editor','import','hidden','reset','bottom')]+[f'invalid-only-{action}-{state}' for action in ('get','save','sanitize') for state in ('default','external')])
def test_main_menu_facade(facade_classes,tmp_path,scenario):
    java,out=facade_classes
    subprocess.run([java,'-ea','-cp',str(out),'MainMenuFacadeFixture',scenario],cwd=tmp_path,check=True,timeout=15)
    assert list(tmp_path.iterdir())==[], 'synthetic facade config never writes user files'
