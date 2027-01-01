package app.exteraless.appearance;

import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import tw.nekomimi.nekogram.NekoConfig;
import java.util.*;

public final class NativeDockStudioStateProbe {
    private static final String P = "OEFD_", S = P + "studio:";
    private static final String PROFILES = S + "_dock_profiles_v1", STYLES = S + "_dock_styles_v1",
            HISTORY = S + "_dock_history_v1", CHECKPOINT = S + "_dock_undo_v1", COLORS = S + "_dock_recent_colors_v1";
    private static final class Prefs implements SharedPreferences {
        final Map<String,Object> values = new LinkedHashMap<>();
        int writes = 0;
        public boolean getBoolean(String k, boolean d) { return values.containsKey(k) ? (Boolean) values.get(k) : d; }
        public int getInt(String k, int d) { return values.containsKey(k) ? (Integer) values.get(k) : d; }
        public String getString(String k, String d) { return values.containsKey(k) ? (String) values.get(k) : d; }
        public Editor edit() { return new Editor() {
            Map<String,Object> pending = new LinkedHashMap<>();
            public Editor putBoolean(String k, boolean v) {pending.put(k,v);return this;}
            public Editor putInt(String k,int v){pending.put(k,v);return this;}
            public Editor putString(String k,String v){pending.put(k,v);return this;}
            public void apply(){writes++; values.putAll(pending);}
        }; }
    }
    private static Prefs p;
    private static void fresh(){p=new Prefs(); NekoConfig.prefs=p;}
    private static void check(boolean value, String label){if(!value) throw new AssertionError(label);}
    private static JSONObject entry(String id, String name, Map<String,Object> values) throws Exception {
        return new JSONObject(Map.of("id",id,"name",name,"created","2026-12-10","settings",new JSONObject(values)));
    }
    private static JSONObject oldEntry(String name, Map<String,Object> values) throws Exception {
        return new JSONObject(Map.of("name",name,"data",new JSONObject(FloatingDockConfig.exportJson(values))));
    }
    private static JSONObject historyItem(String label,Map<String,Object> values) throws Exception {
        return new JSONObject(Map.of("label",label,"settings",new JSONObject(values)));
    }
    private static JSONObject history(JSONArray undo, JSONArray redo) throws Exception {return new JSONObject(Map.of("schema",1,"undo",undo,"redo",redo));}
    private static JSONArray arr(String key) throws Exception {return new JSONArray(p.getString(key,"[]"));}
    private static JSONObject hist() throws Exception {return new JSONObject(p.getString(HISTORY,"{}"));}
    private static void existingStudio() throws Exception {
        String id = "1029384756abcdef";
        String longName = "Привет красивый док с очень длинным именем!";
        p.values.put(PROFILES,new JSONArray().put(entry(id,"Первый",Map.of("bar_radius","19","order","chats,feed,profile","search_placement",2))).put(entry("0000000000001234",longName,Map.of("search_size",60))).toString());
        p.values.put(STYLES,new JSONArray().put(entry("aaaaaaaaaaaaaaaa","My Style",Map.of("bar_color","#123456","button_color_chats","#112233","search_size",60))).toString());
        String old=new JSONArray().put(oldEntry("Old stale",Map.of("height_dp",55))).toString();
        p.values.put(P+"profiles",old);
        FloatingDockConfig.Library library=new FloatingDockConfig.Library(false);
        check(library.names().size()==2&&library.names().get(0).equals("Первый"),"native library lost existing studio entries/order");
        check(library.get("Первый").get("bar_radius").equals(19),"legacy numeric type");
        check(library.get("Первый").get("order").equals("chats,feed,profile"),"legacy order lost");
        library.rename("Первый","Renamed");
        check(arr(PROFILES).getJSONObject(0).getString("id").equals(id),"rename changed stable ID");
        check(arr(PROFILES).getJSONObject(0).getString("created").equals("2026-12-10"),"rename changed metadata");
        check(arr(PROFILES).getJSONObject(0).getString("name").equals("Renamed"),"rename not persisted canonically");
        check(p.getString(P+"profiles",null).equals(old),"legacy storage overwritten");
        String copy=library.add("RENAMED","Renamed");
        check(!copy.equalsIgnoreCase("Renamed")&&arr(PROFILES).length()==3,"duplicate name handling");
        FloatingDockConfig.Library styles=new FloatingDockConfig.Library(true);
        Map<String,Object> style=styles.get("My Style");
        check(style.get("bar_color").equals("#123456")&&style.get("button_color_chats").equals("#112233")&&!style.containsKey("search_size"),"style scope lost");
        // A stale dialog must not delete an entry that now uses the same display name.
        FloatingDockConfig.Library stale=new FloatingDockConfig.Library(false);
        FloatingDockConfig.Library live=new FloatingDockConfig.Library(false);
        live.delete("Renamed"); live.add("Renamed",null);
        stale.delete("Renamed");
        check(new FloatingDockConfig.Library(false).names().contains("Renamed"),"stale dialog erased replacement");
    }
    private static void nativeMigration() throws Exception {
        String old=new JSONArray().put(oldEntry("One",Map.of("height_dp",70))).put(oldEntry("Two",Map.of("height_dp",62))).toString();
        p.values.put(P+"profiles",old);
        FloatingDockConfig.Library library=new FloatingDockConfig.Library(false);
        check(library.names().equals(List.of("One","Two")),"old native library order");
        check(arr(PROFILES).length()==2,"migration did not persist canonical library");
        check(library.get("Two").get("height_dp").equals(62),"old native values");
        String id=arr(PROFILES).getJSONObject(1).getString("id");
        check(new FloatingDockConfig.Library(false).names().size()==2&&arr(PROFILES).getJSONObject(1).getString("id").equals(id),"repeat migration duplicated or changed IDs");
        library.delete("One");
        check(new FloatingDockConfig.Library(false).names().equals(List.of("Two")),"legacy item resurrected after delete");
        check(p.getString(P+"profiles",null).equals(old),"legacy copy changed");
    }
    private static void nativeV2Migration() throws Exception {
        String old=new JSONArray().put(entry("0000000000001234","Old Studio",Map.of("height_dp",55))).toString();
        String v2=new JSONArray().put(oldEntry("Native beta saved",Map.of("height_dp",72))).toString();
        p.values.put(PROFILES,old);p.values.put(P+"profiles:native_v2",v2);
        var library=new FloatingDockConfig.Library(false);
        check(library.names().equals(List.of("Native beta saved")),"native beta profile stranded");
        check(library.get("Native beta saved").get("height_dp").equals(72),"native beta value lost");
        library.delete("Native beta saved");
        check(new FloatingDockConfig.Library(false).names().isEmpty(),"native beta deletion resurrected");
        check(p.getString(PROFILES,null).equals(old)&&p.getString(P+"profiles:native_v2",null).equals(v2),"original libraries changed");
    }
    private static void history() throws Exception {
        FloatingDockConfig.apply(Map.of("bar_radius",26));
        Map<String,Object> original=FloatingDockConfig.snapshot(false);
        Map<String,Object> previous=new LinkedHashMap<>(original); previous.put("bar_radius","8");
        Map<String,Object> next =new LinkedHashMap<>(original); next.put("bar_radius",32);
        p.values.put(HISTORY,history(new JSONArray().put(historyItem("Old style",previous)),new JSONArray().put(historyItem("Redo",next))).toString());
        p.values.put(CHECKPOINT,FloatingDockConfig.exportJson(previous));
        check(FloatingDockConfig.historySize(false)==1&&FloatingDockConfig.historySize(true)==1,"old studio history stranded");
        FloatingDockConfig.step(false);
        check(FloatingDockConfig.num("bar_radius")==8,"native undo didn't read Python history");
        FloatingDockConfig.step(true);
        check(FloatingDockConfig.snapshot(false).equals(original),"native redo incomplete");
        check(FloatingDockConfig.historySize(true)==1,"redo chain lost");
        FloatingDockConfig.apply(Map.of("bar_radius",26));
        check(FloatingDockConfig.historySize(true)==1,"no-op cleared redo");
        int writes = p.writes;
        FloatingDockConfig.apply(Map.of("bar_radius",40));
        check(FloatingDockConfig.historySize(true)==0&&p.writes==writes+1,"settings+history not updated atomically or old redo branch resurrected");
        check(hist().getJSONArray("undo").getJSONObject(hist().getJSONArray("undo").length()-1).getJSONObject("settings").getInt("bar_radius")==26,"history not canonical");
    }
    private static void checkpoint() throws Exception {
        p.values.put(P+"bar_radius",20);
        Map<String,Object> old=new LinkedHashMap<>(FloatingDockConfig.snapshot(false)); old.put("bar_radius",7);
        p.values.put(CHECKPOINT,FloatingDockConfig.exportJson(old));
        check(FloatingDockConfig.historySize(false)==1,"legacy studio checkpoint missing");
        FloatingDockConfig.step(false);
        check(FloatingDockConfig.num("bar_radius")==7,"legacy checkpoint undo");
        fresh(); p.values.put(P+"bar_radius",20);
        p.values.put(P+"undo",new JSONArray().put(new JSONObject(Map.of("bar_radius",6))).toString());
        check(FloatingDockConfig.historySize(false)==1,"legacy native delta history missing");
        FloatingDockConfig.step(false);
        check(FloatingDockConfig.num("bar_radius")==6,"native delta migration wrong");
    }
    private static void partial() throws Exception {
        var original=FloatingDockConfig.snapshot(false);
        String title="1234567890123456789012345678901234567890";
        String text="\ufeff```json\n"+new JSONObject(Map.of("plugin","floating_dock","schema",1,"name",title,"settings",new JSONObject(Map.of("bar_radius","11","search_size","48","style_preset",2))))+"\n```";
        var doc=FloatingDockConfig.parseDocument(text);
        check(doc.name.equals(title),"40-character Python document name truncated");
        check(new JSONObject(FloatingDockConfig.exportJson(doc.values,doc.name)).getString("name").equals(title),"name lost during export");
        var selected=FloatingDockConfig.selectSections(doc.values,FloatingDockConfig.SEARCH);
        check(selected.equals(Map.of("search_size",48)),"partial import overwrote unselected values");
        var library=new FloatingDockConfig.Library(false);
        String saved=library.importDocument(doc.name,doc.values);
        check(library.get(saved).get("bar_radius").equals(11),"saved import missing unchecked parts");
        check(FloatingDockConfig.snapshot(false).equals(original),"save or preview changed live settings");
        FloatingDockConfig.apply(selected);
        check(FloatingDockConfig.num("search_size")==48&&FloatingDockConfig.num("bar_radius")==((Integer)original.get("bar_radius")),"partial apply incorrect");
        FloatingDockConfig.step(false);
        check(FloatingDockConfig.snapshot(false).equals(original),"partial undo incomplete");
    }
    private static void partialButtonsPreview() throws Exception {
        FloatingDockConfig.apply(Map.of("order", "settings,chats,contacts,profile", "search_placement", 1));
        Map<String,Object> before = FloatingDockConfig.snapshot(false);
        var changes = Map.<String,Object>of("btn_feed", true, "btn_contacts", false);
        var draft = FloatingDockConfig.merged(changes);
        check(draft.get("order").equals("settings,chats,profile,feed"), "partial button draft has stale order");
        check(draft.equals(FloatingDockConfig.merged(draft)), "rendering the draft again changed its buttons");
        var library = new FloatingDockConfig.Library(false);
        String saved = library.importDocument("Custom buttons", changes);
        check(library.get(saved).equals(draft), "saved partial import lost new button");
        check(FloatingDockConfig.snapshot(false).equals(before), "draft/library changed live buttons");
        FloatingDockConfig.apply(changes);
        check(FloatingDockConfig.snapshot(false).equals(draft), "applied partial button map differs from preview");
        FloatingDockConfig.step(false);
        check(FloatingDockConfig.snapshot(false).equals(before), "undo lost button order");
    }
    private static void partialSearchAndButtons() {
        FloatingDockConfig.apply(Map.of("order", "settings,chats,contacts,profile", "search_placement", 1));
        var before = FloatingDockConfig.snapshot(false);
        var changes = Map.<String,Object>of("btn_calls", true, "btn_profile", false, "search_placement", 0);
        FloatingDockConfig.apply(changes);
        check(FloatingDockConfig.enabledKeys().equals(List.of("settings", "chats", "contacts", "calls", "search")), "applying search placement discarded button flags");
        FloatingDockConfig.step(false);
        check(FloatingDockConfig.snapshot(false).equals(before), "undo did not restore placement and flags together");
        FloatingDockConfig.step(true);
        check(FloatingDockConfig.enabledKeys().contains("calls") && !FloatingDockConfig.enabledKeys().contains("profile"), "redo lost partial flags");
        // Explicit order remains authoritative even if a flag for an omitted button is true.
        FloatingDockConfig.apply(Map.of("order", "settings,chats", "search_placement", 2, "btn_feed", true));
        check(FloatingDockConfig.enabledKeys().equals(List.of("settings", "chats")), "explicit order must remain authoritative");
    }
    private static void partialProfileButtons() throws Exception {
        p.values.put(PROFILES,new JSONArray().put(entry("0000000000001234","Legacy partial",Map.of("btn_feed",true,"btn_chats",false,"search_placement",0))).toString());
        var profile = new FloatingDockConfig.Library(false).get("Legacy partial");
        var keys = FloatingDockConfig.splitKeys((String) profile.get("order"));
        check(keys.contains("feed") && !keys.contains("chats") && keys.contains("search"), "saved partial profile lost explicit flags");
        NativeDockStudioState.applyProfile("0000000000001234");
        check(FloatingDockConfig.enabledKeys().equals(keys), "loading profile differs from its stored projection");
    }
    private static void corruption() throws Exception {
        p.values.put(PROFILES,"{broken");
        try { new FloatingDockConfig.Library(false); throw new AssertionError("corrupt studio library treated as empty"); }
        catch(IllegalArgumentException expected){}
        check(p.getString(PROFILES,null).equals("{broken"),"read corrupted state overwritten");
        fresh();
        p.values.put(STYLES,new JSONArray().put(entry("aaaaaaaaaaaaaaaa","A",Map.of("search_size",60))).toString());
        String raw=p.getString(STYLES,null);
        try { new FloatingDockConfig.Library(true); throw new AssertionError("invalid style entry silently discarded"); }
        catch(IllegalArgumentException expected){}
        check(p.getString(STYLES,null).equals(raw),"invalid style overwritten");
        fresh();
        p.values.put(PROFILES,new JSONArray().put(entry("aaaaaaaaaaaaaaaa","Empty",Map.of())).toString());
        raw=p.getString(PROFILES,null);
        try { new FloatingDockConfig.Library(false); throw new AssertionError("empty profile silently replaced by defaults"); }
        catch(IllegalArgumentException expected){}
        check(p.getString(PROFILES,null).equals(raw),"invalid profile overwritten");
        fresh(); p.values.put(P+"colors","broken");
        check(FloatingDockConfig.recentColors().isEmpty(),"broken legacy color history should not prevent editing");
        check(p.getString(P+"colors",null).equals("broken"),"legacy colors overwritten");
    }
    private static void invalidLivePreview() throws Exception {
        String label="1234567890123456789012345678901🌿z";
        p.values.put(P+"bar_color","not-a-color");
        p.values.put(P+"border_color","#123456");
        p.values.put(P+"label_chats",label);
        p.values.put(P+"height_dp",72);
        Map<String,Object> before=new LinkedHashMap<>(p.values);
        int writes=p.writes;
        var snapshot=FloatingDockConfig.snapshot(false);
        var preview=FloatingDockConfig.merged(Map.of());
        check(preview.get("bar_color").equals(""),"invalid persisted color leaked into draft");
        check(preview.equals(FloatingDockConfig.merged(preview)),"preview could not be sanitized/reused by thumbnail");
        check(snapshot.equals(preview),"snapshot and preview base disagree");
        check(FloatingDockConfig.snapshot(true).get("bar_color").equals(""),"invalid color leaked into style snapshot");
        check(preview.get("border_color").equals("#123456")&&preview.get("height_dp").equals(72),"valid fields lost");
        check(preview.get("label_chats").equals("1234567890123456789012345678901🌿"),"32-character label split or shortened at emoji");
        check(FloatingDockConfig.label("chats").equals(preview.get("label_chats")),"rendered label disagrees with exported label");
        check(FloatingDockConfig.parseJson(FloatingDockConfig.exportJson()).equals(preview),"export of malformed live state unreadable");
        try { FloatingDockConfig.merged(Map.of("bar_color","not-a-color")); throw new AssertionError("invalid explicit draft accepted"); }
        catch(IllegalArgumentException expected){}
        check(p.writes==writes&&p.values.equals(before),"preview/export silently repaired persisted data");
    }
    private static void bounded() throws Exception {
        p.values.put(COLORS,new JSONArray().put("#abc").put("#AABBCC").put(" #123456 ").toString());
        check(FloatingDockConfig.recentColors().equals(List.of("#AABBCC","#123456")),"studio colors not canonicalized");
        for (int i=0;i<25;i++) FloatingDockConfig.saveColor("bar_color",String.format(Locale.ROOT,"#%06X",i));
        check(FloatingDockConfig.historySize(false)==20&&hist().getJSONArray("undo").length()==20,"studio history limit");
        check(FloatingDockConfig.recentColors().size()==12&&arr(COLORS).getString(0).equals("#000018"),"studio recent colors limit");
        for (int i=0;i<20;i++) FloatingDockConfig.step(false);
        check(FloatingDockConfig.str("bar_color").equals("#000004")&&FloatingDockConfig.historySize(false)==0,"bounded history incorrect");
    }
    public static void main(String[] args) throws Exception {fresh(); switch(args[0]){
        case "existingStudio" -> existingStudio(); case "nativeMigration" -> nativeMigration(); case "nativeV2Migration" -> nativeV2Migration();
        case "history" -> history();case "checkpoint" -> checkpoint();case "partial" -> partial();
        case "corruption" -> corruption();case "bounded" -> bounded();
        case "invalidLivePreview" -> invalidLivePreview();
        case "partialButtonsPreview" -> partialButtonsPreview();
        case "partialSearchAndButtons" -> partialSearchAndButtons();
        case "partialProfileButtons" -> partialProfileButtons();
        default -> throw new AssertionError(args[0]);
    }}
}
