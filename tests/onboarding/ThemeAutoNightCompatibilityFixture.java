import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.HashSet;
import java.util.Objects;

/** Actual auto-night preference schema; no Android/theme assets/network, all values synthetic. */
public class ThemeAutoNightCompatibilityFixture {
    static final int AUTO_NIGHT_TYPE_NONE=0,AUTO_NIGHT_TYPE_SYSTEM=3;
    static int cancellations;
    static void cancelAutoNightThemeCallbacks(){cancellations++;}
    static int selectedAutoNightType=3, autoNightDayStartTime=1340,autoNightDayEndTime=480,autoNightSunriseTime=410,autoNightSunsetTime=1310,autoNightLastSunCheckDay=42;
    static boolean autoNightScheduleByLocation=true;
    static float autoNightBrighnessThreshold=0.32f;
    static double autoNightLocationLatitude=12.34,autoNightLocationLongitude=-56.78;
    static String autoNightCityName="Testville";
    static ThemeInfo currentNightTheme=new ThemeInfo("synthetic-night");
    static ThemeInfo defaultTheme=new ThemeInfo("Blue");
    static class TextUtils{static boolean isEmpty(String s){return s==null||s.isEmpty();}}
    // PRODUCTION
    static final class ThemeInfo{String pathToFile,assetName;final String key;ThemeInfo(String key){this.key=key;}String getKey(){return key;}}
    static final class MessagesController{static final Prefs prefs=new Prefs();static SharedPreferences getGlobalMainSettings(){return prefs;}}
    interface SharedPreferences{
        int getInt(String key,int def);boolean contains(String key);boolean getBoolean(String key,boolean def);String getString(String key,String def);float getFloat(String key,float def);long getLong(String key,long def);
        Editor edit();interface Editor{Editor putInt(String k,int v);Editor putBoolean(String k,boolean v);Editor putFloat(String k,float v);Editor putString(String k,String v);Editor putLong(String k,long v);Editor remove(String k);boolean commit();void apply();}
    }
    static final class Prefs implements SharedPreferences {
        final Map<String,Object> disk=new HashMap<>(),memory=new HashMap<>();int commits,applies;
        void seed(String k,Object v){disk.put(k,v);memory.put(k,v);}
        public int getInt(String k,int d){return (Integer)memory.getOrDefault(k,d);} public float getFloat(String k,float d){return (Float)memory.getOrDefault(k,d);}public long getLong(String k,long d){return (Long)memory.getOrDefault(k,d);}
        public String getString(String k,String d){return (String)memory.getOrDefault(k,d);}public boolean getBoolean(String k,boolean d){return (Boolean)memory.getOrDefault(k,d);}public boolean contains(String k){return memory.containsKey(k);}
        public Editor edit(){return new Edit();}
        final class Edit implements Editor{final Map<String,Object> staged=new HashMap<>();final Set<String> removed=new HashSet<>();public Editor putInt(String k,int v){staged.put(k,v);return this;}public Editor putBoolean(String k,boolean v){staged.put(k,v);return this;}public Editor putFloat(String k,float v){staged.put(k,v);return this;}public Editor putLong(String k,long v){staged.put(k,v);return this;}public Editor putString(String k,String v){staged.put(k,v);return this;}public Editor remove(String k){removed.add(k);return this;}void mutate(){for(String k:removed)memory.remove(k);memory.putAll(staged);}public boolean commit(){commits++;mutate();disk.clear();disk.putAll(memory);return true;}public void apply(){applies++;mutate();}}
    }
    static void same(Object actual,Object expected,String label){if(!Objects.equals(actual,expected))throw new AssertionError(label+": actual="+actual+", expected="+expected);}
    static void assertComplete(Prefs prefs){
        Map<String,Object> expected=new HashMap<>();expected.put("unrelated",77);expected.put("selectedAutoNightType",selectedAutoNightType);expected.put("autoNightScheduleByLocation",autoNightScheduleByLocation);expected.put("autoNightBrighnessThreshold",autoNightBrighnessThreshold);expected.put("autoNightDayStartTime",autoNightDayStartTime);expected.put("autoNightDayEndTime",autoNightDayEndTime);expected.put("autoNightSunriseTime",autoNightSunriseTime);expected.put("autoNightSunsetTime",autoNightSunsetTime);expected.put("autoNightCityName",autoNightCityName);expected.put("autoNightLocationLatitude3",Double.doubleToRawLongBits(autoNightLocationLatitude));expected.put("autoNightLocationLongitude3",Double.doubleToRawLongBits(autoNightLocationLongitude));expected.put("autoNightLastSunCheckDay",autoNightLastSunCheckDay);
        if(currentNightTheme!=null)expected.put("nighttheme",currentNightTheme.getKey());
        same(prefs.disk,expected,"all exact legacy fields and unrelated key preserved");same(prefs.memory,expected,"same in-memory schema");
    }
    static void immutableBacking(){
        ThemeInfo target=new ThemeInfo("same-theme-key");target.pathToFile="/synthetic/original.attheme";
        OnboardingThemeSource source=new OnboardingThemeSource(target);
        same(source.matches(target),true,"exact captured custom backing matches");
        target.pathToFile="/synthetic/replaced.attheme";
        same(source.matches(target),false,"same key and ThemeInfo cannot retarget captured custom backing");
        target.pathToFile="/synthetic/original.attheme";same(source.matches(target),true,"restored exact source matches");
        target.assetName="replacement.attheme";same(source.matches(target),false,"adding asset would change which backing is parsed");
        ThemeInfo asset=new ThemeInfo("asset-key");asset.assetName="same-original.attheme";
        OnboardingThemeSource assetSource=new OnboardingThemeSource(asset);same(assetSource.matches(asset),true,"exact packaged source matches");
        asset.assetName="same-replaced.attheme";same(assetSource.matches(asset),false,"same key cannot select different packaged backing");
    }
    public static void main(String[] args){
        immutableBacking();
        Prefs prefs=MessagesController.prefs;prefs.seed("unrelated",77);prefs.seed("nighttheme","old-night");
        saveAutoNightThemeConfig();assertComplete(prefs);same(prefs.commits,1,"legacy void method remains synchronous");same(prefs.applies,0,"legacy auto-night no async write");
        selectedAutoNightType=0;currentNightTheme=null;autoNightScheduleByLocation=false;autoNightCityName="Another City";
        saveAutoNightThemeConfig();assertComplete(prefs);same(prefs.commits,2,"legacy null nighttheme explicitly removes saved key");
        // Existing scheduler/location fields may have changed in memory since
        // the last legacy Settings write. Onboarding's System choice does not
        // authorize rewriting them or the saved fixed day-theme key.
        prefs.seed("theme","preserve-custom-day");prefs.seed("nighttheme","preserve-configured-night");
        Map<String,Object> wanted=new HashMap<>(prefs.disk);wanted.put("selectedAutoNightType",AUTO_NIGHT_TYPE_SYSTEM);
        autoNightCityName="unsaved in-memory city";autoNightScheduleByLocation=true;autoNightDayStartTime=900;autoNightDayEndTime=100;autoNightBrighnessThreshold=0.11f;autoNightLocationLatitude=-87.5;autoNightLocationLongitude=2.1;currentNightTheme=new ThemeInfo("unsaved-night");
        same(setAutoNightThemeModeChecked(AUTO_NIGHT_TYPE_SYSTEM),true,"System choice gets checked acknowledgement");
        same(prefs.disk,wanted,"checked mode-only writer preserves every unrelated stored scheduler, location, day and night key");same(prefs.memory,wanted,"checked mode-only memory matches durable choice");same(selectedAutoNightType,AUTO_NIGHT_TYPE_SYSTEM,"checked mode reflects requested value");same(isOnboardingThemeModeCurrent(AUTO_NIGHT_TYPE_SYSTEM),true,"System final receipt verifies exact raw mode");same(isOnboardingThemeModeCurrent(AUTO_NIGHT_TYPE_NONE),false,"System receipt does not admit different mode");same(prefs.commits,3,"one new checked edit");same(prefs.applies,0,"no asynchronous selection write");same(cancellations,0,"System doesn't cancel callbacks as if manual fixed mode");
        same(setAutoNightThemeModeChecked(99),false,"unknown enum is not admitted");same(prefs.commits,3,"invalid mode never writes");same(prefs.disk,wanted,"invalid mode cannot disturb existing stored mode");
    }
}
class FileLog{static void e(Throwable error){throw new AssertionError(error);}}
