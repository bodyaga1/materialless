"""Registry refresh must rebind a disabled plugin's delete delegate."""
from pathlib import Path
import subprocess
import shutil
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless/plugins'

@pytest.mark.skipif(shutil.which('java') is None, reason='JDK required')
def test_disabled_plugin_cell_rebinds_new_registration(tmp_path):
    cell=(ROOT/'ui/components/PluginCell.java').read_text()
    factory=java_block(cell,'public static final class Factory')
    compare=java_block(cell,'boolean sameContent(Model other)')
    contents=java_block(factory,'public boolean contentsEquals(UItem first, UItem second)')
    probe=tmp_path/'Probe.java'
    probe.write_text('''
    class Probe {
        static class TextUtils {static boolean equals(Object a,Object b){return java.util.Objects.equals(a,b);}}
        static class Plugin {}
        static class Model {
            Plugin plugin;
            String name="Disabled",subtitle="1.0",description="Test",loadError,icon;
            boolean enabled,hasSettings,pinned,isNew,compact,quarantined;
            Model(Plugin plugin){this.plugin=plugin;}
    '''+compare+'''
        }
        static class UItem {Object object2;UItem(Model m){object2=m;}}
    '''+contents+'''
        public static void main(String[] args) {
            var p=new Probe();
            var old=new Plugin();var previous=new UItem(new Model(old));
            if(!p.contentsEquals(previous,new UItem(new Model(old))))throw new AssertionError("same row should stay bound");
            if(p.contentsEquals(previous,new UItem(new Model(new Plugin()))))throw new AssertionError("stale disabled delete delegate retained");
        }
    }''')
    subprocess.run(['java',str(probe)],check=True,timeout=30)
