"""Exercise the journal UI's production row construction and bound actions."""
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import unittest

from java_source import java_block

MAIN = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/plugins"


def run_java(source, name, *args):
    with tempfile.TemporaryDirectory() as tmp:
        java = Path(tmp) / (name + ".java")
        java.write_text(source)
        result = subprocess.run(["java", str(java), *args], text=True, capture_output=True, timeout=30)
        if result.returncode:
            raise AssertionError(result.stdout + result.stderr)


@unittest.skipUnless(shutil.which("java"), "JDK required")
class PluginActivityLogRows(unittest.TestCase):
    def run_rows(self, scenario):
        source = (MAIN / "ui/PluginActivityLogActivity.java").read_text()
        methods = [java_block(source, name) for name in (
            "private void fillItems(", "private void fillSearch(", "private boolean matches(",
            "private static boolean contains(", "private CharSequence describe(",
            "private static String shortPath(", "private CharSequence fullDetail(",
            "private CharSequence countAndTime(", "private Map<String, int[]> collectProfile(",
            "private CharSequence categoryTitle(", "private boolean onItemLongClick(", "private void onItemClick(",
            "private void clearJournal(",
        )]
        for optional in ("private record EntryKey(", "private void addEntry("):
            if optional in source:
                methods.append(java_block(source, optional))
        fields = re.search(r"private final Set<[^>]+> expanded = new HashSet<>\(\);", source).group()
        strings = sorted(set(re.findall(r"R\.string\.(\w+)", source)))
        resources = "static class R { static class string {" + ";".join(
            f"static final int {name} = {i}" for i, name in enumerate(strings, 1)
        ) + ";} static class raw {static final int copy=1, done=2;} }"
        harness = r'''
import java.util.*;
import java.text.SimpleDateFormat;
class JournalRows {
    static class View {}
    static class PluginAuditJournal {
        static final List<Entry> contents = new ArrayList<>();
        static class Entry {
            long ts; String pluginId="demo", event, category, detail, stack; boolean allowed; int count;
            Entry(long ts,String event,String category,String detail,boolean allowed,int count) {
                this.ts=ts; this.event=event; this.category=category; this.detail=detail; this.allowed=allowed; this.count=count;
            }
        }
        static List<Entry> merged(String pluginId){return new ArrayList<>(contents);}
    }
    static class PythonPluginsEngine {
        static PythonPluginsEngine getInstance(){return new PythonPluginsEngine();}
        void forgetAudit(String id){PluginAuditJournal.contents.clear();}
    }
    static class LocaleController {
        static LocaleController getInstance(){return new LocaleController();}
        SimpleDateFormat getFormatterDayWithSeconds(){return new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT);}
        SimpleDateFormat getFormatterDay(){return new SimpleDateFormat("HH:mm:ss", Locale.ROOT);}
        static String formatString(int key, Object... args){return key+":"+Arrays.toString(args);}
    }
    static class PluginPermissions {static final int NETWORK=1,FILES=2;}
    static class PluginPermissionsActivity {static String titleOf(int type){return "category:"+type;}}
    static String getString(int resource){return "resource:"+resource;}
    static class AndroidUtilities {static String clipboard; static void addToClipboard(String value){clipboard=value;}}
    static class BulletinFactory {
        static BulletinFactory of(JournalRows f){return new BulletinFactory();}
        BulletinFactory createSimpleBulletin(int id,String text){return this;}
        void show(){}
    }
    static class UItem {
        int id; CharSequence text,textValue; Object object,object2; boolean red,shadow;
        UItem(int id,CharSequence text,CharSequence value){this.id=id;this.text=text;textValue=value;}
        static UItem asHeader(CharSequence text){return new UItem(0,text,null);}
        static UItem asShadow(CharSequence text){var i=new UItem(0,text,null);i.shadow=true;return i;}
        static UItem asButton(int id,CharSequence text){return new UItem(id,text,null);}
        static UItem asButton(int id,CharSequence text,CharSequence value){return new UItem(id,text,value);}
        static UItem asSettingsCell(int id,CharSequence text,CharSequence value){return new UItem(id,text,value);}
        UItem setEnabled(boolean enabled){return this;}
        UItem red(){red=true;return this;}
    }
    class UniversalAdapter {
        final ArrayList<UItem> items=new ArrayList<>();
        void update(boolean animated){items.clear();fillItems(items,this);}
    }
    class UniversalRecyclerView {final UniversalAdapter adapter=new UniversalAdapter();}
    static final int ID_CLEAR=1,ID_ENTRY_BASE=100, MAX_ROWS=120, MAX_SEARCH_ROWS=500;
    final String pluginId="demo";
    final UniversalRecyclerView listView=new UniversalRecyclerView();
    String searchQuery;
    // FIELDS
    // METHODS
    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    static PluginAuditJournal.Entry entry(long t,String event,String category,String detail,boolean allowed,int count){
        return new PluginAuditJournal.Entry(t,event,category,detail,allowed,count);
    }
    void refresh(){listView.adapter.update(false);}
    List<UItem> rows(){return listView.adapter.items.stream().filter(i->i.id>=ID_ENTRY_BASE).toList();}
    UItem row(String text){return rows().stream().filter(i->i.text.toString().contains(text)).findFirst().orElseThrow();}
    void expand(UItem item){onItemClick(item,null,0,0,0);}
    boolean copy(UItem item){return onItemLongClick(item,null,0,0,0);}
    void expectDetailsAfter(UItem item,String detail){
        int pos=listView.adapter.items.indexOf(item);
        UItem next=listView.adapter.items.get(pos+1);
        expect(next.shadow && next.text!=null && next.text.toString().contains(detail),"expanded details not attached to the selected event");
    }
    static void coalescing(){
        var f=new JournalRows();
        // 'code' has one human-readable title for both compile and exec.
        PluginAuditJournal.contents.add(entry(1000,"compile","code","sample A",true,3));
        PluginAuditJournal.contents.add(entry(2000,"exec","code","sample B",false,1));
        f.refresh();var rows=f.rows();
        expect(rows.size()==2,"distinct events collapsed into the same row");
        expect(rows.get(0).red && !rows.get(1).red,"allowed and denied state conflated");
        expect(rows.get(1).textValue.toString().contains("[3]"),"journal-provided repeat count lost");
        f.expand(rows.get(0));f.expectDetailsAfter(f.rows().get(0),"sample B");
        f.expand(f.rows().get(1));f.expectDetailsAfter(f.rows().get(1),"sample A");
    }
    static void identity(){
        var f=new JournalRows();
        PluginAuditJournal.contents.add(entry(1000,"A","other","target-A",true,1));
        PluginAuditJournal.contents.add(entry(2000,"B","other","target-B",true,1));
        f.refresh();var oldB=f.row("target-B");
        // Before the tap, the journal ring rotates. B is still present but its index has changed.
        PluginAuditJournal.contents.remove(0);
        PluginAuditJournal.contents.add(entry(3000,"C","other","target-C",true,1));
        expect(f.copy(oldB)&&AndroidUtilities.clipboard.contains("target-B")&&!AndroidUtilities.clipboard.contains("target-C"),"long press copied a different event after a journal change");
        f.expand(oldB);f.expectDetailsAfter(f.row("target-B"),"target-B");
        // Search and re-render retain the expansion for B, not its previous numeric index.
        f.searchQuery="target-b";f.refresh(); f.expectDetailsAfter(f.row("target-B"),"target-B");
        f.searchQuery=null;f.refresh();f.expectDetailsAfter(f.row("target-B"),"target-B");
        PluginAuditJournal.contents.remove(0);
        PluginAuditJournal.contents.add(entry(4000,"D","other","target-D",true,1));
        f.refresh();
        expect(f.expanded.isEmpty(),"the expansion of an evicted entry survived");
        f.expand(f.row("target-C"));
        f.clearJournal();
        expect(f.expanded.isEmpty(),"clear left a stale expanded item");
        PluginAuditJournal.contents.add(entry(5000,"E","other","target-E",true,1));f.refresh();
        expect(f.expanded.isEmpty(),"new entry inherited an unrelated expansion");
    }
    public static void main(String[] args){if(args[0].equals("coalescing"))coalescing();else identity();}
}
'''
        run_java(harness.replace("// FIELDS", resources + "\n" + fields).replace("// METHODS", "\n".join(methods)),
                 "JournalRows", scenario)

    def test_denials_and_distinct_events_keep_own_row(self):
        self.run_rows("coalescing")

    def test_tap_copy_search_and_clear_do_not_retarget_after_journal_rotation(self):
        self.run_rows("identity")

    def test_java_journal_entries_are_a_snapshot(self):
        source = (MAIN / "PluginAuditJournal.java").read_text()
        methods = "\n".join(java_block(source, name) for name in (
            "public static final class Entry", "public static void record(String pluginId, String event, String category,",
            "public static List<Entry> entries(",
        ))
        # The second overload is the actual recorder; extract it separately after the first.
        first = source.index("public static void record(String pluginId, String event, String category,")
        second = source.index("public static void record(String pluginId, String event, String category,", first + 1)
        methods += "\n" + java_block(source[second - 4:], "public static void record(String pluginId, String event, String category,")
        harness = r'''
import java.util.*;
class JournalSnapshot {
    static final int LIMIT=200;
    static final ArrayDeque<Entry> ENTRIES=new ArrayDeque<>(LIMIT);
    static final Map<String, Map<String,int[]>> PROFILE=new HashMap<>();
    // METHODS
    public static void main(String[] args){
        record("demo","event","other","sample",true);
        List<Entry> read=entries("demo");
        record("demo","event","other","sample",true);
        if(read.get(0).count!=1)throw new AssertionError("previous read changed while UI builds its rows");
        List<Entry> next=entries("demo");
        if(next.get(0).count!=2)throw new AssertionError("current read lost repeat count");
        next.get(0).count=999;
        if(entries("demo").get(0).count!=2)throw new AssertionError("caller changed the journal's live repeat count");
    }
}
'''
        run_java(harness.replace("// METHODS", methods), "JournalSnapshot")


if __name__ == "__main__":
    unittest.main()
