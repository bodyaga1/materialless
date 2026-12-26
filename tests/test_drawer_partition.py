"""Exercise the complete real drawer partition coordinator; no Android runtime or Gson needed."""
import shutil
import subprocess
from pathlib import Path
import pytest

ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java'
DRAWER=JAVA/'app/exteraless/drawer'
FIX=ROOT/'tests/settings/DrawerPartitionFixture.java'

@pytest.fixture(scope='module')
def drawer_classes(tmp_path_factory):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java:pytest.skip('JDK required')
    out=tmp_path_factory.mktemp('actual-drawer-partition')
    def stub(name,source):
        file=out/Path(*name.split('.')).with_suffix('.java');file.parent.mkdir(parents=True,exist_ok=True)
        file.write_text('package '+name.rsplit('.',1)[0]+';\n'+source,encoding='utf-8');return file
    # Stub only persistent setting and bottom bar visibility. The full actual
    # MainMenuLayout and registry compile and run unmodified.
    config=stub('tw.nekomimi.nekogram.config.ConfigItem', '''public final class ConfigItem {
        private String value=""; private int writes; private static Thread owner;
        private static final java.util.List<ConfigItem> items=new java.util.ArrayList<>();
        public ConfigItem(){items.add(this);} public static void markOwner(){owner=Thread.currentThread();}
        public static void assertOwner(){if(owner!=null&&Thread.currentThread()!=owner)throw new AssertionError("config accessed off test owner");}
        public String String(){assertOwner();return value;} public void setConfigString(String text){assertOwner();value=text;writes++;}
        public int getWrites(){return writes;} public static void resetWrites(){for(ConfigItem item:items)item.writes=0;}
    }''')
    appearance=stub('app.exteraless.appearance.AppearanceConfig','''import tw.nekomimi.nekogram.config.ConfigItem;
        public final class AppearanceConfig { public static final ConfigItem mainMenuLayout=new ConfigItem(); public static void ensureLoaded(){ConfigItem.assertOwner();} }
    ''')
    navigation=stub('org.telegram.ui.MainTabsLayout','''public final class MainTabsLayout {
        public static boolean hidden,fail; public static boolean isBottomNavigationHidden(){if(fail)throw new IllegalStateException("synthetic navigation state unavailable");return hidden;}
    }''')
    sources=[FIX,DRAWER/'MainMenuLayout.java',DRAWER/'MainMenuItem.java',config,appearance,navigation]
    subprocess.run([javac,'-encoding','UTF-8','-d',str(out),*map(str,sources)],check=True,timeout=30)
    return java,out

@pytest.mark.parametrize('scenario',[
    'parse-overlap','parse-nav','save-dirty','save-nav','default','toggle','raw-text','random',
    'pair','pair-nav','visible','visible-empty','visible-empty-nav','visible-default',
    'hidden','hidden-nav','hidden-empty','hidden-default','absent',
])
def test_drawer_partition(drawer_classes,tmp_path,scenario):
    java,out=drawer_classes
    subprocess.run([java,'-ea','-cp',str(out),'DrawerPartitionFixture',scenario],cwd=tmp_path,check=True,timeout=15)
    assert list(tmp_path.iterdir())==[], 'synthetic drawer config never writes user files'
