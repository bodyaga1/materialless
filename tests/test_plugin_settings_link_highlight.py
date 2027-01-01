"""Exercise settings-link scrolling against rebinding and retired screens."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block

MAIN = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/plugins/ui"


@unittest.skipUnless(shutil.which("java"), "JDK required")
class PluginSettingsLinkHighlight(unittest.TestCase):
    def run_scenario(self, scenario):
        source = (MAIN / "PluginSettingsActivity.java").read_text()
        methods = java_block(source, "private void scrollToTargetSetting()")
        if "private int findTargetSettingPosition(" in source:
            methods += "\n" + java_block(source, "private int findTargetSettingPosition(")
        harness = r'''
import java.util.*;
class HighlightProbe {
    static class JSONObject extends HashMap<String,String> {}
    static class UItem {final int id; UItem(int id){this.id=id;}}
    static class PluginsController {static class SettingsAdmission {}}
    static class RecyclerView {static final int NO_POSITION=-1;}
    static class RecyclerListView {interface IntReturnCallback {int run();}}
    static class UniversalRecyclerView extends RecyclerListView {
        final UniversalAdapter adapter=new UniversalAdapter();
        int highlighted=-1,calls; IntReturnCallback pending;
        void highlightRow(IntReturnCallback get){calls++;pending=get;highlighted=get.run();}
    }
    class LayoutManager {int last=-1;void scrollToPositionWithOffset(int pos,int offset){last=pos;}}
    static class UniversalAdapter {
        final List<UItem> rows=new ArrayList<>();
        int getItemCount(){return rows.size();} UItem getItem(int i){return rows.get(i);}
    }
    static class AndroidUtilities {
        static final Deque<Runnable> jobs=new ArrayDeque<>();
        static int dp(int n){return n;}static void runOnUIThread(Runnable r,int delay){jobs.add(r);}
        static void drain(){while(!jobs.isEmpty())jobs.remove().run();}
    }
    UniversalRecyclerView listView=new UniversalRecyclerView();
    LayoutManager layoutManager=new LayoutManager();
    PluginsController.SettingsAdmission settingsAdmission=new PluginsController.SettingsAdmission();
    boolean isFinished;
    String targetSetting="setting-alias";
    final IdentityHashMap<UItem,JSONObject> rowsByItem=new IdentityHashMap<>();
    JSONObject rowOf(UItem item){return rowsByItem.get(item);}
    static String optNonEmpty(JSONObject row,String key){return row.get(key);}
    void add(int id,String key,String alias){
        UItem item=new UItem(id);JSONObject row=new JSONObject();row.put("key",key);row.put("link_alias",alias);
        listView.adapter.rows.add(item);rowsByItem.put(item,row);
    }
    void replace(){listView.adapter.rows.clear();rowsByItem.clear();}
    // METHODS
    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    static HighlightProbe start(){
        var f=new HighlightProbe();f.add(1,"target","setting-alias");f.add(2,"other",null);
        f.scrollToTargetSetting();expect(f.layoutManager.last==0&&f.targetSetting==null,"initial deep-link scroll failed");return f;
    }
    static void moving(){
        var f=start();f.replace();f.add(2,"other",null);f.add(1,"target","setting-alias");
        AndroidUtilities.drain();expect(f.listView.highlighted==1&&f.layoutManager.last==1,"delayed highlight/scroller selected a different row after rebind");
        // The RecyclerView can defer a highlight until another layout.
        f.replace();f.add(1,"target","setting-alias");f.add(2,"other",null);
        expect(f.listView.pending.run()==0,"deferred highlight retained an old index");
        f.replace();f.add(3,"different","setting-alias");
        expect(f.listView.pending.run()==RecyclerView.NO_POSITION,"replacement row inherited the old target");
    }
    static void retired(){
        var destroyed=start();destroyed.isFinished=true;AndroidUtilities.drain();expect(destroyed.listView.calls==0,"destroyed screen was highlighted");
        var replaced=start();var old=replaced.listView;replaced.listView=new UniversalRecyclerView();replaced.add(1,"target","setting-alias");
        AndroidUtilities.drain();expect(old.calls==0&&replaced.listView.calls==0,"replacement view was highlighted by an old callback");
        var owner=start();owner.settingsAdmission=new PluginsController.SettingsAdmission();AndroidUtilities.drain();expect(owner.listView.calls==0,"new settings owner was highlighted by an old callback");
    }
    static void gone(){
        var f=start();f.replace();f.add(2,"other",null);AndroidUtilities.drain();expect(f.listView.calls==0,"removed target highlighted an unrelated row");
    }
    public static void main(String[] args){switch(args[0]){case "moving" -> moving();case "retired" -> retired();case "gone" -> gone();}}
}
'''
        with tempfile.TemporaryDirectory() as tmp:
            java = Path(tmp) / "HighlightProbe.java"
            java.write_text(harness.replace("// METHODS", methods))
            result = subprocess.run(["java", str(java), scenario], text=True, capture_output=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_rebound_row_highlight_tracks_the_actual_target(self):
        self.run_scenario("moving")

    def test_destroyed_view_or_replaced_owner_does_not_highlight(self):
        self.run_scenario("retired")

    def test_removed_target_does_not_highlight_other_setting(self):
        self.run_scenario("gone")


if __name__ == "__main__":
    unittest.main()
