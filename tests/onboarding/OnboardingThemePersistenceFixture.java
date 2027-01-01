import java.util.*;
import java.util.function.BooleanSupplier;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import app.exteraless.onboarding.OnboardingPreferenceDraft;
import static app.exteraless.onboarding.OnboardingPreferenceDraft.*;

/** Exact Theme sync apply and onboarding receipt methods; rendering, account,
 * preference disk and color file parsing are synthetic. No real files/network. */
public class OnboardingThemePersistenceFixture {
    static final String MODE="selectedAutoNightType",KEY="theme";
    static final FaultPrefs PREFS=new FaultPrefs();
    static final Map<String,Object> UNRELATED=Map.of("autoNightScheduleByLocation",true,"autoNightDayStartTime",720,"autoNightCityName","synthetic-city","nighttheme","stored-night","unrelated",17);
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    static void equal(Object actual,Object expected,String label){if(!Objects.equals(actual,expected))throw new AssertionError(label+": actual="+actual+" expected="+expected);}
    static OnboardingPreferenceDraft reset(){
        PREFS.reset();Theme.reset();MessagesController.reset();Toast.messages.clear();FileLog.errors=0;AppearanceConfig.floatingDock.value=false;InterfaceFonts.calls=0;
        for(var e:UNRELATED.entrySet())PREFS.seed(e.getKey(),e.getValue());
        PREFS.seed(MODE,Theme.AUTO_NIGHT_TYPE_AUTOMATIC);PREFS.seed(KEY,"stored-old");
        Theme.selectedAutoNightType=Theme.AUTO_NIGHT_TYPE_AUTOMATIC;
        return new OnboardingPreferenceDraft(STYLE_MATERIAL,false,true,true,false,0);
    }
    static void unrelated(){
        for(var e:UNRELATED.entrySet()){equal(PREFS.disk.get(e.getKey()),e.getValue(),"unrelated durable "+e.getKey());equal(PREFS.memory.get(e.getKey()),e.getValue(),"unrelated memory "+e.getKey());}
    }
    static ApplyHost apply(OnboardingPreferenceDraft d){ApplyHost h=new ApplyHost(new OnboardingPersonalization(d));h.save(false);return h;}
    static void noReplay(ApplyHost h){int writes=PREFS.commits+PREFS.applies,refresh=Theme.colorRefreshes,checks=Theme.checks,server=MessagesController.saves;h.save(false);h.personalization.apply();equal(PREFS.commits+PREFS.applies,writes,"no replay of theme write");equal(Theme.colorRefreshes,refresh,"no replay of rendering");equal(Theme.checks,checks,"no replay of auto night");equal(MessagesController.saves,server,"no replay of simulated theme sync");}
    static void system(String fault){
        OnboardingPreferenceDraft d=reset();d.theme=THEME_SYSTEM;d.dock=true;
        if(!fault.equals("NONE")&&!fault.equals("LIVE_THROW")){PREFS.failKey=MODE;PREFS.mode=FaultPrefs.Mode.valueOf(fault);}
        if(fault.equals("LIVE_THROW"))Theme.throwCheck=true;
        ApplyHost h=apply(d);
        boolean ok=fault.equals("NONE");
        require(h.appearanceCommitAttempted,"explicit System selection attempted");
        equal(h.personalization.didThemeApplyFail(),!ok,"System individual theme receipt");
        equal(h.appearanceCommitPartial,!ok,"System result follows checked mode and live setup");
        equal(h.appearanceCommitRestart,ok,"System unverified receipt cannot authorize dock restart");
        equal(PREFS.applies,0,"System no async persistence");unrelated();
        equal(PREFS.disk.get(KEY),"stored-old","System leaves fixed day key untouched");
        if(ok){equal(PREFS.disk.get(MODE),Theme.AUTO_NIGHT_TYPE_SYSTEM,"System mode already durable");equal(Theme.selectedAutoNightType,Theme.AUTO_NIGHT_TYPE_SYSTEM,"System mode live");equal(Theme.checks,1,"System conditions invoked");
            equal(PREFS.touched,List.of(Set.of(MODE)),"System only selected mode key in single commit");}
        else if(!fault.equals("LIVE_THROW"))equal(Theme.checks,Theme.selectedAutoNightType==Theme.AUTO_NIGHT_TYPE_SYSTEM?1:0,"System conditions follow observed in-process mode, failure remains partial");
        checkStaticMode(fault);
        noReplay(h);
    }
    static Theme.ThemeInfo target(String kind){
        switch(kind){
            case "default":Theme.currentTheme=Theme.currentNightTheme;return Theme.defaultTheme;
            case "dark-asset":return Theme.currentNightTheme;
            case "dark-file":Theme.currentNightTheme=new Theme.ThemeInfo("custom-dark",true,false,true);return Theme.currentNightTheme;
            case "light-asset":Theme.currentTheme=Theme.currentNightTheme;Theme.currentDayTheme=new Theme.ThemeInfo("custom-light-asset",false,true,false);return Theme.currentDayTheme;
            case "light-file":Theme.currentTheme=Theme.currentNightTheme;Theme.currentDayTheme=new Theme.ThemeInfo("custom-light-file",false,false,true);return Theme.currentDayTheme;
            case "same-light":Theme.currentTheme=Theme.currentDayTheme=new Theme.ThemeInfo("already-light",false,false,true);return Theme.currentTheme;
            case "same-dark":Theme.currentTheme=Theme.currentDayTheme=new Theme.ThemeInfo("already-dark",true,false,true);return Theme.currentTheme;
            case "same-asset":Theme.currentTheme=Theme.currentDayTheme=new Theme.ThemeInfo("already-asset",false,true,false);return Theme.currentTheme;
            case "same-default":return Theme.defaultTheme;
            case "empty-asset":Theme.emptyAsset=true;return Theme.currentNightTheme;
            case "empty-file":Theme.emptyAsset=true;Theme.currentNightTheme=new Theme.ThemeInfo("empty-custom",true,false,true);return Theme.currentNightTheme;
            case "night-active":Theme.currentTheme=Theme.currentNightTheme;return Theme.currentNightTheme;
            case "fallback-active":Theme.currentTheme=new Theme.ThemeInfo("live-fallback-light",false,true,false);Theme.currentDayTheme=new Theme.ThemeInfo("stored-day-dark",true,true,false);return Theme.currentTheme;
            case "fallback-dark":Theme.currentNightTheme=new Theme.ThemeInfo("wrong-brightness",false,true,false);return Theme.themesDict.get("Night");
            case "fallback-light":Theme.currentTheme=Theme.currentNightTheme;Theme.currentDayTheme=Theme.currentNightTheme;return Theme.defaultTheme;
            default:throw new AssertionError(kind);
        }
    }
    static void fixed(String kind,String fault){
        OnboardingPreferenceDraft d=reset();Theme.ThemeInfo expected=target(kind);Theme.ThemeInfo before=Theme.currentTheme;
        d.theme=expected.isDark()?THEME_DARK:THEME_LIGHT;d.dock=true;
        if(fault.equals("PARSE_THROW"))Theme.throwParse=true;
        else if(fault.equals("ASSET_MISMATCH"))Theme.assetMismatch=true;
        else if(fault.equals("PARSE_READ_THROW"))Theme.throwRead=true;
        else if(fault.equals("PARSE_CLOSE_THROW"))Theme.throwClose=true;
        else if(fault.equals("PREVIEW_BUSY"))Theme.previousTheme=before;
        else if(fault.equals("WALLPAPER_BUSY"))Theme.changingWallpaper=true;
        else if(fault.equals("SWITCH_BUSY"))Theme.switchingNightTheme=true;
        else if(fault.equals("REFRESH_THROW"))Theme.throwRefresh=true;
        else if(fault.equals("CANCEL_THROW"))Theme.throwCancel=true;
        else if(fault.equals("CHAT_RENDER_THROW"))ChatThemeRenderer.throwApply=true;
        else if(!fault.equals("NONE")){int split=fault.lastIndexOf("_ON_");PREFS.failKey=fault.substring(split+4).equals("MODE")?MODE:KEY;PREFS.mode=FaultPrefs.Mode.valueOf(fault.substring(0,split));}
        ApplyHost h=apply(d);
        boolean ok=fault.equals("NONE");
        equal(h.appearanceCommitPartial,!ok,"fixed theme result "+kind+" "+fault);
        equal(h.personalization.didThemeApplyFail(),!ok,"theme-specific receipt flag");
        require(!h.personalization.didBooleanApplyFail(),"independent dock Boolean was confirmed");
        equal(h.appearanceCommitRestart,ok,"unverified fixed theme cannot authorize dock restart");
        equal(PREFS.applies,0,"fixed theme no async preference writes");unrelated();
        if(ok){
            equal(PREFS.disk.get(MODE),Theme.AUTO_NIGHT_TYPE_NONE,"fixed mode durable");
            if(expected.pathToFile!=null||expected.assetName!=null)equal(PREFS.disk.get(KEY),expected.getKey(),"exact fixed custom/asset key durable");
            else require(!PREFS.disk.containsKey(KEY),"default theme stored using legacy absent key representation");
            equal(Theme.currentTheme,expected,"fixed target active");equal(Theme.currentDayTheme,expected,"fixed target day slot");
            equal(Theme.selectedAutoNightType,Theme.AUTO_NIGHT_TYPE_NONE,"fixed mode live");
            equal(PREFS.touched,List.of(Set.of(MODE,KEY)),"manual theme key+mode in one scoped checked editor");
            equal(Theme.applyThemeGeneration,1,"success invalidates older pending theme generation exactly once");
            if(kind.startsWith("same")){equal(Theme.colorRefreshes+MessagesController.saves,0,"already active day target avoids unnecessary render/sync");equal(Theme.parses,kind.equals("same-default")?0:1,"already active backing validated by parser once");}
            else{equal(Theme.colorRefreshes,1,"new/day-reclassified target rendered once");equal(MessagesController.saves,1,"ordinary manual save sync once after known commit");}
        }else if(fault.contains("_ON_")||fault.startsWith("PARSE")||fault.equals("ASSET_MISMATCH")||fault.endsWith("_BUSY")){
            equal(Theme.currentTheme,before,"unconfirmed fixed theme cannot be rendered");
            equal(Theme.colorRefreshes+MessagesController.saves,0,"no render or simulated sync on unconfirmed write or parser/busy guard");
            if(fault.startsWith("PARSE")||fault.equals("ASSET_MISMATCH")||fault.endsWith("_BUSY"))equal(PREFS.commits+PREFS.applies,0,"failed parser/busy guard before any preference mutation");
        }
        checkStaticMode(fault);
        noReplay(h);
    }
    static void checkStaticMode(String fault){
        Object raw=PREFS.memory.get(MODE);
        if(raw instanceof Integer value&&value>=Theme.AUTO_NIGHT_TYPE_NONE&&value<=Theme.AUTO_NIGHT_TYPE_SYSTEM&&!(fault.equals("READ_THROW")||fault.equals("READ_THROW_ON_MODE")))
            equal(Theme.selectedAutoNightType,raw,"live mode reconciled with observed memory, not optimistic requested value");
        if(raw instanceof Integer value&&(value<Theme.AUTO_NIGHT_TYPE_NONE||value>Theme.AUTO_NIGHT_TYPE_SYSTEM))equal(Theme.selectedAutoNightType,Theme.AUTO_NIGHT_TYPE_AUTOMATIC,"invalid observed mode does not pollute last valid static");
    }
    static void superseded(String stage){
        OnboardingPreferenceDraft d=reset();Theme.ThemeInfo requested=target(stage.startsWith("same-active")?"same-light":"dark-asset");
        d.theme=requested.isDark()?THEME_DARK:THEME_LIGHT;d.dock=true;
        Theme.ThemeInfo newer=new Theme.ThemeInfo("newer-in-process",false,false,false);
        Runnable newerApply=()->Theme.applyTheme(newer,false,false);
        if(stage.endsWith("parse"))Theme.parseHook=newerApply;else if(stage.equals("cancel"))Theme.cancelHook=newerApply;else if(stage.equals("render"))Theme.refreshHook=newerApply;else if(stage.equals("chat-render"))ChatThemeRenderer.hook=newerApply;else PREFS.commitHook=newerApply;
        ApplyHost h=apply(d);
        require(h.appearanceCommitPartial&&h.personalization.didThemeApplyFail()&&!h.appearanceCommitRestart,"superseded checked selection is not a successful receipt");
        equal(Theme.currentTheme,newer,"newer theme never overwritten by stale checked continuation");equal(Theme.colorRefreshes,stage.equals("render")||stage.equals("chat-render")?2:1,"no stale render after newer apply");
        equal(MessagesController.saves,0,"superseded checked choice never triggers simulated saved theme sync");
        if(stage.endsWith("parse"))equal(PREFS.commits+PREFS.applies,0,"supersession during parse detected before preference commit");
        noReplay(h);
    }
    static void rawDrift(String stage,String kind){
        OnboardingPreferenceDraft d=reset();Theme.ThemeInfo old=Theme.currentTheme,requested=target(stage.startsWith("same-")?"same-light":"dark-asset");
        d.theme=requested.isDark()?THEME_DARK:THEME_LIGHT;d.dock=true;
        Runnable drift=()->{switch(kind){
            case "mode":PREFS.memory.put(MODE,Theme.AUTO_NIGHT_TYPE_AUTOMATIC);break;
            case "key":PREFS.memory.put(KEY,"changed-after-receipt");break;
            case "read":PREFS.failKey=KEY;PREFS.mode=FaultPrefs.Mode.READ_THROW;break;
            case "target-key":requested.keyOverride="renamed-target";break;
            case "target-path":requested.pathToFile="replacement-not-opened.attheme";break;
            case "target-asset":requested.assetName="replacement-not-opened.asset";break;
            default:throw new AssertionError(kind);
        }};
        if(stage.endsWith("parse"))Theme.parseHook=drift;
        else if(stage.endsWith("commit"))PREFS.commitHook=drift;
        else if(stage.endsWith("cancel"))Theme.cancelHook=drift;
        else if(stage.equals("editor"))ThemeEditorView.current=new ThemeEditorView(drift);
        else if(stage.equals("render"))Theme.refreshHook=drift;
        else if(stage.equals("chat-render"))ChatThemeRenderer.hook=drift;
        else if(stage.equals("server"))MessagesController.saveHook=drift;
        else throw new AssertionError(stage);
        ApplyHost h=apply(d);
        require(h.appearanceCommitPartial&&h.personalization.didThemeApplyFail()&&!h.appearanceCommitRestart,"raw selection drift after initial receipt remains uncertain");
        equal(MessagesController.saves,stage.equals("server")?1:0,"no new simulated server sync after raw choice becomes stale");
        if(stage.endsWith("commit")||stage.endsWith("cancel")||stage.equals("editor")||stage.endsWith("parse"))equal(Theme.colorRefreshes,0,"stale local choice refused before render");
        if(stage.endsWith("parse"))equal(PREFS.commits+PREFS.applies,0,"changed target key during parser never persisted");
        noReplay(h);
    }
    static void systemDrift(String kind){
        OnboardingPreferenceDraft d=reset();d.theme=THEME_SYSTEM;d.dock=true;
        Theme.checkHook=()->{if(kind.equals("mode"))PREFS.memory.put(MODE,Theme.AUTO_NIGHT_TYPE_AUTOMATIC);else{PREFS.mode=FaultPrefs.Mode.READ_THROW;PREFS.failKey=MODE;}};
        ApplyHost h=apply(d);
        require(h.appearanceCommitPartial&&h.personalization.didThemeApplyFail()&&!h.appearanceCommitRestart,"System receipt rechecked after condition handler");
        equal(Theme.checks,1,"normal condition still receives confirmed selection once");
        noReplay(h);
    }
    static void systemVisual(){
        OnboardingPreferenceDraft d=reset();d.theme=THEME_SYSTEM;d.dock=true;
        Theme.ThemeInfo systemTarget=Theme.currentNightTheme;Theme.checkHook=()->Theme.applyTheme(systemTarget,false,true);
        ApplyHost h=apply(d);require(!h.appearanceCommitPartial&&h.appearanceCommitRestart,"System receipt does not demand particular live brightness");
        equal(Theme.currentTheme,systemTarget,"ordinary condition handler can switch visual theme");
        equal(PREFS.disk.get(MODE),Theme.AUTO_NIGHT_TYPE_SYSTEM,"System preference durable");equal(PREFS.touched,List.of(Set.of(MODE)),"System visual switch doesn't rewrite day preference");unrelated();
    }
    static void systemBusy(){
        OnboardingPreferenceDraft d=reset();d.theme=THEME_SYSTEM;Theme.previousTheme=Theme.currentTheme;
        ApplyHost h=apply(d);
        require(!h.appearanceCommitPartial&&!h.personalization.didThemeApplyFail(),"System persistence independent of preview deferral");
        equal(PREFS.disk.get(MODE),Theme.AUTO_NIGHT_TYPE_SYSTEM,"System preference durable while preview delays live switch");
        equal(PREFS.touched,List.of(Set.of(MODE)),"System preview still scoped mode");unrelated();
    }
    static void missingTarget(){
        OnboardingPreferenceDraft d=reset();Theme.currentNightTheme=null;Theme.themesDict.remove("Night");d.theme=THEME_DARK;d.dock=true;
        ApplyHost h=apply(d);require(h.appearanceCommitPartial&&!h.appearanceCommitRestart&&h.personalization.didThemeApplyFail(),"missing requested target partial no hard restart");equal(PREFS.commits+PREFS.applies,0,"missing target never mutates theme settings");
    }
    static void pathlessInvalid(){
        OnboardingPreferenceDraft d=reset();Theme.currentTheme=Theme.currentNightTheme;
        Theme.currentDayTheme=new Theme.ThemeInfo("pathless-nondefault",false,false,false);d.theme=THEME_LIGHT;d.dock=true;
        ApplyHost h=apply(d);require(h.appearanceCommitPartial&&h.personalization.didThemeApplyFail()&&!h.appearanceCommitRestart,"arbitrary pathless theme cannot pretend absent key reloads it");
        equal(PREFS.commits+PREFS.applies+Theme.colorRefreshes+MessagesController.saves,0,"unrepresentable fixed theme no write/render/sync");
    }
    static void keep(){
        OnboardingPreferenceDraft d=reset();d.dock=true;ApplyHost h=apply(d);
        require(!h.appearanceCommitPartial&&h.appearanceCommitRestart,"KEEP leaves successful independent dock");
        equal(PREFS.commits+PREFS.applies,0,"KEEP no theme writes");equal(Theme.checks+Theme.colorRefreshes+Theme.cancels,0,"KEEP no live theme work");unrelated();
    }
    static void legacy(String reason){
        reset();
        if(reason.equals("auto")){Theme.selectedAutoNightType=Theme.AUTO_NIGHT_TYPE_SYSTEM;Theme.saveAutoNightThemeConfig();require(PREFS.lastTouched.contains("autoNightCityName")&&PREFS.lastTouched.contains("nighttheme"),"legacy auto-night config still saves full set");equal(PREFS.commits,1,"legacy auto-night commit behavior");}
        else if(reason.equals("asset")){Theme.applyTheme(Theme.currentNightTheme,true,false);equal(PREFS.applies,1,"legacy custom/asset uses async apply");equal(PREFS.disk.get(KEY),"stored-old","legacy async not flushed");}
        else if(reason.equals("default")){Theme.applyTheme(Theme.defaultTheme,true,false);equal(PREFS.commits,1,"legacy default checked method not substituted");require(!PREFS.disk.containsKey(KEY),"legacy default removal");}
        else if(reason.equals("preview")){Theme.applyTheme(Theme.currentNightTheme,false,false);equal(PREFS.commits+PREFS.applies+MessagesController.saves,0,"legacy no-save preview never writes/syncs day key");}
        else if(reason.equals("night")){Theme.applyTheme(Theme.currentNightTheme,true,true);equal(PREFS.commits+PREFS.applies,0,"legacy night apply does not persist day key");}
        else if(reason.equals("caught")){Theme.throwParse=true;Theme.applyTheme(Theme.currentNightTheme,true,false);require(FileLog.errors>0,"legacy parsing error contained");}
        else throw new AssertionError(reason);
    }
    public static void main(String[] args){String[] a=args[0].split(":");
        switch(a[0]){case "system":system(a[1]);break;case "fixed":fixed(a[1],a[2]);break;case "keep":keep();break;case "missing":missingTarget();break;case "pathless-invalid":pathlessInvalid();break;case "superseded":superseded(a[1]);break;case "raw-drift":rawDrift(a[1],a[2]);break;case "system-drift":systemDrift(a[1]);break;case "system-busy":systemBusy();break;case "system-visual-change":systemVisual();break;case "legacy":legacy(a[1]);break;default:throw new AssertionError(args[0]);}}
}

