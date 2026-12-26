"""Exercise the actual configured overflow renderer and its plugin/bot/action plumbing."""
import re
import shutil
import subprocess
from pathlib import Path
import pytest
from java_source import java_block
ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java/app/exteraless/drawer'
FIX=ROOT/'tests/settings/MainMenuOverflowActionsFixture.java'

@pytest.fixture(scope='module')
def overflow_classes(tmp_path_factory):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java:pytest.skip('JDK required')
    source=(JAVA/'MainMenuHelper.java').read_text(encoding='utf-8')
    records=source[source.index('    public record MenuContext('):source.index('    // ---- меню «⋮» ----')]
    renderer=source[source.index('    // ---- меню «⋮» ----'):source.index('    // ---- шторка ----')]
    relevant='\n'.join(java_block(source,name) for name in ('public static MenuItemInfo resolveMenuItem(', 'public static boolean isWalletAvailable(', 'public static List<AttachMenuBotInfo> getAttachMenuBotItems(', 'private static LaunchActivity findLaunchActivity(', 'public static boolean hasArchivedChats('))
    methods=(records+renderer+relevant).replace('app.exteraless.plugins.menus.MenuInjector.','MenuInjector.')
    item=re.sub(r'(?m)^(?:package|import) .*;\n','',(JAVA/'MainMenuItem.java').read_text(encoding='utf-8')).replace('public enum MainMenuItem','enum MainMenuItem')
    fixture=FIX.read_text(encoding='utf-8').replace('//PRODUCTION_METHODS',methods).replace('//PRODUCTION_ITEM',item)
    for key,marker in (('string','STRINGS'),('drawable','DRAWABLES')):
        names=sorted(set(re.findall(r'R\.'+key+r'\.(\w+)',fixture))-{'class'})
        fixture=fixture.replace('//'+marker,'\n'.join(f'static final int {n}={i};' for i,n in enumerate(names,1)))
    out=tmp_path_factory.mktemp('actual-overflow-actions');path=out/FIX.name;path.write_text(fixture,encoding='utf-8')
    subprocess.run([javac,'-encoding','UTF-8','-d',str(out),str(path)],check=True,timeout=30)
    return java,out

@pytest.mark.parametrize('scenario',[
    'trailing-wallet','between-unavailable','omitted-tail','leading-repeated','all-empty','skips','bots','bots-leading',
    'no-fragment','plugin-fallback','plugin-public-fallback','plugin-click','plugin-public-click','plugin-long','plugin-public-long','plugin-invalid',
    'null-target','null-context','archive-custom','archive-default','provider-failure','ordinary-long','existing',
]+['bot-unavailable-'+s for s in ('filtered','null-list','no-launch','empty-list','null-data')])
def test_main_menu_overflow_actions(overflow_classes,tmp_path,scenario):
    java,out=overflow_classes
    subprocess.run([java,'-ea','-cp',str(out),'MainMenuOverflowActionsFixture',scenario],cwd=tmp_path,check=True,timeout=15)
    assert list(tmp_path.iterdir())==[], 'synthetic menu never writes user files'
