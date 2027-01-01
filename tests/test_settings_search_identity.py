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
    fields = "\n".join(re.findall(r"private static final int (?:SEARCH_GUID_UNMAPPED|PILL_STACK_HISTORY_V1|GLYPH_HISTORY_V1|MATERIALLESS_APPEARANCE_HISTORY_V1)\s*=\s*[^;]+;", source))
    return fields + "\n" + "\n".join(java_block(source, name) for name in (
        "private static int stableSettingsSearchGuid(", "public static boolean isAmbiguousLegacySearchGuid(",
        "public static int normalizeLegacySearchGuid(",
    ))


def material_list_methods():
    source = (JAVA / "app/exteraless/settings/MaterialSettingsListActivity.java").read_text()
    config = (JAVA / "app/exteraless/settingslist/MslConfig.java").read_text()
    fields = "\n".join(re.findall(r'public static final String (?:KEY_\w+|DEBLOAT_\w+) = "[^"]+";', config))
    row_model = java_block(source, "private static final class Row")
    row_types = re.search(r"private static final int T_HEADER = [^;]+;", source)[0]
    methods = "\n".join(java_block(source, name) for name in (
        "private Row add(", "private void buildRows()", "public void addSearchResults(",
    )).replace("tw.nekomimi.nekogram.helpers.SettingsSearchResult", "SettingsSearchResult").replace(
        "tw.nekomimi.nekogram.helpers.SettingsHelper.Callback", "Callback")
    lifecycle = java_block(source, "public void onResume()")
    if "private MaterialSettingsListActivity(int account, int rowType, String rowKey)" in source:
        lifecycle = "\n".join(re.findall(r"private (?:int|String) pendingSearchRow\w+[^;]*;", source)) + "\n" + "\n".join(
            java_block(source, sig) for sig in ("public MaterialSettingsListActivity()", "public MaterialSettingsListActivity(int account)",
                "private MaterialSettingsListActivity(int account, int rowType, String rowKey)")) + "\n" + lifecycle
    return fields, row_types + "\n" + row_model + "\n" + methods + "\n" + lifecycle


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
        static boolean on=true, messages=true;
        static boolean enabled(){return on;}
        static boolean onNewMessage(){return messages;}
    }
    static class PillType {static final PillType WEATHER=new PillType(1);final int id;PillType(int id){this.id=id;}}
    static class PillStackConfig {
        static final ArrayList<Integer> active=new ArrayList<>(),hidden=new ArrayList<>();
        static void sanitizePills(){}static List<Integer> getActivePills(){return active;}static List<Integer> getHiddenPills(){return hidden;}
    }
    static class RateInstances {static boolean add;static boolean canAddMore(){return add;}}
    static class BaseNekoSettingsActivity {
        public int getSearchGuid(){return 25000;}
        int rowCount;HashMap<Integer,String> rowMapReverse=new HashMap<>();
        protected void updateRows(){rowCount=0;rowMapReverse.clear();}
        protected int addRow(){return rowCount++;}protected int addRow(String... keys){int result=rowCount++;rowMapReverse.put(result,keys[0]);return result;}
    }
    static class MateriallessSettingsActivity extends BaseNekoSettingsActivity {public int getSearchGuid(){return 32100;}}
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
        GlyphConfig.messages=false;glyph.updateRows();observe(glyph,"glyph");
        GlyphConfig.on=false;glyph.updateRows();observe(glyph,"glyph");
        // These are the persisted positions in beta.1, before the upstream Glyph screen
        // made the rows conditional and introduced the enable divider.
        String[] oldGlyph={"OEGlyphEnabled","OEGlyphNewMessage","OEGlyphCalls","OEGlyphRecording","OEGlyphScreenOff","glyphPreview"};
        for(int i=0;i<oldGlyph.length;i++) oldCandidates.computeIfAbsent(25001+i,n->new HashSet<>()).add("glyph:"+oldGlyph[i]);
        for(int a=0;a<15;a++)for(int h=0;h<15;h++)for(boolean weather:new boolean[]{false,true})for(boolean add:new boolean[]{false,true}){
            var p=shape(a,h,weather,add);observe(p,"pill");
            // beta.1 always included the first two scrolling rows, even with zero or one pill.
            for(var row:byKey(p).entrySet())oldCandidates.computeIfAbsent(row.getValue()+(a<=1?2:0),i->new HashSet<>()).add("pill:"+row.getKey());
            oldCandidates.computeIfAbsent(25000,i->new HashSet<>()).add("pill:infiniteScrolling");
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
            expect(byKey(rate).get("addRate")+2==25000+offset,"old add rate position changed");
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
        msl_fields, msl_methods = material_list_methods()
        harness = r'''
import java.util.*;
import org.telegram.tgnet.SerializedData;
class HistoryIdentityProbe {
    static class INavigationLayout {}
    static class AndroidUtilities {static void scrollToFragmentRow(INavigationLayout l,String row){}static void runOnUIThread(Runnable r){r.run();}}
    static class Utilities {static final char[] hexArray="0123456789ABCDEF".toCharArray();
        // HEX
    }
    static class BaseNekoSettingsActivity {public int getSearchGuid(){return 25000;}}
    static class MateriallessSettingsActivity extends BaseNekoSettingsActivity {public int getSearchGuid(){return 32100;}}
    static class PillStackSettingsActivity extends BaseNekoSettingsActivity {}
    static class OpenExteraGlyphActivity extends BaseNekoSettingsActivity {}
    static class SettingsHelper {
        // IDENTITY
    }
    static boolean expressiveSettings,russian;
    static class BuiltInFeatures {static boolean expressiveSettings(){return expressiveSettings;}}
    static class MslConfig {
        // MSL_FIELDS
    }
    static class R {
        static class drawable {static final int msg_reorder=1;}
        static class string {static final int TelegramPremium=1,TelegramStars=2,GramEarnings=3,WalletAttachMoney=4,TelegramBusiness=5,SendAGift=6;}
    }
    static class LocaleController {static String getString(int n){return (russian ? "ru:" : "en:")+n;}}
    static class RecyclerView {static final int NO_POSITION=-1;}
    interface Callback {void presentFragment(MaterialSettingsListActivity f);}
    static class SettingsSearchResult {
        final int guid;final String title;final Runnable open;
        SettingsSearchResult(int g,String t,String section,String screen,int icon,Runnable open){guid=g;title=t;this.open=open;}
    }
    static class MslBase {void onResume(){}int account=7;int getCurrentAccount(){return account;}void setCurrentAccount(int value){account=value;}}
    static class MaterialSettingsListActivity extends MslBase {
        final ArrayList<Row> rows=new ArrayList<>();
        boolean finished;
        String focused;
        int resetCount;
        void resetFragment(){finished=false;resetCount++;}
        static String tr(String ru,String en){return russian ? ru : en;}
        String key(Row r){return r.type==T_ORDER?"items_order":r.key;}
        void refresh(){}
        class Route {void request(java.util.function.IntSupplier position,Runnable unknown){
            int index=position.getAsInt();focused=index<0?null:key(rows.get(index));
        }void resume(){}}
        final Route linkedRow=new Route();
        // MSL_METHODS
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
    int currentAccount; boolean isCurrentOwner(){return true;}void notifyDataSetChanged(){}
    static boolean isSearchResultAvailable(int account,int guid){return true;}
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
    record MslIndex(HistoryIdentityProbe adapter,MaterialSettingsListActivity indexed,
                    List<MaterialSettingsListActivity> presented,Map<String,SearchResult> byKey,Map<Integer,String> legacy){}
    static MslIndex mslIndex(boolean expressive,boolean ru){
        expressiveSettings=expressive;russian=ru;
        var f=new HistoryIdentityProbe();var screen=new MaterialSettingsListActivity();screen.setCurrentAccount(17);
        var results=new ArrayList<SettingsSearchResult>();var presented=new ArrayList<MaterialSettingsListActivity>();
        screen.addSearchResults(results,target->{presented.add(target);target.buildRows();target.onResume();});
        Map<String,SearchResult> byKey=new LinkedHashMap<>();
        Map<Integer,String> legacy=new HashMap<>();
        var list=new ArrayList<SearchResult>();list.add(row(42,"other"));
        int i=0;
        for(int p=0;p<screen.rows.size();p++){
            var entry=screen.rows.get(p);
            if(entry.type!=screen.T_SWITCH&&entry.type!=screen.T_VALUE&&entry.type!=screen.T_ORDER)continue;
            String key=screen.key(entry);
            var result=results.get(i++);
            var actual=new SearchResult(result.guid,result.title,1,result.open);
            expect(byKey.put(key,actual)==null,"duplicate source key");
            legacy.put(31000+p,key);list.add(actual);
        }
        expect(i==results.size(),"unexpected or missing searchable row");
        f.searchArray=list.toArray(new SearchResult[0]);
        return new MslIndex(f,screen,presented,byKey,legacy);
    }
    static final Set<Integer> MSL_AMBIGUOUS=Set.of(31002,31003,31004,31011,31012,31013,31014,31015,31016);
    static Map<String,Integer> idsByKey(MslIndex a){
        var ids=new LinkedHashMap<String,Integer>();a.byKey.forEach((key,result)->ids.put(key,result.guid));return ids;
    }
    static void mslRows(){
        var compact=mslIndex(false,false);var expressive=mslIndex(true,false);
        var all=idsByKey(compact);
        expect(all.size()==13&&idsByKey(expressive).size()==12,"wrong count of actual MSL keys");
        for(var pair:idsByKey(expressive).entrySet())
            expect(Objects.equals(all.get(pair.getKey()),pair.getValue()),"history identity changed after mode change: "+pair.getKey());
        expect(new HashSet<>(all.values()).size()==13,"two source row keys share a history ID");
        expect(all.equals(idsByKey(mslIndex(false,true)))&&idsByKey(expressive).equals(idsByKey(mslIndex(true,true))),"locale changed identity");
        Set<Integer> ambiguous=new HashSet<>();
        for(var pair:compact.legacy.entrySet()){
            String other=expressive.legacy.get(pair.getKey());
            if(other!=null&&!other.equals(pair.getValue()))ambiguous.add(pair.getKey());
        }
        expect(ambiguous.equals(MSL_AMBIGUOUS),"actual row layout changed; review legacy migration");
        for(int guid=31000;guid<=31019;guid++)
            expect(SettingsHelper.isAmbiguousLegacySearchGuid(guid)==MSL_AMBIGUOUS.contains(guid),"incorrect legacy quarantine for "+guid);
        var safe=Map.of("style",31001,"changelog_button",31005,"items_order",31008,"debloat_prem",31010,"debloat_help",31017);
        for(var pair:safe.entrySet())expect(Objects.equals(all.get(pair.getKey()),pair.getValue()),"safe legacy history lost: "+pair);
        for(int guid:all.values())expect(!SettingsHelper.isAmbiguousLegacySearchGuid(guid),"new identity is quarantined: "+guid);
        // Search uses fresh screens and live key/type, not old index/title.
        expressiveSettings=true;russian=true;compact.byKey.get("dividers").open(null);
        var first=compact.presented.get(0);
        expect(first!=compact.indexed&&"dividers".equals(first.focused)&&first.getCurrentAccount()==17,"navigation reused the indexed screen or lost the live row/account");
        first.finished=true;compact.byKey.get("items_order").open(null);
        var second=compact.presented.get(1);
        expect(second!=first&&second!=compact.indexed&&first.finished&&"items_order".equals(second.focused)&&second.getCurrentAccount()==17,"order navigation reused a destroyed screen");
        compact.byKey.get("regroup").open(null);
        var hidden=compact.presented.get(2);
        expect(hidden!=first&&hidden!=second&&hidden.focused==null,"hidden regroup focused a different visible row");
    }
    static void mslLegacy(){
        var prefs=MessagesController.prefs;
        for(int old:MSL_AMBIGUOUS)prefs.history.add(history(old,1));
        for(int other:new int[]{31000,31006,31009,31018,1234567})prefs.history.add(history(other,0));
        prefs.history.add(history(31001,4));prefs.history.add(history(31005,5));
        prefs.history.add(history(31008,7));prefs.history.add(history(31007,2));
        prefs.history.add(history(31010,3));prefs.history.add(history(31017,6));prefs.history.add(history(42,0));
        var faq=new MessagesController.FaqSearchResult("FAQ",new String[]{"Settings"},"https://example.invalid/faq");faq.num=8;
        prefs.history.add(faq.toString());var original=new LinkedHashSet<>(prefs.history);
        for(boolean mode:new boolean[]{false,true}){
            var i=mslIndex(mode,mode);var f=i.adapter;f.updateSearchArray();
            expect(f.ids().equals(List.of(42,31008,31010,31001,31005,31017)),"legacy MSL migration retargeted or discarded rows: "+f.ids());
            expect(f.recentSearches.size()==7&&((MessagesController.FaqSearchResult)f.recentSearches.get(6)).url.equals(faq.url),"FAQ lost");
            expect(prefs.history.equals(original)&&prefs.writes==0,"legacy read wrote preferences");
        }
        var a=mslIndex(true,true).adapter;a.updateSearchArray();a.addRecent(null);a.addRecent(123);
        expect(prefs.history.equals(original)&&prefs.writes==0,"invalid interaction cleaned history");
        a.addRecent(a.recentSearches.get(2));
        expect(a.ids().equals(List.of(31010,42,31008,31001,31005,31017))&&prefs.writes==1&&prefs.history.size()==7,"valid click failed to normalize order alias");
        for(Object entry:a.recentSearches)expect(prefs.history.contains(entry.toString()),"normalized click lost valid history");
        var back=mslIndex(false,false).adapter;back.updateSearchArray();
        expect(back.ids().equals(a.ids()),"canonicalized history changed after reversing mode");
    }
    static List<Integer> reversedIds(MslIndex index){
        var ids=new ArrayList<Integer>();for(var row:index.byKey.values())ids.add(0,row.guid);return ids;
    }
    static void mslNew(){
        var prefs=MessagesController.prefs;var faq=new MessagesController.FaqSearchResult("FAQ",new String[]{"Settings"},"https://example.invalid/faq");faq.num=19;
        prefs.history.add(faq.toString());
        var compact=mslIndex(false,false);compact.adapter.updateSearchArray();
        for(var item:compact.byKey.values())compact.adapter.addRecent(item);
        var expected=reversedIds(compact);
        expect(compact.adapter.ids().equals(expected),"distinct MSL rows merged");
        var original=new LinkedHashSet<>(prefs.history);int writes=prefs.writes;
        var expressive=mslIndex(true,true);expressive.adapter.updateSearchArray();
        var available=new ArrayList<>(expected);available.remove(Integer.valueOf(compact.byKey.get("regroup").guid));
        expect(expressive.adapter.ids().equals(available),"mode change restored wrong row IDs");
        expect(prefs.history.equals(original)&&prefs.writes==writes,"mode switch purged unavailable row");
        var back=mslIndex(false,true);back.adapter.updateSearchArray();
        expect(back.adapter.ids().equals(expected),"temporarily unavailable row did not restore after returning");
        var click=expressive.byKey.get("dividers_from_text");expressive.adapter.addRecent(click);
        available.remove(Integer.valueOf(click.guid));available.add(0,click.guid);
        var next=mslIndex(false,false).adapter;next.updateSearchArray();
        expect(next.ids().equals(available)&&next.recentSearches.size()==13,"new click across mode retargeted history");
        expect(((MessagesController.FaqSearchResult)next.recentSearches.get(12)).url.equals(faq.url),"FAQ lost");
        var wire=new SerializedData(Utilities.hexToBytes(click.toString()));
        expect(wire.readInt32(true)==0&&wire.readInt32(true)==1&&wire.readInt32(true)==click.guid&&wire.remaining()==0&&click.guid<0,"new signed MSL ID wire round-trip failed");
    }
    static void appearanceHistory(){
        var screen=new MateriallessSettingsActivity();
        int before=SettingsHelper.stableSettingsSearchGuid(screen,32122,"headerSurface");
        int after=SettingsHelper.stableSettingsSearchGuid(screen,32121,"headerSurface");
        expect(before==after&&before<0,"appearance history still positional");
        var f=new HistoryIdentityProbe();
        f.searchArray=new SearchResult[]{row(32101,"redesigns"),row(32102,"vibration"),row(32103,"appearance"),
            row(32104,"expressive"),row(32105,"font"),row(32122,"unsafe moved row"),row(32136,"unsafe moved dock"),
            row(32161,"unsafe tail row"),row(after,"Общий фон шапок"),row(32200,"other page"),row(42,"other")};
        var prefs=MessagesController.prefs;
        for(int id:new int[]{32122,32136,32161})prefs.history.add(history(id,10));
        for(int id=32101;id<=32105;id++)prefs.history.add(history(id,id-32100));
        prefs.history.add(history(32200,20));prefs.history.add(history(42,21));
        prefs.history.add(history(before,6));prefs.history.add(history(before,7));
        var original=new LinkedHashSet<>(prefs.history);
        f.updateSearchArray();
        expect(f.ids().equals(List.of(32101,32102,32103,32104,32105,after,32200,42)),
            "wrong recents restored, duplicate or unsafe appearance GUID retained: "+f.ids());
        expect(prefs.writes==0&&prefs.history.equals(original),"read unexpectedly rewrote history");
        var chosen=(SearchResult)f.recentSearches.get(5);f.addRecent(chosen);
        expect(f.ids().equals(List.of(after,32101,32102,32103,32104,32105,32200,42)),
            "click lost unrelated recents: "+f.ids());
        expect(prefs.writes==1&&prefs.history.size()==8,"click failed to clean only stale and duplicate recents");
        var wire=new SerializedData(Utilities.hexToBytes(chosen.toString()));
        expect(wire.readInt32(true)==0&&wire.readInt32(true)==1&&wire.readInt32(true)==after
            &&wire.remaining()==0,"appearance signed ID did not round-trip");
        var reopened=new HistoryIdentityProbe();
        reopened.searchArray=f.searchArray.clone();reopened.updateSearchArray();
        expect(reopened.ids().equals(f.ids()),"reopened search lost stable or safe legacy IDs");
    }
    public static void main(String[] args){switch(args[0]){case "wire"->wire();case "migration"->migration();case "repeat"->repeat();case "malformed"->malformed();case "native_legacy"->nativeLegacy();case "native_new"->nativeNew();case "msl_rows"->mslRows();case "msl_legacy"->mslLegacy();case "msl_new"->mslNew();case "appearance"->appearanceHistory();}}
}
'''
        self.run_java(harness.replace("// IDENTITY", identity_methods()).replace("// HEX", hex_methods)
                      .replace("// RESULT", result).replace("// FAQ", faq).replace("// METHODS", methods)
                      .replace("// NATIVE_IDS", ", ".join(native_ids))
                      .replace("// MSL_FIELDS", msl_fields).replace("// MSL_METHODS", msl_methods),
                      "HistoryIdentityProbe", scenario, wire=True)

    def test_appearance_recents_keep_unique_legacy_and_new_ids_only(self):
        self.run_history("appearance")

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

    def test_material_settings_list_identity_tracks_real_row_keys_not_positions(self):
        self.run_history("msl_rows")

    def test_material_settings_list_legacy_alias_preserves_unambiguous_history(self):
        self.run_history("msl_legacy")

    def test_material_settings_list_new_history_survives_mode_and_locale_changes(self):
        self.run_history("msl_new")

if __name__ == "__main__":
    unittest.main()