/** Memory changes happen before commit acknowledgement. Async apply updates
 * memory, never disk in these tests. ACK faults are injected per key. */
interface SharedPreferences{
    Editor edit();int getInt(String k,int d);String getString(String k,String d);boolean contains(String k);
    interface Editor{Editor putInt(String k,int v);Editor putBoolean(String k,boolean v);Editor putFloat(String k,float v);Editor putString(String k,String v);Editor putLong(String k,long v);Editor remove(String k);boolean commit();void apply();}
}
class FaultPrefs implements SharedPreferences {
    enum Mode{NONE,EDIT_THROW,PUT_THROW,BEFORE_MEMORY_THROW,COMMIT_FALSE,AFTER_MEMORY_THROW,READ_THROW,READBACK_WRONG,MISSING_ON_ACK,INVALID_ON_ACK}
    final Map<String,Object> memory=new HashMap<>(),disk=new HashMap<>();
    final List<Set<String>> touched=new ArrayList<>();Set<String> lastTouched=Set.of();String failKey;Mode mode=Mode.NONE;int commits,applies;Runnable commitHook;
    void reset(){memory.clear();disk.clear();touched.clear();lastTouched=Set.of();failKey=null;mode=Mode.NONE;commits=applies=0;commitHook=null;}
    void seed(String k,Object v){memory.put(k,v);disk.put(k,v);}
    void checkRead(String k){if(mode==Mode.READ_THROW&&commits>0&&Objects.equals(k,failKey))throw new IllegalStateException("synthetic readback");}
    public int getInt(String k,int d){checkRead(k);return (Integer)memory.getOrDefault(k,d);}
    public String getString(String k,String d){checkRead(k);return (String)memory.getOrDefault(k,d);}
    public boolean contains(String k){checkRead(k);return memory.containsKey(k);}
    public Editor edit(){if(mode==Mode.EDIT_THROW)throw new IllegalStateException("synthetic edit");return new Edit();}
    final class Edit implements Editor {
        final Map<String,Object> staged=new HashMap<>();final Set<String> removed=new HashSet<>();
        Editor put(String k,Object v){if(mode==Mode.PUT_THROW&&Objects.equals(k,failKey))throw new IllegalStateException("synthetic put");staged.put(k,v);return this;}
        public Editor putInt(String k,int v){return put(k,v);}public Editor putBoolean(String k,boolean v){return put(k,v);}
        public Editor putFloat(String k,float v){return put(k,v);}public Editor putString(String k,String v){return put(k,v);}public Editor putLong(String k,long v){return put(k,v);}
        public Editor remove(String k){if(mode==Mode.PUT_THROW&&Objects.equals(k,failKey))throw new IllegalStateException("synthetic remove");removed.add(k);return this;}
        boolean fails(){return failKey!=null&&(staged.containsKey(failKey)||removed.contains(failKey));}
        void mutate(){lastTouched=new HashSet<>(staged.keySet());lastTouched.addAll(removed);touched.add(lastTouched);
            if(fails()&&mode==Mode.BEFORE_MEMORY_THROW)throw new IllegalStateException("synthetic before memory");memory.putAll(staged);for(String k:removed)memory.remove(k);
            if(fails()&&mode==Mode.AFTER_MEMORY_THROW)throw new IllegalStateException("synthetic after memory");}
        public boolean commit(){commits++;mutate();if(fails()&&mode==Mode.COMMIT_FALSE)return false;
            if(fails()&&mode==Mode.MISSING_ON_ACK)memory.remove(failKey);
            disk.clear();disk.putAll(memory);
            if(fails()&&mode==Mode.READBACK_WRONG)memory.put(failKey,failKey.equals("selectedAutoNightType")?Integer.valueOf(Theme.AUTO_NIGHT_TYPE_AUTOMATIC):"wrong-key");
            if(fails()&&mode==Mode.INVALID_ON_ACK)memory.put(failKey,99);
            if(commitHook!=null){Runnable hook=commitHook;commitHook=null;hook.run();}
            return true;}
        public void apply(){applies++;mutate();}
    }
}
class AndroidUtil{static boolean hasSameAssetContent(String asset,File path){return !Theme.assetMismatch;}}
// The upstream wallpaper storage facade is outside this synthetic preference transaction.
// Keep the original assertion: no file path may be resolved while testing these cases.
class WallpaperFiles{static File themePicture(String link){throw new AssertionError("wallpaper file paths inaccessible in fixture");}}
class ApplicationLoader{static File getFilesDirFixed(){throw new AssertionError("wallpaper file paths inaccessible in fixture");}}
class FileLog{static int errors;static void e(Throwable error){errors++;}static void e(String error){errors++;}}
class TextUtils{static boolean isEmpty(CharSequence c){return c==null||c.length()==0;}static boolean equals(CharSequence a,CharSequence b){return Objects.equals(a,b);}}
class Utilities{static String MD5(String s){throw new AssertionError("not a wallpaper fixture");}static int parseInt(String s){return 0;}}
class Uri{static Uri parse(String s){throw new AssertionError("not a wallpaper fixture");}String getQueryParameter(String k){return null;}}
class SparseIntArray{public SparseIntArray clone(){SparseIntArray c=new SparseIntArray();c.values.putAll(values);return c;}final Map<Integer,Integer> values=new HashMap<>();int get(int k,int d){return values.getOrDefault(k,d);}void clear(){values.clear();}void put(int k,int v){values.put(k,v);}int size(){return values.size();}}
class Color{static int parseColor(String s){return Integer.parseInt(s.substring(1),16)|0xff000000;}}
class Build{static class VERSION{static final int SDK_INT=28;}static class VERSION_CODES{static final int S=31;}}
class ThemeColors{static int stringKeyToInt(String key){return key.equals("windowBackgroundWhite")?2:-1;}}
class MonetHelper{static Integer getColorOrNull(String value,String key){return null;}static void enforceLinkContrast(SparseIntArray a){} static class PreviewPalette {Integer getColorOrNull(String value,String key){return null;}}}
/** Synthetic non-file input to the actual parser implementation. The File
 * object is only a dummy argument; bytes never come from the filesystem. */
