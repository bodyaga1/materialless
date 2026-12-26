import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;

class JSONException extends Exception { JSONException(String message){super(message);} }
class JSONObject {
    final LinkedHashMap<String,Object> fields=new LinkedHashMap<>();
    JSONObject put(String key,Object value) throws JSONException {
        if(value==null)fields.remove(key);
        else {
            if(value instanceof Number && !Double.isFinite(((Number)value).doubleValue()))
                throw new JSONException("Nonfinite");
            fields.put(key,value);
        }
        return this;
    }
    int length(){return fields.size();}
    private static String quote(String s){
        return "\""+s.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n")+"\"";
    }
    private static String jsonValue(Object value){
        if(value instanceof JSONObject)return value.toString();
        if(value instanceof Number||value instanceof Boolean)return String.valueOf(value);
        return quote(String.valueOf(value));
    }
    public String toString(){return toString(0);}
    public String toString(int indent){
        StringBuilder text=new StringBuilder("{");
        for(var entry:fields.entrySet()){
            if(text.length()>1)text.append(",");
            text.append(quote(entry.getKey())).append(":").append(jsonValue(entry.getValue()));
        }
        return text.append("}").toString();
    }
}
class Context {
    static final int MODE_PRIVATE=0;
    final LinkedHashMap<String,SharedPreferences> prefs=new LinkedHashMap<>();
    SharedPreferences getSharedPreferences(String name,int mode){
        assert CloudBackupSnapshotFixture.mainThread : "Preferences read by serializer";
        return prefs.computeIfAbsent(name,key->new SharedPreferences());
    }
}
class Activity extends Context {}
class SharedPreferences {
    final LinkedHashMap<String,Object> values=new LinkedHashMap<>();
    Map<String,?> getAll(){
        assert CloudBackupSnapshotFixture.mainThread : "Preference snapshot off main";
        return new LinkedHashMap<>(values);
    }
}
class ApplicationLoader {static final Context applicationContext=new Context();}
class ConfigItem {
    final String key;
    ConfigItem(String key){this.key=key;}
    String getKey(){assert CloudBackupSnapshotFixture.mainThread : "Registry touched off-main";return key;}
}
class NaConfig {
    static final NaConfig INSTANCE = new NaConfig();
    ConfigItem getPushServiceTypeUnifiedSimple(){return new ConfigItem("PushServiceTypeUnifiedSimple");}
    ConfigItem getPushServiceTypeUnifiedWebPushPrivateKey(){return new ConfigItem("PushServiceTypeUnifiedWebPushPrivateKey");}
    ConfigItem getPushServiceTypeUnifiedWebPushPublicKey(){return new ConfigItem("PushServiceTypeUnifiedWebPushPublicKey");}
    ConfigItem getPushServiceTypeUnifiedWebPushAuthSecret(){return new ConfigItem("PushServiceTypeUnifiedWebPushAuthSecret");}
}
class app {static class exteraless {
    static class appearance {static class InterfaceFonts {
        static final int CUSTOM=5, LAST_CUSTOM=7,LAST_FAMILY=18, REGULAR=0,BOLD=2;
    }}
    static class utils {static class FaveStickersBackup {
        static final String KEY="exteralessFaveStickers";
        static boolean allowLocal;
        static int exportCalls;
        static JSONObject export() throws JSONException {
            if(!allowLocal)throw new AssertionError("Cloud export touched stickers");
            exportCalls++;
            return new JSONObject().put("101","synthetic");
        }
    }}
}}
// PRODUCTION_HELPER_AND_POLICY
public class CloudBackupSnapshotFixture {
    // Exact beta cloud allowlist, including intentionally empty sections; local wire format remains separate.
    static final String CLOUD_FALSE = "{\"userconfing\":{\"saveIncomingPhotos\":true},\"mainconfig\":{\"fons_size\":16,\"bubbleRadius\":13},\"nkmrcfg\":{\"OEAppearanceSquareFab\":false},\"materialless_features\":{\"material_motion\":true},\"materialless_fonts\":{\"family\":0,\"weight_0\":2}}";
    static final String CLOUD_TRUE = CLOUD_FALSE.replace("\"OEAppearanceSquareFab\":false","\"OEAppearanceSquareFab\":false,\"TranscribeProviderGeminiApiKey\":\"synthetic_gemini_1\"");
    static final String CLOUD_LOCAL_FONT = CLOUD_FALSE.replace("{\"family\":0,\"weight_0\":2}","{}");
    static final String LOCAL_FALSE = "{\"userconfing\":{\"saveIncomingPhotos\":true},\"mainconfig\":{\"fontSize\":16,\"autoNightLocationLatitude3_long\":1234,\"autoNightBrighnessThreshold_float\":0.5,\"theme\":\"LocalOnly\"},\"themeconfig\":{\"theme\":\"local-only\"},\"nkmrcfg\":{\"PushServiceTypeUnifiedGateway\":\"gateway\",\"ExampleLong_long\":5432,\"ExampleFloat_float\":0.25,\"ExampleSet\":\"[second, first]\",\"SuffixCollision_long\":\"last value\"},\"materialless_features\":{\"material_motion\":true},\"materialless_fonts\":{\"family\":0,\"weight_0\":2},\"exteralessFaveStickers\":{\"101\":\"synthetic\"}}";
    static final String LOCAL_TRUE = "{\"userconfing\":{\"saveIncomingPhotos\":true},\"mainconfig\":{\"fontSize\":16,\"autoNightLocationLatitude3_long\":1234,\"autoNightBrighnessThreshold_float\":0.5,\"theme\":\"LocalOnly\"},\"themeconfig\":{\"theme\":\"local-only\"},\"nkmrcfg\":{\"PushServiceTypeUnifiedGateway\":\"gateway\",\"ExampleLong_long\":5432,\"ExampleFloat_float\":0.25,\"ExampleSet\":\"[second, first]\",\"SuffixCollision_long\":\"last value\",\"ExampleKey\":\"include-only\",\"ExampleToken\":\"include-only\",\"ExampleAccountID\":\"include-only\"},\"aiConfig\":{\"roles\":\"roles-json\",\"selectedServiceId\":\"demo\",\"saveHistory\":true},\"materialless_features\":{\"material_motion\":true},\"materialless_fonts\":{\"family\":0,\"weight_0\":2},\"exteralessFaveStickers\":{\"101\":\"synthetic\"}}";
    static boolean mainThread=true;
    static SharedPreferences prefs(String name){return ApplicationLoader.applicationContext.getSharedPreferences(name,0);}
    static void put(String section,String key,Object value){prefs(section).values.put(key,value);}
    static final LinkedHashSet<String> set=new LinkedHashSet<>(List.of("second","first"));
    static void populate(){
        put("userconfing","saveIncomingPhotos",true);
        put("userconfing","passcodeHash","dummy");
        put("mainconfig","fontSize",16);
        put("mainconfig","autoNightLocationLatitude3",1234L);
        put("mainconfig","autoNightBrighnessThreshold",0.5f);
        put("mainconfig","theme","LocalOnly");
        put("mainconfig","unknownMain","dummy");
        put("themeconfig","theme","local-only");
        put("nkmrcfg","PushServiceTypeUnifiedSimple","dummy");
        put("nkmrcfg","PushServiceTypeUnifiedWebPushPrivateKey","dummy");
        put("nkmrcfg","PushServiceTypeUnifiedWebPushPublicKey","dummy");
        put("nkmrcfg","PushServiceTypeUnifiedWebPushAuthSecret","dummy");
        put("nkmrcfg","PushServiceTypeUnifiedGateway","gateway");
        put("nkmrcfg","ExampleLong",5432L);
        put("nkmrcfg","ExampleFloat",0.25f);
        put("nkmrcfg","ExampleSet",set);
        put("nkmrcfg","SuffixCollision",5L);
        put("nkmrcfg","SuffixCollision_long","last value");
        put("nkmrcfg","ExampleKey","include-only");
        put("nkmrcfg","ExampleToken","include-only");
        put("nkmrcfg","ExampleAccountID","include-only");
        put("nkmrcfg","plugin_code","blocked");
        put("nkmrcfg","plugins_snapshot","blocked");
        put("nkmrcfg","native_hooks_secret","blocked");
        put("nkmrcfg","watchdog_state","blocked");
        put("aiConfig","roles","roles-json");
        put("aiConfig","selectedServiceId","demo");
        put("aiConfig","saveHistory",true);
        put("aiConfig","unknownAi","blocked");
        put("materialless_features","material_motion",true);
        put("materialless_features","large_settings_cards","wrong type");
        put("materialless_features","unknownFeature",false);
        put("materialless_fonts","family",0);
        put("materialless_fonts","weight_0",2);
        put("materialless_fonts","weight_1",1);
        put("materialless_fonts","local_face","local-font-name");
    }
    static void populateCloud(){
        populate();
        put("mainconfig","fons_size",16);
        put("mainconfig","bubbleRadius",13);
        put("mainconfig","iv_font_size",91);
        put("nkmrcfg","OEAppearanceSquareFab",false);
        put("nkmrcfg","TranscribeProviderGeminiApiKey","synthetic_gemini_1");
        put("nkmrcfg","OEAppearanceAvatarCorners",29);
        put("materialless_features","scroll_appear_bounce",101);
    }
    static void exact(boolean include) throws Exception {
        populateCloud();
        String expected=(include ? CLOUD_TRUE : CLOUD_FALSE);
        SettingsBackupHelper.CloudBackupSnapshot snapshot=SettingsBackupHelper.captureCloudBackup(include);
        // Original prefs change AFTER admission, before worker serialization.
        put("mainconfig","fons_size",18);
        put("mainconfig","bubbleRadius",14);
        put("nkmrcfg","OEAppearanceSquareFab",true);
        put("nkmrcfg","TranscribeProviderGeminiApiKey","changed");
        put("materialless_fonts","family",5);
        set.clear();set.add("changed");
        mainThread=false;
        String actual=SettingsBackupHelper.serializeCloudBackup(snapshot);
        assert expected.equals(actual):"expected="+expected+" actual="+actual;
        assert actual.contains("\"fons_size\":16");
        assert actual.contains("\"bubbleRadius\":13");
        assert actual.contains("\"materialless_fonts\":{\"family\":0,\"weight_0\":2}");
        for(String key:List.of("iv_font_size","AvatarCorners","scroll_appear_bounce","aiConfig","ExampleKey","ExampleToken","ExampleAccountID","PushServiceTypeUnified","passcodeHash","plugin_code","unknownAi","SuffixCollision","ExampleLong","ExampleFloat","ExampleSet","autoNightLocationLatitude3","themeconfig","LocalOnly","local_face")){
            assert !actual.contains(key):"unexpected portable field "+key;
        }
        assert actual.contains("TranscribeProviderGeminiApiKey")==include:"only exact Gemini opt-in permitted";
    }
    static void localFont() throws Exception {
        populateCloud();put("materialless_fonts","family",5);put("materialless_fonts","weight_5",2);
        SettingsBackupHelper.CloudBackupSnapshot snapshot=SettingsBackupHelper.captureCloudBackup(false);
        mainThread=false;
        String actual=SettingsBackupHelper.serializeCloudBackup(snapshot);
        assert CLOUD_LOCAL_FONT.equals(actual) && actual.contains("\"materialless_fonts\":{}") && !actual.contains("weight_5");
    }
    static void emptyCloud() throws Exception {
        put("nkmrcfg","TranscribeProviderGeminiApiKey","credential with spaces");
        put("mainconfig","fons_size",7);
        put("mainconfig","bubbleRadius",18);
        put("userconfing","passcodeHash","unportable");
        var snapshot=SettingsBackupHelper.captureCloudBackup(true);
        mainThread=false;
        try {
            SettingsBackupHelper.serializeCloudBackup(snapshot);
            throw new AssertionError("all withheld preferences cannot overwrite an existing backup");
        } catch (JSONException expected) { assert expected.getMessage().contains("No portable settings"); }
    }
    static void localCompatibility() throws Exception {
        populate();app.exteraless.utils.FaveStickersBackup.allowLocal=true;
        for(boolean include:new boolean[]{false,true}){
            String expected=(include ? LOCAL_TRUE : LOCAL_FALSE);
            String actual=SettingsBackupHelper.backupSettingsJson(false,0,include);
            assert expected.equals(actual):"local expected="+expected+" actual="+actual;
            assert actual.contains("\"themeconfig\":{\"theme\":\"local-only\"}");
            assert actual.contains("\"theme\":\"LocalOnly\"");
            assert actual.contains("\"exteralessFaveStickers\":{\"101\":\"synthetic\"}");
        }
        assert app.exteraless.utils.FaveStickersBackup.exportCalls==2;
    }
    public static void main(String[] args)throws Exception{
        switch(args[0]){
            case "include":exact(true);break;
            case "exclude":exact(false);break;
            case "local-font":localFont();break;
            case "local-compatibility":localCompatibility();break;
            case "empty-cloud":emptyCloud();break;
            default:throw new AssertionError(args[0]);
        }
    }
}
