"""Existing compatibility API: UI callers queue locally guarded work; others complete inline."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

PLUGINS = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/plugins"


@pytest.mark.skipif(not shutil.which("java"), reason="JDK needed")
def test_rescan_thread_handoff_and_terminal_completion(tmp_path):
    controller = (PLUGINS / "PluginsController.java").read_text()
    engine = (PLUGINS / "PythonPluginsEngine.java").read_text()
    methods = "\n".join(java_block(controller, signature) for signature in
                        ("public void rescanPlugins(Runnable", "private static void runRescanAsCaller("))
    harness = """
class Rescan {
    public static void main(String[] args) {
        PythonPluginsEngine e=PythonPluginsEngine.getInstance();
        PluginsController c=PluginsController.getInstance();
        final int[] callbacks={0};
        Runnable done=()->{
            assert "plugin".equals(PluginRuntime.owner) && c.scans==callbacks[0]+1;
            callbacks[0]++;
        };
        for(boolean fail:new boolean[]{false,true}){
            c.fail=fail;
            PluginRuntime.owner="plugin";
            e.main=true;
            e.loadPlugins(done);
            assert e.work!=null && AndroidUtilities.ui==null && c.scans==callbacks[0];
            PluginRuntime.owner="engine-previous";
            e.work.run();
            assert "engine-previous".equals(PluginRuntime.owner) && c.scans==callbacks[0]+1;
            PluginRuntime.owner="ui-previous";
            AndroidUtilities.ui.run();
            AndroidUtilities.ui=null;
            assert "ui-previous".equals(PluginRuntime.owner) && c.scans==callbacks[0];
            e.main=false;
            PluginRuntime.owner="plugin";
            e.loadPlugins(done);
            assert c.scans==callbacks[0] && AndroidUtilities.ui==null;
        }
        assert c.scans==4 && callbacks[0]==4;
    }
}
class PluginRuntime {
    static String owner;
    static String enter(String id){String previous=owner;owner=id;return previous;}
    static void exit(String previous){owner=previous;}
}
class PluginSinkGate {static String callingPlugin(){return PluginRuntime.owner;}}
class AndroidUtilities {static Runnable ui;static void runOnUIThread(Runnable r){assert ui==null;ui=r;}}
class FileLog {static void e(String m,Throwable e){}}
class PluginsController {
    static final PluginsController instance=new PluginsController();
    static PluginsController getInstance(){return instance;}
    int scans;boolean fail;
    void rescanPlugins(){
        assert "plugin".equals(PluginRuntime.owner);
        scans++;if(fail)throw new RuntimeException("scan unavailable");
    }
    // CONTROLLER
}
class PythonPluginsEngine {
    static final PythonPluginsEngine instance=new PythonPluginsEngine();
    static PythonPluginsEngine getInstance(){return instance;}
    static boolean main;Runnable work;
    static boolean isMainThread(){return main;}
    void runOnEngine(Runnable job){work=job;}
    // ENGINE
}
"""
    path = tmp_path / "Rescan.java"
    path.write_text(harness.replace("// CONTROLLER", methods).replace(
        "// ENGINE", java_block(engine, "public void loadPlugins(Object")))
    subprocess.run(["java", "-ea", str(path)], check=True, timeout=30)