class FileInputStream{
    final byte[] content=(Theme.emptyAsset?"":"windowBackgroundWhite=#FFFFFF\n").getBytes(StandardCharsets.UTF_8);int offset;
    FileInputStream(File ignored)throws IOException{Theme.parses++;if(Theme.parseHook!=null){Runnable hook=Theme.parseHook;Theme.parseHook=null;hook.run();}if(Theme.throwParse)throw new IOException("synthetic open failure");}
    int read(byte[] dst)throws IOException{if(Theme.throwRead)throw new IOException("synthetic read failure");if(offset>=content.length)return -1;int n=Math.min(dst.length,content.length-offset);System.arraycopy(content,offset,dst,0,n);offset+=n;return n;}
    Channel getChannel(){return new Channel();}class Channel{void position(long value){offset=(int)value;}}
    void close()throws IOException{if(Theme.throwClose)throw new IOException("synthetic close failure");}
}
class SystemClock{static long elapsedRealtime(){return 1234;}}
class ThemeEditorView{static ThemeEditorView current;final Runnable hook;ThemeEditorView(Runnable hook){this.hook=hook;}static ThemeEditorView getInstance(){return current;}void destroy(){current=null;hook.run();}}
class ChatActivity {}
class LaunchActivity { static Object getLastFragment(){return null;} }
class NotificationCenter {
    static final int didSetNewTheme=1;
    static NotificationCenter getGlobalInstance(){return new NotificationCenter();}
    void postNotificationName(int code,Object... args){}
}
class AndroidUtilities{static void runOnUIThread(Runnable r){/* native async notification delivery is outside this transaction */}static void clearTypefaceCache(){}static boolean isValidWallChar(char c){return true;}static void runOnUIThread(Runnable r,long delay){/* deferred system callback, no execution */}}
class ChatThemeRenderer{static boolean throwApply;static Runnable hook;static void apply(){if(hook!=null){Runnable h=hook;hook=null;h.run();}if(throwApply)throw new IllegalStateException("synthetic blur refresh");}}
class MessagesController{
    static int saves;static boolean lastNight;static Runnable saveHook;static void reset(){saves=0;lastNight=false;saveHook=null;}
    static SharedPreferences getGlobalMainSettings(){return OnboardingThemePersistenceFixture.PREFS;}
    static MessagesController getInstance(int account){return new MessagesController();}
    void saveTheme(Theme.ThemeInfo theme,Object accent,boolean night,boolean remove){saves++;lastNight=night;if(saveHook!=null){Runnable h=saveHook;saveHook=null;h.run();}}
}
class Theme{
    static final int AUTO_NIGHT_TYPE_NONE=0,AUTO_NIGHT_TYPE_AUTOMATIC=2,AUTO_NIGHT_TYPE_SYSTEM=3;
    static int selectedAutoNightType,autoNightDayStartTime,autoNightDayEndTime,autoNightSunriseTime,autoNightSunsetTime,autoNightLastSunCheckDay;
    static boolean autoNightScheduleByLocation;static float autoNightBrighnessThreshold;static String autoNightCityName;static double autoNightLocationLatitude,autoNightLocationLongitude;
    static final int key_wallpaperFileOffset=1;
    static SparseIntArray currentColorsNoAccent;static int themedWallpaperFileOffset,applyThemeGeneration,switchNightThemeDelay;
    static long lastDelayUpdateTime;static String themedWallpaperLink;static Object wallpaper,themedWallpaper;
    static ThemeInfo currentTheme,currentDayTheme,currentNightTheme,defaultTheme,previousTheme;
    static final Map<String,ThemeInfo> themesDict=new HashMap<>();
    static boolean switchingNightTheme,throwCheck,throwCancel,throwParse,throwRead,throwClose,throwRefresh,changingWallpaper,emptyAsset,assetMismatch;static Runnable parseHook,cancelHook,refreshHook,checkHook;
    static int checks,cancels,colorRefreshes,parses;
    static void reset(){
        selectedAutoNightType=AUTO_NIGHT_TYPE_AUTOMATIC;autoNightDayStartTime=120;autoNightDayEndTime=60;autoNightCityName="not-stored-city";autoNightScheduleByLocation=false;
        currentColorsNoAccent=new SparseIntArray();currentTheme=currentDayTheme=defaultTheme=new ThemeInfo("Blue",false,false,false);
        currentNightTheme=new ThemeInfo("Night",true,true,false);themesDict.clear();themesDict.put("Blue",defaultTheme);themesDict.put("Night",currentNightTheme);
        previousTheme=null;switchingNightTheme=throwCheck=throwCancel=throwParse=throwRead=throwClose=throwRefresh=changingWallpaper=emptyAsset=assetMismatch=ChatThemeRenderer.throwApply=false;parseHook=cancelHook=refreshHook=checkHook=ChatThemeRenderer.hook=null;ThemeEditorView.current=null;
        checks=cancels=colorRefreshes=parses=applyThemeGeneration=0;wallpaper=themedWallpaper=null;themedWallpaperLink=null;
    }
    static class ThemeInfo{
        final String name;String keyOverride;final boolean dark;String pathToFile,assetName,pathToWallpaper,slug;int account,patternBgGradientRotation,patternBgColor,patternBgGradientColor1,patternBgGradientColor2,patternBgGradientColor3;boolean isBlured,isMotion;
        ThemeInfo(String name,boolean dark,boolean asset,boolean file){this.name=name;this.dark=dark;assetName=asset?"synthetic.attheme":null;pathToFile=file?"synthetic-not-opened.attheme":null;}
        boolean isDark(){return dark;}String getKey(){return keyOverride==null?name:keyOverride;}ThemeAccent getAccent(boolean next){return null;}
    }
    static File getAssetFile(String asset){return new File("synthetic-not-opened.asset");}
    //PRODUCTION_PARSER
    static SparseIntArray currentColors;static boolean hasPreviousTheme,shouldDrawGradientIcons;
    static class ThemeAccent {boolean fillAccentColors(SparseIntArray source,SparseIntArray target){return true;}}
    static void applyCalculatedTableColors(SparseIntArray source,SparseIntArray target,boolean dark){}
    static void applyCalculatedArticleCodeColors(SparseIntArray source,SparseIntArray target,boolean dark){}
    static void reloadWallpaper(boolean async){}
    static void applyDialogsTheme(){}
    static void applyProfileTheme(){}
    static void applyChatTheme(boolean messages,boolean bg){ChatThemeRenderer.apply();}
    static void applyCommonTheme(){colorRefreshes++;if(refreshHook!=null){Runnable hook=refreshHook;refreshHook=null;hook.run();}if(throwRefresh)throw new IllegalStateException("synthetic live refresh");}
    static void refreshInterfaceFonts(){}
    static void checkAutoNightThemeConditions(){checkAutoNightThemeConditions(false);}
    static void checkAutoNightThemeConditions(boolean force){checks++;if(checkHook!=null){Runnable hook=checkHook;checkHook=null;hook.run();}if(throwCheck)throw new IllegalStateException("synthetic auto-night failure");}
    static void cancelAutoNightThemeCallbacks(){cancels++;if(cancelHook!=null){Runnable hook=cancelHook;cancelHook=null;hook.run();}if(throwCancel)throw new IllegalStateException("synthetic cancel failure");}
    static ThemeInfo getTheme(String key){return themesDict.get(key);}
    //PRODUCTION_THEME
}
class BuiltInFeatures{
    static int profileAvatarShape(){return 2;} static int composerButtonShape(){return 0;}
    static int profileAvatarPosition(){return 1;}
    static boolean commitOnboardingShapes(Integer a,Integer c,Integer p){throw new AssertionError("old draft wrote new settings");}

