import java.util.*;
import java.util.function.BooleanSupplier;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.FaultPrefs;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.config.ConfigItem;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.onboarding.OnboardingPreferenceDraft;
import static app.exteraless.onboarding.OnboardingPreferenceDraft.*;

/** Production draft, apply, host result, and preference writers with a synthetic
 * Android storage boundary. No real settings, process termination or device. */
public class OnboardingAppearancePersistenceFixture {
    static final String STYLE=BuiltInFeatures.MATERIALLESS_REDESIGNS,EXPRESSIVE=BuiltInFeatures.EXPRESSIVE_SETTINGS,
        MOTION=BuiltInFeatures.MATERIAL_MOTION,LARGE=BuiltInFeatures.LARGE_CARDS,
        DOCK="OEAppearanceFloatingDock",CARDS="exteraless_chat_cards";
    static final FaultPrefs FEATURES=new FaultPrefs("features"),NEKO=new FaultPrefs("neko"),MAIN=new FaultPrefs("main");
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    static void equal(Object actual,Object expected,String label){if(!Objects.equals(actual,expected))throw new AssertionError(label+": actual="+actual+" expected="+expected);}
    static int commits(){return FEATURES.commits+NEKO.commits+MAIN.commits;}
    static int applies(){return FEATURES.applies+NEKO.applies+MAIN.applies;}
    static boolean memory(FaultPrefs p,String key){return p.getBoolean(key,false);}
    static boolean durable(FaultPrefs p,String key){return p.disk.getOrDefault(key,false);}
    static OnboardingPreferenceDraft reset(int style,boolean dock,boolean cards,boolean motion,boolean large){
        FEATURES.reset();NEKO.reset();MAIN.reset();FileLog.errors=0;Toast.messages.clear();Theme.reset();InterfaceFonts.reset();AndroidUtilities.clears=0;AndroidUtilities.throwOnClear=false;MainTabsLayout.hidden=false;
        ApplicationLoader.applicationContext=new Context(FEATURES);
        NekoConfig.preferences=NEKO;MessagesController.preferences=MAIN;
        FEATURES.seed(STYLE,style!=STYLE_CLASSIC);FEATURES.seed(EXPRESSIVE,style==STYLE_EXPRESSIVE);FEATURES.seed(MOTION,motion);FEATURES.seed(LARGE,large);
        NEKO.seed(DOCK,dock);MAIN.seed(CARDS,cards);
        AppearanceConfig.floatingDock.changed(dock);ChatCardStyle.resetForTest();if(style!=STYLE_CLASSIC)ChatCardStyle.enabled();
        return new OnboardingPreferenceDraft(style,dock,cards,motion,large,0);
    }
    static ApplyHost apply(OnboardingPreferenceDraft draft){ApplyHost h=new ApplyHost(new OnboardingPersonalization(draft));h.save(false);return h;}
    static void successful(){
        OnboardingPreferenceDraft d=reset(STYLE_MATERIAL,false,true,true,false);
        d.style=STYLE_EXPRESSIVE;d.dock=true;d.cards=false;d.motion=false;d.large=true;
        ApplyHost h=apply(d);
        require(h.appearanceCommitAttempted&&!h.appearanceCommitPartial,"all changed boolean commits acknowledged");
        require(h.appearanceCommitRestart,"effective dock changed and persistence known before restart");
        require(durable(FEATURES,STYLE)&&durable(FEATURES,EXPRESSIVE)&&!durable(FEATURES,MOTION)&&durable(FEATURES,LARGE)&&durable(NEKO,DOCK)&&!durable(MAIN,CARDS),"all requested booleans already durable");
        equal(applies(),0,"onboarding booleans must not depend on async apply");
        equal(commits(),3,"each of the three stores uses one checked commit");
        equal(FEATURES.committedKeys,List.of(Set.of(STYLE,EXPRESSIVE,MOTION,LARGE)),"style/motion/density grouped into one feature transaction");
        equal(AppearanceConfig.floatingDock.Bool(),memory(NEKO,DOCK),"dock cache matches same-process prefs");equal(ChatCardStyle.enabled(),memory(MAIN,CARDS),"cards cache matches same-process prefs");
        int writes=commits();h.save(false);h.personalization.apply();equal(commits(),writes,"already attempted instance cannot persist twice");
    }
    static FaultPrefs store(String key){return key.equals(DOCK)?NEKO:key.equals(CARDS)?MAIN:FEATURES;}
    static void change(OnboardingPreferenceDraft d,String key){
        if(key.equals(DOCK))d.dock=true;
        else if(key.equals(CARDS))d.cards=false;
        else if(key.equals(MOTION))d.motion=false;
        else if(key.equals(LARGE))d.large=true;
        else if(key.equals(STYLE))d.style=STYLE_CLASSIC;
        else if(key.equals(EXPRESSIVE))d.style=STYLE_EXPRESSIVE;
        else throw new AssertionError(key);
    }
    static String key(String name){return switch(name){case "style"->STYLE;case "expressive"->EXPRESSIVE;case "dock"->DOCK;case "cards"->CARDS;case "motion"->MOTION;case "large"->LARGE;default->throw new AssertionError(name);};}
    static void failed(String key,String mode){
        OnboardingPreferenceDraft d=reset(STYLE_MATERIAL,false,true,true,false);change(d,key);
        FaultPrefs p=store(key);p.failKey=key;p.mode=FaultPrefs.Mode.valueOf(mode);
        ApplyHost h=apply(d);
        require(h.appearanceCommitAttempted&&h.appearanceCommitPartial&&h.personalization.didBooleanApplyFail()&&h.personalization.didApplyFail()&&!h.personalization.didFontApplyFail(),"failed boolean persistence must be reported as partial: "+key+" "+mode);
        require(!h.appearanceCommitRestart,"unconfirmed write must not schedule process-killing restart");
        if(key.equals(DOCK))equal(AppearanceConfig.floatingDock.Bool(),memory(NEKO,DOCK),"dock cache follows actual in-process value even on failure");
        if(key.equals(CARDS))equal(ChatCardStyle.enabled(),memory(MAIN,CARDS),"cards cache follows actual in-process value even on failure");
        require(Toast.messages.contains(h.getString(R.string.OBAppearanceSavePartial)),"generic partial outcome displayed");
        int writes=commits()+applies();h.save(false);h.personalization.apply();equal(commits()+applies(),writes,"failed apply remains one-shot");
    }
    static void unchanged(){
        OnboardingPreferenceDraft d=reset(STYLE_MATERIAL,false,true,true,false);ApplyHost h=apply(d);
        require(!h.appearanceCommitAttempted&&!h.appearanceCommitPartial&&!h.appearanceCommitRestart,"no staged changes no result");
        equal(commits()+applies(),0,"unchanged draft no write");equal(AndroidUtilities.clears,0,"unchanged no cache refresh");
    }
    static void classic(){
        OnboardingPreferenceDraft d=reset(STYLE_EXPRESSIVE,true,true,true,false);
        d.style=STYLE_CLASSIC;d.dock=false;d.cards=false;d.motion=false;d.large=true;d.font=3;
        ApplyHost h=apply(d);
        require(!h.appearanceCommitPartial,"classic valid style write succeeds");require(h.appearanceCommitRestart,"effective dock hidden by classic");
        require(!durable(FEATURES,STYLE)&&durable(FEATURES,EXPRESSIVE)&&durable(NEKO,DOCK)&&durable(MAIN,CARDS)&&durable(FEATURES,MOTION)&&!durable(FEATURES,LARGE),"classic keeps all dormant raw values");
        equal(NEKO.commits+NEKO.applies+MAIN.commits+MAIN.applies,0,"no hidden dock/cards writes");
        equal(FEATURES.committedKeys,List.of(Set.of(STYLE)),"classic never rewrites dormant expressive/motion/density");equal(InterfaceFonts.calls,0,"hidden font unchanged");
    }
    static void legacyAsync(){
        reset(STYLE_MATERIAL,false,true,true,false);
        BuiltInFeatures.setBool(MOTION,false);ChatCardStyle.setEnabled(false);AppearanceConfig.floatingDock.setConfigBool(true);
        equal(applies(),3,"legacy public ordinary settings setters still use apply");equal(commits(),0,"legacy signatures remain unchanged");
        require(memory(NEKO,DOCK)&&!memory(MAIN,CARDS)&&!memory(FEATURES,MOTION),"legacy normal in-process behavior");
        require(!durable(NEKO,DOCK)&&durable(MAIN,CARDS)&&durable(FEATURES,MOTION),"fake asynchronous disk not flushed yet");
    }
    static void fontTheme(String reason){
        OnboardingPreferenceDraft d=reset(STYLE_MATERIAL,false,true,true,false);
        d.font=3;d.theme=THEME_SYSTEM;
        if(reason.equals("font-false"))InterfaceFonts.returns=false;else if(reason.equals("font-exception"))InterfaceFonts.throwsError=true;
        ApplyHost h=apply(d);
        equal(h.appearanceCommitPartial,!reason.equals("font-ok"),"existing font failure semantics");
        equal(InterfaceFonts.calls,1,"explicit font attempt once");equal(Theme.autoNightSaves,1,"theme choice unaffected by font result");equal(Theme.autoNightChecks,1,"system theme applied");
        equal(commits()+applies(),0,"font/theme-only path does not change the bool stores");require(!h.appearanceCommitRestart,"no dock change");
        h.save(false);h.personalization.apply();equal(InterfaceFonts.calls,1,"font apply not replayed");
    }
    static void partialMixed(){
        OnboardingPreferenceDraft d=reset(STYLE_MATERIAL,false,true,true,false);
        d.dock=true;d.cards=false;d.motion=false;d.large=true;
        MAIN.failKey=CARDS;MAIN.mode=FaultPrefs.Mode.COMMIT_FALSE;
        ApplyHost h=apply(d);
        require(h.appearanceCommitPartial&&h.personalization.didBooleanApplyFail(),"one failed store must mark whole receipt partial");
        require(!h.appearanceCommitRestart,"any unconfirmed bool write suppresses restart");
        require(durable(NEKO,DOCK),"known successful earlier dock receipt kept");
        require(!durable(FEATURES,MOTION)&&durable(FEATURES,LARGE),"independent feature fields persist despite failed cards");
    }
    static void effectiveDock(String reason){
        boolean enableClassic=reason.startsWith("classic-enable"),hidden=reason.endsWith("hidden")||reason.equals("hidden-navigation");
        OnboardingPreferenceDraft d=reset(enableClassic?STYLE_CLASSIC:STYLE_MATERIAL,enableClassic,true,true,false);
        MainTabsLayout.hidden=hidden;
        if(enableClassic)d.style=STYLE_MATERIAL;else d.dock=true;
        if(reason.equals("live-drift")){NEKO.seed(DOCK,true);AppearanceConfig.floatingDock.changed(true);}
        ApplyHost h=apply(d);
        require(!h.appearanceCommitPartial,"verified effective dock case");
        equal(h.appearanceCommitRestart,enableClassic&&!hidden,"actual gated effective dock, not optimistic draft mask");
        require(durable(NEKO,DOCK),"raw enabled dock persisted or retained");
    }
    static void fontDock(boolean booleanFailure){
        OnboardingPreferenceDraft d=reset(STYLE_MATERIAL,false,true,true,false);d.dock=true;d.font=3;d.theme=THEME_SYSTEM;
        InterfaceFonts.returns=false;
        if(booleanFailure){d.cards=false;MAIN.failKey=CARDS;MAIN.mode=FaultPrefs.Mode.COMMIT_FALSE;}
        ApplyHost h=apply(d);
        require(h.appearanceCommitPartial&&h.personalization.didFontApplyFail()&&h.personalization.didApplyFail(),"font failure retains partial receipt");
        equal(h.personalization.didBooleanApplyFail(),booleanFailure,"separate bool and font outcomes");
        equal(h.appearanceCommitRestart,!booleanFailure,"verified dock restart only if every Boolean write acknowledged");
        equal(Theme.autoNightSaves,1,"theme still attempted");require(durable(NEKO,DOCK),"successful dock durably stored");
        require(Toast.messages.contains(h.getString(booleanFailure?R.string.OBAppearanceSavePartial:R.string.OBCouldNotApplyTheSelected)),"generic versus font-only receipt");
    }
    static void themeThrow(){
        OnboardingPreferenceDraft d=reset(STYLE_MATERIAL,false,true,true,false);d.dock=true;d.theme=THEME_DARK;
        Theme.failSave=true;ApplyHost h=apply(d);
        require(h.appearanceCommitPartial,"theme exception remains partial");require(!h.appearanceCommitRestart,"theme exception cannot leave optimistic process restart");
        require(durable(NEKO,DOCK),"prior successful dock remains durable");
        int writes=commits()+applies();h.save(false);equal(commits()+applies(),writes,"host never reapplies failed theme");
    }
    static void partialIndependence(String reason){
        OnboardingPreferenceDraft d=reset(STYLE_MATERIAL,false,true,true,false);
        d.style=STYLE_EXPRESSIVE;d.dock=true;d.cards=false;d.motion=false;d.large=true;
        if(reason.equals("style-refresh-throw"))AndroidUtilities.throwOnClear=true;
        else if(reason.equals("features-failed-mixed")){FEATURES.failKey=EXPRESSIVE;FEATURES.mode=FaultPrefs.Mode.COMMIT_FALSE;}
        else{NEKO.failKey=DOCK;NEKO.mode=FaultPrefs.Mode.COMMIT_FALSE;}
        ApplyHost h=apply(d);
        require(h.appearanceCommitPartial,"mixed/refresh failure stays partial");require(!h.appearanceCommitRestart,"mixed or interrupted receipt never authorizes hard kill");
        require(!durable(MAIN,CARDS),"independent card write succeeds even after earlier fault");
        if(!reason.equals("dock-failed-mixed"))require(durable(NEKO,DOCK),"other stores survive independent fault");
        if(!reason.equals("features-failed-mixed"))require(durable(FEATURES,EXPRESSIVE)&&!durable(FEATURES,MOTION)&&durable(FEATURES,LARGE),"feature group committed before unrelated failure");
    }
    static void styleDockFail(){
        OnboardingPreferenceDraft d=reset(STYLE_EXPRESSIVE,true,true,true,false);d.style=STYLE_CLASSIC;
        FEATURES.failKey=STYLE;FEATURES.mode=FaultPrefs.Mode.COMMIT_FALSE;
        ApplyHost h=apply(d);require(h.appearanceCommitPartial&&!h.appearanceCommitRestart,"effective dock memory changed but master style persistence unconfirmed");
        require(!MainTabsUiHelper.isFloatingDock()&&durable(FEATURES,STYLE),"real effective dock hidden on memory false but disk retains old style");
    }
    static void missingCacheDefault(String key){
        boolean dock=key.equals(DOCK),requested=!dock;
        reset(STYLE_MATERIAL,dock,!dock?false:true,true,false);
        FaultPrefs p=store(key);p.failKey=key;p.mode=FaultPrefs.Mode.MISSING_ON_ACK;
        boolean result=dock?AppearanceConfig.floatingDock.setConfigBoolChecked(requested):ChatCardStyle.setEnabledChecked(requested);
        require(!result,"missing key cannot count as success even when fallback equals requested default");
        require(!p.contains(key)&&!p.disk.containsKey(key),"synthetic dropped value actually absent");
        equal(dock?AppearanceConfig.floatingDock.Bool():ChatCardStyle.enabled(),requested,"cache follows observed default without claiming a write");
    }
    static void featureGroup(boolean empty){
        reset(STYLE_EXPRESSIVE,false,true,true,false);
        boolean result=BuiltInFeatures.commitAppearanceBooleans(null,null,empty?null:Boolean.FALSE,null);
        require(result,"empty or explicit one feature Boolean commit succeeds");
        equal(FEATURES.committedKeys,empty?List.of():List.of(Set.of(MOTION)),"omitted feature keys are untouched");
        require(durable(FEATURES,STYLE)&&durable(FEATURES,EXPRESSIVE)&&!durable(FEATURES,LARGE),"unrequested feature values stay stored");
        equal(durable(FEATURES,MOTION),empty,"requested change reaches disk only when provided");
    }
    static void checkedWrongType(){
        reset(STYLE_MATERIAL,false,true,true,false);
        ConfigItem item=new ConfigItem("synthetic-int",ConfigItem.configTypeInt,17);
        require(!item.setConfigBoolChecked(true),"checked Boolean setter rejects wrong config type");
        equal(item.Int(),17,"wrong type preserves original cache");equal(commits()+applies(),0,"wrong type no writes");
    }
    static void cacheRead(String key,String mode,boolean direct){
        OnboardingPreferenceDraft d=reset(STYLE_MATERIAL,false,true,true,false);change(d,key);
        FaultPrefs p=store(key);p.failKey=key;p.mode=FaultPrefs.Mode.valueOf(mode);
        boolean requested=key.equals(DOCK);
        boolean result;
        if(direct)result=key.equals(DOCK)?AppearanceConfig.floatingDock.setConfigBoolChecked(requested):ChatCardStyle.setEnabledChecked(requested);
        else{ApplyHost h=apply(d);result=!h.appearanceCommitPartial;require(!h.appearanceCommitRestart,"unverified readback cannot authorize restart");}
        equal(result,mode.equals("NONE"),"checked Boolean outcome "+mode);
        // Reading again after a one-time synthetic readback exception is safe.
        p.mode=FaultPrefs.Mode.NONE;
        boolean expected=mode.equals("READ_THROW")?!requested:memory(p,key);
        equal(key.equals(DOCK)?AppearanceConfig.floatingDock.Bool():ChatCardStyle.enabled(),expected,"cache matches known readback, retaining prior value if readback unavailable");
        if(mode.equals("NONE"))equal(durable(p,key),requested,"successful checked setter durable");
        if(mode.equals("COMMIT_FALSE")||mode.equals("AFTER_MEMORY_THROW")){equal(memory(p,key),requested,"Android may have changed memory despite failure");equal(durable(p,key),!requested,"false/throw is not proof of durable write");}
        equal(applies(),0,"checked setter never falls back to unchecked async apply");
    }
    public static void main(String[] args){
        String[] parts=args[0].split(":");
        switch(parts[0]){
            case "success":successful();break;case "unchanged":unchanged();break;case "classic":classic();break;
            case "legacy":legacyAsync();break;case "fault":failed(key(parts[1]),parts[2]);break;
            case "font":fontTheme(parts[1]);break;case "mixed":partialMixed();break;
            case "hidden-navigation":case "live-drift":case "classic-enable":case "classic-enable-hidden":effectiveDock(parts[0]);break;
            case "font-dock":fontDock(false);break;case "font-and-boolean":fontDock(true);break;case "theme-throw":themeThrow();break;
            case "style-refresh-throw":case "features-failed-mixed":case "dock-failed-mixed":partialIndependence(parts[0]);break;case "style-dock-fail":styleDockFail();break;
            case "missing-cache-default":missingCacheDefault(key(parts[1]));break;case "features-empty":featureGroup(true);break;case "features-only-changed":featureGroup(false);break;case "checked-wrong-type":checkedWrongType();break;
            case "cache-read":cacheRead(key(parts[1]),parts[2],false);break;case "checked":cacheRead(key(parts[1]),parts[2],true);break;
            default:throw new AssertionError(args[0]);
        }
    }
}
class AppearanceConfig{static final ConfigItem floatingDock=new ConfigItem("OEAppearanceFloatingDock",ConfigItem.configTypeBool,false);
    static boolean floatingDock(){return BuiltInFeatures.redesignsEnabled()&&floatingDock.Bool();}}
