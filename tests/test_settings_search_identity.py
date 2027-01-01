"""Run actual Pill/Glyph row builders, stable IDs and the production history wire format."""
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block

MAIN = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main"
JAVA = MAIN / "java"


def identity_methods():
    source = (JAVA / "tw/nekomimi/nekogram/helpers/SettingsHelper.java").read_text()
    if "private static int stableSettingsSearchGuid(" not in source:
        # The old implementation used uid + row position for every screen.
        return """
        static final int SEARCH_GUID_UNMAPPED=Integer.MIN_VALUE;
        static int stableSettingsSearchGuid(BaseNekoSettingsActivity f,int legacy,String key){return legacy;}
        public static boolean isAmbiguousLegacySearchGuid(int guid){return false;}
        """
    fields = "\n".join(re.findall(r"private static final int (?:SEARCH_GUID_UNMAPPED|PILL_STACK_HISTORY_V1|GLYPH_HISTORY_V1)\s*=\s*[^;]+;", source))
    return fields + "\n" + "\n".join(java_block(source, name) for name in (
        "private static int stableSettingsSearchGuid(", "public static boolean isAmbiguousLegacySearchGuid(",
    ))


def row_methods():
    pill = (JAVA / "app/exteraless/pillstack/PillStackSettingsActivity.java").read_text()
    glyph = (JAVA / "app/exteraless/settings/OpenExteraGlyphActivity.java").read_text()
    pill_fields = "\n".join(re.findall(r"private int \w+;", pill[:pill.index("public PillStackSettingsActivity()")]))
    glyph_fields = "\n".join(re.findall(r"private int \w+;", glyph[:glyph.index("public OpenExteraGlyphActivity()")]))
    config = (MAIN / "kotlin/app/exteraless/glyph/GlyphConfig.kt").read_text()
    values = re.findall(r'val (\w+) = addConfig\("([^"]+)"', config)
    config_fields = "\n".join(f'static final ConfigValue {name}=new ConfigValue("{key}");' for name, key in values)
    return (pill_fields, glyph_fields, config_fields, java_block(pill, "protected void updateRows()"),
            java_block(glyph, "protected void updateRows()"))