    static boolean commitAppearanceBooleans(Boolean a,Boolean b,Boolean c,Boolean d){return true;}
}
class AppearanceConfig{static final Dock floatingDock=new Dock();static class Dock{boolean value;boolean setConfigBoolChecked(boolean v){value=v;return true;}}}
class MainTabsUiHelper{static boolean isFloatingDock(){return AppearanceConfig.floatingDock.value;}}
class ChatCardStyle{static boolean setEnabledChecked(boolean v){return true;}}
class InterfaceFonts{enum ApplyResult{APPLIED,REJECTED,UNCONFIRMED}static int calls;static int weight(int f){return 0;}static ApplyResult applyChecked(int f,int w,Object p){calls++;return ApplyResult.APPLIED;}}
class OnboardingPersonalization{
    private final OnboardingPreferenceDraft draft;private boolean applied,restartRequired,fontApplyFailed,fontApplyUnconfirmed,booleanApplyFailed,themeApplyFailed;
    OnboardingPersonalization(OnboardingPreferenceDraft d){draft=d;}boolean hasChanges(){return draft.hasChanges();}
    //PRODUCTION_APPLY
}
class ApplyHost{
    final OnboardingPersonalization personalization;boolean appearanceCommitAttempted,appearanceCommitPartial,appearanceCommitRestart;
    ApplyHost(OnboardingPersonalization p){personalization=p;}
    void save(boolean skipSetup){Object activity=this;
        //PRODUCTION_HOST
    }
    String getString(int resource){return "res-"+resource;}
}
class Toast{static final int LENGTH_LONG=1;static final List<String> messages=new ArrayList<>();final String text;Toast(String value){text=value;}static Toast makeText(Object ignored,String text,int duration){return new Toast(text);}void show(){messages.add(text);}}
class R{static class string{//RESOURCES
}}

class OnboardingMotionPanel { static boolean save(OnboardingPreferenceDraft.MotionChoices choices) { throw new AssertionError("old draft wrote animation choices"); } }

class OnboardingPlayerPanel { static boolean save(int selected) { throw new AssertionError("old draft wrote player style"); } }
class OnboardingMessageActionsPanel { static boolean save(String initial,String selected) { throw new AssertionError("old draft wrote menu options"); } }