class MainTabsLayout{static boolean hidden;static boolean isBottomNavigationHidden(){return hidden;}}
class MainTabsUiHelper{ //PRODUCTION_DOCK_UI
}
class MessagesController{static FaultPrefs preferences;static SharedPreferences getGlobalMainSettings(){return preferences;}}
class ChatCardStyle {
    private static final String PREF_KEY="exteraless_chat_cards";
    private static Boolean enabled;
    static void resetForTest(){enabled=null;}
    //PRODUCTION_CHAT_CARDS
}
class AndroidUtilities{static int clears;static boolean throwOnClear;static void clearTypefaceCache(){clears++;if(throwOnClear)throw new IllegalStateException("synthetic style refresh failure");}}
class InterfaceFonts{enum ApplyResult{APPLIED,REJECTED,UNCONFIRMED}static int calls;static boolean returns,throwsError;static void reset(){calls=0;returns=true;throwsError=false;}
    static int weight(int family){return 0;}static ApplyResult applyChecked(int family,int weight,Object preview){calls++;if(throwsError)throw new IllegalStateException("synthetic font failure");return returns?ApplyResult.APPLIED:ApplyResult.REJECTED;}}
class Theme{
    static final int AUTO_NIGHT_TYPE_SYSTEM=1,AUTO_NIGHT_TYPE_NONE=0;
    static int selectedAutoNightType,refreshes,autoNightSaves,autoNightChecks,cancels,themeApplies;
    static ThemeInfo active,light,dark;static boolean currentNight,failSave;
    static void reset(){selectedAutoNightType=0;refreshes=autoNightSaves=autoNightChecks=cancels=themeApplies=0;light=new ThemeInfo(false);dark=new ThemeInfo(true);active=light;currentNight=failSave=false;}
    static class ThemeInfo{final boolean dark;ThemeInfo(boolean d){dark=d;}boolean isDark(){return dark;}}
    static ThemeInfo getActiveTheme(){return active;}static ThemeInfo getCurrentNightTheme(){return dark;}static ThemeInfo getCurrentTheme(){return light;}static ThemeInfo getTheme(String name){return name.equals("Night")?dark:light;}
    static boolean isCurrentThemeNight(){return currentNight;}static void applyTheme(ThemeInfo info,boolean save,boolean remove){themeApplies++;active=info;}static void refreshInterfaceFonts(){refreshes++;}
    static boolean setAutoNightThemeModeChecked(int mode){selectedAutoNightType=mode;saveAutoNightThemeConfig();return true;}
    static boolean canApplyOnboardingTheme(){return true;}
    static boolean isOnboardingThemeModeCurrent(int mode){return selectedAutoNightType==mode;}
    static boolean applyThemeCheckedForOnboarding(ThemeInfo info){setAutoNightThemeModeChecked(AUTO_NIGHT_TYPE_NONE);cancelAutoNightThemeCallbacks();applyTheme(info,true,false);return true;}
    static void saveAutoNightThemeConfig(){autoNightSaves++;if(failSave)throw new IllegalStateException("synthetic theme failure");}static void checkAutoNightThemeConditions(boolean force){autoNightChecks++;}static void cancelAutoNightThemeCallbacks(){cancels++;}
}
class OnboardingPersonalization{
    private final OnboardingPreferenceDraft draft;
    private boolean applied,restartRequired,fontApplyFailed,fontApplyUnconfirmed,booleanApplyFailed,themeApplyFailed;
    OnboardingPersonalization(OnboardingPreferenceDraft d){draft=d;}
    boolean hasChanges(){return draft.hasChanges();}
    Draft snapshot(){return new Draft(draft);}
    static class Draft{final OnboardingPreferenceDraft value;Draft(OnboardingPreferenceDraft d){value=d.copy();}boolean needsNavigationRestart(){return value.dockChanges();}}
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