@unittest.skipUnless(shutil.which("java") and shutil.which("javac"), "JDK required")
class SettingsSearchIdentity(unittest.TestCase):
    def test_actual_rows_stay_stable_and_old_ambiguous_offsets_are_not_retargeted(self):
        pill_fields, glyph_fields, config, pill, glyph = row_methods()
        harness = r'''
import java.util.*;
class IdentityProbe {
    static class ConfigValue {String key;ConfigValue(String k){key=k;}String getKey(){return key;}}
    static class GlyphConfig {
        // CONFIG
    }
    static class PillType {static final PillType WEATHER=new PillType(1);final int id;PillType(int id){this.id=id;}}
    static class PillStackConfig {
        static final ArrayList<Integer> active=new ArrayList<>(),hidden=new ArrayList<>();
        static void sanitizePills(){}static List<Integer> getActivePills(){return active;}static List<Integer> getHiddenPills(){return hidden;}
    }
    static class RateInstances {static boolean add;static boolean canAddMore(){return add;}}
    static class BaseNekoSettingsActivity {
        int rowCount;HashMap<Integer,String> rowMapReverse=new HashMap<>();
        protected void updateRows(){rowCount=0;rowMapReverse.clear();}
        protected int addRow(){return rowCount++;}protected int addRow(String key){int result=rowCount++;rowMapReverse.put(result,key);return result;}
    }
    static class PillStackSettingsActivity extends BaseNekoSettingsActivity {
        final ArrayList<Integer> activePills=new ArrayList<>(),hiddenPills=new ArrayList<>();
        // PILL_FIELDS
        // PILL_ROWS
    }
    static class OpenExteraGlyphActivity extends BaseNekoSettingsActivity {
        // GLYPH_FIELDS
        // GLYPH_ROWS
    }
    // IDENTITY
    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    static Map<String,Integer> byKey(BaseNekoSettingsActivity f){
        Map<String,Integer> result=new HashMap<>();
        for(var e:f.rowMapReverse.entrySet())if(!e.getValue().endsWith("Header"))result.put(e.getValue(),25000+e.getKey());
        return result;
    }
    static PillStackSettingsActivity shape(int a,int h,boolean weather,boolean add){
        PillStackConfig.active.clear();PillStackConfig.hidden.clear();
        for(int i=0;i<a;i++)PillStackConfig.active.add(weather&&i==0?1:10+i);
        for(int i=0;i<h;i++)PillStackConfig.hidden.add(10000+i);
        RateInstances.add=add;var f=new PillStackSettingsActivity();f.updateRows();return f;
    }
    static Map<String,Integer> stable=new HashMap<>();static Set<Integer> ids=new HashSet<>();
    static void observe(BaseNekoSettingsActivity f,String namespace){
        for(var entry:byKey(f).entrySet()){
            int id=stableSettingsSearchGuid(f,entry.getValue(),entry.getKey());String name=namespace+":"+entry.getKey();
            expect(id!=SEARCH_GUID_UNMAPPED,"unmapped actual row: "+name);
            Integer previous=stable.putIfAbsent(name,id);
            if(previous==null)expect(ids.add(id),"actual rows share a GUID: "+name);
            else expect(previous==id,"history identity moved with row position: "+name);
            expect(!isAmbiguousLegacySearchGuid(id),"new stable id is quarantined: "+name);
        }
    }
    public static void main(String[] args){
        var glyph=new OpenExteraGlyphActivity();glyph.updateRows();observe(glyph,"glyph");
        Map<Integer,Set<String>> oldCandidates=new HashMap<>();
        for(var row:byKey(glyph).entrySet())oldCandidates.computeIfAbsent(row.getValue(),i->new HashSet<>()).add("glyph:"+row.getKey());
        for(int a=0;a<15;a++)for(int h=0;h<15;h++)for(boolean weather:new boolean[]{false,true})for(boolean add:new boolean[]{false,true}){
            var p=shape(a,h,weather,add);observe(p,"pill");
            for(var row:byKey(p).entrySet())oldCandidates.computeIfAbsent(row.getValue(),i->new HashSet<>()).add("pill:"+row.getKey());
        }
        expect(stable.size()==12&&ids.size()==12,"actual searchable rows missing or duplicate");
        Map<Integer,String> fixed=Map.of(25000,"pill:infiniteScrolling",25001,"glyph:OEGlyphEnabled",25003,"glyph:OEGlyphCalls",25004,"glyph:OEGlyphRecording");
        for(var e:fixed.entrySet()){
            expect(oldCandidates.get(e.getKey()).equals(Set.of(e.getValue())),"legacy alias not unique: "+e);
            expect(stable.get(e.getValue()).equals(e.getKey()),"unique legacy GUID changed: "+e);
        }
        for(int id:new int[]{25002,25005,25006})expect(oldCandidates.get(id).size()>1&&isAmbiguousLegacySearchGuid(id),"overlap not quarantined: "+id);
        // Actual row builder gives hiddenPills and addRate the same historical index
        // at different active/hidden counts. Verify the entire reserved legacy range.
        for(int offset=7;offset<1000;offset++){
            var hiddenHeader=shape(offset-4,1,false,true);var rate=shape(1,offset-6,false,true);
            expect(byKey(hiddenHeader).get("hiddenPills")==25000+offset,"old hidden header position changed");
            expect(byKey(rate).get("addRate")==25000+offset,"old add rate position changed");
            expect(isAmbiguousLegacySearchGuid(25000+offset),"dynamic ambiguous legacy id escaped: "+offset);
        }
        for(int id:new int[]{500,13022,26000,28010,29903,30000,31000,32000})expect(!isAmbiguousLegacySearchGuid(id),"unrelated old id quarantined: "+id);
    }
}
'''
        self.run_java(harness.replace("// CONFIG", config).replace("// PILL_FIELDS", pill_fields).replace("// GLYPH_FIELDS", glyph_fields)
                      .replace("// PILL_ROWS", pill).replace("// GLYPH_ROWS", glyph).replace("// IDENTITY", identity_methods()),
                      "IdentityProbe")

    def run_java(self, harness, name, scenario=None, wire=False):
        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp)
            sources = []
            if wire:
                for name_ in ("SerializedData", "AbstractSerializedData", "InputSerializedData", "OutputSerializedData", "TLDataSourceType"):
                    sources.append(str(JAVA / f"org/telegram/tgnet/{name_}.java"))
                for path, content in {
                    "org/telegram/tgnet/NativeByteBuffer.java":"package org.telegram.tgnet; public class NativeByteBuffer {}",
                    "org/telegram/messenger/BuildVars.java":"package org.telegram.messenger; public class BuildVars {public static boolean LOGS_ENABLED=false;}",
                    "org/telegram/messenger/FileLog.java":"package org.telegram.messenger; public class FileLog {public static void e(Object msg){}}",
                }.items():
                    target=tmp/path;target.parent.mkdir(parents=True,exist_ok=True);target.write_text(content);sources.append(str(target))
            java = tmp / (name + ".java")
            java.write_text(harness)
            compile_result = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp), *sources, str(java)], text=True, capture_output=True, timeout=30)
            self.assertEqual(compile_result.returncode,0,compile_result.stdout+compile_result.stderr)
            result = subprocess.run(["java", "-cp", str(tmp), name, *([scenario] if scenario else [])], text=True, capture_output=True, timeout=30)
            self.assertEqual(result.returncode,0,result.stdout+result.stderr)

    def run_history(self, scenario):
        profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
        # Read the six actual native constructor IDs, not copies of expected constants.
        native_rows = ("PrivacyP2P", "ArchiveAndMute", "TerminateAllSessions",
                       "LinkDesktopDevice", "PauseMusicOnMedia", "LiteOptionsBlur2")
        native_ids = []
        for name in native_rows:
            match = re.search(r"new SearchResult\(\s*(0x[0-9A-Fa-f]+|[0-9]+)(?:\s*/\*[^*]*\*/)?\s*,\s*getString\(R\.string\." + name + r"\)", profile)
            self.assertIsNotNone(match, f"Native search row not found: {name}")
            native_ids.append(f'Map.entry("{name}", {match[1]})')
        messages = (JAVA / "org/telegram/messenger/MessagesController.java").read_text()
        utility = (JAVA / "org/telegram/messenger/Utilities.java").read_text()
        result = java_block(profile, "public static class SearchResult {")
        faq = java_block(messages, "public static class FaqSearchResult {")
        methods = "\n".join(java_block(profile, name) for name in (
            "private void updateSearchArray()", "public void addRecent(Object object)", "private int getNum(Object o)",
        ))
        hex_methods = "\n".join(java_block(utility, name) for name in ("public static String bytesToHex(", "public static byte[] hexToBytes("))
        harness = r'''
import java.util.*;
import org.telegram.tgnet.SerializedData;
class HistoryIdentityProbe {
    static class INavigationLayout {}
    static class AndroidUtilities {static void scrollToFragmentRow(INavigationLayout l,String row){}}
    static class Utilities {static final char[] hexArray="0123456789ABCDEF".toCharArray();
        // HEX
    }
    static class BaseNekoSettingsActivity {}
    static class PillStackSettingsActivity extends BaseNekoSettingsActivity {}
    static class OpenExteraGlyphActivity extends BaseNekoSettingsActivity {}
    static class SettingsHelper {
        // IDENTITY
    }
    // RESULT
    static class MessagesController {
        // FAQ
        static final Prefs prefs=new Prefs();static Prefs getGlobalMainSettings(){return prefs;}
    }
    static class Prefs {
        Set<String> history=new LinkedHashSet<>();int writes;
        Set<String> getStringSet(String key,Set<String> def){if(!key.equals("settingsSearchRecent2"))throw new AssertionError("schema changed");return history;}
        Prefs edit(){return this;}Prefs putStringSet(String key,Set<String> values){history=new LinkedHashSet<>(values);return this;}
        boolean commit(){writes++;return true;}
    }
    private SearchResult[] searchArray;private ArrayList<Object> recentSearches=new ArrayList<>();boolean searchWas;
    boolean isCurrentOwner(){return true;}void notifyDataSetChanged(){}
    // METHODS
    static final int PILL_V1=0x8D110000, GLYPH_V1=0x8D120000;
    static SearchResult row(int id,String title){return new SearchResult(id,title,1,()->{});}
    static String history(int id,int num){var r=row(id,"old title");r.num=num;return r.toString();}
    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    List<Integer> ids(){return recentSearches.stream().filter(r->r instanceof SearchResult).map(r->((SearchResult)r).guid).toList();}
    static void wire(){
        for(int guid:new int[]{PILL_V1|1, GLYPH_V1|3, 25000}){
            String str=history(guid,7);var bytes=Utilities.hexToBytes(str);var wire=new SerializedData(bytes);
            expect(bytes.length==12&&wire.readInt32(true)==7&&wire.readInt32(true)==1&&wire.readInt32(true)==guid&&wire.remaining()==0,"signed ID changed on real wire");
        }
        var f=new HistoryIdentityProbe();var stable=row(GLYPH_V1|1,"Übersetzt");f.searchArray=new SearchResult[]{stable};f.addRecent(stable);
        var another=new HistoryIdentityProbe();another.searchArray=new SearchResult[]{row(GLYPH_V1|1,"Переведено")};another.updateSearchArray();
        expect(another.ids().equals(List.of(GLYPH_V1|1)),"stable negative ID did not restore across language");
    }
    static void migration(){
        var f=new HistoryIdentityProbe();
        // Simulate unique rows, positive overlap rows that must never restore,
        // and a duplicate ID from any other current screen.
        f.searchArray=new SearchResult[]{row(25000,"infinite"),row(25001,"enabled"),row(25003,"calls"),row(25004,"recording"),row(42,"other"),
            row(25002,"unsafe old collision"),row(25005,"unsafe old collision"),row(25006,"unsafe old collision"),row(25011,"unsafe dynamic row"),
            row(25999,"unsafe far dynamic row"),row(77,"duplicate A"),row(77,"duplicate B"),row(PILL_V1|1,"active"),row(GLYPH_V1|1,"message")};
        var prefs=MessagesController.prefs;
        for(int guid:new int[]{25002,25005,25006,25011,25999,77,1234567})prefs.history.add(history(guid,10));
        prefs.history.add(history(25000,4));prefs.history.add(history(25001,3));prefs.history.add(history(25003,2));prefs.history.add(history(25004,1));
        prefs.history.add(history(42,0));prefs.history.add(history(PILL_V1|1,5));prefs.history.add(history(GLYPH_V1|1,6));
        var faq=new MessagesController.FaqSearchResult("FAQ",new String[]{"Settings","Privacy"},"https://example.invalid/faq");faq.num=7;prefs.history.add(faq.toString());
        var original=new LinkedHashSet<>(prefs.history);
        f.updateSearchArray();expect(f.ids().equals(List.of(42,25004,25003,25001,25000,PILL_V1|1,GLYPH_V1|1)),"ambiguous/unknown GUID restored or unique history lost: "+f.ids());
        var restored=(MessagesController.FaqSearchResult)f.recentSearches.get(7);
        expect(restored.title.equals(faq.title)&&Arrays.equals(restored.path,faq.path)&&restored.url.equals(faq.url)&&prefs.writes==0&&prefs.history.equals(original),"FAQ data or read-only migration changed");
        f.addRecent(null);f.addRecent(123);
        expect(prefs.history.equals(original)&&prefs.writes==0,"invalid interaction rewrote legacy preferences");
        var click=(SearchResult)f.recentSearches.get(6);
        f.addRecent(click);
        expect(f.ids().equals(List.of(GLYPH_V1|1,42,25004,25003,25001,25000,PILL_V1|1)),"valid click did not preserve history order");
        expect(prefs.writes==1&&prefs.history.size()==8&&prefs.history.contains(restored.toString()),"valid click failed to clean only stale history");
        for(Object entry:f.recentSearches)expect(prefs.history.contains(entry.toString()),"valid click lost serialized history");
    }
    static void repeat(){
        var f=new HistoryIdentityProbe();var a=row(PILL_V1|1,"active");var b=row(GLYPH_V1|1,"message");f.searchArray=new SearchResult[]{a,b,row(42,"other")};
        var prefs=MessagesController.prefs;prefs.history.add(history(a.guid,8));prefs.history.add(history(b.guid,4));prefs.history.add(history(a.guid,2));prefs.history.add(history(42,3));
        f.updateSearchArray();expect(f.ids().equals(List.of(a.guid,42,b.guid))&&a.num==2,"duplicate history did not keep newest stable id once");
        f.addRecent(b);expect(f.ids().equals(List.of(b.guid,a.guid,42))&&prefs.history.size()==3,"repeat click lost distinct result or added duplicate");
    }
    static void malformed(){
        var f=new HistoryIdentityProbe();var stable=row(PILL_V1|1,"active");f.searchArray=new SearchResult[]{stable,row(42,"other")};
        var prefs=MessagesController.prefs;String record=history(stable.guid,1);prefs.history.add(record+"0000");prefs.history.add(history(42,2).substring(0,20));
        f.updateSearchArray();expect(f.ids().isEmpty(),"malformed history opened a result");
    }
    static final Map<String,Integer> NATIVE_IDS=Map.ofEntries(
        // NATIVE_IDS
    );
    static HistoryIdentityProbe nativeConfig(boolean archive,boolean blur){
        var f=new HistoryIdentityProbe();
        var rows=new ArrayList<SearchResult>();
        rows.add(row(42,"other"));
        for(String name:List.of("PrivacyP2P","ArchiveAndMute","TerminateAllSessions","LinkDesktopDevice","PauseMusicOnMedia","LiteOptionsBlur2")){
            if(name.equals("ArchiveAndMute")&&!archive || name.equals("LiteOptionsBlur2")&&!blur)continue;
            rows.add(row(NATIVE_IDS.get(name),name));
        }
        f.searchArray=rows.toArray(new SearchResult[0]);
        return f;
    }
    List<String> names(){return recentSearches.stream().filter(r->r instanceof SearchResult).map(r->((SearchResult)r).searchTitle).toList();}
    static void nativeLegacy(){
        var prefs=MessagesController.prefs;
        // Ambiguous old records must never be treated as the only current matching row.
        for(int guid:new int[]{121,122,326})expect(SettingsHelper.isAmbiguousLegacySearchGuid(guid),"legacy native id not quarantined: "+guid);
        for(int guid:new int[]{120,123,325,327})expect(!SettingsHelper.isAmbiguousLegacySearchGuid(guid),"unrelated native id quarantined: "+guid);
        for(int guid:new int[]{121,122,326})prefs.history.add(history(guid,0));
        prefs.history.add(history(42,1));
        var faq=new MessagesController.FaqSearchResult("FAQ",new String[]{"Privacy"},"https://example.invalid/faq");faq.num=2;
        prefs.history.add(faq.toString());var original=new LinkedHashSet<>(prefs.history);
        for(boolean archive:new boolean[]{false,true})for(boolean blur:new boolean[]{false,true}){
            var f=nativeConfig(archive,blur);f.updateSearchArray();
            expect(f.ids().equals(List.of(42)),"legacy native ID wrongly restored with archive="+archive+", blur="+blur+": "+f.names());
            expect(f.recentSearches.size()==2&&((MessagesController.FaqSearchResult)f.recentSearches.get(1)).url.equals(faq.url),"FAQ lost");
            expect(prefs.history.equals(original)&&prefs.writes==0,"read-only history changed");
        }
    }
    static void nativeNew(){
        var prefs=MessagesController.prefs;
        var faq=new MessagesController.FaqSearchResult("FAQ",new String[]{"Privacy"},"https://example.invalid/faq");faq.num=9;
        prefs.history.add(faq.toString());
        var rich=nativeConfig(true,true);rich.updateSearchArray();
        for(var result:rich.searchArray){
            expect(!SettingsHelper.isAmbiguousLegacySearchGuid(result.guid),"new native GUID quarantined: "+result.searchTitle);
            rich.addRecent(result);
        }
        var order=List.of("LiteOptionsBlur2","PauseMusicOnMedia","LinkDesktopDevice","TerminateAllSessions","ArchiveAndMute","PrivacyP2P","other");
        expect(rich.names().equals(order),"clicking actual native results merged distinct rows: "+rich.names());
        var original=new LinkedHashSet<>(prefs.history);int writes=prefs.writes;
        var limited=nativeConfig(false,false);limited.updateSearchArray();
        var limitedOrder=List.of("PauseMusicOnMedia","LinkDesktopDevice","TerminateAllSessions","PrivacyP2P","other");
        expect(limited.names().equals(limitedOrder),"unavailable conditional rows restored as another settings target: "+limited.names());
        expect(prefs.history.equals(original)&&prefs.writes==writes,"limited read discarded history");
        var restored=nativeConfig(true,true);restored.updateSearchArray();
        expect(restored.names().equals(order),"conditional rows not restored when available again");
        // New clicks made without the optional rows must survive reappearance of the optional rows.
        limited.addRecent(limited.searchArray[3]); // LinkDesktopDevice, existing item, move to front
        var next=nativeConfig(true,true);next.updateSearchArray();
        expect(next.names().equals(List.of("LinkDesktopDevice","PauseMusicOnMedia","TerminateAllSessions","PrivacyP2P","other")),"limited click retargeted after optional rows appeared: "+next.names());
        expect(next.recentSearches.size()==6&&((MessagesController.FaqSearchResult)next.recentSearches.get(5)).url.equals(faq.url),"FAQ lost on new click");
    }
    public static void main(String[] args){switch(args[0]){case "wire"->wire();case "migration"->migration();case "repeat"->repeat();case "malformed"->malformed();case "native_legacy"->nativeLegacy();case "native_new"->nativeNew();}}
}
'''
        self.run_java(harness.replace("// IDENTITY", identity_methods()).replace("// HEX", hex_methods)
                      .replace("// RESULT", result).replace("// FAQ", faq).replace("// METHODS", methods)
                      .replace("// NATIVE_IDS", ", ".join(native_ids)),
                      "HistoryIdentityProbe", scenario, wire=True)

    def test_real_wire_round_trip_preserves_signed_ids_and_language_change(self):
        self.run_history("wire")

    def test_migration_preserves_unique_and_faq_never_ambiguous(self):
        self.run_history("migration")

    def test_duplicate_serialized_history_keeps_latest_once(self):
        self.run_history("repeat")

    def test_incomplete_or_extended_type1_record_is_not_restored(self):
        self.run_history("malformed")

    def test_legacy_native_collisions_are_never_restored_across_configurations(self):
        self.run_history("native_legacy")

    def test_new_native_clicks_retain_distinct_results_across_configurations(self):
        self.run_history("native_new")

if __name__ == "__main__":
    unittest.main()
